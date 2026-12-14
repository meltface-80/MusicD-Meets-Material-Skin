package com.musicd.material.core

import org.json.JSONObject

/*
 * AWAY FROM HOME (Mallard's PhoneTailscale and Route, the pure half): the phone runs the same Tailscale engine as the
 * plugin (libmusicdnet.so in the APK), signed in once with the owner's account; away, it forwards 127.0.0.1:[PORT] to
 * Lyrion's tailnet address, which the plugin says in /musicd/api/status ("tailscale").
 */
object Away {
    /** The phone-side port: not Mallard's 34390 nor Mandarin's 34500, so all three can be away on one phone. */
    const val PORT = 34391
    const val HOSTNAME = "musicd-material-phone"
    const val BASE = "http://127.0.0.1:$PORT"
    /** The engine stops itself after 150 s unused without a lease: the app renews one while it is wanted. */
    const val LEASE_S = 180
    const val RENEW_MS = 60_000L
    /** An engine that can't reach Lyrion is started afresh at most this often. */
    const val RESTART_MS = 180_000L

    /** The engine's forward target from Lyrion's tailnet address ("http://100.64.1.2:3390" → "100.64.1.2:3390"), or null. */
    fun target(address: String?): String? {
        val a = address?.trim()?.removePrefix("http://")?.trimEnd('/') ?: return null
        return if (Regex("^\\d{1,3}(\\.\\d{1,3}){3}:\\d{1,5}$").matches(a)) a else null
    }

    enum class Way { HOME, AWAY, NONE }

    /**
     * Which way to Lyrion: home when its own address answers; else away when the phone is signed in to Tailscale and
     * Lyrion's tailnet address is known (Mallard's: no switch of its own, signing the phone in is saying yes); else none
     * (the app says why).
     */
    fun way(homeAnswers: Boolean, signedIn: Boolean, target: String?): Way = when {
        homeAnswers -> Way.HOME
        signedIn && target != null -> Way.AWAY
        else -> Way.NONE
    }

    /** What the app says when there is no way, by what is missing. */
    fun why(installed: Boolean, signedIn: Boolean, target: String?): String = when {
        !installed -> "Lyrion isn't answering at home. Away from home needs a 64-bit phone: this one can't run the Tailscale engine."
        !signedIn -> "Lyrion isn't answering at home. To reach it from anywhere, sign this phone in to Tailscale: Settings → Away from home."
        target == null -> "Lyrion isn't answering at home, and it hasn't joined your tailnet yet: switch on its Tailscale in Settings → Away from home while at home."
        else -> "Lyrion can't be reached over Tailscale right now."
    }

    /** Home's misses in a row before the phone counts as away: at home on Wi-Fi, three (a blip isn't leaving); else one. */
    const val HOME_MISSES = 3
    const val MISS_GAP_MS = 1_000L

    /**
     * Whether home's address is worth asking (Mallard's Route): only over Wi-Fi or Ethernet, or a VPN that may lead
     * home. On mobile data alone it can't answer, so the phone is away at once, not after a knock's wait.
     */
    fun askHome(onWifi: Boolean, onVpn: Boolean): Boolean = onWifi || onVpn

    /**
     * Whether the phone is on Lyrion's own subnet (owner, 14 Dec: "when not on the same subnet as Lyrion server then it's
     * using the away from home feature. So if set to opus, then it does opus"): one of Lyrion's addresses [lyrion] inside
     * one of the phone's Wi-Fi or Ethernet addresses [links] (each with its prefix length). Only there is a track the file
     * itself; anywhere else, Lyrion reached through a VPN included, it comes in the form chosen for away.
     */
    fun sameSubnet(lyrion: List<ByteArray>, links: List<Pair<ByteArray, Int>>): Boolean =
        lyrion.any { ip -> links.any { (net, prefix) -> inPrefix(ip, net, prefix) } }

    /**
     * Where the phone is, for what goes with being away (the queue's handover, core Trip): [Way.HOME] on Lyrion's own
     * subnet ([local]: sameSubnet), whichever way it reaches Lyrion; [Way.AWAY] anywhere else Lyrion can be reached
     * ([way]), its home address answering through a VPN included; [Way.NONE] when it can't (owner, 14 Dec: "when not on
     * the same subnet as Lyrion server then it's using the away from home feature").
     */
    fun place(way: Way, local: Boolean): Way = when {
        way == Way.NONE -> Way.NONE
        local -> Way.HOME
        else -> Way.AWAY
    }

    private fun inPrefix(ip: ByteArray, net: ByteArray, prefix: Int): Boolean {
        if (ip.size != net.size || prefix < 1 || prefix > ip.size * 8) return false
        for (i in 0 until prefix / 8) if (ip[i] != net[i]) return false
        val rest = prefix % 8
        if (rest == 0) return true
        val mask = (0xFF shl (8 - rest)) and 0xFF
        return (ip[prefix / 8].toInt() and mask) == (net[prefix / 8].toInt() and mask)
    }

    /** How many knocks on home before deciding it doesn't answer: [HOME_MISSES] when at home on Wi-Fi, else one. */
    fun knocks(wasHome: Boolean, onWifi: Boolean): Int = if (wasHome && onWifi) HOME_MISSES else 1

    /**
     * Whether to keep Tailscale joined at home, ready (Mallard's warm standby): signed in, Lyrion's tailnet address
     * known, and the app on screen or the phone playing. Leaving home is then a switch, not a join.
     */
    fun warm(signedIn: Boolean, target: String?, onScreen: Boolean, playing: Boolean): Boolean =
        signedIn && target != null && (onScreen || playing)

    /**
     * Home asked again while the phone is on Wi-Fi and not home (owner, 10 Dec: "mobile data to WiFi took ages for the
     * home zones to appear again"): a Wi-Fi just joined may not carry the first knock. In [attempt] order: 3, 5, 10, 20
     * and 30 s, then every minute; null once about a quarter of an hour has passed (a Wi-Fi that isn't home's: not
     * knocked on for ever; the next network change starts again).
     */
    fun recheckMs(attempt: Int): Long? = when {
        attempt < 0 -> null
        attempt < RECHECK_S.size -> RECHECK_S[attempt] * 1000L
        attempt < RECHECK_S.size + 13 -> 60_000L
        else -> null
    }
    private val RECHECK_S = longArrayOf(3, 5, 10, 20, 30)

    fun mayRestart(now: Long, last: Long): Boolean = last == 0L || now - last >= RESTART_MS

    /**
     * Lyrion reached through the forward: the knock on /musicd/api/ping through 127.0.0.1:[PORT] found it answering, or
     * asking for its password (Material's page then asks the person). Not the engine's own /probe: that asks Mallard's
     * server's /api/ping, which Lyrion's gate (Listener.pm's paths) rightly refuses, so it always said no.
     */
    fun reached(knock: Login.Knock): Boolean = knock != Login.Knock.NONE

    /** What Settings → Away from home says the app is using now. */
    fun now(way: Way): String = when (way) {
        Way.HOME -> "At home"
        Way.AWAY -> "Away, through Tailscale"
        Way.NONE -> "Not connected to Lyrion"
    }
}

/** A Tailscale engine's status (the phone's or Lyrion's): [state] Tailscale's own, [authUrl] while a sign-in waits. */
data class EngineState(val state: String, val authUrl: String?, val dnsName: String?, val ips: List<String>, val error: String?) {
    val signedIn get() = state == "Running"

    val words: String get() = when (state) {
        "Running" -> "Signed in"
        "NeedsLogin" -> "Not signed in yet"
        "NeedsMachineAuth" -> "Waiting for approval in the Tailscale admin console"
        "", "NoState", "Stopped", "Starting" -> "Starting…"
        else -> state
    }

    /** Its own tailnet IPv4 address, once joined. */
    val address: String? get() = ips.firstOrNull { Regex("^\\d+\\.\\d+\\.\\d+\\.\\d+$").matches(it) }

    companion object {
        private fun JSONObject.text(k: String): String? = if (!has(k) || isNull(k)) null else optString(k).ifEmpty { null }
        fun parse(j: JSONObject) = EngineState(j.optString("state", ""), j.text("auth_url"), j.text("dns_name")?.removeSuffix("."),
            j.optJSONArray("ips")?.let { a -> (0 until a.length()).map { a.optString(it) } }.orEmpty(), j.text("error") ?: j.text("_error"))
    }
}
