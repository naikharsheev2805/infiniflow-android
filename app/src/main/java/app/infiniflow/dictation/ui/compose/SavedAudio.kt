package app.infiniflow.dictation.ui.compose

import android.content.Context
import android.media.MediaPlayer
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import app.infiniflow.dictation.audio.AudioStore
import app.infiniflow.dictation.Settings
import kotlinx.coroutines.delay
import java.util.Locale

/** A compact player for one saved clip: play or pause, a thin progress bar, and the time. */
@Composable
fun ClipPlayer(ctx: Context, clip: AudioStore.Clip) {
    val player = remember(clip.id) { MediaPlayer() }
    var playing by remember(clip.id) { mutableStateOf(false) }
    var fraction by remember(clip.id) { mutableFloatStateOf(0f) }
    var prepared by remember(clip.id) { mutableStateOf(false) }

    DisposableEffect(clip.id) {
        runCatching {
            player.setDataSource(AudioStore.file(ctx, clip.id).absolutePath)
            player.setOnPreparedListener { prepared = true }
            player.setOnCompletionListener { playing = false; fraction = 0f; it.seekTo(0) }
            player.prepareAsync()
        }
        onDispose { runCatching { player.release() } }
    }

    LaunchedEffect(playing) {
        while (playing) {
            val total = runCatching { player.duration }.getOrDefault(0)
            if (total > 0) fraction = runCatching { player.currentPosition }.getOrDefault(0) / total.toFloat()
            delay(150)
        }
    }

    Row(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp)
            .background(MaterialTheme.colorScheme.surfaceContainer, RoundedCornerShape(10.dp))
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            Modifier.size(32.dp).clickable(enabled = prepared) {
                if (playing) { player.pause(); playing = false }
                else { player.start(); playing = true }
            }.background(MaterialTheme.colorScheme.primary, RoundedCornerShape(16.dp)),
            contentAlignment = Alignment.Center
        ) {
            Text(if (playing) "II" else "▶", color = MaterialTheme.colorScheme.onPrimary, style = MaterialTheme.typography.labelMedium)
        }
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            LinearProgressIndicator(progress = { fraction }, modifier = Modifier.fillMaxWidth())
            Text(
                "${clock(clip.seconds * fraction)} / ${clock(clip.seconds)}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

private fun clock(seconds: Double): String {
    val s = seconds.toInt().coerceAtLeast(0)
    return String.format(Locale.US, "%02d:%02d", s / 60, s % 60)
}

/**
 * Saved audio for the Home list. Shown only when "Save audio" is on. A clip that is still waiting for the
 * connection shows as waiting, and has no player until its text is in.
 */
fun LazyListScope.savedAudioItems(ctx: Context, clips: List<AudioStore.Clip>) {
    if (!app.infiniflow.dictation.Features.enabled("saved_audio")) return
    val waiting = clips.filter { it.pending }
    val kept = clips.filter { !it.pending }
    if (waiting.isEmpty() && (!Settings.keepAudio || kept.isEmpty())) return
    item {
        Text(
            "SAVED AUDIO",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(start = 16.dp, top = 12.dp, bottom = 4.dp)
        )
    }
    // Dictations whose text is not in yet: play the audio, retry, or delete it.
    items(waiting, key = { "waiting-${it.id}" }) { clip -> WaitingClipRow(ctx, clip) }
    if (Settings.keepAudio) {
        items(kept, key = { it.id }) { clip -> ClipWithDelete(ctx, clip) }
    }
}

/** A saved clip with its player and a Delete button. Used on Home, and under each linked dictation. */
@Composable
fun ClipWithDelete(ctx: Context, clip: AudioStore.Clip) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp)) {
        ClipPlayer(ctx, clip)
        Row(verticalAlignment = Alignment.CenterVertically) {
            androidx.compose.material3.TextButton(onClick = {
                AudioStore.remove(ctx, clip.id)
                app.infiniflow.dictation.data.HistoryBus.changed()
                android.widget.Toast.makeText(ctx, "Audio deleted", android.widget.Toast.LENGTH_SHORT).show()
            }) { Text("Delete audio") }
        }
    }
}

@Composable
private fun WaitingClipRow(ctx: Context, clip: AudioStore.Clip) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp)) {
        ClipPlayer(ctx, clip)
        Text(
            "Not transcribed yet. Retry now, or delete the audio.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 4.dp)
        )
        Row(verticalAlignment = Alignment.CenterVertically) {
            androidx.compose.material3.TextButton(onClick = {
                app.infiniflow.dictation.audio.PendingAudio.drain(ctx)
                android.widget.Toast.makeText(ctx, "Retrying", android.widget.Toast.LENGTH_SHORT).show()
            }) { Text("Retry") }
            androidx.compose.material3.TextButton(onClick = {
                AudioStore.remove(ctx, clip.id)
                app.infiniflow.dictation.data.HistoryBus.changed()
            }) { Text("Delete") }
        }
    }
}
