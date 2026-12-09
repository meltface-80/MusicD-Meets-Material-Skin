package com.musicd.material.core

import java.net.URI
import java.util.Base64

/**
 * Lyrion's username and password, when Lyrion has one (Lyrion → Settings → Advanced → Security): then it asks for them
 * on every request, the plugin's routes and Material's pages alike, at home and through the tailnet. The app sends them
 * as HTTP Basic, and only to its own Lyrion.
 */
object Login {
    /** What a knock on Lyrion's door found: the plugin answering, Lyrion asking for its password, or nothing. */
    enum class Knock { ANSWERS, LOGIN, NONE }

    /** The knock from Lyrion's answer to /musicd/api/ping: its HTTP code (null: no answer) and whether it said ok. */
    fun knock(code: Int?, ok: Boolean): Knock = when {
        code == 401 -> Knock.LOGIN
        code == 200 && ok -> Knock.ANSWERS
        else -> Knock.NONE
    }

    /** A username Basic can carry: not empty, no colon (the colon ends it), no line breaks. */
    fun okUser(user: String?): Boolean = !user.isNullOrBlank() && user.none { it == ':' || it == '\n' || it == '\r' }

    /** The Authorization header for [user] and [password] (UTF-8, as Lyrion reads it); null without a username. */
    fun header(user: String?, password: String?): String? {
        val u = user?.trim().orEmpty()
        if (!okUser(u)) return null
        return "Basic " + Base64.getEncoder().encodeToString("$u:${password.orEmpty()}".toByteArray(Charsets.UTF_8))
    }

    /** Whether a page asking for a password at [host] is the app's own Lyrion at [base] (nothing else is told them). */
    fun forHost(base: String?, host: String?): Boolean {
        if (base == null || host.isNullOrEmpty()) return false
        val h = runCatching { URI(base).host }.getOrNull() ?: return false
        return h.trim('[', ']').equals(host.trim('[', ']'), ignoreCase = true)
    }
}
