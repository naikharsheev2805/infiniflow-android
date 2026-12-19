package app.infiniflow.dictation.ui

import android.graphics.Color

/**
 * Colour helpers for the Compose screens: the accent presets, custom colours and the accent for light and dark.
 * The accent is the only colour choice; everything else comes from the theme.
 */
object Ui {
    /** The five system accents, shown first in the picker. */
    val accents = listOf("blue", "green", "orange", "pink", "purple")

    /** A colour the user can pick. [id] is stored in settings. */
    data class Preset(val id: String, val name: String, val color: Int)

    /** Palettes from the earlier InfiniFlow themes, so the picker keeps the same brand colours. */
    val presets = listOf(
        Preset("forest", "Forest", 0xFF3A9A72.toInt()),
        Preset("solar", "Solar", 0xFFD97757.toInt()),
        Preset("solar-light", "Solar Light", 0xFFC15F3C.toInt()),
        Preset("infiniflow", "InfiniFlow Pink", 0xFFFF2E93.toInt()),
        Preset("midnight-teal", "Midnight Teal", 0xFF2EC4B6.toInt()),
        Preset("ember", "Ember", 0xFFFF7A1A.toInt()),
        Preset("paper-rose", "Paper Rose", 0xFFE0187A.toInt()),
        Preset("sage", "Sage Studio", 0xFF3E8E63.toInt()),
        Preset("riso-blue", "Riso Blue", 0xFF2F5BFF.toInt()),
        Preset("plum-night", "Plum Night", 0xFFC084FC.toInt()),
        Preset("forest-dark", "Forest Dark", 0xFF6BCB77.toInt()),
        Preset("slate-blue", "Slate Blue", 0xFF60A5FA.toInt()),
        Preset("sand-light", "Sand Light", 0xFFB45309.toInt()),
        Preset("ocean-light", "Ocean Light", 0xFF0E7490.toInt()),
        Preset("lavender-light", "Lavender Light", 0xFF7C3AED.toInt())
    )

    /** Settings value for a custom colour, for example "custom:#2F5BFF". */
    fun customValue(color: Int): String = String.format("custom:#%06X", 0xFFFFFF and color)

    /** Parses "#RRGGBB" or "RRGGBB". Returns null if the text is not a full six-digit colour. */
    fun parseHex(text: String): Int? {
        val h = text.trim().removePrefix("#")
        if (!Regex("[0-9A-Fa-f]{6}").matches(h)) return null
        return (0xFF000000L or h.toLong(16)).toInt()
    }

    fun accentFor(name: String, dark: Boolean): Int {
        if (name.startsWith("custom:")) parseHex(name.removePrefix("custom:"))?.let { return it }
        presets.firstOrNull { it.id == name }?.let { return it.color }
        if (name == "forest") return if (dark) 0xFF3A9A72.toInt() else 0xFF2F8061.toInt()
        return when (name) {
            "green" -> if (dark) 0xFF30D158.toInt() else 0xFF34C759.toInt()
            "orange" -> if (dark) 0xFFFF9F0A.toInt() else 0xFFFF9500.toInt()
            "pink" -> if (dark) 0xFFFF375F.toInt() else 0xFFFF2D55.toInt()
            "purple" -> if (dark) 0xFFBF5AF2.toInt() else 0xFFAF52DE.toInt()
            else -> if (dark) 0xFF0A84FF.toInt() else 0xFF007AFF.toInt()
        }
    }

    fun alpha(c: Int, a: Float): Int = Color.argb((a * 255).toInt(), Color.red(c), Color.green(c), Color.blue(c))
}
