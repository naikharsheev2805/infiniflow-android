package app.infiniflow.dictation.ui

import android.graphics.Shader
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.composed
import android.os.Build
import kotlin.math.abs
import kotlin.math.min
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.platform.ViewConfiguration

/** The fastest a flick can carry a list or page, in dp per second. Faster flicks are capped here. */
private const val MAX_FLING_DP_PER_SEC = 2400f

/**
 * Caps how fast a flick can scroll anything inside it. The app is text heavy, and a very fast fling makes
 * the text blur past and hard to read. Everything inside uses the capped speed.
 */
@Composable
fun ScrollSpeedCap(content: @Composable () -> Unit) {
    val base = LocalViewConfiguration.current
    val density = LocalDensity.current.density
    val capped = remember(base, density) {
        object : ViewConfiguration by base {
            override val maximumFlingVelocity: Float
                get() = minOf(base.maximumFlingVelocity, MAX_FLING_DP_PER_SEC * density)
        }
    }
    CompositionLocalProvider(LocalViewConfiguration provides capped, content = content)
}

/** The most the motion blur can reach, in dp. It is faint at normal speed and clearly visible at the top speed. */
private const val MAX_BLUR_DP = 4f

/**
 * Motion blur while scrolling. Each scroll step blurs the screen by an amount that grows with the speed,
 * then the blur fades out in a few frames. Needs Android 12 or later, where blur effects exist.
 */
fun Modifier.scrollMotionBlur(): Modifier = composed {
    var blur by remember { mutableFloatStateOf(0f) }
    val density = LocalDensity.current.density
    val connection = remember(density) {
        object : NestedScrollConnection {
            override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
                // Use the faster of the two axes, in dp moved this step.
                val dp = maxOf(abs(consumed.x), abs(consumed.y)) / density
                blur = min(MAX_BLUR_DP, dp * 0.15f).coerceAtLeast(blur * 0.5f)
                return Offset.Zero
            }
        }
    }
    LaunchedEffect(Unit) {
        while (true) {
            withFrameNanos { }
            if (blur > 0f) blur = if (blur < 0.05f) 0f else blur * 0.8f
        }
    }
    this.nestedScroll(connection).graphicsLayer {
        val r = blur * density
        if (Build.VERSION.SDK_INT >= 31 && r > 0f) {
            renderEffect = android.graphics.RenderEffect
                .createBlurEffect(r, r, Shader.TileMode.CLAMP)
                .asComposeRenderEffect()
        }
    }
}
