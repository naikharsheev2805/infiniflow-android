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
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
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

/** Insights: numbers that count up, breakdown bars that grow, a 12-week heatmap, and a share card. Opened from Home. */
@Composable
fun InsightsScreen(onBack: () -> Unit) {
    val ctx = LocalContext.current
    val s = remember { Stats.summarise(Db.get(ctx).allStats()) }
    var tab by rememberSaveable { mutableIntStateOf(0) }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        TextButton(onClick = onBack, modifier = Modifier.padding(start = 8.dp, top = 8.dp)) {
            Text("Back")
        }
        ScreenTitle("Insights", "Your dictation, in numbers")
        Row(
            Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            listOf("Usage", "Share").forEachIndexed { i, label ->
                FilterChip(selected = tab == i, onClick = { tab = i }, label = { Text(label) })
            }
        }
        if (tab == 0) UsagePanel(s) else SharePanel(ctx, s)
        Spacer(Modifier.height(24.dp))
    }
}

@Composable
private fun UsagePanel(s: Stats.Summary) {
    if (s.dictations == 0) {
        Footer("No numbers yet. Keep history on in the History tab, then dictate.")
    }
    Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            CountTile(Modifier.weight(1f), 0, s.words.toDouble(), { fmtCount(it.toInt()) }, "Words dictated", "${s.dictations} dictations")
            CountTile(Modifier.weight(1f), 1, s.wpm, { "%.0f".format(it) }, "Words per minute", "Your speaking speed")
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

    SectionLabel("Where your words went")
    AppCard {
        if (s.byStyle.isEmpty()) {
            SettingRow(title = "Nothing yet")
        } else {
            val total = s.byStyle.values.sum()
            s.byStyle.entries.sortedByDescending { it.value }.forEachIndexed { i, entry ->
                if (i > 0) RowDivider()
                BreakdownRow(
                    name = entry.key.replaceFirstChar { it.uppercase() },
                    n = entry.value,
                    total = total,
                    startDelay = i * 60L
                )
            }
        }
    }

    SectionLabel("Engine")
    AppCard {
        if (s.byEngine.isEmpty()) {
            SettingRow(title = "Nothing yet")
        } else {
            val total = s.byEngine.values.sum()
            s.byEngine.entries.forEachIndexed { i, entry ->
                if (i > 0) RowDivider()
                BreakdownRow(
                    name = if (entry.key == "offline") "On this phone" else "Groq cloud",
                    n = entry.value,
                    total = total,
                    startDelay = i * 60L
                )
            }
        }
    }

    SectionLabel("Last 12 weeks")
    AppCard {
        Heatmap(s.perDay)
    }
    Footer("Numbers cover dictations made with history on. Time saved uses 45 words per minute as the typing speed.")
}

/** A stat tile. The number counts up from zero, and the tile rises in with a short stagger by [index]. */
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
    Surface(
        modifier = modifier.graphicsLayer {
            alpha = reveal.value
            translationY = (1f - reveal.value) * 12.dp.toPx()
        },
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface
    ) {
        Column(Modifier.padding(16.dp)) {
            Text(
                render(count.value.toDouble()),
                style = MaterialTheme.typography.headlineMedium,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                caption,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.padding(top = 6.dp)
            )
            Text(
                sub,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 2.dp)
            )
        }
    }
}

/** One breakdown line: a name, the share and word count, and a bar that grows to its share. */
@Composable
private fun BreakdownRow(name: String, n: Int, total: Int, startDelay: Long) {
    val pct = n * 100 / total.coerceAtLeast(1)
    val fill = remember { Animatable(0f) }
    LaunchedEffect(pct) {
        delay(startDelay + 100L)
        fill.animateTo(pct / 100f, tween(700, easing = FastOutSlowInEasing))
    }
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp)) {
        Row(Modifier.fillMaxWidth()) {
            Text(
                name,
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1f)
            )
            Text(
                "$pct%  \u00B7  ${fmtCount(n)} words",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Box(
            Modifier
                .padding(top = 8.dp)
                .fillMaxWidth()
                .height(8.dp)
                .clip(RoundedCornerShape(4.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant)
        ) {
            Box(
                Modifier
                    .fillMaxWidth(fill.value.coerceIn(0.02f, 1f))
                    .height(8.dp)
                    .clip(RoundedCornerShape(4.dp))
                    .background(MaterialTheme.colorScheme.primary)
            )
        }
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
    Row(Modifier.padding(16.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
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
    AppCard {
        Image(
            bitmap = card,
            contentDescription = "Your stats card",
            contentScale = ContentScale.FillWidth,
            modifier = Modifier
                .fillMaxWidth()
                .padding(8.dp)
                .clip(RoundedCornerShape(12.dp))
        )
    }
    AppCard {
        SettingRow(
            title = "Share image",
            subtitle = "Opens the share sheet",
            onClick = { shareCard(ctx, s) }
        )
    }
    Footer("The image shows your words, speed, time saved, fixes and streak. It is only sent if you choose a share target.")
}
