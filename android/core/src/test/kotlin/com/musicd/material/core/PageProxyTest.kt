package com.musicd.material.core

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.BufferedInputStream
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.Collections
import java.util.concurrent.atomic.AtomicInteger

class PageProxyTest {
    /** A stand-in Lyrion: each request's head kept, [reply] writes the answer (raw bytes). */
    private class Fake(val reply: (HttpHead, ByteArray, Socket) -> Unit) {
        val seen: MutableList<HttpHead> = Collections.synchronizedList(mutableListOf())
        val server = ServerSocket().apply { bind(InetSocketAddress(InetAddress.getLoopbackAddress(), 0)) }
        val base = "http://127.0.0.1:${server.localPort}"
        init {
            Thread {
                while (!server.isClosed) {
                    val s = runCatching { server.accept() }.getOrNull() ?: break
                    Thread {
                        s.use {
                            val input = BufferedInputStream(s.getInputStream())
                            val h = HttpHead.read(input) ?: return@Thread
                            val body = if (h.length > 0) input.readNBytes(h.length.toInt()) else ByteArray(0)
                            seen.add(h)
                            reply(h, body, s)
                        }
                    }.start()
                }
            }.apply { isDaemon = true }.start()
        }
        fun close() = server.close()
    }

    private val fakes = mutableListOf<Fake>()
    private var proxy: PageProxy? = null
    @After fun done() { proxy?.close(); fakes.forEach { it.close() } }

    private fun fake(reply: (HttpHead, ByteArray, Socket) -> Unit) = Fake(reply).also { fakes.add(it) }
    private fun ok(text: String, extra: String = "") = { _: HttpHead, _: ByteArray, s: Socket ->
        s.getOutputStream().write("HTTP/1.1 200 OK\r\nContent-Length: ${text.length}\r\n$extra\r\n$text".toByteArray())
    }

    /** A way to Lyrion that answers [bases] in turn, one more each time the last one failed. */
    private class Ways(vararg val bases: String?) : PageProxy.Way {
        val failures = AtomicInteger()
        override fun base(waitMs: Long) = bases.getOrNull(minOf(failures.get(), bases.size - 1))
        override fun failed(base: String) { failures.incrementAndGet() }
    }

    private fun start(way: PageProxy.Way) = PageProxy(way).start().also { proxy = it }

    /** A raw request to the proxy; the whole answer as text. */
    private fun ask(p: PageProxy, request: String): String = Socket("127.0.0.1", p.port).use { s ->
        s.getOutputStream().write(request.toByteArray())
        s.getInputStream().readBytes().toString(Charsets.ISO_8859_1)
    }

    @Test fun aRequestGoesToLyrionAsLyrionsOwn() {
        val lyrion = fake(ok("hello", "Location: http://127.0.0.1:1/x\r\n"))
        val p = start(Ways(lyrion.base))
        val answer = ask(p, "GET /material/ HTTP/1.1\r\nHost: 127.0.0.1:${p.port}\r\nReferer: ${p.origin}/material/\r\nConnection: keep-alive\r\n\r\n")
        assertTrue(answer, answer.startsWith("HTTP/1.1 200 OK"))
        assertTrue(answer, answer.endsWith("\r\n\r\nhello"))
        assertTrue(answer, answer.contains("Connection: close"))
        val h = lyrion.seen.single()
        assertEquals(lyrion.base.removePrefix("http://"), h.get("Host"))
        assertEquals("${lyrion.base}/material/", h.get("Referer"))
        assertEquals("close", h.get("Connection"))
    }

    @Test fun lyrionsRedirectsStayOnThePage() {
        val lyrion = fake { _, _, s -> s.getOutputStream().write("HTTP/1.1 302 Found\r\nLocation: http://127.0.0.1:${s.localPort}/material/\r\nContent-Length: 0\r\n\r\n".toByteArray()) }
        val p = start(Ways(lyrion.base))
        val answer = ask(p, "GET / HTTP/1.1\r\nHost: x\r\n\r\n")
        assertTrue(answer, answer.contains("Location: ${p.origin}/material/\r\n"))
    }

    @Test fun aChunkedAnswerIsPassedOnWhole() {
        val chunks = "5\r\nhello\r\n6\r\n world\r\n0\r\n\r\n"
        val lyrion = fake { _, _, s -> s.getOutputStream().write("HTTP/1.1 200 OK\r\nTransfer-Encoding: chunked\r\n\r\n$chunks".toByteArray()); Thread.sleep(300) }
        val p = start(Ways(lyrion.base))
        val answer = ask(p, "POST /jsonrpc.js HTTP/1.1\r\nHost: x\r\nContent-Length: 2\r\n\r\n{}")
        assertTrue(answer, answer.endsWith("\r\n\r\n$chunks"))
    }

    @Test fun whenTheWayGoesTheRequestWaitsForTheNextOne() {
        val gone = ServerSocket(0).let { val port = it.localPort; it.close(); "http://127.0.0.1:$port" }   // nothing listens: refused
        val away = fake(ok("away"))
        val ways = Ways(gone, away.base)
        val p = start(ways)
        val answer = ask(p, "POST /jsonrpc.js HTTP/1.1\r\nHost: x\r\nContent-Length: 2\r\n\r\n{}")
        assertTrue(answer, answer.endsWith("away"))
        assertEquals(1, ways.failures.get())
        assertEquals("{}".length.toLong(), away.seen.single().length)
    }

    @Test fun noWayAtAllIsSaidPlainly() {
        val p = start(Ways(null))
        assertTrue(ask(p, "GET / HTTP/1.1\r\nHost: x\r\n\r\n").startsWith("HTTP/1.1 503"))
    }

    @Test fun aCommandLostOnTheWayIsNotSentTwice() {
        val dropping = fake { _, _, _ -> }   // reads the request, then hangs up without answering
        val ways = Ways(dropping.base)
        val p = start(ways)
        assertTrue(ask(p, "POST /jsonrpc.js HTTP/1.1\r\nHost: x\r\nContent-Length: 2\r\n\r\n{}").startsWith("HTTP/1.1 502"))
        Thread.sleep(200)
        assertEquals(1, dropping.seen.size)
        assertEquals(0, ways.failures.get())   // Lyrion hung up: its own doing, the way isn't looked at again
    }

    @Test fun aPageLostOnTheWayIsAskedForAgain() {
        val n = AtomicInteger()
        val page = ok("page")
        val once = fake { h, b, s -> if (n.getAndIncrement() > 0) page(h, b, s) }   // hangs up on the first ask only
        val ways = Ways(once.base)
        val p = start(ways)
        assertTrue(ask(p, "GET /material/ HTTP/1.1\r\nHost: x\r\n\r\n").endsWith("page"))
        assertEquals(0, ways.failures.get())
    }

    @Test fun headsAreReadAndFramedExactly() {
        val h = HttpHead.read(ByteArrayInputStream("HTTP/1.1 200 OK\r\ncontent-length: 3\r\nX: a: b\r\n\r\nabcEXTRA".toByteArray()))!!
        assertEquals(200, h.status)
        assertEquals(3L, h.length)
        assertEquals("a: b", h.get("x"))
        val out = ByteArrayOutputStream()
        HttpHead.copyBody(h, ByteArrayInputStream("abcEXTRA".toByteArray()), out)
        assertEquals("abc", out.toString())
        assertTrue(HttpHead.bodiless("HEAD", 200))
        assertTrue(HttpHead.bodiless("GET", 304))
    }

    // 1.1.5 bound Android's getLoopbackAddress() (::1), and the page, loaded from 127.0.0.1, was refused.
    @Test fun itListensOnTheVeryAddressThePageIsLoadedFrom() {
        val p = start(Ways())
        val u = java.net.URI(p.origin)
        assertEquals("127.0.0.1", u.host)
        Socket().use { it.connect(InetSocketAddress(InetAddress.getByAddress(byteArrayOf(127, 0, 0, 1)), u.port), 2_000) }
    }

    @Test fun aBodyArrivingInPiecesIsReadWhole() {
        val dribble = object : java.io.InputStream() {
            val src = ByteArrayInputStream("abcdef".toByteArray())
            override fun read() = src.read()
            override fun read(b: ByteArray, off: Int, len: Int) = src.read(b, off, minOf(len, 1))   // a byte at a time
        }
        assertEquals("abcde", String(HttpHead.readBody(dribble, 5)!!))
        assertEquals(null, HttpHead.readBody(ByteArrayInputStream("ab".toByteArray()), 5))
    }

    // Core runs on phones from Android 8: Java's newer stream calls (Android 13 on) fail there at run time, not here.
    @Test fun coreUsesNoJavaCallAndroidLacks() {
        val banned = Regex("""\.(readNBytes|readAllBytes|transferTo)\(|getLoopbackAddress\(""")
        val found = java.io.File("src/main/kotlin").walk().filter { it.extension == "kt" }
            .flatMap { f -> f.readLines().filter { banned.containsMatchIn(it) && !it.trimStart().startsWith("//") }.map { "${f.name}: ${it.trim()}" } }.toList()
        assertEquals(emptyList<String>(), found)
    }
}
