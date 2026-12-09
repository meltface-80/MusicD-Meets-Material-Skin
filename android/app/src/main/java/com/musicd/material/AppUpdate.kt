package com.musicd.material

import android.app.Activity
import android.app.DownloadManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.Uri
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.os.ParcelFileDescriptor
import android.widget.Toast
import androidx.compose.runtime.mutableStateOf
import androidx.core.content.ContextCompat
import com.musicd.material.core.AppRelease
import org.json.JSONArray
import java.io.IOException
import java.io.InputStream
import java.lang.ref.WeakReference
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.util.concurrent.Executors

/**
 * THE APP UPDATE in the app's Settings (Mallard's AppUpdate): the newest MusicD-Material-x.y.z.apk on this repository's
 * releases (core's [AppRelease]) is downloaded by ANDROID'S OWN DOWNLOAD SERVICE into the shared Downloads folder, one
 * copy, its SHA-256 checked against GitHub's, and then Android's Downloads is opened with it at the top: a tap there
 * installs it over the top (the same signing key, so the settings stay).
 *
 * The app never installs an APK itself (no REQUEST_INSTALL_PACKAGES): Play Protect blocks a sideloaded app that fetches
 * and installs APKs (Mallard, 0.2.0-t32 to t41). Installed from Android's Downloads, the install is the download service's.
 */
object AppUpdate {
    private val work = Executors.newSingleThreadExecutor()
    private val main = Handler(Looper.getMainLooper())
    private const val PREFS = "app_update"
    private const val KEY_ID = "download_id"
    private const val APK = "application/vnd.android.package-archive"

    /** What Settings shows under "App update". */
    val said = mutableStateOf("Version ${BuildConfig.VERSION_NAME}. Tap to look for a newer one.")
    @Volatile private var busy = false

    /** The button: look on GitHub, then download what is newer, or say it is up to date. */
    fun check(a: Activity) {
        if (busy) return
        busy = true
        said.value = "Looking on GitHub…"
        work.execute {
            val found = runCatching { AppRelease.newest(read(AppRelease.LIST)) }
            main.post {
                busy = false
                val r = found.getOrNull()
                when {
                    found.isFailure -> said.value = "Couldn't reach GitHub. Try again in a moment."
                    r == null || !r.newerThan(BuildConfig.VERSION_NAME) -> said.value = "Up to date: version ${BuildConfig.VERSION_NAME}."
                    gone(a) -> said.value = "Version ${r.version} is available. Tap to download it."
                    else -> download(a, r)
                }
            }
        }
    }

    private fun gone(a: Activity) = a.isFinishing || a.isDestroyed

    private fun download(a: Activity, r: AppRelease) {
        val dm = a.getSystemService(Context.DOWNLOAD_SERVICE) as? DownloadManager ?: return browser(a, r)
        val prefs = a.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        prefs.getLong(KEY_ID, -1L).takeIf { it >= 0 }?.let { runCatching { dm.remove(it) } }   // one copy: the last one goes
        val name = "MusicD-Material-${r.version}.apk"
        val id = runCatching {
            dm.enqueue(DownloadManager.Request(Uri.parse(r.url))
                .setTitle("MusicD Material ${r.version}")
                .setDescription("Tap when it has downloaded to install it")
                .setMimeType(APK)
                .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
                .setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, name))
        }.getOrElse { return browser(a, r) }
        prefs.edit().putLong(KEY_ID, id).apply()
        watch(a.applicationContext, dm, id, r)
        said.value = "Downloading version ${r.version}…"
    }

    /** When [id] is done: a file whose SHA-256 isn't GitHub's is removed, never shown. */
    private fun watch(app: Context, dm: DownloadManager, id: Long, r: AppRelease) {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(c: Context, i: Intent) {
                if (i.getLongExtra(DownloadManager.EXTRA_DOWNLOAD_ID, -1L) != id) return
                runCatching { app.unregisterReceiver(this) }
                val status = dm.query(DownloadManager.Query().setFilterById(id)).use { cur ->
                    if (!cur.moveToFirst()) return
                    cur.getInt(cur.getColumnIndexOrThrow(DownloadManager.COLUMN_STATUS))
                }
                if (status != DownloadManager.STATUS_SUCCESSFUL) { said.value = "Version ${r.version} didn't download. Tap to try again."; return }
                work.execute {
                    val ok = runCatching { sha256(ParcelFileDescriptor.AutoCloseInputStream(dm.openDownloadedFile(id))) == r.sha256 }.getOrDefault(false)
                    main.post {
                        if (ok) ready(r)
                        else { runCatching { dm.remove(id) }; said.value = "The download didn't check out, so it was removed. Tap to try again." }
                    }
                }
            }
        }
        ContextCompat.registerReceiver(app, receiver, IntentFilter(DownloadManager.ACTION_DOWNLOAD_COMPLETE), ContextCompat.RECEIVER_EXPORTED)
    }

    private var waiting: AppRelease? = null
    private var front: WeakReference<Activity>? = null

    /** Checked: Android's Downloads in front, the file at the top; the app not on screen, when it next is. */
    private fun ready(r: AppRelease) {
        said.value = "Version ${r.version} has downloaded. Tap MusicD-Material-${r.version}.apk in Downloads to install it."
        waiting = r
        front?.get()?.let { show(it) }
    }

    /** MainActivity's and SettingsActivity's onResume / onPause. */
    fun resumed(a: Activity) { front = WeakReference(a); show(a) }
    fun paused() { front = null }

    private fun show(a: Activity) {
        val r = waiting ?: return
        if (gone(a)) return
        waiting = null
        runCatching { a.startActivity(Intent(DownloadManager.ACTION_VIEW_DOWNLOADS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
            .onFailure { toast(a, "Version ${r.version} has downloaded. Tap Android's notification to install it.") }
    }

    private fun browser(a: Activity, r: AppRelease) {
        runCatching { a.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(r.url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
            .onSuccess { said.value = "Downloading version ${r.version} in the browser. Open it when it's done to install." }
            .onFailure { said.value = "Couldn't start the download. Try again in a moment." }
    }

    private fun sha256(stream: InputStream): String {
        val md = MessageDigest.getInstance("SHA-256")
        stream.use { s -> val buf = ByteArray(64 * 1024); while (true) { val n = s.read(buf); if (n < 0) break; md.update(buf, 0, n) } }
        return md.digest().joinToString("") { "%02x".format(it) }
    }

    private fun read(url: String): JSONArray {
        val c = (URL(url).openConnection() as HttpURLConnection).apply {
            connectTimeout = 10_000; readTimeout = 15_000; useCaches = false
            setRequestProperty("Accept", "application/vnd.github+json")
            setRequestProperty("User-Agent", "MusicD-Material/${BuildConfig.VERSION_NAME}")
        }
        try {
            if (c.responseCode != 200) throw IOException("HTTP ${c.responseCode}")
            return JSONArray(c.inputStream.bufferedReader().readText())
        } finally {
            c.disconnect()
        }
    }

    private fun toast(c: Context, s: String) = Toast.makeText(c, s, Toast.LENGTH_LONG).show()
}
