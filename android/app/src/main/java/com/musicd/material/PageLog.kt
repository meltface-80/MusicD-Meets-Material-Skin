package com.musicd.material

import android.webkit.ConsoleMessage
import android.webkit.WebChromeClient
import androidx.compose.runtime.mutableStateListOf

/**
 * The page's errors (Material's JavaScript in the app's WebView), the last few kept in memory and shown in Settings →
 * About, so a feature that does nothing in the app (and works in a browser) says why on a screenshot.
 */
object PageLog {
    private const val KEEP = 20
    val errors = mutableStateListOf<String>()

    fun add(line: String) {
        if (errors.size >= KEEP) errors.removeAt(0)
        errors.add(line)
    }

    /** The WebView's chrome client: console errors (uncaught errors and rejected promises come as these too). */
    fun client(): WebChromeClient = object : WebChromeClient() {
        override fun onConsoleMessage(m: ConsoleMessage): Boolean {
            if (m.messageLevel() == ConsoleMessage.MessageLevel.ERROR) {
                val file = m.sourceId().substringAfterLast('/').substringBefore('?')
                add("${m.message()} ($file:${m.lineNumber()})")
            }
            return false
        }
    }
}
