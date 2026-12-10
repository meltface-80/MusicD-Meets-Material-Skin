package com.musicd.material

import com.musicd.material.core.PageProxy

/**
 * Material's page at one address on the phone (core's PageProxy), whatever the way to Lyrion: started once, for the
 * process, on its fixed port (so Material's own settings, kept by the page, stay with it), or any free one if that is
 * taken. Its requests follow Reach; what Lyrion refuses or can't answer goes in the log.
 */
object PageServer {
    private var proxy: PageProxy? = null

    private val way = object : PageProxy.Way {
        override fun base(waitMs: Long) = Reach.awaitBase(waitMs)
        override fun failed(base: String) = Reach.failed(base)
    }

    @Synchronized
    fun proxy(): PageProxy = proxy ?: (runCatching { PageProxy(way, PageProxy.PORT, PageLog::event) }.getOrElse { PageProxy(way, 0, PageLog::event) })
        .start().also { proxy = it }
}
