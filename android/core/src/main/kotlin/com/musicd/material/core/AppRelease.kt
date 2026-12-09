package com.musicd.material.core

import org.json.JSONArray

/*
 * The app keeps itself up to date from this repository's GitHub releases (the app's Settings, "App update"; Mallard's
 * AppUpdate, adapted). The plugin's zips are released here too, and `releases/latest` may be one of those, so the app
 * reads the list of releases and takes the newest APK named MusicD-Material-x.y.z.apk on any published release.
 *
 * Trusted only when it is one of this repository's release downloads and GitHub gives its SHA-256 (an asset's
 * `digest`), which the downloaded file is checked against before Android is asked to show it.
 */

/** One published app: its version (x.y.z), where the APK is, its SHA-256. */
class AppRelease(val version: String, val url: String, val sha256: String) {
    /** Offered over the build installed, whose versionName is [installed]. */
    fun newerThan(installed: String): Boolean = compare(version, installed) > 0

    companion object {
        const val LIST = "https://api.github.com/repos/meltface-80/MusicD-Meets-Material-Skin/releases?per_page=30"
        const val DOWNLOADS = "https://github.com/meltface-80/MusicD-Meets-Material-Skin/releases/download/"
        private val NAME = Regex("^MusicD-Material-(\\d+\\.\\d+\\.\\d+)\\.apk$")
        private val DIGEST = Regex("^sha256:([0-9a-f]{64})$")

        /** x.y.z read as numbers (1.1.10 is after 1.1.9); a part that isn't a number counts as 0. */
        fun parts(v: String): List<Int> = v.trim().split('.').map { it.takeWhile(Char::isDigit).toIntOrNull() ?: 0 }

        fun compare(a: String, b: String): Int {
            val x = parts(a); val y = parts(b)
            for (i in 0 until maxOf(x.size, y.size)) {
                val d = x.getOrElse(i) { 0 } - y.getOrElse(i) { 0 }
                if (d != 0) return d
            }
            return 0
        }

        /** The newest app on the published releases in [list] (GitHub's releases answer); none: null. */
        fun newest(list: JSONArray?): AppRelease? {
            if (list == null) return null
            val found = mutableListOf<AppRelease>()
            for (i in 0 until list.length()) {
                val r = list.optJSONObject(i) ?: continue
                if (r.optBoolean("draft") || r.optBoolean("prerelease")) continue
                val assets = r.optJSONArray("assets") ?: continue
                for (k in 0 until assets.length()) {
                    val a = assets.optJSONObject(k) ?: continue
                    val v = NAME.find(a.optString("name"))?.groupValues?.get(1) ?: continue
                    val url = a.optString("browser_download_url")
                    val sha = DIGEST.find(a.optString("digest").trim().lowercase())?.groupValues?.get(1) ?: continue
                    if (!url.startsWith(DOWNLOADS)) continue
                    found += AppRelease(v, url, sha)
                }
            }
            return found.maxWithOrNull { a, b -> compare(a.version, b.version) }
        }
    }
}
