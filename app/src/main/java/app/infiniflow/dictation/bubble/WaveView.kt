package app.infiniflow.dictation.bubble

import android.content.Context
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Shader
import android.view.View

/**
 * The listening waveform: a smooth, glowing ribbon that swells and settles with your voice.
 * Each new level eases in, so the shape flows instead of jumping.
 */
internal class WaveView(context: Context) : View(context) {

    private val points = 30
    private val levels = FloatArray(points)
    private var colour = 0xFFD0BCFF.toInt()
    private val density = resources.displayMetrics.density

    private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val edge = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 2f * density
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
        setShadowLayer(6f * density, 0f, 0f, colour)
    }
    private val path = Path()
    private val xs = FloatArray(points)
    private val tops = FloatArray(points)
    private val bottoms = FloatArray(points)

    /** Pushes the newest loudness (0 to 1). The shape moves left by one point each time. */
    fun push(level: Float) {
        for (i in 0 until points - 1) levels[i] = levels[i + 1]
        val last = levels[points - 1]
        val target = (level * 2.6f).coerceIn(0f, 1f)
        levels[points - 1] = last + (target - last) * 0.6f
        invalidate()
    }

    fun setColour(c: Int) {
        colour = c
        edge.setShadowLayer(6f * density, 0f, 0f, c)
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return
        val mid = h / 2f
        val amp = h * 0.46f
        for (i in 0 until points) {
            xs[i] = w * i / (points - 1)
            // A small floor keeps a thin line visible when silent.
            val a = amp * (0.06f + levels[i] * 0.94f)
            tops[i] = mid - a
            bottoms[i] = mid + a
        }
        path.reset()
        path.moveTo(xs[0], tops[0])
        for (i in 1 until points) {
            val mx = (xs[i - 1] + xs[i]) / 2f
            path.quadTo(xs[i - 1], tops[i - 1], mx, (tops[i - 1] + tops[i]) / 2f)
        }
        path.lineTo(xs[points - 1], tops[points - 1])
        path.lineTo(xs[points - 1], bottoms[points - 1])
        for (i in points - 1 downTo 1) {
            val mx = (xs[i - 1] + xs[i]) / 2f
            path.quadTo(xs[i], bottoms[i], mx, (bottoms[i - 1] + bottoms[i]) / 2f)
        }
        path.quadTo(xs[0], bottoms[0], xs[0], bottoms[0])
        path.close()

        fill.shader = LinearGradient(0f, 0f, w, 0f,
            intArrayOf(withAlpha(colour, 0), withAlpha(colour, 90), withAlpha(colour, 90), withAlpha(colour, 0)),
            floatArrayOf(0f, 0.3f, 0.7f, 1f), Shader.TileMode.CLAMP)
        canvas.drawPath(path, fill)

        edge.color = colour
        edge.shader = null
        canvas.drawLine(0f, mid, w, mid, edge.apply { alpha = 60 })
        edge.alpha = 255
        val top = Path().apply {
            moveTo(xs[0], tops[0])
            for (i in 1 until points) {
                val mx = (xs[i - 1] + xs[i]) / 2f
                quadTo(xs[i - 1], tops[i - 1], mx, (tops[i - 1] + tops[i]) / 2f)
            }
            lineTo(xs[points - 1], tops[points - 1])
        }
        canvas.drawPath(top, edge)
    }

    private fun withAlpha(c: Int, a: Int): Int = (a shl 24) or (c and 0x00FFFFFF)
}
