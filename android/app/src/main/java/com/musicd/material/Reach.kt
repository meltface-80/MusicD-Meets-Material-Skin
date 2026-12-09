package com.musicd.material

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import com.musicd.material.core.Away
import com.musicd.material.core.Looks
import com.musicd.material.core.Login
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.Executors
import java.util.concurrent.ScheduledFuture
import java.util.concurrent.TimeUnit

/**
 * THE WAY TO LYRION, home or away (Mallard's Away.kt, the app's half). At home Lyrion's own address; when it doesn't
 * answer and this phone is signed in to Tailscale, 127.0.0.1 through the phone's Tailscale engine. One decision at a time (@Synchronized
 * [resolve]); the result is read anywhere ([base]). While the app is in use or the phone plays, the engine's lease is
 * renewed, one timer only (it is cancelled before it is set again).
 * THE NETWORK CHANGING (Wi-Fi to mobile data and back) is a fresh look, as Mallard's: a moment after Android says so,
 * coalesced, so a flurry is one look ([look]); whoever wants the answer listens ([listen]). A look asked for while one
 * runs makes the running one stale: its Tailscale join gives up at its next step, so "home again" never waits minutes
 * behind a join begun on the network just left.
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
    private val looks = Executors.newSingleThreadExecutor { r -> Thread(r, "reach-look").apply { isDaemon = true } }
    private val turns = Looks()                    // one look waiting at most; a running one overtaken is stale
    private var soon: ScheduledFuture<*>? = null   // the look a network change asked for (one at a time)
    private val listeners = CopyOnWriteArrayList<(Result) -> Unit>()

    /** Told each decision a look makes, on the look's own thread. */
    fun listen(l: (Result) -> Unit) { listeners.add(l) }
    fun unlisten(l: (Result) -> Unit) { listeners.remove(l) }

    /**
     * Decide afresh, off the caller's thread; listeners told. Asked for while a look waits to run: that one. Asked for
     * while one runs: it is stale (its join gives up), and this one runs after it.
     */
    fun look(c: Context) {
        val app = c.applicationContext
        if (!turns.ask()) return
        runCatching {
            looks.execute {
                val mine = turns.begin()
                val r = resolve(app) { turns.stale(mine) }
                for (l in listeners) runCatching { l(r) }
            }
        }.onFailure { turns.dropped() }
    }

    /** A look in [ms], replacing one a network change already asked for. */
    private fun lookIn(c: Context, ms: Long) = synchronized(timer) {
        soon?.cancel(false)
        soon = timer.schedule({ look(c) }, ms, TimeUnit.MILLISECONDS)
    }

    /**
     * Decide afresh. Blocking: seconds at most at home, longer while the engine joins away (given up once [stale] says a
     * newer look was asked for).
     */
    @Synchronized
    fun resolve(c: Context, stale: () -> Boolean = { false }): Result {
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
        val signedIn = PhoneEngine.signedIn(c)
        if (Away.way(false, signedIn, target) == Away.Way.AWAY && PhoneEngine.connect(c, target!!, stale)) return set(c, Result(Away.Way.AWAY, Away.BASE))
        val why = if (home == null) "Choose your Lyrion in Settings." else Away.why(PhoneEngine.installed(c), signedIn, target)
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

    /**
     * A network change: the engine told the phone's interfaces (it can't list them itself), and the way looked at again
     * (Mallard's timings: soon after a network comes, sooner after one goes).
     */
    @Synchronized
    private fun watch(c: Context) {
        if (watching) return
        watching = true
        val app = c.applicationContext
        runCatching {
            app.getSystemService(ConnectivityManager::class.java).registerDefaultNetworkCallback(object : ConnectivityManager.NetworkCallback() {
                override fun onAvailable(network: Network) { timer.execute { PhoneEngine.sendInterfaces() }; lookIn(app, 1_500) }
                override fun onLost(network: Network) { timer.execute { PhoneEngine.sendInterfaces() }; lookIn(app, 300) }
            })
        }
    }
}
