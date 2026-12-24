package app.infiniflow.dictation

import android.content.Context
import android.content.res.Configuration

/** One accent colour: its primary for the dark theme and for the light theme (ARGB). */
class Accent(val id: String, val label: String, val dark: Long, val light: Long)

/** The app's colour and theme choices. The app icon is orange, so orange is the default. */
object Appearance {
    val accents = listOf(
        Accent("orange", "Orange", 0xFFF0A080, 0xFFB4502C),
        Accent("blue", "Blue", 0xFFA8C8FF, 0xFF2F5FB0),
        Accent("green", "Green", 0xFF9FD8A8, 0xFF2E6B3F),
        Accent("purple", "Purple", 0xFFD0BCFF, 0xFF6750A4),
        Accent("pink", "Pink", 0xFFFFB0CC, 0xFF9E2F5C),
    )

    fun accent(id: String): Accent = accents.firstOrNull { it.id == id } ?: accents[0]

    /** Whether the app shows its dark theme, following the Settings choice (System, Light or Dark). */
    fun isDark(ctx: Context): Boolean = when {
        // Control Room is always dark, like a terminal.
        Settings.uiStyle == "control" -> true
        Settings.appearance == "light" -> false
        Settings.appearance == "dark" -> true
        else -> (ctx.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES
    }

    /** The accent's primary colour for the given theme, as an ARGB int. */
    fun primary(dark: Boolean, id: String): Int {
        val a = accent(id)
        return (if (dark) a.dark else a.light).toInt()
    }
}
