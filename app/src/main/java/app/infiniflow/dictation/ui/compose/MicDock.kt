package app.infiniflow.dictation.ui.compose

import androidx.compose.ui.graphics.Path
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.ui.graphics.lerp
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.runtime.mutableLongStateOf
import kotlinx.coroutines.delay
import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.pm.PackageManager
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import app.infiniflow.dictation.Dictation
import app.infiniflow.dictation.Settings
import app.infiniflow.dictation.asr.AsrRouter
import app.infiniflow.dictation.audio.Recorder
import app.infiniflow.dictation.models.ModelManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.abs
import kotlin.math.sin
import androidx.compose.foundation.shape.CutCornerShape
import androidx.compose.foundation.border
import androidx.compose.ui.geometry.Size

private enum class Mic { IDLE, LISTENING, WORKING }


/**
 * Dictation inside the app: a round mic in the middle of the bottom bar. A tap grows it into cancel,
 * sound lines and done. The text appears above it, ready to copy.
 */
@Composable
fun MicDock(modifier: Modifier = Modifier, onListening: (Boolean) -> Unit = {}) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val recorder = remember { Recorder() }
    var mode by remember { mutableStateOf(Mic.IDLE) }
    var text by remember { mutableStateOf("") }
    var error by remember { mutableStateOf("") }
    var failed by remember { mutableStateOf<FloatArray?>(null) }
    var failedClipId by remember { mutableStateOf<String?>(null) }

    DisposableEffect(Unit) { onDispose { recorder.stop() } }
    // Tell the bottom bar when the recorder is open, so the nav can make room for it.
    LaunchedEffect(mode) { onListening(mode == Mic.LISTENING) }

    fun listen() {
        text = ""
        error = ""
        failed = null
        if (recorder.start()) mode = Mic.LISTENING else error = "The microphone is busy."
    }

    val askMic = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) listen() else error = "Allow the microphone to dictate."
    }

    fun tapMic() {
        if (ctx.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) listen()
        else askMic.launch(Manifest.permission.RECORD_AUDIO)
    }

    fun transcribe(samples: FloatArray) {
        mode = Mic.WORKING
        error = ""
        scope.launch {
            val result = withContext(Dispatchers.IO) { runCatching { speechToText(ctx.applicationContext, samples) } }
            result.onSuccess {
                failed = null
                // The words are in now, so a clip kept for a retry is no longer needed.
                failedClipId?.let {
                    app.infiniflow.dictation.audio.AudioStore.inFlight.remove(it)
                    app.infiniflow.dictation.audio.AudioStore.remove(ctx.applicationContext, it)
                }
                failedClipId = null
                if (it.isBlank()) error = "Heard nothing." else text = it
            }.onFailure {
                failed = samples
                // A failed dictation is always kept until its text is in, whatever the audio setting is.
                failedClipId?.let {
                    app.infiniflow.dictation.audio.AudioStore.inFlight.remove(it)
                    app.infiniflow.dictation.audio.AudioStore.remove(ctx.applicationContext, it)
                }
                val clip = app.infiniflow.dictation.audio.AudioStore.save(ctx.applicationContext, samples, pending = true, claim = true)
                failedClipId = clip.id
                error = it.message ?: "Could not transcribe."
            }
            mode = Mic.IDLE
        }
    }

    fun done() {
        mode = Mic.WORKING
        scope.launch {
            val samples = withContext(Dispatchers.IO) { recorder.stop() }
            if (Recorder.heardSomething(samples)) transcribe(samples)
            else {
                error = "Heard nothing."
                mode = Mic.IDLE
            }
        }
    }

    fun cancel() {
        scope.launch(Dispatchers.IO) { recorder.stop() }
        mode = Mic.IDLE
    }

    if (LocalStyle.current == Style.CONTROL_ROOM) {
        ControlRoomMic(
            modifier = modifier,
            mode = mode,
            text = text,
            error = error,
            failed = failed,
            recorder = recorder,
            onTap = { tapMic() },
            onCancel = { cancel() },
            onDone = { done() },
            onRetry = { failed?.let { transcribe(it) } },
            onCopy = { copy(ctx, text) },
            onClose = { text = ""; error = ""; failed = null },
        )
        return
    }

    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        if (text.isNotEmpty() || error.isNotEmpty()) {
            val flat = LocalStyle.current == Style.BAUHAUS
            Surface(
                shape = if (flat) RectangleShape else RoundedCornerShape(24.dp),
                tonalElevation = if (flat) 0.dp else 6.dp,
                shadowElevation = if (flat) 0.dp else 8.dp,
                modifier = Modifier.padding(horizontal = 20.dp).fillMaxWidth().animateContentSize()
            ) {
                Column(Modifier.padding(horizontal = 18.dp, vertical = 12.dp)) {
                    Text(
                        text = text.ifEmpty { error },
                        color = if (text.isEmpty()) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.heightIn(max = 200.dp).verticalScroll(rememberScrollState())
                    )
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                        val retry = failed
                        if (retry != null) TextButton(onClick = { transcribe(retry) }) { Text("Retry") }
                        if (text.isNotEmpty()) TextButton(onClick = { copy(ctx, text) }) { Text("Copy") }
                        TextButton(onClick = { text = ""; error = ""; failed = null }) { Text("Close") }
                    }
                }
            }
            Spacer(Modifier.height(10.dp))
        }

        AnimatedContent(targetState = mode, label = "mic") { current ->
            when (current) {
                Mic.IDLE -> RoundControl(68, micBrush(), onClick = { tapMic() }) {
                    Icon(Icons.Rounded.Mic, contentDescription = "Dictate", tint = MaterialTheme.colorScheme.onPrimary, modifier = Modifier.size(30.dp))
                }
                Mic.LISTENING -> Row(verticalAlignment = Alignment.CenterVertically) {
                    RoundControl(52, Brush.linearGradient(listOf(MaterialTheme.colorScheme.surfaceContainerHigh, MaterialTheme.colorScheme.surfaceContainerHigh)), onClick = { cancel() }) {
                        Icon(Icons.Rounded.Close, contentDescription = "Cancel", tint = MaterialTheme.colorScheme.onSurface)
                    }
                    Spacer(Modifier.width(10.dp))
                    Box(
                        Modifier.width(140.dp).height(52.dp).brutal(fill = MaterialTheme.colorScheme.surfaceContainer, radius = 26.dp),
                        contentAlignment = Alignment.Center
                    ) { SoundLines(recorder) }
                    Spacer(Modifier.width(10.dp))
                    RoundControl(52, micBrush(), onClick = { done() }) {
                        Icon(Icons.Rounded.Check, contentDescription = "Done", tint = MaterialTheme.colorScheme.onPrimary)
                    }
                }
                Mic.WORKING -> RoundControl(68, micBrush(), onClick = {}) {
                    CircularProgressIndicator(color = MaterialTheme.colorScheme.onPrimary, strokeWidth = 3.dp, modifier = Modifier.size(28.dp))
                }
            }
        }
    }
}

@Composable
internal fun RoundControl(size: Int, brush: Brush, onClick: () -> Unit, content: @Composable () -> Unit) {
    val ink = MaterialTheme.colorScheme.onSurface
    val accent = MaterialTheme.colorScheme.primary
    if (LocalStyle.current == Style.BAUHAUS) {
        // Bauhaus: a flat circle in one colour, with no shadow and no outline.
        Box(
            Modifier.size(size.dp).background(brush, CircleShape).clickable(onClick = onClick),
            contentAlignment = Alignment.Center
        ) { content() }
        return
    }
    Box(
        Modifier.size(size.dp).drawBehind {
            val off = 4.dp.toPx()
            val bw = 2.dp.toPx()
            val r = this.size.minDimension / 2f
            val c = Offset(this.size.width / 2f, this.size.height / 2f)
            drawCircle(BrutalShadow, r, c + Offset(off, off))
            drawCircle(brush, r, c)
            drawCircle(ink, r - bw / 2f, c, style = Stroke(bw))
        }.clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) { content() }
}

@Composable
private fun ScrollingLine(recorder: Recorder) {
    val history = remember { FloatArray(72) }
    var frame by remember { mutableIntStateOf(0) }
    LaunchedEffect(Unit) {
        while (true) {
            withFrameNanos {
                System.arraycopy(history, 1, history, 0, history.size - 1)
                history[history.size - 1] = (recorder.level * 3f).coerceIn(0f, 1f)
                frame++
            }
        }
    }
    val ink = MaterialTheme.colorScheme.primary
    val rule = MaterialTheme.colorScheme.outlineVariant
    Canvas(Modifier.width(120.dp).height(30.dp)) {
        val mid = size.height / 2f
        drawLine(rule, Offset(0f, mid), Offset(size.width, mid), 1.dp.toPx())
        val step = size.width / (history.size - 1)
        val path = Path()
        for (i in history.indices) {
            val x = i * step
            val y = mid - history[i] * size.height * 0.45f
            if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        drawPath(path, ink, style = Stroke(width = 1.5.dp.toPx()))
        val last = history[history.size - 1]
        drawCircle(ink, 2.5.dp.toPx(), Offset(size.width, mid - last * size.height * 0.45f))
    }
}

/** Thin lines that move with the voice. */
@Composable
private fun SoundLines(recorder: Recorder) {
    var level by remember { mutableFloatStateOf(0f) }
    var time by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(Unit) {
        while (true) {
            withFrameNanos {
                level += (recorder.level - level) * 0.25f
                time = (it / 1_000_000_000.0 % 1000.0).toFloat()
            }
        }
    }
    val barInk = MaterialTheme.colorScheme.onSurface
    Canvas(Modifier.width(96.dp).height(30.dp)) {
        val count = 14
        val slot = size.width / count
        val loud = (level * 3f).coerceIn(0f, 1f)
        for (i in 0 until count) {
            val wave = abs(sin(time * (5f + i % 4) + i * 1.7f))
            val h = size.height * (0.14f + 0.86f * loud * (0.35f + 0.65f * wave))
            val x = slot * i + slot / 2f
            drawLine(barInk, Offset(x, (size.height - h) / 2f), Offset(x, (size.height + h) / 2f), slot * 0.42f, StrokeCap.Round)
        }
    }
}

/** The same steps FlowDot uses: cloud or offline speech, then cleanup. The offline pack covers a lost connection. */
private fun speechToText(ctx: Context, samples: FloatArray): String {
    // The router tries the cloud, then the on-device model if one is installed.
    val raw = AsrRouter.transcribe(ctx, samples, Settings.language)
    val kept = if (Settings.keepAudio && app.infiniflow.dictation.Features.enabled("saved_audio")) {
        app.infiniflow.dictation.audio.AudioStore.save(ctx, samples, pending = false)
    } else null
    return if (raw.isBlank()) "" else Dictation.finish(ctx, raw, samples, Dictation.styleFor(null), kept?.id).cleaned
}

private fun copy(ctx: Context, text: String) {
    val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
    cm.setPrimaryClip(ClipData.newPlainText("InfiniFlow", text))
    Toast.makeText(ctx, "Copied", Toast.LENGTH_SHORT).show()
}

/** The mic button follows the app's accent: the primary, lifting towards white at its edge. */
@Composable
internal fun micBrush(): Brush {
    val primary = MaterialTheme.colorScheme.primary
    if (LocalStyle.current == Style.BAUHAUS) return SolidColor(primary)
    return Brush.linearGradient(listOf(primary, lerp(primary, Color.White, 0.22f)))
}

/**
 * The Control Room mic: a square bracketed key in the corner, like the other commands. Recording opens a
 * bordered panel above it with the level meter, the time, and cancel or done. The result opens above it too.
 */
@Composable
private fun ControlRoomMic(
    modifier: Modifier,
    mode: Mic,
    text: String,
    error: String,
    failed: FloatArray?,
    recorder: Recorder,
    onTap: () -> Unit,
    onCancel: () -> Unit,
    onDone: () -> Unit,
    onRetry: () -> Unit,
    onCopy: () -> Unit,
    onClose: () -> Unit,
) {
    val accent = MaterialTheme.colorScheme.primary
    val ink = MaterialTheme.colorScheme.onSurface
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    val panel = MaterialTheme.colorScheme.surfaceContainer

    Column(modifier, horizontalAlignment = Alignment.End) {
        // The result: text to copy, or the reason nothing was heard.
        AnimatedVisibility(
            visible = text.isNotEmpty() || error.isNotEmpty(),
            enter = fadeIn(tween(200)) + expandVertically(tween(260)),
            exit = fadeOut(tween(150)) + shrinkVertically(tween(200)),
        ) {
            Column(
                Modifier.widthIn(max = 340.dp).padding(bottom = 10.dp)
                    .brutal(fill = panel, radius = 0.dp)
                    .padding(14.dp)
            ) {
                Text("[ OUTPUT ]", style = MaterialTheme.typography.labelMedium, color = muted)
                Spacer(Modifier.height(8.dp))
                Text(
                    text = text.ifEmpty { error },
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (text.isEmpty()) MaterialTheme.colorScheme.error else ink,
                    modifier = Modifier.heightIn(max = 180.dp).verticalScroll(rememberScrollState())
                )
                Spacer(Modifier.height(12.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    if (failed != null) CommandText("[ RETRY ]", accent, onRetry)
                    if (text.isNotEmpty()) CommandText("[ COPY ]", accent, onCopy)
                    CommandText("[ CLOSE ]", muted, onClose)
                }
            }
        }

        // The recorder: opens above the key while listening.
        AnimatedVisibility(
            visible = mode == Mic.LISTENING,
            enter = fadeIn(tween(180)) + expandVertically(tween(260), expandFrom = Alignment.Bottom),
            exit = fadeOut(tween(120)) + shrinkVertically(tween(200), shrinkTowards = Alignment.Bottom),
        ) {
            Column(
                Modifier.width(300.dp).padding(bottom = 10.dp)
                    .brutal(fill = panel, radius = 0.dp)
                    .padding(14.dp)
            ) {
                ListeningHeader(accent = accent, muted = muted)
                Spacer(Modifier.height(12.dp))
                LevelMeter(recorder = recorder, accent = accent, muted = muted)
                Spacer(Modifier.height(14.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    CommandText("[ X ] CANCEL", muted, onCancel)
                    CommandText("[ S ] DONE", accent, onDone)
                }
            }
        }

        // The key itself: solid accent, like the selected command in the reference.
        val label = when (mode) {
            Mic.IDLE -> "[ \u25CF DICTATE ]"
            Mic.LISTENING -> "[ \u25A0 STOP ]"
            Mic.WORKING -> "WORKING"
        }
        Row(
            Modifier.height(48.dp)
                .brutal(fill = accent, radius = 0.dp)
                .clickable(enabled = mode != Mic.WORKING) {
                    when (mode) {
                        Mic.IDLE -> onTap()
                        Mic.LISTENING -> onDone()
                        Mic.WORKING -> Unit
                    }
                }
                .padding(horizontal = 18.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (mode == Mic.WORKING) {
                CircularProgressIndicator(
                    color = MaterialTheme.colorScheme.onPrimary,
                    strokeWidth = 2.dp,
                    modifier = Modifier.size(14.dp)
                )
                Spacer(Modifier.width(8.dp))
            }
            Text(label, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onPrimary)
        }
    }
}

/** A bracketed command: a text button with a clear tap area. */
@Composable
private fun CommandText(label: String, color: Color, onClick: () -> Unit) {
    Text(
        label,
        style = MaterialTheme.typography.labelLarge,
        color = color,
        modifier = Modifier.clickable(onClick = onClick).padding(horizontal = 6.dp, vertical = 6.dp)
    )
}

/** The red-dot REC label and the elapsed time, in the reference's monitor style. */
@Composable
private fun ListeningHeader(accent: Color, muted: Color) {
    val started = remember { System.currentTimeMillis() }
    var now by remember { mutableLongStateOf(started) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(200)
            now = System.currentTimeMillis()
        }
    }
    val seconds = ((now - started) / 1000).toInt()
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text("\u25CF REC", style = MaterialTheme.typography.labelLarge, color = accent)
        Spacer(Modifier.weight(1f))
        Text(
            "%02d:%02d:%02d".format(seconds / 3600, (seconds / 60) % 60, seconds % 60),
            style = MaterialTheme.typography.labelLarge,
            color = muted
        )
    }
}

/** A row of square blocks that light up with the voice, like the INPUT LEVEL meter in the reference. */
@Composable
private fun LevelMeter(recorder: Recorder, accent: Color, muted: Color) {
    var level by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(Unit) {
        while (true) {
            withFrameNanos { level += (recorder.level - level) * 0.3f }
        }
    }
    val lit = (level * 3f).coerceIn(0f, 1f) * 24f
    Row(Modifier.fillMaxWidth().height(14.dp), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
        repeat(24) { i ->
            Box(
                Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .background(if (i < lit) accent else muted.copy(alpha = 0.25f))
            )
        }
    }
}
