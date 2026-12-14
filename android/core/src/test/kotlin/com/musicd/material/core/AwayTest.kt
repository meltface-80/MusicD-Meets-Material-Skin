package com.musicd.material.core

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AwayTest {
    @Test fun lyrionsOwnSubnet() {
        fun ip(s: String) = java.net.InetAddress.getByName(s).address
        val home = listOf(ip("192.168.1.20") to 24, ip("fe80::1") to 64)
        assertTrue(Away.sameSubnet(listOf(ip("192.168.1.10")), home))
        assertTrue(Away.sameSubnet(listOf(ip("fe80::abcd")), home))
        assertFalse("another subnet", Away.sameSubnet(listOf(ip("192.168.2.10")), home))
        assertFalse("its tailnet address, through a VPN", Away.sameSubnet(listOf(ip("100.101.102.103")), home))
        assertFalse("not on Wi-Fi or Ethernet", Away.sameSubnet(listOf(ip("192.168.1.10")), emptyList()))
        assertFalse("no address for Lyrion", Away.sameSubnet(emptyList(), home))
        assertTrue("a prefix inside a byte", Away.sameSubnet(listOf(ip("10.0.0.130")), listOf(ip("10.0.0.129") to 25)))
        assertFalse("just outside it", Away.sameSubnet(listOf(ip("10.0.0.127")), listOf(ip("10.0.0.129") to 25)))
        assertFalse("a prefix of 0 is no subnet", Away.sameSubnet(listOf(ip("8.8.8.8")), listOf(ip("192.168.1.20") to 0)))
        assertTrue("any of its addresses", Away.sameSubnet(listOf(ip("100.1.1.1"), ip("192.168.1.30")), home))
    }

    @Test fun wherePhoneIsForTheQueue() {
        assertEquals(Away.Way.HOME, Away.place(Away.Way.HOME, true))
        assertEquals("home's address through a VPN, off its subnet: away", Away.Way.AWAY, Away.place(Away.Way.HOME, false))
        assertEquals(Away.Way.AWAY, Away.place(Away.Way.AWAY, false))
        assertEquals("on its subnet, through Tailscale: home", Away.Way.HOME, Away.place(Away.Way.AWAY, true))
        assertEquals(Away.Way.NONE, Away.place(Away.Way.NONE, true))
        assertEquals(Away.Way.NONE, Away.place(Away.Way.NONE, false))
    }

    @Test fun targets() {
        assertEquals("100.64.1.2:3390", Away.target("http://100.64.1.2:3390/"))
        assertNull(Away.target("http://lyrion.tail1234.ts.net:3390"))   // the engine forwards to an address, not a name
        assertNull(Away.target(null))
    }

    @Test fun theWay() {
        assertEquals(Away.Way.HOME, Away.way(true, true, "100.64.1.2:3390"))
        assertEquals(Away.Way.HOME, Away.way(true, false, null))
        // Signed in is saying yes (Mallard's): away whenever home doesn't answer and Lyrion's tailnet address is known.
        assertEquals(Away.Way.AWAY, Away.way(false, true, "100.64.1.2:3390"))
        assertEquals(Away.Way.NONE, Away.way(false, false, "100.64.1.2:3390"))
        assertEquals(Away.Way.NONE, Away.way(false, true, null))
        assertTrue(Away.why(true, false, null).contains("sign this phone in"))
        assertTrue(Away.why(false, false, null).contains("64-bit"))
        assertTrue(Away.why(true, true, null).contains("hasn't joined your tailnet"))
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

    @Test fun reachedThroughTheForward() {
        // the knock on /musicd/api/ping through the forward: an answer, or Lyrion asking for its password, is Lyrion
        assertTrue(Away.reached(Login.knock(200, true)))
        assertTrue(Away.reached(Login.knock(401, false)))
        // a refusal (the gate's 403, as Mallard's /api/ping always got), no answer, or not the plugin: not reached
        assertFalse(Away.reached(Login.knock(403, false)))
        assertFalse(Away.reached(Login.knock(null, false)))
        assertFalse(Away.reached(Login.knock(200, false)))
    }

    @Test fun nowSaysWhichWay() {
        assertEquals("At home", Away.now(Away.Way.HOME))
        assertEquals("Away, through Tailscale", Away.now(Away.Way.AWAY))
        assertEquals("Not connected to Lyrion", Away.now(Away.Way.NONE))
    }

    @Test fun onMobileDataAloneHomeIsNotAsked() {
        assertFalse(Away.askHome(onWifi = false, onVpn = false))
        assertTrue(Away.askHome(onWifi = true, onVpn = false))
        assertTrue(Away.askHome(onWifi = false, onVpn = true))
    }

    @Test fun aBlipOnHomeWifiIsNotLeaving() {
        assertEquals(Away.HOME_MISSES, Away.knocks(wasHome = true, onWifi = true))
        assertEquals(1, Away.knocks(wasHome = false, onWifi = true))
        assertEquals(1, Away.knocks(wasHome = true, onWifi = false))
    }

    @Test fun tailscaleIsKeptReadyAtHomeOnlyWhileWanted() {
        assertTrue(Away.warm(true, "100.64.0.2:3390", onScreen = true, playing = false))
        assertTrue(Away.warm(true, "100.64.0.2:3390", onScreen = false, playing = true))
        assertFalse(Away.warm(true, "100.64.0.2:3390", onScreen = false, playing = false))
        assertFalse(Away.warm(false, "100.64.0.2:3390", onScreen = true, playing = true))
        assertFalse(Away.warm(true, null, onScreen = true, playing = true))
    }

    @Test fun homeIsAskedAgainOnWifiForAQuarterOfAnHour() {
        assertEquals(listOf(3_000L, 5_000L, 10_000L, 20_000L, 30_000L, 60_000L), (0..5).map { Away.recheckMs(it) })
        val all = generateSequence(0) { it + 1 }.map { Away.recheckMs(it) }.takeWhile { it != null }.toList()
        assertEquals(18, all.size)
        assertTrue(all.sumOf { it!! } in 13 * 60_000L..16 * 60_000L)
        assertNull(Away.recheckMs(18))
    }
}
