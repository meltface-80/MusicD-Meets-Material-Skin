package com.musicd.material.core

/**
 * THE QUEUE GOES WITH THE PHONE (Mallard's Transfer, the pure half; owner, 10 Dec). A trip is the time the phone is away:
 *  - leaving home (away, having been at home within [windowMs]: Mallard's ten minutes) → [Act.TAKE], once a trip: the
 *    queue of the last zone that played comes to the phone (the plugin's phone/take);
 *  - home again after a trip on which the queue was taken ([took]) or the phone played ([playing]) → [Act.GIVE]: the
 *    phone's queue goes to the home zone (phone/give). A trip with neither gives nothing back.
 * No way at all (between Wi-Fi and Tailscale) is neither: it doesn't end a trip, nor start one.
 */
class Trip(private val windowMs: Long = LEAVE_MS) {
    enum class Act { TAKE, GIVE, NONE }

    private var last = Away.Way.NONE
    private var homeAt = 0L
    private var away = false
    private var taken = false
    private var played = false

    /** A decision of the way to Lyrion at [now]: what to do with the queue. */
    @Synchronized
    fun decided(way: Away.Way, now: Long): Act {
        if (last == Away.Way.HOME || way == Away.Way.HOME) homeAt = now   // at home until this moment
        last = way
        return when (way) {
            Away.Way.HOME -> {
                val back = away && (taken || played)
                away = false; taken = false; played = false
                if (back) Act.GIVE else Act.NONE
            }
            Away.Way.AWAY -> if (away) Act.NONE else {
                away = true
                if (homeAt > 0 && now - homeAt <= windowMs) Act.TAKE else Act.NONE
            }
            Away.Way.NONE -> Act.NONE
        }
    }

    /** The queue came to the phone on this trip. */
    @Synchronized fun took() { if (away) taken = true }

    /** The phone played on this trip. */
    @Synchronized fun playing() { if (away) played = true }

    companion object {
        const val LEAVE_MS = 10 * 60_000L
    }
}
