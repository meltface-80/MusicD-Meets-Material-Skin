package com.musicd.material.core

import org.json.JSONObject
import kotlin.math.abs

/*
 * THE PHONE'S TRACKS KEPT AHEAD (Mallard's CachePlan, OfflineQueue and its playing-by-id; the plugin's PhoneFiles.pm).
 * Lyrion hands its player one track ahead; the phone asks the plugin for the next few, fetches each whole into its own
 * cache, plays a track from there when it holds it, and plays on from there by itself while Lyrion can't be reached.
 */
object CachePlan {
    /** Tracks kept ahead (0: none), and the space they may take on the phone. */
    val COUNTS = listOf(0, 3, 5, 10, 20)
    const val COUNT_DEFAULT = 5
    val SIZES_GB = listOf(1, 2, 4, 8)
    const val SIZE_DEFAULT_GB = 2

    fun count(v: Int) = if (v in COUNTS) v else COUNT_DEFAULT
    fun sizeGb(v: Int) = if (v in SIZES_GB) v else SIZE_DEFAULT_GB

    /** A cached track's name: its Lyrion track id and its form (orig, opus, opus128, opus96), each form its own. */
    fun key(trackId: String, form: String?) = "t$trackId:" + (form ?: "orig")
    /** The file a key is kept in ("t42:opus128" → "t42_opus128"); null for anything that isn't a key. */
    fun fileName(key: String): String? = Regex("^t(\\d{1,12}):(orig|opus|opus128|opus96)$").find(key)?.let { "t${it.groupValues[1]}_${it.groupValues[2]}" }

    /** Every form a track is kept in, best first: the file itself, then Opus 256, 128 and 96. */
    val FORMS = listOf("orig", "opus", "opus128", "opus96")

    /**
     * The forms of a track the phone plays from its cache when its own is [form], best first. On Lyrion's subnet ([form]
     * null: the file) only the file itself: there every track is bit-perfect. Anywhere else whichever it holds whole, the
     * file first (owner, 14 Dec: the FLACs fetched at home play on away, the Opus only once they have run out).
     */
    fun playable(form: String?): List<String> = if (form == null) listOf("orig") else FORMS

    /** The key of track [trackId] the phone holds whole and may play when its form is [form] (best first), or null. */
    fun heldKey(trackId: String, form: String?, held: (String) -> Boolean): String? =
        playable(form).map { key(trackId, it) }.firstOrNull(held)

    /** The tracks to fetch in [form], nearest first: [ahead] in order, each once, those held in a playable form left out. */
    fun toFetch(ahead: List<String>, form: String?, held: (String) -> Boolean): List<String> =
        ahead.distinct().filter { heldKey(it, form, held) == null }

    /** What making room keeps of the tracks [ahead]: each one's held key ([heldKey]), else its key in [form]. */
    fun keep(ahead: List<String>, form: String?, held: (String) -> Boolean): Set<String> =
        ahead.distinct().map { heldKey(it, form, held) ?: key(it, form) }.toSet()

    /** Held ahead by the player before the tracks ahead go on (Mallard's): [AHEAD_GO_MS] to go, under [AHEAD_STOP_MS] to wait. */
    const val AHEAD_GO_MS = 30_000L
    const val AHEAD_STOP_MS = 10_000L

    /**
     * THE PLAYING TRACK FIRST (Mallard's): whether the tracks ahead wait ([waitingNow]: they do now), so a weak signal goes
     * to what plays rather than being shared with them. They wait while the player is left waiting for data
     * ([playerWaiting]), and while it is still fetching ([playerFetching]) with less than [AHEAD_GO_MS] held ahead
     * ([heldMs]; less than [AHEAD_STOP_MS] once they are on their way, so they don't stop and start every second).
     * The player fetching nothing (all it needs is held, or nothing plays): they go.
     */
    fun aheadWaits(waitingNow: Boolean, playerWaiting: Boolean, playerFetching: Boolean, heldMs: Long): Boolean = when {
        playerWaiting -> true
        !playerFetching -> false
        waitingNow -> heldMs < AHEAD_GO_MS
        else -> heldMs < AHEAD_STOP_MS
    }

    /** A kept file: its [name], [bytes], when it was last used. */
    data class Kept(val name: String, val bytes: Long, val usedAt: Long)

    /** The files to let go so the rest fit in [cap] bytes: the least recently used first, never one of [keep]. */
    fun trim(kept: List<Kept>, cap: Long, keep: Set<String>): List<String> {
        var total = kept.sumOf { it.bytes }
        val out = ArrayList<String>()
        for (k in kept.sortedBy { it.usedAt }) {
            if (total <= cap) break
            if (k.name in keep) continue
            out += k.name; total -= k.bytes
        }
        return out
    }
}

/**
 * The plugin's answer to /phone/ahead: the next tracks' ids in Lyrion's order, the playing one's, and each one's names
 * (what the lock screen shows while the phone plays on by itself).
 */
data class AheadAnswer(val ids: List<String>, val playing: String?, val names: Map<String, Names>) {
    data class Names(val title: String, val artist: String, val album: String)

    companion object {
        fun parse(j: JSONObject?): AheadAnswer {
            val names = LinkedHashMap<String, Names>()
            fun named(o: JSONObject?): String? {
                val id = o?.opt("id")?.toString()?.takeIf { TrackSource.okId(it) } ?: return null
                names[id] = Names(o.str("title"), o.str("artist"), o.str("album"))
                return id
            }
            val a = j?.optJSONArray("tracks")
            val ids = (0 until (a?.length() ?: 0)).mapNotNull { named(a!!.optJSONObject(it)) }
            return AheadAnswer(ids, named(j?.optJSONObject("playing")), names)
        }
        private fun JSONObject.str(k: String) = if (!has(k) || isNull(k)) "" else optString(k)
    }
}

/** Where a track the relay adds is played from. */
sealed interface TrackSource {
    /** The phone's own cache, its file named [key]. */
    data class Cache(val key: String) : TrackSource
    /** The plugin's track by its id, in [form] (PhoneStream.filePath). */
    data class ById(val trackId: String, val form: String) : TrackSource
    /** The player's bytes as Lyrion streamed them (PhoneStream.trackPath). */
    data object Bytes : TrackSource

    companion object {
        fun okId(id: String?) = id != null && Regex("^\\d{1,12}$").matches(id)
        fun okForm(f: String?) = f == "orig" || f == "opus" || f == "opus128" || f == "opus96"

        /**
         * [c]'s source: the cache when it holds the track whole in a form playable for the phone's own ([mine]: null the
         * file; CachePlan.heldKey, the file first), else the plugin's by id when it holds it whole, or from its start when
         * the plugin sends a track as it is made ([streams]: it said so at hello; Mallard's, PhoneStream.pm — the relay
         * has let Lyrion's stream go, Relay.pm), else the bytes (a start part-way into a track not made whole).
         * BY ID ALWAYS IN THE PHONE'S OWN FORM: the plugin's is the one the phone last asked ahead in, perhaps on another
         * network (the file, asked at home, for a phone now away: 24/96 FLAC over mobile data, owner, 14 Dec). A track the
         * plugin holds is no longer in Lyrion's stream (Relay.pm lets it go), so the phone's form is fetched by its id,
         * made by the plugin if need be.
         */
        fun of(c: RelayCommand, mine: String?, held: (String) -> Boolean, streams: Boolean = false): TrackSource {
            val id = c.trackId?.takeIf(::okId) ?: return Bytes
            CachePlan.heldKey(id, mine, held)?.let { return Cache(it) }
            return if ((c.ready && okForm(c.form)) || (streams && c.startMs <= 0)) ById(id, mine ?: "orig") else Bytes
        }
    }
}

/**
 * A track's load lost while PAUSED (Mallard's PausedLoss): the network went with the phone (Wi-Fi left behind) — kept
 * where it was, never skipped or told to Lyrion as failed; Play loads it again the new way (PhoneRelay's resume).
 */
object PausedLoss {
    /** Whether error [code] (Media3's PlaybackException codes: 2000–2999 are I/O) is kept, the player [playing] or not. */
    fun keep(code: Int, playing: Boolean): Boolean = !playing && code in 2000..2999
}

/**
 * KEEPING THE PLAYING TRACK as it plays (Mallard's StreamCache under CacheDataSource): a track the phone plays by its id
 * is written to its cache as it is read, and kept once read whole — the next time (a step back, playing on by itself
 * away) it plays from the phone. No second fetch of it: the one the player makes is the one kept.
 */
object PlayKeep {
    /** The cache key of the plugin's track at [path] (PhoneStream.filePath, before Lyrion's address), or null. */
    fun keyOf(path: String): String? {
        val m = Regex("^/musicd/api/phone/file\\?id=(\\d{1,12})(&q=opus(?:&kbps=(128|96))?)?$").find(path) ?: return null
        val form = if (m.groupValues[2].isEmpty()) "orig" else "opus" + m.groupValues[3]
        return CachePlan.key(m.groupValues[1], form)
    }

    /**
     * Where a keeping stands once a read opens at [position] of it, [written] bytes kept so far: on from there (skipping
     * what is kept already: the bytes before [written]), or, opened past them, kept no more this time (an extractor
     * looking at the end; a later open back within them goes on). Returns the bytes to skip before writing, or -1.
     */
    fun skipAt(position: Long, written: Long): Long = if (position <= written) written - position else -1
}

/*
 * PLAYING ON FROM THE PHONE'S CACHE (Mallard's OfflineQueue): while Lyrion can't be reached the phone plays on by itself,
 * in Lyrion's own queue order (the order its tracks ahead were asked in), only tracks it holds WHOLE, never skipping one;
 * back in touch, it says where it is and Lyrion goes there (the phone's place wins).
 */
object OfflineQueue {
    /**
     * The track after [current], from [order] (Lyrion's queue after [askedAt], the track playing when it was asked): the
     * next one when the phone holds it whole ([held]), else none — a track not on the phone ends the playing on.
     */
    fun next(order: List<String>, askedAt: String?, current: String?, held: (String) -> Boolean): String? {
        if (current == null) return null
        val from = if (current == askedAt) 0 else order.indexOf(current).let { if (it < 0) return null else it + 1 }
        return order.getOrNull(from)?.takeIf(held)
    }

    /** How close a track Lyrion sends must be to where the phone is in it to be the same playing (not started again). */
    const val SAME_MS = 15_000L

    /** Whether Lyrion's fresh track ([addId] from [startMs]) is the one the phone plays ([playingId], [positionMs] in). */
    fun same(playingId: String?, positionMs: Long, addId: String?, startMs: Long): Boolean =
        playingId != null && playingId == addId && abs(positionMs - startMs) <= SAME_MS

    /** How long after saying where it is the phone keeps Lyrion's stop and restarts of that track from touching it. */
    const val RESYNC_MS = 20_000L
}
