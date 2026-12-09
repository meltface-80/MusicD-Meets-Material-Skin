package com.musicd.material.core

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.util.Base64

class CardPictureTest {
    private val png = byteArrayOf(0x89.toByte(), 'P'.code.toByte(), 'N'.code.toByte(), 'G'.code.toByte(), 13, 10, 26, 10, 1, 2, 3)

    @Test fun aPngDataUrlIsItsBytes() {
        val url = "data:image/png;base64," + Base64.getEncoder().encodeToString(png)
        assertArrayEquals(png, CardPicture.png(url))
    }

    @Test fun anythingElseIsNothing() {
        assertNull(CardPicture.png(null))
        assertNull(CardPicture.png("data:image/jpeg;base64," + Base64.getEncoder().encodeToString(png)))
        assertNull(CardPicture.png("data:image/png;base64,%%%not base64"))
        assertNull(CardPicture.png("data:image/png;base64," + Base64.getEncoder().encodeToString(byteArrayOf(1, 2, 3, 4, 5, 6, 7, 8))))
        assertNull(CardPicture.png("http://h:9000/x.png"))
    }

    @Test fun theFileNameIsTidy() {
        assertEquals("MusicD-2026-12-09-10-11-12.png", CardPicture.fileName("MusicD-2026-12-09-10-11-12.png"))
        assertEquals("a_b_.._c.png", CardPicture.fileName("a/b/../c"))
        assertEquals("card.png", CardPicture.fileName(null))
        assertEquals("card.png", CardPicture.fileName(""))
    }
}
