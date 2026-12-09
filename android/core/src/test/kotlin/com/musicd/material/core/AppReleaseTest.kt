package com.musicd.material.core

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AppReleaseTest {
    private val sha = "ab".repeat(32)
    private fun asset(name: String, url: String = AppRelease.DOWNLOADS + "v1/" + name, digest: String? = "sha256:$sha") =
        JSONObject().put("name", name).put("browser_download_url", url).apply { if (digest != null) put("digest", digest) }
    private fun release(vararg assets: JSONObject, draft: Boolean = false, pre: Boolean = false) =
        JSONObject().put("draft", draft).put("prerelease", pre).put("assets", JSONArray(assets.toList()))

    @Test fun theNewestApkOnAnyPublishedRelease() {
        val list = JSONArray(listOf(
            release(asset("MusicD-meets-Material-v100.1.1.4.zip")),
            release(asset("MusicD-Material-1.1.9.apk")),
            release(asset("MusicD-Material-1.1.10.apk")),
            release(asset("MusicD-Material-1.1.4.apk")),
        ))
        val r = AppRelease.newest(list)!!
        assertEquals("1.1.10", r.version)
        assertEquals(AppRelease.DOWNLOADS + "v1/MusicD-Material-1.1.10.apk", r.url)
        assertEquals(sha, r.sha256)
    }

    @Test fun draftsTestsAndStrangersAreNotOffered() {
        val list = JSONArray(listOf(
            release(asset("MusicD-Material-9.0.0.apk"), draft = true),
            release(asset("MusicD-Material-8.0.0.apk"), pre = true),
            release(asset("MusicD-Material-7.0.0.apk", url = "https://example.com/MusicD-Material-7.0.0.apk")),
            release(asset("MusicD-Material-6.0.0.apk", digest = null)),
            release(asset("MusicD-Material-5.0.0.apk", digest = "sha256:short")),
            release(asset("MusicD-Material-4.0.0-debug.apk")),
            release(asset("MusicD-Material-1.2.0.apk")),
        ))
        assertEquals("1.2.0", AppRelease.newest(list)!!.version)
    }

    @Test fun noAppPublishedIsNoOffer() {
        assertNull(AppRelease.newest(JSONArray(listOf(release(asset("MusicD-meets-Material-v1.0.11.zip"))))))
        assertNull(AppRelease.newest(JSONArray()))
        assertNull(AppRelease.newest(null))
    }

    @Test fun newerByNumberNotByText() {
        val r = AppRelease("1.1.10", AppRelease.DOWNLOADS + "x", sha)
        assertTrue(r.newerThan("1.1.9"))
        assertTrue(r.newerThan("1.1.3"))
        assertFalse(r.newerThan("1.1.10"))
        assertFalse(r.newerThan("1.2.0"))
        assertTrue(AppRelease.compare("2.0", "1.9.9") > 0)
    }
}
