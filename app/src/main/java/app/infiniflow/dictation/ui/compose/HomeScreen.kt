package app.infiniflow.dictation.ui.compose

import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.draw.shadow
import androidx.compose.foundation.background
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.draw.drawBehind
import androidx.compose.foundation.layout.Box
import androidx.compose.material3.CardDefaults
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.BorderStroke
import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.layout.size
import androidx.compose.ui.unit.sp
import androidx.compose.ui.Alignment
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.foundation.layout.width
import androidx.compose.material3.IconButton
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BarChart
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.LargeTopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.infiniflow.dictation.data.Db
import app.infiniflow.dictation.data.HistoryItem
import app.infiniflow.dictation.insights.Stats
import app.infiniflow.dictation.text.Cleanup
import java.text.SimpleDateFormat
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.Date
import java.util.Locale

/** Home: today's numbers at a glance, then every dictation grouped by day. Tap one to correct it. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(onInsights: () -> Unit, onSettings: () -> Unit) {
    val ctx = LocalContext.current
    val db = remember { Db.get(ctx) }
    val stats = remember { Stats.summarise(db.allStats()) }
    val dictationCount = remember { db.allStats().size }
    var history by remember { mutableStateOf(db.history(60)) }
    var editing by remember { mutableStateOf<HistoryItem?>(null) }
    var clips by remember { mutableStateOf(app.infiniflow.dictation.audio.AudioStore.all(ctx)) }
    val historyVersion by app.infiniflow.dictation.data.HistoryBus.version.collectAsState()
    // Redraw when an admin preview or approval changes, so the gated items show or hide at once.
    val featuresVersion by app.infiniflow.dictation.Features.changed.collectAsState()
    LaunchedEffect(historyVersion) {
        history = db.history(60)
        clips = app.infiniflow.dictation.audio.AudioStore.all(ctx)
    }

    Scaffold(
        topBar = { PageHeading("Home") }
    ) { padding ->
        // Clips that were saved before a dictation was linked to its clip: pair each with the nearest dictation saved within a minute.
        val placed = remember(history, clips) {
            val free = clips.filter { c -> history.none { it.clip == c.id } }.toMutableList()
            val map = HashMap<Long, app.infiniflow.dictation.audio.AudioStore.Clip>()
            history.filter { it.clip == null }.forEach { h ->
                val best = free.minByOrNull { kotlin.math.abs(it.createdMs - h.time) }
                if (best != null && kotlin.math.abs(best.createdMs - h.time) <= 60_000L) {
                    map[h.id] = best
                    free.remove(best)
                }
            }
            map to free.toList()
        }
        LazyColumn(Modifier.padding(padding).fillMaxSize()) {
            item {
                StatGrid(
                    today = "%,d".format(stats.perDay[LocalDate.now(ZoneId.systemDefault())] ?: 0),
                    allTime = "%,d".format(stats.words)
                )
            }
            savedAudioItems(ctx, placed.second)
            if (history.isEmpty()) {
                item {
                    ListItem(
                        headlineContent = { Text("No dictations yet") },
                        supportingContent = { Text("Your dictations appear here, newest first. Keep history is on in Settings.") }
                    )
                }
            }
            val byDay = history.groupBy { dayOf(it.time) }
            byDay.forEach { (day, list) ->
                item(key = "day-$day") {
                    Text(
                        dayLabel(day),
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(start = 16.dp, top = 16.dp, bottom = 4.dp)
                    )
                }
                items(list, key = { it.id }) { h ->
                    HistoryCard(
                        item = h,
                        clip = if (featuresVersion >= 0) (clips.firstOrNull { it.id == h.clip } ?: placed.first[h.id]) else null,
                        onOpen = { editing = h },
                        onCopy = {
                            val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
                            cm.setPrimaryClip(android.content.ClipData.newPlainText("InfiniFlow dictation", h.cleaned))
                            toastMsg(ctx, "Copied")
                        },
                        onDelete = {
                            db.deleteHistory(h.id)
                            h.clip?.let { app.infiniflow.dictation.audio.AudioStore.remove(ctx, it) }
                            history = db.history(60)
                            toastMsg(ctx, "Deleted")
                        },
                        modifier = Modifier.animateItem()
                    )
                }
            }
        }
    }

    editing?.let { item ->
        CorrectDialog(
            cleaned = item.cleaned,
            onDismiss = { editing = null },
            onSave = { edited ->
                val text = edited.trim()
                val pairs = Cleanup.wordSubstitutions(item.cleaned, text)
                if (text.isNotEmpty() && text != item.cleaned.trim()) db.updateCleaned(item.id, text)
                pairs.forEach { (from, to) -> db.addCorrection(from, to) }
                toastMsg(ctx, when {
                    text == item.cleaned.trim() -> "No changes to save"
                    pairs.isEmpty() -> "Saved"
                    else -> "Saved. Learned ${pairs.size} correction(s)"
                })
                editing = null
                history = db.history(60)
            }
        )
    }
}

@Composable
private fun StatCard(modifier: Modifier, value: String, label: String) {
    val accent = MaterialTheme.colorScheme.primary
    Card(
        modifier = modifier,
        shape = RoundedCornerShape(24.dp),
        border = BorderStroke(1.dp, accent.copy(alpha = 0.35f)),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh)
    ) {
        // A soft glow from the top corner, in the accent colour.
        Box(
            Modifier
                .fillMaxWidth()
        ) {
            Column(Modifier.padding(14.dp)) {
                Text(value, style = MaterialTheme.typography.titleLarge, color = accent)
                Text(label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

@Composable
private fun CorrectDialog(cleaned: String, onDismiss: () -> Unit, onSave: (String) -> Unit) {
    var text by remember { mutableStateOf(cleaned) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Correct this") },
        text = {
            Column {
                Text("Fix the words that were wrong. Changed words are learned.", style = MaterialTheme.typography.bodyMedium)
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it },
                    minLines = 3,
                    modifier = Modifier.fillMaxWidth().padding(top = 12.dp)
                )
            }
        },
        confirmButton = { TextButton(onClick = { onSave(text) }) { Text("Save") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

private fun dayOf(ms: Long): LocalDate = Instant.ofEpochMilli(ms).atZone(ZoneId.systemDefault()).toLocalDate()

private fun dayLabel(day: LocalDate): String {
    val today = LocalDate.now(ZoneId.systemDefault())
    return when (day) {
        today -> "Today"
        today.minusDays(1) -> "Yesterday"
        else -> day.format(java.time.format.DateTimeFormatter.ofPattern("EEEE d MMMM", Locale.getDefault()))
    }
}

private fun timeOf(ms: Long): String = SimpleDateFormat("h:mm a", Locale.getDefault()).format(Date(ms))

/** A short message at the bottom of the screen. */
internal fun toastMsg(ctx: Context, msg: String) {
    Toast.makeText(ctx, msg, Toast.LENGTH_SHORT).show()
}

/** The headline numbers: words a minute is the big one, with time saved and total words beneath it. */
@Composable
private fun HeroCard(wpm: String, minutesSaved: String, words: String) {
    val accent = MaterialTheme.colorScheme.primary
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp)
            // A large soft accent shadow, like the reference page's lifted cards.
            .shadow(elevation = 24.dp, shape = RoundedCornerShape(28.dp), ambientColor = accent, spotColor = accent),
        shape = RoundedCornerShape(28.dp),
        border = BorderStroke(1.dp, accent.copy(alpha = 0.35f)),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh)
    ) {
        Box(
            Modifier
                .fillMaxWidth()
        ) {
            Column(Modifier.padding(20.dp)) {
                // A thin accent stripe across the top, as on the reference page's sheets.
                Box(Modifier.fillMaxWidth().height(4.dp).background(accent, RoundedCornerShape(2.dp)))
                Spacer(Modifier.height(14.dp))
                // The total word count is the hero number, as on the reference page.
                Text(words, style = MaterialTheme.typography.displayLarge.copy(fontFamily = FontFamily.Serif), color = accent, modifier = Modifier.fillMaxWidth(), textAlign = TextAlign.Center)
                Text("words spoken so far", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.fillMaxWidth(), textAlign = TextAlign.Center)
                Spacer(Modifier.height(16.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    StatCard(Modifier.weight(1f), minutesSaved, "time saved")
                    StatCard(Modifier.weight(1f), wpm, "words a minute")
                }
            }
        }
    }
}

/** Two framed tiles: the words dictated today, and the words dictated in total. */
@Composable
private fun StatGrid(today: String, allTime: String) {
    Row(Modifier.padding(horizontal = 16.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        StatTile(Modifier.weight(1f), today, "WORDS TODAY")
        StatTile(Modifier.weight(1f), allTime, "ALL TIME")
    }
}

@Composable
private fun StatTile(modifier: Modifier, value: String, label: String) {
    Column(
        modifier
            .brutal(fill = MaterialTheme.colorScheme.surfaceContainerHigh, radius = 10.dp, offset = 4.dp)
            .padding(14.dp)
    ) {
        Text(value, style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Black), color = MaterialTheme.colorScheme.onSurface)
        Spacer(Modifier.height(6.dp))
        Text(label, fontFamily = FontFamily.Monospace, fontSize = 10.sp, letterSpacing = 1.5.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** One dictation: a framed card with its time, its text, and Copy and Delete buttons. */
@Composable
private fun HistoryCard(item: HistoryItem, clip: app.infiniflow.dictation.audio.AudioStore.Clip?, onOpen: () -> Unit, onCopy: () -> Unit, onDelete: () -> Unit, modifier: Modifier = Modifier) {
    val ctx = LocalContext.current
    val showClip = clip != null && app.infiniflow.dictation.Features.enabled("saved_audio")
    if (LocalStyle.current == Style.CONTROL_ROOM) {
        Column(modifier.fillMaxWidth().clickable(onClick = onOpen).padding(horizontal = 16.dp, vertical = 8.dp)) {
            Text("${timeOf(item.time)} >", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(
                item.cleaned.ifBlank { "(empty)" },
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis
            )
            if (showClip) ClipWithDelete(ctx, clip!!)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Spacer(Modifier.weight(1f))
                HistoryActions(item.cleaned)
                SmallIconButton(Icons.Filled.ContentCopy, "Copy dictation", onClick = onCopy)
                SmallIconButton(Icons.Filled.Delete, "Delete dictation", onClick = onDelete, danger = true)
            }
            Box(Modifier.fillMaxWidth().padding(top = 6.dp).height(1.dp).background(MaterialTheme.colorScheme.outlineVariant))
        }
        return
    }
    Column(
        modifier
            .padding(horizontal = 16.dp, vertical = 6.dp)
            .fillMaxWidth()
            .brutal(fill = MaterialTheme.colorScheme.surfaceContainer, radius = 10.dp, offset = 4.dp)
            .clickable(onClick = onOpen)
            .padding(14.dp)
    ) {
        Text(timeOf(item.time), fontFamily = FontFamily.Monospace, fontSize = 11.sp, letterSpacing = 1.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(8.dp))
        Text(
            item.cleaned.ifBlank { "(empty)" },
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 3,
            overflow = TextOverflow.Ellipsis
        )
        Spacer(Modifier.height(12.dp))
        if (showClip) {
            ClipWithDelete(ctx, clip!!)
            Spacer(Modifier.height(8.dp))
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Spacer(Modifier.weight(1f))
            HistoryActions(item.cleaned)
            Spacer(Modifier.width(8.dp))
            SmallIconButton(Icons.Filled.ContentCopy, "Copy dictation", onClick = onCopy)
            Spacer(Modifier.width(8.dp))
            SmallIconButton(Icons.Filled.Delete, "Delete dictation", onClick = onDelete, danger = true)
        }
    }
}

/** A small framed icon button: copy or delete. */
@Composable
private fun SmallIconButton(icon: androidx.compose.ui.graphics.vector.ImageVector, description: String, onClick: () -> Unit, danger: Boolean = false) {
    if (LocalStyle.current == Style.CONTROL_ROOM) {
        val tint = if (danger) LocalSemantic.current.danger else MaterialTheme.colorScheme.onSurfaceVariant
        Text(
            if (danger) "[del]" else "[copy]",
            style = MaterialTheme.typography.labelLarge,
            color = tint,
            modifier = Modifier.clickable(onClick = onClick).padding(horizontal = 6.dp, vertical = 6.dp)
        )
        return
    }
    val sem = LocalSemantic.current
    val fill = if (danger) sem.dangerFill else MaterialTheme.colorScheme.surfaceContainerHigh
    val tint = if (danger) sem.danger else MaterialTheme.colorScheme.onSurface
    Box(
        Modifier
            .size(36.dp)
            .brutal(fill = fill, radius = 8.dp, offset = 3.dp)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(icon, contentDescription = description, tint = tint, modifier = Modifier.size(18.dp))
    }
}
