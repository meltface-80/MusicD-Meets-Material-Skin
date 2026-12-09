package com.musicd.material

import android.content.Context
import android.media.AudioManager
import com.musicd.material.core.PhoneLevel
import com.musicd.material.core.PhoneReport
import kotlin.math.roundToInt

/**
 * This phone's volume while it is Lyrion's player (Mallard's PhoneVolume): the phone's own, as 0–100. Android's media
 * volume; through a USB DAC under USB direct, the DAC's level (UsbDriver): its own hardware control where it has one
 * (bit-perfect), else a software gain. A DAC at fixed volume reads as fixed. Lyrion has the player fixed at 100%; another
 * device's slider reaches the phone as a "volume" command, and the player's maximum ("limit", the plugin's VolumeCap)
 * holds the phone under it.
 */
class PhoneVolume(context: Context) {
    private val c = context.applicationContext
    private val audio = c.getSystemService(AudioManager::class.java)
    private val top get() = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)

    /** The DAC is what plays; the app drives its level (it isn't at fixed volume). */
    private fun dac() = UsbDriver.active
    private fun dacLevel() = UsbDriver.controlsVolume
    private fun fixed() = if (dac()) !dacLevel() else audio.isVolumeFixed

    fun level(): Int = when {
        fixed() -> 100
        dac() -> UsbDriver.volume()
        else -> (audio.getStreamVolume(AudioManager.STREAM_MUSIC) * 100.0 / top).roundToInt()
    }
    fun muted(): Boolean = if (dac()) UsbDriver.isMuted() else audio.isStreamMute(AudioManager.STREAM_MUSIC)
    fun now(): PhoneLevel = PhoneLevel(if (fixed()) null else level(), muted())

    /** Set to [value] 0–100, never past the maximum (the DAC's through UsbDriver.limit). */
    fun set(value: Int) {
        if (fixed()) return
        if (dac()) { UsbDriver.setVolume(value); return }
        val v = PhoneReport.capped(value, Store.maxVolume(c))
        audio.setStreamVolume(AudioManager.STREAM_MUSIC, (v * top / 100.0).roundToInt(), 0)
    }

    fun mute(on: Boolean) {
        if (dac()) { UsbDriver.setMute(on); return }
        audio.adjustStreamVolume(AudioManager.STREAM_MUSIC, if (on) AudioManager.ADJUST_MUTE else AudioManager.ADJUST_UNMUTE, 0)
    }

    /** A new maximum: kept, and the phone (or the DAC) brought down to it now if it is above. */
    fun limit(max: Int) {
        Store.setMaxVolume(c, max)
        if (dac()) { UsbDriver.settingsChanged(); return }
        if (level() > max) set(max)
    }

    /** The phone's own buttons may have gone past the maximum: brought back under it (the DAC's never can). */
    fun hold() { if (!dac() && !fixed() && level() > Store.maxVolume(c)) set(Store.maxVolume(c)) }
}
