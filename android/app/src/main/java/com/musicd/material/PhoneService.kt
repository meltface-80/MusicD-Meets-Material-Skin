package com.musicd.material

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.widget.Toast
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.datasource.ResolvingDataSource
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.DefaultAudioSink
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.upstream.DefaultLoadErrorHandlingPolicy
import androidx.media3.exoplayer.upstream.LoadErrorHandlingPolicy
import org.json.JSONObject
import java.util.concurrent.Executors

/**
 * THIS PHONE AS ONE OF LYRION'S PLAYERS, kept running while it is one (Settings → This phone): the phone says hello to
 * the plugin (its player started under the id PhoneId names), and PhoneRelay plays what Lyrion sends it. Track addresses
 * are relative and sent where Lyrion is NOW (Reach: home, or away through the phone's Tailscale) as each is opened.
 * Its notification and the lock screen are PhoneSession's: what plays, with Lyrion's buttons for this player.
 * ITS SOUND goes through WordsSink and UsbAudioSink, so with USB direct on a DAC on the port takes it (UsbDac); the app's
 * own Opus decoder (libopus, float) is preferred to Android's 16-bit one.
 * NO RACES: hello and bye run one at a time on one thread, in the order asked; a relay belongs to one hello (a newer
 * start stops the old relay first); every player call is on the main thread.
 */
@OptIn(UnstableApi::class)
class PhoneService : Service() {
    private val main = Handler(Looper.getMainLooper())
    private val work = Executors.newSingleThreadExecutor()
    private var player: ExoPlayer? = null
    private var relay: PhoneRelay? = null
    private var session: PhoneSession? = null
    private var ahead: PhoneAhead? = null
    private val cache by lazy { TrackCache(this) }
    @Volatile private var playerId: String? = null
    /** The plugin sends a track by its id as it is made (it said so at hello: PhoneStream.pm); an older one doesn't. */
    @Volatile private var streams = false
    /** The sink, once the player is built: whether the DAC is what plays. */
    @Volatile private var usbSink: UsbAudioSink? = null
    private val onUsb: () -> Unit = { main.post { usbChanged() } }
    private var reachedVia: String? = null   // the main thread's own: the way the relay was last told of
    private var reachedLocal: Boolean? = null   // and whether it was on Lyrion's subnet then
    /**
     * The way to Lyrion changed (the network moved): the relay goes the new way at once; no relay yet, hello now. On or
     * off Lyrion's subnet (Reach.form), the relay's tracks come in the new form from now on (PhoneRelay.reform).
     */
    private val onReach: (Reach.Result) -> Unit = { r -> main.post { reached(r) } }

    private fun reached(r: Reach.Result) {
        val rl = relay
        val reform = r.local != reachedLocal
        reachedLocal = r.local
        if (r.base != reachedVia) {
            reachedVia = r.base
            if (rl != null) rl.moved() else if (r.base != null) work.execute { hello() }   // a hello already due: begin() keeps one relay
        }
        if (reform) rl?.reform()
    }

    /** The phone's one media session, for the service's life: the lock screen's, the notification's and the car's. */
    private lateinit var media: android.media.session.MediaSession

    override fun onCreate() {
        super.onCreate()
        media = android.media.session.MediaSession(this, "MusicDMaterialPhone").also { token = it.sessionToken }
        UsbDac.listen(onUsb); Reach.listen(onReach)
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        foreground()
        if (intent?.action == ACTION_BUTTON) { intent.getStringExtra(EXTRA_BUTTON)?.let { session?.button(it) }; return START_STICKY }
        if (intent?.action == ACTION_RESTART) { relay?.stop(); relay = null }
        if (relay == null) work.execute { hello() }
        return START_STICKY
    }

    /** Hello to the plugin (finding Lyrion first if need be), then the relay started on the main thread. */
    private fun hello() {
        val base = Reach.base ?: Reach.resolve(this)?.base
        if (base == null) { main.postDelayed({ if (relay == null) work.execute { hello() } }, 15_000); return }
        val id = runCatching {
            Lyrion.post(base, "/musicd/api/phone/hello", helloBody(), 30_000).also { streams = it.optBoolean("streams") }.text("player_id").ifEmpty { null }
        }.getOrNull()
        if (id == null) { main.postDelayed({ if (relay == null) work.execute { hello() } }, 15_000); return }
        playerId = id
        runCatching { Lyrion.post(base, "/musicd/api/players/$id/max-volume", JSONObject().put("max_volume", Store.maxVolume(this))) }
        main.post { begin(id) }
    }

    private fun begin(id: String) {
        relay?.stop()
        val p = ensurePlayer()
        p.stop(); p.clearMediaItems()
        session?.release()
        val s = PhoneSession(this, id, NOTIFICATION, CHANNEL, media, pauseHere = { player?.pause() },
            ownButton = { b, ms -> relay?.ownButton(b, ms) }).also { session = it; it.start(); it.soundOn(usbSink?.usb == true) }
        ahead?.stop()
        val a = PhoneAhead(this, id, cache, waits = { relay?.aheadWaits == true }).also { ahead = it }
        val form = { Reach.form(this) }
        relay = PhoneRelay(p, id, sources, PhoneVolume(this), form, rehello = ::rehelloNow, byIdSources = byId, streams = { streams },
            onSay = { Toast.makeText(this, it, Toast.LENGTH_LONG).show() }, changed = s::changed, cache = cache, ahead = a,
            playingOn = s::playingOn, inTouch = s::inTouch).also { it.start() }
        ready = id
    }

    /** Lyrion let the player go (it restarted): hello again, on the relay's own thread. */
    private fun rehelloNow(): Boolean {
        val base = Reach.base ?: return false
        return runCatching {
            streams = Lyrion.post(base, "/musicd/api/phone/hello", helloBody(), 30_000).optBoolean("streams")
            true
        }.getOrDefault(false)
    }

    /** What the phone says at hello: who it is, the highest rate it takes, and that it plays a track as it is made. */
    private fun helloBody() = JSONObject().put("device_id", Store.deviceId(this)).put("name", Store.phoneName(this))
        .put("max_rate", 192000).put("streams", true)

    /**
     * Each address resolved where Lyrion is now (a track from the phone's cache is a file of its own; any other is a path
     * on Lyrion, sent where it is now); a connection gone quiet given up on, and asked again.
     */
    private fun routed(readTimeoutMs: Int): DataSource.Factory {
        val http = DefaultHttpDataSource.Factory().setConnectTimeoutMs(5_000).setReadTimeoutMs(readTimeoutMs).setAllowCrossProtocolRedirects(true)
        return ResolvingDataSource.Factory(DefaultDataSource.Factory(this, http)) { spec ->
            if (spec.uri.scheme != null) return@Factory spec
            val base = Reach.base ?: throw java.io.IOException("Lyrion can't be reached")
            val there = spec.withUri(Uri.parse(base.trimEnd('/') + spec.uri.toString()))
            Lyrion.login?.let { there.withAdditionalHeaders(mapOf("Authorization" to it)) } ?: there
        }
    }

    /**
     * Mallard's (and Mandarin's): a fetch that fails (no network for a moment, the Wi-Fi left behind) is tried again
     * quickly and for a good while, from where it stopped, while the music plays on from what is held.
     */
    private val retrying = object : DefaultLoadErrorHandlingPolicy(RETRIES) {
        override fun getRetryDelayMsFor(info: LoadErrorHandlingPolicy.LoadErrorInfo): Long {
            val d = super.getRetryDelayMsFor(info)
            return if (d == C.TIME_UNSET) d else minOf(500L * info.errorCount, 2_000L)
        }
    }

    /** The player's bytes and the phone's cache: the relay's /phone/track holds its answer until it is all there (a minute). */
    private val sources by lazy { DefaultMediaSourceFactory(routed(65_000)).setLoadErrorHandlingPolicy(retrying) }

    /**
     * A track by its id (Mallard's slowHttp): the plugin sends it as it is made, so its first bytes can be a few seconds
     * coming, and a seek in one not yet whole waits for it; kept in the phone's cache as it plays (PlayKeeping), when the
     * phone keeps tracks at all (Settings: tracks ahead).
     */
    private val byId by lazy {
        val files = routed(30_000)
        DefaultMediaSourceFactory(DataSource.Factory { PlayKeeping(files.createDataSource(), cache) { Store.aheadCount(this) > 0 } })
            .setLoadErrorHandlingPolicy(retrying)
    }

    /** The one player, built once: its audio through WordsSink and UsbAudioSink, so a USB DAC can take it. */
    private fun ensurePlayer(): ExoPlayer = player ?: ExoPlayer.Builder(this, renderers())
        // Mallard's (Mandarin's): the playing track fetched whole as fast as the network allows, so leaving the house is
        // heard from what is on the phone. Up to 30 minutes or 48 MB ahead; playing starts at 1.5 s held.
        .setLoadControl(DefaultLoadControl.Builder().setBufferDurationsMs(AHEAD_MS, AHEAD_MS, 1_500, 3_000)
            .setTargetBufferBytes(AHEAD_BYTES).setPrioritizeTimeOverSizeThresholds(false).build())
        .setAudioAttributes(AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MUSIC).build(), true)
        .setHandleAudioBecomingNoisy(true)
        .setWakeMode(C.WAKE_MODE_NETWORK)
        .build().also { player = it; it.addListener(object : Player.Listener { override fun onIsPlayingChanged(on: Boolean) { playing = on; if (on) Handover.playing() } }) }

    private fun renderers() = object : DefaultRenderersFactory(this) {
        override fun buildAudioSink(context: Context, enableFloatOutput: Boolean, enableAudioTrackPlaybackParams: Boolean): AudioSink =
            WordsSink(UsbAudioSink(DefaultAudioSink.Builder(context).setEnableFloatOutput(true)
                .setEnableAudioTrackPlaybackParams(enableAudioTrackPlaybackParams).build(), context,
                onRoute = { usb -> session?.soundOn(usb) }).also { usbSink = it })
    }.setEnableAudioFloatOutput(true)
        // The app's own Opus decoder (libopus, float out) ahead of Android's, which gives 16-bit: Opus at 24/48.
        .setExtensionRendererMode(DefaultRenderersFactory.EXTENSION_RENDERER_MODE_PREFER)

    /**
     * USB direct switched, or the DAC came or went: the sink decides when it is configured, so the track is taken up again
     * from where it was and takes the new path. The DAC pulled out while playing through it: paused (Lyrion told, as the
     * pause button does), never on through the loudspeaker.
     */
    private fun usbChanged() {
        val p = player ?: return
        val wasUsb = usbSink?.usb == true
        session?.soundOn(wasUsb && UsbDriver.active)
        val want = Store.usbDirect(this) && UsbDac.device() != null
        if (wasUsb == want && (wasUsb || !UsbDriver.active)) return
        val gone = wasUsb && UsbDac.device() == null
        if (gone) { p.pause(); session?.button("pause") }
        // Only a track under way is taken up again: an idle or finished player prepared would end at once (a "drained").
        val underWay = p.mediaItemCount > 0 && (p.playbackState == Player.STATE_READY || p.playbackState == Player.STATE_BUFFERING)
        val playing = p.playWhenReady
        if (underWay) p.stop()
        if (!want) UsbDriver.close()
        if (underWay) { p.prepare(); p.playWhenReady = playing }
    }

    private fun foreground() {
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(CHANNEL, "This phone as a player", NotificationManager.IMPORTANCE_LOW))
        // What plays, as the session last drew it; before it has, the phone's name.
        val n = session?.drawn ?: Notification.Builder(this, CHANNEL).setSmallIcon(R.drawable.ic_note).setContentTitle(Store.phoneName(this))
            .setContentText("A player of Lyrion's: choose it in Material").setColor(getColor(R.color.accent)).setOngoing(true)
            .setContentIntent(PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)).build()
        if (Build.VERSION.SDK_INT >= 29) startForeground(NOTIFICATION, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK) else startForeground(NOTIFICATION, n)
    }

    override fun onDestroy() {
        UsbDac.unlisten(onUsb)
        Reach.unlisten(onReach)
        relay?.stop(); relay = null
        session?.release(); session = null
        ready = null; token = null
        runCatching { media.isActive = false; media.release() }
        ahead?.stop(); ahead = null
        player?.release(); player = null; usbSink = null
        val id = playerId
        val base = Reach.base
        // Lyrion's player stopped (the plugin pauses it first if it plays), after everything else this thread was asked.
        if (id != null && base != null) work.execute { runCatching { Lyrion.post(base, "/musicd/api/phone/bye", JSONObject().put("player_id", id), 15_000) } }
        work.shutdown()
        playing = false
        super.onDestroy()
    }

    companion object {
        /** Whether the phone's player is playing now (Reach keeps Tailscale ready at home while it does). */
        @Volatile var playing = false
            private set
        /** The service's media session, while it runs (Android Auto's: CarService). */
        @Volatile var token: android.media.session.MediaSession.Token? = null
            private set
        /** The phone's player id once Lyrion has it (hello done): what the car plays on. */
        @Volatile var ready: String? = null
            private set
        private const val AHEAD_MS = 30 * 60_000
        private const val AHEAD_BYTES = 48 * 1024 * 1024
        private const val RETRIES = 40
        private const val CHANNEL = "phone"
        private const val NOTIFICATION = 1
        const val ACTION_BUTTON = "button"
        const val EXTRA_BUTTON = "which"
        private const val ACTION_RESTART = "restart"
        fun start(c: Context) { runCatching { c.startForegroundService(Intent(c, PhoneService::class.java)) } }
        fun restart(c: Context) { runCatching { c.startForegroundService(Intent(c, PhoneService::class.java).setAction(ACTION_RESTART)) } }
        fun stop(c: Context) { c.stopService(Intent(c, PhoneService::class.java)) }
    }
}
