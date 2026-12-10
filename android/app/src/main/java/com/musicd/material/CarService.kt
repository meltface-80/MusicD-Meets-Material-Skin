package com.musicd.material

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.media.MediaDescription
import android.media.browse.MediaBrowser
import android.media.session.MediaSession
import android.media.session.PlaybackState
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.service.media.MediaBrowserService
import com.musicd.material.core.CarShelf
import java.util.concurrent.Callable
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/**
 * ANDROID AUTO (Mallard's CarService; owner, 10 Dec: "A few options for safe easy and quick selection"). The car browses
 * CarShelf's two tabs, Random (Random album, then Material's Random Releases) and Recently added, and a tap plays the
 * album on THIS PHONE's player (Car.play), whose sound is the car's. The controls are the phone player's own media
 * session (PhoneService's, kept for its life), so the car shows and drives what Lyrion plays on the phone. The phone
 * not a player of Lyrion's: the car says how to make it one. Covers go to the car as pictures: it can't reach Lyrion.
 */
class CarService : MediaBrowserService() {
    private val main = Handler(Looper.getMainLooper())
    private val work = Executors.newFixedThreadPool(2) { r -> Thread(r, "car-lists").apply { isDaemon = true } }
    private val pictures = Executors.newFixedThreadPool(4) { r -> Thread(r, "car-covers").apply { isDaemon = true } }
    private var tokened = false
    private var stand: MediaSession? = null   // while the phone isn't a player: a session that says so

    override fun onCreate() {
        super.onCreate()
        if (Store.phoneOn(this)) { PhoneService.start(this); token(); return }
        stand = MediaSession(this, "MusicDMaterialCar").apply {
            setPlaybackState(PlaybackState.Builder().setState(PlaybackState.STATE_ERROR, 0, 0f).setErrorMessage(NOT_A_PLAYER).build())
            isActive = true
        }.also { sessionToken = it.sessionToken; tokened = true }
    }

    /** The phone player's session, once its service has made it (asked again shortly until then). */
    private fun token() {
        if (tokened) return
        val t = PhoneService.token
        if (t != null) { sessionToken = t; tokened = true } else main.postDelayed(::token, 300)
    }

    override fun onDestroy() {
        main.removeCallbacksAndMessages(null)
        work.shutdownNow(); pictures.shutdownNow()
        stand?.release(); stand = null
        super.onDestroy()
    }

    override fun onGetRoot(clientPackageName: String, clientUid: Int, rootHints: Bundle?): BrowserRoot? {
        if (!CarShelf.mayBrowse(clientPackageName, packageName)) { PageLog.event("car: $clientPackageName may not browse"); return null }
        return BrowserRoot(CarShelf.ROOT, Bundle().apply {
            putBoolean("android.media.browse.CONTENT_STYLE_SUPPORTED", true)
            putInt("android.media.browse.CONTENT_STYLE_PLAYABLE_HINT", 2)   // albums as a grid of covers
        })
    }

    override fun onLoadChildren(parentId: String, result: Result<MutableList<MediaBrowser.MediaItem>>) {
        if (stand != null) { result.sendResult(mutableListOf()); return }
        if (parentId == CarShelf.ROOT) { result.sendResult(CarShelf.TABS.map { (id, title) -> folder(id, title) }.toMutableList()); return }
        result.detach()
        val app = applicationContext
        work.execute {
            // A list that doesn't come (away, the phone's link busy with a track) leaves the car what it showed last.
            val items = runCatching { list(app, parentId) }.fold({ lists[parentId] = it; it }, {
                PageLog.event("car: the list didn't come (${it.message})"); lists[parentId].orEmpty()
            })
            val any = if (parentId == CarShelf.RANDOM) listOf(randomAlbum()) else emptyList()
            runCatching { result.sendResult((any + items).toMutableList()) }
        }
    }

    private fun list(c: Context, tab: String): List<MediaBrowser.MediaItem> {
        val q = CarShelf.query(tab) ?: return emptyList()
        val base = Reach.awaitBase(15_000) ?: throw IllegalStateException("Lyrion can't be reached")
        val albums = CarShelf.albums(Lyrion.rpc(base, Store.playerId(c), q, 20_000))
        val covers = albums.map { a -> pictures.submit(Callable { CarShelf.coverPath(a)?.let { cover(base, it) } }) }
        return albums.mapIndexed { i, a ->
            val d = MediaDescription.Builder().setMediaId(a.mediaId).setTitle(a.title).setSubtitle(a.artist)
            runCatching { covers[i].get(10, TimeUnit.SECONDS) }.getOrNull()?.let { d.setIconBitmap(it) }
            MediaBrowser.MediaItem(d.build(), MediaBrowser.MediaItem.FLAG_PLAYABLE)
        }
    }

    private fun folder(id: String, title: String) =
        MediaBrowser.MediaItem(MediaDescription.Builder().setMediaId(id).setTitle(title).build(), MediaBrowser.MediaItem.FLAG_BROWSABLE)

    /** Random album: any album in the library, chosen when it is tapped (Car.play). */
    private fun randomAlbum() = MediaBrowser.MediaItem(MediaDescription.Builder().setMediaId(CarShelf.ANY).setTitle("Random album")
        .setSubtitle("Any album in your library").setIconBitmap(dice()).build(), MediaBrowser.MediaItem.FLAG_PLAYABLE)

    /** The skin's red tile with a die on it. */
    private fun dice(): Bitmap = diceTile ?: Bitmap.createBitmap(CarShelf.COVER_PX, CarShelf.COVER_PX, Bitmap.Config.ARGB_8888).also { b ->
        val px = CarShelf.COVER_PX.toFloat()
        val c = Canvas(b)
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = getColor(R.color.accent) }
        c.drawRoundRect(RectF(0f, 0f, px, px), px * 0.12f, px * 0.12f, p)
        p.color = 0xFFFFFFFF.toInt()
        val s = px * 0.5f; val o = (px - s) / 2
        c.drawRoundRect(RectF(o, o, o + s, o + s), s * 0.18f, s * 0.18f, p)
        p.color = getColor(R.color.accent)
        val r = s * 0.08f
        for ((x, y) in listOf(0.25f to 0.25f, 0.75f to 0.25f, 0.5f to 0.5f, 0.25f to 0.75f, 0.75f to 0.75f)) c.drawCircle(o + s * x, o + s * y, r, p)
        diceTile = b
    }

    /** A cover as a picture, kept for the car's next look. */
    private fun cover(base: String, path: String): Bitmap? {
        covers[path]?.let { return it }
        val bytes = runCatching { Lyrion.bytes(base, path, 1 shl 20, 10_000) }.getOrNull() ?: return null
        val b = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inPreferredConfig = Bitmap.Config.RGB_565 }) ?: return null
        if (covers.size < 200) covers[path] = b
        return b
    }

    companion object {
        const val NOT_A_PLAYER = "Make this phone a player in MusicD Material: Settings → This phone"
        private val covers = ConcurrentHashMap<String, Bitmap>()
        private val lists = ConcurrentHashMap<String, List<MediaBrowser.MediaItem>>()
        @Volatile private var diceTile: Bitmap? = null
    }
}

/** What the car's taps (and voice) play: an album on this phone's player, from the top (the phone's media session hands them here). */
internal object Car {
    private val work = Executors.newSingleThreadExecutor { r -> Thread(r, "car-play").apply { isDaemon = true } }

    fun play(c: Context, mediaId: String) {
        val app = c.applicationContext
        runCatching { work.execute { runCatching { playNow(app, mediaId) }.onFailure { PageLog.event("car: couldn't play $mediaId (${it.message})") } } }
    }

    /** Voice: the album [query] names (nothing found: nothing played), or with no words an album at random. */
    fun search(c: Context, query: String?) {
        val app = c.applicationContext
        val ask = CarShelf.search(query)
        runCatching { work.execute { runCatching {
            if (ask == null) { playNow(app, CarShelf.ANY); return@runCatching }
            val (player, base) = ready(app) ?: return@runCatching
            val album = CarShelf.albums(Lyrion.rpc(base, player, ask)).firstOrNull()?.id ?: return@runCatching PageLog.event("car: no album for \"$query\"")
            Lyrion.rpc(base, player, CarShelf.play(album))
            PageLog.event("car: album $album playing on the phone (asked for by voice)")
        }.onFailure { PageLog.event("car: couldn't search (${it.message})") } } }
    }

    /** The phone's player started and Lyrion's address now, or null (said in the log). */
    private fun ready(app: Context): Pair<String, String>? {
        if (!Store.phoneOn(app)) return null
        PhoneService.start(app)
        var waited = 0
        while (PhoneService.ready == null && waited < 15_000) { Thread.sleep(250); waited += 250 }
        val player = PhoneService.ready ?: return null.also { PageLog.event("car: the phone's player didn't start") }
        val base = Reach.awaitBase(15_000) ?: return null.also { PageLog.event("car: Lyrion can't be reached") }
        return player to base
    }

    private fun playNow(app: Context, mediaId: String) {
        val (player, base) = ready(app) ?: return
        val album = if (mediaId == CarShelf.ANY) CarShelf.albums(Lyrion.rpc(base, player, CarShelf.ONE_AT_RANDOM)).firstOrNull()?.id
            else CarShelf.albumOf(mediaId)
        album ?: return PageLog.event("car: nothing to play for $mediaId")
        Lyrion.rpc(base, player, CarShelf.play(album))
        PageLog.event("car: album $album playing on the phone" + if (mediaId == CarShelf.ANY) " (at random)" else "")
    }
}
