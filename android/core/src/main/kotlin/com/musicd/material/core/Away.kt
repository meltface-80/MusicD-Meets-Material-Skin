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
