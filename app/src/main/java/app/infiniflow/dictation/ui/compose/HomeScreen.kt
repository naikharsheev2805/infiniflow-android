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
    var history by remember { mutableStateOf(db.history(60)) }
    var editing by remember { mutableStateOf<HistoryItem?>(null) }

    Scaffold(
        topBar = { PageHeading("Home") }
    ) { padding ->
        LazyColumn(Modifier.padding(padding).fillMaxSize()) {
            item {
                HeroCard(
                    wpm = "%.0f".format(stats.wpm),
                    minutesSaved = "%.0f min".format(stats.minutesSaved),
                    words = "%,d".format(stats.words)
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
                    ListItem(
                        headlineContent = {
                            Text(h.cleaned.ifBlank { "(empty)" }, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        },
                        supportingContent = { Text(timeOf(h.time)) },
                        trailingContent = {
                            Row {
                                IconButton(onClick = {
                                    val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
                                    cm.setPrimaryClip(android.content.ClipData.newPlainText("InfiniFlow dictation", h.cleaned))
                                    toastMsg(ctx, "Copied")
                                }) { Icon(Icons.Filled.ContentCopy, contentDescription = "Copy dictation") }
                                IconButton(onClick = {
                                    db.deleteHistory(h.id)
                                    history = db.history(60)
                                    toastMsg(ctx, "Deleted")
                                }) { Icon(Icons.Filled.Delete, contentDescription = "Delete dictation") }
                            }
                        },
                        modifier = Modifier.animateItem().clickable { editing = h }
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
