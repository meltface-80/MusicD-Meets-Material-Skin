package com.musicd.material.core

import java.util.Base64

/**
 * The share card as Material hands it to the app for its Copy button (NativeReceiver.npShare): a PNG data URL and a
 * file name. Only a PNG is taken; the name is kept to letters, digits, dot, dash and underscore.
 */
object CardPicture {
    private const val PREFIX = "data:image/png;base64,"
    private val SIGNATURE = byteArrayOf(0x89.toByte(), 'P'.code.toByte(), 'N'.code.toByte(), 'G'.code.toByte(), 13, 10, 26, 10)

    /** The PNG's bytes, or null for anything that isn't a base64 PNG data URL. */
    fun png(dataUrl: String?): ByteArray? {
        if (dataUrl == null || !dataUrl.startsWith(PREFIX)) return null
        val bytes = try { Base64.getMimeDecoder().decode(dataUrl.substring(PREFIX.length)) } catch (e: IllegalArgumentException) { return null }
        if (bytes.size < SIGNATURE.size || !SIGNATURE.indices.all { bytes[it] == SIGNATURE[it] }) return null
        return bytes
    }

    /** [name] safe as a file name in the app's cache, ending .png. */
    fun fileName(name: String?): String {
        val base = name.orEmpty().replace(Regex("[^A-Za-z0-9._-]"), "_").removeSuffix(".png")
        return (base.ifBlank { "card" }) + ".png"
    }
}
