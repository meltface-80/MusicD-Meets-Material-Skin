package com.musicd.material.core

/**
 * The skin's colours (MaterialSkin/HTML/material/html/css/musicd-np.css, the "liquid glass" theme) as ARGB, for the
 * app's native screens. PaletteTest reads the stylesheet and fails if one of these drifts from it: change the CSS and
 * this together.
 */
object Palette {
    /** `--std-background-color`: the one flat soft-grey surface everywhere. */
    const val BG: Long = 0xFF232325

    /** The glass panels (toolbars, mini-player, menus): `rgba(44,44,46,0.72)`. */
    const val GLASS: Long = 0xB82C2C2E

    /** A solid card on the background: the glass colour without its transparency. */
    const val CARD: Long = 0xFF2C2C2E

    /** `--accent-color`: the red, an accent only, never a background. */
    const val ACCENT: Long = 0xFFFC3C44

    /** Text and icons on the accent. */
    const val ON_ACCENT: Long = 0xFFFFFFFF

    /** `--bottom-toolbar-text-color`: text. */
    const val TEXT: Long = 0xFFFFFFFF

    /** Secondary text: white at the inactive tabs' 0.45 opacity is too faint to read in a list; 0.6 as iOS's. */
    const val TEXT_DIM: Long = 0x99FFFFFF

    /** The hairlines under the glass: `rgba(255,255,255,0.08)`. */
    const val HAIRLINE: Long = 0x14FFFFFF

    /** Errors and warnings. */
    const val DANGER: Long = 0xFFFF453A

    /** A state that is fine (connected, running). */
    const val GOOD: Long = 0xFF30D158
}
