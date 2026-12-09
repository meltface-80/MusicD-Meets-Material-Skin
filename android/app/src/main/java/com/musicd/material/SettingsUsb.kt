package com.musicd.material

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.widget.Toast
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.musicd.material.core.UsbView
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

/*
 * Settings → This phone → USB DAC (Mallard's block, Mandarin's without its DSD), in the skin's look: what is on the port,
 * Allow, what its descriptors say it takes, USB direct, fixed volume, the DAC's level and its limit, what it is being fed
 * now, and Copy for a report. Read from the app's own driver (UsbDac) every two seconds while shown, at once when the port
 * changes, and after each change here.
 */
@Composable
fun SettingsUsb() {
    val c = LocalContext.current
    var tick by remember { mutableIntStateOf(0) }
    var u by remember { mutableStateOf(UsbView(UsbDac.json(c))) }
    LaunchedEffect(tick) { while (true) { u = withContext(Dispatchers.IO) { UsbView(UsbDac.json(c)) }; delay(2_000) } }
    DisposableEffect(Unit) {
        val main = Handler(Looper.getMainLooper())
        val l: () -> Unit = { main.post { tick++ } }   // the port's news comes on UsbDac's own thread
        UsbDac.listen(l)
        onDispose { UsbDac.unlisten(l) }
    }
    val again: () -> Unit = { tick++ }

    Card("USB DAC") {
        if (!u.attached) { Item("Nothing on the USB port", UsbView.NOTHING); return@Card }
        if (u.devices.size > 1) u.devices.forEachIndexed { i, d ->
            if (i > 0) Rule()
            val pick: () -> Unit = { Store.setUsbDevice(c, d.value); UsbDriver.close(); UsbDac.refresh(c); again() }
            Item(d.words, trailing = {
                RadioButton(d.value == u.chosenDevice, pick, colors = RadioButtonDefaults.colors(selectedColor = Look.accent))
            }, onClick = pick)
        }
        if (u.devices.size > 1) Rule()
        if (!u.permission) {
            Item(u.name, u.error ?: UsbView.ASK)
            Action("Allow", Modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, bottom = 12.dp)) { UsbDac.requestPermission(c); again() }
            return@Card
        }
        if (!u.hasInfo) { Item(u.name, u.error ?: UsbView.READING); return@Card }
        Item(u.name, u.classLine)
        Rule(); Item("Sample rates", u.ratesLine)
        Rule(); Item("Bit depth", u.bitsLine)
        Rule(); Item("Volume", u.volumeLine)
        u.clock?.let { Rule(); Item("Clock now", it) }
    }
    if (!u.attached || !u.permission || !u.hasInfo) return
    Card {
        Toggle("USB direct", u.directNote, u.direct) { on ->
            Store.setUsbDirect(c, on)
            if (on) UsbDriver.forgetVolume(c)
            UsbDac.refresh(c); again()
        }
        if (u.direct) {
            Rule()
            Toggle("Fixed volume", u.fixedNote, u.fixed) { on -> Store.setUsbFixed(c, on); UsbDriver.settingsChanged(); UsbDac.refresh(c); again() }
        }
    }
    Note(UsbView.DIRECT_INFO)
    if (u.direct && !u.fixed) {
        val most = minOf(u.limit, Store.maxVolume(c))
        Card("DAC volume") {
            var level by remember(u.volume) { mutableFloatStateOf(u.volume.toFloat()) }
            Item("Level", "${level.roundToInt()}%")
            Slider(level, { level = it.coerceAtMost(most.toFloat()) }, Modifier.padding(horizontal = 16.dp), valueRange = 0f..100f,
                onValueChangeFinished = { UsbDriver.setVolume(level.roundToInt()); again() }, colors = sliderColors())
            Rule()
            var limit by remember(u.limit) { mutableFloatStateOf(u.limit.toFloat()) }
            Item("Volume limit", "${limit.roundToInt()}%")
            // 10 to 100 in fives, kept once let go.
            Slider(limit, { limit = it }, Modifier.padding(horizontal = 16.dp), valueRange = 10f..100f, steps = 17,
                onValueChangeFinished = { Store.setUsbLimit(c, limit.roundToInt()); UsbDriver.settingsChanged(); again() }, colors = sliderColors())
        }
        Note(UsbView.LIMIT_NOTE)
    }
    u.streaming?.let { s -> Card("Streaming now") { Item(s) } }
    u.streamError?.let { Text(it, color = Look.danger, modifier = Modifier.padding(horizontal = 22.dp, vertical = 4.dp)) }
    Card { Item("Copy diagnostics", UsbView.DIAGNOSTICS_NOTE, onClick = { copy(c) }) }
}

@Composable
private fun sliderColors() = SliderDefaults.colors(thumbColor = Look.accent, activeTrackColor = Look.accent, inactiveTrackColor = Look.hairline)

/** Everything the DAC said about itself, onto the clipboard for a report. */
private fun copy(c: Context) {
    val done = runCatching {
        (c.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager).setPrimaryClip(ClipData.newPlainText("MusicD Material USB DAC", UsbDac.diagnostics(c)))
    }
    Toast.makeText(c, done.fold({ "Copied: paste it into a report" }, { "Couldn't copy: " + (it.message ?: "") }), Toast.LENGTH_SHORT).show()
}
