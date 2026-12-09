package com.musicd.material

import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.os.Build
import android.widget.Toast
import androidx.core.content.FileProvider
import com.musicd.material.core.CardPicture
import java.io.File

/**
 * The share card's Copy (Material's Now Playing share dialog → NativeReceiver.npShare): the picture is written to the
 * cache's cards folder and put on the phone's clipboard as a content link, ready to paste into another app. The
 * WebView can't put a picture on the clipboard itself. Only the latest card is kept.
 */
object Clipboard {
    /** Called on the WebView's thread: the file is written there, the clipboard set on the main thread. */
    fun copyCard(activity: Activity, dataUrl: String, name: String) {
        val png = CardPicture.png(dataUrl)
        if (png == null) { activity.runOnUiThread { say(activity, "Couldn't copy the card") }; return }
        val dir = File(activity.cacheDir, "cards")
        val file = try {
            dir.mkdirs()
            dir.listFiles()?.forEach { it.delete() }
            File(dir, CardPicture.fileName(name)).also { it.writeBytes(png) }
        } catch (e: Exception) {
            activity.runOnUiThread { say(activity, "Couldn't copy the card") }
            return
        }
        activity.runOnUiThread {
            val uri = FileProvider.getUriForFile(activity, activity.packageName + ".cards", file)
            val clip = ClipData.newUri(activity.contentResolver, "MusicD card", uri)
            (activity.getSystemService(ClipboardManager::class.java))?.setPrimaryClip(clip)
            // Android 13 on shows its own "Copied" for the clipboard; before it, the app says so.
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) say(activity, "Copied")
        }
    }

    private fun say(activity: Activity, text: String) = Toast.makeText(activity, text, Toast.LENGTH_SHORT).show()
}
