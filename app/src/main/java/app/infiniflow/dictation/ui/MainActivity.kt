package app.infiniflow.dictation.ui

import app.infiniflow.dictation.ui.compose.CommandStrip
import app.infiniflow.dictation.ui.compose.UpdatePageScreen
import app.infiniflow.dictation.ui.compose.WhatsNewDialog
import app.infiniflow.dictation.updates.Updates
import app.infiniflow.dictation.ui.compose.Style
import app.infiniflow.dictation.ui.compose.LocalStyle
import app.infiniflow.dictation.Settings
import androidx.compose.foundation.layout.Arrangement
import app.infiniflow.dictation.ui.compose.OfflineBadge
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.draw.drawBehind
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.runtime.remember
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.statusBarsPadding
import app.infiniflow.dictation.ui.compose.SettingsButton
import androidx.compose.ui.Alignment
import androidx.compose.ui.unit.dp
import app.infiniflow.dictation.ui.compose.MicDock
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
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalHapticFeedback
import app.infiniflow.dictation.ui.compose.DictionaryScreen
import app.infiniflow.dictation.ui.compose.HomeScreen
import app.infiniflow.dictation.ui.compose.InfiniFlowTheme
import app.infiniflow.dictation.ui.compose.InsightsScreen
import app.infiniflow.dictation.ui.compose.SettingsScreen
import app.infiniflow.dictation.ui.compose.SnippetsScreen
import app.infiniflow.dictation.ui.compose.SplashScreen
import androidx.compose.runtime.LaunchedEffect
import app.infiniflow.dictation.ui.compose.Tick
import app.infiniflow.dictation.ui.compose.Tour
import app.infiniflow.dictation.ui.compose.TourLayer
import app.infiniflow.dictation.ui.compose.tourTarget
import app.infiniflow.dictation.ui.compose.AuthScreen
import app.infiniflow.dictation.auth.Auth
import android.content.Intent
import androidx.compose.animation.slideInVertically

/**
 * The app. A splash, then five destinations in a bottom bar (on wide windows, a side rail):
 * Home, Dictionary, Snippets, Insights and Settings.
 */
class MainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        app.infiniflow.dictation.Settings.init(this)
        // Cold start only: a recreated activity keeps the launcher icon it already has.
        if (savedInstanceState == null) app.infiniflow.dictation.LauncherIcon.follow(this)
        app.infiniflow.dictation.ui.compose.NotificationPrompt.init(this)
        app.infiniflow.dictation.ui.compose.NotificationPrompt.countOpen()
        // Accounts: restore the session, renew it if needed, and finish a sign-in that opened this app.
        Auth.init(this)
        app.infiniflow.dictation.Features.init(this)
        app.infiniflow.dictation.Features.refresh()
        Updates.init(this)
        app.infiniflow.dictation.audio.PendingAudio.start(this)
        Auth.refreshIfNeeded()
        Auth.handle(intent?.data)
        // Restore FlowDot when the app opens, if "Always show" is on.
        if (app.infiniflow.dictation.Settings.dotAlways) {
            if (app.infiniflow.dictation.Settings.dotAlways) app.infiniflow.dictation.bubble.FlowDotService.start(this)
        }
        setContent {
            InfiniFlowTheme {
                app.infiniflow.dictation.ui.ScrollSpeedCap {
                    AppRoot()
                }
                app.infiniflow.dictation.ui.compose.NotificationPromptDialog()
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        // The email link or the Google return opens the app that is already running.
        Auth.handle(intent.data)
    }

    override fun onResume() {
        super.onResume()
        Tick.bump()
        Updates.startChecking()
    }

    override fun onPause() {
        Updates.stopChecking()
        super.onPause()
    }
}

private val labels = listOf("Home", "Dictionary", "Snippets", "Insights")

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
    // Until the user signs in or chooses guest, the sign-in screen shows. Then the app opens.
    AnimatedVisibility(
        visible = splashDone && Auth.needsSignIn,
        enter = fadeIn(tween(450)) + slideInVertically(tween(550, easing = FastOutSlowInEasing)) { it / 10 },
        exit = fadeOut(tween(300)) + scaleOut(tween(300), targetScale = 0.98f)
    ) {
        AuthScreen()
    }
    AnimatedVisibility(
        visible = splashDone && !Auth.needsSignIn,
        enter = fadeIn(tween(450, easing = FastOutSlowInEasing)) + scaleIn(tween(450), initialScale = 0.96f),
        exit = fadeOut(tween(250))
    ) {
        MainApp()
    }
    AnimatedVisibility(
        visible = Updates.pageOpen,
        enter = fadeIn(tween(220)) + slideInVertically(tween(260)) { it / 8 },
        exit = fadeOut(tween(180))
    ) {
        UpdatePageScreen()
    }
    // The intro plays once after sign-in, and again when the Tutorial tab asks for it.
    var showIntro by rememberSaveable { mutableStateOf(!Settings.introSeen) }
    val introRequest by app.infiniflow.dictation.ui.compose.SettingsRouter.request
    LaunchedEffect(introRequest) {
        if (introRequest == "intro") {
            showIntro = true
            app.infiniflow.dictation.ui.compose.SettingsRouter.request.value = null
        }
    }
    AnimatedVisibility(
        visible = splashDone && !Auth.needsSignIn && showIntro,
        enter = fadeIn(tween(300)),
        exit = fadeOut(tween(300))
    ) {
        app.infiniflow.dictation.ui.compose.IntroOverlay(onDone = {
            Settings.introSeen = true
            showIntro = false
        })
    }
    // The guided tour sits over everything in the app.
    TourLayer()
    WhatsNewDialog()
    app.infiniflow.dictation.ui.compose.UpdateReadyDialog()
}

@Composable
private fun MainApp() {
    var tab by rememberSaveable { mutableIntStateOf(0) }
    val haptic = LocalHapticFeedback.current
    // Phones get a bottom bar; wider windows (tablets, landscape) get a side rail.
    val wide = LocalConfiguration.current.screenWidthDp >= 600
    val select: (Int) -> Unit = { i ->
        if (i != tab) {
            tab = i
            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        }
    }
    // The guided tour asks for a tab; take the request once.
    val wantTab by Tour.wantTab
    LaunchedEffect(wantTab) {
        wantTab?.let { wanted ->
            tab = wanted
            Tour.wantTab.value = null
        }
    }

    Row(Modifier.fillMaxSize()) {
        if (wide) {
            NavigationRail {
                labels.forEachIndexed { i, label ->
                    NavigationRailItem(
                        selected = tab == i,
                        onClick = { select(i) },
                        icon = { Icon(if (tab == i) selectedNavIcons[i] else unselectedNavIcons[i], contentDescription = null) },
                        label = { Text(label) },
                        modifier = Modifier.tourTarget("tab_$i")
                    )
                }
            }
        }
        val gridInk = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f)
        val style = LocalStyle.current
        var listening by remember { mutableStateOf(false) }
        Scaffold(
            modifier = Modifier.weight(1f),
            topBar = {
                if (style == Style.CONTROL_ROOM) {
                    Box(Modifier.tourTarget("settings")) { CommandStrip(tab = tab, onSelect = select) }
                }
            },
            bottomBar = {
                MainBottomBar(
                    tab = tab,
                    select = select,
                    wide = wide,
                    listening = listening,
                    onListening = { listening = it }
                )
            }
        ) { padding ->
          Box(Modifier.padding(padding).fillMaxSize()) {
            // Tabs slide in the direction you move, with a slight scale, and cross-fade.
            AnimatedContent(
                targetState = tab,
                modifier = Modifier.fillMaxSize().drawBehind {
                    if (style == Style.CLASSIC) {
                        // Classic: the faint paper grid behind every page.
                        val step = 28.dp.toPx()
                        var x = 0f
                        while (x < size.width) { drawLine(gridInk, Offset(x, 0f), Offset(x, size.height), 1f); x += step }
                        var y = 0f
                        while (y < size.height) { drawLine(gridInk, Offset(0f, y), Offset(size.width, y), 1f); y += step }
                    }
                },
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
                    0 -> HomeScreen(onInsights = { select(3) }, onSettings = { select(4) })
                    1 -> DictionaryScreen(onSettings = { select(4) })
                    2 -> SnippetsScreen(onSettings = { select(4) })
                    3 -> InsightsScreen(onBack = { select(0) })
                    else -> SettingsScreen(onBack = { select(0) })
                }
            }
            // One settings button at the top right of every page. The Settings page is the one it opens.
            if (tab != 4 && style != Style.CONTROL_ROOM) {
                Row(
                    Modifier.align(Alignment.TopEnd).statusBarsPadding().padding(end = 16.dp, top = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (Settings.engine == "offline") OfflineBadge()
                    SettingsButton(onClick = { select(4) }, modifier = Modifier.tourTarget("settings"))
                }
            }
          }
        }
    }
}

/**
 * The bottom bar. The mic sits in the middle, raised above the bar, and grows upwards while dictating.
 * While dictating, the nav slides away and the bar becomes the recorder.
 */
@Composable
private fun MainBottomBar(
    tab: Int,
    select: (Int) -> Unit,
    wide: Boolean,
    listening: Boolean,
    onListening: (Boolean) -> Unit
) {
    val barInk = MaterialTheme.colorScheme.onSurface
    val controlRoom = LocalStyle.current == Style.CONTROL_ROOM
    val topNav = false
    Box(
        Modifier.fillMaxWidth().then(
            // Classic has a framed top edge, like the desk's bars. Original has none.
            when (LocalStyle.current) {
                Style.CLASSIC -> Modifier.drawBehind {
                    drawLine(barInk, Offset(0f, 0f), Offset(size.width, 0f), 2.dp.toPx())
                }
                else -> Modifier
            }
        ),
        contentAlignment = if (controlRoom) Alignment.BottomEnd else Alignment.BottomCenter
    ) {
        if (!wide && !controlRoom && !topNav) {
            AnimatedVisibility(
                visible = true,
                enter = fadeIn(tween(220)) + expandVertically(tween(260)),
                exit = fadeOut(tween(160)) + shrinkVertically(tween(260))
            ) {
                NavigationBar {
                    labels.forEachIndexed { i, label ->
                        if (i == labels.size / 2) Spacer(Modifier.width(80.dp))
                        NavigationBarItem(
                            selected = tab == i,
                            onClick = { select(i) },
                            icon = { Icon(if (tab == i) selectedNavIcons[i] else unselectedNavIcons[i], contentDescription = null) },
                            label = { Text(label) },
                            modifier = Modifier.tourTarget("tab_$i")
                        )
                    }
                }
            }
        }
        MicDock(
            Modifier.navigationBarsPadding().padding(
                end = if (controlRoom) 16.dp else 0.dp,
                bottom = if (controlRoom) 16.dp else if (wide) 12.dp else if (listening) 96.dp else 30.dp
            ).tourTarget("mic"),
            onListening = onListening
        )
    }
}
