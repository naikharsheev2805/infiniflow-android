package app.infiniflow.dictation.insights

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import android.graphics.Typeface
import java.io.File
import java.io.FileOutputStream

/** The stats card the Share tab sends out. 1080 x 1350, a portrait story, in the InfiniFlow ink-and-iron style. */
object ShareCard {
    private const val INK = 0xFF1E1B18.toInt()
    private const val PAPER = 0xFFFBF7F0.toInt()
    private const val ORANGE = 0xFFF07832.toInt()
    private const val CORAL = 0xFFF36B4B.toInt()
    private const val GOLDEN = 0xFFFFB45C.toInt()

    fun render(s: Stats.Summary, streakLabel: String = "day streak"): Bitmap {
        val w = 1080
        val h = 1350
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)

        // Paper background, with a bold gradient block across the top.
        c.drawRect(0f, 0f, w.toFloat(), h.toFloat(), fill(PAPER))
        c.drawRect(0f, 0f, w.toFloat(), 600f, Paint().apply {
            shader = LinearGradient(0f, 0f, w.toFloat(), 600f, intArrayOf(CORAL, ORANGE, GOLDEN), null, Shader.TileMode.CLAMP)
        })
        c.drawRect(0f, 600f, w.toFloat(), 616f, fill(INK))

        // Header on the gradient.
        text(c, "INFIFLOW", 72f, 130f, 62f, INK, bold = true)
        text(c, "MY DICTATION, SO FAR", 74f, 185f, 30f, INK, mono = true, spacing = 3f)

        // The hero number.
        text(c, fmt(s.words), 68f, 430f, 190f, PAPER, bold = true)
        text(c, "WORDS DICTATED", 76f, 500f, 34f, PAPER, mono = true, spacing = 3f)

        // Stat blocks, each with a bold outline and a hard shadow.
        block(c, 72f, 660f, 470f, 300f, GOLDEN)
        text(c, "%.0f".format(s.wpm), 104f, 860f, 150f, INK, bold = true)
        text(c, "WORDS / MIN", 108f, 920f, 32f, INK, mono = true, spacing = 3f)

        block(c, 538f, 660f, 470f, 300f, INK)
        text(c, "%.0f".format(s.minutesSaved), 570f, 860f, 150f, PAPER, bold = true)
        text(c, "MINUTES SAVED", 574f, 920f, 32f, PAPER, mono = true, spacing = 3f)

        block(c, 72f, 1000f, 300f, 230f, PAPER)
        text(c, fmt(s.fixes), 102f, 1160f, 90f, INK, bold = true)
        text(c, "FIXES", 106f, 1205f, 30f, INK, mono = true, spacing = 3f)

        block(c, 402f, 1000f, 300f, 230f, CORAL)
        text(c, "${s.currentStreak}", 432f, 1160f, 90f, INK, bold = true)
        text(c, streakLabel.uppercase(), 436f, 1205f, 30f, INK, mono = true, spacing = 3f)

        block(c, 732f, 1000f, 276f, 230f, PAPER)
        text(c, fmt(s.dictations), 762f, 1160f, 90f, INK, bold = true)
        text(c, "DICTATIONS", 766f, 1205f, 30f, INK, mono = true, spacing = 3f)

        text(c, "Dictated with InfiniFlow", 74f, 1300f, 32f, INK, mono = true, spacing = 2f)
        return bmp
    }

    fun save(bmp: Bitmap, dir: File): File {
        dir.mkdirs()
        val f = File(dir, "infiniflow-stats.png")
        FileOutputStream(f).use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
        return f
    }

    private fun fill(color: Int) = Paint().apply { this.color = color; style = Paint.Style.FILL }

    /** A framed block: a hard ink shadow, the fill, and a bold outline. */
    private fun block(c: Canvas, x: Float, y: Float, w: Float, h: Float, color: Int) {
        val r = 26f
        c.drawRoundRect(x + 14f, y + 14f, x + w + 14f, y + h + 14f, r, r, fill(INK))
        c.drawRoundRect(x, y, x + w, y + h, r, r, fill(color))
        c.drawRoundRect(x + 3f, y + 3f, x + w - 3f, y + h - 3f, r, r, Paint().apply {
            this.color = INK; style = Paint.Style.STROKE; strokeWidth = 6f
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
