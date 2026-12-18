package com.musicd.material

import android.net.Uri
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.TransferListener
import com.musicd.material.core.PlayKeep
import java.io.File
import java.io.FileOutputStream

/**
 * THE PLAYING TRACK KEPT AS IT PLAYS (Mallard's CacheDataSource over its StreamCache; core PlayKeep): a track the phone
 * plays by its id is written to the phone's cache as the player reads it, and kept once read whole, so it plays from the
 * phone the next time (a step back, playing on by itself away) — never fetched a second time to keep it.
 * NO RACES: written as "<name>.play" and renamed into place only when whole ([PlayKeep.skipAt]: each open on from what
 * is kept; one past it keeps nothing that time), so a file under its name is always a whole track; checked against what
 * was written before it is renamed (a ".play" let go meanwhile, TrackCache.trim, is never kept short). One player's
 * loader uses one of these at a time, as Media3 does.
 */
@androidx.annotation.OptIn(UnstableApi::class)
internal class PlayKeeping(private val upstream: DataSource, private val cache: TrackCache, private val on: () -> Boolean) : DataSource {
    private var key: String? = null       // the track being kept
    private var part: File? = null
    private var out: FileOutputStream? = null
    private var written = 0L               // its bytes kept so far, from its start
    private var total = C.LENGTH_UNSET.toLong()   // its whole length, once known
    private var skip = 0L                  // of this read: bytes kept already
    private var toEnd = false              // this read runs to the end of the track

    override fun addTransferListener(transferListener: TransferListener) = upstream.addTransferListener(transferListener)
    override fun getUri(): Uri? = upstream.uri
    override fun getResponseHeaders(): Map<String, List<String>> = upstream.responseHeaders

    override fun open(dataSpec: DataSpec): Long {
        val n = upstream.open(dataSpec)
        val k = if (runCatching(on).getOrDefault(false)) PlayKeep.keyOf(dataSpec.uri.toString())?.takeUnless(cache::holds) else null
        if (k != key) { drop(); key = k }   // another track (or none): what was kept of the last let go
        val name = key ?: return n
        if (part == null) part = cache.playFile(name)?.also { it.delete() } ?: return n.also { key = null }
        skip = PlayKeep.skipAt(dataSpec.position, written)
        if (skip < 0) return n                                  // past what is kept: nothing kept this time
        toEnd = dataSpec.length == C.LENGTH_UNSET.toLong()
        if (toEnd && n != C.LENGTH_UNSET.toLong()) total = dataSpec.position + n
        out = runCatching { FileOutputStream(part!!, true) }.getOrNull()
        return n
    }

    override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
        val r = upstream.read(buffer, offset, length)
        val o = out ?: return r
        if (r == C.RESULT_END_OF_INPUT) { if (toEnd && skip == 0L) whole(); return r }
        var from = offset
        var count = r
        if (skip > 0) { val s = minOf(skip, count.toLong()).toInt(); skip -= s; from += s; count -= s }
        if (count > 0) {
            try { o.write(buffer, from, count); written += count } catch (_: Exception) { drop(); return r }
        }
        if (total != C.LENGTH_UNSET.toLong() && written >= total) whole()
        return r
    }

    override fun close() {
        runCatching { out?.close() }
        out = null
        upstream.close()
    }

    /** Read whole: kept under its name, when the file holds just what was written (and all of it, when that is known). */
    private fun whole() {
        val name = key ?: return
        val p = part ?: return
        runCatching { out?.close() }
        out = null
        val ok = written > 0 && p.length() == written && (total == C.LENGTH_UNSET.toLong() || written == total)
        val f = cache.file(name)
        if (ok && f != null && p.renameTo(f)) { cache.touch(name); PageLog.event("phone: track ${name.substringAfter('t').substringBefore(':')} kept as it played") }
        else p.delete()
        reset()
    }

    private fun drop() { runCatching { out?.close() }; out = null; part?.delete(); reset() }

    private fun reset() { part = null; written = 0; total = C.LENGTH_UNSET.toLong(); skip = 0; toEnd = false; key = null }
}
