package app.infiniflow.dictation.bubble

import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.hypot
import kotlin.math.tanh

/**
 * The FlowDot as a light ball on the surface of a liquid. The left and right screen edges are the surface:
 * the ball is pulled towards the nearest one, friction slows it, the side walls bounce it back with some
 * life, the top and bottom walls bounce it less, and a visual spring adds a small overshoot.
 * Everything is in screen pixels, and the centre of the ball is (x, y).
 */
internal class FlowDotPhysics {
    var x = 0f
    var y = 0f
    var vx = 0f
    var vy = 0f
    var radius = 0f
    var width = 0f
    var height = 0f

    /** Relative mass: 1 at the reference size. A heavier ball takes a harder flick and kicks less on impact. */
    var mass = 1f

    /** Buffers kept between the ball and the screen edges, in pixels. Top covers the status bar. */
    var topBuffer = 0f
    var sideBuffer = 0f
    var bottomBuffer = 0f

    /** A visual offset only: it moves the drawing, never the physical position. */
    var visualX = 0f
    var visualY = 0f
    private var visualVX = 0f
    private var visualVY = 0f

    /** Advances the simulation by [dt] seconds, in steps of at most 1/120 s. */
    fun step(dt: Float) {
        if (dt <= 0f) return
        val parts = ceil(dt / MAX_STEP).toInt().coerceAtLeast(1)
        val h = dt / parts
        repeat(parts) { integrate(h) }
    }

    /** True when the ball has no motion left and rests on a surface. */
    fun isAtRest(): Boolean =
        hypot(vx, vy) < REST_SPEED && abs(visualX) < 0.5f && abs(visualY) < 0.5f && onSurface()

    private fun onSurface(): Boolean {
        val leftLimit = radius + sideBuffer
        val rightLimit = width - radius - sideBuffer
        return x <= leftLimit + 0.5f || x >= rightLimit - 0.5f
    }

    private fun integrate(dt: Float) {
        val leftLimit = radius + sideBuffer
        val rightLimit = width - radius - sideBuffer
        val topLimit = radius + topBuffer
        val bottomLimit = height - radius - bottomBuffer
        val towardRight = x >= width / 2f

        // Nearest-edge pull. It is switched off while the ball rests against that surface, so the pull never
        // fights the wall and causes jitter. The pull eases through zero at the middle instead of flipping sign,
        // so a throw does not get a sudden kick back where it crosses the middle.
        val restingAgainst = (towardRight && x >= rightLimit - 0.5f) || (!towardRight && x <= leftLimit + 0.5f)
        val pull = if (restingAgainst && abs(vx) < REST_SPEED) 0f else PULL * tanh((x - width / 2f) / (width * PULL_SOFTNESS))
        vx += pull * dt

        // Kinetic friction opposes the direction of motion, on both components together.
        val speed = hypot(vx, vy)
        if (speed > 0f) {
            val drop = minOf(FRICTION * dt, speed)
            vx -= vx / speed * drop
            vy -= vy / speed * drop
        }
        if (pull == 0f && hypot(vx, vy) < REST_SPEED) {
            vx = 0f
            vy = 0f
        }

        x += vx * dt
        y += vy * dt

        // Top and bottom walls: only the vertical component changes.
        if (y < topLimit) {
            y = topLimit
            if (vy < 0f) vy = -vy * WALL_RESTITUTION
        } else if (y > bottomLimit) {
            y = bottomLimit
            if (vy > 0f) vy = -vy * WALL_RESTITUTION
        }

        // The surface on the left and right: only the horizontal component changes, and the bounce is livelier.
        if (x < leftLimit) {
            x = leftLimit
            if (vx < 0f) {
                kick(-1f, -vx)
                vx = -vx * SURFACE_RESTITUTION
            }
        } else if (x > rightLimit) {
            x = rightLimit
            if (vx > 0f) {
                kick(1f, vx)
                vx = -vx * SURFACE_RESTITUTION
            }
        }

        // The visual spring: it pulls the drawing back to the physical position with a little overshoot.
        visualVX += (-VISUAL_STRENGTH * visualX - VISUAL_DAMPING * visualVX) * dt
        visualVY += (-VISUAL_STRENGTH * visualY - VISUAL_DAMPING * visualVY) * dt
        visualX += visualVX * dt
        visualY += visualVY * dt
    }

    /** A small impulse to the visual layer when the ball hits a surface. */
    private fun kick(outward: Float, impact: Float) {
        visualVX += outward * KICK_SCALE * minOf(impact, MAX_IMPACT) / mass
    }

    private companion object {
        const val PULL = 1800f
        /** How wide the easing zone is at the middle, as a fraction of the screen width. */
        const val PULL_SOFTNESS = 0.08f
        const val FRICTION = 850f
        const val SURFACE_RESTITUTION = 0.76f
        const val WALL_RESTITUTION = 0.4f
        const val REST_SPEED = 6f
        const val MAX_STEP = 1f / 120f
        const val VISUAL_STRENGTH = 260f
        const val VISUAL_DAMPING = 29f
        const val KICK_SCALE = 0.25f
        const val MAX_IMPACT = 2000f
    }
}
