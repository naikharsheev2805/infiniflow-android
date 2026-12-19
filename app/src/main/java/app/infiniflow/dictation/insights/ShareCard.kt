package app.infiniflow.dictation.insights

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import android.graphics.Typeface
import java.io.File
import java.io.FileOutputStream
import kotlin.math.roundToInt

/** Draws the stats card that the Share tab sends out as an image. 1080 x 1350, the usual portrait story size. */
object ShareCard {

    fun render(s: Stats.Summary, streakLabel: String = "days in a row"): Bitmap {
        val w = 1080
        val h = 1350
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)

        val bg = Paint().apply {
            shader = LinearGradient(0f, 0f, w.toFloat(), h.toFloat(), intArrayOf(0xFF2B2623.toInt(), 0xFF141210.toInt()), null, Shader.TileMode.CLAMP)
        }
        c.drawRect(0f, 0f, w.toFloat(), h.toFloat(), bg)

        val accent = 0xFFD97757.toInt()
        val ink = 0xFFF0EEE6.toInt()
        val mute = 0xFFA8A49A.toInt()

        val title = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = ink; textSize = 64f; typeface = Typeface.create("sans-serif", Typeface.BOLD) }
        val small = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = mute; textSize = 36f; typeface = Typeface.create("sans-serif", Typeface.NORMAL) }
        val big = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = ink; textSize = 150f; typeface = Typeface.create("sans-serif", Typeface.BOLD) }
        val accentBig = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = accent; textSize = 96f; typeface = Typeface.create("sans-serif", Typeface.BOLD) }
        val label = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = mute; textSize = 32f; typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL); letterSpacing = 0.08f }

        c.drawText("InfiniFlow", 90f, 130f, title)
        c.drawText("My dictation, so far", 90f, 185f, small)

        c.drawText(fmt(s.words), 90f, 430f, big)
        c.drawText("WORDS DICTATED", 92f, 490f, label)

        c.drawText("%.0f".format(s.wpm), 90f, 680f, accentBig)
        c.drawText("WORDS PER MINUTE", 92f, 730f, label)

        c.drawText("%.0f".format(s.minutesSaved), 560f, 680f, accentBig)
        c.drawText("MINUTES SAVED", 562f, 730f, label)

        c.drawText(fmt(s.fixes), 90f, 930f, big)
        c.drawText("FIXES MADE BY CLEANUP", 92f, 990f, label)

        c.drawText("${s.currentStreak}", 90f, 1170f, accentBig)
        c.drawText(streakLabel.uppercase(), 92f, 1220f, label)

        c.drawText("Dictated with InfiniFlow", 90f, 1300f, small)
        return bmp
    }

    fun save(bmp: Bitmap, dir: File): File {
        dir.mkdirs()
        val f = File(dir, "infiniflow-stats.png")
        FileOutputStream(f).use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
        return f
    }

    private fun fmt(n: Int): String = "%,d".format(n)
}
