package app.infiniflow.dictation.ui.compose

import androidx.compose.runtime.compositionLocalOf

/**
 * The app's look. CLASSIC is the current brand design: hard-edged frames, the paper grid, and the
 * brand palette. ORIGINAL is the earlier design: soft rounded surfaces and the warm palette.
 */
enum class Style(val id: String, val label: String) {
    CLASSIC("classic", "Classic"),
    ORIGINAL("original", "Original"),
    VOICE("voice", "Voice Console");

    companion object {
        fun from(id: String): Style = values().firstOrNull { it.id == id } ?: CLASSIC
    }
}

/** The style in force. Every composable that changes with the style reads this. */
val LocalStyle = compositionLocalOf { Style.CLASSIC }
