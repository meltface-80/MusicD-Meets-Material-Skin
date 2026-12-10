package com.musicd.material.core

import java.io.IOException
import java.io.InputStream
import java.io.OutputStream

/**
 * One HTTP/1.1 message head (the request or status line and its headers), as the page's proxy (PageProxy) reads,
 * rewrites and passes it on. Headers keep their order and spelling; names are matched without case.
 */
class HttpHead(val line: String, val headers: MutableList<Pair<String, String>>) {
    fun get(name: String): String? = headers.firstOrNull { it.first.equals(name, true) }?.second
    fun remove(name: String) { headers.removeAll { it.first.equals(name, true) } }
    fun set(name: String, value: String) { remove(name); headers.add(name to value) }

    /** A request's method (GET, POST, …), or a response's status code as text. */
    val first: String get() = line.substringBefore(' ')
    val status: Int get() = line.split(' ').getOrNull(1)?.toIntOrNull() ?: 0

    fun bytes(): ByteArray = buildString {
        append(line).append("\r\n")
        for ((k, v) in headers) append(k).append(": ").append(v).append("\r\n")
        append("\r\n")
    }.toByteArray(Charsets.ISO_8859_1)

    /** The body's length when the head says it (Content-Length), else -1. */
    val length: Long get() = get("Content-Length")?.trim()?.toLongOrNull() ?: -1
    val chunked: Boolean get() = get("Transfer-Encoding")?.contains("chunked", true) == true

    companion object {
        private const val MAX = 64 * 1024

        /** The next head on [input] (up to the blank line), or null at the end of the stream before one began. */
        fun read(input: InputStream): HttpHead? {
            val buf = StringBuilder()
            var last4 = 0
            while (true) {
                val b = input.read()
                if (b < 0) { if (buf.isEmpty()) return null; throw IOException("the head ended early") }
                buf.append(b.toChar())
                last4 = (last4 shl 8) or b
                if (last4 == 0x0D0A0D0A) break
                if (buf.length > MAX) throw IOException("the head is too long")
            }
            val lines = buf.toString().split("\r\n").filter { it.isNotEmpty() }
            if (lines.isEmpty()) throw IOException("no head")
            val headers = lines.drop(1).mapNotNull { l -> l.indexOf(':').takeIf { it > 0 }?.let { l.substring(0, it).trim() to l.substring(it + 1).trim() } }
            return HttpHead(lines[0], headers.toMutableList())
        }

        /**
         * The request for Lyrion at [upstream] (its origin, e.g. http://192.168.0.2:9000) from the page at [page] (the
         * proxy's origin): its Host Lyrion's, the page's origin in Origin and Referer swapped for Lyrion's (its pages
         * check them), and one request per connection.
         */
        fun toUpstream(h: HttpHead, page: String, upstream: String): HttpHead {
            h.set("Host", upstream.substringAfter("://").trimEnd('/'))
            for (name in listOf("Origin", "Referer")) h.get(name)?.let { if (it.startsWith(page)) h.set(name, upstream + it.substring(page.length)) }
            h.remove("Keep-Alive"); h.remove("Proxy-Connection"); h.set("Connection", "close")
            return h
        }

        /** Lyrion's answer for the page: a redirect to Lyrion's own origin made the page's, and the connection closed after. */
        fun toPage(h: HttpHead, page: String, upstream: String): HttpHead {
            h.get("Location")?.let { if (it.startsWith(upstream)) h.set("Location", page + it.substring(upstream.length)) }
            h.remove("Keep-Alive"); h.set("Connection", "close")
            return h
        }

        /** Whether a response to [method] with [status] has no body whatever its head says. */
        /**
         * A request's body of [n] bytes, however it arrives in pieces; null if the connection ends first. (Not Java's
         * readNBytes: Android has it only from 13.)
         */
        fun readBody(input: InputStream, n: Int): ByteArray? {
            val b = ByteArray(n)
            var got = 0
            while (got < n) {
                val r = input.read(b, got, n - got)
                if (r < 0) return null
                got += r
            }
            return b
        }

        fun bodiless(method: String, status: Int) = method.equals("HEAD", true) || status in 100..199 || status == 204 || status == 304

        /** The body after [h] copied from [input] to [out], exactly as framed: by length, by chunks, or to the end. */
        fun copyBody(h: HttpHead, input: InputStream, out: OutputStream) {
            when {
                h.chunked -> copyChunked(input, out)
                h.length >= 0 -> copy(input, out, h.length)
                else -> input.copyTo(out, 16 * 1024).also { out.flush() }
            }
            out.flush()
        }

        private fun copy(input: InputStream, out: OutputStream, n: Long) {
            val buf = ByteArray(16 * 1024)
            var left = n
            while (left > 0) {
                val r = input.read(buf, 0, minOf(buf.size.toLong(), left).toInt())
                if (r < 0) throw IOException("the body ended early")
                out.write(buf, 0, r)
                out.flush()   // a long poll's answer goes out the moment it comes
                left -= r
            }
        }

        private fun lineOf(input: InputStream): String {
            val sb = StringBuilder()
            while (true) {
                val b = input.read()
                if (b < 0) throw IOException("the chunks ended early")
                if (b == '\n'.code) return sb.toString().trimEnd('\r')
                sb.append(b.toChar())
                if (sb.length > 4096) throw IOException("a chunk line is too long")
            }
        }

        private fun copyChunked(input: InputStream, out: OutputStream) {
            while (true) {
                val sizeLine = lineOf(input)
                out.write((sizeLine + "\r\n").toByteArray(Charsets.ISO_8859_1))
                val size = sizeLine.substringBefore(';').trim().toLongOrNull(16) ?: throw IOException("a chunk size isn't one")
                if (size == 0L) {
                    while (true) {   // trailers, then the blank line
                        val t = lineOf(input)
                        out.write((t + "\r\n").toByteArray(Charsets.ISO_8859_1))
                        if (t.isEmpty()) return
                    }
                }
                copy(input, out, size)
                out.write((lineOf(input) + "\r\n").toByteArray(Charsets.ISO_8859_1))
            }
        }
    }
}
