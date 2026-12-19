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
        duration = 1500L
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
        val r = min(width, height) / 2f * 0.6f
        val a = alpha.toFloat()

        // A glow that breathes in and out.
        val gr = r * (1.45f + 0.2f * breath)
        glow.shader = RadialGradient(cx, cy, gr, withAlpha(base, a * (0.5f - 0.15f * breath)), withAlpha(base, 0f), Shader.TileMode.CLAMP)
        canvas.drawCircle(cx, cy, gr, glow)

        // The body: darker towards the rim and in the gaps between the bands.
        body.shader = RadialGradient(
            cx - r * 0.35f, cy - r * 0.4f, r * 1.9f,
            intArrayOf(mix(base, 0xFFFFFFFF.toInt(), 0.3f), mix(base, 0xFF000000.toInt(), 0.45f), mix(base, 0xFF000000.toInt(), 0.75f))
                .map { withAlpha(it, a) }.toIntArray(),
            floatArrayOf(0f, 0.6f, 1f),
            Shader.TileMode.CLAMP
        )
        canvas.drawCircle(cx, cy, r, body)

        // The peel: each band is drawn as a few long, smooth rounded strokes. Each stroke is brighter
        // when it faces you and dimmer on the far side.
        band.strokeWidth = r * (0.14f + 0.12f * level)
        band.strokeCap = Paint.Cap.ROUND
        band.strokeJoin = Paint.Join.ROUND
        val lit = mix(base, 0xFFFFFFFF.toInt(), 0.35f)
        val steps = PeelSphere.STEPS
        val chunk = 16
        for (b in 0 until PeelSphere.BANDS) {
            var s0 = 0
            while (s0 < steps) {
                val s1 = minOf(s0 + chunk, steps)
                peelPath.reset()
                var depthSum = 0f
                for (s in s0..s1) {
                    val p = PeelSphere.onSphere(s.toFloat() / steps, b, spin, r)
                    if (s == s0) peelPath.moveTo(cx + p[0], cy + p[1]) else peelPath.lineTo(cx + p[0], cy + p[1])
                    depthSum += p[2] / r
                }
                val front = (((depthSum / (s1 - s0 + 1)) + 1f) / 2f).coerceIn(0f, 1f)
                band.color = withAlpha(lit, a * (0.12f + 0.88f * front))
                canvas.drawPath(peelPath, band)
                s0 = s1
            }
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
