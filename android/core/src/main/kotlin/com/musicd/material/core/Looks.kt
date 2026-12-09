package com.musicd.material.core

import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

/**
 * Looks at the way to Lyrion, asked for from anywhere (the app coming forward, the network changing; the app's Reach):
 * one waits to run at most, so a flurry of asks is one look; and a look running when another is asked for is stale, so
 * it gives up rather than hold the newer one back (Mallard's ReachLooks, the same rule). Thread-safe.
 */
class Looks {
    private val asked = AtomicInteger()
    private val waiting = AtomicBoolean(false)

    /** A look asked for: true when one must be queued to run, false when one already waits (it serves this ask too). */
    fun ask(): Boolean { asked.incrementAndGet(); return waiting.compareAndSet(false, true) }

    /** The queued look couldn't be queued after all: the next ask queues one. */
    fun dropped() = waiting.set(false)

    /** The queued look starts: its turn, for [stale]. Asks from now on queue a look after it. */
    fun begin(): Int { waiting.set(false); return asked.get() }

    /** Whether a look begun at [turn] has been overtaken by a newer ask. */
    fun stale(turn: Int): Boolean = asked.get() != turn
}
