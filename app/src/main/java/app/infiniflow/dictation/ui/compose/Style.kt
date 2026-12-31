package app.infiniflow.dictation.ui.compose

import androidx.compose.runtime.compositionLocalOf

/**
 * The app's look: Classic (the brand design), Control Room, and Bauhaus (red, blue and yellow on white or dark grey).
 */
enum class Style(val id: String, val label: String) {
    CLASSIC("classic", "Classic"),
    CONTROL_ROOM("control", "Control Room"),
    BAUHAUS("bauhaus", "Bauhaus");

    /** Both styles are available to everyone. */
    fun available(): Boolean = true

    companion object {
        fun from(id: String): Style = values().firstOrNull { it.id == id && it.available() } ?: CLASSIC
    }
}

/** The style in force. Every composable that changes with the style reads this. */
val LocalStyle = compositionLocalOf { Style.CLASSIC }
