package com.musicd.material

import android.annotation.SuppressLint
import android.content.Intent
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import android.view.View
import android.view.ViewGroup
import android.webkit.HttpAuthHandler
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import android.widget.LinearLayout
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.platform.ComposeView
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import com.musicd.material.core.Login
import com.musicd.material.core.Server

/**
 * Material in the app's own window. The way to Lyrion (Reach: home, or away over Tailscale) is decided off the main
 * thread each time the app comes forward and whenever the phone's network changes (Reach.look); Material is loaded
 * once, from PageServer, whose requests follow the way, so a new way never reloads or covers it. Decisions arrive in
 * the order they were made, so the newest always wins. Material's menu gains
 * the app's Settings and Quit (its appSettings and appQuit links, caught here, never loaded); a page that isn't
 * Lyrion's opens in the browser. While there is no way, the app says why (Overlay), in the skin's look.
 */
class MainActivity : ComponentActivity() {
    private lateinit var web: WebView
    private lateinit var cover: ComposeView
    private lateinit var topBar: View
    private lateinit var bottomBar: View
    private val loadedFor = mutableStateOf<String?>(null)   // the page's address once Material is loaded
    private var loadedHome: String? = null                   // the Lyrion it was loaded for
    private var shownWay: com.musicd.material.core.Away.Way? = null   // the way Material's player list was made for
    private val state = mutableStateOf<Overlay.State>(Overlay.State.Finding)
    private val decided: (Reach.Result) -> Unit = { r -> runOnUiThread { if (!isDestroyed) apply(r) } }
    private var loginTried = false             // the kept password was given for this page (main thread's own)
    private var loginRefused = false           // ...and Lyrion asked again: it didn't take it

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        androidx.core.view.WindowCompat.setDecorFitsSystemWindows(window, false)
        web = WebView(this).apply {
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            settings.mediaPlaybackRequiresUserGesture = false
            setBackgroundColor(getColor(R.color.bg))
            addJavascriptInterface(NativeReceiver({ _, _ -> }, ::colors, { png, name -> Clipboard.copyCard(this@MainActivity, png, name) },
                awayOnly = { if (Reach.away && Store.phoneOn(this@MainActivity)) Store.playerId(this@MainActivity) else "" }), "NativeReceiver")
            webChromeClient = PageLog.client()
            webViewClient = object : WebViewClient() {
                override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean = intercept(request.url.toString())
                override fun onReceivedHttpAuthRequest(view: WebView, handler: HttpAuthHandler, host: String, realm: String) = password(handler, host)
                override fun onPageFinished(view: WebView, url: String) { if (!loginRefused) loginTried = false }
            }
        }
        cover = ComposeView(this).apply { setContent { Overlay.Screen(state.value, ::settings, ::refresh) } }
        // Edge to edge (Android 15 on): the phone's bars are strips of their own, coloured as Material's toolbars.
        topBar = View(this).apply { setBackgroundColor(getColor(R.color.bg)) }
        bottomBar = View(this).apply { setBackgroundColor(getColor(R.color.bg)) }
        val match = ViewGroup.LayoutParams.MATCH_PARENT
        val content = FrameLayout(this).apply { addView(web, FrameLayout.LayoutParams(match, match)); addView(cover, FrameLayout.LayoutParams(match, match)) }
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            addView(topBar, LinearLayout.LayoutParams(match, 0))
            addView(content, LinearLayout.LayoutParams(match, 0, 1f))
            addView(bottomBar, LinearLayout.LayoutParams(match, 0))
        }
        ViewCompat.setOnApplyWindowInsetsListener(root) { _, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout())
            topBar.layoutParams = topBar.layoutParams.apply { height = bars.top }
            bottomBar.layoutParams = bottomBar.layoutParams.apply { height = bars.bottom }
            root.setPadding(bars.left, 0, bars.right, 0)
            insets
        }
        setContentView(root)
        Reach.listen(decided)
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() { if (web.canGoBack()) web.goBack() else finish() }
        })
    }

    override fun onResume() {
        super.onResume()
        Reach.onScreen = true
        AppUpdate.resumed(this)
        refresh()
    }

    override fun onPause() {
        Reach.onScreen = false
        AppUpdate.paused()
        super.onPause()
    }

    /** The way decided afresh, off the main thread (Reach.look); [apply] takes the answer. */
    private fun refresh() {
        if (loadedFor.value == null) { state.value = Overlay.State.Finding; cover.visibility = View.VISIBLE }
        Reach.look(this)
    }

    /**
     * A decision. Material is loaded once, from the app's own address for it (PageServer: the proxy follows the way), so a
     * new way changes nothing on screen: the page keeps what it shows while its requests wait for the way (owner,
     * 10 Dec: "retain the UI and not show it's lost the connection"). The app covers it only before it first loads (or
     * when Lyrion asks for its password); a different Lyrion chosen in Settings loads it afresh. Main thread.
     */
    private fun apply(r: Reach.Result) {
        val base = r.base
        if (base == null) {
            if (loadedFor.value == null) { state.value = Overlay.State.NoWay(r.why, Store.home(this) == null); cover.visibility = View.VISIBLE }
            return
        }
        state.value = Overlay.State.Ready(r.way)
        cover.visibility = View.GONE   // Material's own, every touch
        // Home or away now: Material lists its players again at once (away, only the phone's own: NativeReceiver.awayOnly).
        if (r.way != shownWay && loadedFor.value != null) web.evaluateJavascript("try{bus.\$emit('refreshServerStatus')}catch(e){}", null)
        shownWay = r.way
        val home = Store.home(this)
        if (loadedFor.value == null || home != loadedHome) {
            val page = PageServer.proxy().origin
            loadedFor.value = page; loadedHome = home; loginTried = false; loginRefused = false
            web.loadUrl(Server.materialUrl(page))
        }
        if (Store.phoneOn(this)) PhoneService.start(this)
    }

    /**
     * Lyrion asks Material's page for its password: the kept one, once, and only to the app's own Lyrion. Asked again
     * (it didn't take it), or none kept: the page is left, and the app says what to do (Settings → Lyrion).
     */
    private fun password(handler: HttpAuthHandler, host: String) {
        if (!loginTried && Lyrion.login != null && Login.forHost(loadedFor.value, host)) {
            loginTried = true
            handler.proceed(Store.loginUser(this), Store.loginPassword(this))
            return
        }
        handler.cancel()
        loginRefused = loginTried
        loadedFor.value = null   // loaded afresh once the person has typed them
        state.value = Overlay.State.NoWay(if (loginRefused) "Lyrion didn't take that username and password. Check them in Settings → Lyrion." else Reach.LOGIN_WHY, false)
        cover.visibility = View.VISIBLE
    }

    private fun intercept(url: String): Boolean = when (Server.link(url)) {
        Server.Link.SETTINGS -> { settings(); true }
        Server.Link.QUIT -> { finishAndRemoveTask(); true }
        Server.Link.NONE -> {
            val base = loadedFor.value
            if (base != null && Server.isMaterial(base, url)) false
            else { runCatching { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }; true }
        }
    }

    private fun settings() = startActivity(Intent(this, SettingsActivity::class.java))

    /** Material's toolbar colours, for the phone's own bars (light icons on a light bar: Material's light themes). */
    private fun colors(top: String, bottom: String) = runOnUiThread {
        val t = runCatching { Color.parseColor(top) }.getOrNull() ?: return@runOnUiThread
        val b = runCatching { Color.parseColor(bottom) }.getOrNull() ?: t
        topBar.setBackgroundColor(t)
        bottomBar.setBackgroundColor(b)
        androidx.core.view.WindowCompat.getInsetsController(window, window.decorView).apply {
            isAppearanceLightStatusBars = Color.luminance(t) > 0.5f
            isAppearanceLightNavigationBars = Color.luminance(b) > 0.5f
        }
    }

    override fun onDestroy() {
        Reach.unlisten(decided)
        web.destroy()
        super.onDestroy()
    }
}
