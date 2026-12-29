package app.infiniflow.dictation.ui.compose

import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.ui.graphics.graphicsLayer
import kotlin.coroutines.cancellation.CancellationException
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CutCornerShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.ui.window.Dialog
import androidx.compose.material3.Button
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import app.infiniflow.dictation.updates.Download
import app.infiniflow.dictation.updates.Release
import app.infiniflow.dictation.updates.Updates
import kotlinx.coroutines.delay

/** A small channel tag: LATEST, PRE-RELEASE, ALPHA or BETA. */
@Composable
fun ChannelTag(r: Release) {
    val style = LocalStyle.current
    val shape = when (style) {
        else -> RoundedCornerShape(50)
    }
    val tint = if (r.channel == "LATEST") MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.tertiary
    Box(
        Modifier.clip(shape).background(tint).padding(horizontal = 8.dp, vertical = 2.dp)
    ) {
        Text(r.channel, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onPrimary)
    }
}

/**
 * The update pill: a rounded tag inside a rounded frame, under the page header. It shows only when a newer
 * build is on offer, or a download is in progress. Tapping it opens the update page.
 */
@Composable
fun UpdatePill() {
    val r = Updates.available ?: return
    val style = LocalStyle.current
    val outer = when (style) {
        else -> RoundedCornerShape(50)
    }
    val inner = when (style) {
        else -> RoundedCornerShape(50)
    }
    Row(
        Modifier.padding(start = 16.dp, end = 16.dp, bottom = 8.dp)
            .clip(outer)
            .background(MaterialTheme.colorScheme.surfaceContainer)
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, outer)
            .clickable { Updates.pageOpen = true }
            .padding(4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            Modifier.clip(inner).background(MaterialTheme.colorScheme.primary).padding(horizontal = 12.dp, vertical = 5.dp)
        ) {
            Text(
                "Update available · ${r.version}",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onPrimary
            )
        }
        Spacer(Modifier.width(8.dp))
        ChannelTag(r)
    }
}

/** Download progress, polled while the page is open. The bar eases towards each new value. */
@Composable
private fun DownloadPanel() {
    // Reading the revision makes this panel redraw whenever the download state changes (pause, resume, cancel).
    @Suppress("UNUSED_VARIABLE") val revision = Download.revision
    val live by produceState(initialValue = Download.fraction(), Unit) {
        while (true) {
            value = Download.fraction()
            delay(250)
        }
    }
    val smooth by animateFloatAsState(
        targetValue = live.coerceIn(0f, 1f),
        animationSpec = tween(durationMillis = 400),
        label = "download"
    )
    val (have, total) = Download.bytes()
    val active = Download.version() != null
    Column(Modifier.fillMaxWidth().padding(top = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (active) {
            LinearProgressIndicator(progress = { smooth }, modifier = Modifier.fillMaxWidth())
            Text(
                "${(smooth * 100).toInt()}%  ·  ${mb(have)} of ${mb(total)}" + if (Download.paused()) "  ·  paused" else "",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (Download.paused()) {
                    Button(onClick = { Download.resume() }) { Text("Resume") }
                } else {
                    OutlinedButton(onClick = { Download.pause() }) { Text("Pause") }
                }
                OutlinedButton(onClick = { Download.cancel() }) { Text("Cancel") }
            }
        }
    }
}

private fun mb(bytes: Long): String = if (bytes <= 0L) "0 MB" else "%.1f MB".format(bytes / 1_000_000.0)

/** The full update page. It opens over the app, uses the current UI style, and shows what changed. */
@Composable
fun UpdatePageScreen() {
    val ctx = LocalContext.current
    // Reading the revision makes the page redraw when a download button is pressed or the download moves on.
    @Suppress("UNUSED_VARIABLE") val downloadRevision = Download.revision
    // Predictive back: the page shrinks and fades as the gesture goes on. Letting go past the halfway point closes it;
    // dragging back to the edge reverses it and the page stays.
    val peek = remember { Animatable(0f) }
    PredictiveBackHandler(enabled = Updates.pageOpen) { progress ->
        try {
            progress.collect { event -> peek.snapTo(event.progress) }
            Updates.pageOpen = false
            peek.snapTo(0f)
        } catch (e: CancellationException) {
            peek.animateTo(0f)
            throw e
        }
    }
    val r = Updates.available
    Column(
        Modifier.fillMaxSize()
            .graphicsLayer {
                val s = 1f - 0.08f * peek.value
                scaleX = s
                scaleY = s
                alpha = 1f - 0.35f * peek.value
            }
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 8.dp)
    ) {
        TextButton(onClick = { Updates.pageOpen = false }) { Text("Back") }
        Text("Update", style = MaterialTheme.typography.displaySmall, color = MaterialTheme.colorScheme.onBackground)
        Spacer(Modifier.height(16.dp))
        if (r == null) {
            Text(
                "You are on the latest version (${Updates.installedVersion}).",
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onBackground
            )
        } else {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    "Version ${r.version}",
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onBackground
                )
                ChannelTag(r)
            }
            Text(
                "You have ${Updates.installedVersion}.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(16.dp))
            Column(
                Modifier.fillMaxWidth()
                    .brutal(fill = MaterialTheme.colorScheme.surfaceContainer, radius = 14.dp)
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text("What's new", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
                if (r.notes.isEmpty()) {
                    Text("Improvements and fixes.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                r.notes.forEach { note ->
                    Text("•  $note", color = MaterialTheme.colorScheme.onSurface)
                }
            }
            Spacer(Modifier.height(20.dp))
            if (Updates.readyVersion == r.version) {
                Button(onClick = { Download.installNow() }, modifier = Modifier.fillMaxWidth()) {
                    Text("Install now")
                }
                Text(
                    "Downloaded. It installs only when you choose.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 6.dp)
                )
            } else if (Download.version() != r.version) {
                Button(onClick = { Updates.install(ctx, r) }, modifier = Modifier.fillMaxWidth()) {
                    Text("Download")
                }
            }
        }
        // A saved download shows here, even when it is not the build on offer, so it can always be cancelled.
        DownloadPanel()
        val msg = Updates.statusText()
        if (msg.isNotEmpty()) {
            Text(
                msg,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 12.dp)
            )
        }
        Spacer(Modifier.height(24.dp))
        TextButton(onClick = { Updates.pageOpen = false }) { Text("Not now") }
    }
}

/** What changed after an update. Shown once per version, in the current UI style. */
@Composable
fun WhatsNewDialog() {
    val r = Updates.whatsNew ?: return
    val style = LocalStyle.current
    val scheme = MaterialTheme.colorScheme
    val shape = when (style) {
        else -> RoundedCornerShape(24.dp)
    }
    Dialog(onDismissRequest = { Updates.dismissWhatsNew() }) {
        Column(
            Modifier.fillMaxWidth()
                .brutal(fill = scheme.surfaceContainerHigh, radius = 18.dp)
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    "UPDATED",
                    style = MaterialTheme.typography.labelSmall,
                    color = scheme.onSurfaceVariant
                )
                ChannelTag(r)
            }
            Text(
                r.version,
                style = MaterialTheme.typography.displaySmall,
                color = scheme.onSurface
            )
            HorizontalDivider(color = scheme.outlineVariant)
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (r.notes.isEmpty()) {
                    Text("Improvements and fixes.", style = MaterialTheme.typography.bodyMedium, color = scheme.onSurfaceVariant)
                }
                r.notes.forEachIndexed { i, note ->
                    Row(verticalAlignment = Alignment.Top) {
                        Text(
                            "%02d".format(i + 1),
                            style = MaterialTheme.typography.labelMedium,
                            color = scheme.primary,
                            modifier = Modifier.width(34.dp)
                        )
                        Text(note, style = MaterialTheme.typography.bodyMedium, color = scheme.onSurface)
                    }
                }
            }
            Button(
                onClick = { Updates.dismissWhatsNew() },
                modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                shape = shape
            ) { Text("Continue") }
        }
    }
}

/**
 * Shown when a build has finished downloading. Nothing installs unless the user taps Install now.
 * Later closes it, and it comes back the next time the app opens.
 */
@Composable
fun UpdateReadyDialog() {
    val v = Updates.readyVersion
    if (v.isEmpty() || Updates.readyDismissed || Updates.available?.version != v) return
    val scheme = MaterialTheme.colorScheme
    Dialog(onDismissRequest = { Updates.readyDismissed = true }) {
        Column(
            Modifier.fillMaxWidth()
                .brutal(fill = scheme.surfaceContainerHigh, radius = 18.dp)
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text("UPDATE READY", style = MaterialTheme.typography.labelSmall, color = scheme.onSurfaceVariant)
            Text(v, style = MaterialTheme.typography.displaySmall, color = scheme.onSurface)
            Text(
                "It is downloaded. Install it now, or later from the update page.",
                style = MaterialTheme.typography.bodyMedium,
                color = scheme.onSurfaceVariant
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                OutlinedButton(onClick = { Updates.readyDismissed = true }, modifier = Modifier.weight(1f)) { Text("Later") }
                Button(onClick = {
                    // Either choice closes the prompt. Install now hands the build to the system installer.
                    Updates.readyDismissed = true
                    Download.installNow()
                }, modifier = Modifier.weight(1f)) { Text("Install now") }
            }
        }
    }
}
