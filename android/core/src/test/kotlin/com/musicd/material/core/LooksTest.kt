package com.musicd.material.core

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The way to Lyrion looked at again: asks coalesce, and a newer ask makes the running look give up. */
class LooksTest {
    @Test fun aFlurryOfAsksIsOneLook() {
        val l = Looks()
        assertTrue("the first ask queues a look", l.ask())
        assertFalse("asks while it waits join it", l.ask())
        assertFalse(l.ask())
        val t = l.begin()
        assertFalse("the look that started is the newest", l.stale(t))
    }

    @Test fun anAskWhileALookRunsMakesItStaleAndQueuesAnother() {
        val l = Looks()
        l.ask()
        val first = l.begin()
        assertTrue("an ask while one runs queues the next", l.ask())
        assertTrue("the running one is stale: it gives up", l.stale(first))
        val second = l.begin()
        assertFalse(l.stale(second))
    }

    @Test fun aLookThatCouldNotBeQueuedLeavesTheWayOpen() {
        val l = Looks()
        assertTrue(l.ask())
        l.dropped()
        assertTrue("the next ask queues one again", l.ask())
    }
}
