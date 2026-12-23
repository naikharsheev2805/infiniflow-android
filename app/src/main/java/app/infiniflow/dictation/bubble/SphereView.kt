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

    /** The rings' rotation, and how fast it turns. The speed wanders at random between slow and fast. */
    private var ringAngle = 0f
    private var ringSpin = 1.6f
    private var ringTarget = 1.6f
    private var ringNextPick = 0L
    private var ringLastNs = 0L

    private fun advanceRings() {
        val now = System.currentTimeMillis()
        val nanos = System.nanoTime()
        val dt = if (ringLastNs == 0L) 0f else ((nanos - ringLastNs) / 1_000_000_000f).coerceAtMost(0.1f)
        ringLastNs = nanos
        if (now >= ringNextPick) {
            ringTarget = 0.9f + kotlin.random.Random.nextFloat() * 2.6f
            ringNextPick = now + 700L + kotlin.random.Random.nextLong(900L)
        }
        ringSpin += (ringTarget - ringSpin) * (1f - kotlin.math.exp(-1.4f * dt))
        ringAngle = (ringAngle + ringSpin * dt) % (2f * PI.toFloat())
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

    /** The entrance and exit animations. popMode: 0 = none, 1 = appearing, 2 = leaving. */
    private var popMode = 0
    private var popSpin = 0f
    private var popRing = 1f
    private var popBody = 1f
    private var popFade = 1f
    private var popAnim: android.animation.ValueAnimator? = null

    /** True while the dot is shrinking away. */
    fun isLeaving(): Boolean = popMode == 2

    /**
     * The dot springs in. The rings start small and spin fast while they grow. The circle swells, overshoots
     * a little, and settles, all at the same time.
     */
    fun playAppear() {
        popAnim?.cancel()
        popMode = 1
        popAnim = android.animation.ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 1400L
            addUpdateListener {
                val p = it.animatedValue as Float
                popSpin = 14f * PI.toFloat() * (1f - (1f - p) * (1f - p))
                popRing = 0.15f + 0.85f * easeOutCubic(kotlin.math.min(1f, p / 0.6f))
                popBody = easeOutBack(p)
                popFade = 1f
                invalidate()
            }
            addListener(object : android.animation.AnimatorListenerAdapter() {
                override fun onAnimationEnd(animation: android.animation.Animator) {
                    popMode = 0
                    popSpin = 0f
                    popRing = 1f
                    popBody = 1f
                    invalidate()
                }
            })
            start()
        }
    }

    /**
     * The dot implodes. The rings speed up and pull in, the circle is squeezed with them into a point,
     * and it pops away. [onEnd] runs when it has gone.
     */
    fun playDisappear(onEnd: () -> Unit) {
        popAnim?.cancel()
        popMode = 2
        popAnim = android.animation.ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 800L
            addUpdateListener {
                val p = it.animatedValue as Float
                popSpin = 30f * PI.toFloat() * p * p
                popRing = 1f - easeInCubic(p)
                popBody = 1f - easeInCubic(p)
                popFade = 1f - smoothstep(0.82f, 1f, p)
                invalidate()
            }
            addListener(object : android.animation.AnimatorListenerAdapter() {
                override fun onAnimationEnd(animation: android.animation.Animator) {
                    popMode = 0
                    onEnd()
                }
            })
            start()
        }
    }

    private fun easeOutCubic(t: Float): Float = 1f - (1f - t) * (1f - t) * (1f - t)
    private fun easeInCubic(t: Float): Float = t * t * t
    private fun smoothstep(a: Float, b: Float, t: Float): Float {
        val x = ((t - a) / (b - a)).coerceIn(0f, 1f)
        return x * x * (3f - 2f * x)
    }
    /** Rises past 1 then settles at 1: the overshoot. */
    private fun easeOutBack(t: Float): Float {
        val c1 = 1.70158f
        val c3 = c1 + 1f
        val u = t - 1f
        return (1f + c3 * u * u * u + c1 * u * u).coerceAtLeast(0f)
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (circleR <= 0f || ringR <= 0f) return
        val cx = width / 2f
        val cy = height / 2f
        val a = alpha.toFloat() * popFade
        // One element: the rings first, then the flow circle on top.
        drawRings(canvas, cx, cy, ringR * popRing, a)
        drawBody(canvas, cx, cy, circleR * popBody, a)
    }

    private fun drawRings(canvas: Canvas, cx: Float, cy: Float, r: Float, a: Float) {
        val phase = ringAngle + popSpin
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
