package com.musicd.material

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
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
import com.musicd.material.core.Discovery
import com.musicd.material.core.Server
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Settings → Lyrion: the Lyrion on the home network, found by its discovery or typed, checked before it is kept. */
@Composable
fun SettingsServer() {
    val c = LocalContext.current
    val scope = rememberCoroutineScope()
    var found by remember { mutableStateOf<List<Discovery.Found>?>(null) }
    var typed by remember { mutableStateOf(Store.home(c)?.removePrefix("http://").orEmpty()) }
    var chosen by remember { mutableStateOf(Store.home(c)) }
    var said by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }

    fun choose(base: String) {
        busy = true; said = "Checking $base…"
        scope.launch {
            val ok = withContext(Dispatchers.IO) { Lyrion.answers(base, 4_000) }
            busy = false
            if (ok) { Store.setHome(c, base); chosen = base; said = "Kept. Material opens on it." }
            else said = "Lyrion with MusicD Material didn't answer at $base. Is the plugin installed and Lyrion running?"
        }
    }

    LaunchedEffect(Unit) { found = withContext(Dispatchers.IO) { runCatching { Lyrion.discover(c) }.getOrDefault(emptyList()) } }

    Header("Lyrion", "The server at home. Away from home is reached through it.")
    Card("On this network") {
        val list = found
        when {
            list == null -> Item("Looking…")
            list.isEmpty() -> Item("None found", "Type its address below")
            else -> list.forEachIndexed { i, f ->
                if (i > 0) Rule()
                Item(f.name, f.base + (if (f.base == chosen) " · chosen" else "") + (if (f.version.isNotEmpty()) " · ${f.version}" else "")) { if (!busy) choose(f.base) }
            }
        }
    }
    Card("Or its address") {
        OutlinedTextField(typed, { typed = it }, Modifier.fillMaxWidth().padding(12.dp), singleLine = true,
            placeholder = { Text("192.168.1.10 or lyrion.local:9000") },
            colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = Look.accent, cursorColor = Look.accent, unfocusedBorderColor = Look.hairline))
        Action("Use this address", Modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, bottom = 12.dp)) {
            val b = Server.base(typed)
            if (b == null) said = "That isn't an address: a name or numbers, and a port if it isn't 9000." else if (!busy) choose(b)
        }
    }
    said?.let { Note(it) }
}
