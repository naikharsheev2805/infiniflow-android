package app.infiniflow.dictation.ui.compose

import android.provider.Settings as AndroidSettings
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

/**
 * The opening: a sound wave ripples across the screen, flattens and gathers into a glowing sphere,
 * which then turns. It is the app's mark, drawn in code, so there is no text to fail to show.
 */
@Composable
fun SplashScreen(onFinished: () -> Unit) {
    val ctx = LocalContext.current
    val reduced = remember {
        AndroidSettings.Global.getFloat(ctx.contentResolver, AndroidSettings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f
    }
    val progress = remember { Animatable(0f) }
    val spin by rememberInfiniteTransition(label = "spin").animateFloat(
        initialValue = 0f,
        targetValue = (2 * PI).toFloat(),
        animationSpec = infiniteRepeatable(tween(5200, easing = LinearEasing)),
        label = "spin"
    )
    val accent = MaterialTheme.colorScheme.primary
    val backdrop = MaterialTheme.colorScheme.background

    LaunchedEffect(Unit) {
        if (reduced) {
            progress.snapTo(1f)
            delay(300)
        } else {
            progress.animateTo(1f, tween(2100, easing = FastOutSlowInEasing))
            delay(350)
        }
        onFinished()
    }

    Canvas(Modifier.fillMaxSize().background(backdrop)) {
        val t = progress.value
        val w = size.width
        val h = size.height
        val cx = w / 2f
        val cy = h / 2f
        val unit = min(w, h)

        // Phase one: the wave ripples across, then gathers in towards the centre.
        val gather = smooth((t - 0.2f) / 0.45f)
        val waveFade = 1f - smooth((t - 0.55f) / 0.3f)
        val envelope = smooth(t / 0.2f)
        if (waveFade > 0f && envelope > 0f) {
            val half = w * 0.42f * (1f - gather) + 2f
            val amp = unit * 0.085f * (1f - gather) * envelope
            val path = Path()
            val steps = 160
            for (k in 0..steps) {
                val u = k / steps.toFloat()
                val x = cx - half + 2f * half * u
                val y = cy + amp * sin(2f * PI.toFloat() * (2.5f * u - t * 1.6f)) * sin(PI.toFloat() * u)
                if (k == 0) path.moveTo(x, y) else path.lineTo(x, y)
            }
            drawPath(
                path,
                accent.copy(alpha = waveFade),
                style = Stroke(width = 3.dp.toPx(), cap = StrokeCap.Round)
            )
        }

        // Phase two: the sphere swells in with a small overshoot, then turns.
        val grow = easeOutBack(smooth((t - 0.45f) / 0.5f))
        if (grow > 0.001f) {
            val r = unit * 0.13f * grow
            val centre = Offset(cx, cy)
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(accent.copy(alpha = 0.38f * smooth((t - 0.4f) / 0.4f)), Color.Transparent),
                    center = centre,
                    radius = r * 2.6f
                ),
                center = centre,
                radius = r * 2.6f
            )
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(lighten(accent, 0.55f), accent, darken(accent, 0.45f)),
                    center = Offset(cx - r * 0.35f, cy - r * 0.4f),
                    radius = r * 1.9f
                ),
                center = centre,
                radius = r
            )
            for (k in 0 until 3) {
                val rx = r * abs(cos(spin + k * PI.toFloat() / 3f))
                drawOval(
                    color = lighten(accent, 0.8f).copy(alpha = 0.35f),
                    topLeft = Offset(cx - rx, cy - r),
                    size = Size(rx * 2f, r * 2f),
                    style = Stroke(width = 1.dp.toPx())
                )
            }
            drawCircle(
                color = Color.White.copy(alpha = 0.7f),
                center = Offset(cx - r * 0.38f, cy - r * 0.42f),
                radius = r * 0.16f
            )
        }
    }
}

private fun smooth(x: Float): Float {
    val c = x.coerceIn(0f, 1f)
    return c * c * (3f - 2f * c)
}

/** Overshoots slightly past 1, then settles: the sphere pops a little before it rests. */
private fun easeOutBack(x: Float): Float {
    val c = 1.70158f
    val u = x - 1f
    return 1f + (c + 1f) * u * u * u + c * u * u
}

private fun lighten(c: Color, t: Float): Color = Color(
    red = c.red + (1f - c.red) * t,
    green = c.green + (1f - c.green) * t,
    blue = c.blue + (1f - c.blue) * t,
    alpha = c.alpha
)

private fun darken(c: Color, t: Float): Color = Color(
    red = c.red * (1f - t),
    green = c.green * (1f - t),
    blue = c.blue * (1f - t),
    alpha = c.alpha
)
