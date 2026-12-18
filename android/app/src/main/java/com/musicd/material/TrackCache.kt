package com.musicd.material

import android.content.Context
import com.musicd.material.core.CachePlan
import com.musicd.material.core.TrackSource
import java.io.File

/**
 * THE PHONE'S KEPT TRACKS (Mallard's StreamCache): each a file named by its key (CachePlan.fileName: the track's id and
 * form), in the app's own cache folder. NO RACES: a track is written as "<name>.part" and renamed into place only when
 * it is whole (as long as Lyrion said), so a file under its name is always a whole track; only PhoneAhead's one thread
 * writes; a file being played is never let go to make room.
 */
class TrackCache(context: Context) {
    val dir = File(context.applicationContext.cacheDir, "ahead").apply { mkdirs() }

    fun file(key: String): File? = CachePlan.fileName(key)?.let { File(dir, it) }
    /** Where the playing track [key] is written as it plays (PlayKeeping), until it is whole. */
    fun playFile(key: String): File? = CachePlan.fileName(key)?.let { File(dir, "$it.play") }
    fun holds(key: String): Boolean = file(key)?.isFile == true
    /** Played now: the last to go when room is made. */
    fun touch(key: String) { file(key)?.setLastModified(System.currentTimeMillis()) }

    private fun writing(n: String) = n.endsWith(".part") || n.endsWith(".play")
    private fun kept(): List<File> = dir.listFiles()?.filter { it.isFile && !writing(it.name) }.orEmpty()
    fun used(): Long = kept().sumOf { it.length() }
    fun clear() { dir.listFiles()?.forEach { if (!writing(it.name)) it.delete() } }

    /** Track [id]'s cover (the lock screen's, while the phone plays on by itself). */
    fun coverFile(id: String): File? = if (TrackSource.okId(id)) File(dir, "c$id.jpg") else null

    /** Lyrion's [path] kept as [key]: whole, or not at all. Blocking; [stop] is asked between pieces. */
    fun fetch(base: String, path: String, key: String, stop: () -> Boolean): Boolean = file(key)?.let { fetchTo(base, path, it, stop) } ?: false

    /** Lyrion's [path] kept as [f]: whole, or not at all. */
    fun fetchTo(base: String, path: String, f: File, stop: () -> Boolean): Boolean {
        val part = File(dir, f.name + ".part")
        val c = Lyrion.open(base, path, 200_000)   // the plugin may hold the answer while it makes the track (3 minutes)
        try {
            if (c.responseCode != 200) return false
            val want = c.contentLengthLong
            c.inputStream.use { i -> part.outputStream().use { o ->
                val buf = ByteArray(64 * 1024)
                while (true) { if (stop()) return false; val n = i.read(buf); if (n < 0) break; o.write(buf, 0, n) }
            } }
            if (part.length() == 0L || (want >= 0 && part.length() != want)) return false
            return part.renameTo(f)
        } catch (_: Exception) {
            return false
        } finally {
            c.disconnect()
            part.delete()   // gone already when it was renamed
        }
    }

    /** Room made under [cap] bytes, the least recently used first, never one of [keep] (keys); a cover goes with its track. */
    fun trim(cap: Long, keep: Set<String>, keepCovers: Set<String> = emptySet()) {
        // a playing track's keeping left (the player moved on part-way): let go once nothing has been written to it a while
        val stale = System.currentTimeMillis() - 30 * 60_000L
        dir.listFiles()?.forEach { if (it.name.endsWith(".play") && it.lastModified() < stale) it.delete() }
        val names = keep.mapNotNull { CachePlan.fileName(it) }.toSet()
        val files = kept().filterNot { it.name.startsWith("c") }.associateBy { it.name }
        for (n in CachePlan.trim(files.values.map { CachePlan.Kept(it.name, it.length(), it.lastModified()) }, cap, names)) files[n]?.delete()
        val tracks = kept().filter { it.name.startsWith("t") }.map { it.name.substringBefore('_').removePrefix("t") }.toSet()
        kept().filter { it.name.startsWith("c") }.forEach { val id = it.name.removePrefix("c").removeSuffix(".jpg"); if (id !in tracks && id !in keepCovers) it.delete() }
    }
}
