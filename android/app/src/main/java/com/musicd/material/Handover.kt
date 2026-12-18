package com.musicd.material

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.widget.Toast
import com.musicd.material.core.Away
import com.musicd.material.core.Trip
import org.json.JSONObject
import java.util.concurrent.Executors

/**
 * THE QUEUE GOES WITH THE PHONE (Mallard's auto transfer; owner, 10 Dec). Each way to Lyrion decided (Reach) is a step
 * of a trip (core Trip), by where the phone is (Away.place: home is Lyrion's own subnet, owner, 14 Dec, so a VPN that
 * reaches home is away): leaving home, the last zone's queue is asked to the phone's player (the plugin's phone/take),
 * ready to play from the same place; home again, the phone's queue is given to the home zone (phone/give), not playing.
 * Only while the phone is a player of Lyrion's, and as Settings → Queue says. The phone's own playback is left alone.
 * A take waits Trip.SETTLE_MS first: a Wi-Fi drop of a few seconds is no trip (the home zone's queue left where it is).
 * One request at a time, on a thread of its own; the phone's player may still be joining Lyrion when the way changes,
 * so "isn't with Lyrion" (404) is asked again a few times.
 */
object Handover {
    private const val TRIES = 6
    private const val GAP_MS = 5_000L

    private val trip = Trip()
    private val work = Executors.newSingleThreadExecutor { r -> Thread(r, "handover").apply { isDaemon = true } }
    private val main = Handler(Looper.getMainLooper())

    fun start(c: Context) {
        val app = c.applicationContext
        Reach.listen { r -> decided(app, r) }
    }

    /** The phone's player started playing (PhoneService). */
    fun playing() = trip.playing()

    private fun decided(c: Context, r: Reach.Result) {
        when (trip.decided(Away.place(r.way, r.local), System.currentTimeMillis())) {
            Trip.Act.TAKE -> if (Store.phoneOn(c) && Store.queueOut(c)) {
                val n = trip.trip()
                main.postDelayed({
                    if (trip.going(n)) work.execute { take(c) }
                    else PageLog.event("queue: home again within ${Trip.SETTLE_MS / 1000} s of leaving, none taken")
                }, Trip.SETTLE_MS)
            }
            Trip.Act.GIVE -> if (Store.phoneOn(c) && Store.queueIn(c)) work.execute { give(c) }
            Trip.Act.NONE -> {}
        }
    }

    private fun take(c: Context) {
        val body = JSONObject().put("player_id", Store.playerId(c)).put("stop_home", Store.queueStopHome(c))
        val j = ask(c, Away.Way.AWAY, "/musicd/api/phone/take", body) ?: return
        if (j.optBoolean("ok")) {
            trip.took()
            say(c, "The queue from ${j.text("name")} is on the phone, ready to play")
            PageLog.event("queue: ${j.optInt("count")} tracks taken from ${j.text("name")}")
        } else PageLog.event("queue: none taken (${j.text("why")})")
    }

    private fun give(c: Context) {
        val body = JSONObject().put("player_id", Store.playerId(c)).put("home_zone", Store.queueZone(c))
        val j = ask(c, Away.Way.HOME, "/musicd/api/phone/give", body) ?: return
        if (j.optBoolean("ok")) {
            say(c, "Your queue went to ${j.text("name")}, ready to play")
            PageLog.event("queue: ${j.optInt("count")} tracks given to ${j.text("name")}")
        } else PageLog.event("queue: none given (${j.text("why")})")
    }

    /** [path] asked while the phone is still at [place] (Away.place): the answer, or null (said, and logged) when there is none. */
    private fun ask(c: Context, place: Away.Way, path: String, body: JSONObject): JSONObject? {
        for (i in 1..TRIES) {
            val now = Reach.current
            val base = now.base
            if (Away.place(now.way, now.local) != place || base == null) { PageLog.event("queue: the way changed, $path not asked"); return null }
            try {
                return Lyrion.post(base, path, body, 15_000)
            } catch (e: Lyrion.Failed) {
                if (e.code == 409) { say(c, "${e.message}, so your queue stayed on the phone"); PageLog.event("queue: ${e.message}"); return null }
                if (e.code != 404 || e.message == "No such route") { PageLog.event("queue: $path ${e.code} ${e.message}"); return null }
            } catch (e: Exception) {
                PageLog.event("queue: $path ${e.javaClass.simpleName} ${e.message.orEmpty()}")
            }
            if (i < TRIES) Thread.sleep(GAP_MS)
        }
        PageLog.event("queue: $path gave up")
        return null
    }

    private fun say(c: Context, s: String) = main.post { Toast.makeText(c, s, Toast.LENGTH_LONG).show() }
}
