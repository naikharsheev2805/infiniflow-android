package app.infiniflow.dictation.ui.compose

import androidx.compose.runtime.compositionLocalOf

/**
 * The app's look. CLASSIC is the current brand design: hard-edged frames, the paper grid, and the
 * brand palette. More styles are added one at a time, each as a complete visual system.
 */
enum class Style(val id: String, val label: String) {
    CLASSIC("classic", "Classic"),
    CONTROL_ROOM("control", "Control Room"),
    /** Editorial: text-led, serif headings, a top section index and hairline rules. Admin-only until approved. */
    EDITORIAL("editorial", "Editorial"),
    /** Holographic: cut-corner panels with a cyan edge and a monospaced HUD voice. Admin-only until approved. */
    HOLO("holo", "Holographic"),
    /** Wood HUD: carved-wood tones, parchment panels with a thick dark edge and a hard shadow. Admin-only until approved. */
    WOOD("wood", "Wood HUD");

    /** Whether this style is on for the current user. Editorial is admin-only until it is approved. */
    fun available(): Boolean = when (this) {
        EDITORIAL -> app.infiniflow.dictation.Features.enabled("editorial_style")
        HOLO -> app.infiniflow.dictation.Features.enabled("holo_style")
        WOOD -> app.infiniflow.dictation.Features.enabled("wood_style")
        else -> true
    }

    companion object {
        fun from(id: String): Style = values().firstOrNull { it.id == id && it.available() } ?: CLASSIC
    }
}

/** The style in force. Every composable that changes with the style reads this. */
val LocalStyle = compositionLocalOf { Style.CLASSIC }
