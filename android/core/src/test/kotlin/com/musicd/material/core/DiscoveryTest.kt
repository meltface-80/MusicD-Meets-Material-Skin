package com.musicd.material.core

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class DiscoveryTest {
    private fun tlv(tag: String, v: String) = tag.toByteArray() + byteArrayOf(v.toByteArray().size.toByte()) + v.toByteArray()

    @Test fun theRequest() = assertArrayEquals("eNAME\u0000JSON\u0000VERS\u0000UUID\u0000".toByteArray(), Discovery.REQUEST)

    @Test fun anAnswer() {
        val b = byteArrayOf('E'.code.toByte()) + tlv("NAME", "Den") + tlv("JSON", "9000") + tlv("VERS", "9.1.0") + tlv("UUID", "u-1")
        val f = Discovery.parse(b, b.size, "192.168.1.5")!!
        assertEquals(Discovery.Found("Den", "192.168.1.5", 9000, "9.1.0", "u-1"), f)
        assertEquals("http://192.168.1.5:9000", f.base)
    }

    @Test fun notAnAnswer() {
        val b = byteArrayOf('E'.code.toByte()) + tlv("NAME", "Den") + tlv("JSON", "9000")
        assertNull(Discovery.parse(b, b.size - 2, "h"))          // cut short
        assertNull(Discovery.parse(byteArrayOf('e'.code.toByte()), 1, "h"))   // another client's request
        val noPort = byteArrayOf('E'.code.toByte()) + tlv("NAME", "Den")
        assertNull(Discovery.parse(noPort, noPort.size, "h"))
    }
}
