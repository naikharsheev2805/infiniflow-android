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
import androidx.compose.ui.unit.sp
import androidx.compose.ui.Alignment
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.foundation.layout.width
import androidx.compose.material3.IconButton
import androidx.compose.material.icons.Icons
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
import androidx.compose.runtime.getValue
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

    Scaffold(
        topBar = { PageHeading("Home") }
    ) { padding ->
        LazyColumn(Modifier.padding(padding).fillMaxSize()) {
            item {
                StatGrid(
                    words = "%,d".format(stats.words),
                    minutesSaved = "%.0f min".format(stats.minutesSaved),
                    wpm = "%.0f".format(stats.wpm),
                    dictations = "%,d".format(dictationCount)
                )
            }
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
                        onOpen = { editing = h },
                        onCopy = {
                            val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
                            cm.setPrimaryClip(android.content.ClipData.newPlainText("InfiniFlow dictation", h.cleaned))
                            toastMsg(ctx, "Copied")
                        },
                        onDelete = {
                            db.deleteHistory(h.id)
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
                val pairs = Cleanup.wordSubstitutions(item.cleaned, edited)
                pairs.forEach { (from, to) -> db.addCorrection(from, to) }
                toastMsg(ctx, if (pairs.isEmpty()) "No word changes found" else "Learned ${pairs.size} correction(s)")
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

/** Four framed tiles with the headline numbers, in the ink-and-iron style. */
@Composable
private fun StatGrid(words: String, minutesSaved: String, wpm: String, dictations: String) {
    Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            StatTile(Modifier.weight(1f), words, "WORDS SPOKEN")
            StatTile(Modifier.weight(1f), minutesSaved, "TIME SAVED")
        }
        Spacer(Modifier.height(12.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            StatTile(Modifier.weight(1f), wpm, "WORDS / MIN")
            StatTile(Modifier.weight(1f), dictations, "DICTATIONS")
        }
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
private fun HistoryCard(item: HistoryItem, onOpen: () -> Unit, onCopy: () -> Unit, onDelete: () -> Unit, modifier: Modifier = Modifier) {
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
        Row(verticalAlignment = Alignment.CenterVertically) {
            BrutalButton("Copy", primary = true, onClick = onCopy, modifier = Modifier.weight(1f))
            Spacer(Modifier.width(10.dp))
            BrutalButton("Delete", primary = false, danger = true, onClick = onDelete, modifier = Modifier.weight(1f))
        }
    }
}

@Composable
private fun BrutalButton(label: String, primary: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier, danger: Boolean = false) {
    val fill = when {
        primary -> MaterialTheme.colorScheme.primary
        danger -> Color(0xFFF2C9B5)
        else -> MaterialTheme.colorScheme.surfaceContainerHigh
    }
    val text = when {
        primary -> MaterialTheme.colorScheme.onPrimary
        danger -> Color(0xFFB3261E)
        else -> MaterialTheme.colorScheme.onSurface
    }
    Box(
        modifier
            .brutal(fill = fill, radius = 8.dp, offset = 3.dp)
            .clickable(onClick = onClick)
            .padding(vertical = 10.dp, horizontal = 14.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(label, color = text, fontWeight = FontWeight.Bold)
    }
}
