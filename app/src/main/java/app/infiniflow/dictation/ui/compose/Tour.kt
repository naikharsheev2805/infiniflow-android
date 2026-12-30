package app.infiniflow.dictation.ui.compose

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.border
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

/**
 * The guided tour: a spotlight over the real app. Everything outside the spotlight is dimmed and does not
 * respond, so each stop points at one control. Stops open the right tab (and Settings tab) by themselves.
 */
object Tour {
    /** Whether the tour is showing. */
    val active = mutableStateOf(false)
    /** The stop being shown, an index into [stops]. */
    val step = mutableIntStateOf(0)
    /** Where each target sits on screen, in root coordinates. Filled in by the control that shows it. */
    val rects = mutableStateMapOf<String, Rect>()
    /** A main tab the tour wants open. MainApp takes it and clears it. */
    val wantTab = mutableStateOf<Int?>(null)

    fun start() {
        step.intValue = 0
        active.value = true
    }

    /** Leaves the tour where the user is. */
    fun stop() {
        active.value = false
    }

    /** Leaves the tour and lands on Home. */
    fun finish() {
        active.value = false
        wantTab.value = 0
    }

    fun place(key: String, rect: Rect) {
        if (rects[key] != rect) rects[key] = rect
    }
}

/**
 * Marks a control as a tour target. The key is the name the tour's stops use.
 * The rectangle is forgotten when the control leaves the screen.
 */
fun Modifier.tourTarget(key: String): Modifier = composed {
    DisposableEffect(key) {
        onDispose { Tour.rects.remove(key) }
    }
    onGloballyPositioned { Tour.place(key, it.boundsInRoot()) }
}

/**
 * One stop. [target] is a key from [tourTarget], or null for a card in the middle of the screen.
 * [tab] is the main tab to show (0 Home, 1 Dictionary, 2 Snippets, 3 Insights, 4 Settings).
 * [settingsTab] is the Settings tab to show when the stop is in Settings.
 */
private class Stop(
    val title: String,
    val body: String,
    val target: String?,
    val tab: Int,
    val settingsTab: Int? = null
)

private val stops = listOf(
    Stop(
        "A quick tour",
        "The rest of the screen dims while we go through the parts you use most. You can leave at any time.",
        target = null, tab = 0
    ),
    Stop(
        "Home",
        "Your dictations land here, newest first. Each one has its own actions, such as Translate and Set alarm.",
        target = "tab_0", tab = 0
    ),
    Stop(
        "Dictate here",
        "The middle button dictates inside InfiniFlow. Tap it to speak, and tap again when you are done.",
        target = "mic", tab = 0
    ),
    Stop(
        "Dictionary",
        "Names and terms you want written correctly every time.",
        target = "tab_1", tab = 1
    ),
    Stop(
        "Snippets",
        "A short word that expands into a longer phrase, such as your address or a sign-off.",
        target = "tab_2", tab = 2
    ),
    Stop(
        "Insights",
        "Your word count, how much faster you speak than you type, and your streak.",
        target = "tab_3", tab = 3
    ),
    Stop(
        "Settings",
        "Settings is at the top right of each page. Everything else in this tour lives there.",
        target = "settings", tab = 0
    ),
    Stop(
        "Look",
        "Pick a style and an accent colour. Classic and Control Room change how the whole app looks.",
        target = "settings_tabs", tab = 4, settingsTab = 1
    ),
    Stop(
        "FlowDot",
        "Turn on the dot that floats over other apps, and text-field detection so it appears when you tap a box you can type in.",
        target = "settings_tabs", tab = 4, settingsTab = 3
    ),
    Stop(
        "That is the tour",
        "Open any app with a text box and tap the dot to dictate there. You can run this tour again from the Tutorial tab in Settings.",
        target = null, tab = 0
    ),
)

/**
 * Sits above the whole app while the tour runs. Put it after the app's content so it is drawn on top.
 */
@Composable
fun TourLayer() {
    val active = Tour.active.value
    val index = Tour.step.intValue.coerceIn(0, stops.lastIndex)
    val stop = stops[index]

    // Each stop opens its own tab, and its Settings tab if it has one.
    LaunchedEffect(active, index) {
        if (!active) return@LaunchedEffect
        Tour.wantTab.value = stop.tab
        stop.settingsTab?.let { SettingsRouter.request.value = "tab:$it" }
    }

    BackHandler(enabled = active) { Tour.stop() }

    AnimatedVisibility(
        visible = active,
        enter = fadeIn(tween(260)),
        exit = fadeOut(tween(200))
    ) {
        TourBody(index)
    }
}

/** Font for the tour text: monospace in Control Room, the default otherwise. */
@Composable
private fun tourFont(): androidx.compose.ui.text.font.FontFamily? =
    if (LocalStyle.current == Style.CONTROL_ROOM) androidx.compose.ui.text.font.FontFamily.Monospace else null

@Composable
private fun TourBody(index: Int) {
    val stop = stops[index]
    val controlRoom = LocalStyle.current == Style.CONTROL_ROOM
    val mono = tourFont()
    val density = LocalDensity.current
    val grow = with(density) { 8.dp.toPx() }
    val radius = if (controlRoom) 0f else with(density) { 16.dp.toPx() }

    // The spotlight: the target, a little larger than it is.
    val target: Rect? = stop.target?.let { Tour.rects[it] }?.inflate(grow)
    // Keep the last spotlight so it can shrink away smoothly when a stop has none.
    var last by remember { mutableStateOf<Rect?>(null) }
    LaunchedEffect(target) { if (target != null) last = target }
    val shown = target ?: last
    val l by animateFloatAsState(shown?.left ?: 0f, tween(380), label = "tour-l")
    val t by animateFloatAsState(shown?.top ?: 0f, tween(380), label = "tour-t")
    val r by animateFloatAsState(shown?.right ?: 0f, tween(380), label = "tour-r")
    val b by animateFloatAsState(shown?.bottom ?: 0f, tween(380), label = "tour-b")

    // Touches: inside the spotlight and on the card pass through; everything else is stopped.
    var cardRect by remember { mutableStateOf<Rect?>(null) }
    val holeNow by rememberUpdatedState(target)
    val cardNow by rememberUpdatedState(cardRect)

    val dim = Color.Black.copy(alpha = 0.62f)
    val ink = MaterialTheme.colorScheme.onSurface

    BoxWithConstraints(Modifier.fillMaxSize()) {
        val lowerHalf = target != null && target.center.y > with(density) { maxHeight.toPx() } / 2f
        val cardAlign = when {
            target == null -> Alignment.Center
            lowerHalf -> Alignment.TopCenter
            else -> Alignment.BottomCenter
        }

        Box(
            Modifier
                .fillMaxSize()
                .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
                .drawWithContent {
                    drawRect(dim)
                    if (target != null) {
                        drawRoundRect(
                            color = Color.Transparent,
                            topLeft = Offset(l, t),
                            size = Size(r - l, b - t),
                            cornerRadius = CornerRadius(radius),
                            blendMode = BlendMode.Clear
                        )
                    }
                }
                .pointerInput(Unit) {
                    awaitPointerEventScope {
                        while (true) {
                            val event = awaitPointerEvent(PointerEventPass.Initial)
                            event.changes.forEach { change ->
                                val p = change.position
                                val onHole = holeNow?.contains(p) == true
                                val onCard = cardNow?.contains(p) == true
                                if (!onHole && !onCard) change.consume()
                            }
                        }
                    }
                }
        )

        Column(
            Modifier
                .align(cardAlign)
                .then(
                    if (cardAlign == Alignment.BottomCenter) {
                        Modifier.navigationBarsPadding().padding(start = 16.dp, end = 16.dp, bottom = 104.dp)
                    } else {
                        Modifier.statusBarsPadding().padding(start = 16.dp, end = 16.dp, top = 72.dp)
                    }
                )
                .widthIn(max = 460.dp)
                .fillMaxWidth()
                .onGloballyPositioned { cardRect = it.boundsInRoot() }
                .background(MaterialTheme.colorScheme.surface, styledCardShape())
                .border(1.dp, MaterialTheme.colorScheme.outlineVariant, styledCardShape())
                .padding(20.dp)
        ) {
            Text(
                "Stop ${index + 1} of ${stops.size}",
                style = MaterialTheme.typography.labelLarge,
                fontFamily = mono,
                color = MaterialTheme.colorScheme.primary
            )
            Spacer(Modifier.height(10.dp))
            Text(
                stop.title,
                style = MaterialTheme.typography.headlineSmall,
                fontFamily = mono,
                fontWeight = FontWeight.Bold,
                color = ink
            )
            Spacer(Modifier.height(8.dp))
            Text(
                stop.body,
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(18.dp))
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                FlowTextButton("skip tour", onClick = { Tour.stop() })
                Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    if (index > 0) FlowTextButton("back", onClick = { Tour.step.intValue = index - 1 })
                    if (index < stops.lastIndex) {
                        FlowTextButton("next", onClick = { Tour.step.intValue = index + 1 })
                    } else {
                        FlowTextButton("finish", onClick = { Tour.finish() })
                    }
                }
            }
        }
    }
}
