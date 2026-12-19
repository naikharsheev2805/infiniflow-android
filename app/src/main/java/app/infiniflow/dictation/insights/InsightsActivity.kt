package app.infiniflow.dictation.insights

import android.app.Activity
import android.content.Intent
import android.graphics.Color
import android.graphics.RenderEffect
import android.graphics.Shader
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.GridLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.core.content.FileProvider
import app.infiniflow.dictation.Settings
import app.infiniflow.dictation.data.Db
import app.infiniflow.dictation.ui.Pal
import app.infiniflow.dictation.ui.Theme
import java.io.File
import java.time.LocalDate
import java.time.ZoneId

/** Insights: usage numbers, where the words went, activity over 12 weeks, and a shareable card. */
class InsightsActivity : Activity() {

    private lateinit var content: LinearLayout
    private lateinit var backdrop: FrameLayout
    private var tab = "usage"

    private val pal: Pal get() = Theme.byId(Settings.theme)
    private fun dp(n: Int) = (n * resources.displayMetrics.density).toInt()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Settings.init(this)
        backdrop = FrameLayout(this)
        content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, dp(56), 0, dp(40))
        }
        val scroll = ScrollView(this).apply { isVerticalScrollBarEnabled = false; overScrollMode = View.OVER_SCROLL_NEVER }
        scroll.addView(content)
        val frame = FrameLayout(this)
        frame.addView(backdrop, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))
        frame.addView(scroll, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))
        setContentView(frame)
        render()
    }

    override fun onResume() {
        super.onResume()
        render()
    }

    private fun render() {
        val p = pal
        window.statusBarColor = p.bg
        window.navigationBarColor = p.bg
        content.removeAllViews()
        drawBackdrop(p)

        val items = Db.get(this).allStats()
        val s = Stats.summarise(items)

        content.addView(label("Insights", 34f, p.ink, bold = true).apply { setPadding(dp(20), 0, dp(20), 0) })
        content.addView(label("Your dictation, at a glance", 14f, p.mute).apply { setPadding(dp(20), dp(2), dp(20), dp(12)) })

        // Tabs: Usage | Share
        val tabs = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(dp(16), 0, dp(16), dp(8))
        }
        tabs.addView(tabButton("Your usage", tab == "usage") { tab = "usage"; render() })
        tabs.addView(tabButton("Share", tab == "share") { tab = "share"; render() })
        content.addView(tabs)

        if (tab == "usage") usage(s, items.isEmpty()) else share(s)
    }

    private fun usage(s: Stats.Summary, empty: Boolean) {
        val p = pal
        if (empty) {
            footer("No dictations yet. Turn on Keep history in the main screen, then dictate. Your numbers will appear here.")
        }

        // Headline tiles
        val grid = GridLayout(this).apply {
            columnCount = 2
            setPadding(dp(16), dp(8), dp(16), 0)
        }
        fun tile(value: String, caption: String, sub: String? = null) {
            val t = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                background = glass(p)
                setPadding(dp(16), dp(14), dp(16), dp(14))
                addView(label(value, 28f, p.ink, bold = true))
                addView(label(caption.uppercase(), 11f, p.mute).apply { setPadding(0, dp(4), 0, 0) })
                if (sub != null) addView(label(sub, 12f, p.mute).apply { setPadding(0, dp(2), 0, 0) })
            }
            grid.addView(t, GridLayout.LayoutParams().apply {
                width = 0
                height = GridLayout.LayoutParams.WRAP_CONTENT
                columnSpec = GridLayout.spec(GridLayout.UNDEFINED, 1f)
                setMargins(dp(4), dp(4), dp(4), dp(4))
            })
        }
        tile(fmt(s.words), "Words dictated", "${s.dictations} dictations")
        tile("%.0f".format(s.wpm), "Words per minute", "Your speaking speed")
        tile("%.0f min".format(s.minutesSaved), "Time saved", "Compared with typing at 45 wpm")
        tile(fmt(s.fixes), "Fixes by cleanup", "Fillers and repeats removed")
        tile("${s.currentStreak} days", "Current streak", "Longest: ${s.longestStreak} days")
        tile(fmt(s.words / 1000), "Thousand words", "Roughly ${"%.1f".format(s.words / 250.0)} pages")
        content.addView(grid)

        // Where the words went
        section("Where your words went")
        card {
            val total = s.byStyle.values.sum().coerceAtLeast(1)
            if (s.byStyle.isEmpty()) infoRow("Nothing yet") else s.byStyle.entries.sortedByDescending { it.value }.forEach { (style, n) ->
                barRow(style.replaceFirstChar { it.uppercase() }, n, total)
            }
        }

        // Engine
        section("Engine")
        card {
            val total = s.byEngine.values.sum().coerceAtLeast(1)
            if (s.byEngine.isEmpty()) infoRow("Nothing yet") else s.byEngine.entries.forEach { (eng, n) ->
                barRow(if (eng == "offline") "On this phone" else "Groq cloud", n, total)
            }
        }

        // Heatmap: last 12 weeks
        section("Last 12 weeks")
        card {
            heatmap(s.perDay)
        }
        footer("Numbers cover dictations made with history on. Time saved uses 45 words per minute as typing speed.")
    }

    private fun share(s: Stats.Summary) {
        val p = pal
        val preview = ImageView(this).apply {
            setImageBitmap(ShareCard.render(s))
            adjustViewBounds = true
            setPadding(dp(16), dp(8), dp(16), dp(8))
        }
        content.addView(preview, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))
        content.addView(TextView(this).apply {
            text = "Share image"
            textSize = 17f
            gravity = Gravity.CENTER
            setTextColor(p.accent)
            setPadding(dp(16), dp(14), dp(16), dp(14))
            background = glass(p)
            setOnClickListener { shareImage(s) }
        }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
            setMargins(dp(16), dp(8), dp(16), 0)
        })
        footer("The image shows your words, speed, time saved, fixes and streak. Nothing else leaves the phone unless you send it.")
    }

    private fun shareImage(s: Stats.Summary) {
        try {
            val file = ShareCard.save(ShareCard.render(s), File(cacheDir, "share"))
            val uri: Uri = FileProvider.getUriForFile(this, "$packageName.fileprovider", file)
            val send = Intent(Intent.ACTION_SEND).apply {
                type = "image/png"
                putExtra(Intent.EXTRA_STREAM, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            startActivity(Intent.createChooser(send, "Share your stats"))
        } catch (e: Exception) {
            Toast.makeText(this, "Could not create the image", Toast.LENGTH_SHORT).show()
        }
    }

    // ---------- Pieces ----------

    private fun heatmap(perDay: Map<LocalDate, Int>) {
        val p = pal
        val today = LocalDate.now(ZoneId.systemDefault())
        val max = perDay.values.maxOrNull()?.coerceAtLeast(1) ?: 1
        val weeks = 12
        val grid = GridLayout(this).apply { columnCount = weeks; setPadding(dp(16), dp(12), dp(16), dp(12)) }
        // Oldest first; 84 days ending today.
        for (i in 0 until weeks * 7) {
            val day = today.minusDays((weeks * 7 - 1 - i).toLong())
            val n = perDay[day] ?: 0
            val level = when {
                n == 0 -> 0
                n * 4 <= max -> 1
                n * 2 <= max -> 2
                n * 4 <= max * 3 -> 3
                else -> 4
            }
            val color = when (level) {
                0 -> Theme.alpha(p.ink, 0.08f)
                1 -> Theme.alpha(p.accent, 0.30f)
                2 -> Theme.alpha(p.accent, 0.50f)
                3 -> Theme.alpha(p.accent, 0.75f)
                else -> p.accent
            }
            val cell = View(this).apply {
                background = GradientDrawable().apply {
                    shape = GradientDrawable.RECTANGLE
                    cornerRadius = dp(3).toFloat()
                    setColor(color)
                }
            }
            grid.addView(cell, GridLayout.LayoutParams().apply {
                width = dp(16); height = dp(16)
                setMargins(dp(2), dp(2), dp(2), dp(2))
            })
        }
        currentCard().addView(grid)
    }

    private fun barRow(name: String, n: Int, total: Int) {
        val p = pal
        val pct = n * 100 / total
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(12), dp(16), dp(12))
        }
        row.addView(LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            addView(label(name, 16f, p.ink), LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
            addView(label("$pct%  \u00B7  ${fmt(n)} words", 14f, p.mute))
        })
        val track = FrameLayout(this).apply {
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE; cornerRadius = dp(4).toFloat()
                setColor(Theme.alpha(p.ink, 0.08f))
            }
        }
        val fill = View(this).apply {
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE; cornerRadius = dp(4).toFloat()
                setColor(p.accent)
            }
        }
        track.addView(fill, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, dp(8)))
        row.addView(track, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(8)).apply { setMargins(0, dp(8), 0, 0) })
        fill.post {
            val w = track.width * pct / 100
            fill.layoutParams = FrameLayout.LayoutParams(w.coerceAtLeast(dp(4)), dp(8))
            fill.requestLayout()
        }
        currentCard().addView(row)
    }

    private fun drawBackdrop(p: Pal) {
        backdrop.removeAllViews()
        backdrop.setBackgroundColor(p.bg)
        backdrop.addView(glow(p.accent, 0.55f, 340).apply {
            layoutParams = FrameLayout.LayoutParams(dp(340), dp(340), Gravity.TOP or Gravity.START).apply { setMargins(dp(-90), dp(-40), 0, 0) }
        })
        backdrop.addView(glow(p.glow, 0.7f, 300).apply {
            layoutParams = FrameLayout.LayoutParams(dp(300), dp(300), Gravity.BOTTOM or Gravity.END).apply { setMargins(0, 0, dp(-80), dp(120)) }
        })
        if (Build.VERSION.SDK_INT >= 31) {
            backdrop.setRenderEffect(RenderEffect.createBlurEffect(120f, 120f, Shader.TileMode.CLAMP))
        }
    }

    private fun glow(color: Int, strength: Float, sizeDp: Int): View = View(this).apply {
        background = GradientDrawable().apply {
            gradientType = GradientDrawable.RADIAL_GRADIENT
            gradientRadius = dp(sizeDp) / 2f
            colors = intArrayOf(Theme.alpha(color, strength), Theme.alpha(color, 0f))
            setGradientCenter(0.5f, 0.5f)
        }
    }

    private fun glass(p: Pal) = GradientDrawable().apply {
        shape = GradientDrawable.RECTANGLE
        cornerRadius = dp(18).toFloat()
        setColor(Theme.alpha(p.card, if (p.dark) 0.55f else 0.72f))
        setStroke(dp(1), Theme.alpha(p.ink, 0.10f))
    }

    private fun section(title: String) = content.addView(label(title.uppercase(), 13f, pal.mute).apply {
        setPadding(dp(20), dp(24), dp(20), dp(8))
    })

    private fun footer(s: String) = content.addView(label(s, 13f, pal.mute).apply {
        setPadding(dp(20), dp(8), dp(20), 0)
    })

    private fun card(block: LinearLayout.() -> Unit) {
        val c = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = glass(pal)
            clipToOutline = true
        }
        content.addView(c, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
            setMargins(dp(16), 0, dp(16), 0)
        })
        c.block()
    }

    private fun currentCard(): LinearLayout = content.getChildAt(content.childCount - 1) as LinearLayout

    private fun infoRow(s: String) = currentCard().addView(label(s, 14f, pal.mute).apply { setPadding(dp(16), dp(14), dp(16), dp(14)) })

    private fun tabButton(label: String, selected: Boolean, onTap: () -> Unit) = TextView(this).apply {
        text = label
        textSize = 15f
        setTextColor(if (selected) pal.ink else pal.mute)
        typeface = android.graphics.Typeface.create("sans-serif-medium", android.graphics.Typeface.NORMAL)
        setPadding(dp(14), dp(8), dp(14), dp(8))
        if (selected) {
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE; cornerRadius = dp(999).toFloat()
                setColor(Theme.alpha(pal.ink, 0.10f))
            }
        }
        setOnClickListener { onTap() }
        layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { setMargins(0, 0, dp(6), 0) }
    }

    private fun label(s: String, size: Float, color: Int, bold: Boolean = false) = TextView(this).apply {
        text = s
        textSize = size
        setTextColor(color)
        if (bold) typeface = android.graphics.Typeface.create("sans-serif", android.graphics.Typeface.BOLD)
    }

    private fun fmt(n: Int): String = "%,d".format(n)
}
