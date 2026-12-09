package com.musicd.material

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.musicd.material.core.PhoneStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import kotlin.math.roundToInt

/**
 * Settings → This phone: the phone as one of Lyrion's players (Material lists it with the others, and can move a queue
 * to it), its name, how its tracks come away from home, and its maximum volume (the plugin's VolumeCap: held by Lyrion
 * and by the phone).
 */
@Composable
fun SettingsPhone() {
    val c = LocalContext.current
    val scope = rememberCoroutineScope()
    var on by remember { mutableStateOf(Store.phoneOn(c)) }
    var name by remember { mutableStateOf(Store.phoneName(c)) }
    var quality by remember { mutableStateOf(Store.quality(c)) }
    var max by remember { mutableFloatStateOf(Store.maxVolume(c).toFloat()) }
    var said by remember { mutableStateOf<String?>(null) }

    Header("This phone", "A player of Lyrion's of its own: choose it in Material like any other.")
    Card {
        Toggle("Play on this phone", if (on) "Lyrion lists it as “${Store.phoneName(c)}”" else "Off", on) {
            on = it; Store.setPhoneOn(c, it)
            if (it) PhoneService.start(c) else PhoneService.stop(c)
        }
    }
    Card("Its name in Lyrion") {
        OutlinedTextField(name, { name = it.take(60) }, Modifier.fillMaxWidth().padding(12.dp), singleLine = true,
            colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = Look.accent, cursorColor = Look.accent, unfocusedBorderColor = Look.hairline))
        Action("Keep the name", Modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, bottom = 12.dp)) {
            Store.setPhoneName(c, name); said = "Kept: Lyrion takes it the next time the phone says hello."
            if (on) PhoneService.restart(c)
        }
    }
    Card("Away from home, each track comes as") {
        PhoneStream.QUALITIES.forEachIndexed { i, (v, words) ->
            if (i > 0) Rule()
            Item(words, if (v == "exact") "The file itself, untouched" else "24-bit/48 kHz, made in Lyrion from the file", onClick = { quality = v; Store.setQuality(c, v) }) {
                RadioButton(quality == v, { quality = v; Store.setQuality(c, v) }, colors = RadioButtonDefaults.colors(selectedColor = Look.accent))
            }
        }
    }
    Note("At home every track is bit-perfect. Opus uses far less data on mobile networks: about 9 MB a track at 256 kbps.")
    Card("Maximum volume") {
        Item("Never louder than", if (max >= 100f) "No maximum" else "${max.roundToInt()}%")
        Slider(max, { max = it }, Modifier.padding(horizontal = 16.dp), valueRange = 0f..100f, steps = 19,
            onValueChangeFinished = {
                val v = max.roundToInt()
                Store.setMaxVolume(c, v)
                scope.launch {
                    val base = Reach.base ?: Store.home(c)
                    said = if (base == null) "Kept on the phone; Lyrion takes it when it can be reached."
                    else withContext(Dispatchers.IO) {
                        runCatching { Lyrion.post(base, "/musicd/api/players/${Store.playerId(c)}/max-volume", JSONObject().put("max_volume", v)); null }
                            .getOrElse { e -> if (e is Lyrion.Failed && e.code == 404) "Kept; Lyrion holds it once this phone's player has started." else "Lyrion: ${e.message}" }
                    }
                }
            },
            colors = SliderDefaults.colors(thumbColor = Look.accent, activeTrackColor = Look.accent, inactiveTrackColor = Look.hairline))
    }
    said?.let { Note(it) }
}
