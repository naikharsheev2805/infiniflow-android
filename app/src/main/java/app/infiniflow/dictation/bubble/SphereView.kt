package app.infiniflow.dictation.bubble

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.Shader
import android.view.View
import kotlin.random.Random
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

    /** The rings' own rotation, in radians, and how fast it turns (radians per second). */
    private var ringPhase = 0f
    private var ringSpin = 0.9f
    private var spinTarget = 0.9f
    private var nextPick = 0L
    private var lastNs = 0L
    /** While this time has not passed, a hit has put energy in the rings, and the speed has no upper limit. */
    private var boostUntil = 0L

    /** A hit (a bounce or a fast release) puts energy into the rings. They speed up, then slow down. */
    fun impulse(speedPx: Float) {
        ringSpin = (ringSpin + speedPx / 500f).coerceAtMost(14f)
        boostUntil = System.currentTimeMillis() + 2200L
    }

    /** Moves the rings each frame. Their speed wanders at random, within a range, unless a hit has boosted it. */
    private fun advanceRings() {
        val now = System.currentTimeMillis()
        val nanos = System.nanoTime()
        val dt = if (lastNs == 0L) 0f else ((nanos - lastNs) / 1_000_000_000f).coerceAtMost(0.1f)
        lastNs = nanos
        if (now >= nextPick) {
            spinTarget = 0.5f + Random.nextFloat() * 1.1f
            nextPick = now + 900L + Random.nextLong(700L)
        }
        ringSpin += (spinTarget - ringSpin) * (1f - kotlin.math.exp(-1.6f * dt))
        val cap = if (now < boostUntil) 14f else 1.7f
        ringSpin = ringSpin.coerceIn(0.3f, cap)
        ringPhase = (ringPhase + ringSpin * dt) % (2f * PI.toFloat())
    }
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
            advanceRings()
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
        outline = contrastOf(colour)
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

    /** Radius in pixels of the flow circle, and of the flow ring. Set by the service from the settings. */
    private var circleR = 0f
    private var ringR = 0f

    fun setGeometry(circle: Float, ring: Float) {
        circleR = circle
        ringR = ring
        invalidate()
    }

    /** Colour of the outlines: the dot's outline and the outer edge of each ring. Set from the dot's colour. */
    var outline: Int = 0xFFFFFFFF.toInt()

    /**
     * A contrasting outline for [c]: a deeper shade on a light colour, a lighter tint on a dark one.
     * It is derived from the dot's colour, so it changes with the theme and the accent.
     */
    private fun contrastOf(c: Int): Int {
        val r = (c shr 16 and 0xff) / 255f
        val g = (c shr 8 and 0xff) / 255f
        val b = (c and 0xff) / 255f
        val lum = 0.2126f * r + 0.7152f * g + 0.0722f * b
        return if (lum > 0.5f) mixColour(c, 0xFF000000.toInt(), 0.55f) else mixColour(c, 0xFFFFFFFF.toInt(), 0.6f)
    }

    private fun mixColour(a: Int, b: Int, t: Float): Int {
        fun ch(shift: Int): Int {
            val x = (a shr shift) and 0xff
            val y = (b shr shift) and 0xff
            return (x + (y - x) * t).toInt().coerceIn(0, 255)
        }
        return (0xff shl 24) or (ch(16) shl 16) or (ch(8) shl 8) or ch(0)
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (circleR <= 0f || ringR <= 0f) return
        val cx = width / 2f
        val cy = height / 2f
        val a = alpha.toFloat()
        // One element: the rings first, then the flow circle on top.
        drawRings(canvas, cx, cy, ringR, a)
        drawBody(canvas, cx, cy, circleR, a)
    }

    private fun drawRings(canvas: Canvas, cx: Float, cy: Float, r: Float, a: Float) {
        val phase = ringPhase
        band.style = Paint.Style.STROKE
        band.strokeCap = Paint.Cap.ROUND
        band.strokeJoin = Paint.Join.ROUND
        for (ring in 0 until 2) {
            // Each ring sits well outside the dot's largest size, so it never touches the dot.
            // The two rings keep clear of each other: the second sits further out and swings less.
            val baseR = r * (if (ring == 0) 1.5f else 1.95f) + r * 0.05f * level
            val amp = r * (0.08f + 0.12f * level) * (if (ring == 0) 1f else 0.5f)
            peelPath.reset()
            for (i in 0..72) {
                val t = i / 72f * 2f * PI.toFloat()
                val rad = baseR + amp * sin(3f * t + phase + ring * 1.7f)
                val x = cx + rad * cos(t)
                val y = cy + rad * sin(t)
                if (i == 0) peelPath.moveTo(x, y) else peelPath.lineTo(x, y)
            }
            peelPath.close()
            // The outline is drawn wider and under the ring. The ring is opaque on top, so the outline shows on both sides.
            // Outline plus ring together make the same thickness as before.
            val total = r * (0.16f + 0.06f * level)
            val inner = r * (0.10f + 0.04f * level)
            band.strokeWidth = total
            band.color = withAlpha(contrastOf(base), a)
            canvas.drawPath(peelPath, band)
            band.strokeWidth = inner
            band.color = withAlpha(base, a)
            canvas.drawPath(peelPath, band)
        }

        // A subtle glow around the rings.
        val gr = r * (1.6f + 0.2f * breath)
        glow.shader = RadialGradient(cx, cy, gr, withAlpha(base, a * 0.12f), withAlpha(base, 0f), Shader.TileMode.CLAMP)
        canvas.drawCircle(cx, cy, gr, glow)
    }

    private fun drawBody(canvas: Canvas, cx: Float, cy: Float, r: Float, a: Float) {
        // The dot: one flat colour that swells and shrinks, with a thin outline.
        val rad = r * (1f + 0.15f * breath)
        body.shader = null
        body.style = Paint.Style.FILL
        body.color = withAlpha(base, a)
        canvas.drawCircle(cx, cy, rad, body)
        band.style = Paint.Style.STROKE
        band.strokeWidth = r * 0.05f
        band.color = withAlpha(contrastOf(base), a)
        canvas.drawCircle(cx, cy, rad, band)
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
