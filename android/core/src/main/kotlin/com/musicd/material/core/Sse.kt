package com.musicd.material.core

/*
 * Server-Sent Events, as the plugin sends a phone player's commands (Phones::events): each event's "data:" lines,
 * joined, once a blank line ends it. Comments (":" pings every 15 s) and other fields are passed over.
 */
class SseReader {
    private val data = StringBuilder()
    private var has = false

    /** One line of the stream (no line end): the event's data when this line ends one, else null. */
    fun line(line: String): String? {
        if (line.isEmpty()) {
            if (!has) return null
            val out = data.toString()
            data.setLength(0); has = false
            return out
        }
        if (line.startsWith(":")) return null
        if (line == "data" || line.startsWith("data:")) {
            val v = line.removePrefix("data").removePrefix(":").removePrefix(" ")
            if (has) data.append('\n')
            data.append(v); has = true
        }
        return null
    }
}
