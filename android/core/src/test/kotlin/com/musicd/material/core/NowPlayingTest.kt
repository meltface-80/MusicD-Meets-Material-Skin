package com.musicd.material.core

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class NowPlayingTest {
    /** A real Lyrion's answer (9.x, a phone player, the second of two tracks; the run in the CHANGELOG). */
    private val real = """{"playlist_cur_index":"0","playlist_loop":[{"playlist index":0,"id":2,"title":"Tone-two","remote":"0",
        "duration":20,"album":"Tones","artist":"MusicD"}],"mixer volume":50,"mode":"play","playlist repeat":0,"time":0,
        "duration":20,"playlist_tracks":2}"""

    @Test fun readsLyrionsStatus() {
        val n = NowPlaying.parse(JSONObject(real))!!
        assertEquals("Tone-two", n.title); assertEquals("MusicD", n.artist); assertEquals("Tones", n.album)
        assertEquals(20_000L, n.durationMs); assertEquals(0L, n.positionMs)
        assertTrue(n.playing); assertTrue(n.canNext); assertTrue(n.canPrevious); assertNull(n.cover)
    }

    @Test fun nothingInThePlaylistIsNothing() {
        assertNull(NowPlaying.parse(null))
        assertNull(NowPlaying.parse(JSONObject("""{"mode":"stop","playlist_tracks":0}""")))
        assertNull(NowPlaying.parse(JSONObject("""{"mode":"stop","playlist_tracks":3}""")))
    }

    @Test fun theLastTrackHasNoNextUnlessItRepeats() {
        val last = JSONObject(real).put("playlist_cur_index", "1")
        assertFalse(NowPlaying.parse(last)!!.canNext)
        assertTrue(NowPlaying.parse(last.put("playlist repeat", 2))!!.canNext)
    }

    @Test fun positionAndDurationInMilliseconds() {
        val n = NowPlaying.parse(JSONObject(real).put("time", 12.3456).put("duration", 201.5).put("mode", "pause"))!!
        assertEquals(12_345L, n.positionMs); assertEquals(201_500L, n.durationMs); assertFalse(n.playing)
        // A stream: no duration at the top, none on the track; its own title when the track has none.
        val s = JSONObject("""{"playlist_cur_index":"0","playlist_tracks":1,"mode":"play","time":5,
            "playlist_loop":[{"remote_title":"Radio One","remote":1}]}""")
        val r = NowPlaying.parse(s)!!
        assertEquals("Radio One", r.title); assertEquals(0L, r.durationMs); assertEquals("", r.artist)
    }

    @Test fun nullsAreNotTheWordNull() {
        val n = NowPlaying.parse(JSONObject(real).put("playlist_loop", JSONArray().put(JSONObject().put("title", "T").put("artist", JSONObject.NULL))))!!
        assertEquals("", n.artist)
    }

    @Test fun coversComeThroughLyrion() {
        assertEquals("/music/4f1a2b3c/cover_512x512_o", NowPlaying.cover(JSONObject().put("coverid", "4f1a2b3c")))
        assertNull(NowPlaying.cover(JSONObject().put("coverid", "0")))
        assertEquals("/imageproxy/https%3A%2F%2Fexample.com%2Fa.jpg/image_512x512_o",
            NowPlaying.cover(JSONObject().put("artwork_url", "https://example.com/a.jpg")))
        assertEquals("/plugins/X/html/images/icon.png", NowPlaying.cover(JSONObject().put("artwork_url", "plugins/X/html/images/icon.png")))
        assertEquals("/html/images/radio.png", NowPlaying.cover(JSONObject().put("artwork_url", "/html/images/radio.png")))
    }

    /** A Qobuz track: Lyrion's status gives it a coverid (its negative remote id, with no picture: the radio mast) and
     *  the album's cover as artwork_url; the cover is what the lock screen shows, as Material does. */
    @Test fun aStreamedTrackShowsItsAlbumsCoverNotTheRadioMast() {
        val qobuz = JSONObject().put("coverid", "-180330032").put("artwork_url", "https://static.qobuz.com/images/covers/ab/cd/0724384112345_600.jpg")
        assertEquals("/imageproxy/https%3A%2F%2Fstatic.qobuz.com%2Fimages%2Fcovers%2Fab%2Fcd%2F0724384112345_600.jpg/image_512x512_o", NowPlaying.cover(qobuz))
        val parsed = NowPlaying.parse(JSONObject(real).put("playlist_loop", JSONArray().put(qobuz.put("title", "Enchanted").put("artist", "Delerium"))))!!
        assertEquals(NowPlaying.cover(qobuz), parsed.cover)
        // With no artwork_url, Lyrion's own answer for the remote id is all there is.
        assertEquals("/music/-180330032/cover_512x512_o", NowPlaying.cover(JSONObject().put("coverid", "-180330032")))
        // A library track: no artwork_url, its coverid.
        assertEquals("/music/4f1a2b3c/cover_512x512_o", NowPlaying.cover(JSONObject().put("coverid", "4f1a2b3c").put("artwork_url", JSONObject.NULL)))
    }

    @Test fun buttonsAsLyrionsCommands() {
        assertEquals(listOf("play"), NowPlaying.command("play"))
        assertEquals(listOf("pause", "1"), NowPlaying.command("pause"))
        assertEquals(listOf("playlist", "index", "+1"), NowPlaying.command("next"))
        assertEquals(listOf("playlist", "index", "-1"), NowPlaying.command("previous"))
        assertEquals(listOf("time", "61.500"), NowPlaying.command("seek", 61_500))
        assertEquals(listOf("time", "0.000"), NowPlaying.command("seek", -5))
        assertNull(NowPlaying.command("shuffle"))
        assertEquals("pause", NowPlaying.toggle(NowPlaying.parse(JSONObject(real))))
        assertEquals("play", NowPlaying.toggle(NowPlaying.parse(JSONObject(real).put("mode", "pause"))))
        assertEquals("play", NowPlaying.toggle(null))
    }

    @Test fun theRequestIsLyrionsJsonRpc() {
        val r = NowPlaying.request("02:4d:00:00:00:01", NowPlaying.STATUS)
        assertEquals("02:4d:00:00:00:01", r.getJSONArray("params").getString(0))
        assertEquals("slim.request", r.getString("method"))
        assertEquals("tags:aldcKN", r.getJSONArray("params").getJSONArray(1).getString(3))
    }

    @Test fun theSamePlayingTrackIsNotDrawnAgainAsItMoves() {
        val a = NowPlaying.parse(JSONObject(real).put("time", 3))!!
        val b = NowPlaying.parse(JSONObject(real).put("time", 9))!!
        assertEquals(a.shown, b.shown)
        val pa = NowPlaying.parse(JSONObject(real).put("time", 3).put("mode", "pause"))!!
        val pb = NowPlaying.parse(JSONObject(real).put("time", 9).put("mode", "pause"))!!
        assertNotEquals(pa.shown, pb.shown)
        assertNotEquals(a.shown, pa.shown)
    }
}
