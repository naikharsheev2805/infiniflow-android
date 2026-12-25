package app.infiniflow.dictation.ui.compose

import androidx.compose.runtime.compositionLocalOf

/**
 * The app's look. CLASSIC is the current brand design: hard-edged frames, the paper grid, and the
 * brand palette. More styles are added one at a time, each as a complete visual system.
 */
enum class Style(val id: String, val label: String) {
    CLASSIC("classic", "Classic"),
    CONTROL_ROOM("control", "Control Room"),
    /** Soft UI: pale raised surfaces, soft shadows, rounder corners. Follows the Light, Dark or System setting. */
    SOFT("soft", "Soft");

    /** Whether this style is on for the current user. Soft is admin-only until it is approved. */
    fun available(): Boolean = when (this) {
        SOFT -> app.infiniflow.dictation.Features.enabled("soft_style")
        else -> true
    }

    companion object {
        fun from(id: String): Style = values().firstOrNull { it.id == id && it.available() } ?: CLASSIC
    }
}

/** The style in force. Every composable that changes with the style reads this. */
val LocalStyle = compositionLocalOf { Style.CLASSIC }
