package com.musicd.material.core

import org.junit.Assert.assertEquals
import org.junit.Test

class SseTest {
    @Test fun events() {
        val r = SseReader()
        val got = listOf(": ping", "data: {\"cmd\":\"pause\"}", "", "", "event: x", "data:a", "data: b", "", "data:", "")
            .mapNotNull { r.line(it) }
        assertEquals(listOf("{\"cmd\":\"pause\"}", "a\nb", ""), got)
    }
}
