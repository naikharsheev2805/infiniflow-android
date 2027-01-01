package app.infiniflow.dictation.ui.compose

import app.infiniflow.dictation.bubble.SphereView
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import app.infiniflow.dictation.bubble.WordFlow
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.scale
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay

/**
 * Asks the app to do something from elsewhere: "tutorial" opens the Tutorial tab in Settings,
 * and "intro" plays the intro again. Whoever handles the request clears it.
 */
object SettingsRouter {
    val request = mutableStateOf<String?>(null)
}

/** Monospace in Control Room, the default font otherwise. */
@Composable
private fun controlFont(): FontFamily? =
    if (LocalStyle.current == Style.CONTROL_ROOM) FontFamily.Monospace else null

/* ---------- The intro: an animated walk through the features ---------- */

private class IntroSlide(val title: String, val body: String, val visual: @Composable () -> Unit)

/**
 * Full-screen intro shown once after sign-in, and again from the Tutorial tab. Swipe or use the buttons.
 * The last slide points to the Tutorial in Settings.
 */
@Composable
fun IntroOverlay(onDone: () -> Unit) {
    val slides = listOf(
        IntroSlide("Welcome to InfiniFlow", "Dictation that follows you into every app. Here is what it can do.") { IntroDotVisual() },
        IntroSlide("Flow anytime, anywhere", "Tap the dot over any app, speak, and tap again. The words land in the box you are typing in.") { IntroWordsVisual() },
        IntroSlide("Clean without the clutter", "Fillers like um and uh, and repeated words, are removed for you.") { IntroCleanVisual() },
        IntroSlide("Each app, its own voice", "Write formal in email, casual in chat, and plain in code. Set a style for each app.") { IntroVoicesVisual() },
        IntroSlide("Snippets and your words", "Say a short shortcut and get a full phrase. Teach it names and terms it should always get right.") { IntroSnippetVisual() },
        IntroSlide("Tools built in", "Translate any dictation, have results read aloud, and say remind me to pay rent at 9 am to set an alarm.") { IntroToolsVisual() },
        IntroSlide("See what you have saved", "Insights shows your words, how much faster you speak than you type, and your streak.") { IntroInsightsVisual() },
        IntroSlide("Take the tour", "A guided walk through the app. Each stop points at the control it describes. Start it from Home, or from the Tutorial tab in Settings.") { IntroTutorialVisual() },
    )
    var index by rememberSaveable { mutableIntStateOf(0) }
    var drag by remember { mutableStateOf(0f) }
    val last = slides.lastIndex
    val mono = controlFont()
    val controlRoom = LocalStyle.current == Style.CONTROL_ROOM

    Column(
        Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(horizontal = 24.dp, vertical = 16.dp)
            .pointerInput(Unit) {
                detectHorizontalDragGestures(
                    onDragStart = { drag = 0f },
                    onDragEnd = {
                        if (drag < -80f && index < last) index++
                        if (drag > 80f && index > 0) index--
                        drag = 0f
                    },
                    onDragCancel = { drag = 0f }
                ) { _, amount -> drag += amount }
            }
    ) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text("InfiniFlow", fontFamily = mono, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
            Text(
                if (controlRoom) "[ skip ]" else "Skip",
                fontFamily = mono,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.clickable(onClick = onDone).padding(8.dp)
            )
        }
        Spacer(Modifier.height(16.dp))

        AnimatedContent(
            targetState = index,
            modifier = Modifier.weight(1f).fillMaxWidth(),
            transitionSpec = {
                val forward = targetState > initialState
                (slideInHorizontally(tween(380, easing = FastOutSlowInEasing)) { full -> if (forward) full / 5 else -full / 5 } +
                    fadeIn(tween(300))) togetherWith
                    (slideOutHorizontally(tween(380, easing = FastOutSlowInEasing)) { full -> if (forward) -full / 5 else full / 5 } +
                        fadeOut(tween(200)))
            },
            label = "intro"
        ) { i ->
            val slide = slides[i.coerceIn(0, last)]
            Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                Box(Modifier.height(180.dp).fillMaxWidth(), contentAlignment = Alignment.Center) {
                    slide.visual()
                }
                Spacer(Modifier.height(28.dp))
                Text(
                    slide.title,
                    fontFamily = mono,
                    fontWeight = FontWeight.Bold,
                    style = MaterialTheme.typography.headlineSmall,
                    textAlign = TextAlign.Center,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Spacer(Modifier.height(12.dp))
                Text(
                    slide.body,
                    style = MaterialTheme.typography.bodyLarge,
                    textAlign = TextAlign.Center,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        Row(Modifier.fillMaxWidth().padding(vertical = 16.dp), horizontalArrangement = Arrangement.Center) {
            slides.indices.forEach { i ->
                val on = i == index
                Box(
                    Modifier
                        .padding(horizontal = 4.dp)
                        .size(if (on) 10.dp else 7.dp)
                        .background(
                            if (on) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
                            if (controlRoom) androidx.compose.ui.graphics.RectangleShape else CircleShape
                        )
                )
            }
        }

        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            if (index > 0) {
                FlowTextButton("back", onClick = { index-- })
            } else {
                Spacer(Modifier.width(1.dp))
            }
            if (index < last) {
                FlowTextButton("next", onClick = { index++ })
            } else {
                FlowTextButton("start", onClick = onDone)
            }
        }
    }
}

/** The real FlowDot, drawn in the current style: the same view the app shows over other apps. */
@Composable
private fun IntroDotVisual() {
    val controlRoom = LocalStyle.current == Style.CONTROL_ROOM
    val colour = MaterialTheme.colorScheme.primary.toArgb()
    AndroidView(
        modifier = Modifier.size(150.dp),
        factory = { ctx -> SphereView(ctx).apply { setOffline(false); playAppear() } },
        update = { v ->
            val d = v.resources.displayMetrics.density
            v.setInstrument(controlRoom)
            v.setStyle(colour, 255)
            // Same proportions as the app: Classic has halos around a 44 dp circle, Control Room's glass is just the circle.
            v.setGeometry(22f * d, (if (controlRoom) 22.9f else 33f) * d)
        }
    )
}

/** Control Room types the words out one character at a time, with a block caret that blinks. */
@Composable
private fun TypedIntroLine(text: String) {
    var shown by remember { mutableIntStateOf(0) }
    var caretOn by remember { mutableStateOf(true) }
    LaunchedEffect(text) {
        while (true) {
            shown = 0
            for (i in 1..text.length) {
                delay(90)
                shown = i
            }
            delay(2000)
        }
    }
    LaunchedEffect(Unit) {
        while (true) {
            delay(500)
            caretOn = !caretOn
        }
    }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
        Text(
            text.take(shown),
            style = MaterialTheme.typography.titleMedium,
            fontFamily = FontFamily.Monospace,
            color = MaterialTheme.colorScheme.primary
        )
        Box(
            Modifier
                .padding(start = 2.dp)
                .size(width = 10.dp, height = 20.dp)
                .background(MaterialTheme.colorScheme.primary.copy(alpha = if (caretOn) 1f else 0f))
        )
    }
}

/**
 * Control Room intro text, edited the way the FlowPanel edits it. Each line is typed out one letter at a time with a
 * block caret. Then the whole line is selected in inverse video and dropped at once, and the next line is typed in.
 */
@Composable
private fun CrTypedCycle(lines: List<String>, style: TextStyle, colour: Color, holdMs: Long = 1400L) {
    var shown by remember { mutableStateOf("") }
    var selected by remember { mutableStateOf(false) }
    var caretOn by remember { mutableStateOf(true) }
    LaunchedEffect(lines) {
        while (true) {
            for (line in lines) {
                for (i in 1..line.length) {
                    shown = line.take(i)
                    delay(55)
                }
                delay(holdMs)
                selected = true
                delay(420)
                selected = false
                shown = ""
                delay(220)
            }
        }
    }
    LaunchedEffect(Unit) {
        while (true) {
            delay(500)
            caretOn = !caretOn
        }
    }
    val paper = MaterialTheme.colorScheme.background
    val text = buildAnnotatedString {
        if (selected) {
            pushStyle(SpanStyle(background = colour, color = paper))
            append(shown)
            pop()
        } else {
            append(shown)
        }
        if (caretOn) {
            pushStyle(SpanStyle(background = colour))
            append(" ")
            pop()
        }
    }
    Text(
        text,
        style = style,
        fontFamily = FontFamily.Monospace,
        color = colour,
        textAlign = TextAlign.Center,
        modifier = Modifier.fillMaxWidth()
    )
}

@Composable
private fun IntroWordsVisual() {
    if (LocalStyle.current == Style.CONTROL_ROOM) {
        TypedIntroLine("remind me to pay rent at 9 am")
    } else {
        ClassicIntroWords()
    }
}

@Composable
private fun ClassicIntroWords() {
    val words = listOf("remind", "me", "to", "pay", "rent", "at", "9", "am")
    var shown by remember { mutableIntStateOf(0) }
    LaunchedEffect(Unit) {
        while (true) {
            shown = 0
            for (i in words.indices) {
                delay(260)
                shown = i + 1
            }
            delay(1600)
        }
    }
    val spoken = words.take(shown).joinToString(" ")
    // Classic: the same word fade and accent flash as the FlowPanel, so the intro shows what the user will see.
    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        WordFlow(text = spoken, ink = MaterialTheme.colorScheme.onSurface, accent = MaterialTheme.colorScheme.primary)
    }
}

@Composable
private fun IntroCleanVisual() {
    if (LocalStyle.current == Style.CONTROL_ROOM) {
        CrTypedCycle(
            lines = listOf("um so I I think we should, uh, meet tomorrow", "So I think we should meet tomorrow."),
            style = MaterialTheme.typography.titleMedium,
            colour = MaterialTheme.colorScheme.onSurface
        )
        return
    }
    var clean by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(2000)
            clean = !clean
        }
    }
    AnimatedContent(
        targetState = clean,
        transitionSpec = { fadeIn(tween(420)) togetherWith fadeOut(tween(300)) },
        label = "clean"
    ) { c ->
        Text(
            if (c) "So I think we should meet tomorrow." else "um so I I think we should, uh, meet tomorrow",
            style = MaterialTheme.typography.titleMedium,
            fontFamily = controlFont(),
            textAlign = TextAlign.Center,
            color = if (c) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun IntroVoicesVisual() {
    if (LocalStyle.current == Style.CONTROL_ROOM) {
        CrTypedCycle(
            lines = listOf("[ email ]", "[ chat ]", "[ code ]"),
            style = MaterialTheme.typography.titleMedium,
            colour = MaterialTheme.colorScheme.primary
        )
        return
    }
    val names = listOf("Email", "Chat", "Code")
    var active by remember { mutableIntStateOf(0) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(1100)
            active = (active + 1) % names.size
        }
    }
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        names.forEachIndexed { i, name ->
            val on = i == active
            Text(
                if (LocalStyle.current == Style.CONTROL_ROOM) "[ ${name.lowercase()} ]" else name,
                fontFamily = controlFont(),
                fontWeight = FontWeight.SemiBold,
                color = if (on) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier
                    .background(
                        if (on) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant,
                        if (LocalStyle.current == Style.CONTROL_ROOM) androidx.compose.ui.graphics.RectangleShape else CircleShape
                    )
                    .padding(horizontal = 14.dp, vertical = 8.dp)
            )
        }
    }
}

@Composable
private fun IntroSnippetVisual() {
    if (LocalStyle.current == Style.CONTROL_ROOM) {
        CrTypedCycle(
            lines = listOf("sign-off", "Best regards,\nThe InfiniFlow team"),
            style = MaterialTheme.typography.titleLarge,
            colour = MaterialTheme.colorScheme.primary
        )
        return
    }
    var expanded by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(1800)
            expanded = !expanded
        }
    }
    AnimatedContent(
        targetState = expanded,
        transitionSpec = { fadeIn(tween(380)) togetherWith fadeOut(tween(260)) },
        label = "snippet"
    ) { e ->
        Text(
            if (e) "Best regards,\nThe InfiniFlow team" else "sign-off",
            style = MaterialTheme.typography.titleLarge,
            fontFamily = controlFont(),
            textAlign = TextAlign.Center,
            color = if (e) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun IntroToolsVisual() {
    if (LocalStyle.current == Style.CONTROL_ROOM) {
        CrTypedCycle(
            lines = listOf("[ translate ]", "[ set alarm ]", "[ read aloud ]"),
            style = MaterialTheme.typography.titleMedium,
            colour = MaterialTheme.colorScheme.primary
        )
        return
    }
    val tools = listOf("Translate", "Set alarm", "Read aloud")
    var shown by remember { mutableIntStateOf(0) }
    LaunchedEffect(Unit) {
        while (true) {
            shown = 0
            for (i in tools.indices) {
                delay(420)
                shown = i + 1
            }
            delay(1400)
        }
    }
    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        tools.forEachIndexed { i, label ->
            val on = i < shown
            Text(
                if (LocalStyle.current == Style.CONTROL_ROOM) "[ ${label.lowercase()} ]" else label,
                fontFamily = controlFont(),
                fontWeight = FontWeight.SemiBold,
                color = if (on) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
                modifier = Modifier.padding(4.dp)
            )
        }
    }
}

@Composable
private fun IntroInsightsVisual() {
    val target = 12480f
    var value by remember { mutableStateOf(0f) }
    LaunchedEffect(Unit) {
        while (true) {
            value = 0f
            val steps = 40
            for (i in 1..steps) {
                delay(30)
                value = target * i / steps
            }
            delay(1800)
        }
    }
    Text(
        "%,d".format(value.toInt()),
        style = MaterialTheme.typography.displaySmall,
        fontWeight = FontWeight.Black,
        fontFamily = controlFont(),
        color = MaterialTheme.colorScheme.primary
    )
}

@Composable
private fun IntroTutorialVisual() {
    if (LocalStyle.current == Style.CONTROL_ROOM) {
        CrTypedCycle(
            lines = listOf("[ home > tour ]"),
            style = MaterialTheme.typography.titleLarge,
            colour = MaterialTheme.colorScheme.primary,
            holdMs = 2000L
        )
        return
    }
    val t = rememberInfiniteTransition(label = "tutorial")
    val a by t.animateFloat(
        initialValue = 0.35f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(800), RepeatMode.Reverse),
        label = "tutorial-alpha"
    )
    Text(
        if (LocalStyle.current == Style.CONTROL_ROOM) "[ home > tour ]" else "Home  >  Tour",
        style = MaterialTheme.typography.titleLarge,
        fontFamily = controlFont(),
        color = MaterialTheme.colorScheme.primary.copy(alpha = a)
    )
}

/* ---------- The Tutorial tab: starts the guided tour ---------- */

/** The Tutorial tab in Settings: the tour, and the intro again. */
@Composable
fun TutorialPanel() {
    val mono = controlFont()
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
        Text("Take the tour", style = MaterialTheme.typography.headlineSmall, fontFamily = mono, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(8.dp))
        Text(
            "A guided walk through the app. The rest of the screen dims, and each stop points at the control it describes. It opens the right page for you, and you can leave at any time.",
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(Modifier.height(20.dp))
        FlowTextButton("start the tour", onClick = { Tour.start() })
        Spacer(Modifier.height(24.dp))
        FlowTextButton("watch the intro again", onClick = { SettingsRouter.request.value = "intro" })
    }
}

/** The Home screen's empty state: a ghost prompt, and a large way into the tour. */
@Composable
fun EmptyHome(onTour: () -> Unit) {
    val mono = controlFont()
    val controlRoom = LocalStyle.current == Style.CONTROL_ROOM
    Column(
        Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 40.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            if (controlRoom) "> start dictating" else "Start dictating",
            style = MaterialTheme.typography.displaySmall,
            fontWeight = FontWeight.Bold,
            fontFamily = mono,
            textAlign = TextAlign.Center,
            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.22f)
        )
        Spacer(Modifier.height(8.dp))
        Text(
            "Tap the dot, speak, and tap again. Your words show up here. Dictations appear when Keep history is on in Settings.",
            style = MaterialTheme.typography.bodyMedium,
            textAlign = TextAlign.Center,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(Modifier.height(28.dp))
        Text(
            if (controlRoom) "[ take the tour ]" else "Take the tour",
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Bold,
            fontFamily = mono,
            textAlign = TextAlign.Center,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.clickable(onClick = onTour).padding(12.dp)
        )
    }
}
