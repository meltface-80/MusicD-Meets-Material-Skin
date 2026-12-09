package com.musicd.material.core

import java.security.MessageDigest

/*
 * This phone's Lyrion player id, whether or not it runs: the plugin's Phones::macFor (MaterialSkin/Away/Phones.pm) —
 * "02:4d:" and the first four bytes of SHA-1("musicd-material-phone:" + device id). Keep the two in step: PhoneIdTest
 * and test/perl/phoneid.t hold the same examples.
 */
object PhoneId {
    const val PREFIX = "02:4d:"

    fun of(deviceId: String): String {
        val h = MessageDigest.getInstance("SHA-1").digest(("musicd-material-phone:$deviceId").toByteArray(Charsets.UTF_8))
        return PREFIX + (0 until 4).joinToString(":") { "%02x".format(h[it].toInt() and 0xff) }
    }

    /** Whether [playerId] is one of these phones' players. */
    fun isPhone(playerId: String?): Boolean = playerId?.lowercase()?.startsWith(PREFIX) == true

    /** A device id as the plugin takes it (Phones::okDevice): 4–80 of letters, digits, "_", "." and "-". */
    fun okDevice(id: String): Boolean = Regex("^[A-Za-z0-9_.-]{4,80}$").matches(id)
}
