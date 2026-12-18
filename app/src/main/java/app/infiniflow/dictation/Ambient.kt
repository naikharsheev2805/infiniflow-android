package app.infiniflow.dictation

import android.content.Context
import android.graphics.Bitmap
import android.os.Build

/**
 * Ambient theme: picks a palette from the colours of the app you're typing in.
 * Screenshots are processed in memory and never stored.
 */
object Ambient {

    /** Calls [onDone] on the main thread with the palette to use for the island and keyboard. */
    fun refresh(ctx: Context, onDone: (Palette) -> Unit) {
        val fallback = Themes.resolve(Themes.DEFAULT, ctx)
        val svc = InfiniFlowAccessibilityService.instance
        if (svc == null || Build.VERSION.SDK_INT < Build.VERSION_CODES.R) {
            onDone(fallback)
            return
        }
        svc.captureScreen { bmp -> onDone(if (bmp == null) fallback else pick(bmp)) }
    }

    /** Averages the top 75% of the screen (the keyboard sits at the bottom and is skipped). */
    fun pick(bmp: Bitmap): Palette {
        var r = 0L; var g = 0L; var b = 0L; var n = 0
        val maxY = (bmp.height * 0.75).toInt()
        var y = 0
        while (y < maxY) {
            var x = 0
            while (x < bmp.width) {
                val c = bmp.getPixel(x, y)
                r += (c shr 16) and 0xFF
                g += (c shr 8) and 0xFF
                b += c and 0xFF
                n++
                x += 16
            }
            y += 16
        }
        if (n == 0) return Themes.ALL[0]
        val ar = (r / n).toInt(); val ag = (g / n).toInt(); val ab = (b / n).toInt()
        val lum = 0.2126 * ar + 0.7152 * ag + 0.0722 * ab
        return Themes.nearest(ar, ag, ab, lum < 128)
    }
}
