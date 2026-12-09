package com.musicd.material

import android.content.Context
import android.media.AudioManager
import com.musicd.material.core.PhoneLevel
import com.musicd.material.core.PhoneReport
import kotlin.math.roundToInt

/**
 * This phone's volume while it is Lyrion's player (Mallard's PhoneVolume, the media-volume half): the phone's own,
 * Android's media volume, as 0–100. Lyrion has the player fixed at 100%; another device's slider reaches the phone as a
 * "volume" command, and the player's maximum ("limit", the plugin's VolumeCap) holds the phone under it.
 */
class PhoneVolume(context: Context) {
    private val c = context.applicationContext
    private val audio = c.getSystemService(AudioManager::class.java)
    private val top get() = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)

    fun level(): Int = (audio.getStreamVolume(AudioManager.STREAM_MUSIC) * 100.0 / top).roundToInt()
    fun muted(): Boolean = audio.isStreamMute(AudioManager.STREAM_MUSIC)
    fun now(): PhoneLevel = PhoneLevel(if (audio.isVolumeFixed) null else level(), muted())

    /** Set to [value] 0–100, never past the maximum. */
    fun set(value: Int) {
        if (audio.isVolumeFixed) return
        val v = PhoneReport.capped(value, Store.maxVolume(c))
        audio.setStreamVolume(AudioManager.STREAM_MUSIC, (v * top / 100.0).roundToInt(), 0)
    }

    fun mute(on: Boolean) = audio.adjustStreamVolume(AudioManager.STREAM_MUSIC, if (on) AudioManager.ADJUST_MUTE else AudioManager.ADJUST_UNMUTE, 0)

    /** A new maximum: kept, and the phone brought down to it now if it is above. */
    fun limit(max: Int) {
        Store.setMaxVolume(c, max)
        if (level() > max) set(max)
    }

    /** The phone's own buttons may have gone past the maximum: brought back under it. */
    fun hold() { if (level() > Store.maxVolume(c)) set(Store.maxVolume(c)) }
}
