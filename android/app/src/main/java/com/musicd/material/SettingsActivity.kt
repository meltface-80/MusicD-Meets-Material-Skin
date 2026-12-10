package com.musicd.material

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp

/**
 * THE APP'S OWN SETTINGS, native, in the skin's look (Look.kt), opened from Material's menu (its appSettings link).
 * One page at a time; back goes to the index, then to Material. The pages: Lyrion (SettingsServer), Away from home
 * (SettingsAway), This phone (SettingsPhone), Queue (SettingsQueue), About.
 */
class SettingsActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        setContent { Look.Theme { Pages(::finish) } }
    }

    override fun onResume() { super.onResume(); AppUpdate.resumed(this) }
    override fun onPause() { AppUpdate.paused(); super.onPause() }
}

private enum class Page { INDEX, SERVER, AWAY, PHONE, QUEUE, ABOUT }

@Composable
private fun Pages(close: () -> Unit) {
    var page by rememberSaveable { mutableStateOf(Page.INDEX) }
    val back = { if (page == Page.INDEX) close() else page = Page.INDEX }
    BackHandler(onBack = back)
    Column(Modifier.fillMaxSize().background(Look.bg).safeDrawingPadding().verticalScroll(rememberScrollState())) {
        Text(if (page == Page.INDEX) "‹ Material" else "‹ Settings", color = Look.accent, style = MaterialTheme.typography.bodyLarge,
            modifier = Modifier.padding(start = 12.dp, top = 8.dp).clickable(onClick = back).padding(8.dp))
        when (page) {
            Page.INDEX -> Index { page = it }
            Page.SERVER -> SettingsServer(done = { page = Page.INDEX })
            Page.AWAY -> SettingsAway()
            Page.PHONE -> SettingsPhone()
            Page.QUEUE -> SettingsQueue()
            Page.ABOUT -> About()
        }
        Gap()
    }
}

@Composable
private fun Index(open: (Page) -> Unit) {
    val c = LocalContext.current
    Header("Settings", "MusicD's own. Material's settings are in its menu.")
    Card {
        Item("Lyrion", Store.home(c) ?: "Not chosen yet") { open(Page.SERVER) }
        Rule()
        Item("Away from home", if (PhoneEngine.signedIn(c)) "On: over Tailscale when home doesn't answer" else "Not set up") { open(Page.AWAY) }
        Rule()
        Item("This phone", if (Store.phoneOn(c)) "A player of Lyrion's: ${Store.phoneName(c)}" else "Not a player") { open(Page.PHONE) }
        Rule()
        Item("Queue", queueSaid(c)) { open(Page.QUEUE) }
    }
    val activity = c as? android.app.Activity
    Card("App update") { Item("Update the app", AppUpdate.said.value) { activity?.let { AppUpdate.check(it) } } }
    Card { Item("About") { open(Page.ABOUT) } }
}

@Composable
private fun About() {
    Header("About", "MusicD meets Material")
    Card {
        Item("Version", BuildConfig.VERSION_NAME)
        Rule()
        Item("Material", "Lyrion's Material skin by Craig Drummond, in MusicD's look")
        Rule()
        Item("Away from home", "Mallard's: the phone as a Lyrion player, over your own tailnet")
    }
    Note("The Tailscale engine is Mallard's musicdnet; Tailscale is a trademark of Tailscale Inc.")
    val c = LocalContext.current
    var saved by rememberSaveable { mutableStateOf<String?>(null) }
    Card("Logs") { Item("Save logs", saved ?: "The app's events and the page's errors, as a text file in Downloads") { saved = PageLog.save(c) } }
    Card("Page errors") {
        if (PageLog.errors.isEmpty()) Item("None since the app started")
        PageLog.errors.asReversed().forEachIndexed { i, e -> if (i > 0) Rule(); Item(e) }
    }
}
