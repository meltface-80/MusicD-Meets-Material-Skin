package com.musicd.material

import android.content.Context
import com.musicd.material.core.AheadAnswer
import com.musicd.material.core.CachePlan
import com.musicd.material.core.NowPlaying
import com.musicd.material.core.PhoneStream
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

/**
 * THE PHONE'S TRACKS FETCHED AHEAD (Mallard's PhoneAhead): asked of the plugin each time Lyrion moves on (the relay says
 * so), the next tracks in Lyrion's order are fetched whole into the phone's cache, nearest first, then room is made.
 * NO RACES: one thread asks and fetches, one ask at a time, in order; an ask made while one waits to run is the same
 * ask; a newer ask ends an older run between tracks (part-way into one only when the form changed: Reach.form); what
 * the relay reads ([plan]) is one value, replaced whole.
 */
internal class PhoneAhead(private val c: Context, private val playerId: String, private val cache: TrackCache) {
    /** Lyrion's order after [askedAt] (the track playing when asked), for playing on by itself (OfflineQueue). */
    data class Plan(val order: List<String>, val askedAt: String?, val names: Map<String, AheadAnswer.Names> = emptyMap())

    @Volatile var plan = Plan(emptyList(), null)
        private set
    /** The key the phone plays now: never let go to make room. */
    @Volatile var playing: String? = null

    private val work = Executors.newSingleThreadExecutor { r -> Thread(r, "phone-ahead").apply { isDaemon = true } }
    private val gen = AtomicInteger()
    private val queued = AtomicBoolean(false)
    @Volatile private var current: String? = null
    @Volatile private var stopped = false

    /** Lyrion moved on ([now]: the track playing, when known): asked again once what runs has reached a track's end. */
    fun ask(now: String?) {
        if (stopped) return
        current = now
        gen.incrementAndGet()
        if (!queued.compareAndSet(false, true)) return
        runCatching { work.execute { queued.set(false); run(gen.get()) } }.onFailure { queued.set(false) }
    }

    fun stop() { stopped = true; gen.incrementAndGet(); work.shutdownNow() }

    private fun run(mine: Int) {
        val base = Reach.base ?: return
        val count = Store.aheadCount(c)
        val form = Reach.form(c)
        val now = current
        val j = runCatching { Lyrion.get(base, PhoneStream.aheadPath(playerId, count, form), 20_000) }.getOrNull() ?: return
        val a = AheadAnswer.parse(j)
        val ids = a.ids
        plan = Plan(ids, now ?: a.playing, plan.names.filterKeys { it == now } + a.names)
        // Each one's cover first (small): the lock screen's, while the phone plays on by itself.
        for (id in listOfNotNull(a.playing) + ids.distinct()) {
            if (gen.get() != mine || stopped) return
            val f = cache.coverFile(id) ?: continue
            if (!f.isFile) cache.fetchTo(base, "/music/$id/cover_${NowPlaying.COVER_PX}x${NowPlaying.COVER_PX}_o", f) { stopped }
        }
        for (id in ids.distinct()) {
            if (gen.get() != mine || stopped) return
            val key = CachePlan.key(id, form)
            // given up part-way once the form has changed (the phone left Lyrion's subnet): never the file over mobile data
            if (!cache.holds(key)) cache.fetch(base, PhoneStream.filePath(id, form), key) { stopped || Reach.form(c) != form }
        }
        cache.trim(Store.aheadGb(c) * 1024L * 1024L * 1024L, ids.map { CachePlan.key(it, form) }.toSet() + listOfNotNull(playing),
            (ids + listOfNotNull(a.playing)).toSet())
    }
}
