package app.infiniflow.dictation

import android.content.Context
import android.content.res.Configuration

/** A colour theme for the island, the keyboard and the settings swatch. */
data class Palette(
    val id: String,
    val name: String,
    val dark: Boolean,
    val bg: Int,
    val card: Int,
    val ink: Int,
    val mute: Int,
    val accent: Int
)

object Themes {
    const val AUTO = "auto"

    /** Default theme. Warm clay accent on warm neutrals, in the spirit of Claude's palette. */
    const val DEFAULT = "solar"

    val ALL = listOf(
        Palette("solar", "Solar", true, 0xFF262624.toInt(), 0xFF30302E.toInt(), 0xFFF0EEE6.toInt(), 0xFFA8A49A.toInt(), 0xFFD97757.toInt()),
        Palette("solar-light", "Solar Light", false, 0xFFF5F4EE.toInt(), 0xFFFFFFFF.toInt(), 0xFF1F1E1D.toInt(), 0xFF6E6A60.toInt(), 0xFFC15F3C.toInt()),
        Palette("infiniflow-dark", "InfiniFlow Dark", true, 0xFF0B0A0B.toInt(), 0xFF181318.toInt(), 0xFFF7F2F5.toInt(), 0xFFA899A2.toInt(), 0xFFFF2E93.toInt()),
        Palette("midnight-teal", "Midnight Teal", true, 0xFF0A1416.toInt(), 0xFF122226.toInt(), 0xFFE6F4F2.toInt(), 0xFF8AA6A3.toInt(), 0xFF2EC4B6.toInt()),
        Palette("ember", "Ember", true, 0xFF140C08.toInt(), 0xFF21150F.toInt(), 0xFFF8EDE6.toInt(), 0xFFB39C8C.toInt(), 0xFFFF7A1A.toInt()),
        Palette("paper-rose", "Paper Rose", false, 0xFFFFF8FA.toInt(), 0xFFFFFFFF.toInt(), 0xFF1A1218.toInt(), 0xFF7A6A74.toInt(), 0xFFE0187A.toInt()),
        Palette("sage", "Sage Studio", false, 0xFFF4F7F2.toInt(), 0xFFFFFFFF.toInt(), 0xFF1B2A22.toInt(), 0xFF6B7F72.toInt(), 0xFF3E8E63.toInt()),
        Palette("riso-blue", "Riso Blue", false, 0xFFF3F6FB.toInt(), 0xFFFFFFFF.toInt(), 0xFF0F1B33.toInt(), 0xFF66738A.toInt(), 0xFF2F5BFF.toInt()),
        Palette("plum-night", "Plum Night", true, 0xFF1E1424.toInt(), 0xFF2A1D33.toInt(), 0xFFF3EAF7.toInt(), 0xFFA996B5.toInt(), 0xFFC084FC.toInt()),
        Palette("forest-dark", "Forest Dark", true, 0xFF0E1A12.toInt(), 0xFF162619.toInt(), 0xFFE8F3EA.toInt(), 0xFF8DA895.toInt(), 0xFF6BCB77.toInt()),
        Palette("slate-blue", "Slate Blue", true, 0xFF111827.toInt(), 0xFF1B2638.toInt(), 0xFFE5EDF8.toInt(), 0xFF8C9BB3.toInt(), 0xFF60A5FA.toInt()),
        Palette("sand-light", "Sand Light", false, 0xFFF7F1E3.toInt(), 0xFFFFFFFF.toInt(), 0xFF2B2418.toInt(), 0xFF7D6F58.toInt(), 0xFFB45309.toInt()),
        Palette("ocean-light", "Ocean Light", false, 0xFFEEF7FA.toInt(), 0xFFFFFFFF.toInt(), 0xFF0C2A33.toInt(), 0xFF5D7F88.toInt(), 0xFF0E7490.toInt()),
        Palette("lavender-light", "Lavender Light", false, 0xFFF5F3FF.toInt(), 0xFFFFFFFF.toInt(), 0xFF1E1538.toInt(), 0xFF6E6488.toInt(), 0xFF7C3AED.toInt())
    )

    /** Resolves the saved choice. "auto" follows the phone's light or dark mode. */
    fun resolve(id: String, ctx: Context): Palette {
        if (id == AUTO || ALL.none { it.id == id }) {
            val dark = (ctx.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
                Configuration.UI_MODE_NIGHT_YES
            return if (dark) ALL.first { it.id == "solar" } else ALL.first { it.id == "solar-light" }
        }
        return ALL.first { it.id == id }
    }

    /** Closest palette in the matching light or dark family to an average screen colour. */
    fun nearest(r: Int, g: Int, b: Int, dark: Boolean): Palette {
        fun dist(c: Int): Int {
            val pr = (c shr 16) and 0xFF; val pg = (c shr 8) and 0xFF; val pb = c and 0xFF
            return (pr - r) * (pr - r) + (pg - g) * (pg - g) + (pb - b) * (pb - b)
        }
        return ALL.filter { it.dark == dark }.minByOrNull { dist(it.bg) } ?: ALL[0]
    }
}
