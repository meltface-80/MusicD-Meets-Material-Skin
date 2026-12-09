package com.musicd.material

import android.os.Handler
import android.os.Looper
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.MediaSource
import com.musicd.material.core.PhoneReport
import com.musicd.material.core.PhoneStream
import com.musicd.material.core.RelayCommand
import com.musicd.material.core.SseReader
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.Executors

/**
 * This phone's player (Mallard's PhoneRelay, its relay half): the plugin's relay player hands the phone each track Lyrion
 * plays, and this plays them — one ExoPlayer item per track, so gapless — telling the plugin what it plays (started,
 * where it is, the end), which the plugin tells Lyrion. Each track is the file itself (at home always) or, away with Opus
 * chosen, its Opus — decided as it is queued, so a track keeps the form it started in.
 * THREADS: the event channel is read on a thread of its own; every command and every player call happens on the main
 * thread (posted there); reports go out one at a time on their own thread, in order.
 */
internal class PhoneRelay(
    private val player: ExoPlayer, private val playerId: String, private val sources: MediaSource.Factory,
    private val volume: PhoneVolume, private val form: () -> String?,
    /** Hello again (Lyrion let this phone's player go): true when it is back. Blocking. */
    private val rehello: () -> Boolean,
    private val onSay: (String) -> Unit,
    /** What plays changed (a track, a pause, a stop): the lock screen reads Lyrion again. Called on the main thread. */
    private val changed: () -> Unit = {},
) {
    private val main = Handler(Looper.getMainLooper())
    private val reports = Executors.newSingleThreadExecutor()
    @Volatile private var running = true
    private var reader: Thread? = null
    @Volatile private var conn: HttpURLConnection? = null
    private val started = HashSet<Int>()
    private val gainDb = HashMap<Int, Double?>()
    private val forms = HashMap<Int, String>()

    private val listener = object : Player.Listener {
        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) { gain(); if (player.isPlaying) startedNow(); changed() }
        override fun onIsPlayingChanged(isPlaying: Boolean) { if (isPlaying) startedNow(); pos() }
        override fun onPlaybackStateChanged(state: Int) { if (state == Player.STATE_ENDED) report("drained", seq(), 0, false) }
        override fun onPlayerError(error: PlaybackException) {
            val s = seq()
            note("track #$s couldn't play (${error.errorCodeName}: ${error.cause?.message}); skipped")
            report("failed", s, 0, false)
            if (player.hasNextMediaItem()) { player.seekToNextMediaItem(); player.prepare() }
        }
    }
    private val ticker = object : Runnable {
        override fun run() { volume.hold(); if (player.isPlaying) pos(); main.postDelayed(this, 1000) }
    }

    fun start() {
        player.addListener(listener)
        main.postDelayed(ticker, 1000)
        reader = Thread({ listen() }, "relay-events").apply { isDaemon = true; start() }
    }

    fun stop() {
        running = false
        runCatching { conn?.disconnect() }
        reader?.interrupt()
        main.removeCallbacks(ticker)
        player.removeListener(listener)
        reports.shutdown()
    }

    private fun seq(): Int = player.currentMediaItem?.mediaId?.toIntOrNull() ?: 0

    private fun startedNow() {
        val s = seq()
        if (s <= 0 || !started.add(s)) return
        report("started", s, 0, true, forms[s])
    }

    private fun pos() {
        val s = seq()
        if (s in started) report("pos", s, player.currentPosition.coerceAtLeast(0), player.isPlaying)
    }

    /** Lyrion's ReplayGain for the track heard now, as the player's volume (never louder than the file). */
    private fun gain() { player.volume = PhoneReport.gainVolume(gainDb[seq()]) }

    private fun report(ev: String, s: Int, ms: Long, playing: Boolean, f: String? = null) {
        if (!running || s <= 0) return
        val body = PhoneReport.body(playerId, ev, s, ms, playing, f, volume.now())
        post("/musicd/api/phone/report", body)
    }

    private fun note(text: String) = post("/musicd/api/phone/report", PhoneReport.note(playerId, text))

    private fun post(path: String, body: JSONObject) {
        if (!running) return
        runCatching { reports.execute { Reach.base?.let { b -> runCatching { Lyrion.post(b, path, body, 10_000) } } } }
    }

    /** The plugin's event channel, held open; opened again after a moment when it drops. */
    private fun listen() {
        while (running) {
            runCatching {
                val base = Reach.base ?: throw IllegalStateException("Lyrion can't be reached")
                val c = URL(base + PhoneStream.eventsPath(playerId)).openConnection() as HttpURLConnection
                conn = c
                c.connectTimeout = 10_000; c.readTimeout = 45_000   // the plugin pings every 15 s
                c.setRequestProperty("Accept", "text/event-stream")
                if (c.responseCode == 404) { rehello(); throw IllegalStateException("Lyrion had let the player go") }
                if (c.responseCode != 200) throw IllegalStateException("events: HTTP ${c.responseCode}")
                val sse = SseReader()
                BufferedReader(InputStreamReader(c.inputStream, Charsets.UTF_8)).use { r ->
                    while (running) {
                        val line = r.readLine() ?: break
                        val data = sse.line(line) ?: continue
                        val cmd = RelayCommand.parse(data) ?: continue
                        main.post { act(cmd) }
                    }
                }
            }
            if (running) runCatching { Thread.sleep(2_000) }
        }
    }

    /** One command, on the main thread. */
    private fun act(c: RelayCommand) {
        if (!running) return
        if (c.cmd == "stop" || c.cmd == "pause" || c.cmd == "resume" || (c.cmd == "add" && c.fresh)) changed()
        when (c.cmd) {
            "add" -> {
                val f = form()
                val item = MediaItem.Builder().setUri(PhoneStream.trackPath(playerId, c.seq, f)).setMediaId(c.seq.toString())
                    .apply { val m = if (f != null) "audio/ogg" else c.mime; if (m.isNotEmpty()) setMimeType(m) }.build()
                gainDb[c.seq] = c.gainDb
                forms[c.seq] = f ?: "orig"
                val source = sources.createMediaSource(item)
                if (c.fresh) {
                    started.clear()
                    player.setMediaSource(source); player.prepare(); player.playWhenReady = c.play
                } else {
                    player.addMediaSource(source)
                    // Only a fresh add decides whether to play: a next track reaching an idle or ended player goes on as it was.
                    if (player.playbackState == Player.STATE_IDLE || player.playbackState == Player.STATE_ENDED) player.prepare()
                }
                gain()
            }
            "drop" -> for (i in player.mediaItemCount - 1 downTo 0) {
                if (i != player.currentMediaItemIndex && player.getMediaItemAt(i).mediaId == c.seq.toString()) player.removeMediaItem(i)
            }
            "stop" -> { player.stop(); player.clearMediaItems(); started.clear(); gainDb.clear(); forms.clear() }
            "pause" -> player.pause()
            "resume" -> player.play()
            "say" -> onSay(c.text)
            "limit" -> { c.max?.let { volume.limit(it) }; pos() }
            "volume" -> {
                c.mute?.let { volume.mute(it) }
                (c.level ?: if (c.delta != 0) volume.level() + c.delta else null)?.let { volume.set(it) }
                pos()
            }
        }
    }
}
