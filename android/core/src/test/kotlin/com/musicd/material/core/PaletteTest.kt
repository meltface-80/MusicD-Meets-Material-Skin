package com.musicd.material.core

import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.File

/** The app's colours are the skin's: each is read back out of musicd-np.css. */
class PaletteTest {
    private val css: String by lazy {
        var dir: File? = File("").absoluteFile
        while (dir != null && !File(dir, "MaterialSkin").isDirectory) dir = dir.parentFile
        File(dir ?: error("MaterialSkin/ not found above the test's folder"), "MaterialSkin/HTML/material/html/css/musicd-np.css").readText()
    }

    private fun hexOf(variable: String): Long {
        val m = Regex("""$variable:\s*#([0-9a-fA-F]{6})""").find(css) ?: error("$variable isn't in musicd-np.css")
        return 0xFF000000 or m.groupValues[1].toLong(16)
    }

    private fun rgba(selector: String): Long {
        val block = css.substringAfter(selector).substringBefore("}")
        val m = Regex("""background:\s*rgba\((\d+),(\d+),(\d+),([0-9.]+)\)""").find(block) ?: error("$selector has no rgba background")
        val (r, g, b) = m.groupValues.drop(1).take(3).map { it.toLong() }
        val a = Math.round(m.groupValues[4].toDouble() * 255)
        return (a shl 24) or (r shl 16) or (g shl 8) or b
    }

    @Test fun backgroundIsTheSkins() = assertEquals(hexOf("--std-background-color"), Palette.BG)

    @Test fun accentIsTheSkins() = assertEquals(hexOf("--accent-color"), Palette.ACCENT)

    @Test fun glassIsTheToolbars() = assertEquals(rgba(".lms-toolbar, .v-toolbar {"), Palette.GLASS)

    @Test fun cardIsTheGlassMadeSolid() = assertEquals(Palette.GLASS or 0xFF000000, Palette.CARD)

    @Test fun textIsTheTabBars() = assertEquals(hexOf("--bottom-toolbar-text-color"), Palette.TEXT)
}
