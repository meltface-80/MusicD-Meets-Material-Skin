package com.musicd.material

import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.MediaSource
import com.musicd.material.core.CachePlan
import com.musicd.material.core.NowPlaying
import com.musicd.material.core.OfflineQueue
import com.musicd.material.core.PausedLoss
import com.musicd.material.core.PhoneReport
import com.musicd.material.core.PhoneStream
import com.musicd.material.core.RelayCommand
import com.musicd.material.core.SseReader
import com.musicd.material.core.TrackSource
import org.json.JSONObject
import java.io.BufferedReader
import java.io.File
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.util.concurrent.Executors

/**
 * This phone's player (Mallard's PhoneRelay, its relay half): the plugin's relay player hands the phone each track Lyrion
 * plays, and this plays them — one ExoPlayer item per track, so gapless — telling the plugin what it plays (started,
 * where it is, the end), which the plugin tells Lyrion. Each track comes from the phone's cache when it holds it whole
 * (PhoneAhead), else the plugin's by its id (Mallard's: sent as it is made, from its start; part-way only once the
 * plugin holds it whole: TrackSource.of), else the player's bytes: the file itself (on
 * Lyrion's own subnet always) or, anywhere else with Opus chosen, its Opus (Reach.form) — decided as it is queued, so a
 * track keeps the form it started in; one still waiting behind it is queued again in the new form ([reform]).
 * PLAYING ON (Mallard's offline mode): while the event channel is down the phone plays on by itself from its cache, in
 * Lyrion's order (OfflineQueue; its own items have NEGATIVE numbers, never reported); back in touch it says where it is
 * (/phone/at), and the track Lyrion then sends for that place is taken up, never started again.
 * THREADS: the event channel is read on a thread of its own; every command and every player call happens on the main
 * thread (posted there); reports go out one at a time on their own thread, in order, none while the channel is down.
 */
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
internal class PhoneRelay(
    private val player: ExoPlayer, private val playerId: String, private val sources: MediaSource.Factory,
    private val volume: PhoneVolume, private val form: () -> String?,
    /** Hello again (Lyrion let this phone's player go): true when it is back. Blocking. */
    private val rehello: () -> Boolean,
    private val onSay: (String) -> Unit,
    /** What plays changed (a track, a pause, a stop): the lock screen reads Lyrion again. Called on the main thread. */
    private val changed: () -> Unit = {},
    private val cache: TrackCache? = null,
    private val ahead: PhoneAhead? = null,
    /** While the channel is down: what the phone plays by itself, for the lock screen ([inTouch]: back). Main thread. */
    private val playingOn: (NowPlaying, File?) -> Unit = { _, _ -> },
    private val inTouch: () -> Unit = {},
    /** A track by its id: fetched with longer patience, and kept as it plays (PhoneService.byId). */
    private val byIdSources: MediaSource.Factory = sources,
    /** Whether the plugin sends a track by its id as it is made (hello): every library track then plays by its id. */
    private val streams: () -> Boolean = { false },
) {
    /** Whether the tracks ahead wait for the playing one (CachePlan.aheadWaits), looked at each second. */
    @Volatile var aheadWaits = true
        private set
    private val main = Handler(Looper.getMainLooper())
    private val reports = Executors.newSingleThreadExecutor()
    @Volatile private var running = true
    @Volatile private var offline = false
    private var reader: Thread? = null
    @Volatile private var conn: HttpURLConnection? = null
    // The main thread's own, each by the item's number:
    private val started = HashSet<Int>()
    private val gainDb = HashMap<Int, Double?>()
    private val forms = HashMap<Int, String>()
    private val ids = HashMap<Int, String>()    // the Lyrion track it is, when known
    private val keys = HashMap<Int, String>()   // its cache key, when played from the cache
    private val adds = HashMap<Int, RelayCommand>()   // Lyrion's add for it, to queue it again in another form
    private var own = 0                         // the phone's own items: -1, -2, …
    private var alias: Pair<Int, Int>? = null   // (own item, Lyrion's number for it) once taken up after playing on
    private var resyncUntil = 0L

    private val listener = object : Player.Listener {
        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
            gain(); if (player.isPlaying) startedNow(); changed()
            keys[raw()]?.let { cache?.touch(it) }
            ahead?.playing = keys[raw()]
            if (raw() > 0) ahead?.ask(ids[raw()])
            extend()
            tellPlayingOn()
        }
        override fun onIsPlayingChanged(isPlaying: Boolean) { if (isPlaying) startedNow(); pos(); tellPlayingOn() }
        override fun onPlaybackStateChanged(state: Int) {
            if (state != Player.STATE_ENDED) return
            if (offline) { extend(); tellPlayingOn() } else report("drained", seq(), 0, false)
        }
        override fun onPlayerError(error: PlaybackException) {
            val s = seq()
            val why = "track #$s couldn't play (${error.errorCodeName}: ${error.cause?.message})"
            PageLog.event("player: $why")   // in the app's own log too: the one the owner can save and send
            if (fromLyrion(why)) return
            // Mallard's PausedLoss: its connection lost while paused (the Wi-Fi left behind) is kept where it was; Play
            // loads it again the new way ("resume"). Never skipped, nor told to Lyrion as failed.
            if (PausedLoss.keep(error.errorCode, player.playWhenReady)) { note("$why; kept, paused: Play loads it again"); return }
            note("$why; skipped")
            report("failed", s, 0, false)
            if (player.hasNextMediaItem()) { player.seekToNextMediaItem(); player.prepare() }
        }
    }
    private val ticker = object : Runnable {
        override fun run() {
            volume.hold(); if (player.isPlaying) pos()
            aheadWaits = CachePlan.aheadWaits(aheadWaits, player.playbackState == Player.STATE_BUFFERING, player.isLoading, player.totalBufferedDuration)
            main.postDelayed(this, 1000)
        }
    }

    fun start() {
        player.addListener(listener)
        main.postDelayed(ticker, 1000)
        reader = Thread({ listen() }, "relay-events").apply { isDaemon = true; start() }
    }

    fun stop() {
        running = false
        runCatching { conn?.disconnect() }
        reader?.interrupt()
        main.removeCallbacks(ticker)
        player.removeListener(listener)
        reports.shutdown()
    }

    /**
     * The way to Lyrion changed (Reach: the phone's network moved): the event channel, perhaps on a network that has
     * gone, is dropped so it opens again at once the new way (closed off the main thread: closing a socket can wait).
     */
    fun moved() { conn?.let { c -> Thread({ runCatching { c.disconnect() } }, "relay-moved").start() } }

    /**
     * The phone's form changed (it left Lyrion's subnet, or came back: Reach.form): the plugin asked ahead again at once,
     * in the new form (else it would tell the next track in the old one), and each of Lyrion's tracks queued behind the
     * playing one, not yet begun, queued again in it — never the file over mobile data. The playing one keeps its form.
     */
    fun reform() {
        if (!running) return
        val mine = form() ?: "orig"
        for (i in player.mediaItemCount - 1 downTo player.currentMediaItemIndex + 1) {
            val s = player.getMediaItemAt(i).mediaId.toIntOrNull() ?: continue
            val c = adds[s] ?: continue
            if (s <= 0 || keys[s] != null || forms[s] == mine) continue
            val q = source(c)
            player.removeMediaItem(i)
            player.addMediaSource(i, q.source)
            forms[s] = q.f
            q.key?.let { keys[s] = it }
        }
        ahead?.ask(ids[raw()])
    }

    /** The playing item's own number (negative: one of the phone's own). */
    private fun raw(): Int = player.currentMediaItem?.mediaId?.toIntOrNull() ?: 0
    /** The number Lyrion knows it by: an own item taken up after playing on goes by Lyrion's. */
    private fun seq(): Int = raw().let { r -> alias?.takeIf { it.first == r }?.second ?: r }

    private fun startedNow() {
        val s = seq()
        if (s <= 0 || !started.add(s)) return
        report("started", s, 0, true, forms[s])
    }

    private fun pos() {
        val s = seq()
        if (s in started) report("pos", s, player.currentPosition.coerceAtLeast(0), player.isPlaying)
    }

    /** Lyrion's ReplayGain for the track heard now, as the player's volume (never louder than the file). */
    private fun gain() { player.volume = PhoneReport.gainVolume(gainDb[seq()]) }

    private fun report(ev: String, s: Int, ms: Long, playing: Boolean, f: String? = null) {
        if (!running || s <= 0 || offline) return   // down: nothing queued to reach Lyrion late (it is told where on return)
        val body = PhoneReport.body(playerId, ev, s, ms, playing, f, volume.now())
        post("/musicd/api/phone/report", body)
    }

    private fun note(text: String) = post("/musicd/api/phone/report", PhoneReport.note(playerId, text))

    private fun post(path: String, body: JSONObject) {
        if (!running) return
        runCatching { reports.execute { Reach.base?.let { b -> runCatching { Lyrion.post(b, path, body, 10_000) } } } }
    }

    /** The plugin's event channel, held open; opened again after a moment when it drops. */
    private fun listen() {
        while (running) {
            runCatching {
                val base = Reach.base ?: throw IllegalStateException("Lyrion can't be reached")
                val c = Lyrion.open(base, PhoneStream.eventsPath(playerId), 45_000)   // the plugin pings every 15 s
                conn = c
                c.connectTimeout = 10_000
                c.setRequestProperty("Accept", "text/event-stream")
                if (c.responseCode == 404) { rehello(); throw IllegalStateException("Lyrion had let the player go") }
                if (c.responseCode != 200) throw IllegalStateException("events: HTTP ${c.responseCode}")
                if (offline) { offline = false; main.post { back() } }
                val sse = SseReader()
                BufferedReader(InputStreamReader(c.inputStream, Charsets.UTF_8)).use { r ->
                    while (running) {
                        val line = r.readLine() ?: break
                        val data = sse.line(line) ?: continue
                        val cmd = RelayCommand.parse(data) ?: continue
                        main.post { act(cmd) }
                    }
                }
            }
            if (running && !offline) { offline = true; main.post { extend(); tellPlayingOn() } }
            if (running) runCatching { Thread.sleep(2_000) }
        }
    }

    /** A track's cache key the phone holds whole, in any form (the best first: the file), or null. Playing on by itself. */
    private fun held(id: String): String? = CachePlan.FORMS.map { CachePlan.key(id, it) }.firstOrNull { cache?.holds(it) == true }

    /** Down, and the last item playing or played: the next of Lyrion's order the phone holds whole, played on. */
    private fun extend() {
        val a = ahead ?: return
        val c = cache ?: return
        if (!offline || !running || player.hasNextMediaItem()) return
        val p = a.plan
        val next = OfflineQueue.next(p.order, p.askedAt, ids[raw()]) { held(it) != null } ?: return
        val key = held(next) ?: return
        val n = --own
        ids[n] = next; keys[n] = key; forms[n] = key.substringAfter(':')
        player.addMediaSource(sources.createMediaSource(MediaItem.Builder().setUri(Uri.fromFile(c.file(key)!!)).setMediaId(n.toString()).build()))
        if (player.playbackState == Player.STATE_ENDED) { player.seekTo(player.mediaItemCount - 1, 0); player.prepare(); player.play() }
    }

    /**
     * In touch again: playing one of Lyrion's, what it wasn't told while down is told now (its start, or its end);
     * playing one of its own, the phone says where it is, and Lyrion goes there.
     */
    private fun back() {
        val r = raw()
        if (!running) return
        inTouch()
        if (r > 0) {
            if (player.playbackState == Player.STATE_ENDED) report("drained", seq(), 0, false)
            else { started.remove(seq()); if (player.isPlaying) startedNow(); pos() }
            return
        }
        if (r == 0) return
        val id = ids[r] ?: return
        resyncUntil = SystemClock.elapsedRealtime() + OfflineQueue.RESYNC_MS
        post("/musicd/api/phone/at", JSONObject().put("player_id", playerId).put("track_id", id)
            .put("ms", player.currentPosition.coerceAtLeast(0)).put("playing", player.playWhenReady))
    }

    /** Down: what the phone plays by itself, told to the lock screen (its names kept with the tracks ahead). */
    private fun tellPlayingOn() {
        if (!offline || !running) return
        val id = ids[raw()]
        val names = id?.let { ahead?.plan?.names?.get(it) }
        val p = ahead?.plan
        val more = player.hasNextMediaItem() || (p != null && OfflineQueue.next(p.order, p.askedAt, id) { held(it) != null } != null)
        val mode = if (player.playWhenReady && player.playbackState != Player.STATE_ENDED) "play" else "pause"
        playingOn(NowPlaying(names?.title.orEmpty(), names?.artist.orEmpty(), names?.album.orEmpty(),
            player.duration.takeIf { it != C.TIME_UNSET && it > 0 } ?: 0, player.currentPosition.coerceAtLeast(0), mode, null, more, true),
            id?.let { cache?.coverFile(it) }?.takeIf { it.isFile })
    }

    /** The lock screen's button while the phone plays on by itself: on the phone's own player. */
    fun ownButton(b: String, ms: Long) {
        if (!running) return
        when (b) {
            "play" -> { if (player.playbackState == Player.STATE_IDLE && player.mediaItemCount > 0) player.prepare(); player.play() }
            "pause" -> player.pause()
            "next" -> { extend(); if (player.hasNextMediaItem()) player.seekToNextMediaItem() }
            "previous" -> player.seekToPrevious()
            "seek" -> player.seekTo(ms.coerceAtLeast(0))
        }
        tellPlayingOn()
    }

    private fun resyncing() = SystemClock.elapsedRealtime() < resyncUntil && raw() < 0

    /** Lyrion's fresh track for the place the phone said, while it plays its own: taken up, never started again. */
    private fun takeUp(c: RelayCommand): Boolean {
        val r = raw()
        if (!resyncing() || !OfflineQueue.same(ids[r], player.currentPosition, c.trackId, c.startMs)) return false
        alias = r to c.seq
        ids[c.seq] = c.trackId!!; forms[c.seq] = forms[r] ?: "orig"; gainDb[c.seq] = c.gainDb
        for (i in player.mediaItemCount - 1 downTo player.currentMediaItemIndex + 1) player.removeMediaItem(i)   // Lyrion sends its own next
        started.clear()
        if (player.isPlaying) startedNow()
        gain()
        return true
    }

    /** One command, on the main thread. */
    private fun act(c: RelayCommand) {
        if (!running) return
        if (c.cmd == "stop" && resyncing()) return   // Lyrion's jump to where the phone is: not a stop
        if (c.cmd == "stop" || c.cmd == "pause" || c.cmd == "resume" || (c.cmd == "add" && c.fresh)) changed()
        when (c.cmd) {
            "add" -> add(c)
            "drop" -> {
                adds.remove(c.seq)
                for (i in player.mediaItemCount - 1 downTo 0) {
                    if (i != player.currentMediaItemIndex && player.getMediaItemAt(i).mediaId == c.seq.toString()) player.removeMediaItem(i)
                }
            }
            "stop" -> { player.stop(); player.clearMediaItems(); started.clear(); gainDb.clear(); forms.clear(); ids.clear(); keys.clear(); adds.clear(); alias = null }
            "pause" -> player.pause()
            "resume" -> {
                // Left idle (its track's connection lost while paused, as the network changed): loaded again where it
                // was, the new way (sources resolve Lyrion's address as they open), so Play plays.
                if (player.playbackState == Player.STATE_IDLE && player.mediaItemCount > 0) player.prepare()
                player.play()
            }
            "say" -> onSay(c.text)
            "limit" -> { c.max?.let { volume.limit(it) }; pos() }
            "volume" -> {
                c.mute?.let { volume.mute(it) }
                (c.level ?: if (c.delta != 0) volume.level() + c.delta else null)?.let { volume.set(it) }
                pos()
            }
        }
    }

    /** Lyrion's track [c] in the phone's form now: its [source], its form [f], and where it comes from ([src]). */
    private data class Queued(val source: MediaSource, val f: String, val src: TrackSource) {
        val key: String? get() = (src as? TrackSource.Cache)?.key
    }

    private fun source(c: RelayCommand): Queued {
        val mine = form()
        val src = if (cache == null) TrackSource.Bytes else TrackSource.of(c, mine, cache::holds, streams())
        val (uri, f) = when (src) {
            is TrackSource.Cache -> Uri.fromFile(cache!!.file(src.key)!!).toString() to src.key.substringAfter(':')
            is TrackSource.ById -> PhoneStream.filePath(src.trackId, src.form) to src.form
            TrackSource.Bytes -> PhoneStream.trackPath(playerId, c.seq, mine) to (mine ?: "orig")
        }
        // The relay's MIME is Lyrion's stream's (it may have transcoded): a file of the library's own is left to ExoPlayer.
        val mime = if (f != "orig") "audio/ogg" else if (src == TrackSource.Bytes) c.mime else ""
        val item = MediaItem.Builder().setUri(uri).setMediaId(c.seq.toString()).apply { if (mime.isNotEmpty()) setMimeType(mime) }.build()
        if (src is TrackSource.Cache) cache?.touch(src.key)
        return Queued((if (src is TrackSource.ById) byIdSources else sources).createMediaSource(item), f, src)
    }

    /**
     * The playing track's copy on the phone couldn't play (Mallard's fallback): let go, and the track fetched from Lyrion
     * instead (by its id, or the player's bytes), from where it was. True when it was one; once only (its copy is gone).
     */
    private fun fromLyrion(why: String): Boolean {
        val r = raw()
        if (r <= 0) return false   // the phone's own, playing on by itself: nothing of Lyrion's to fetch
        val c = adds[r] ?: return false
        val k = keys.remove(r) ?: return false
        cache?.file(k)?.delete()
        val q = source(c)
        val i = player.currentMediaItemIndex
        val at = player.currentPosition.coerceAtLeast(0)
        val play = player.playWhenReady
        player.removeMediaItem(i)
        player.addMediaSource(i, q.source)
        forms[r] = q.f
        q.key?.let { keys[r] = it }
        player.seekTo(i, at); player.prepare(); player.playWhenReady = play
        note("$why; its copy on the phone let go, fetched from Lyrion")
        return true
    }

    private fun add(c: RelayCommand) {
        if (c.fresh && takeUp(c)) return
        val (source, f, src) = source(c)
        val key = (src as? TrackSource.Cache)?.key
        gainDb[c.seq] = c.gainDb
        forms[c.seq] = f
        c.trackId?.let { ids[c.seq] = it }
        if (key != null) keys[c.seq] = key
        if (c.fresh) adds.clear()
        adds[c.seq] = c
        if (c.fresh) {
            started.clear(); alias = null
            // A start part-way (a seek, Lyrion's resume) is where the bytes begin; a whole file starts there itself.
            if (src != TrackSource.Bytes && c.startMs > 0) player.setMediaSource(source, c.startMs) else player.setMediaSource(source)
            player.prepare(); player.playWhenReady = c.play
            ahead?.playing = keys[c.seq]
            ahead?.ask(c.trackId)
        } else {
            player.addMediaSource(source)
            // Only a fresh add decides whether to play: a next track reaching an idle or ended player goes on as it was.
            if (player.playbackState == Player.STATE_IDLE || player.playbackState == Player.STATE_ENDED) player.prepare()
        }
        gain()
    }
}
