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
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import app.infiniflow.dictation.R
import app.infiniflow.dictation.Settings
import app.infiniflow.dictation.ui.compose.HistoryScreen
import app.infiniflow.dictation.ui.compose.HomeScreen
import app.infiniflow.dictation.ui.compose.InfiniFlowTheme
import app.infiniflow.dictation.ui.compose.InsightsScreen
import app.infiniflow.dictation.ui.compose.SettingsScreen
import app.infiniflow.dictation.ui.compose.Tick
import app.infiniflow.dictation.ui.compose.WordsScreen

/**
 * The app. Four tabs in a Material 3 navigation bar: Home, Words, History, Settings (far right).
 * Insights opens from Home over the tabs. Everything on the screen is Jetpack Compose, and FlowDot
 * and the keyboard are Compose too, each hosted in its own window or input view.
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

@Composable
private fun AppRoot() {
    var tab by rememberSaveable { mutableIntStateOf(0) }
    var showInsights by rememberSaveable { mutableStateOf(false) }
    val labels = listOf("Home", "Words", "History", "Settings")
    val icons = listOf(R.drawable.ic_tab_home, R.drawable.ic_tab_words, R.drawable.ic_tab_history, R.drawable.ic_tab_settings)

    BackHandler(enabled = showInsights) { showInsights = false }

    Box(Modifier.fillMaxSize()) {
        Scaffold(
            containerColor = MaterialTheme.colorScheme.background,
            bottomBar = {
                NavigationBar(containerColor = MaterialTheme.colorScheme.surface) {
                    labels.forEachIndexed { i, label ->
                        val selected = tab == i
                        NavigationBarItem(
                            selected = selected,
                            onClick = { tab = i },
                            icon = {
                                Icon(
                                    painter = painterResource(icons[i]),
                                    contentDescription = label,
                                    tint = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            },
                            label = { Text(label) },
                            colors = NavigationBarItemDefaults.colors(
                                indicatorColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)
                            )
                        )
                    }
                }
            }
        ) { padding ->
            // Tabs slide in the direction you move (left to right goes forward) and cross-fade.
            AnimatedContent(
                targetState = tab,
                modifier = Modifier.padding(padding).fillMaxSize(),
                transitionSpec = {
                    val forward = targetState > initialState
                    (slideInHorizontally(tween(340, easing = FastOutSlowInEasing)) { full -> if (forward) full / 5 else -full / 5 } +
                        fadeIn(tween(260)))
                        .togetherWith(
                            slideOutHorizontally(tween(340, easing = FastOutSlowInEasing)) { full -> if (forward) -full / 5 else full / 5 } +
                                fadeOut(tween(200))
                        )
                },
                label = "tabs"
            ) { current ->
                when (current) {
                    0 -> HomeScreen(onOpenInsights = { showInsights = true })
                    1 -> WordsScreen()
                    2 -> HistoryScreen()
                    else -> SettingsScreen()
                }
            }
        }

        // Insights slides in over the tabs.
        AnimatedVisibility(
            visible = showInsights,
            modifier = Modifier.fillMaxSize(),
            enter = slideInHorizontally(tween(340, easing = FastOutSlowInEasing)) { it / 4 } + fadeIn(tween(260)),
            exit = slideOutHorizontally(tween(260)) { it / 4 } + fadeOut(tween(200))
        ) {
            Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                InsightsScreen(onBack = { showInsights = false })
            }
        }
    }
}
