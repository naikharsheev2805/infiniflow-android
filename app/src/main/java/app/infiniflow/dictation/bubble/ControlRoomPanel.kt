package app.infiniflow.dictation.bubble

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay

// The Control Room panel is always dark, so its colours are fixed rather than taken from the theme.
// The accent (for listening) and the semantic colours (processing yellow, success green, error red) are the only other colours.
private val CR_BG = Color(0xFF0A0B09)
private val CR_LINE = Color(0xFF4A4C46)
private val CR_TEXT = Color(0xFFD9D6CC)
private val CR_MUTED = Color(0xFF6F7068)
private val CR_DIM = Color(0xFF3C3E39)
private val CR_GREEN = Color(0xFF7BE08A)
private val CR_YELLOW = Color(0xFFE8B84A)
private val CR_RED = Color(0xFFE5533D)

/** The processing stages, in the order the pipeline runs them. PanelState.stage counts up through them. */
private val STAGES = listOf(
    "ANALYSING INPUT...",
    "REMOVING FILLERS...",
    "APPLYING DICTIONARY...",
    "CORRECTING TEXT...",
    "FINALISING OUTPUT..."
)

/** The Control Room FlowPanel: a terminal console. The header and footer stay put; only the text scrolls, under them. */
@Composable
internal fun ControlRoomPanel() {
    val accent = Color(PanelState.accent)
    val mode = PanelState.mode
    val working = mode == "LISTEN" && PanelState.status == "working"
    val hasFooter = mode == "LEARN" || mode == "RESULT" || PanelState.error.isNotEmpty()
    val scroll = rememberScrollState()
    Box(
        Modifier
            .fillMaxWidth()
            .heightIn(max = 320.dp)
            .background(CR_BG)
            // A thick outline that never scrolls away: it is the panel's frame.
            .border(3.dp, CR_TEXT)
    ) {
        Column(Modifier.fillMaxWidth().verticalScroll(scroll).padding(horizontal = 14.dp)) {
            // Room for the fixed header, so the first lines are not hidden under it.
            Spacer(Modifier.height(if (mode == "LISTEN") 100.dp else 14.dp))
            if (working) {
                ProcessingLines(PanelState.stage)
            } else if (mode == "LISTEN") {
                TerminalLine("> Listening... Speak clearly.", CR_TEXT)
            }
            if (mode == "LEARN") TerminalLine(PanelState.learn, CR_TEXT)
            if (mode == "RESULT" || (mode == "LISTEN" && PanelState.result.isNotEmpty())) {
                TerminalOutput(PanelState.result, onFinished = {})
            }
            if (PanelState.notice.isNotEmpty() && PanelState.error.isEmpty()) {
                Spacer(Modifier.height(6.dp))
                TerminalLine("! " + PanelState.notice, CR_YELLOW)
            }
            if (PanelState.error.isNotEmpty()) {
                Spacer(Modifier.height(8.dp))
                TerminalLine("! " + PanelState.error, CR_RED)
            }
            // Room for the fixed footer, so the last lines can scroll clear of it.
            Spacer(Modifier.height(if (hasFooter) 64.dp else 14.dp))
        }

        if (mode == "LISTEN") {
            // The header: drag it to move the panel. It holds the cancel, the level bars, the stop and the timer.
            Column(
                Modifier
                    .align(Alignment.TopStart)
                    .fillMaxWidth()
                    .background(CR_BG)
                    .padding(14.dp)
                    .pointerInput(Unit) {
                        detectDragGestures { change, drag ->
                            change.consume()
                            PanelState.onDrag(drag.x, drag.y)
                        }
                    }
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    CommandButton("[ X ]", CR_TEXT) { PanelState.onCancel() }
                    Spacer(Modifier.width(10.dp))
                    Box(Modifier.weight(1f).height(36.dp), contentAlignment = Alignment.Center) {
                        if (working) SegmentBar(PanelState.stage) else LevelBars(PanelState.level, accent)
                    }
                    Spacer(Modifier.width(10.dp))
                    CommandButton("[ ✓ ]", CR_TEXT) { PanelState.onStop() }
                }
                Spacer(Modifier.height(6.dp))
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center, modifier = Modifier.fillMaxWidth()) {
                    // The dot's colour is semantic: accent while listening, yellow while processing, red on error.
                    val dot = when {
                        PanelState.status == "error" -> CR_RED
                        working -> CR_YELLOW
                        PanelState.status == "listening" -> accent
                        else -> CR_MUTED
                    }
                    Box(Modifier.size(7.dp).background(dot))
                    Spacer(Modifier.width(8.dp))
                    Text(PanelState.timer, color = CR_MUTED, size = 13)
                }
            }
        }

        if (hasFooter) {
            // The footer: fixed buttons, with a background so the text passes under them.
            Column(
                Modifier
                    .align(Alignment.BottomStart)
                    .fillMaxWidth()
                    .background(CR_BG)
                    .padding(14.dp)
            ) {
                if (mode == "LEARN") {
                    Row {
                        CommandButton("[ YES, ALWAYS ]", CR_TEXT, PanelState.onAcceptLearn)
                        Spacer(Modifier.width(10.dp))
                        CommandButton("[ NOT NOW ]", CR_MUTED, PanelState.onDismissLearn)
                    }
                }
                if (PanelState.error.isNotEmpty()) {
                    Row {
                        CommandButton("[ RETRY ]", CR_TEXT, PanelState.onRetry)
                        Spacer(Modifier.width(10.dp))
                        CommandButton("[ LATER ]", CR_MUTED, PanelState.onLater)
                    }
                }
                if (mode == "RESULT") {
                    Row {
                        CommandButton("[ COPY ]", CR_TEXT, PanelState.onCopy)
                        Spacer(Modifier.width(10.dp))
                        CommandButton("[ DONE ]", CR_TEXT, PanelState.onDone)
                    }
                }
            }
        }
    }
}

/** The rectangular bars of the input level, scrolling left. Each bar is the level at that moment. */
@Composable
private fun LevelBars(level: Float, colour: Color) {
    val history = remember { FloatArray(40) }
    var frame by remember { mutableIntStateOf(0) }
    val current by rememberUpdatedState(level)
    LaunchedEffect(Unit) {
        var smooth = 0f
        while (true) {
            // Eight samples a second and smoothed, so the bars move at a readable pace. The level is already scaled.
            delay(125)
            smooth += (current - smooth) * 0.35f
            val v = if (smooth < 0.05f) 0f else smooth
            System.arraycopy(history, 1, history, 0, history.size - 1)
            history[history.size - 1] = v
            frame++
        }
    }
    Canvas(Modifier.fillMaxWidth().height(36.dp)) {
        @Suppress("UNUSED_VARIABLE") val redraw = frame
        val slot = size.width / history.size
        val bar = slot * 0.55f
        val minH = 2.dp.toPx()
        for (i in history.indices) {
            val h = maxOf(minH, history[i] * size.height * 0.9f)
            drawRect(colour, Offset(i * slot + (slot - bar) / 2f, (size.height - h) / 2f), Size(bar, h))
        }
    }
}

/** A segmented progress bar, filled one segment at a time as the stages finish. */
@Composable
private fun SegmentBar(stage: Int) {
    val segments = 14
    // stage is the number of stages finished, so the bar fills as each one completes.
    val lit = (stage * segments) / STAGES.size
    Row(Modifier.fillMaxWidth().height(14.dp), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
        for (i in 0 until segments) {
            Box(Modifier.weight(1f).fillMaxWidth().height(14.dp).background(if (i < lit) CR_YELLOW else CR_DIM))
        }
    }
}

/** The stage list: [ OK ] for a finished stage, [ .. ] for the one running and the ones still to come. */
@Composable
private fun ProcessingLines(stage: Int) {
    Column {
        STAGES.forEachIndexed { i, name ->
            val done = i < stage
            Row {
                Text(if (done) "[ OK ]" else "[ .. ]", color = if (done) CR_GREEN else CR_MUTED, size = 13)
                Spacer(Modifier.width(10.dp))
                Text(name, color = if (done) CR_TEXT else CR_MUTED, size = 13)
            }
        }
    }
}

/**
 * The transcript, typed out in the terminal. The text changes as cleanup edits it: the part that no longer
 * matches is deleted character by character, or, for a long removal, selected in inverse video and dropped at
 * once. Then the new text is typed in. A solid block cursor blinks after the last character.
 */
@Composable
private fun TerminalOutput(target: String, onFinished: () -> Unit) {
    var shown by remember { mutableStateOf("") }
    var selectFrom by remember { mutableIntStateOf(-1) }
    val cursorOn by produceState(true) {
        while (true) {
            delay(500)
            value = !value
        }
    }
    LaunchedEffect(target) {
        var cur = shown
        val keep = cur.commonPrefixWith(target).length
        val removed = cur.length - keep
        if (removed > 12) {
            // A large removal: select it in inverse video, then drop it in one step.
            selectFrom = keep
            delay(320)
            selectFrom = -1
            cur = cur.take(keep)
            shown = cur
        } else {
            while (cur.length > keep) {
                cur = cur.dropLast(1)
                shown = cur
                delay(28)
            }
        }
        // Type the new text. Long text goes in bigger steps, so it never keeps the user waiting.
        while (cur.length < target.length) {
            val step = maxOf(1, (target.length - cur.length) / 40)
            cur = target.take(minOf(target.length, cur.length + step))
            shown = cur
            delay(20)
        }
        if (target.isNotEmpty()) onFinished()
    }
    val finished = shown == target && target.isNotEmpty()
    val cut = selectFrom
    val text = buildAnnotatedString {
        if (cut in 0 until shown.length) {
            append(shown.substring(0, cut))
            pushStyle(SpanStyle(background = CR_TEXT, color = CR_BG))
            append(shown.substring(cut))
            pop()
        } else {
            append(shown)
        }
        // The block cursor is a space drawn with a light background: one full character cell that blinks on and off.
        if (cursorOn) {
            pushStyle(SpanStyle(background = CR_TEXT, color = CR_BG))
            append(" ")
            pop()
        }
    }
    Spacer(Modifier.height(8.dp))
    Text(text, color = CR_TEXT, size = 14, lineHeight = 21)
    if (finished) {
        Spacer(Modifier.height(6.dp))
        TerminalLine("> OUTPUT READY.", CR_GREEN)
    }
}

@Composable
private fun TerminalLine(text: String, colour: Color) {
    Text(text, color = colour, size = 14, lineHeight = 21)
}

@Composable
private fun CommandButton(label: String, colour: Color, onClick: () -> Unit) {
    Text(
        label,
        color = colour,
        size = 13,
        modifier = Modifier.border(1.dp, CR_LINE).clickable { onClick() }.padding(horizontal = 8.dp, vertical = 6.dp)
    )
}

/** Monospaced text in the Control Room font. */
@Composable
private fun Text(
    text: androidx.compose.ui.text.AnnotatedString,
    color: Color,
    size: Int,
    lineHeight: Int = size + 4,
) {
    androidx.compose.material3.Text(
        text = text,
        color = color,
        fontFamily = FontFamily.Monospace,
        fontSize = size.sp,
        lineHeight = lineHeight.sp,
    )
}

@Composable
private fun Text(
    text: String,
    color: Color,
    size: Int,
    lineHeight: Int = size + 4,
    modifier: Modifier = Modifier,
) {
    androidx.compose.material3.Text(
        text = text,
        color = color,
        fontFamily = FontFamily.Monospace,
        fontSize = size.sp,
        lineHeight = lineHeight.sp,
        modifier = modifier,
    )
}
