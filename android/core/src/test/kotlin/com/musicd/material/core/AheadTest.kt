package com.musicd.material.core

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AheadTest {
    private fun add(json: String) = RelayCommand.parse(json)!!

    @Test fun theAddNamesItsTrack() {
        // As Relay.pm sends it for a phone that keeps tracks ahead.
        val c = add("""{"cmd":"add","seq":7,"mime":"audio/flac","fresh":true,"play":true,"gain_db":null,"track_id":"42","start_ms":61500,"ready":true,"form":"opus128"}""")
        assertEquals("42", c.trackId); assertEquals(61_500L, c.startMs); assertTrue(c.ready); assertEquals("opus128", c.form)
        val bytes = add("""{"cmd":"add","seq":8,"mime":"audio/flac","track_id":null,"start_ms":0,"ready":false}""")
        assertNull(bytes.trackId); assertNull(bytes.form); assertFalse(bytes.ready)
        assertEquals("42", add("""{"cmd":"add","seq":9,"track_id":42}""").trackId)   // a number is an id too
        assertNull(add("""{"cmd":"add","seq":9,"track_id":"../42"}""").trackId)
        assertNull(add("""{"cmd":"add","seq":9,"track_id":"4","form":"wav"}""").form)
    }

    @Test fun keysAndFiles() {
        assertEquals("t42:orig", CachePlan.key("42", null))
        assertEquals("t42:opus96", CachePlan.key("42", "opus96"))
        assertEquals("t42_opus96", CachePlan.fileName("t42:opus96"))
        assertNull(CachePlan.fileName("t42:../x")); assertNull(CachePlan.fileName("x42:orig")); assertNull(CachePlan.fileName("t4/2:orig"))
        assertEquals(5, CachePlan.count(7)); assertEquals(10, CachePlan.count(10)); assertEquals(2, CachePlan.sizeGb(3))
    }

    @Test fun whatToFetch() {
        val held = setOf("t2:opus")
        assertEquals(listOf("3", "4"), CachePlan.toFetch(listOf("2", "3", "3", "4"), "opus", held::contains))
        assertEquals("on Lyrion's subnet, only the file will do", listOf("2"), CachePlan.toFetch(listOf("2"), null, held::contains))
        // Away, a track held in any form isn't fetched again (owner, 14 Dec: the FLACs from home play on).
        val home = setOf("t2:orig", "t3:opus", "t4:orig")
        assertEquals(listOf("5"), CachePlan.toFetch(listOf("2", "3", "4", "5"), "opus96", home::contains))
        assertEquals(setOf("t2:orig", "t3:opus", "t4:orig", "t5:opus96"), CachePlan.keep(listOf("2", "3", "4", "5"), "opus96", home::contains))
        assertEquals(setOf("t2:orig", "t3:orig"), CachePlan.keep(listOf("2", "3"), null, home::contains))
    }

    @Test fun theFileFirstFromTheCache() {
        val both = setOf("t42:orig", "t42:opus96", "t43:opus", "t43:opus128")
        assertEquals("t42:orig", CachePlan.heldKey("42", "opus96", both::contains))
        assertEquals("the best Opus held", "t43:opus", CachePlan.heldKey("43", "opus96", both::contains))
        assertEquals("on Lyrion's subnet, an Opus held isn't played", null, CachePlan.heldKey("43", null, both::contains))
        assertEquals("t42:orig", CachePlan.heldKey("42", null, both::contains))
    }

    @Test fun trimmedLeastRecentlyUsedFirstNeverWhatPlays() {
        val kept = listOf(CachePlan.Kept("a", 100, 1), CachePlan.Kept("b", 100, 2), CachePlan.Kept("c", 100, 3), CachePlan.Kept("d", 100, 4))
        assertEquals(listOf("a", "b"), CachePlan.trim(kept, 200, emptySet()))
        assertEquals(listOf("b", "c"), CachePlan.trim(kept, 200, setOf("a")))
        assertEquals(emptyList<String>(), CachePlan.trim(kept, 400, emptySet()))
    }

    @Test fun whereATrackPlaysFrom() {
        val ready = add("""{"cmd":"add","seq":1,"track_id":"42","ready":true,"form":"opus128"}""")
        val notReady = add("""{"cmd":"add","seq":1,"track_id":"42","ready":false,"form":"opus128"}""")
        val none = add("""{"cmd":"add","seq":1}""")
        assertEquals(TrackSource.Cache("t42:opus"), TrackSource.of(ready, "opus", setOf("t42:opus128", "t42:opus")::contains))
        assertEquals(TrackSource.Cache("t42:orig"), TrackSource.of(ready, "opus96", setOf("t42:opus96", "t42:orig")::contains))
        assertEquals("on Lyrion's subnet the Opus held isn't played", TrackSource.Bytes, TrackSource.of(notReady, null, setOf("t42:opus")::contains))
        assertEquals(TrackSource.Cache("t42:opus"), TrackSource.of(notReady, "opus", setOf("t42:opus")::contains))
        assertEquals(TrackSource.Cache("t42:orig"), TrackSource.of(notReady, "opus", setOf("t42:orig")::contains))
        assertEquals(TrackSource.ById("42", "opus128"), TrackSource.of(ready, "opus128", emptySet<String>()::contains))
        assertEquals(TrackSource.Bytes, TrackSource.of(notReady, "opus", emptySet<String>()::contains))
        assertEquals(TrackSource.Bytes, TrackSource.of(none, null, { true }))
    }

    @Test fun byIdAlwaysInThePhonesOwnForm() {
        // The plugin still holds the form asked at home (the file) for a phone now away with Opus 96 (owner, 14 Dec:
        // 24/96 FLAC over mobile data): the phone's Opus 96 is fetched by id, never the file.
        val homeAsk = add("""{"cmd":"add","seq":1,"track_id":"42","ready":true,"form":"orig"}""")
        val src = TrackSource.of(homeAsk, "opus96", emptySet<String>()::contains)
        assertEquals(TrackSource.ById("42", "opus96"), src)
        assertEquals("/musicd/api/phone/file?id=42&q=opus&kbps=96", PhoneStream.filePath("42", (src as TrackSource.ById).form))
        // Another Opus than the phone's: the phone's.
        val ready128 = add("""{"cmd":"add","seq":1,"track_id":"42","ready":true,"form":"opus128"}""")
        assertEquals(TrackSource.ById("42", "opus"), TrackSource.of(ready128, "opus", emptySet<String>()::contains))
        // Back on Lyrion's subnet, the plugin still on Opus: the file itself.
        val awayAsk = add("""{"cmd":"add","seq":1,"track_id":"42","ready":true,"form":"opus96"}""")
        assertEquals(TrackSource.ById("42", "orig"), TrackSource.of(awayAsk, null, emptySet<String>()::contains))
        // What the phone holds whole is played from its cache, whatever its form: nothing fetched.
        assertEquals(TrackSource.Cache("t42:orig"), TrackSource.of(homeAsk, "opus96", setOf("t42:orig")::contains))
    }

    @Test fun byIdFromItsStartWhenThePluginStreams() {
        // Mallard's: every library track by its id from its start — the plugin sends it as it is made (PhoneStream.pm).
        val notReady = add("""{"cmd":"add","seq":1,"track_id":"42","ready":false,"form":"orig"}""")
        val partWay = add("""{"cmd":"add","seq":1,"track_id":"42","start_ms":61500,"ready":false,"form":"opus96"}""")
        val partWayReady = add("""{"cmd":"add","seq":1,"track_id":"42","start_ms":61500,"ready":true,"form":"opus96"}""")
        val none = emptySet<String>()::contains
        assertEquals(TrackSource.ById("42", "opus96"), TrackSource.of(notReady, "opus96", none, streams = true))
        assertEquals("at home: the file itself, by its id", TrackSource.ById("42", "orig"), TrackSource.of(notReady, null, none, streams = true))
        assertEquals("part-way, not made whole: nothing to seek in, the bytes", TrackSource.Bytes, TrackSource.of(partWay, "opus96", none, streams = true))
        assertEquals(TrackSource.ById("42", "opus96"), TrackSource.of(partWayReady, "opus96", none, streams = true))
        assertEquals("an older plugin (it didn't say it streams): the bytes", TrackSource.Bytes, TrackSource.of(notReady, "opus96", none))
        assertEquals(TrackSource.Cache("t42:opus96"), TrackSource.of(partWay, "opus96", setOf("t42:opus96")::contains, streams = true))
    }

    @Test fun thePlayingTrackFirst() {
        assertTrue(CachePlan.aheadWaits(false, true, true, 60_000))     // the player waits for data: they wait
        assertTrue(CachePlan.aheadWaits(false, true, false, 0))
        assertTrue(CachePlan.aheadWaits(true, false, true, 29_999))     // waiting: until 30 s is held
        assertFalse(CachePlan.aheadWaits(true, false, true, 30_000))
        assertFalse(CachePlan.aheadWaits(false, false, true, 10_000))   // on their way: until under 10 s
        assertTrue(CachePlan.aheadWaits(false, false, true, 9_999))
        assertFalse(CachePlan.aheadWaits(true, false, false, 0))        // the player fetching nothing: they go
        assertFalse(CachePlan.aheadWaits(false, false, false, 0))
    }

    @Test fun aPausedLossIsKept() {
        assertTrue(PausedLoss.keep(2001, playing = false))    // the connection failed while paused: kept
        assertTrue(PausedLoss.keep(2004, playing = false))    // an HTTP error from where it was
        assertFalse(PausedLoss.keep(2001, playing = true))    // playing: skipped and told, as ever
        assertFalse(PausedLoss.keep(3001, playing = false))   // the file itself is bad: not the network's
        assertFalse(PausedLoss.keep(1000, playing = false))
    }

    @Test fun thePlayingTrackKept() {
        assertEquals("t42:opus96", PlayKeep.keyOf(PhoneStream.filePath("42", "opus96")))
        assertEquals("t42:opus", PlayKeep.keyOf(PhoneStream.filePath("42", "opus")))
        assertEquals("t42:orig", PlayKeep.keyOf(PhoneStream.filePath("42", null)))
        assertNull(PlayKeep.keyOf(PhoneStream.trackPath("p", 3, "opus")))   // the player's bytes: not a library file's
        assertNull(PlayKeep.keyOf("/musicd/api/phone/file?id=42&q=opus&kbps=64"))
        assertNull(PlayKeep.keyOf("/musicd/api/phone/file?id=../42"))
        assertEquals(0L, PlayKeep.skipAt(0, 0))           // from its start
        assertEquals(4096L, PlayKeep.skipAt(0, 4096))     // opened again from the start: what is kept skipped
        assertEquals(0L, PlayKeep.skipAt(4096, 4096))     // on from where it stopped
        assertEquals(-1L, PlayKeep.skipAt(900_000, 4096)) // a look at its end: not kept this time
    }

    @Test fun playingOnInLyrionsOrder() {
        val order = listOf("5", "6", "7")
        val held = setOf("5", "6", "7")::contains
        assertEquals("5", OfflineQueue.next(order, "4", "4", held))   // the one asked at: the first of the order
        assertEquals("6", OfflineQueue.next(order, "4", "5", held))
        assertNull(OfflineQueue.next(order, "4", "7", held))           // the end of what was asked
        assertNull(OfflineQueue.next(order, "4", "9", held))           // not in it
        assertNull(OfflineQueue.next(order, "4", null, held))
        assertNull(OfflineQueue.next(order, "4", "5", setOf("7")::contains))   // 6 not held: never skipped to 7
    }

    @Test fun theSamePlayingWhenBack() {
        assertTrue(OfflineQueue.same("5", 40_000, "5", 42_000))
        assertFalse(OfflineQueue.same("5", 40_000, "5", 60_000))
        assertFalse(OfflineQueue.same("5", 40_000, "6", 40_000))
        assertFalse(OfflineQueue.same(null, 0, "5", 0))
    }

    @Test fun thePluginsAnswer() {
        // As ApiPhone.pm answers (a real Lyrion's, the run in the CHANGELOG), with a streaming one playing: not named.
        val a = AheadAnswer.parse(JSONObject("""{"tracks":[{"id":"2","title":"Tone-two","artist":"MusicD","album":"Tones"},
            {"id":"4","title":"Tone-one","artist":null}],"playing":{"id":"3","title":"Tone-two","artist":"MusicD","album":"Tones"}}"""))
        assertEquals(listOf("2", "4"), a.ids); assertEquals("3", a.playing)
        assertEquals(AheadAnswer.Names("Tone-two", "MusicD", "Tones"), a.names["3"])
        assertEquals("", a.names["4"]!!.artist)
        val none = AheadAnswer.parse(JSONObject("""{"tracks":[{"id":"../x"}],"playing":null}"""))
        assertEquals(emptyList<String>(), none.ids); assertNull(none.playing)
        assertEquals(emptyList<String>(), AheadAnswer.parse(null).ids)
    }

    @Test fun thePaths() {
        assertEquals("/musicd/api/phone/ahead?player_id=02%3A4d%3A00%3A00%3A00%3A01&count=5&q=opus&kbps=128",
            PhoneStream.aheadPath("02:4d:00:00:00:01", 5, "opus128"))
        assertEquals("/musicd/api/phone/ahead?player_id=p&count=10&q=opus&kbps=96&have=2,3",
            PhoneStream.aheadPath("p", 10, "opus96", listOf("2", "3", "2", "../4")))
        assertEquals("/musicd/api/phone/file?id=42", PhoneStream.filePath("42", "orig"))
        assertEquals("/musicd/api/phone/file?id=42&q=opus", PhoneStream.filePath("42", "opus"))
        assertEquals(JSONObject().length(), 0)
    }
}
