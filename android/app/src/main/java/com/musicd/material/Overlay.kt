package com.musicd.material

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.musicd.material.core.Away

/** What the app shows over Material while there is no way to Lyrion yet: finding it, or why not and what to do. */
object Overlay {
    sealed interface State {
        data object Finding : State
        data class NoWay(val why: String, val firstRun: Boolean) : State
        data class Ready(val way: Away.Way) : State
    }

    @Composable
    fun Screen(state: State, onSettings: () -> Unit, onRetry: () -> Unit) = Look.Theme {
        if (state is State.Ready) return@Theme
        Column(Modifier.fillMaxSize().background(Look.bg).padding(32.dp), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
            Text("MusicD", style = MaterialTheme.typography.headlineMedium, color = Look.text)
            Gap()
            when (state) {
                State.Finding -> { CircularProgressIndicator(color = Look.accent); Gap(); Text("Finding Lyrion…", color = Look.dim) }
                is State.NoWay -> {
                    Text(if (state.firstRun) "Welcome. Choose your Lyrion to begin." else state.why, color = Look.dim, textAlign = TextAlign.Center)
                    Gap()
                    Action(if (state.firstRun) "Choose Lyrion" else "Settings", onClick = onSettings)
                    if (!state.firstRun) {
                        Gap()
                        Text("Try again", color = Look.accent, style = MaterialTheme.typography.titleLarge, modifier = Modifier.clickable(onClick = onRetry).padding(8.dp))
                    }
                }
                else -> {}
            }
        }
    }
}
