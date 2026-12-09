package com.musicd.material

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.musicd.material.core.Palette

/*
 * THE SKIN'S LOOK, NATIVE (musicd-np.css: "Apple liquid glass"): its dark ground, glass cards with a hairline edge, the
 * red accent, white text and dimmed secondary text, in the system's own font (Roboto here, as the skin uses the
 * platform's), with bold editorial headers (700, tightened -0.02em). Every native page is built from these.
 */
object Look {
    val bg = Color(Palette.BG)
    val glass = Color(Palette.GLASS)
    val accent = Color(Palette.ACCENT)
    val text = Color(Palette.TEXT)
    val dim = Color(Palette.TEXT_DIM)
    val hairline = Color(Palette.HAIRLINE)
    val danger = Color(Palette.DANGER)
    val good = Color(Palette.GOOD)

    private val colors = darkColorScheme(primary = accent, onPrimary = Color(Palette.ON_ACCENT), background = bg, onBackground = text,
        surface = bg, onSurface = text, surfaceVariant = glass, onSurfaceVariant = dim, outline = hairline, error = danger)
    private val type = Typography(
        headlineMedium = TextStyle(fontSize = 30.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.02).em),
        titleLarge = TextStyle(fontSize = 18.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.02).em),
        titleSmall = TextStyle(fontSize = 13.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 0.02.em),
        bodyLarge = TextStyle(fontSize = 16.sp),
        bodyMedium = TextStyle(fontSize = 14.sp),
    )

    @Composable
    fun Theme(content: @Composable () -> Unit) = MaterialTheme(colorScheme = colors, typography = type, content = content)
}

/** A page's header: the editorial title, and under it what the page is for. */
@Composable
fun Header(title: String, sub: String? = null) {
    Column(Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 12.dp, bottom = 8.dp)) {
        Text(title, style = MaterialTheme.typography.headlineMedium, color = Look.text)
        if (sub != null) Text(sub, style = MaterialTheme.typography.bodyMedium, color = Look.dim, modifier = Modifier.padding(top = 4.dp))
    }
}

/** A group of rows on glass, with its small caption above. */
@Composable
fun Card(caption: String? = null, content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
        if (caption != null) Text(caption.uppercase(), style = MaterialTheme.typography.titleSmall, color = Look.dim, modifier = Modifier.padding(start = 6.dp, bottom = 6.dp))
        Column(Modifier.fillMaxWidth().background(Look.glass, RoundedCornerShape(14.dp)).border(1.dp, Look.hairline, RoundedCornerShape(14.dp)), content = content)
    }
}

/**
 * One row: its label, what it says now, and a tap or a switch. The tap is the LAST parameter, so `Item("x") { open() }`
 * is a tap; what sits at the row's end is named (`trailing = { … }`). (It was the other way round: a trailing lambda
 * meant to be the tap was drawn as the row's end, so it never answered a tap and ran each time the row was drawn.)
 */
@Composable
fun Item(label: String, value: String? = null, trailing: @Composable (() -> Unit)? = null, onClick: (() -> Unit)? = null) {
    Row(Modifier.fillMaxWidth().heightIn(min = 56.dp).let { if (onClick != null) it.clickable(onClick = onClick) else it }.padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(label, style = MaterialTheme.typography.bodyLarge, color = Look.text)
            if (value != null) Text(value, style = MaterialTheme.typography.bodyMedium, color = Look.dim)
        }
        if (trailing != null) { Spacer(Modifier.width(12.dp)); trailing() }
        else if (onClick != null) Text("›", style = MaterialTheme.typography.titleLarge, color = Look.dim)
    }
}

@Composable
fun Toggle(label: String, value: String?, on: Boolean, enabled: Boolean = true, onChange: (Boolean) -> Unit) =
    Item(label, value, trailing = {
        Switch(on, onCheckedChange = onChange, enabled = enabled,
            colors = SwitchDefaults.colors(checkedTrackColor = Look.accent, checkedThumbColor = Look.text, uncheckedTrackColor = Look.hairline))
    }, onClick = if (enabled) ({ onChange(!on) }) else null)

/** A line between rows, the skin's hairline. */
@Composable
fun Rule() = Spacer(Modifier.fillMaxWidth().padding(start = 16.dp).heightIn(min = 1.dp, max = 1.dp).background(Look.hairline))

/** The accent button. */
@Composable
fun Action(text: String, modifier: Modifier = Modifier, onClick: () -> Unit) =
    Button(onClick, modifier, shape = RoundedCornerShape(12.dp), colors = ButtonDefaults.buttonColors(containerColor = Look.accent, contentColor = Look.text)) {
        Text(text, style = MaterialTheme.typography.titleLarge.copy(fontSize = 16.sp))
    }

/** Words under a card: what a setting does. */
@Composable
fun Note(text: String) = Text(text, style = MaterialTheme.typography.bodyMedium, color = Look.dim, modifier = Modifier.padding(horizontal = 22.dp, vertical = 4.dp))

/** A line to type in, in the skin's look; [secret] hides it as typed (a password). */
@Composable
fun Field(value: String, onChange: (String) -> Unit, placeholder: String? = null, secret: Boolean = false) =
    OutlinedTextField(value, onChange, Modifier.fillMaxWidth().padding(12.dp), singleLine = true,
        placeholder = placeholder?.let { { Text(it) } },
        visualTransformation = if (secret) PasswordVisualTransformation() else VisualTransformation.None,
        keyboardOptions = if (secret) KeyboardOptions(keyboardType = KeyboardType.Password) else KeyboardOptions.Default,
        colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = Look.accent, cursorColor = Look.accent, unfocusedBorderColor = Look.hairline))

@Composable
fun Gap() = Spacer(Modifier.heightIn(min = 12.dp))

val Spread = Arrangement.spacedBy(8.dp)
