package app.infiniflow.dictation.ui.compose

import androidx.compose.ui.graphics.lerp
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
                if (it.isBlank()) error = "Heard nothing." else text = it
            }.onFailure {
                failed = samples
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

    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        if (text.isNotEmpty() || error.isNotEmpty()) {
            Surface(
                shape = RoundedCornerShape(24.dp),
                tonalElevation = 6.dp,
                shadowElevation = 8.dp,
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
private fun RoundControl(size: Int, brush: Brush, onClick: () -> Unit, content: @Composable () -> Unit) {
    val ink = MaterialTheme.colorScheme.onSurface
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
    val raw = try {
        AsrRouter.transcribe(ctx, samples, Settings.language)
    } catch (e: Exception) {
        if (!ModelManager.isInstalled(ctx, Settings.pack)) throw e
        AsrRouter.transcribeOffline(ctx, samples, Settings.language)
    }
    return if (raw.isBlank()) "" else Dictation.finish(ctx, raw, samples, Dictation.styleFor(null)).cleaned
}

private fun copy(ctx: Context, text: String) {
    val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
    cm.setPrimaryClip(ClipData.newPlainText("InfiniFlow", text))
    Toast.makeText(ctx, "Copied", Toast.LENGTH_SHORT).show()
}

/** The mic button follows the app's accent: the primary, lifting towards white at its edge. */
@Composable
private fun micBrush(): Brush {
    val primary = MaterialTheme.colorScheme.primary
    return Brush.linearGradient(listOf(primary, lerp(primary, Color.White, 0.22f)))
}
