package com.musicd.material.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ServerTest {
    @Test fun typedAddresses() {
        assertEquals("http://192.168.1.5:9000", Server.base("192.168.1.5"))
        assertEquals("http://lyrion.local:9002", Server.base(" lyrion.local:9002 "))
        assertEquals("https://music.example.com:9000", Server.base("HTTPS://music.example.com/material/"))
        assertEquals("http://[fd00::1]:9000", Server.base("http://[fd00::1]"))
        assertNull(Server.base(""))
        assertNull(Server.base("ftp://x"))
        assertNull(Server.base("host:99999"))
        assertNull(Server.base("bad host"))
    }

    @Test fun materialAndItsLinks() {
        val u = Server.materialUrl("http://h:9000/", "02:4d:01:02:03:04")
        // Material takes appSettings and appQuit as written (it doesn't decode them, unlike player): encoded, its menu's
        // link would be "musicd-app%3A%2F%2Fsettings", a path on Lyrion (its 404), not the app's link.
        assertTrue(u.startsWith("http://h:9000/material/?appSettings=musicd-app://settings&appQuit=musicd-app://quit"))
        // nativeNpShareC: the share card's Copy hands the picture to the app (NativeReceiver.npShare), the WebView can't
        assertTrue(u.endsWith("&nativePlayer=1&nativeColors=1&nativeNpShareC=1&player=02%3A4d%3A01%3A02%3A03%3A04"))
        assertEquals(Server.Link.SETTINGS, Server.link("musicd-app://settings"))
        assertEquals(Server.Link.QUIT, Server.link("musicd-app://quit/"))
        assertEquals(Server.Link.NONE, Server.link("http://h:9000/material/"))
        assertTrue(Server.isMaterial("http://h:9000", "http://h:9000/jsonrpc.js"))
        assertFalse(Server.isMaterial("http://h:9000", "http://h:90001/"))
        assertFalse(Server.isMaterial("http://h:9000", "https://www.qobuz.com/"))
    }
}
