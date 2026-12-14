package com.musicd.material.core

import org.json.JSONObject
import java.net.URLEncoder

/*
 * This phone as one of Lyrion's players (the plugin's Phones.pm and Relay.pm; Mallard's PhonePlayer.kt, its relay half):
 * the phone says hello, the plugin runs its player, Lyrion streams it each track, and the phone plays each track it is
 * told of, one item per track, reporting back (started, where it is, the end). Each track is the file itself
 * (bit-perfect: on Lyrion's own subnet always) or, anywhere else with Opus chosen, its Opus at 256, 128 or 96 kbps, made
 * by the plugin's helper and played at 24-bit/48 kHz.
 */
object PhoneStream {
    /** How this phone's tracks come away from home (Settings → This phone): its value and its words. */
    val QUALITIES = listOf("opus" to "Opus 256 kbps", "opus128" to "Opus 128 kbps", "opus96" to "Opus 96 kbps", "exact" to "Bit-perfect")
    const val DEFAULT = "opus"

    fun quality(v: String?): String = if (QUALITIES.any { it.first == v }) v!! else DEFAULT
    /**
     * The form a track queued now comes in: an Opus form [away] (off Lyrion's own subnet: Away.sameSubnet) with Opus
     * chosen, else null (the file itself).
     */
    fun opus(away: Boolean, q: String?): String? = quality(q).takeIf { away && it != "exact" }
    /** The request's form: nothing for the file, `&q=opus[&kbps=128|96]` for its Opus (the plugin's Opus::kbpsOf). */
    fun query(form: String?): String {
        if (form == null) return ""
        val k = form.removePrefix("opus")
        return "&q=opus" + if (k == "128" || k == "96") "&kbps=$k" else ""
    }
    fun eventsPath(playerId: String) = "/musicd/api/phone/events?player_id=" + enc(playerId)
    fun trackPath(playerId: String, seq: Int, form: String?) = "/musicd/api/phone/track?player_id=" + enc(playerId) + "&seq=" + seq + query(form)
    /**
     * The plugin's tracks kept ahead (PhoneFiles.pm): the next [count] after the playing one, kept in [form]; those the
     * phone already holds ([have], track ids) aren't made by the plugin.
     */
    fun aheadPath(playerId: String, count: Int, form: String?, have: List<String> = emptyList()) =
        "/musicd/api/phone/ahead?player_id=" + enc(playerId) + "&count=" + count + query(form) +
            have.filter { TrackSource.okId(it) }.distinct().takeIf { it.isNotEmpty() }?.joinToString(",", "&have=").orEmpty()
    /** Library track [trackId] in [form] (null or "orig": the file itself). */
    fun filePath(trackId: String, form: String?) = "/musicd/api/phone/file?id=" + enc(trackId) + query(form?.takeIf { it != "orig" })
    private fun enc(s: String) = URLEncoder.encode(s, "UTF-8")
}

/**
 * A command from the plugin's relay player (its event channel):
 *   add      a track: [seq], its [mime]; [fresh] the first of a new start (what was queued goes), [play] start at once,
 *            [gainDb] Lyrion's ReplayGain for it (null: none)
 *   drop     the queued track [seq] let go
 *   stop / pause / resume
 *   say      words for the person ([text]): Lyrion sent no audio, and why
 *   volume   another device moved this phone's volume: [level] 0–100, or [delta] steps, and/or [mute]
 *   limit    this phone's player's maximum volume [max], 0–100 (100: none)
 */
data class RelayCommand(
    val cmd: String, val seq: Int = 0, val mime: String = "", val fresh: Boolean = false, val play: Boolean = false,
    val gainDb: Double? = null, val text: String = "", val level: Int? = null, val delta: Int = 0, val mute: Boolean? = null,
    val max: Int? = null,
    /** An add's library track (PhoneFiles.pm identify), [startMs] into it; [ready]: the plugin holds it whole in [form]. */
    val trackId: String? = null, val startMs: Long = 0, val ready: Boolean = false, val form: String? = null,
) {
    companion object {
        private val KNOWN = setOf("add", "drop", "stop", "pause", "resume", "say", "volume", "limit")

        /** A data line's JSON, or null for anything that isn't a command the phone knows. */
        fun parse(json: String): RelayCommand? {
            val j = runCatching { JSONObject(json) }.getOrNull() ?: return null
            val cmd = j.optString("cmd")
            if (cmd !in KNOWN) return null
            return when (cmd) {
                "add", "drop" -> if (j.optInt("seq", 0) <= 0) null else RelayCommand(cmd, j.optInt("seq"), j.optString("mime"),
                    j.optBoolean("fresh"), j.optBoolean("play"), if (!j.has("gain_db") || j.isNull("gain_db")) null else j.optDouble("gain_db"),
                    trackId = j.opt("track_id")?.toString()?.takeIf { TrackSource.okId(it) },
                    startMs = j.optLong("start_ms", 0).coerceAtLeast(0), ready = j.optBoolean("ready"),
                    form = j.optString("form").takeIf { TrackSource.okForm(it) })
                "say" -> j.optString("text").trim().takeIf { it.isNotEmpty() }?.let { RelayCommand("say", text = it) }
                "limit" -> j.optDouble("max", Double.NaN).takeIf { !it.isNaN() }?.let { RelayCommand("limit", max = Math.round(it).toInt().coerceIn(0, 100)) }
                "volume" -> volume(j)
                else -> RelayCommand(cmd)
            }
        }

        private fun volume(j: JSONObject): RelayCommand? {
            val level = if (j.has("value") && !j.isNull("value")) j.optDouble("value", Double.NaN).takeIf { !it.isNaN() }?.let { Math.round(it).toInt().coerceIn(0, 100) } else null
            val delta = if (j.has("relative") && !j.isNull("relative")) Math.round(j.optDouble("relative", 0.0)).toInt() else 0
            val mute = if (j.has("mute") && !j.isNull("mute")) j.optBoolean("mute") else null
            if (level == null && delta == 0 && mute == null) return null
            return RelayCommand("volume", level = level, delta = delta, mute = mute)
        }
    }
}

/** The phone's own volume as a report says it: [level] 0–100 (null when it can't be changed), [muted]. */
data class PhoneLevel(val level: Int?, val muted: Boolean)

object PhoneReport {
    /** /musicd/api/phone/report's body: [ev] started / pos / drained / failed, of track [seq], [ms] into it. */
    fun body(playerId: String, ev: String, seq: Int, ms: Long, playing: Boolean, form: String? = null, volume: PhoneLevel? = null): JSONObject =
        JSONObject().put("player_id", playerId).put("ev", ev).put("seq", seq).put("ms", ms).put("playing", playing).apply {
            if (form != null) put("form", form)
            if (volume != null) { put("volume", volume.level ?: JSONObject.NULL); put("muted", volume.muted) }
        }

    /** A note for Lyrion's log (what the phone's player saw), at most 400 characters. */
    fun note(playerId: String, text: String): JSONObject = JSONObject().put("player_id", playerId).put("ev", "note").put("text", text.take(400))

    /** Lyrion's ReplayGain in dB as the player's volume, 0–1: a gain above 0 dB is held at 1 (never louder than the file). */
    fun gainVolume(db: Double?): Float = if (db == null || db.isNaN()) 1f else Math.pow(10.0, db / 20.0).coerceIn(0.0, 1.0).toFloat()

    /** A level held to the maximum volume [cap]: what the phone sets. */
    fun capped(level: Int, cap: Int): Int = level.coerceIn(0, cap.coerceIn(0, 100))
}
