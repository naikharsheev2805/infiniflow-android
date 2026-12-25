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

/** The most the smear can reach, in dp. Kept small so the text stays readable at top speed. */
private const val MAX_SMEAR_DP = 1.6f

/**
 * Motion smear while scrolling. The blur runs only along the direction of the scroll, so text streaks
 * up or down (or sideways) instead of the whole screen going soft. It is strongest at top speed and fades
 * out within a few frames. Needs Android 12 or later, where render effects exist.
 */
fun Modifier.scrollMotionBlur(): Modifier = composed {
    var smearX by remember { mutableFloatStateOf(0f) }
    var smearY by remember { mutableFloatStateOf(0f) }
    val density = LocalDensity.current.density
    val connection = remember(density) {
        object : NestedScrollConnection {
            override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
                // Only the axis the user is scrolling along gets the smear.
                val vertical = abs(consumed.y) >= abs(consumed.x)
                val dp = (if (vertical) abs(consumed.y) else abs(consumed.x)) / density
                val amount = min(MAX_SMEAR_DP, dp * 0.1f)
                if (vertical) smearY = maxOf(amount, smearY * 0.5f) else smearX = maxOf(amount, smearX * 0.5f)
                return Offset.Zero
            }
        }
    }
    LaunchedEffect(Unit) {
        while (true) {
            withFrameNanos { }
            if (smearX > 0f) smearX = if (smearX < 0.05f) 0f else smearX * 0.8f
            if (smearY > 0f) smearY = if (smearY < 0.05f) 0f else smearY * 0.8f
        }
    }
    this.nestedScroll(connection).graphicsLayer {
        val rx = smearX * density
        val ry = smearY * density
        if (Build.VERSION.SDK_INT >= 31 && (rx > 0f || ry > 0f)) {
            renderEffect = android.graphics.RenderEffect
                .createBlurEffect(rx, ry, Shader.TileMode.CLAMP)
                .asComposeRenderEffect()
        }
    }
}
