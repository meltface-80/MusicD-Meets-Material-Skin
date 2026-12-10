package com.musicd.material

import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.drawable.Icon
import android.media.AudioAttributes
import android.media.MediaMetadata
import android.media.VolumeProvider
import android.media.session.MediaSession
import android.media.session.PlaybackState
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.os.Looper
import android.os.SystemClock
import com.musicd.material.core.NowPlaying
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

/**
 * THIS PHONE'S PLAYER ON THE LOCK SCREEN, in the notification and on the headset's buttons (Mallard's NowPlayingService,
 * for the phone's own player only): what it plays comes from Lyrion's `status`, read when the relay hears of a change and
 * every so often besides; the buttons are Lyrion's commands for this player, which then tells the phone (pause also
 * silences the phone at once, so it is never late).
 * NO RACES: Lyrion is asked one thing at a time on one thread, in the order asked, so a reading never straddles a
 * command; the session and the notification are drawn on one thread of their own; a reading asked for while one waits
 * to run is the same reading. Nothing here touches the player but [pauseHere], posted to the main thread.
 */
internal class PhoneSession(
    private val service: Service, private val playerId: String, private val notificationId: Int, private val channel: String,
    /** The service's one session, for its whole life (Android Auto holds on to it: CarService). */
    val session: MediaSession,
    /** Silence the phone's own player now (called on the main thread). */
    private val pauseHere: () -> Unit,
    /** A button for the phone's own player while it plays on by itself: play, pause, next, previous, seek (ms). Main thread. */
    private val ownButton: (String, Long) -> Unit = { _, _ -> },
) {
    private val main = Handler(Looper.getMainLooper())
    private val drawer = HandlerThread("phone-session").apply { start() }
    private val draw = Handler(drawer.looper)
    private val asks = Executors.newSingleThreadExecutor { r -> Thread(r, "phone-session-asks").apply { isDaemon = true } }
    private val readingQueued = AtomicBoolean(false)
    @Volatile private var running = true
    @Volatile private var now: NowPlaying? = null
    /** While the phone plays on by itself (Lyrion out of reach): what it plays, as the relay says; Lyrion isn't asked. */
    @Volatile private var local: NowPlaying? = null
    private var shown: String? = null      // the drawing thread's own
    private var art: Bitmap? = null        // the asking thread's own
    private var artKey: String? = null     // the asking thread's own

    /** The notification as last drawn, for the service to come to the front with again (null: none drawn yet). */
    @Volatile var drawn: Notification? = null
        private set

    init { session.apply {
        setCallback(Buttons(), draw)
        // The phone plays it itself: the volume keys and the lock screen's slider move the phone's media volume.
        setPlaybackToLocal(ANDROID)
        setPlaybackState(state(null))
        isActive = true
    } }

    /**
     * The phone's sound went to a USB DAC ([usb] true) or back to Android: on the DAC, the volume keys and the lock
     * screen's slider move the DAC's level (UsbDriver; shown fixed at fixed volume), not Android's media volume, which the
     * DAC never hears. Drawn on the session's own thread.
     */
    fun soundOn(usb: Boolean) { draw.post { route(usb) } }

    private fun route(usb: Boolean) {
        if (!running) return
        if (!usb) { session.setPlaybackToLocal(ANDROID); return }
        val dac = UsbDriver.controlsVolume
        session.setPlaybackToRemote(object : VolumeProvider(if (dac) VOLUME_CONTROL_ABSOLUTE else VOLUME_CONTROL_FIXED, 100, UsbDriver.level()) {
            override fun onAdjustVolume(direction: Int) { if (direction != 0) UsbDriver.stepVolume(direction > 0); currentVolume = UsbDriver.level() }
            override fun onSetVolumeTo(volume: Int) { UsbDriver.setVolume(volume); currentVolume = UsbDriver.level() }
        })
    }

    private val tick = object : Runnable {
        override fun run() { refresh(); draw.postDelayed(this, if (now?.playing == true) 15_000 else 30_000) }
    }

    fun start() { draw.removeCallbacks(tick); draw.post(tick) }

    /** Something changed (the relay heard of it): read Lyrion again in a moment, once however often it is asked. */
    fun changed() { if (!running) return; draw.removeCallbacks(soon); draw.postDelayed(soon, 700) }
    private val soon = Runnable { refresh() }

    /** The phone plays on by itself: [n] (its names from the tracks kept ahead), its cover [cover] from the cache. */
    fun playingOn(n: NowPlaying, cover: java.io.File?) {
        if (!running) return
        local = n
        runCatching { asks.execute {
            val key = cover?.path
            if (key != artKey) { artKey = key; art = cover?.let { f -> runCatching { picture(f.readBytes()) }.getOrNull() } }
            val a = art
            draw.post { local?.let { if (running) show(it, a) } }
        } }
    }

    /** In touch with Lyrion again: what it says is shown once more. */
    fun inTouch() { if (local == null) return; local = null; refresh() }

    /** A button: from the notification, the lock screen or a headset. */
    fun button(which: String) {
        if (!running) return
        local?.let { l -> val b = if (which == "playpause") NowPlaying.toggle(l) else which; main.post { ownButton(b, 0) }; return }
        val b = if (which == "playpause") NowPlaying.toggle(now) else which
        val cmd = NowPlaying.command(b) ?: return
        if (b == "pause") main.post(pauseHere)
        runCatching { asks.execute { Reach.base?.let { base -> runCatching { Lyrion.rpc(base, playerId, cmd) } } } }
        refresh()
    }

    private fun seek(ms: Long) {
        if (local != null) { main.post { ownButton("seek", ms) }; return }
        val cmd = NowPlaying.command("seek", ms) ?: return
        runCatching { asks.execute { Reach.base?.let { base -> runCatching { Lyrion.rpc(base, playerId, cmd) } } } }
        refresh()
    }

    fun release() {
        running = false
        draw.removeCallbacksAndMessages(null)
        asks.shutdownNow()
        // The session is the service's, kept for the next PhoneSession: its buttons let go now, on the caller's thread,
        // so a callback cleared late can't undo the next one's.
        runCatching { session.setCallback(null) }
        draw.post { drawer.quitSafely() }
    }

    /** Lyrion read once more, after everything asked before it. */
    private fun refresh() {
        if (!running || !readingQueued.compareAndSet(false, true)) return
        runCatching { asks.execute { readingQueued.set(false); read() } }.onFailure { readingQueued.set(false) }
    }

    private fun read() {
        val base = Reach.base ?: return
        if (local != null) return
        val n = runCatching { NowPlaying.parse(Lyrion.rpc(base, playerId, NowPlaying.STATUS)) }.getOrElse { return }
        if (local != null) return   // a reading that straddled the phone's playing on by itself: not shown over it
        if (n?.cover != artKey) {
            artKey = n?.cover
            art = n?.cover?.let { c -> runCatching { picture(Lyrion.bytes(base, c)) }.getOrNull() }
        }
        now = n
        val a = art
        draw.post { if (running) show(n, a) }
    }

    /** The cover no bigger than the lock screen wants, and (Android 12 on) shared, not copied, when handed over. */
    private fun picture(bytes: ByteArray): Bitmap? {
        val px = NowPlaying.COVER_PX
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        var sample = 1
        while (bounds.outWidth / (sample * 2) >= px && bounds.outHeight / (sample * 2) >= px) sample *= 2
        val b = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = sample }) ?: return null
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) b.asShared() else b
    }

    private fun show(n: NowPlaying?, a: Bitmap?) {
        val sig = (n?.shown ?: "-") + "|" + System.identityHashCode(a)
        if (n != null && n.playing) session.setPlaybackState(state(n))   // where it is, every reading (the clock runs on from it)
        if (sig == shown) return
        shown = sig
        runCatching {
            session.setMetadata(MediaMetadata.Builder()
                .putString(MediaMetadata.METADATA_KEY_TITLE, n?.title?.ifEmpty { null } ?: Store.phoneName(service))
                .putString(MediaMetadata.METADATA_KEY_ARTIST, n?.artist ?: "")
                .putString(MediaMetadata.METADATA_KEY_ALBUM, n?.album ?: "")
                .putLong(MediaMetadata.METADATA_KEY_DURATION, n?.durationMs ?: 0)
                .apply { if (a != null) putBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART, a) }
                .build())
            session.setPlaybackState(state(n))
            val note = notification(n, a).also { drawn = it }
            service.getSystemService(NotificationManager::class.java).notify(notificationId, note)
        }
    }

    private fun state(n: NowPlaying?): PlaybackState {
        var actions = PlaybackState.ACTION_PLAY or PlaybackState.ACTION_PAUSE or PlaybackState.ACTION_PLAY_PAUSE or PlaybackState.ACTION_STOP or
            PlaybackState.ACTION_PLAY_FROM_MEDIA_ID or PlaybackState.ACTION_PLAY_FROM_SEARCH
        if (n != null) {
            actions = actions or PlaybackState.ACTION_SKIP_TO_PREVIOUS
            if (n.canNext) actions = actions or PlaybackState.ACTION_SKIP_TO_NEXT
            if (n.durationMs > 0) actions = actions or PlaybackState.ACTION_SEEK_TO
        }
        val s = when (n?.mode) { "play" -> PlaybackState.STATE_PLAYING; "pause" -> PlaybackState.STATE_PAUSED; else -> PlaybackState.STATE_STOPPED }
        return PlaybackState.Builder().setActions(actions)
            .setState(s, n?.positionMs ?: 0, if (s == PlaybackState.STATE_PLAYING) 1f else 0f, SystemClock.elapsedRealtime()).build()
    }

    /** The notification the service keeps up while the phone is a player: what plays, and its buttons. */
    fun notification(n: NowPlaying?, a: Bitmap?): Notification {
        val open = PendingIntent.getActivity(service, 0, Intent(service, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val b = Notification.Builder(service, channel).setSmallIcon(R.drawable.ic_note).setContentIntent(open).setOngoing(true)
            .setShowWhen(false).setVisibility(Notification.VISIBILITY_PUBLIC).setCategory(Notification.CATEGORY_TRANSPORT)
            .setColor(service.getColor(R.color.accent))
        if (n == null) {
            return b.setContentTitle(Store.phoneName(service)).setContentText("A player of Lyrion's: choose it in Material").build()
        }
        b.setContentTitle(n.title.ifEmpty { Store.phoneName(service) })
            .setContentText(listOf(n.artist, n.album).filter { it.isNotBlank() }.joinToString(" - "))
            .addAction(action("Previous", android.R.drawable.ic_media_previous, "previous"))
            .addAction(if (n.playing) action("Pause", android.R.drawable.ic_media_pause, "playpause") else action("Play", android.R.drawable.ic_media_play, "playpause"))
            .addAction(action("Next", android.R.drawable.ic_media_next, "next"))
            .setStyle(Notification.MediaStyle().setMediaSession(session.sessionToken).setShowActionsInCompactView(0, 1, 2))
        if (a != null) b.setLargeIcon(a)
        return b.build()
    }

    private fun action(title: String, icon: Int, which: String): Notification.Action {
        val i = Intent(service, PhoneService::class.java).setAction(PhoneService.ACTION_BUTTON).putExtra(PhoneService.EXTRA_BUTTON, which)
        val p = PendingIntent.getService(service, which.hashCode(), i, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        return Notification.Action.Builder(Icon.createWithResource(service, icon), title, p).build()
    }

    private inner class Buttons : MediaSession.Callback() {
        override fun onPlay() = button("play")
        override fun onPause() = button("pause")
        override fun onStop() = button("pause")
        override fun onSkipToNext() = button("next")
        override fun onSkipToPrevious() = button("previous")
        override fun onSeekTo(pos: Long) = seek(pos)
        override fun onPlayFromMediaId(mediaId: String?, extras: android.os.Bundle?) { if (mediaId != null) Car.play(service, mediaId) }
        override fun onPlayFromSearch(query: String?, extras: android.os.Bundle?) = Car.search(service, query)
    }

    private companion object {
        val ANDROID: AudioAttributes = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build()
    }
}
