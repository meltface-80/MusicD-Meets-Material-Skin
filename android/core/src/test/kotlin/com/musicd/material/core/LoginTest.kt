package com.musicd.material.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LoginTest {
    @Test fun basicAsLyrionReadsIt() {
        // The pair a real Lyrion with a password took (the run in the CHANGELOG): owner / secret.
        assertEquals("Basic b3duZXI6c2VjcmV0", Login.header("owner", "secret"))
        assertEquals("Basic b3duZXI6", Login.header("owner", ""))
        assertEquals("Basic b3duZXI6", Login.header(" owner ", null))
        assertEquals("Basic w6l0w6k6bcO2dA==", Login.header("été", "möt"))   // UTF-8
        assertEquals("Basic dTpwYTpzcw==", Login.header("u", "pa:ss"))      // a colon in the password is fine
    }

    @Test fun noUsableUsernameNoHeader() {
        assertNull(Login.header(null, "x")); assertNull(Login.header("", "x")); assertNull(Login.header("  ", "x"))
        assertNull(Login.header("a:b", "x")); assertNull(Login.header("a\nb", "x"))
        assertFalse(Login.okUser("a:b")); assertTrue(Login.okUser("owner"))
    }

    @Test fun theKnock() {
        assertEquals(Login.Knock.ANSWERS, Login.knock(200, true))
        assertEquals(Login.Knock.NONE, Login.knock(200, false))
        assertEquals(Login.Knock.LOGIN, Login.knock(401, false))
        assertEquals(Login.Knock.NONE, Login.knock(403, false))
        assertEquals(Login.Knock.NONE, Login.knock(null, false))
    }

    @Test fun toldOnlyToItsOwnLyrion() {
        assertTrue(Login.forHost("http://192.168.1.10:9000", "192.168.1.10"))
        assertTrue(Login.forHost("http://Lyrion.local:9000", "lyrion.local"))
        assertTrue(Login.forHost("http://127.0.0.1:34390", "127.0.0.1"))
        assertTrue(Login.forHost("http://[fd7a:115c::1]:9000", "fd7a:115c::1"))
        assertFalse(Login.forHost("http://192.168.1.10:9000", "192.168.1.11"))
        assertFalse(Login.forHost("http://192.168.1.10:9000", "evil.example"))
        assertFalse(Login.forHost(null, "192.168.1.10")); assertFalse(Login.forHost("http://a:9000", null))
    }
}
