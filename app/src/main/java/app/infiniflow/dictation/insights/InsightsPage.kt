package app.infiniflow.dictation.insights

import android.content.Context
import android.content.Intent
import android.graphics.Typeface
import android.net.Uri
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.GridLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.core.content.FileProvider
import app.infiniflow.dictation.data.Db
import app.infiniflow.dictation.ui.Ui
import java.io.File
import java.time.LocalDate
import java.time.ZoneId

/** The Insights tab: usage numbers, breakdowns, activity, and a share card. */
class InsightsPage(private val ctx: Context, private val ui: Ui) {

    /** Fills [page] with the Insights content. [tab] is "usage" or "share"; [onTab] switches between them. */
    fun build(page: LinearLayout, tab: Int, onTab: (Int) -> Unit) {
        val s = Stats.summarise(Db.get(ctx).allStats())

        page.addView(ui.largeTitle("Insights").apply { setPadding(ui.dp(20), ui.dp(8), ui.dp(20), ui.dp(12)) })
        page.addView(ui.segmented(listOf("Usage", "Share"), tab, onTab).apply {
            setPadding(ui.dp(16), 0, ui.dp(16), ui.dp(8))
        })

        if (tab == 0) usage(page, s) else share(page, s)
    }

    private fun usage(page: LinearLayout, s: Stats.Summary) {
        if (s.dictations == 0) {
            page.addView(ui.footer("No numbers yet. Keep history on in the History tab, then dictate.").apply { setPadding(ui.dp(32), ui.dp(12), ui.dp(32), 0) })
        }

        val grid = GridLayout(ctx).apply { columnCount = 2; setPadding(ui.dp(12), ui.dp(4), ui.dp(12), 0) }
        fun tile(value: String, caption: String, sub: String) {
            val g = ui.group()
            g.setPadding(ui.dp(16), ui.dp(14), ui.dp(16), ui.dp(14))
            g.addView(ui.text(value, 28f, ui.label, ui.fontBold))
            g.addView(ui.text(caption, 13f, ui.labelSecondary).apply { setPadding(0, ui.dp(2), 0, 0) })
            g.addView(ui.text(sub, 12f, ui.labelTertiary).apply { setPadding(0, ui.dp(2), 0, 0) })
            grid.addView(g, GridLayout.LayoutParams().apply {
                width = 0
                height = GridLayout.LayoutParams.WRAP_CONTENT
                columnSpec = GridLayout.spec(GridLayout.UNDEFINED, 1f)
                setMargins(ui.dp(4), ui.dp(4), ui.dp(4), ui.dp(4))
            })
        }
        tile(fmt(s.words), "Words dictated", "${s.dictations} dictations")
        tile("%.0f".format(s.wpm), "Words per minute", "Your speaking speed")
        tile("%.0f min".format(s.minutesSaved), "Time saved", "Against typing at 45 wpm")
        tile(fmt(s.fixes), "Fixes by cleanup", "Fillers and repeats removed")
        tile("${s.currentStreak} days", "Current streak", "Longest: ${s.longestStreak} days")
        tile("%.1f".format(s.words / 250.0), "Pages written", "About 250 words a page")
        page.addView(grid)

        page.addView(ui.header("Where your words went"))
        val byStyle = ui.group()
        if (s.byStyle.isEmpty()) ui.row(byStyle, "Nothing yet")
        else s.byStyle.entries.sortedByDescending { it.value }.forEach { (style, n) ->
            bar(byStyle, style.replaceFirstChar { it.uppercase() }, n, s.byStyle.values.sum())
        }
        ui.addGroup(page, byStyle)

        page.addView(ui.header("Engine"))
        val byEngine = ui.group()
        if (s.byEngine.isEmpty()) ui.row(byEngine, "Nothing yet")
        else s.byEngine.entries.forEach { (eng, n) ->
            bar(byEngine, if (eng == "offline") "On this phone" else "Groq cloud", n, s.byEngine.values.sum())
        }
        ui.addGroup(page, byEngine)

        page.addView(ui.header("Last 12 weeks"))
        val heat = ui.group()
        heat.addView(heatmap(s.perDay))
        ui.addGroup(page, heat)
        page.addView(ui.footer("Numbers cover dictations made with history on. Time saved uses 45 words per minute as the typing speed."))
    }

    private fun share(page: LinearLayout, s: Stats.Summary) {
        val card = ImageView(ctx).apply {
            setImageBitmap(ShareCard.render(s))
            adjustViewBounds = true
        }
        val g = ui.group()
        g.addView(card, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
            setMargins(ui.dp(8), ui.dp(8), ui.dp(8), ui.dp(8))
        })
        ui.addGroup(page, g)
        val actions = ui.group()
        ui.actionRow(actions, "Share image") { share(s) }
        ui.addGroup(page, actions)
        page.addView(ui.footer("The image shows your words, speed, time saved, fixes and streak. It is only sent if you choose a share target."))
    }

    private fun share(s: Stats.Summary) {
        try {
            val file = ShareCard.save(ShareCard.render(s), File(ctx.cacheDir, "share"))
            val uri: Uri = FileProvider.getUriForFile(ctx, "${ctx.packageName}.fileprovider", file)
            val send = Intent(Intent.ACTION_SEND).apply {
                type = "image/png"
                putExtra(Intent.EXTRA_STREAM, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            ctx.startActivity(Intent.createChooser(send, "Share your stats").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (e: Exception) {
            Toast.makeText(ctx, "Could not create the image", Toast.LENGTH_SHORT).show()
        }
    }

    private fun bar(g: LinearLayout, name: String, n: Int, total: Int) {
        val pct = n * 100 / total.coerceAtLeast(1)
        val box = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(ui.dp(16), ui.dp(12), ui.dp(16), ui.dp(12))
        }
        box.addView(LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            addView(ui.text(name, 17f, ui.label), LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
            addView(ui.text("$pct%  \u00B7  ${fmt(n)} words", 13f, ui.labelSecondary))
        })
        val track = FrameLayout(ctx).apply { background = ui.rounded(ui.fill, 4) }
        val fill = View(ctx).apply { background = ui.rounded(ui.accent, 4) }
        track.addView(fill, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, ui.dp(8)))
        box.addView(track, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, ui.dp(8)).apply { setMargins(0, ui.dp(8), 0, 0) })
        fill.post {
            fill.layoutParams = FrameLayout.LayoutParams((track.width * pct / 100).coerceAtLeast(ui.dp(4)), ui.dp(8))
            fill.requestLayout()
        }
        if (g.childCount > 0) g.addView(ui.separatorView())
        g.addView(box)
    }

    private fun heatmap(perDay: Map<LocalDate, Int>): View {
        val today = LocalDate.now(ZoneId.systemDefault())
        val max = perDay.values.maxOrNull()?.coerceAtLeast(1) ?: 1
        val weeks = 12
        val grid = GridLayout(ctx).apply { columnCount = weeks; setPadding(ui.dp(16), ui.dp(12), ui.dp(16), ui.dp(12)) }
        for (i in 0 until weeks * 7) {
            val day = today.minusDays((weeks * 7 - 1 - i).toLong())
            val n = perDay[day] ?: 0
            val color = when {
                n == 0 -> ui.fillSoft
                n * 4 <= max -> Ui.alpha(ui.accent, 0.30f)
                n * 2 <= max -> Ui.alpha(ui.accent, 0.50f)
                n * 4 <= max * 3 -> Ui.alpha(ui.accent, 0.75f)
                else -> ui.accent
            }
            grid.addView(View(ctx).apply { background = ui.rounded(color, 3) }, GridLayout.LayoutParams().apply {
                width = ui.dp(14); height = ui.dp(14)
                setMargins(ui.dp(2), ui.dp(2), ui.dp(2), ui.dp(2))
            })
        }
        return grid
    }

    private fun fmt(n: Int): String = "%,d".format(n)
}
