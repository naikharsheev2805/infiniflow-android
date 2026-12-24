package app.infiniflow.dictation.insights

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Typeface
import androidx.compose.material3.ColorScheme
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import java.io.File
import java.io.FileOutputStream

/**
 * The stats card the Share button sends out: 1080 x 1350, portrait. It uses the app's colour scheme,
 * so it matches the app in light and dark themes and with every accent.
 */
object ShareCard {
    fun render(s: Stats.Summary, scheme: ColorScheme, streakLabel: String = "day streak"): Bitmap {
        val w = 1080
        val h = 1350
        val dark = scheme.background.luminance() < 0.5f
        val paper = scheme.background.toArgb()
        val ink = scheme.onSurface.toArgb()
        val accent = scheme.primary.toArgb()
        val onAccent = scheme.onPrimary.toArgb()
        val card = scheme.surface.toArgb()
        val tint = scheme.primaryContainer.toArgb()
        val tile = scheme.surfaceContainerHigh.toArgb()
        // The hard shadow is black on dark themes and ink on light ones, as in the app.
        val shadow = if (dark) 0xFF141313.toInt() else ink
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)

        c.drawRect(0f, 0f, w.toFloat(), h.toFloat(), fill(paper))
        // Header band in the brand accent, with text in the accent's on-colour.
        c.drawRect(0f, 0f, w.toFloat(), 600f, fill(accent))
        c.drawRect(0f, 600f, w.toFloat(), 616f, fill(shadow))

        text(c, "INFINIFLOW", 72f, 130f, 62f, onAccent, bold = true)
        text(c, "MY DICTATION, SO FAR", 74f, 185f, 30f, onAccent, mono = true, spacing = 3f)
        text(c, fmt(s.words), 68f, 430f, 190f, onAccent, bold = true)
        text(c, "WORDS DICTATED", 76f, 500f, 34f, onAccent, mono = true, spacing = 3f)

        block(c, 72f, 660f, 470f, 300f, tint, shadow)
        text(c, "%.0f".format(s.wpm), 104f, 860f, 150f, ink, bold = true)
        text(c, "WORDS / MIN", 108f, 920f, 32f, ink, mono = true, spacing = 3f)

        block(c, 538f, 660f, 470f, 300f, ink, shadow)
        text(c, "%.0f".format(s.minutesSaved), 570f, 860f, 150f, paper, bold = true)
        text(c, "MINUTES SAVED", 574f, 920f, 32f, paper, mono = true, spacing = 3f)

        block(c, 72f, 1000f, 300f, 230f, card, shadow)
        text(c, fmt(s.fixes), 102f, 1160f, 90f, ink, bold = true)
        text(c, "FIXES", 106f, 1205f, 30f, ink, mono = true, spacing = 3f)

        block(c, 402f, 1000f, 300f, 230f, accent, shadow)
        text(c, "${s.currentStreak}", 432f, 1160f, 90f, onAccent, bold = true)
        text(c, streakLabel.uppercase(), 436f, 1205f, 30f, onAccent, mono = true, spacing = 3f)

        block(c, 732f, 1000f, 276f, 230f, tile, shadow)
        text(c, fmt(s.dictations), 762f, 1160f, 90f, ink, bold = true)
        text(c, "DICTATIONS", 766f, 1205f, 30f, ink, mono = true, spacing = 3f)

        text(c, "Dictated with InfiniFlow", 74f, 1300f, 32f, ink, mono = true, spacing = 2f)
        return bmp
    }

    fun save(bmp: Bitmap, dir: File): File {
        dir.mkdirs()
        val f = File(dir, "infiniflow-stats.png")
        FileOutputStream(f).use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
        return f
    }

    private fun fill(color: Int) = Paint().apply { this.color = color; style = Paint.Style.FILL }

    /** A framed block: a hard shadow, the fill, and a bold outline in the shadow colour. */
    private fun block(c: Canvas, x: Float, y: Float, w: Float, h: Float, color: Int, outline: Int) {
        val r = 26f
        c.drawRoundRect(x + 14f, y + 14f, x + w + 14f, y + h + 14f, r, r, fill(outline))
        c.drawRoundRect(x, y, x + w, y + h, r, r, fill(color))
        c.drawRoundRect(x + 3f, y + 3f, x + w - 3f, y + h - 3f, r, r, Paint().apply {
            this.color = outline; style = Paint.Style.STROKE; strokeWidth = 6f
        })
    }

    private fun text(c: Canvas, s: String, x: Float, y: Float, size: Float, color: Int, bold: Boolean = false, mono: Boolean = false, spacing: Float = 0f) {
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.color = color
            textSize = size
            typeface = if (mono) Typeface.create(Typeface.MONOSPACE, if (bold) Typeface.BOLD else Typeface.NORMAL)
                else Typeface.create("sans-serif", if (bold) Typeface.BOLD else Typeface.NORMAL)
            letterSpacing = spacing / 100f
        }
        c.drawText(s, x, y, p)
    }

    private fun fmt(n: Int): String = "%,d".format(n)
}
