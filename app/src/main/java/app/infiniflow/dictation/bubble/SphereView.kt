package app.infiniflow.dictation.bubble

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.Shader
import android.view.View
import android.view.animation.LinearInterpolator
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.min

/**
 * The collapsed FlowDot: a peeled-orange sphere. Its bands spiral pole to pole with gaps between them,
 * and the whole ball turns. The far side is dimmer so it reads as round. It is drawn, not an image,
 * so it keeps its colour in every theme, and the glow stays inside the view.
 */
internal class SphereView(context: Context) : View(context) {

    private var base = 0xFF6750A4.toInt()
    private var alpha = 255
    private var spin = 0f
    private var breath = 0f
    private var level = 0f

    private val body = Paint(Paint.ANTI_ALIAS_FLAG)
    private val peelPath = Path()
    private val band = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.BUTT
    }
    private val glow = Paint(Paint.ANTI_ALIAS_FLAG)
    private val shine = Paint(Paint.ANTI_ALIAS_FLAG)

    private val spinner = ValueAnimator.ofFloat(0f, (2 * PI).toFloat()).apply {
        duration = 6000L
        repeatCount = ValueAnimator.INFINITE
        interpolator = LinearInterpolator()
        addUpdateListener {
            spin = it.animatedValue as Float
            invalidate()
        }
    }

    private val breather = ValueAnimator.ofFloat(0f, 1f).apply {
        duration = 2600L
        interpolator = android.view.animation.AccelerateDecelerateInterpolator()
        repeatMode = ValueAnimator.REVERSE
        repeatCount = ValueAnimator.INFINITE
        addUpdateListener {
            breath = it.animatedValue as Float
            invalidate()
        }
    }

    /** Loudness 0 to 1. The peel's gaps open wider as you speak. */
    fun setLevel(v: Float) {
        level = v.coerceIn(0f, 1f)
        invalidate()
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
        // The dot itself is 1/2.6 of the window, so the rings have room. At rest it is exactly the size in Settings.
        val r = min(width, height) / 2f * (1f / 2.2f)
        val a = alpha.toFloat()

        // Live audio: two rings that ripple outward and flex with your voice.
        val phase = breath * 2f * PI.toFloat()
        band.style = Paint.Style.STROKE
        band.strokeCap = Paint.Cap.ROUND
        band.strokeJoin = Paint.Join.ROUND
        for (ring in 0 until 2) {
            val baseR = r * (1.18f + ring * 0.22f + 0.1f * level)
            val amp = r * (0.05f + 0.25f * level) * (1f - ring * 0.35f)
            peelPath.reset()
            for (i in 0..72) {
                val t = i / 72f * 2f * PI.toFloat()
                val rad = baseR + amp * sin(3f * t + phase + ring * 1.7f)
                val x = cx + rad * cos(t)
                val y = cy + rad * sin(t)
                if (i == 0) peelPath.moveTo(x, y) else peelPath.lineTo(x, y)
            }
            peelPath.close()
            band.strokeWidth = r * (0.16f + 0.06f * level)
            band.color = withAlpha(base, a * (0.7f - ring * 0.3f))
            canvas.drawPath(peelPath, band)
        }

        // A subtle glow around the dot that breathes with it.
        val gr = r * (1.45f + 0.2f * breath)
        glow.shader = RadialGradient(cx, cy, gr, withAlpha(base, a * (0.4f - 0.1f * breath)), withAlpha(base, 0f), Shader.TileMode.CLAMP)
        canvas.drawCircle(cx, cy, gr, glow)

        // The dot: one flat colour that swells and shrinks slowly.
        // Pulses between 100% and 110% of the set size, so it never gets smaller than the setting.
        val pulse = 1f + 0.1f * breath
        body.shader = null
        body.color = withAlpha(base, a)
        canvas.drawCircle(cx, cy, r * pulse, body)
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
