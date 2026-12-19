package app.infiniflow.dictation.ui.compose

import android.provider.Settings as AndroidSettings
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.LocalContext
import app.infiniflow.dictation.bubble.PeelSphere
import kotlinx.coroutines.delay
import kotlin.math.PI
import kotlin.math.min

/**
 * The opening. A strip of peel lies flat on the screen and draws itself outward as a spiral.
 * Then it curls up, band by band, until it closes into the same peeled sphere as the FlowDot,
 * which then turns once and hands over to the app.
 */
@Composable
fun SplashScreen(onFinished: () -> Unit) {
    val ctx = LocalContext.current
    val reduced = remember {
        AndroidSettings.Global.getFloat(ctx.contentResolver, AndroidSettings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f
    }
    val progress = remember { Animatable(0f) }
    val accent = MaterialTheme.colorScheme.primary
    val backdrop = MaterialTheme.colorScheme.background

    LaunchedEffect(Unit) {
        if (reduced) {
            progress.snapTo(1f)
            delay(300)
        } else {
            progress.animateTo(1f, tween(2800, easing = LinearOutSlowInEasing))
            delay(450)
        }
        onFinished()
    }

    Canvas(Modifier.fillMaxSize().background(backdrop)) {
        val t = progress.value
        val unit = min(size.width, size.height)
        val cx = size.width / 2f
        val cy = size.height / 2f
        val radius = unit * 0.2f
        val reveal = segment(t, 0f, 0.4f)                       // the flat peel draws itself outward
        val wrap = smooth(segment(t, 0.35f, 0.85f))             // then curls up into a sphere
        val spin = segment(t, 0.35f, 1f) * 3f * PI.toFloat()    // and turns once it is closed
        val stroke = unit * 0.07f

        if (wrap > 0f) {
            val glowRadius = radius * 2.2f
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(accent.copy(alpha = 0.3f * wrap), Color.Transparent),
                    center = Offset(cx, cy),
                    radius = glowRadius
                ),
                center = Offset(cx, cy),
                radius = glowRadius
            )
        }

        val steps = PeelSphere.STEPS
        for (band in 0 until PeelSphere.BANDS) {
            var prev: Offset? = null
            var prevDepth = 0f
            for (s in 0..steps) {
                val u = s.toFloat() / steps
                if (u > reveal) break
                val f = PeelSphere.flat(u, band, unit * 0.5f)
                val g = PeelSphere.onSphere(u, band, spin, radius)
                val here = Offset(cx + mixf(f[0], g[0], wrap), cy + mixf(f[1], g[1], wrap))
                val depth = mixf(0f, g[2] / radius, wrap)
                val before = prev
                if (before != null) {
                    drawLine(
                        color = accent.copy(alpha = shade((prevDepth + depth) / 2f)),
                        start = before,
                        end = here,
                        strokeWidth = stroke,
                        cap = StrokeCap.Round
                    )
                }
                prev = here
                prevDepth = depth
            }
        }
    }
}

private fun segment(t: Float, from: Float, to: Float): Float = ((t - from) / (to - from)).coerceIn(0f, 1f)

private fun smooth(x: Float): Float {
    val c = x.coerceIn(0f, 1f)
    return c * c * (3f - 2f * c)
}

private fun mixf(a: Float, b: Float, t: Float): Float = a + (b - a) * t

/** Far-side bands are dimmer, so the sphere reads as round. */
private fun shade(depth: Float): Float = (0.15f + 0.85f * ((depth + 1f) / 2f)).coerceIn(0f, 1f)
