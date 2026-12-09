package com.musicd.material.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RelayTest {
    @Test fun anAdd() {
        val c = RelayCommand.parse("""{"cmd":"add","seq":7,"mime":"audio/flac","fresh":true,"play":true,"gain_db":-6.5,"track_id":"12"}""")!!
        assertEquals(RelayCommand("add", 7, "audio/flac", fresh = true, play = true, gainDb = -6.5, trackId = "12"), c)
        assertNull(RelayCommand.parse("""{"cmd":"add","seq":3,"gain_db":null}""")!!.gainDb)
    }

    @Test fun refusedCommands() {
        assertNull(RelayCommand.parse("""{"cmd":"add","seq":0}"""))     // no track
        assertNull(RelayCommand.parse("""{"cmd":"drop"}"""))
        assertNull(RelayCommand.parse("""{"cmd":"explode"}"""))
        assertNull(RelayCommand.parse("not json"))
        assertNull(RelayCommand.parse("""{"cmd":"say","text":"  "}"""))
        assertNull(RelayCommand.parse("""{"cmd":"volume"}"""))
    }

    @Test fun volumeAndLimit() {
        assertEquals(RelayCommand("volume", level = 100), RelayCommand.parse("""{"cmd":"volume","value":140}"""))
        assertEquals(RelayCommand("volume", delta = -2, mute = true), RelayCommand.parse("""{"cmd":"volume","relative":-2,"mute":true}"""))
        assertEquals(RelayCommand("limit", max = 60), RelayCommand.parse("""{"cmd":"limit","max":60.4}"""))
        assertEquals(RelayCommand("pause"), RelayCommand.parse("""{"cmd":"pause"}"""))
        assertEquals("Lyrion sent no audio", RelayCommand.parse("""{"cmd":"say","text":" Lyrion sent no audio "}""")!!.text)
    }

    // The forms the plugin's Opus::kbpsOf reads: q=opus, kbps 128 or 96, else 256; the file itself asks nothing.
    @Test fun forms() {
        assertNull(PhoneStream.opus(false, "opus"))           // at home: always the file
        assertNull(PhoneStream.opus(true, "exact"))
        assertEquals("opus128", PhoneStream.opus(true, "opus128"))
        assertEquals("opus", PhoneStream.opus(true, "flac"))   // not a quality: the default
        assertEquals("", PhoneStream.query(null))
        assertEquals("&q=opus", PhoneStream.query("opus"))
        assertEquals("&q=opus&kbps=96", PhoneStream.query("opus96"))
        assertEquals("/musicd/api/phone/track?player_id=02%3A4d%3A01%3A02%3A03%3A04&seq=5&q=opus&kbps=128",
            PhoneStream.trackPath("02:4d:01:02:03:04", 5, "opus128"))
        assertEquals("/musicd/api/phone/events?player_id=02%3A4d%3A01%3A02%3A03%3A04", PhoneStream.eventsPath("02:4d:01:02:03:04"))
    }

    @Test fun reports() {
        val b = PhoneReport.body("p", "started", 3, 0, true, "opus", PhoneLevel(null, false))
        assertEquals("started", b.getString("ev"))
        assertTrue(b.isNull("volume"))                         // a level the phone can't change
        assertEquals("opus", b.getString("form"))
        assertEquals(400, PhoneReport.note("p", "x".repeat(900)).getString("text").length)
    }

    @Test fun gainAndCap() {
        assertEquals(1f, PhoneReport.gainVolume(null))
        assertEquals(1f, PhoneReport.gainVolume(4.0))         // never louder than the file
        assertEquals(0.5f, PhoneReport.gainVolume(-6.0206), 0.001f)
        assertEquals(60, PhoneReport.capped(85, 60))
        assertEquals(40, PhoneReport.capped(40, 60))
        assertEquals(0, PhoneReport.capped(-5, 100))
    }
}
