package com.musicd.material.core

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AwayTest {
    @Test fun targets() {
        assertEquals("100.64.1.2:3390", Away.target("http://100.64.1.2:3390/"))
        assertNull(Away.target("http://lyrion.tail1234.ts.net:3390"))   // the engine forwards to an address, not a name
        assertNull(Away.target(null))
    }

    @Test fun theWay() {
        assertEquals(Away.Way.HOME, Away.way(true, true, true, "100.64.1.2:3390"))
        assertEquals(Away.Way.AWAY, Away.way(false, true, true, "100.64.1.2:3390"))
        assertEquals(Away.Way.NONE, Away.way(false, false, true, "100.64.1.2:3390"))
        assertEquals(Away.Way.NONE, Away.way(false, true, false, "100.64.1.2:3390"))
        assertEquals(Away.Way.NONE, Away.way(false, true, true, null))
        assertTrue(Away.why(true, true, false, null).contains("Sign this phone in"))
    }

    @Test fun restarts() {
        assertTrue(Away.mayRestart(1000, 0))
        assertFalse(Away.mayRestart(100_000, 1000))
        assertTrue(Away.mayRestart(181_000, 1000))
    }

    @Test fun engineState() {
        val s = EngineState.parse(JSONObject("""{"state":"Running","dns_name":"musicd-material-phone.tail.ts.net.","ips":["fd7a::1","100.70.1.2"],"auth_url":null}"""))
        assertTrue(s.signedIn)
        assertEquals("100.70.1.2", s.address)
        assertEquals("musicd-material-phone.tail.ts.net", s.dnsName)
        assertNull(s.authUrl)
        assertEquals("Not signed in yet", EngineState.parse(JSONObject("""{"state":"NeedsLogin","auth_url":"https://login.tailscale.com/a/x"}""")).words)
    }
}
