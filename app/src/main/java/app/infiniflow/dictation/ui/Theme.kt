package app.infiniflow.dictation.ui

import android.graphics.Color

/** One colour theme for the app screen. Accent colours follow the palettes of the original InfiniFlow app. */
data class Pal(
    val id: String,
    val name: String,
    val dark: Boolean,
    val bg: Int,        // page colour behind the glass
    val card: Int,      // glass tint for cards
    val ink: Int,       // main text
    val mute: Int,      // secondary text
    val accent: Int,    // switches, values, buttons
    val glow: Int       // second colour of the soft backdrop
)

object Theme {
    val all = listOf(
        Pal("solar", "Solar", true, 0xFF262624.toInt(), 0xFF3A3A37.toInt(), 0xFFF0EEE6.toInt(), 0xFFA8A49A.toInt(), 0xFFD97757.toInt(), 0xFF6B4A3E.toInt()),
        Pal("solar-light", "Solar Light", false, 0xFFF5F4EE.toInt(), 0xFFFFFFFF.toInt(), 0xFF1F1E1D.toInt(), 0xFF6E6A60.toInt(), 0xFFC15F3C.toInt(), 0xFFF2D6C7.toInt()),
        Pal("riso-blue", "Riso Blue", false, 0xFFF3F6FB.toInt(), 0xFFFFFFFF.toInt(), 0xFF0F1B33.toInt(), 0xFF66738A.toInt(), 0xFF2F5BFF.toInt(), 0xFFC7D5FF.toInt()),
        Pal("midnight-teal", "Midnight Teal", true, 0xFF0A1416.toInt(), 0xFF162A2E.toInt(), 0xFFE6F4F2.toInt(), 0xFF8AA6A3.toInt(), 0xFF2EC4B6.toInt(), 0xFF1B4D4A.toInt()),
        Pal("plum-night", "Plum Night", true, 0xFF1E1424.toInt(), 0xFF33243D.toInt(), 0xFFF3EAF7.toInt(), 0xFFA996B5.toInt(), 0xFFC084FC.toInt(), 0xFF4B2A63.toInt()),
        Pal("sage", "Sage Studio", false, 0xFFF4F7F2.toInt(), 0xFFFFFFFF.toInt(), 0xFF1B2A22.toInt(), 0xFF6B7F72.toInt(), 0xFF3E8E63.toInt(), 0xFFCFE6D6.toInt())
    )

    fun byId(id: String): Pal = all.firstOrNull { it.id == id } ?: all[0]

    fun alpha(c: Int, a: Float): Int = Color.argb((a * 255).toInt(), Color.red(c), Color.green(c), Color.blue(c))
}
