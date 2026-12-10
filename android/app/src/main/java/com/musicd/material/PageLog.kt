package com.musicd.material

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.webkit.ConsoleMessage
import android.webkit.WebChromeClient
import androidx.compose.runtime.mutableStateListOf
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * WHAT HAPPENED, for a screenshot or a file (owner, 10 Dec: "Would be handy to have a download function for logs").
 * The page's errors (Material's JavaScript in the app's WebView), the last few shown in Settings → About; and the app's
 * own events (each way to Lyrion decided, a request Lyrion refused or couldn't answer, a queue handed over), the last
 * [KEEP_EVENTS] kept in memory. About's Save logs writes both, with the app's version and the phone's, to Downloads.
 */
object PageLog {
    private const val KEEP_ERRORS = 20
    private const val KEEP_EVENTS = 500
    val errors = mutableStateListOf<String>()
    private val events = ArrayDeque<String>()
    private val stamp = SimpleDateFormat("yyyy-MM-dd HH:mm:ss.SSS", Locale.UK)

    /** One of the app's events, timestamped; any thread. */
    fun event(what: String) = synchronized(events) {
        if (events.size >= KEEP_EVENTS) events.removeFirst()
        events.addLast(stamp.format(Date()) + "  " + what)
    }

    /** A page error (main thread): shown in About, and in the events. */
    fun add(line: String) {
        if (errors.size >= KEEP_ERRORS) errors.removeAt(0)
        errors.add(line)
        event("page: $line")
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

    /** The whole log as text: who wrote it, then the events, oldest first. */
    fun text(): String = buildString {
        append("MusicD Material ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE}) on ${Build.MANUFACTURER} ${Build.MODEL}, Android ${Build.VERSION.RELEASE}\n")
        append("Saved ${stamp.format(Date())}. Way now: ${Reach.current.way}${Reach.current.why.takeIf { it.isNotEmpty() }?.let { " ($it)" } ?: ""}\n\n")
        synchronized(events) { events.forEach { append(it).append('\n') } }
    }

    /**
     * Save logs: the log as MusicD-Material-log-<time>.txt in Downloads (Android 10 on: no permission needed); before
     * Android 10, handed to Android's share sheet instead. What to tell the person.
     */
    fun save(c: Context): String {
        val name = "MusicD-Material-log-" + SimpleDateFormat("yyyyMMdd-HHmmss", Locale.UK).format(Date()) + ".txt"
        val body = text().toByteArray()
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
            c.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, String(body)), "Logs")
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            return "Choose where the logs go."
        }
        return runCatching {
            val values = ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, name)
                put(MediaStore.MediaColumns.MIME_TYPE, "text/plain")
                put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS)
            }
            val uri = c.contentResolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values) ?: error("Downloads refused it")
            c.contentResolver.openOutputStream(uri).use { it!!.write(body) }
            "Saved to Downloads: $name"
        }.getOrElse { "Couldn't save the logs: ${it.message}" }
    }
}
