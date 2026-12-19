package app.infiniflow.dictation.ui

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import app.infiniflow.dictation.R
import app.infiniflow.dictation.Settings
import app.infiniflow.dictation.ui.compose.HistoryScreen
import app.infiniflow.dictation.ui.compose.HomeScreen
import app.infiniflow.dictation.ui.compose.InfiniFlowTheme
import app.infiniflow.dictation.ui.compose.SettingsScreen
import app.infiniflow.dictation.ui.compose.Tick
import app.infiniflow.dictation.ui.compose.WordsScreen

/**
 * The app. Four tabs in a Material 3 navigation bar: Home, Words, History, Settings (far right).
 * Everything on the screen is Jetpack Compose; FlowDot is still its own floating overlay.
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
    val labels = listOf("Home", "Words", "History", "Settings")
    val icons = listOf(R.drawable.ic_tab_home, R.drawable.ic_tab_words, R.drawable.ic_tab_history, R.drawable.ic_tab_settings)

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
                        colors = NavigationBarItemDefaults.colors(indicatorColor = Color.Transparent)
                    )
                }
            }
        }
    ) { padding ->
        Box(Modifier.padding(padding).fillMaxSize()) {
            when (tab) {
                0 -> HomeScreen()
                1 -> WordsScreen()
                2 -> HistoryScreen()
                else -> SettingsScreen()
            }
        }
    }
}
