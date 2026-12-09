package com.musicd.material

import android.content.Context
import android.net.ConnectivityManager
import android.os.SystemClock
import com.musicd.material.core.Away
import com.musicd.material.core.EngineState
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.Inet4Address
import java.net.Inet6Address
import java.net.NetworkInterface
import java.net.URL
import java.security.SecureRandom
import java.util.concurrent.TimeUnit

/**
 * Tailscale on the phone (Mallard's PhoneEngine): the engine (libmusicdnet.so, Mallard's musicdnet) run as a program of
 * its own — no VPN, no Tailscale app. The app drives it over HTTP on 127.0.0.1 with a secret only the two know; it stops
 * when the app's process does (it watches its stdin), and by itself after 150 s unused without a lease (Reach renews one
 * while it is wanted). Away it forwards 127.0.0.1:[Away.PORT] to Lyrion's tailnet address ([connect]).
 * Every call blocks: never on the main thread. One engine at a time (@Synchronized start and stop).
 */
internal object PhoneEngine {
    @Volatile private var process: Process? = null
    @Volatile private var port = 0
    @Volatile private var secret = ""
    @Volatile private var forwardingTo: String? = null
    @Volatile private var freshAt = 0L
    @Volatile private var app: Context? = null
    private val stderrTail = java.util.concurrent.ConcurrentLinkedDeque<String>()

    private fun binary(c: Context) = File(c.applicationInfo.nativeLibraryDir, "libmusicdnet.so")
    private fun stateDir(c: Context) = File(c.filesDir, "tailscale")

    /** The engine is in this build (a 64-bit ARM phone, and a build that carries it). */
    fun installed(c: Context) = binary(c).exists()

    /** Signed in here before: its state on disk, or the app's note that it joined. */
    fun signedIn(c: Context) = installed(c) && (File(stateDir(c), "tailscaled.state").exists() || Store.engineJoined(c))

    fun alive() = process?.isAlive == true

    /** Forwarding to Lyrion now. */
    fun forwarding() = alive() && forwardingTo != null

    @Synchronized
    private fun ensureRunning(c: Context) {
        app = c.applicationContext
        process?.let { if (it.isAlive) return }
        check(installed(c)) { "This phone can't run the Tailscale engine" }
        secret = ByteArray(24).also { SecureRandom().nextBytes(it) }.joinToString("") { "%02x".format(it) }
        val dir = stateDir(c).apply { mkdirs() }
        val pb = ProcessBuilder(binary(c).path, "-dir", dir.path)
        pb.environment()["MUSICDNET_SECRET"] = secret
        pb.environment()["HOME"] = dir.path
        pb.environment()["TMPDIR"] = c.cacheDir.path
        val p = pb.start()
        val line = p.inputStream.bufferedReader().readLine()
            ?: throw IllegalStateException("The engine didn't start: " + p.errorStream.bufferedReader().readText().take(300))
        port = line.removePrefix("CONTROL ").trim().toInt()
        process = p
        forwardingTo = null
        // Its error output kept flowing (a full pipe would stall it); its end noted.
        Thread({
            runCatching { p.errorStream.bufferedReader().forEachLine { stderrTail.addLast(it); while (stderrTail.size > 30) stderrTail.pollFirst() } }
            runCatching { p.waitFor() }
            synchronized(this) { if (process === p) { process = null; forwardingTo = null } }
        }, "musicdnet-stderr").apply { isDaemon = true; start() }
        sendInterfaces()
    }

    /** Started, and asked to join. Its status (Settings → Away from home → This phone). */
    fun status(c: Context): EngineState {
        ensureRunning(c)
        var j = json("GET", "/status", timeoutMs = 4000)
        if (j.optString("state").let { it == "" || it == "NoState" || it == "Stopped" }) {
            json("POST", "/start", JSONObject().put("Hostname", Away.HOSTNAME).toString(), 30_000)
            j = json("GET", "/status", timeoutMs = 4000)
        }
        return EngineState.parse(j).also { if (it.signedIn) Store.setEngineJoined(c, true) }
    }

    /** A sign-in link: Tailscale's page, opened in the browser. */
    fun login(c: Context): EngineState { status(c); return EngineState.parse(json("POST", "/login", timeoutMs = 20_000)) }

    /** Signed out: the phone leaves the tailnet. */
    fun logout(c: Context): EngineState {
        ensureRunning(c)
        val st = EngineState.parse(json("POST", "/logout", timeoutMs = 15_000))
        Store.setEngineJoined(c, false)
        stop()
        return st
    }

    /**
     * Away: joined, forwarding 127.0.0.1:[Away.PORT] to [target], and Lyrion answering through it. Seconds when all is
     * well. An engine that was running and can't reach Lyrion is started afresh, at most every three minutes.
     */
    fun connect(c: Context, target: String, stale: () -> Boolean = { false }): Boolean = runCatching {
        if (!signedIn(c)) return false
        val wasAlive = alive()
        if (join(c, target, stale) && probe(stale)) return true
        if (stale() || !wasAlive || !Away.mayRestart(SystemClock.elapsedRealtime(), freshAt)) return false
        freshAt = SystemClock.elapsedRealtime()
        stop()
        join(c, target, stale) && probe(stale)
    }.getOrDefault(false)

    /**
     * Lyrion answering through the forward, as Material will reach it (Away.reached); tried three times, the engine
     * asked to rebind between, unless a newer look makes this one [stale].
     */
    private fun probe(stale: () -> Boolean): Boolean {
        for (i in 0 until 3) {
            if (stale()) return false
            if (Away.reached(Lyrion.knock(Away.BASE, 10_000))) return true
            json("POST", "/rebind", timeoutMs = 12_000)
        }
        return false
    }

    private fun join(c: Context, target: String, stale: () -> Boolean): Boolean {
        if (forwardingTo == target && alive()) return true
        ensureRunning(c)
        if (stale()) return false
        json("POST", "/start", JSONObject().put("Hostname", Away.HOSTNAME).toString(), 30_000)
        var running = false
        for (i in 0 until 40) {
            if (stale()) return false
            when (json("GET", "/status", timeoutMs = 4000).optString("state")) {
                "Running" -> { running = true; Store.setEngineJoined(c, true) }
                "NeedsLogin", "NeedsMachineAuth" -> { Store.setEngineJoined(c, false); return false }
            }
            if (running) break
            Thread.sleep(250)
        }
        if (!running) return false
        if (json("POST", "/forward?target=$target&port=${Away.PORT}").optInt("_status") >= 400) return false
        forwardingTo = target
        return true
    }

    /** The lease: kept [seconds] more (0 lets it stop itself once unused). */
    fun keep(seconds: Int) { if (alive()) runCatching { call("POST", "/keep?s=$seconds", timeoutMs = 3000) } }

    @Synchronized
    fun stop() {
        val p = process
        process = null
        forwardingTo = null
        p?.let { runCatching { it.outputStream.close() }; it.destroy(); runCatching { it.waitFor(3, TimeUnit.SECONDS) } }
    }

    /** The phone's interfaces and default route, for the engine (Android 11 on won't let it list them itself). */
    fun sendInterfaces() {
        if (!alive()) return
        val sb = StringBuilder()
        app?.let { c ->
            runCatching { val cm = c.getSystemService(ConnectivityManager::class.java); cm.getLinkProperties(cm.activeNetwork)?.interfaceName }
                .getOrNull()?.takeIf { it.isNotBlank() }?.let { sb.append("default ").append(it).append('\n') }
        }
        runCatching {
            for (ni in NetworkInterface.getNetworkInterfaces().toList()) {
                val flags = buildList { if (ni.isUp) add("up"); if (ni.isLoopback) add("loopback"); if (ni.supportsMulticast()) add("multicast") }.ifEmpty { listOf("none") }
                val addrs = ni.interfaceAddresses.mapNotNull { ia ->
                    when (val a = ia.address) { is Inet6Address -> a.hostAddress?.substringBefore('%'); is Inet4Address -> a.hostAddress; else -> null }?.let { "$it/${ia.networkPrefixLength}" }
                }
                sb.append(ni.name).append(' ').append(ni.index).append(' ').append(runCatching { ni.mtu }.getOrDefault(1500))
                    .append(' ').append(flags.joinToString("|")).append(' ').append(addrs.joinToString(",")).append('\n')
            }
        }
        runCatching { call("POST", "/interfaces", sb.toString()) }
    }

    /** The last lines the engine wrote, for Settings when it fails. */
    fun lastWords(): String = stderrTail.toList().takeLast(3).joinToString(" | ")

    private fun call(method: String, path: String, body: String? = null, timeoutMs: Int = 15_000): Pair<Int, String> {
        val c = URL("http://127.0.0.1:$port$path").openConnection() as HttpURLConnection
        c.requestMethod = method
        c.connectTimeout = 3000
        c.readTimeout = timeoutMs
        c.setRequestProperty("X-Secret", secret)
        if (body != null) { c.doOutput = true; c.outputStream.use { it.write(body.toByteArray()) } }
        try {
            val code = c.responseCode
            return code to ((if (code >= 400) c.errorStream else c.inputStream)?.bufferedReader()?.readText() ?: "")
        } finally { c.disconnect() }
    }

    private fun json(method: String, path: String, body: String? = null, timeoutMs: Int = 15_000): JSONObject {
        val (code, text) = call(method, path, body, timeoutMs)
        return runCatching { JSONObject(text) }.getOrDefault(JSONObject().put("_error", text)).put("_status", code)
    }
}
