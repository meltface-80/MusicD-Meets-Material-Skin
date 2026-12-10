package com.musicd.material

import android.content.Context
import android.net.Network
import android.net.wifi.WifiManager
import com.musicd.material.core.Discovery
import com.musicd.material.core.Login
import com.musicd.material.core.NowPlaying
import org.json.JSONObject
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.HttpURLConnection
import java.net.InetAddress
import java.net.SocketTimeoutException
import java.net.URL

/**
 * Lyrion as the app talks to it: the plugin's routes (/musicd/api/…) as JSON, and Lyrion's discovery on the home network.
 * Everything here blocks: called from a background thread or Dispatchers.IO, never the main thread.
 */
object Lyrion {
    class Failed(val code: Int, message: String) : Exception(message)

    /** Lyrion's username and password as the Authorization header, when it has them (Store.setLogin); sent on every call. */
    @Volatile var login: String? = null

    /** A connection to Lyrion at [base], carrying its password when it has one. */
    fun open(base: String, path: String, timeoutMs: Int, net: Network? = null): HttpURLConnection =
        URL(base.trimEnd('/') + path).let { u -> (net?.openConnection(u) ?: u.openConnection()) as HttpURLConnection }.apply {
            connectTimeout = minOf(timeoutMs, 5_000); readTimeout = timeoutMs
            login?.let { setRequestProperty("Authorization", it) }
        }

    /** One call: the answer as JSON, or [Failed] with the plugin's own words when it says no. */
    fun call(base: String, method: String, path: String, body: JSONObject? = null, timeoutMs: Int = 15_000, net: Network? = null): JSONObject {
        val c = open(base, path, timeoutMs, net)
        c.requestMethod = method
        c.setRequestProperty("Accept", "application/json")
        if (body != null) {
            c.doOutput = true
            c.setRequestProperty("Content-Type", "application/json")
            c.outputStream.use { it.write(body.toString().toByteArray()) }
        }
        try {
            val code = c.responseCode
            val text = (if (code >= 400) c.errorStream else c.inputStream)?.bufferedReader()?.readText().orEmpty()
            val j = runCatching { JSONObject(text) }.getOrDefault(JSONObject())
            if (code >= 400) throw Failed(code, j.optString("error").ifEmpty { "Lyrion answered $code" })
            return j
        } finally { c.disconnect() }
    }

    fun get(base: String, path: String, timeoutMs: Int = 15_000) = call(base, "GET", path, null, timeoutMs)
    fun post(base: String, path: String, body: JSONObject = JSONObject(), timeoutMs: Int = 15_000) = call(base, "POST", path, body, timeoutMs)

    /** One of Lyrion's own commands for [playerId] (its JSON-RPC, /jsonrpc.js): the result, {} when it has none. */
    fun rpc(base: String, playerId: String, command: List<Any>, timeoutMs: Int = 10_000): JSONObject =
        post(base, "/jsonrpc.js", NowPlaying.request(playerId, command), timeoutMs).optJSONObject("result") ?: JSONObject()

    /** A file from Lyrion (a cover), at most [max] bytes. */
    fun bytes(base: String, path: String, max: Int = 4 shl 20, timeoutMs: Int = 10_000): ByteArray {
        val c = open(base, path, timeoutMs)
        try {
            if (c.responseCode != 200) throw Failed(c.responseCode, "Lyrion answered ${c.responseCode}")
            c.inputStream.use { i ->
                val out = java.io.ByteArrayOutputStream()
                val buf = ByteArray(16_384)
                while (true) { val n = i.read(buf); if (n < 0) break; out.write(buf, 0, n); if (out.size() > max) throw Failed(413, "too big") }
                return out.toByteArray()
            }
        } finally { c.disconnect() }
    }

    /**
     * Whether Lyrion with this plugin answers at [base] within [timeoutMs], asks for its password, or neither; over [net]
     * when given (home's address asked over Wi-Fi itself, whatever Android's default network is).
     */
    fun knock(base: String, timeoutMs: Int = 2_500, net: Network? = null): Login.Knock = try {
        Login.knock(200, call(base, "GET", "/musicd/api/ping", null, timeoutMs, net).optBoolean("ok"))
    } catch (e: Failed) { Login.knock(e.code, false) } catch (_: Exception) { Login.Knock.NONE }

    fun answers(base: String, timeoutMs: Int = 2_500): Boolean = knock(base, timeoutMs) == Login.Knock.ANSWERS

    /** Every Lyrion on the home network that answers within [timeoutMs] (Wi-Fi's multicast lock held: some phones drop broadcasts). */
    fun discover(c: Context, timeoutMs: Int = 2_000): List<Discovery.Found> {
        val lock = runCatching { (c.applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager).createMulticastLock("musicd-discovery").apply { acquire() } }.getOrNull()
        try { return find(timeoutMs) } finally { runCatching { lock?.release() } }
    }

    private fun find(timeoutMs: Int): List<Discovery.Found> {
        val found = LinkedHashMap<String, Discovery.Found>()
        DatagramSocket().use { s ->
            s.broadcast = true
            s.soTimeout = 400
            val ask = DatagramPacket(Discovery.REQUEST, Discovery.REQUEST.size, InetAddress.getByName("255.255.255.255"), Discovery.PORT)
            val end = System.currentTimeMillis() + timeoutMs
            var sent = 0L
            val buf = ByteArray(1500)
            while (System.currentTimeMillis() < end) {
                if (System.currentTimeMillis() - sent > 700) { runCatching { s.send(ask) }; sent = System.currentTimeMillis() }
                val got = DatagramPacket(buf, buf.size)
                try { s.receive(got) } catch (_: SocketTimeoutException) { continue }
                val host = got.address.hostAddress ?: continue
                Discovery.parse(got.data, got.length, host)?.let { found[it.base] = it }
            }
        }
        return found.values.toList()
    }
}

/** A field as text, "" when it is missing or null (org.json's optString says "null" for a JSON null on Android). */
fun JSONObject.text(k: String): String = if (!has(k) || isNull(k)) "" else optString(k)
