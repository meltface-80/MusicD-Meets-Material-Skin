package com.musicd.material.core

import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.IOException
import java.io.OutputStream
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.URI
import java.util.concurrent.Executors

/**
 * MATERIAL'S PAGE AT ONE ADDRESS, home or away (owner, 10 Dec: "The app needs to retain the UI and not show it's lost
 * the connection"). The app's WebView loads Material from this proxy on the phone (http://127.0.0.1:[port]); each
 * request goes on to Lyrion by whichever way there is now (home: Lyrion's own address; away: the Tailscale forward).
 * So the page never moves when the network changes: no reload, nothing lost. A request made while there is no way, or
 * whose way has just gone, waits for the next one ([Way.base]) instead of failing, so Material sees a slow answer, not
 * a lost server.
 *
 * One request per connection, both sides (Connection: close), its body copied exactly as framed, a long poll's answer
 * passed on as it comes. A request is sent again only when it can't have reached Lyrion (the connection refused: then
 * on the next way), or when it is a GET or HEAD, which asking twice can't harm. Only a refused connection says the way
 * has gone ([Way.failed]).
 */
class PageProxy(private val way: Way, port: Int = 0, private val log: (String) -> Unit = {}) {
    interface Way {
        /** Lyrion's origin now (e.g. http://192.168.0.2:9000), waiting up to [waitMs] while there is none; null: none came. */
        fun base(waitMs: Long): String?

        /** Lyrion didn't answer at [base]: the way is looked at again, and [base] then waits for that look. */
        fun failed(base: String)
    }

    // 127.0.0.1 itself, the address the page is loaded from: Android's getLoopbackAddress() is ::1, which the page's
    // 127.0.0.1 never reaches (1.1.5: "net::ERR_CONNECTION_REFUSED").
    private val server = ServerSocket().apply {
        reuseAddress = true
        bind(InetSocketAddress(InetAddress.getByAddress(byteArrayOf(127, 0, 0, 1)), port), 50)
    }
    val port: Int = server.localPort
    val origin = "http://$HOST:${this.port}"
    private val pool = Executors.newCachedThreadPool { r -> Thread(r, "page-proxy").apply { isDaemon = true } }
    @Volatile private var closed = false

    fun start(): PageProxy {
        Thread({
            while (!closed) {
                val s = try { server.accept() } catch (e: IOException) { if (closed) break else continue }
                pool.execute { runCatching { serve(s) }; runCatching { s.close() } }
            }
        }, "page-proxy-accept").apply { isDaemon = true }.start()
        return this
    }

    fun close() { closed = true; runCatching { server.close() }; pool.shutdownNow() }

    private fun serve(client: Socket) {
        client.soTimeout = CLIENT_IDLE_MS
        val input = BufferedInputStream(client.getInputStream())
        val out = BufferedOutputStream(client.getOutputStream())
        val req = HttpHead.read(input) ?: return
        val n = req.length
        if (req.chunked || n > MAX_BODY) return answer(out, 413, "The app passes on bodies of a known, small length only.")
        val body = if (n > 0) HttpHead.readBody(input, n.toInt()) ?: return else ByteArray(0)
        val method = req.first
        val again = method.equals("GET", true) || method.equals("HEAD", true)
        for (attempt in 0 until TRIES) {
            val base = way.base(WAIT_MS) ?: return answer(out, 503, "Lyrion can't be reached right now.")
            // Only a way that can't be connected is a way gone: Lyrion hanging up on a request (its long poll superseded,
            // a restart) is Lyrion's answer, not the network's, and asking the way afresh for it stalled the page.
            val up = try { connect(base) } catch (e: IOException) { way.failed(base); continue }
            up.use {
                val upIn = BufferedInputStream(up.getInputStream())
                val head = try {
                    val o = BufferedOutputStream(up.getOutputStream())
                    o.write(HttpHead.toUpstream(HttpHead(req.line, req.headers.toMutableList()), origin, base).bytes())
                    o.write(body)
                    o.flush()
                    HttpHead.read(upIn) ?: throw IOException("Lyrion closed without answering")
                } catch (e: IOException) {
                    null
                }
                if (head == null) {
                    if (!again) return answer(out, 502, "Lyrion's connection was lost; try again.")
                } else {
                    if (head.status >= 400) log("page: Lyrion said ${head.status} to ${method} ${req.line.split(' ').getOrNull(1)?.substringBefore('?')}")
                    out.write(HttpHead.toPage(head, origin, base).bytes())
                    if (!HttpHead.bodiless(method, head.status)) HttpHead.copyBody(head, upIn, out)
                    out.flush()
                    return
                }
            }
        }
        answer(out, 502, "Lyrion can't be reached right now.")
    }

    private fun connect(base: String): Socket {
        val u = URI(base)
        val port = if (u.port > 0) u.port else 80
        return Socket().apply {
            connect(InetSocketAddress(u.host, port), CONNECT_MS)
            soTimeout = UPSTREAM_IDLE_MS
            tcpNoDelay = true
        }
    }

    private fun answer(out: OutputStream, code: Int, text: String) {
        log("page: the app said $code ($text)")
        val b = text.toByteArray()
        val reason = when (code) { 413 -> "Payload Too Large"; 502 -> "Bad Gateway"; else -> "Service Unavailable" }
        out.write("HTTP/1.1 $code $reason\r\nContent-Type: text/plain; charset=utf-8\r\nContent-Length: ${b.size}\r\nConnection: close\r\n\r\n".toByteArray())
        out.write(b)
        out.flush()
    }

    companion object {
        /** The fixed port, so the page's own storage (Material's settings) stays with it from one start to the next. */
        const val PORT = 34392
        const val HOST = "127.0.0.1"
        const val WAIT_MS = 25_000L
        const val TRIES = 3
        const val CONNECT_MS = 4_000
        const val UPSTREAM_IDLE_MS = 120_000   // Material's long poll waits on Lyrion for up to a minute
        const val CLIENT_IDLE_MS = 30_000
        const val MAX_BODY = 8L shl 20
    }
}
