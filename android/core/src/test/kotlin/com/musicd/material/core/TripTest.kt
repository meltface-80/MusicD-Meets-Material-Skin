package com.musicd.material.core

import com.musicd.material.core.Away.Way.AWAY
import com.musicd.material.core.Away.Way.HOME
import com.musicd.material.core.Away.Way.NONE
import com.musicd.material.core.Trip.Act
import org.junit.Assert.assertEquals
import org.junit.Test

class TripTest {
    private val min = 60_000L

    @Test fun leavingHomeTakesTheQueueOnce() {
        val t = Trip()
        assertEquals(Act.NONE, t.decided(HOME, 0))
        assertEquals(Act.TAKE, t.decided(AWAY, 5 * min))
        assertEquals(Act.NONE, t.decided(AWAY, 6 * min))   // still away: once a trip
    }

    @Test fun aMomentAwayIsNoTrip() {
        // The owner's log: a 13 s Wi-Fi drop. The take waits SETTLE_MS; home first, it is for a trip that is over.
        val t = Trip()
        t.decided(HOME, 0)
        assertEquals(Act.TAKE, t.decided(AWAY, min))
        val n = t.trip()
        assertEquals(true, t.going(n))
        assertEquals(Act.NONE, t.decided(HOME, min + 13_000))    // back: nothing taken, so nothing given
        assertEquals(false, t.going(n))
        assertEquals(Act.TAKE, t.decided(AWAY, min + 20_000))    // away again: a new trip, its own take
        assertEquals(false, t.going(n))                          // …never the old one's
        assertEquals(true, t.going(t.trip()))
        assertEquals(true, t.decided(NONE, min + 25_000) == Act.NONE && t.going(t.trip()))   // no way between: still going
    }

    @Test fun noWayBetweenIsStillLeaving() {
        val t = Trip()
        t.decided(HOME, 0)
        t.decided(NONE, 60 * min)                           // home until this moment
        assertEquals(Act.TAKE, t.decided(AWAY, 69 * min))
    }

    @Test fun tooLongSinceHomeTakesNothing() {
        val t = Trip()
        t.decided(HOME, 0)
        t.decided(NONE, 1 * min)
        assertEquals(Act.NONE, t.decided(AWAY, 12 * min))
    }

    @Test fun startedAwayTakesNothing() {
        assertEquals(Act.NONE, Trip().decided(AWAY, 100 * min))
    }

    @Test fun homeAgainGivesBackOnlyWhatTheTripHad() {
        val t = Trip()
        t.decided(HOME, 0)
        t.decided(AWAY, 1 * min)
        assertEquals(Act.NONE, t.decided(HOME, 30 * min))   // nothing taken, nothing played
        t.decided(AWAY, 31 * min)
        t.took()
        assertEquals(Act.GIVE, t.decided(HOME, 60 * min))
        assertEquals(Act.NONE, t.decided(HOME, 61 * min))   // once
    }

    @Test fun playingAwayGivesBack() {
        val t = Trip()
        t.playing()                                         // at home: not the trip's
        t.decided(AWAY, 0)
        assertEquals(Act.NONE, t.decided(HOME, 1 * min))
        t.decided(AWAY, 2 * min)
        t.playing()
        assertEquals(Act.GIVE, t.decided(HOME, 3 * min))
    }
}
