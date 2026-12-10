package com.musicd.material.core

import org.json.JSONArray
import org.json.JSONObject
import java.net.URLEncoder

/**
 * What this phone's player plays, as Lyrion's `status` tells it, for the lock screen, the notification and the
 * headset's buttons. [mode] is Lyrion's: play, pause or stop. [cover] is a path on Lyrion (its own art, or a picture
 * from elsewhere through Lyrion's image proxy, so it comes the same way away from home), null when there is none.
 */
data class NowPlaying(
    val title: String, val artist: String, val album: String, val durationMs: Long, val positionMs: Long,
    val mode: String, val cover: String?, val canNext: Boolean, val canPrevious: Boolean,
) {
    val playing get() = mode == "play"
    /** What the screen shows: the same again isn't drawn twice (the position moves on its own while playing). */
    val shown get() = listOf(title, artist, album, durationMs, mode, cover, canNext, canPrevious, if (playing) null else positionMs).joinToString("|")

    companion object {
        const val COVER_PX = 512
        /** The tags asked for: a artist, l album, d duration, c coverid, K artwork_url, N a stream's own title. */
        val STATUS: List<Any> = listOf("status", "-", "1", "tags:aldcKN")

        /** Lyrion's JSON-RPC request for [command] on [playerId] (POSTed to /jsonrpc.js). */
        fun request(playerId: String, command: List<Any>): JSONObject =
            JSONObject().put("id", 1).put("method", "slim.request").put("params", JSONArray().put(playerId).put(JSONArray(command)))

        /** The phone's buttons as Lyrion's commands (`play` on a paused player resumes it); null: not one. */
        fun command(button: String, positionMs: Long = 0): List<Any>? = when (button) {
            "play" -> listOf("play")
            "pause" -> listOf("pause", "1")
            "next" -> listOf("playlist", "index", "+1")
            "previous" -> listOf("playlist", "index", "-1")
            "seek" -> listOf("time", "%.3f".format(java.util.Locale.ROOT, positionMs.coerceAtLeast(0) / 1000.0))
            else -> null
        }

        /** The button play/pause means now: pause while Lyrion plays, else play. */
        fun toggle(now: NowPlaying?): String = if (now?.playing == true) "pause" else "play"

        /** Lyrion's `status` result; null when the player has nothing in its playlist. */
        fun parse(result: JSONObject?): NowPlaying? {
            val r = result ?: return null
            val tracks = r.optInt("playlist_tracks", 0)
            val t = r.optJSONArray("playlist_loop")?.optJSONObject(0)
            if (tracks <= 0 || t == null) return null
            val index = r.optString("playlist_cur_index").toIntOrNull() ?: 0
            val title = t.str("title").ifEmpty { t.str("remote_title") }.ifEmpty { r.str("current_title") }
            val duration = (r.optDouble("duration", Double.NaN).takeIf { !it.isNaN() } ?: t.optDouble("duration", 0.0)) * 1000
            return NowPlaying(
                title = title, artist = t.str("artist"), album = t.str("album"),
                durationMs = duration.toLong().coerceAtLeast(0), positionMs = (r.optDouble("time", 0.0) * 1000).toLong().coerceAtLeast(0),
                mode = r.str("mode").ifEmpty { "stop" }, cover = cover(t),
                canNext = index + 1 < tracks || r.optInt("playlist repeat", 0) != 0, canPrevious = true,
            )
        }

        /**
         * The track's picture as a path on Lyrion, sized for the lock screen: its artwork_url first, then its coverid, as
         * Material picks it. A streamed track (Qobuz and the like) has a coverid too, its own negative id, but Lyrion has
         * no picture for that and answers with its radio mast; the album's cover is the artwork_url.
         */
        fun cover(t: JSONObject): String? {
            val url = t.str("artwork_url")
            if (url.startsWith("http://") || url.startsWith("https://")) return "/imageproxy/" + URLEncoder.encode(url, "UTF-8") + "/image_${COVER_PX}x${COVER_PX}_o"
            if (url.isNotEmpty()) return "/" + url.trimStart('/')
            val id = t.str("coverid")
            if (id.isNotEmpty() && id != "0") return "/music/" + URLEncoder.encode(id, "UTF-8") + "/cover_${COVER_PX}x${COVER_PX}_o"
            return null
        }

        private fun JSONObject.str(k: String): String = if (!has(k) || isNull(k)) "" else optString(k)
    }
}
