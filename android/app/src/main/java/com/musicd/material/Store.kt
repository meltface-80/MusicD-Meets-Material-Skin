package com.musicd.material

import android.content.Context
import android.content.SharedPreferences
import com.musicd.material.core.CachePlan
import com.musicd.material.core.Login
import com.musicd.material.core.PhoneId
import com.musicd.material.core.PhoneStream
import java.util.UUID

/** The app's own settings, kept on the phone (SharedPreferences: every write is atomic, read from any thread). */
object Store {
    private fun p(c: Context): SharedPreferences = c.applicationContext.getSharedPreferences("musicd", Context.MODE_PRIVATE)

    /** Lyrion's address at home ("http://host:9000"), or null until one is chosen. */
    fun home(c: Context): String? = p(c).getString("home", null)
    fun setHome(c: Context, base: String?) = p(c).edit().putString("home", base).apply()

    /**
     * Lyrion's username and password, when it has one (kept in the app's own private settings, never backed up: the
     * manifest's allowBackup is off). Setting them sets every call's header too (Lyrion.login).
     */
    fun loginUser(c: Context): String = p(c).getString("login_user", null).orEmpty()
    fun loginPassword(c: Context): String = p(c).getString("login_password", null).orEmpty()
    fun setLogin(c: Context, user: String?, password: String?) {
        val u = user?.trim().orEmpty()
        p(c).edit().apply { if (u.isEmpty()) { remove("login_user"); remove("login_password") } else { putString("login_user", u); putString("login_password", password.orEmpty()) } }.commit()
        useLogin(c)
    }
    /** The kept login made every call's header (the app's start, and after a change). */
    fun useLogin(c: Context) { Lyrion.login = Login.header(loginUser(c), loginPassword(c)) }

    /** Lyrion's tailnet address as the plugin last said it (its /musicd/api/status), for when home can't be reached. */
    fun tailnet(c: Context): String? = p(c).getString("tailnet", null)
    fun setTailnet(c: Context, a: String?) = p(c).edit().putString("tailnet", a).apply()

    /** How tracks come away from home: one of PhoneStream.QUALITIES. */
    fun quality(c: Context): String = PhoneStream.quality(p(c).getString("quality", null))
    fun setQuality(c: Context, q: String) = p(c).edit().putString("quality", PhoneStream.quality(q)).apply()

    /** The phone's name as Lyrion lists its player. */
    fun phoneName(c: Context): String = p(c).getString("phone_name", null) ?: android.os.Build.MODEL.ifBlank { "MusicD phone" }
    fun setPhoneName(c: Context, n: String) = p(c).edit().putString("phone_name", n.trim().take(60)).apply()

    /** This phone as a player of Lyrion's (its own player, playing on the phone). */
    fun phoneOn(c: Context) = p(c).getBoolean("phone_on", false)
    fun setPhoneOn(c: Context, on: Boolean) = p(c).edit().putBoolean("phone_on", on).apply()

    /** The phone player's maximum volume (the plugin's "limit"), 0–100: kept so it holds before the channel opens. */
    fun maxVolume(c: Context) = p(c).getInt("max_volume", 100)
    fun setMaxVolume(c: Context, v: Int) = p(c).edit().putInt("max_volume", v.coerceIn(0, 100)).apply()

    /** Tracks kept ahead on the phone (CachePlan.COUNTS; 0 none), and the space they may take. */
    fun aheadCount(c: Context) = CachePlan.count(p(c).getInt("ahead_count", CachePlan.COUNT_DEFAULT))
    fun setAheadCount(c: Context, n: Int) = p(c).edit().putInt("ahead_count", CachePlan.count(n)).apply()
    fun aheadGb(c: Context) = CachePlan.sizeGb(p(c).getInt("ahead_gb", CachePlan.SIZE_DEFAULT_GB))
    fun setAheadGb(c: Context, gb: Int) = p(c).edit().putInt("ahead_gb", CachePlan.sizeGb(gb)).apply()

    /**
     * The USB DAC (Settings → This phone): USB direct (the phone player through the app's own driver); the DAC's level
     * as the slider last set it (-1: start at UsbDriver.SAFE_START); fixed volume, when chosen (else by whether the DAC
     * has a volume control); the slider's ceiling; and the device chosen when there is more than one ("vendor:product").
     */
    fun usbDirect(c: Context) = p(c).getBoolean("usb_direct", false)
    fun setUsbDirect(c: Context, on: Boolean) = p(c).edit().putBoolean("usb_direct", on).apply()
    fun usbVolume(c: Context) = p(c).getInt("usb_volume", -1)
    fun setUsbVolume(c: Context, pct: Int) = p(c).edit().putInt("usb_volume", if (pct < 0) -1 else pct.coerceIn(0, 100)).apply()
    fun usbFixed(c: Context, default: Boolean) = p(c).let { if (it.contains("usb_fixed")) it.getBoolean("usb_fixed", default) else default }
    fun setUsbFixed(c: Context, on: Boolean) = p(c).edit().putBoolean("usb_fixed", on).apply()
    fun usbLimit(c: Context) = p(c).getInt("usb_limit", 80).coerceIn(1, 100)
    fun setUsbLimit(c: Context, pct: Int) = p(c).edit().putInt("usb_limit", pct.coerceIn(1, 100)).apply()
    fun usbDevice(c: Context): String? = p(c).getString("usb_device", null)
    fun setUsbDevice(c: Context, key: String?) = p(c).edit().apply { if (key.isNullOrBlank()) remove("usb_device") else putString("usb_device", key) }.apply()

    /**
     * The queue, leaving home and coming back (Settings → Queue, Handover): taken from the last zone that played when
     * leaving; that zone then stopped; given back home; and the zone it goes to ("": the last zone that played).
     */
    fun queueOut(c: Context) = p(c).getBoolean("queue_out", true)
    fun setQueueOut(c: Context, on: Boolean) = p(c).edit().putBoolean("queue_out", on).apply()
    fun queueStopHome(c: Context) = p(c).getBoolean("queue_stop_home", false)
    fun setQueueStopHome(c: Context, on: Boolean) = p(c).edit().putBoolean("queue_stop_home", on).apply()
    fun queueIn(c: Context) = p(c).getBoolean("queue_in", true)
    fun setQueueIn(c: Context, on: Boolean) = p(c).edit().putBoolean("queue_in", on).apply()
    fun queueZone(c: Context): String = p(c).getString("queue_zone", null).orEmpty()
    fun setQueueZone(c: Context, id: String, name: String) = p(c).edit().putString("queue_zone", id).putString("queue_zone_name", name).apply()
    fun queueZoneName(c: Context): String = p(c).getString("queue_zone_name", null).orEmpty()

    /** The Tailscale engine has joined the tailnet at least once (its state is on disk too). */
    fun engineJoined(c: Context) = p(c).getBoolean("engine_joined", false)
    fun setEngineJoined(c: Context, on: Boolean) = p(c).edit().putBoolean("engine_joined", on).apply()

    /** The app's own id for this phone, made once: Lyrion names this phone's player from it (PhoneId). */
    @Synchronized
    fun deviceId(c: Context): String = p(c).getString("device_id", null)?.takeIf { PhoneId.okDevice(it) }
        ?: UUID.randomUUID().toString().also { p(c).edit().putString("device_id", it).commit() }

    fun playerId(c: Context) = PhoneId.of(deviceId(c))
}
