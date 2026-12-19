package app.infiniflow.dictation.ui.compose

import android.content.Context
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import app.infiniflow.dictation.data.Db
import app.infiniflow.dictation.insights.ShareCard
import app.infiniflow.dictation.insights.Stats
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.coroutines.delay

/** A soft overshoot for the heatmap cells, so they pop in slightly. */
private val OvershootEasing = CubicBezierEasing(0.34f, 1.56f, 0.64f, 1f)

private fun fmtCount(n: Int): String = "%,d".format(n)

/** Insights: numbers that count up, breakdowns that fill, a 12-week heatmap, and a share card. Opened from the top bar. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun InsightsScreen(onBack: () -> Unit) {
    val ctx = LocalContext.current
    val s = remember { Stats.summarise(Db.get(ctx).allStats()) }
    var tab by rememberSaveable { mutableIntStateOf(0) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Insights") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                }
            )
        }
    ) { padding ->
        Column(
            Modifier
                .padding(padding)
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp)
        ) {
            Row(Modifier.padding(vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("Usage", "Share").forEachIndexed { i, label ->
                    FilterChip(selected = tab == i, onClick = { tab = i }, label = { Text(label) })
                }
            }
            if (tab == 0) UsagePanel(s) else SharePanel(ctx, s)
            Spacer(Modifier.height(24.dp))
        }
    }
}

@Composable
private fun SectionTitle(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(top = 20.dp, bottom = 8.dp)
    )
}

@Composable
private fun UsagePanel(s: Stats.Summary) {
    if (s.dictations == 0) {
        Text(
            "No numbers yet. Keep history on in Settings, then dictate.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 12.dp)
        )
    }
    Column(verticalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.padding(top = 12.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            CountTile(Modifier.weight(1f), 0, s.words.toDouble(), { fmtCount(it.toInt()) }, "Words dictated", "${s.dictations} dictations")
            CountTile(Modifier.weight(1f), 1, s.wpm, { "%.0f".format(it) }, "Words a minute", "Your speaking speed")
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            CountTile(Modifier.weight(1f), 2, s.minutesSaved, { "%.0f min".format(it) }, "Time saved", "Against typing at 45 wpm")
            CountTile(Modifier.weight(1f), 3, s.fixes.toDouble(), { fmtCount(it.toInt()) }, "Fixes by cleanup", "Fillers and repeats removed")
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            CountTile(Modifier.weight(1f), 4, s.currentStreak.toDouble(), { "${it.toInt()} days" }, "Current streak", "Longest: ${s.longestStreak} days")
            CountTile(Modifier.weight(1f), 5, s.words / 250.0, { "%.1f".format(it) }, "Pages written", "About 250 words a page")
        }
    }

    SectionTitle("Where your words went")
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            if (s.byStyle.isEmpty()) {
                Text("Nothing yet", style = MaterialTheme.typography.bodyMedium)
            } else {
                val total = s.byStyle.values.sum()
                s.byStyle.entries.sortedByDescending { it.value }.forEachIndexed { i, entry ->
                    BreakdownRow(
                        name = entry.key.replaceFirstChar { it.uppercase() },
                        n = entry.value,
                        total = total,
                        startDelay = i * 60L
                    )
                }
            }
        }
    }

    SectionTitle("Engine")
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            if (s.byEngine.isEmpty()) {
                Text("Nothing yet", style = MaterialTheme.typography.bodyMedium)
            } else {
                val total = s.byEngine.values.sum()
                s.byEngine.entries.forEachIndexed { i, entry ->
                    BreakdownRow(
                        name = if (entry.key == "offline") "On this phone" else "Groq cloud",
                        n = entry.value,
                        total = total,
                        startDelay = i * 60L
                    )
                }
            }
        }
    }

    SectionTitle("Last 12 weeks")
    Card(Modifier.fillMaxWidth()) {
        Box(Modifier.padding(16.dp)) { Heatmap(s.perDay) }
    }
    Text(
        "Numbers cover dictations made with history on. Time saved uses 45 words per minute as the typing speed.",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(top = 12.dp)
    )
}

/** A stat card. The number counts up from zero, and the card rises in with a short stagger by [index]. */
@Composable
private fun CountTile(
    modifier: Modifier,
    index: Int,
    target: Double,
    render: (Double) -> String,
    caption: String,
    sub: String
) {
    val count = remember { Animatable(0f) }
    val reveal = remember { Animatable(0f) }
    LaunchedEffect(target) {
        delay(index * 70L + 120L)
        count.animateTo(target.toFloat(), tween(900, easing = FastOutSlowInEasing))
    }
    LaunchedEffect(Unit) {
        delay(index * 70L)
        reveal.animateTo(1f, tween(380, easing = FastOutSlowInEasing))
    }
    Card(
        modifier = modifier.graphicsLayer {
            alpha = reveal.value
            translationY = (1f - reveal.value) * 12.dp.toPx()
        }
    ) {
        Column(Modifier.padding(16.dp)) {
            Text(render(count.value.toDouble()), style = MaterialTheme.typography.headlineSmall)
            Text(caption, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(top = 6.dp))
            Text(sub, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/** One breakdown line: a name, the share and word count, and a bar that fills to its share. */
@Composable
private fun BreakdownRow(name: String, n: Int, total: Int, startDelay: Long) {
    val pct = n * 100 / total.coerceAtLeast(1)
    val fill = remember { Animatable(0f) }
    LaunchedEffect(pct) {
        delay(startDelay + 100L)
        fill.animateTo(pct / 100f, tween(700, easing = FastOutSlowInEasing))
    }
    Column {
        Row(Modifier.fillMaxWidth()) {
            Text(name, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
            Text(
                "$pct%  \u00B7  ${fmtCount(n)} words",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        LinearProgressIndicator(
            progress = { fill.value.coerceIn(0f, 1f) },
            modifier = Modifier.fillMaxWidth().padding(top = 8.dp)
        )
    }
}

/** Twelve columns, one per week of seven days. Each column pops in from left to right. */
@Composable
private fun Heatmap(perDay: Map<LocalDate, Int>) {
    val today = LocalDate.now(ZoneId.systemDefault())
    val max = perDay.values.maxOrNull()?.coerceAtLeast(1) ?: 1
    val weeks = 12
    val accent = MaterialTheme.colorScheme.primary
    val empty = MaterialTheme.colorScheme.surfaceVariant
    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        for (week in 0 until weeks) {
            val reveal = remember { Animatable(0f) }
            LaunchedEffect(Unit) {
                delay(week * 45L)
                reveal.animateTo(1f, tween(320, easing = OvershootEasing))
            }
            Column(
                Modifier.graphicsLayer {
                    val r = reveal.value
                    alpha = r.coerceIn(0f, 1f)
                    scaleX = 0.4f + 0.6f * r
                    scaleY = 0.4f + 0.6f * r
                },
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                for (dow in 0 until 7) {
                    val i = week * 7 + dow
                    val day = today.minusDays((weeks * 7 - 1 - i).toLong())
                    val n = perDay[day] ?: 0
                    Box(
                        Modifier
                            .size(14.dp)
                            .clip(RoundedCornerShape(3.dp))
                            .background(heatColor(n, max, accent, empty))
                    )
                }
            }
        }
    }
}

private fun heatColor(n: Int, max: Int, accent: Color, empty: Color): Color = when {
    n == 0 -> empty
    n * 4 <= max -> accent.copy(alpha = 0.30f)
    n * 2 <= max -> accent.copy(alpha = 0.50f)
    n * 4 <= max * 3 -> accent.copy(alpha = 0.75f)
    else -> accent
}

@Composable
private fun SharePanel(ctx: Context, s: Stats.Summary) {
    val card = remember(s) { ShareCard.render(s).asImageBitmap() }
    Column(verticalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.padding(top = 12.dp)) {
        Card(Modifier.fillMaxWidth()) {
            Image(
                bitmap = card,
                contentDescription = "Your stats card",
                contentScale = ContentScale.FillWidth,
                modifier = Modifier.fillMaxWidth().padding(8.dp).clip(RoundedCornerShape(12.dp))
            )
        }
        Button(onClick = { shareCard(ctx, s) }) { Text("Share image") }
        Text(
            "The image shows your words, speed, time saved, fixes and streak. It is only sent if you choose a share target.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

/** Saves the stats card and opens the share sheet with it. */
internal fun shareCard(ctx: Context, s: Stats.Summary) {
    try {
        val file = ShareCard.save(ShareCard.render(s), java.io.File(ctx.cacheDir, "share"))
        val uri = androidx.core.content.FileProvider.getUriForFile(ctx, "${ctx.packageName}.fileprovider", file)
        val send = android.content.Intent(android.content.Intent.ACTION_SEND).apply {
            type = "image/png"
            putExtra(android.content.Intent.EXTRA_STREAM, uri)
            addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        ctx.startActivity(android.content.Intent.createChooser(send, "Share your stats"))
    } catch (e: Exception) {
        toastMsg(ctx, "Couldn't share the image")
    }
}
