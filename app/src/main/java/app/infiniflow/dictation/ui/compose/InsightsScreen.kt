package app.infiniflow.dictation.ui.compose

import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.Alignment
import androidx.compose.ui.unit.sp
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.foundation.layout.aspectRatio
import android.content.Context
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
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
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.LargeTopAppBar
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
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import app.infiniflow.dictation.data.Db
import app.infiniflow.dictation.insights.ShareCard
import app.infiniflow.dictation.insights.Stats
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.coroutines.delay

/** A soft overshoot for the heatmap cells, so they pop in slightly. */
private val OvershootEasing = CubicBezierEasing(0.34f, 1.56f, 0.64f, 1f)

/** Whole counts as 950, 12.5k or 1.2M, so big numbers stay short enough for a phone tile. */
private fun fmtCompact(v: Double): String {
    val n = v.toLong()
    return when {
        n >= 999_950L -> "%.1fM".format(n / 1_000_000.0)
        n >= 1_000L -> "%.1fk".format(n / 1_000.0)
        else -> "%,d".format(n)
    }
}

/** Pages with one decimal, compacted once they pass a thousand. */
private fun fmtPages(v: Double): String = if (v >= 1_000.0) fmtCompact(v) else "%.1f".format(v)

/** Rough glyph width in em for the number font. Deliberately generous, so text is sized to fit rather than clipped. */
private fun glyphEm(c: Char): Float = when {
    c.isDigit() -> 0.66f
    c == '.' || c == ',' -> 0.32f
    c == ' ' -> 0.3f
    c == 'M' -> 0.95f
    else -> 0.66f
}

/** The largest size, up to [maxSp], at which [text] fits in [budgetDp] at the user's font scale. */
private fun fitSp(text: String, budgetDp: Float, fontScale: Float, maxSp: Float): Float {
    val em = text.sumOf { glyphEm(it).toDouble() }.toFloat()
    return if (em <= 0f) maxSp else (budgetDp / (em * fontScale)).coerceIn(MinNumberSp, maxSp)
}

private const val MinNumberSp = 30f
private const val UnitSp = 22f
private const val UnitGapDp = 6f

/** Insights: numbers that count up, breakdowns that fill, a 12-week heatmap, and a share card. Opened from the top bar. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun InsightsScreen(onBack: () -> Unit) {
    val ctx = LocalContext.current
    val s = remember { Stats.summarise(Db.get(ctx).allStats()) }
    var tab by rememberSaveable { mutableIntStateOf(0) }

    Scaffold(
        topBar = { PageHeading("Insights") }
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
    val typing = "%.0f".format(Stats.TYPING_WPM)
    // Speaking speed as a multiple of typing speed. Zero until something has been dictated.
    val speedRatio = if (s.wpm > 0) s.wpm / Stats.TYPING_WPM else 0.0
    val dictationWord = if (s.dictations == 1) "dictation" else "dictations"
    Column(verticalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.padding(top = 12.dp)) {
        CountTile(
            Modifier.fillMaxWidth(), 0, s.words.toDouble(), ::fmtCompact, null, 96f,
            "Words dictated", "Everything you have said, in ${s.dictations} $dictationWord."
        )
        CountTile(
            Modifier.fillMaxWidth(), 1, speedRatio, { "%.1f".format(it) }, "x", 64f,
            "Faster than typing", "You speak at ${"%.0f".format(s.wpm)} words a minute. Typing averages $typing."
        )
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            CountTile(
                Modifier.weight(1f), 2, s.currentStreak.toDouble(), { it.toInt().toString() },
                if (s.currentStreak == 1) "day" else "days", 64f,
                "Day streak", "Longest: ${s.longestStreak} days"
            )
            CountTile(
                Modifier.weight(1f), 3, s.minutesSaved, ::fmtCompact, "min", 64f,
                "Time saved", "Against typing at $typing words a minute"
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            CountTile(
                Modifier.weight(1f), 4, s.fixes.toDouble(), ::fmtCompact, null, 64f,
                "Fixes", "Fillers and repeats removed"
            )
            CountTile(
                Modifier.weight(1f), 5, s.words / 250.0, ::fmtPages, null, 64f,
                "Pages", "About 250 words a page"
            )
        }
    }

    SectionTitle(LocalDate.now(ZoneId.systemDefault()).format(java.time.format.DateTimeFormatter.ofPattern("MMMM yyyy", java.util.Locale.getDefault())))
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

/**
 * A stat tile: a big number with an optional small unit, then a label and a muted one-line explanation.
 * The number counts up from zero, and the tile rises in with a short stagger by [index]. The number is sized
 * from its final reading, so it does not change size while it counts, and it never wraps or clips.
 */
@Composable
private fun CountTile(
    modifier: Modifier,
    index: Int,
    target: Double,
    render: (Double) -> String,
    unit: String?,
    maxSp: Float,
    caption: String,
    sub: String
) {
    val count = remember { Animatable(0f) }
    val reveal = remember { Animatable(0f) }
    val fontScale = LocalDensity.current.fontScale
    LaunchedEffect(target) {
        delay(index * 70L + 120L)
        count.animateTo(target.toFloat(), tween(900, easing = FastOutSlowInEasing))
    }
    LaunchedEffect(Unit) {
        delay(index * 70L)
        reveal.animateTo(1f, tween(380, easing = FastOutSlowInEasing))
    }
    val finalText = render(target)
    val unitDp = unit?.let { it.sumOf { c -> glyphEm(c).toDouble() }.toFloat() * UnitSp * fontScale + UnitGapDp } ?: 0f
    Card(
        modifier = modifier.graphicsLayer {
            alpha = reveal.value
            translationY = (1f - reveal.value) * 12.dp.toPx()
        }
    ) {
        Column(Modifier.fillMaxWidth().padding(16.dp)) {
            BoxWithConstraints(Modifier.fillMaxWidth()) {
                val sizeSp = fitSp(finalText, maxWidth.value - unitDp, fontScale, maxSp)
                Row {
                    Text(
                        render(count.value.toDouble()),
                        fontSize = sizeSp.sp,
                        lineHeight = (sizeSp * 1.1f).sp,
                        fontWeight = FontWeight.Black,
                        maxLines = 1,
                        softWrap = false,
                        modifier = Modifier.alignByBaseline()
                    )
                    if (unit != null) {
                        Text(
                            unit,
                            style = MaterialTheme.typography.titleLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            softWrap = false,
                            modifier = Modifier.alignByBaseline().padding(start = 6.dp)
                        )
                    }
                }
            }
            Text(caption, style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 8.dp))
            Text(
                sub,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 2.dp)
            )
        }
    }
}

/** The current month as a calendar, Monday first. Each day is a square in its heat colour, with the date in white. */
@Composable
private fun Heatmap(perDay: Map<LocalDate, Int>) {
    val today = LocalDate.now(ZoneId.systemDefault())
    val first = today.withDayOfMonth(1)
    val days = first.lengthOfMonth()
    val lead = first.dayOfWeek.value - 1
    val rows = (lead + days + 6) / 7
    // The record is the most words dictated on any single day, ever. It is 100% opacity. Each 1% is one
    // hundredth of the record, so a new record moves the whole scale.
    val record = perDay.values.maxOrNull()?.coerceAtLeast(1) ?: 1
    val dark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val empty = if (dark) Color(0xFF646058) else Color(0xFF5C554C)
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(Modifier.fillMaxWidth()) {
            listOf("M", "T", "W", "T", "F", "S", "S").forEach {
                Text(it, modifier = Modifier.weight(1f), textAlign = TextAlign.Center, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        for (row in 0 until rows) {
            val reveal = remember(first) { Animatable(0f) }
            LaunchedEffect(first) {
                delay(row * 60L)
                reveal.animateTo(1f, tween(360, easing = OvershootEasing))
            }
            Row(
                Modifier.fillMaxWidth().graphicsLayer {
                    val r = reveal.value
                    alpha = r.coerceIn(0f, 1f)
                    translationY = (1f - r) * 10.dp.toPx()
                },
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                for (col in 0 until 7) {
                    val day = row * 7 + col - lead + 1
                    if (day in 1..days) {
                        val n = perDay[first.withDayOfMonth(day)] ?: 0
                        Box(
                            Modifier.weight(1f).aspectRatio(1f).clip(RoundedCornerShape(8.dp)).background(heatColor(n, record, empty)),
                            contentAlignment = Alignment.Center
                        ) {
                            Text("$day", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        }
                    } else {
                        Spacer(Modifier.weight(1f).aspectRatio(1f))
                    }
                }
            }
        }
    }
}

/** One blue square whose opacity is the day's words as a share of the record: 1% per hundredth of the record. */
private fun heatColor(n: Int, record: Int, empty: Color): Color {
    if (n == 0) return empty
    val percent = (n.toLong() * 100 / record).toInt().coerceIn(1, 100)
    return HeatBlue.copy(alpha = percent / 100f)
}

private val HeatBlue = Color(0xFF2F6BFF)

@Composable
private fun SharePanel(ctx: Context, s: Stats.Summary) {
    val shareScheme = MaterialTheme.colorScheme
    val card = remember(s, shareScheme) { ShareCard.render(s, shareScheme).asImageBitmap() }
    Column(verticalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.padding(top = 12.dp)) {
        Card(Modifier.fillMaxWidth()) {
            Image(
                bitmap = card,
                contentDescription = "Your stats card",
                contentScale = ContentScale.FillWidth,
                modifier = Modifier.fillMaxWidth().padding(8.dp).clip(RoundedCornerShape(12.dp))
            )
        }
        Button(onClick = { shareCard(ctx, s, shareScheme) }) { Text("Share image") }
        Text(
            "The image shows your words, speed, time saved, fixes and streak. It is only sent if you choose a share target.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

/** Saves the stats card and opens the share sheet with it. */
internal fun shareCard(ctx: Context, s: Stats.Summary, scheme: androidx.compose.material3.ColorScheme) {
    try {
        val file = ShareCard.save(ShareCard.render(s, scheme), java.io.File(ctx.cacheDir, "share"))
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
