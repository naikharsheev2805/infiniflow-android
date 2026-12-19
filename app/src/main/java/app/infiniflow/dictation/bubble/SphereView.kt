package app.infiniflow.dictation.bubble

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.view.View
import android.view.animation.LinearInterpolator
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.min

/**
 * The collapsed FlowDot: a lit sphere whose meridian lines turn as it spins, with a glow that breathes.
 * It is drawn, not an image, so it keeps its colour in every theme. The glow stays inside the view,
 * so nothing is cut off at an edge.
 */
internal class SphereView(context: Context) : View(context) {

    private var base = 0xFF6750A4.toInt()
    private var alpha = 255
    private var spin = 0f
    private var breath = 0f

    private val body = Paint(Paint.ANTI_ALIAS_FLAG)
    private val meridian = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 1.2f
    }
    private val glow = Paint(Paint.ANTI_ALIAS_FLAG)
    private val shine = Paint(Paint.ANTI_ALIAS_FLAG)
    private val oval = RectF()

    private val spinner = ValueAnimator.ofFloat(0f, (2 * PI).toFloat()).apply {
        duration = 5200L
        repeatCount = ValueAnimator.INFINITE
        interpolator = LinearInterpolator()
        addUpdateListener {
            spin = it.animatedValue as Float
            invalidate()
        }
    }

    private val breather = ValueAnimator.ofFloat(0f, 1f).apply {
        duration = 1500L
        repeatMode = ValueAnimator.REVERSE
        repeatCount = ValueAnimator.INFINITE
        addUpdateListener {
            breath = it.animatedValue as Float
            invalidate()
        }
    }

    /** Sets the colour (ARGB) and opacity (0 to 255). */
    fun setStyle(colour: Int, opacity: Int) {
        base = colour
        alpha = opacity.coerceIn(0, 255)
        invalidate()
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        spinner.start()
        breather.start()
    }

    override fun onDetachedFromWindow() {
        spinner.cancel()
        breather.cancel()
        super.onDetachedFromWindow()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val cx = width / 2f
        val cy = height / 2f
        val r = min(width, height) / 2f * 0.6f
        val a = alpha

        // A glow that breathes in and out.
        val gr = r * (1.45f + 0.2f * breath)
        glow.shader = RadialGradient(cx, cy, gr, withAlpha(base, a * (0.55f - 0.2f * breath)), withAlpha(base, 0f), Shader.TileMode.CLAMP)
        canvas.drawCircle(cx, cy, gr, glow)

        // The body, lit from the top left and darker at the rim.
        body.shader = RadialGradient(
            cx - r * 0.35f, cy - r * 0.4f, r * 1.9f,
            intArrayOf(mix(base, 0xFFFFFFFF.toInt(), 0.55f), base, mix(base, 0xFF000000.toInt(), 0.45f))
                .map { withAlpha(it, a.toFloat()) }.toIntArray(),
            floatArrayOf(0f, 0.55f, 1f),
            Shader.TileMode.CLAMP
        )
        canvas.drawCircle(cx, cy, r, body)

        // Lines of longitude that turn with the spin, so the sphere looks like it is rotating in 3D.
        meridian.color = withAlpha(mix(base, 0xFFFFFFFF.toInt(), 0.8f), a * 0.35f)
        for (k in 0 until 3) {
            val rx = r * abs(cos(spin + k * PI.toFloat() / 3f))
            oval.set(cx - rx, cy - r, cx + rx, cy + r)
            canvas.drawOval(oval, meridian)
        }

        // A small specular highlight.
        shine.color = withAlpha(0xFFFFFFFF.toInt(), a * 0.7f)
        canvas.drawCircle(cx - r * 0.38f, cy - r * 0.42f, r * 0.16f, shine)
    }

    private fun withAlpha(colour: Int, alpha: Float): Int =
        (alpha.coerceIn(0f, 255f).toInt() shl 24) or (colour and 0x00FFFFFF)

    private fun mix(a: Int, b: Int, t: Float): Int {
        fun ch(shift: Int): Int {
            val x = (a shr shift) and 0xFF
            val y = (b shr shift) and 0xFF
            return (x + (y - x) * t).toInt()
        }
        return (0xFF shl 24) or (ch(16) shl 16) or (ch(8) shl 8) or ch(0)
    }
}
