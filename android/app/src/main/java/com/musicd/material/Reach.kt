package com.musicd.material

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import com.musicd.material.core.Away
import com.musicd.material.core.Looks
import com.musicd.material.core.Login
import com.musicd.material.core.PhoneStream
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.Executors
import java.util.concurrent.ScheduledFuture
import java.util.concurrent.TimeUnit

/**
 * THE WAY TO LYRION, home or away (Mallard's Away.kt, the app's half). At home Lyrion's own address; when it doesn't
 * answer and this phone is signed in to Tailscale, 127.0.0.1 through the phone's Tailscale engine. One decision at a
 * time (@Synchronized [resolve]); the result is read anywhere ([base]), and Material's page waits on it ([awaitBase]).
 *
 * As quick as Mallard's (owner, 10 Dec: "Mallard is more smooth"): on mobile data alone home isn't asked (it can't
 * answer), so the phone is away at once; over Wi-Fi home is asked over Wi-Fi itself, and while at home it takes three
 * misses to count as leaving. At home, while the app is on screen or the phone plays, Tailscale is joined ahead and
 * kept so (Away.warm): leaving home is then a switch, not a join.
 *
 * THE NETWORK CHANGING is a fresh look: a moment after Android says so, coalesced (a pending look only ever comes
 * sooner), so a flurry is one look ([look]); whoever wants the answer listens ([listen]). A look asked for while one
 * runs makes the running one stale: its knocks and join give up at their next step.
 *
 * THE FORM A TRACK COMES IN is not the way (owner, 14 Dec: "when not on the same subnet as Lyrion server then it's using
 * the away from home feature. So if set to opus, then it does opus"): the file itself only on Lyrion's own subnet
 * ([Result.local]), else the form chosen for away ([form]) — Lyrion's home address answering through a VPN included.
 */
object Reach {
    /** [local]: the phone is on Lyrion's own subnet (its Wi-Fi or Ethernet network: Away.sameSubnet). */
    data class Result(val way: Away.Way, val base: String?, val why: String = "", val local: Boolean = false)

    const val LOGIN_WHY = "Lyrion asks for its username and password. Type them in Settings → Lyrion."

    @Volatile var current = Result(Away.Way.NONE, null)
        private set

    /** Where Lyrion is now: its base URL, or null when there is no way. */
    val base: String? get() = current.base
    val away: Boolean get() = current.way == Away.Way.AWAY

    /** The form this phone's tracks come in now: the file itself (null) on Lyrion's subnet, else as Settings chose. */
    fun form(c: Context): String? = PhoneStream.opus(!current.local, Store.quality(c))

    /** The app on screen (MainActivity): Tailscale is kept ready at home while it is, or while the phone plays. */
    @Volatile var onScreen = false

    private val timer = Executors.newSingleThreadScheduledExecutor { r -> Thread(r, "reach-lease").apply { isDaemon = true } }
    private var lease: ScheduledFuture<*>? = null
    private var watching = false
    @Volatile private var app: Context? = null
    private val looks = Executors.newSingleThreadExecutor { r -> Thread(r, "reach-look").apply { isDaemon = true } }
    private val turns = Looks()                    // one look waiting at most; a running one overtaken is stale
    private var soon: ScheduledFuture<*>? = null   // the look a network change asked for (one at a time)
    private var soonAt = 0L
    private var lastNet = ""                       // the default network's kind, last seen
    @Volatile private var onWifi = false           // on Wi-Fi at the last look
    @Volatile private var homeTries = 0            // home asked again on this Wi-Fi (a network change starts it again)
    private val listeners = CopyOnWriteArrayList<(Result) -> Unit>()

    // Decisions counted, so Material's page can wait for the next one after its way failed (PageProxy.Way).
    private val decided = Object()
    private var decisions = 0L
    private var failedAt = -1L

    /** Told each decision a look makes, on the look's own thread. */
    fun listen(l: (Result) -> Unit) { listeners.add(l) }
    fun unlisten(l: (Result) -> Unit) { listeners.remove(l) }

    /**
     * Decide afresh, off the caller's thread; listeners told, then (at home, when wanted) Tailscale joined ahead. Asked
     * for while a look waits to run: that one. Asked for while one runs: it is stale, and this one runs after it.
     */
    fun look(c: Context) {
        val a = c.applicationContext.also { app = it }
        if (!turns.ask()) return
        runCatching {
            looks.execute {
                val mine = turns.begin()
                val stale = { turns.stale(mine) }
                val r = resolve(a, stale) ?: return@execute   // overtaken: the newer look decides
                for (l in listeners) runCatching { l(r) }
                homeWatch(a, r)
                if (r.way == Away.Way.HOME && warmWanted(a) && !stale()) {
                    val ok = PhoneEngine.connect(a, Away.target(Store.tailnet(a))!!, stale)
                    PageLog.event(if (ok) "Tailscale ready at home" else "Tailscale not ready at home yet")
                }
            }
        }.onFailure { turns.dropped() }
    }

    /** A look in [ms], or sooner if one is already due sooner (Mallard's: the Wi-Fi lost, then mobile data come). */
    private fun lookIn(c: Context, ms: Long) = synchronized(timer) {
        val at = System.currentTimeMillis() + ms
        if (soon?.isDone == false && soonAt <= at) return@synchronized
        soon?.cancel(false)
        soonAt = at
        soon = timer.schedule({ look(c) }, ms, TimeUnit.MILLISECONDS)
    }

    /**
     * Lyrion's origin for Material's page now; while there is none, or the last one failed ([failed]), the next decision
     * is waited for, up to [waitMs]. Null: none came.
     */
    fun awaitBase(waitMs: Long): String? {
        val end = System.currentTimeMillis() + waitMs
        var asked = false
        synchronized(decided) {
            while (true) {
                val b = current.base
                if (b != null && decisions > failedAt) return b
                if (!asked) { asked = true; app?.let { look(it) } }
                val left = end - System.currentTimeMillis()
                if (left <= 0) return null
                decided.wait(left)
            }
        }
    }

    /** Lyrion didn't answer Material's page at [base]: looked at again, and the page waits for that look. */
    fun failed(base: String) {
        synchronized(decided) { if (current.base == base) failedAt = decisions }
        PageLog.event("page: Lyrion didn't answer at $base")
        app?.let { look(it) }
    }

    /**
     * Decide afresh. Blocking: a few seconds at most at home, longer while the engine joins away (given up once [stale]
     * says a newer look was asked for).
     */
    @Synchronized
    fun resolve(c: Context, stale: () -> Boolean = { false }): Result? {
        watch(c)
        val home = Store.home(c)
        val (wifi, vpn) = networks(c)
        onWifi = wifi != null
        val local = wifi != null && home != null && onSubnet(c, wifi, home)
        if (stale()) return null
        val done = { r: Result -> set(c, r.copy(local = local)) }
        var knock = Login.Knock.NONE
        if (home != null && Away.askHome(wifi != null, vpn)) {
            val tries = Away.knocks(current.way == Away.Way.HOME, wifi != null)
            for (i in 0 until tries) {
                if (stale()) return null
                knock = Lyrion.knock(home, 2_500, wifi)
                if (knock != Login.Knock.NONE) break
                if (i < tries - 1) Thread.sleep(Away.MISS_GAP_MS)
            }
            if (knock == Login.Knock.NONE && wifi != null) PageLog.event("home: no answer over Wi-Fi at $home")
        }
        if (stale()) return null
        // Lyrion at home asks for its password: it is here, so not away; the person types it in Settings → Lyrion.
        if (knock == Login.Knock.LOGIN) return done(Result(Away.Way.NONE, null, LOGIN_WHY))
        if (knock == Login.Knock.ANSWERS) {
            // Lyrion's tailnet address, kept for when home doesn't answer (the plugin says it once it has joined).
            runCatching { Lyrion.get(home!!, "/musicd/api/status", 4_000).text("tailscale").takeIf { it.isNotEmpty() } }
                .getOrNull()?.let { Store.setTailnet(c, it) }
            return done(Result(Away.Way.HOME, home))
        }
        val target = Away.target(Store.tailnet(c))
        val signedIn = PhoneEngine.signedIn(c)
        if (Away.way(false, signedIn, target) == Away.Way.AWAY && PhoneEngine.connect(c, target!!, stale)) return done(Result(Away.Way.AWAY, Away.BASE))
        if (stale()) return null   // the join given up for a newer look: not "no way", which would stall the page
        val why = if (home == null) "Choose your Lyrion in Settings." else Away.why(PhoneEngine.installed(c), signedIn, target)
        return done(Result(Away.Way.NONE, null, why))
    }

    /**
     * Whether this phone is on Lyrion's own subnet: Lyrion's home address ([home], resolved on [wifi]) inside one of the
     * subnets of [wifi], the phone's Wi-Fi or Ethernet network. Blocking (a name's lookup); no when anything fails.
     */
    private fun onSubnet(c: Context, wifi: Network, home: String): Boolean = runCatching {
        val host = java.net.URI(home).host?.removeSurrounding("[", "]")?.takeIf { it.isNotEmpty() } ?: return false
        val links = c.getSystemService(ConnectivityManager::class.java)?.getLinkProperties(wifi)?.linkAddresses.orEmpty()
            .map { it.address.address to it.prefixLength }
        Away.sameSubnet(wifi.getAllByName(host).map { it.address }, links)
    }.getOrDefault(false)

    /**
     * On Wi-Fi and not home: home asked again in a while (Away.recheckMs), as a Wi-Fi just joined may not have carried
     * the first knock; home, or off Wi-Fi, the count starts again. Only ever brings a look sooner (lookIn).
     */
    private fun homeWatch(c: Context, r: Result) {
        val ms = if (r.way == Away.Way.HOME || !onWifi || Store.home(c) == null) null else Away.recheckMs(homeTries++)
        if (ms == null) { if (r.way == Away.Way.HOME || !onWifi) homeTries = 0; return }
        lookIn(c, ms)
    }

    /** The phone's Wi-Fi or Ethernet network, if it has one (not a VPN), and whether a VPN is up (Mallard's wifi(), vpn()). */
    private fun networks(c: Context): Pair<Network?, Boolean> {
        val cm = c.getSystemService(ConnectivityManager::class.java) ?: return null to false
        var wifi: Network? = null
        var vpn = false
        @Suppress("DEPRECATION") for (n in cm.allNetworks) {
            val caps = cm.getNetworkCapabilities(n) ?: continue
            if (caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN)) { vpn = true; continue }
            if (wifi == null && (caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) || caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET))) wifi = n
        }
        return wifi to vpn
    }

    private fun warmWanted(c: Context) =
        Away.warm(PhoneEngine.signedIn(c), Away.target(Store.tailnet(c)), onScreen, PhoneService.playing)

    private fun set(c: Context, r: Result): Result {
        if (r.way != current.way || r.base != current.base || r.local != current.local)
            PageLog.event("way: ${r.way}${r.base?.let { " $it" } ?: ""}${if (r.local) ", on Lyrion's subnet" else ", off Lyrion's subnet"}${r.why.takeIf { it.isNotEmpty() }?.let { " ($it)" } ?: ""}")
        current = r
        synchronized(this) {
            lease?.cancel(false)
            lease = null
            if (r.way == Away.Way.AWAY || (r.way == Away.Way.HOME && warmWanted(c))) {
                if (r.way == Away.Way.AWAY) PhoneEngine.keep(Away.LEASE_S)
                lease = timer.scheduleWithFixedDelay({ PhoneEngine.keep(Away.LEASE_S) }, Away.RENEW_MS, Away.RENEW_MS, TimeUnit.MILLISECONDS)
            } else if (PhoneEngine.alive()) PhoneEngine.keep(0)   // not wanted: the engine may stop itself once unused
        }
        synchronized(decided) { decisions++; decided.notifyAll() }
        return r
    }

    /**
     * A network change: the engine told the phone's interfaces (it can't list them itself), and the way looked at again
     * (Mallard's timings: soon after a network comes or changes kind, sooner after one goes).
     */
    @Synchronized
    private fun watch(c: Context) {
        if (watching) return
        watching = true
        val app = c.applicationContext
        runCatching {
            app.getSystemService(ConnectivityManager::class.java).registerDefaultNetworkCallback(object : ConnectivityManager.NetworkCallback() {
                override fun onAvailable(network: Network) { homeTries = 0; PageLog.event("network: one came"); timer.execute { PhoneEngine.sendInterfaces() }; lookIn(app, 1_500) }
                override fun onLost(network: Network) { PageLog.event("network: one went"); timer.execute { PhoneEngine.sendInterfaces() }; lookIn(app, 300) }
                override fun onCapabilitiesChanged(network: Network, caps: NetworkCapabilities) {
                    val kind = listOf(NetworkCapabilities.TRANSPORT_WIFI, NetworkCapabilities.TRANSPORT_CELLULAR, NetworkCapabilities.TRANSPORT_ETHERNET,
                        NetworkCapabilities.TRANSPORT_VPN).filter { caps.hasTransport(it) }.joinToString() +
                        (if (caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)) " ok" else "")
                    if (kind == lastNet) return   // signal strength and the like: nothing to look at
                    lastNet = kind
                    timer.execute { PhoneEngine.sendInterfaces() }
                    lookIn(app, 1_500)
                }
            })
        }
    }
}
