package app.infiniflow.dictation.ui.compose

import android.graphics.Paint
import android.graphics.PathMeasure
import android.graphics.Typeface
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asComposePath
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlin.math.sin

private const val WORD = "InfiniFlow"
private const val SEGMENTS = 160

/**
 * Opening animation: a line-art sound wave draws itself across the screen, then its line writes
 * the word "InfiniFlow" letter by letter, and the wave fades out as the letters complete.
 */
@Composable
fun SplashScreen(onFinished: () -> Unit) {
    val write = remember { Animatable(0f) }
    val wiggle = rememberInfiniteTransition(label = "wave")
    val phase by wiggle.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(1100, easing = LinearEasing), RepeatMode.Restart),
        label = "phase"
    )
    val colour = MaterialTheme.colorScheme.onSurface
    // Respect the system's "remove animations" setting: show the word at once, with no wave.
    val ctx = LocalContext.current
    val reduced = remember {
        android.provider.Settings.Global.getFloat(ctx.contentResolver, android.provider.Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f
    }

    LaunchedEffect(Unit) {
        if (reduced) {
            write.snapTo(1f)
            delay(400)
            onFinished()
            return@LaunchedEffect
        }
        delay(700)
        write.animateTo(1f, tween(1200, easing = FastOutSlowInEasing))
        delay(800)
        onFinished()
    }

    Canvas(Modifier.fillMaxSize()) {
        val w = size.width
        val h = size.height
        val t = write.value
        val stroke = Stroke(width = 3.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)

        if (t < 1f) {
            val amp = h * 0.12f * (1f - t)
            val wave = Path()
            for (k in 0..SEGMENTS) {
                val f = k / SEGMENTS.toFloat()
                val x = f * w
                val y = h / 2f + amp * sin(TWO_PI * (3f * f + phase)) * sin(Math.PI.toFloat() * f)
                if (k == 0) wave.moveTo(x, y) else wave.lineTo(x, y)
            }
            drawPath(wave, colour.copy(alpha = 1f - t), style = stroke)
        }

        // Write the word: each letter's outline is drawn progressively, contour by contour.
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = w * 0.13f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val textWidth = paint.measureText(WORD)
        val text = android.graphics.Path()
        paint.getTextPath(WORD, 0, WORD.length, (w - textWidth) / 2f, h / 2f + paint.textSize * 0.35f, text)

        val measure = PathMeasure(text, false)
        val part = android.graphics.Path()
        do {
            part.reset()
            measure.getSegment(0f, measure.length * t, part, true)
            drawPath(part.asComposePath(), colour.copy(alpha = t.coerceIn(0f, 1f)), style = stroke)
        } while (measure.nextContour())
    }
}

private val TWO_PI = (2 * Math.PI).toFloat()
