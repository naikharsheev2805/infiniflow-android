package app.infiniflow.dictation.bubble

import android.animation.AnimatorListenerAdapter
import android.animation.Animator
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
import kotlin.math.hypot
import kotlin.math.sin

/**
 * The collapsed FlowDot: a peeled-orange sphere. Its bands spiral pole to pole with gaps between them,
 * and the whole ball turns. The far side is dimmer so it reads as round. It is drawn, not an image,
 * so it keeps its colour in every theme, and the glow stays inside the view.
 */
/** Faces of the Control Room instrument dot. */
internal const val FACE_IDLE = 0
internal const val FACE_SUCCESS = 1
internal const val FACE_ERROR = 2

private val FACE_GREEN = 0xFF7BE08A.toInt()
private val FACE_RED = 0xFFE5533D.toInt()

internal class SphereView(context: Context) : View(context) {

    /** Control Room: draw the instrument face instead of the orb. */
    private var instrument = false
    private var faceKind = FACE_IDLE
    private var faceStart = 0L
    private val tick = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }

    fun setInstrument(on: Boolean) {
        instrument = on
        invalidate()
    }

    /** Shows a result on the face. Success lights the ring in turn, then returns to idle. Error blinks and holds. */
    fun flash(kind: Int) {
        faceKind = kind
        faceStart = System.nanoTime()
        invalidate()
    }

    /** Back to the resting face, for example when a new dictation starts. */
    fun resetFace() {
        faceKind = FACE_IDLE
        invalidate()
    }

    private fun drawInstrument(canvas: Canvas, cx: Float, cy: Float, r: Float, a: Float) {
        val t = if (faceStart == 0L) 0f else (System.nanoTime() - faceStart) / 1_000_000_000f
        if (faceKind == FACE_SUCCESS && t > 1.8f) faceKind = FACE_IDLE
        val housing = withAlpha(0xFF8C9187.toInt(), a)
        val grey = withAlpha(0xFF3A3D38.toInt(), a)
        val faint = withAlpha(0xFF2A2D28.toInt(), a)

        // The face and its thin housing.
        body.style = Paint.Style.FILL
        body.color = withAlpha(0xFF0B0C0A.toInt(), a)
        canvas.drawCircle(cx, cy, r, body)
        band.style = Paint.Style.STROKE
        band.strokeCap = Paint.Cap.BUTT
        band.strokeJoin = Paint.Join.MITER
        band.strokeWidth = r * 0.03f
        band.color = housing
        canvas.drawCircle(cx, cy, r * 0.97f, band)
        // The inner reticle.
        band.strokeWidth = r * 0.02f
        band.color = withAlpha(0xFF8C9187.toInt(), a * 0.8f)
        canvas.drawCircle(cx, cy, r * 0.66f, band)

        // The segmented ring: 28 separate blocks with hard edges.
        val n = 28
        val rIn = r * 0.74f
        val rOut = r * 0.9f
        val half = 2f * PI.toFloat() * r * 0.82f / n * 0.32f
        val blink = t < 1.2f && ((t / 0.2f).toInt() % 2 == 0)
        val sweep = if (faceKind == FACE_SUCCESS) (t / 0.7f).coerceIn(0f, 1f) * n else 0f
        for (i in 0 until n) {
            val deg = -90f + i * 360f / n
            val cardinal = i % (n / 4) == 0
            val colour = when (faceKind) {
                FACE_SUCCESS -> if (i.toFloat() < sweep) FACE_GREEN else if (cardinal) housing else faint
                FACE_ERROR -> {
                    val onSide = Math.abs(Math.cos(Math.toRadians(deg.toDouble()))) > 0.8
                    if (onSide && (t >= 1.2f || blink)) FACE_RED else if (cardinal) housing else faint
                }
                else -> if (cardinal) housing else grey
            }
            tick.color = withAlpha(colour, a)
            canvas.save()
            canvas.rotate(deg + 90f, cx, cy)
            canvas.drawRect(cx - half, cy - rOut, cx + half, cy - rIn, tick)
            canvas.restore()
        }

        // The centre: the accent dot at rest, a green check, or a red warning.
        when (faceKind) {
            FACE_SUCCESS -> {
                band.style = Paint.Style.STROKE
                band.strokeCap = Paint.Cap.ROUND
                band.strokeJoin = Paint.Join.ROUND
                band.strokeWidth = r * 0.1f
                band.color = withAlpha(FACE_GREEN, a)
                val check = Path().apply {
                    moveTo(cx - r * 0.36f, cy + r * 0.02f)
                    lineTo(cx - r * 0.1f, cy + r * 0.28f)
                    lineTo(cx + r * 0.36f, cy - r * 0.26f)
                }
                canvas.drawPath(check, band)
            }
            FACE_ERROR -> {
                band.style = Paint.Style.STROKE
                band.strokeCap = Paint.Cap.BUTT
                band.strokeJoin = Paint.Join.MITER
                band.strokeWidth = r * 0.08f
                band.color = withAlpha(FACE_RED, a)
                val warn = Path().apply {
                    moveTo(cx, cy - r * 0.4f)
                    lineTo(cx - r * 0.4f, cy + r * 0.32f)
                    lineTo(cx + r * 0.4f, cy + r * 0.32f)
                    close()
                }
                canvas.drawPath(warn, band)
                canvas.drawLine(cx, cy - r * 0.14f, cx, cy + r * 0.08f, band)
                tick.color = withAlpha(FACE_RED, a)
                canvas.drawCircle(cx, cy + r * 0.2f, r * 0.05f, tick)
            }
            else -> {
                // The beacon breathes at 12 frames a second, so it steps rather than glides.
                val step = (System.nanoTime() / 83_333_333L).toInt()
                val beat = 0.5f + 0.5f * Math.sin(step * 0.55).toFloat()
                body.style = Paint.Style.FILL
                body.color = withAlpha(base, a)
                canvas.drawCircle(cx, cy, r * (0.11f + 0.05f * beat), body)
            }
        }

        // Indicator lights around the housing: a chase of accent lights at rest, all lit in the result colour.
        val frame = (System.nanoTime() / 83_333_333L).toInt()
        val lit = when (faceKind) {
            FACE_SUCCESS -> FACE_GREEN
            FACE_ERROR -> FACE_RED
            else -> base
        }
        for (i in 0 until 8) {
            val deg = Math.toRadians(-90.0 + i * 45.0)
            val on = faceKind != FACE_IDLE || ((frame + i) % 8) < 2
            tick.color = withAlpha(if (on) lit else 0xFF2A2D28.toInt(), a)
            canvas.drawCircle(cx + (r * 0.97f * Math.cos(deg)).toFloat(), cy + (r * 0.97f * Math.sin(deg)).toFloat(), r * 0.035f, tick)
        }

        if ((faceKind == FACE_SUCCESS && t < 1.8f) || (faceKind == FACE_ERROR && t < 1.3f)) {
            postInvalidateOnAnimation()
        } else {
            postInvalidateDelayed(83L)
        }
    }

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

    private val rnd = java.util.Random()

    /**
     * Each halo's own motion: direction, speed and wobble pace. Speeds are whole turns per cycle, so every
     * cycle joins up with the next without a jump. A new random set is picked on each new cycle.
     */
    private val ringDir = IntArray(2) { if (rnd.nextBoolean()) 1 else -1 }
    private val ringSpeed = IntArray(2) { 2 + rnd.nextInt(3) }
    private val ringWobMul = IntArray(2) { 1 + rnd.nextInt(3) }
    private val ringPhase = FloatArray(2) { rnd.nextFloat() * 2f * PI.toFloat() }
    private val ringWobPhase = FloatArray(2) { rnd.nextFloat() * 2f * PI.toFloat() }
    /** Each halo's wave strength swells and eases at its own random pace. */
    private val ringAmpMul = IntArray(2) { 2 + rnd.nextInt(4) }
    private val ringAmpPhase = FloatArray(2) { rnd.nextFloat() * 2f * PI.toFloat() }

    private val spinner = ValueAnimator.ofFloat(0f, (2 * PI).toFloat()).apply {
        duration = 3000L
        repeatCount = ValueAnimator.INFINITE
        interpolator = LinearInterpolator()
        addUpdateListener {
            spin = it.animatedValue as Float
            invalidate()
        }
        addListener(object : AnimatorListenerAdapter() {
            override fun onAnimationRepeat(animation: Animator) {
                for (i in 0 until 2) {
                    ringDir[i] = if (rnd.nextBoolean()) 1 else -1
                    ringSpeed[i] = 2 + rnd.nextInt(3)
                    ringWobMul[i] = 1 + rnd.nextInt(3)
                    ringAmpMul[i] = 2 + rnd.nextInt(4)
                }
            }
        })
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

    /** True while the offline model is in use: the dot draws the offline mark inside its circle. */
    private var offline = false

    fun setOffline(v: Boolean) {
        if (offline != v) {
            offline = v
            invalidate()
        }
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
        dust.clear()
        dustClock = 0L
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
    private var popAnim: ValueAnimator? = null

    /**
     * Bumped every time an animation starts. A cancelled animation still reports its end, so its listener
     * checks this token and does nothing if a newer animation has taken over. Without it, cancelling a
     * disappear to appear again would hide the dot while the user is typing.
     */
    private var popToken = 0

    /** True while the dot is shrinking away. */
    fun isLeaving(): Boolean = popMode == 2

    // ---------- Minimal particles ----------

    /** One speck of light. Positions are relative to the centre, in pixels. */
    private class Dust(
        var x: Float, var y: Float,
        var vx: Float, var vy: Float,
        val life: Float, val size: Float, val inward: Boolean,
    ) {
        var age = 0f
    }

    private val dust = ArrayList<Dust>()
    private val dustPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private var dustClock = 0L

    /** Set by an animation, and read in the next frame, when the geometry is known. 0 = none, 1 = burst out, 2 = gather in. */
    private var burstMode = 0

    /** A soft burst of specks that drift outward as the dot springs in. */
    private fun spawnOutward(cr: Float, rr: Float) {
        val n = 9
        for (i in 0 until n) {
            val ang = i.toFloat() / n * 2f * PI.toFloat() + rnd.nextFloat() * 0.6f
            val c = cos(ang)
            val s = sin(ang)
            val start = cr * 1.25f
            val speed = rr * (0.9f + rnd.nextFloat() * 0.5f)
            dust.add(Dust(c * start, s * start, c * speed, s * speed, 0.8f + rnd.nextFloat() * 0.4f, cr * (0.035f + rnd.nextFloat() * 0.025f), false))
        }
    }

    /** Specks drawn in from the edge towards the dot as it shrinks away. */
    private fun spawnInward(cr: Float, rr: Float) {
        val n = 9
        for (i in 0 until n) {
            val ang = i.toFloat() / n * 2f * PI.toFloat() + rnd.nextFloat() * 0.6f
            val start = rr * (0.9f + rnd.nextFloat() * 0.3f)
            dust.add(Dust(cos(ang) * start, sin(ang) * start, 0f, 0f, 0.9f + rnd.nextFloat() * 0.3f, cr * (0.035f + rnd.nextFloat() * 0.025f), true))
        }
    }

    private fun stepDust(dt: Float, rr: Float) {
        val it = dust.iterator()
        while (it.hasNext()) {
            val d = it.next()
            d.age += dt
            if (d.inward) {
                // Pulled towards the centre, slowing as it arrives.
                val k = 2.6f * dt
                d.x -= d.x * k
                d.y -= d.y * k
            } else {
                d.x += d.vx * dt
                d.y += d.vy * dt
                // Drag: the speck slows down and stops drifting.
                val damp = kotlin.math.max(0f, 1f - 3f * dt)
                d.vx *= damp
                d.vy *= damp
            }
            if (d.age >= d.life || hypot(d.x, d.y) > rr * 1.85f) it.remove()
        }
    }

    private fun drawDust(canvas: Canvas, cx: Float, cy: Float, a: Float) {
        for (d in dust) {
            val fade = 1f - d.age / d.life
            val alpha = a * 0.7f * fade * fade
            if (alpha <= 1f) continue
            dustPaint.color = withAlpha(base, alpha)
            canvas.drawCircle(cx + d.x, cy + d.y, d.size * (0.5f + 0.5f * fade), dustPaint)
        }
    }

    /**
     * The dot springs in. The rings start small and spin fast while they grow. The circle swells, overshoots
     * a little, and settles, all at the same time. Specks drift outward as it lands.
     */
    fun playAppear() {
        popToken++
        val token = popToken
        popAnim?.cancel()
        popMode = 1
        burstMode = 1
        popAnim = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 2000L
            addUpdateListener {
                val p = it.animatedValue as Float
                // Anticipation: the halos turn back a little, then spin forward with an ease-out.
                popSpin = APPEAR_SPIN * (1f - (1f - p) * (1f - p)) - APPEAR_WIND * windBump(p, 0.3f)
                popRing = 0.15f + 0.85f * easeOutCubic(kotlin.math.min(1f, p / 0.6f))
                popBody = easeOutBack(p)
                popFade = 1f
                invalidate()
            }
            addListener(object : AnimatorListenerAdapter() {
                override fun onAnimationEnd(animation: Animator) {
                    if (token != popToken) return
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
     * and it pops away. Specks gather into it. [onEnd] runs when it has gone, and only if nothing has
     * taken over since.
     */
    fun playDisappear(onEnd: () -> Unit) {
        popToken++
        val token = popToken
        popAnim?.cancel()
        popMode = 2
        burstMode = 2
        popAnim = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 1200L
            addUpdateListener {
                val p = it.animatedValue as Float
                // Anticipation: the halos turn back and the dot swells slightly, then both speed up into the squeeze.
                popSpin = DISAPPEAR_SPIN * p * p - DISAPPEAR_WIND * windBump(p, 0.25f)
                popRing = 1f - easeInCubic(p)
                popBody = 1f - easeInCubic(p) + 0.12f * windBump(p, 0.25f)
                popFade = 1f - smoothstep(0.82f, 1f, p)
                invalidate()
            }
            addListener(object : AnimatorListenerAdapter() {
                override fun onAnimationEnd(animation: Animator) {
                    if (token != popToken) return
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
        if (instrument) {
            drawInstrument(canvas, width / 2f, height / 2f, ringR * popRing, alpha.toFloat() * popFade)
            return
        }
        val cx = width / 2f
        val cy = height / 2f
        val a = alpha.toFloat() * popFade

        // Time since the last frame, capped so a pause never sends the specks flying.
        val now = System.nanoTime()
        val dt = if (dustClock == 0L) 0f else ((now - dustClock) / 1_000_000_000f).coerceIn(0f, 0.05f)
        dustClock = now
        if (burstMode != 0) {
            if (burstMode == 1) spawnOutward(circleR, ringR) else spawnInward(circleR, ringR)
            burstMode = 0
        }
        stepDust(dt, ringR)

        // One element: the rings first, then the specks, then the flow circle on top.
        drawRings(canvas, cx, cy, ringR * popRing, a)
        drawDust(canvas, cx, cy, a)
        drawBody(canvas, cx, cy, circleR * popBody, a)
        if (dust.isNotEmpty()) postInvalidateOnAnimation()
        if (offline) drawOffline(canvas, cx, cy, circleR, a)
    }

    /** The path of one halo: a wavy loop around the dot. [turn] is how far it has turned, in radians. */
    private fun haloPath(path: Path, cx: Float, cy: Float, r: Float, ring: Int, turn: Float) {
        // Each ring sits well outside the dot's largest size, so it never touches the dot.
        // The two rings keep clear of each other: the second sits further out and swings less.
        val baseR = r * (if (ring == 0) 1.5f else 1.95f) + r * 0.05f * level
        // The wave strength swells between about 0.3 and 1.2 of its usual size, at the halo's own pace.
        val swell = 0.75f + 0.45f * sin(spin * ringAmpMul[ring] + ringAmpPhase[ring])
        val amp = r * (0.11f + 0.16f * level) * (if (ring == 0) 1f else 0.5f) * swell
        val wob = spin * ringWobMul[ring] + ringWobPhase[ring]
        val lobes = 3f + ring * 2f
        path.reset()
        for (i in 0..72) {
            val t = i / 72f * 2f * PI.toFloat()
            val rad = baseR + amp * (0.7f * sin(lobes * t + turn) + 0.3f * sin((lobes + 2f) * t - wob))
            val x = cx + rad * cos(t)
            val y = cy + rad * sin(t)
            if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        path.close()
    }

    /** The offline mark: a cloud with a slash through it, drawn inside the dot. */
    private fun drawOffline(canvas: Canvas, cx: Float, cy: Float, r: Float, a: Float) {
        val s = r * 0.5f
        val cloud = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xFFFFFFFF.toInt()
            alpha = (235 * a).toInt().coerceIn(0, 255)
        }
        canvas.drawCircle(cx - s * 0.35f, cy + s * 0.05f, s * 0.32f, cloud)
        canvas.drawCircle(cx + s * 0.02f, cy - s * 0.12f, s * 0.42f, cloud)
        canvas.drawCircle(cx + s * 0.4f, cy + s * 0.06f, s * 0.3f, cloud)
        canvas.drawRect(cx - s * 0.67f, cy + s * 0.05f, cx + s * 0.7f, cy + s * 0.36f, cloud)
        val slash = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xFF1E1D1D.toInt()
            alpha = (255 * a).toInt().coerceIn(0, 255)
            strokeWidth = r * 0.12f
            strokeCap = Paint.Cap.ROUND
        }
        canvas.drawLine(cx - s * 0.9f, cy - s * 0.75f, cx + s * 0.9f, cy + s * 0.65f, slash)
    }

    private fun drawRings(canvas: Canvas, cx: Float, cy: Float, r: Float, a: Float) {
        band.style = Paint.Style.STROKE
        band.strokeCap = Paint.Cap.ROUND
        band.strokeJoin = Paint.Join.ROUND
        for (ring in 0 until 2) {
            // The halo turns at its own speed and direction, and its wobble runs at its own pace.
            val turn = spin * ringDir[ring] * ringSpeed[ring] + popSpin + ringPhase[ring]
            // Circular trail: faint copies of the halo, each a little further back along its turn.
            for (k in TRAIL_ALPHA.indices) {
                haloPath(peelPath, cx, cy, r, ring, turn - ringDir[ring] * (k + 1) * TRAIL_STEP)
                band.strokeWidth = r * (0.10f + 0.04f * level)
                band.color = withAlpha(base, a * TRAIL_ALPHA[k])
                canvas.drawPath(peelPath, band)
            }
            haloPath(peelPath, cx, cy, r, ring, turn)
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
        val gr = r * (1.6f + 0.35f * breath)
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

    /** A smooth bump from 0 up to 1 and back to 0 over [0, end]. It is 0 outside that range. */
    private fun windBump(p: Float, end: Float): Float {
        val u = p / end
        return if (u <= 0f || u >= 1f) 0f else 6.75f * u * (1f - u) * (1f - u)
    }

    private fun withAlpha(colour: Int, alpha: Float): Int =
        (alpha.coerceIn(0f, 255f).toInt() shl 24) or (colour and 0x00FFFFFF)

    private companion object {
        /** Circular trail: how far each copy trails behind, in radians, and how strong each copy is. */
        const val TRAIL_STEP = 0.22f
        val TRAIL_ALPHA = floatArrayOf(0.35f, 0.18f, 0.08f)

        /** Appear: the extra turn in radians, and the backward wind-up before it. */
        val APPEAR_SPIN = 6f * PI.toFloat()
        const val APPEAR_WIND = 1.0f

        /** Disappear: the extra turn in radians, and the backward wind-up before it. */
        val DISAPPEAR_SPIN = 4f * PI.toFloat()
        const val DISAPPEAR_WIND = 0.8f
    }
}
