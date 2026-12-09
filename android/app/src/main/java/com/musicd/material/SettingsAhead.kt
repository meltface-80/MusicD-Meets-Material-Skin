package com.musicd.material

import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import com.musicd.material.core.CachePlan
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Settings → This phone, its tracks kept ahead: how many, the room they may take, and what they take now. */
@Composable
fun SettingsAhead() {
    val c = LocalContext.current
    val scope = rememberCoroutineScope()
    var count by remember { mutableStateOf(Store.aheadCount(c)) }
    var gb by remember { mutableStateOf(Store.aheadGb(c)) }
    var used by remember { mutableLongStateOf(-1L) }
    val cache = remember { TrackCache(c) }
    LaunchedEffect(Unit) { used = withContext(Dispatchers.IO) { cache.used() } }

    Card("Tracks kept ahead") {
        CachePlan.COUNTS.forEachIndexed { i, n ->
            if (i > 0) Rule()
            Item(if (n == 0) "None" else "$n tracks", if (n == 0) "Each track comes as it plays" else null, trailing = {
                RadioButton(count == n, { count = n; Store.setAheadCount(c, n) }, colors = RadioButtonDefaults.colors(selectedColor = Look.accent))
            }, onClick = { count = n; Store.setAheadCount(c, n) })
        }
    }
    Note("The phone fetches the next tracks of Lyrion's queue whole, so they start at once and play on when the signal goes; " +
        "back in touch, Lyrion picks up where the phone got to. Tracks from streaming services come as they play.")
    Card("Room on this phone") {
        CachePlan.SIZES_GB.forEachIndexed { i, n ->
            if (i > 0) Rule()
            Item("$n GB", null, trailing = {
                RadioButton(gb == n, { gb = n; Store.setAheadGb(c, n) }, colors = RadioButtonDefaults.colors(selectedColor = Look.accent))
            }, onClick = { gb = n; Store.setAheadGb(c, n) })
        }
        Rule()
        Item("In use", if (used < 0) "…" else "%.1f GB".format(used / 1073741824.0), onClick = {
            scope.launch { used = withContext(Dispatchers.IO) { cache.clear(); cache.used() } }
        })
    }
    Note("Tap In use to empty it. The least recently played go first when room is needed.")
}
