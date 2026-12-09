package com.musicd.material.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PhoneIdTest {
    // The same examples as test/perl/phoneid.t: the plugin's Phones::macFor and the app agree on every phone's player id.
    @Test fun sameAsThePlugin() {
        assertEquals("02:4d:80:56:78:9c", PhoneId.of("abcd-1234"))
        assertEquals("02:4d:18:dc:23:3f", PhoneId.of("9f8e7d6c5b4a3210"))
        assertEquals("02:4d:11:dd:61:0c", PhoneId.of("pixel_8.pro"))
    }

    @Test fun phonesOnly() {
        assertTrue(PhoneId.isPhone("02:4D:11:dd:61:0c"))
        assertFalse(PhoneId.isPhone("02:6d:11:dd:61:0c"))   // Mallard's phones are another app's
        assertFalse(PhoneId.isPhone("00:04:20:aa:bb:cc"))
        assertFalse(PhoneId.isPhone(null))
    }

    @Test fun deviceIds() {
        assertTrue(PhoneId.okDevice("a1b2-c3d4"))
        assertFalse(PhoneId.okDevice("abc"))
        assertFalse(PhoneId.okDevice("has space"))
        assertFalse(PhoneId.okDevice("x".repeat(81)))
    }
}
