package com.musicd.material.core

import org.json.JSONObject
import java.net.URLEncoder

/**
 * ANDROID AUTO'S LISTS (owner, 10 Dec: "A few options for safe easy and quick selection. A random album button which
 * just selects any album in my library at random would be cool"; the app's CarService). Two tabs, as few as will do:
 *  - Random: first [ANY], Random album (one tap: any album in the library, chosen as it is tapped), then Material's
 *    Random Releases ([COUNT] albums, Lyrion's albums sort:random, new each time the car looks);
 *  - Recently added: the [COUNT] albums Lyrion added last (sort:new).
 * A tap plays it on this phone, from the top (Lyrion's playlistcontrol, on the phone's own player). Each album is the
 * id the car hands back: "album:<Lyrion's album id>".
 */
object CarShelf {
    const val ROOT = "root"
    const val RANDOM = "random"
    const val NEW = "new"
    const val ANY = "any"
    const val COUNT = 20
    const val COVER_PX = 240

    /**
     * Who may browse the lists and play from them: Android Auto, a car's own media centre, the Google app (voice),
     * Android's media controls and the app itself; no other app.
     */
    fun mayBrowse(caller: String, self: String): Boolean = caller == self || caller in CALLERS
    private val CALLERS = setOf("com.google.android.projection.gearhead", "com.android.car.media", "com.google.android.carassistant",
        "com.google.android.googlequicksearchbox", "com.android.systemui", "com.google.android.autosimulator")

    /** The car's tabs, in order. */
    val TABS = listOf(RANDOM to "Random", NEW to "Recently added")

    data class Album(val id: String, val title: String, val artist: String, val cover: String?) {
        val mediaId get() = "album:$id"
    }

    /** Lyrion's query for a tab's albums (with their titles, artists and covers), or null: not a tab of albums. */
    fun query(tab: String, count: Int = COUNT): List<Any>? = when (tab) {
        RANDOM -> listOf("albums", 0, count, "sort:random", "tags:laj")
        NEW -> listOf("albums", 0, count, "sort:new", "tags:laj")
        else -> null
    }

    /** One album from the whole library, at random: what [ANY] plays. */
    val ONE_AT_RANDOM: List<Any> = listOf("albums", 0, 1, "sort:random", "tags:l")

    /**
     * Voice ("Hey Google, play … on MusicD Material"): the album [query] names, the first Lyrion finds; null: no words,
     * so an album at random ([ONE_AT_RANDOM]).
     */
    fun search(query: String?): List<Any>? = query?.trim()?.take(100)?.ifEmpty { null }?.let { listOf("albums", 0, 1, "search:$it", "tags:l") }

    /** Lyrion's albums_loop as the car's albums (an album without an id left out). */
    fun albums(result: JSONObject?): List<Album> {
        val a = result?.optJSONArray("albums_loop") ?: return emptyList()
        return (0 until a.length()).mapNotNull { a.optJSONObject(it) }.mapNotNull { j ->
            val id = j.opt("id")?.toString()?.takeIf { okId(it) } ?: return@mapNotNull null
            val art = j.opt("artwork_track_id")?.toString()?.takeIf { it.isNotEmpty() && it != "0" && it != "null" }
            Album(id, j.optString("album").ifEmpty { "Unknown album" }, j.optString("artist"), art)
        }
    }

    /** The album a car's id names, or null. */
    fun albumOf(mediaId: String): String? = mediaId.removePrefix("album:").takeIf { mediaId.startsWith("album:") && okId(it) }

    /** Lyrion's command playing an album on a player, from its first track, in place of its queue. */
    fun play(albumId: String): List<Any> = listOf("playlistcontrol", "cmd:load", "album_id:$albumId")

    /** An album's cover, sized for the car, on Lyrion. */
    fun coverPath(a: Album): String? = a.cover?.let { "/music/" + URLEncoder.encode(it, "UTF-8") + "/cover_${COVER_PX}x${COVER_PX}_o" }

    private fun okId(s: String) = s.isNotEmpty() && s.length <= 40 && s.all { it.isLetterOrDigit() || it == '-' || it == '_' }
}
