package com.musicd.material

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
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
import com.musicd.material.core.Discovery
import com.musicd.material.core.Login
import com.musicd.material.core.Server
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Settings → Lyrion: the Lyrion on the home network, found by its discovery (the first found picked already: OK keeps
 * it) or typed, checked before it is kept, then back to Settings ([done]); and its username and password when it has
 * one, checked against it as they are kept (a Lyrion asking for them keeps the page open for them).
 */
@Composable
fun SettingsServer(done: () -> Unit) {
    val c = LocalContext.current
    val scope = rememberCoroutineScope()
    var found by remember { mutableStateOf<List<Discovery.Found>?>(null) }
    var typed by remember { mutableStateOf(Store.home(c)?.removePrefix("http://").orEmpty()) }
    var chosen by remember { mutableStateOf(Store.home(c)) }
    var picked by remember { mutableStateOf<String?>(null) }   // the found Lyrion OK keeps
    var user by remember { mutableStateOf(Store.loginUser(c)) }
    var password by remember { mutableStateOf(Store.loginPassword(c)) }
    var said by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }

    fun choose(base: String) {
        busy = true; said = "Checking $base…"
        scope.launch {
            val k = withContext(Dispatchers.IO) { Lyrion.knock(base, 4_000) }
            busy = false
            if (k != Login.Knock.NONE) { Store.setHome(c, base); chosen = base }
            if (k == Login.Knock.ANSWERS) { done(); return@launch }
            said = when (k) {
                Login.Knock.ANSWERS -> "Kept. Material opens on it."
                Login.Knock.LOGIN -> "Kept. Lyrion asks for its username and password: type them below."
                Login.Knock.NONE -> "Lyrion with MusicD Material didn't answer at $base. Is the plugin installed and Lyrion running?"
            }
        }
    }

    fun keepLogin() {
        if (user.isNotBlank() && !Login.okUser(user.trim())) { said = "A username can't have a colon in it."; return }
        busy = true
        scope.launch {
            val k = withContext(Dispatchers.IO) { Store.setLogin(c, user, password); chosen?.let { Lyrion.knock(it, 4_000) } }
            busy = false
            said = when {
                user.isBlank() -> "Forgotten. The app asks Lyrion without a password."
                k == Login.Knock.ANSWERS -> "Kept. Lyrion took them."
                k == Login.Knock.LOGIN -> "Lyrion didn't take that username and password. They are as Lyrion → Settings → Advanced → Security has them."
                else -> "Kept. Lyrion didn't answer just now; they are tried when it does."
            }
        }
    }

    LaunchedEffect(Unit) {
        val list = withContext(Dispatchers.IO) { runCatching { Lyrion.discover(c) }.getOrDefault(emptyList()) }
        found = list
        // The one kept before if it is here, else the first found: OK keeps it.
        picked = list.firstOrNull { it.base == chosen }?.base ?: list.firstOrNull()?.base
    }

    Header("Lyrion", "The server at home. Away from home is reached through it.")
    Card("On this network") {
        val list = found
        when {
            list == null -> Item("Looking…")
            list.isEmpty() -> Item("None found", "Type its address below")
            else -> {
                list.forEachIndexed { i, f ->
                    if (i > 0) Rule()
                    val pick = { picked = f.base }
                    Item(f.name, f.base + (if (f.base == chosen) " · in use" else "") + (if (f.version.isNotEmpty()) " · ${f.version}" else ""), trailing = {
                        RadioButton(f.base == picked, pick, colors = RadioButtonDefaults.colors(selectedColor = Look.accent))
                    }, onClick = pick)
                }
                Action("OK", Modifier.fillMaxWidth().padding(12.dp)) { picked?.let { if (!busy) choose(it) } }
            }
        }
    }
    Card("Or its address") {
        Field(typed, { typed = it }, "192.168.1.10 or lyrion.local:9000")
        Action("Use this address", Modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, bottom = 12.dp)) {
            val b = Server.base(typed)
            if (b == null) said = "That isn't an address: a name or numbers, and a port if it isn't 9000." else if (!busy) choose(b)
        }
    }
    Card("Its password") {
        Field(user, { user = it.take(100) }, "Username")
        Field(password, { password = it.take(200) }, "Password", secret = true)
        Action("Keep", Modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, bottom = 12.dp)) { if (!busy) keepLogin() }
    }
    Note("Only when Lyrion has one (Lyrion → Settings → Advanced → Security). Kept on this phone only, and sent only to your Lyrion.")
    said?.let { Note(it) }
}
