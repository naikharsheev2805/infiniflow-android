package app.infiniflow.dictation.bubble

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * The geometry of the orb: a peeled orange. Each band is one strip of peel that spirals from the south
 * pole to the north pole, and the bands sit side by side with gaps between them, so the ball stays round.
 * The intro uses the same bands, laid flat first.
 */
object PeelSphere {
    const val BANDS = 5
    const val TURNS = 3f
    const val STEPS = 96
    private const val POLE_LIMIT = 0.96f
    private val TWO_PI = (2 * PI).toFloat()

    /**
     * A point on one band of a sphere with radius [r], turned by [spin].
     * Returns x, y and depth, where depth runs from -r (far side) to r (facing you).
     */
    fun onSphere(u: Float, band: Int, spin: Float, r: Float): FloatArray {
        val lat = (u * 2f - 1f) * (PI.toFloat() / 2f) * POLE_LIMIT
        val lon = u * TURNS * TWO_PI + band * TWO_PI / BANDS + spin
        val cl = cos(lat)
        return floatArrayOf(r * cl * sin(lon), -r * sin(lat), r * cl * cos(lon))
    }

    /** The same band unrolled flat on a table: an Archimedean spiral that reaches [maxRadius] at u = 1. */
    fun flat(u: Float, band: Int, maxRadius: Float): FloatArray {
        val a = u * TURNS * TWO_PI + band * TWO_PI / BANDS
        val rr = u * maxRadius
        return floatArrayOf(rr * cos(a), rr * sin(a), 0f)
    }
}
