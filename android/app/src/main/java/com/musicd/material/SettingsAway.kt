package com.musicd.material

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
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
import com.musicd.material.core.EngineState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject

/**
 * Settings → Away from home (Mallard's): Lyrion on the owner's tailnet (the plugin's engine: switched on, signed in, its
 * name) and this phone on it (the app's own engine), so Material and this phone's player reach Lyrion from anywhere.
 */
@Composable
fun SettingsAway() {
    val c = LocalContext.current
    val scope = rememberCoroutineScope()
    var on by remember { mutableStateOf(Store.awayOn(c)) }
    var lyrion by remember { mutableStateOf<JSONObject?>(null) }
    var phone by remember { mutableStateOf<EngineState?>(null) }
    var said by remember { mutableStateOf<String?>(null) }
    val home = Store.home(c)

    fun open(url: String?) { if (url != null) runCatching { c.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) } }
    /** A call to the plugin at home, its answer kept as Lyrion's status. */
    fun ask(path: String, body: JSONObject? = null, then: (JSONObject) -> Unit = {}) = scope.launch {
        val base = home ?: run { said = "Choose your Lyrion first (Settings → Lyrion)."; return@launch }
        val r = withContext(Dispatchers.IO) { runCatching { if (body == null) Lyrion.get(base, path) else Lyrion.post(base, path, body, 60_000) } }
        r.onSuccess { lyrion = it; it.text("address").takeIf { a -> a.isNotEmpty() }?.let { a -> Store.setTailnet(c, a) }; then(it) }
            .onFailure { said = "Lyrion: ${it.message}" }
    }
    fun phoneDo(what: (android.content.Context) -> EngineState) = scope.launch {
        phone = withContext(Dispatchers.IO) { runCatching { what(c) }.getOrElse { EngineState("", null, null, emptyList(), it.message) } }
    }

    LaunchedEffect(Unit) {
        ask("/musicd/api/tailscale")
        if (PhoneEngine.installed(c) && PhoneEngine.signedIn(c)) phoneDo { PhoneEngine.status(it) }
    }

    Header("Away from home", "Material and this phone's player, anywhere: over your own tailnet, no VPN and no Tailscale app.")
    Card { Toggle("Away from home", "When Lyrion doesn't answer at home, reach it over Tailscale", on) { on = it; Store.setAwayOn(c, it) } }

    Card("Lyrion on your tailnet") {
        val st = lyrion
        if (st == null) Item(if (home == null) "Choose your Lyrion first" else "Asking Lyrion…")
        else {
            Toggle("Lyrion joins your tailnet", st.text("state"), st.optBoolean("enabled")) { ask("/musicd/api/tailscale/enable", JSONObject().put("on", it)) }
            Rule()
            Item("Name on the tailnet", st.text("hostname"))
            st.text("address").takeIf { it.isNotEmpty() }?.let { Rule(); Item("Address", it) }
            st.text("error").takeIf { it.isNotEmpty() }?.let { Rule(); Item("Last problem", it) }
            if (st.optBoolean("enabled") && st.text("state") == "NeedsLogin") {
                Rule()
                Item("Sign Lyrion in", "Opens Tailscale's sign-in page") { ask("/musicd/api/tailscale/login", JSONObject()) { open(it.text("auth_url").ifEmpty { null }) } }
            }
            if (st.text("state") == "Running") { Rule(); Item("Sign Lyrion out") { ask("/musicd/api/tailscale/logout", JSONObject()) } }
        }
    }
    Note("Lyrion fetches the Tailscale engine when it is switched on, and checks it before running it. Only your own devices get in, and only to Material.")

    Card("This phone on your tailnet") {
        if (!PhoneEngine.installed(c)) Item("Not on this phone", "The Tailscale engine needs a 64-bit ARM phone and a build that carries it")
        else {
            val st = phone
            Item("This phone", st?.words ?: if (PhoneEngine.signedIn(c)) "Asking…" else "Not signed in yet")
            st?.error?.let { Rule(); Item("Last problem", it) }
            Rule()
            if (st?.signedIn == true) Item("Sign this phone out") { phoneDo { PhoneEngine.logout(it) } }
            else Item("Sign this phone in", "Opens Tailscale's sign-in page") {
                scope.launch {
                    val s = withContext(Dispatchers.IO) { runCatching { PhoneEngine.login(c) }.getOrElse { EngineState("", null, null, emptyList(), it.message) } }
                    phone = s; open(s.authUrl)
                }
            }
        }
    }
    Action("Check again", Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
        ask("/musicd/api/tailscale")
        if (PhoneEngine.installed(c)) phoneDo { PhoneEngine.status(it) }
    }
    said?.let { Note(it) }
}
