package com.musicd.material

import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** What Settings' index says of Queue. */
fun queueSaid(c: android.content.Context): String = when {
    !Store.phoneOn(c) -> "Needs this phone as a player"
    Store.queueOut(c) && Store.queueIn(c) -> "Goes with the phone, and comes home"
    Store.queueOut(c) -> "Goes with the phone"
    Store.queueIn(c) -> "Comes home from the phone"
    else -> "Off"
}

/**
 * Settings → Queue (Mallard's auto transfer, Handover): the queue taken along when leaving home, that zone stopped, the
 * phone's queue given back home, and the zone it goes to (Lyrion's players but phones, from the plugin's phone/zones).
 */
@Composable
fun SettingsQueue() {
    val c = LocalContext.current
    val phone = Store.phoneOn(c)
    var out by remember { mutableStateOf(Store.queueOut(c)) }
    var stop by remember { mutableStateOf(Store.queueStopHome(c)) }
    var back by remember { mutableStateOf(Store.queueIn(c)) }
    var zone by remember { mutableStateOf(Store.queueZone(c)) }
    var zones by remember { mutableStateOf<List<Pair<String, String>>?>(null) }
    var lastName by remember { mutableStateOf("") }
    var why by remember { mutableStateOf("") }
    LaunchedEffect(Unit) {
        val base = Reach.base
        if (base == null) { why = "Lyrion can't be reached now, so its zones aren't listed."; return@LaunchedEffect }
        withContext(Dispatchers.IO) { runCatching { Lyrion.get(base, "/musicd/api/phone/zones", 8_000) } }
            .onSuccess { j ->
                val a = j.optJSONArray("zones")
                val list = (0 until (a?.length() ?: 0)).mapNotNull { a?.optJSONObject(it) }.map { it.text("id") to it.text("name") }
                zones = list
                lastName = list.firstOrNull { it.first == j.text("last") }?.second.orEmpty()
            }
            .onFailure { why = if ((it as? Lyrion.Failed)?.code == 404) "Lyrion's MusicD plugin needs updating for this." else "Lyrion didn't list its zones." }
    }

    Header("Queue", "Leaving home and coming back")
    if (!phone) Note("These work while this phone is a player of Lyrion's: Settings → This phone.")
    Card("Leaving home") {
        Toggle("Take the queue with you", "The last zone that played: its queue on the phone, ready to play from the same place. Not when the phone itself played last: its own queue goes on with it", out, phone) {
            out = it; Store.setQueueOut(c, it)
        }
        Rule()
        Toggle("Then stop that zone", "Its music stops and its queue is cleared", stop, phone && out) { stop = it; Store.setQueueStopHome(c, it) }
    }
    Card("Coming home") {
        Toggle("Give the queue back", "The phone's queue on a zone at home, ready to play; a zone playing is left alone", back, phone) {
            back = it; Store.setQueueIn(c, it)
        }
    }
    Card("The zone it goes to") {
        val pick = { id: String, name: String -> zone = id; Store.setQueueZone(c, id, name) }
        Item("The last zone that played", lastName.ifEmpty { null }, trailing = { Radio(zone.isEmpty(), back && phone) { pick("", "") } },
            onClick = if (back && phone) ({ pick("", "") }) else null)
        val list = zones.orEmpty().let { l -> if (zone.isEmpty() || l.any { it.first == zone }) l else l + (zone to Store.queueZoneName(c).ifEmpty { zone }) }
        list.forEach { (id, name) ->
            Rule()
            Item(name, null, trailing = { Radio(zone == id, back && phone) { pick(id, name) } }, onClick = if (back && phone) ({ pick(id, name) }) else null)
        }
    }
    if (why.isNotEmpty()) Note(why)
    Note("The phone's own music is never interrupted: the queue it takes or gives waits for Play. Leaving counts within ten " +
        "minutes of being home.")
}

@Composable
private fun Radio(on: Boolean, enabled: Boolean, click: () -> Unit) =
    RadioButton(on, click, enabled = enabled, colors = RadioButtonDefaults.colors(selectedColor = Look.accent))
