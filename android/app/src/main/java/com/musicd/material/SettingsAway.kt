package com.musicd.material

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.musicd.material.core.Away
import com.musicd.material.core.EngineState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject

/*
 * Settings → Away from home, as Mallard's (its AwayPane and PhoneTailscaleBlock), in the skin's look. Two blocks:
 * Lyrion's built-in Tailscale (switched on or off, its state, Sign in or Sign out, its name and address once joined),
 * and this phone's (its state, Sign in or Sign out, its name and address, and whether it is away now). No switch of its
 * own: once both are signed in, the app goes away by itself whenever Lyrion doesn't answer at home (Reach). Both are
 * read again every few seconds while the page is open, as signing in happens in the browser.
 */
@Composable
fun SettingsAway() {
    Header("Away from home", "Material and this phone's player, anywhere, over your own Tailscale network. No VPN, no Tailscale app.")
    LyrionTailscale()
    PhoneTailscale()
}

/** Lyrion's built-in Tailscale (the plugin's engine), asked of Lyrion whichever way it is reached now. */
@Composable
private fun LyrionTailscale() {
    val c = LocalContext.current
    val scope = rememberCoroutineScope()
    var st by remember { mutableStateOf<JSONObject?>(null) }
    var said by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }

    /** The plugin's Tailscale route; its answer is the status. */
    suspend fun call(path: String, body: JSONObject? = null): JSONObject? {
        val base = Reach.base ?: Store.home(c) ?: run { said = "Choose your Lyrion first: Settings → Lyrion."; return null }
        return withContext(Dispatchers.IO) { runCatching { if (body == null) Lyrion.get(base, path, 8_000) else Lyrion.post(base, path, body, 60_000) } }
            .onSuccess { j -> said = null; j.text("address").takeIf { it.isNotEmpty() }?.let { Store.setTailnet(c, it) } }
            .onFailure {
                if (st == null || body != null) said = if (Reach.base == null) "Lyrion can't be reached right now, at home or through Tailscale." else "Lyrion didn't answer. Try again in a moment."
            }
            .getOrNull()
    }
    fun act(path: String, body: JSONObject, then: (JSONObject) -> Unit = {}) {
        busy = true
        scope.launch { call(path, body)?.let { st = it; then(it) }; busy = false }
    }
    LaunchedEffect(Unit) { while (true) { if (!busy) call("/musicd/api/tailscale")?.let { st = it }; delay(3_000) } }

    Card("Lyrion") {
        val s = st
        when {
            s == null -> Item(said ?: "Asking Lyrion…")
            !s.optBoolean("available") -> Item("Not on this Lyrion", "Its built-in Tailscale can't run here (Windows' packaged Lyrion)")
            else -> {
                val e = EngineState.parse(s)
                val on = s.optBoolean("enabled")
                Toggle("Built-in Tailscale", if (on) e.words else "Off", on, enabled = !busy) { act("/musicd/api/tailscale/enable", JSONObject().put("on", it)) }
                if (on && e.signedIn) {
                    e.dnsName?.let { Rule(); Item("Name", it) }
                    s.text("address").takeIf { it.isNotEmpty() }?.let { Rule(); Item("Address", it.removePrefix("http://")) }
                    Action("Sign out", Modifier.fillMaxWidth().padding(12.dp)) { if (!busy) act("/musicd/api/tailscale/logout", JSONObject()) }
                } else if (on && s.text("state") != "Starting") {
                    Action("Sign in", Modifier.fillMaxWidth().padding(12.dp)) {
                        if (!busy) e.authUrl?.let { open(c, it) } ?: act("/musicd/api/tailscale/login", JSONObject()) { r -> EngineState.parse(r).authUrl?.let { open(c, it) } }
                    }
                }
                e.error?.let { Problem(it) }
            }
        }
    }
    val s = st
    Note(when {
        s != null && s.optBoolean("enabled") && EngineState.parse(s).signedIn ->
            "On your tailnet as “${s.text("hostname")}”. Only your own devices get in, and only to Material."
        else -> "Sign in with the same Tailscale account as your phone. Lyrion then joins your tailnet by itself: nothing to install, no ports to open. Free for personal use."
    })
}

/** Tailscale on this phone (the app's own engine): signed in once, and the app reaches Lyrion through it when away. */
@Composable
private fun PhoneTailscale() {
    val c = LocalContext.current
    val scope = rememberCoroutineScope()
    val installed = remember { PhoneEngine.installed(c) }
    var st by remember { mutableStateOf<EngineState?>(null) }
    var said by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }

    fun act(call: (Context) -> EngineState, then: (EngineState) -> Unit = {}) {
        busy = true
        scope.launch {
            withContext(Dispatchers.IO) { runCatching { call(c) } }
                .onSuccess { st = it; then(it) }.onFailure { Toast.makeText(c, it.message ?: "Tailscale didn't answer", Toast.LENGTH_LONG).show() }
            busy = false
            Reach.look(c)   // signed in or out: the way to Lyrion may have changed
        }
    }
    if (installed) LaunchedEffect(Unit) {
        while (true) {
            if (!busy) withContext(Dispatchers.IO) { runCatching { PhoneEngine.status(c) } }
                .onSuccess { st = it; said = null }.onFailure { said = it.message ?: "The engine didn't answer" }
            delay(2_000)
        }
    }

    Card("This phone") {
        if (!installed) { Item("Not on this phone", "Tailscale for the phone needs a 64-bit phone"); return@Card }
        val s = st
        Item("Status", s?.words ?: said ?: "Starting…")
        if (s != null && s.signedIn) {
            s.dnsName?.let { Rule(); Item("Name", it) }
            s.address?.let { Rule(); Item("Address", it) }
            Rule(); Item("Now", Away.now(Reach.current.way))
            Action("Sign out", Modifier.fillMaxWidth().padding(12.dp)) { if (!busy) act({ PhoneEngine.logout(it) }) }
        } else if (s != null) {
            Action("Sign in", Modifier.fillMaxWidth().padding(12.dp)) {
                if (!busy) s.authUrl?.let { open(c, it) } ?: act({ PhoneEngine.login(it) }) { r -> r.authUrl?.let { open(c, it) } }
            }
        }
        s?.error?.let { Problem(it) }
    }
    val target = Away.target(Store.tailnet(c))
    Note("Sign in with the same Tailscale account as Lyrion. Away from home, the app then reaches Lyrion through it by itself. " +
        if (target != null) "Lyrion is at $target on your tailnet." else "Lyrion's tailnet address isn't known yet: sign Lyrion in above while at home.")
}

@Composable
private fun Problem(text: String) = Text(text, color = Look.danger, modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp))

private fun open(c: Context, url: String) { runCatching { c.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) } }
