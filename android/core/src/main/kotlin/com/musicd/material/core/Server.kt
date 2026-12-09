package com.musicd.material.core

import java.net.URLEncoder

/*
 * Where Lyrion is and how the app opens Material on it. At home: Lyrion's own address (found on the network or typed).
 * Away: 127.0.0.1:[Away.PORT], which the phone's Tailscale engine forwards to Lyrion's tailnet address.
 */
object Server {
    const val LYRION_PORT = 9000

    /**
     * What the person typed as a base URL ("192.168.1.5", "lyrion.local:9002", "http://host:9000/material/"), or null
     * when it isn't one: http or https, a host, a port (Lyrion's 9000 when none), nothing after it.
     */
    fun base(typed: String?): String? {
        var s = typed?.trim().orEmpty()
        if (s.isEmpty()) return null
        if (!Regex("^https?://", RegexOption.IGNORE_CASE).containsMatchIn(s)) s = "http://$s"
        val m = Regex("^(https?)://([A-Za-z0-9.-]+|\\[[0-9A-Fa-f:]+])(?::(\\d{1,5}))?(/.*)?$", RegexOption.IGNORE_CASE).find(s) ?: return null
        val (scheme, host, port) = m.destructured
        val p = if (port.isEmpty()) LYRION_PORT else port.toInt()
        if (p !in 1..65535 || host.startsWith(".") || host.startsWith("-")) return null
        return "${scheme.lowercase()}://$host:$p"
    }

    /** The app's links in Material's menu (appSettings, appQuit): caught by the WebView, never loaded. */
    const val SETTINGS_LINK = "musicd-app://settings"
    const val QUIT_LINK = "musicd-app://quit"

    enum class Link { SETTINGS, QUIT, NONE }

    fun link(url: String?): Link = when (url?.substringBefore('?')?.trimEnd('/')) {
        SETTINGS_LINK -> Link.SETTINGS
        QUIT_LINK -> Link.QUIT
        else -> Link.NONE
    }

    /**
     * Material as the app opens it: its own menu gains the app's Settings and Quit, it tells the app the player chosen
     * (NativeReceiver.updatePlayer) and its toolbar colours (updateToolbarColors), hands the app the share card to copy
     * (npShare), and starts on [player] when given.
     */
    fun materialUrl(base: String, player: String? = null): String {
        // The app's links as written: Material takes appSettings and appQuit raw (it decodes only some parameters, the
        // player among them), so an encoded link would be a path on Lyrion, not the app's. Neither holds & = or #.
        val raw = "appSettings=$SETTINGS_LINK&appQuit=$QUIT_LINK"
        val q = linkedMapOf("nativePlayer" to "1", "nativeColors" to "1", "nativeNpShareC" to "1")
        if (!player.isNullOrBlank()) q["player"] = player
        return base.trimEnd('/') + "/material/?" + raw + "&" + q.entries.joinToString("&") { (k, v) -> k + "=" + URLEncoder.encode(v, "UTF-8") }
    }

    /** Whether [url] is Material on [base] (the WebView keeps it; anything else opens in the browser). */
    fun isMaterial(base: String, url: String): Boolean {
        val b = base.trimEnd('/')
        return url == b || url.startsWith("$b/")
    }
}

/*
 * Lyrion's discovery on the home network (Slim::Networking::Discovery): a UDP broadcast to port 3483 asking for its
 * name, web port, version and id ("e" then 4-letter tags, each with length 0); each Lyrion answers "E" and the tags with
 * their values (a length byte, then that many bytes).
 */
object Discovery {
    const val PORT = 3483
    val REQUEST: ByteArray = ("e" + listOf("NAME", "JSON", "VERS", "UUID").joinToString("") { it + "\u0000" }).toByteArray(Charsets.ISO_8859_1)

    data class Found(val name: String, val host: String, val port: Int, val version: String, val uuid: String) {
        val base get() = "http://$host:$port"
    }

    /** One answer from [host], or null when it isn't Lyrion's. */
    fun parse(bytes: ByteArray, length: Int, host: String): Found? {
        if (length < 1 || bytes[0] != 'E'.code.toByte()) return null
        val tags = HashMap<String, String>()
        var i = 1
        while (i + 5 <= length) {
            val tag = String(bytes, i, 4, Charsets.ISO_8859_1)
            val n = bytes[i + 4].toInt() and 0xff
            if (i + 5 + n > length) return null
            tags[tag] = String(bytes, i + 5, n, Charsets.UTF_8)
            i += 5 + n
        }
        val port = tags["JSON"]?.toIntOrNull()?.takeIf { it in 1..65535 } ?: return null
        return Found(tags["NAME"].orEmpty().ifEmpty { host }, host, port, tags["VERS"].orEmpty(), tags["UUID"].orEmpty())
    }
}
