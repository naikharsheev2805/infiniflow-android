package app.infiniflow.dictation.ui.compose

import androidx.activity.compose.BackHandler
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CutCornerShape
import androidx.compose.foundation.shape.RectangleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import app.infiniflow.dictation.updates.Updates

/**
 * The update pill: a rounded tag inside a rounded frame, under the page header. It shows only when a newer
 * build is on offer. Tapping it opens the update page. Each style gives it its own corners.
 */
@Composable
fun UpdatePill() {
    val r = Updates.available ?: return
    val style = LocalStyle.current
    val outer = when (style) {
        Style.EDITORIAL -> RectangleShape
        Style.HOLO -> CutCornerShape(14.dp)
        else -> RoundedCornerShape(50)
    }
    val inner = when (style) {
        Style.EDITORIAL -> RectangleShape
        Style.HOLO -> CutCornerShape(8.dp)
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
    }
}

/** The full update page. It opens over the app, uses the current UI style, and shows what changed. */
@Composable
fun UpdatePageScreen() {
    BackHandler { Updates.pageOpen = false }
    val ctx = LocalContext.current
    val r = Updates.available
    Column(
        Modifier.fillMaxSize()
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
            Text(
                "Version ${r.version} is ready",
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onBackground
            )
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
            Button(
                onClick = { Updates.install(ctx, r) },
                enabled = !Updates.busy,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(if (Updates.busy) "Working…" else "Download and install")
            }
            if (Updates.progress in 0f..1f) {
                val p = Updates.progress
                LinearProgressIndicator(progress = { p }, modifier = Modifier.fillMaxWidth().padding(top = 12.dp))
            }
        }
        if (Updates.status.isNotEmpty()) {
            Text(
                Updates.status,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 12.dp)
            )
        }
        Spacer(Modifier.height(24.dp))
        TextButton(onClick = { Updates.pageOpen = false }) { Text("Not now") }
    }
}

/** Lists what changed after an update. Shown once per version. */
@Composable
fun WhatsNewDialog() {
    val r = Updates.whatsNew ?: return
    AlertDialog(
        onDismissRequest = { Updates.dismissWhatsNew() },
        title = { Text("What's new in ${r.version}") },
        text = {
            Column {
                if (r.notes.isEmpty()) Text("Improvements and fixes.")
                r.notes.forEach { note ->
                    Text("•  $note", modifier = Modifier.padding(vertical = 3.dp))
                }
            }
        },
        confirmButton = { TextButton(onClick = { Updates.dismissWhatsNew() }) { Text("Got it") } }
    )
}
