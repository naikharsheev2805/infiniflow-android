package app.infiniflow.dictation.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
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
