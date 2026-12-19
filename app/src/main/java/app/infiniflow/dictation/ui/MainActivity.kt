package app.infiniflow.dictation.ui

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.Book
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.outlined.Bolt as OutlinedBolt
import androidx.compose.material.icons.outlined.Book as OutlinedBook
import androidx.compose.material.icons.outlined.Home as OutlinedHome
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalHapticFeedback
import app.infiniflow.dictation.Settings
import app.infiniflow.dictation.ui.compose.DictionaryScreen
import app.infiniflow.dictation.ui.compose.HomeScreen
import app.infiniflow.dictation.ui.compose.InfiniFlowTheme
import app.infiniflow.dictation.ui.compose.InsightsScreen
import app.infiniflow.dictation.ui.compose.SettingsScreen
import app.infiniflow.dictation.ui.compose.SnippetsScreen
import app.infiniflow.dictation.ui.compose.SplashScreen
import app.infiniflow.dictation.ui.compose.Tick

/**
 * The app. A splash, then three destinations: Home, Dictionary, Snippets (as in Wispr Flow).
 * On phones they sit in a bottom bar; on wide windows in a side rail.
 * Insights and Settings slide in over them from the top bar.
 */
class MainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Settings.init(this)
        setContent {
            InfiniFlowTheme {
                AppRoot()
            }
        }
    }

    override fun onResume() {
        super.onResume()
        Tick.bump()
    }
}

/** Which full-screen page is open over the tabs. Empty means none. */
private const val NONE = ""
private const val INSIGHTS = "insights"
private const val SETTINGS = "settings"

/** A main destination: a filled icon when selected, an outlined one otherwise. */
private class Destination(val label: String, val selected: ImageVector, val unselected: ImageVector)

private val destinations = listOf(
    Destination("Home", Icons.Filled.Home, OutlinedHome),
    Destination("Dictionary", Icons.Filled.Book, OutlinedBook),
    Destination("Snippets", Icons.Filled.Bolt, OutlinedBolt),
)

@Composable
private fun AppRoot() {
    var splashDone by rememberSaveable { mutableStateOf(false) }
    // The splash fades out into the app rather than cutting.
    AnimatedVisibility(
        visible = !splashDone,
        enter = fadeIn(tween(200)),
        exit = fadeOut(tween(450, easing = FastOutSlowInEasing)) + scaleOut(tween(450), targetScale = 1.04f)
    ) {
        SplashScreen(onFinished = { splashDone = true })
    }
    AnimatedVisibility(
        visible = splashDone,
        enter = fadeIn(tween(450, easing = FastOutSlowInEasing)) + scaleIn(tween(450), initialScale = 0.96f)
    ) {
        MainApp()
    }
}

@Composable
private fun MainApp() {
    var tab by rememberSaveable { mutableIntStateOf(0) }
    var overlay by rememberSaveable { mutableStateOf(NONE) }
    BackHandler(enabled = overlay != NONE) { overlay = NONE }
    val haptic = LocalHapticFeedback.current
    // Phones get a bottom bar; wider windows (tablets, landscape) get a side rail.
    val wide = LocalConfiguration.current.screenWidthDp >= 600
    val select: (Int) -> Unit = { i ->
        if (i != tab) {
            tab = i
            haptic.performHapticFeedback(HapticFeedbackType.SegmentTick)
        }
    }

    Box(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxSize()) {
            if (wide) {
                NavigationRail {
                    destinations.forEachIndexed { i, d ->
                        NavigationRailItem(
                            selected = tab == i,
                            onClick = { select(i) },
                            icon = { Icon(if (tab == i) d.selected else d.unselected, contentDescription = null) },
                            label = { Text(d.label) }
                        )
                    }
                }
            }
            Scaffold(
                modifier = Modifier.weight(1f),
                bottomBar = {
                    if (!wide) {
                        NavigationBar {
                            destinations.forEachIndexed { i, d ->
                                NavigationBarItem(
                                    selected = tab == i,
                                    onClick = { select(i) },
                                    icon = { Icon(if (tab == i) d.selected else d.unselected, contentDescription = null) },
                                    label = { Text(d.label) }
                                )
                            }
                        }
                    }
                }
            ) { padding ->
                // Tabs slide in the direction you move, with a slight scale, and cross-fade.
                AnimatedContent(
                    targetState = tab,
                    modifier = Modifier.padding(padding).fillMaxSize(),
                    transitionSpec = {
                        val forward = targetState > initialState
                        (slideInHorizontally(tween(360, easing = FastOutSlowInEasing)) { full -> if (forward) full / 6 else -full / 6 } +
                            fadeIn(tween(280)) + scaleIn(tween(360), initialScale = 0.97f))
                            .togetherWith(
                                slideOutHorizontally(tween(360, easing = FastOutSlowInEasing)) { full -> if (forward) -full / 6 else full / 6 } +
                                    fadeOut(tween(200)) + scaleOut(tween(200), targetScale = 0.99f)
                            )
                    },
                    label = "tabs"
                ) { current ->
                    when (current) {
                        0 -> HomeScreen(
                            onInsights = { overlay = INSIGHTS },
                            onSettings = { overlay = SETTINGS }
                        )
                        1 -> DictionaryScreen(onSettings = { overlay = SETTINGS })
                        else -> SnippetsScreen(onSettings = { overlay = SETTINGS })
                    }
                }
            }
        }

        AnimatedVisibility(
            visible = overlay == INSIGHTS,
            modifier = Modifier.fillMaxSize(),
            enter = slideInVertically(tween(380, easing = FastOutSlowInEasing)) { it / 8 } + fadeIn(tween(280)),
            exit = slideOutVertically(tween(260)) { it / 8 } + fadeOut(tween(200))
        ) {
            InsightsScreen(onBack = { overlay = NONE })
        }

        AnimatedVisibility(
            visible = overlay == SETTINGS,
            modifier = Modifier.fillMaxSize(),
            enter = slideInHorizontally(tween(340, easing = FastOutSlowInEasing)) { it / 4 } + fadeIn(tween(260)),
            exit = slideOutHorizontally(tween(260)) { it / 4 } + fadeOut(tween(200))
        ) {
            SettingsScreen(onBack = { overlay = NONE })
        }
    }
}
