package app.infiniflow.dictation.bubble

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.view.View
import kotlin.math.abs
import kotlin.random.Random

/**
 * Live sound lines, like WisprFlow's. Each thin line picks its own random height and
 * expands or contracts by a random amount, scaled by the voice level. Drawn in a fixed-size
 * view, so the window around it never resizes.
 */
internal class BarsView(context: Context) : View(context) {

    private val count = 28
    private val levels = FloatArray(count)
    private val goals = FloatArray(count)
    private var voice = 0f
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val rect = RectF()

    var colour: Int = 0xFFFFFFFF.toInt()

    /** Loudness 0 to 1. Called about every 90 ms with the live level. */
    fun setLevel(v: Float) {
        voice = (v * 2.5f).coerceIn(0f, 1f)
        // Pick new random targets for a random share of the lines, so they move independently.
        for (i in 0 until count) {
            if (Random.nextFloat() < 0.35f) goals[i] = 0.35f + 0.4f * Random.nextFloat()
        }
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val slot = width / count.toFloat()
        val lineW = slot * 0.32f
        val minH = height * 0.10f
        val maxH = height.toFloat()
        paint.color = colour
        var moving = voice > 0f
        for (i in 0 until count) {
            val goal = goals[i] * voice
            levels[i] += (goal - levels[i]) * 0.3f
            if (abs(goal - levels[i]) > 0.01f) moving = true
            val h = minH + (maxH - minH) * levels[i]
            val cx = slot * (i + 0.5f)
            rect.set(cx - lineW / 2, (height - h) / 2, cx + lineW / 2, (height + h) / 2)
            canvas.drawRoundRect(rect, lineW / 2, lineW / 2, paint)
        }
        if (moving) postInvalidateOnAnimation()
    }
}
