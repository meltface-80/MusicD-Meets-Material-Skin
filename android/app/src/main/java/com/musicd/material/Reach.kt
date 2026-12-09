package com.musicd.material

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import com.musicd.material.core.Away
import com.musicd.material.core.Login
import java.util.concurrent.Executors
import java.util.concurrent.ScheduledFuture
import java.util.concurrent.TimeUnit

/**
 * THE WAY TO LYRION, home or away (Mallard's Away.kt, the app's half). At home Lyrion's own address; when it doesn't
 * answer and Away from home is on, 127.0.0.1 through the phone's Tailscale engine. One decision at a time (@Synchronized
 * [resolve]); the result is read anywhere ([base]). While the app is in use or the phone plays, the engine's lease is
 * renewed, one timer only (it is cancelled before it is set again).
 */
object Reach {
    data class Result(val way: Away.Way, val base: String?, val why: String = "")

    const val LOGIN_WHY = "Lyrion asks for its username and password. Type them in Settings → Lyrion."

    @Volatile var current = Result(Away.Way.NONE, null)
        private set

    /** Where Lyrion is now: its base URL, or null when there is no way. */
    val base: String? get() = current.base
    val away: Boolean get() = current.way == Away.Way.AWAY

    private val timer = Executors.newSingleThreadScheduledExecutor { r -> Thread(r, "reach-lease").apply { isDaemon = true } }
    private var lease: ScheduledFuture<*>? = null
    private var watching = false

    /** Decide afresh. Blocking: seconds at most at home, longer while the engine joins away. */
    @Synchronized
    fun resolve(c: Context): Result {
        watch(c)
        val home = Store.home(c)
        val knock = if (home != null) Lyrion.knock(home) else Login.Knock.NONE
        // Lyrion at home asks for its password: it is here, so not away; the person types it in Settings → Lyrion.
        if (knock == Login.Knock.LOGIN) return set(c, Result(Away.Way.NONE, null, LOGIN_WHY))
        if (knock == Login.Knock.ANSWERS) {
            // Lyrion's tailnet address, kept for when home doesn't answer (the plugin says it once it has joined).
            runCatching { Lyrion.get(home!!, "/musicd/api/status", 4_000).text("tailscale").takeIf { it.isNotEmpty() } }
                .getOrNull()?.let { Store.setTailnet(c, it) }
            return set(c, Result(Away.Way.HOME, home))
        }
        val target = Away.target(Store.tailnet(c))
        val on = Store.awayOn(c)
        val signedIn = PhoneEngine.signedIn(c)
        if (Away.way(false, on, signedIn, target) == Away.Way.AWAY && PhoneEngine.connect(c, target!!)) return set(c, Result(Away.Way.AWAY, Away.BASE))
        val why = if (home == null) "Choose your Lyrion in Settings." else Away.why(on, PhoneEngine.installed(c), signedIn, target)
        return set(c, Result(Away.Way.NONE, null, why))
    }

    private fun set(c: Context, r: Result): Result {
        current = r
        synchronized(this) {
            lease?.cancel(false)
            lease = null
            if (r.way == Away.Way.AWAY) {
                PhoneEngine.keep(Away.LEASE_S)
                lease = timer.scheduleWithFixedDelay({ PhoneEngine.keep(Away.LEASE_S) }, Away.RENEW_MS, Away.RENEW_MS, TimeUnit.MILLISECONDS)
            } else if (PhoneEngine.alive()) PhoneEngine.keep(0)   // home again: the engine may stop itself once unused
        }
        return r
    }

    /** A network change: the engine told the phone's interfaces (it can't list them itself). */
    private fun watch(c: Context) {
        if (watching) return
        watching = true
        runCatching {
            c.applicationContext.getSystemService(ConnectivityManager::class.java).registerDefaultNetworkCallback(object : ConnectivityManager.NetworkCallback() {
                override fun onAvailable(network: Network) { timer.execute { PhoneEngine.sendInterfaces() } }
                override fun onLost(network: Network) { timer.execute { PhoneEngine.sendInterfaces() } }
            })
        }
    }
}
