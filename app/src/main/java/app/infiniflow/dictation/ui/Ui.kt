package app.infiniflow.dictation.ui

import android.animation.ArgbEvaluator
import android.animation.ValueAnimator
import android.content.Context
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.graphics.Typeface
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import app.infiniflow.dictation.Settings

/**
 * The design system for the app, built on the Apple-style tokens (tokens.css).
 * Light and dark follow the phone's setting. The accent is the only colour choice; everything else is neutral.
 */
class Ui(private val ctx: Context) {

    val dark: Boolean = (ctx.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES
    private val density = ctx.resources.displayMetrics.density

    fun dp(n: Int): Int = (n * density).toInt()

    // ---- Neutral tokens ----
    val bgGrouped = if (dark) 0xFF000000.toInt() else 0xFFF2F2F7.toInt()        // page behind lists
    val bgCard = if (dark) 0xFF1C1C1E.toInt() else 0xFFFFFFFF.toInt()           // the list "cards"
    val bgElevated = if (dark) 0xFF2C2C2E.toInt() else 0xFFFFFFFF.toInt()
    val label = if (dark) 0xFFFFFFFF.toInt() else 0xFF000000.toInt()
    val labelSecondary = alpha(if (dark) 0xFFEBEBF5.toInt() else 0xFF3C3C43.toInt(), 0.60f)
    val labelTertiary = alpha(if (dark) 0xFFEBEBF5.toInt() else 0xFF3C3C43.toInt(), 0.30f)
    val separator = alpha(if (dark) 0xFF545458.toInt() else 0xFF3C3C43.toInt(), if (dark) 0.60f else 0.29f)
    val fill = alpha(0xFF767680.toInt(), if (dark) 0.24f else 0.12f)
    val fillSoft = alpha(0xFF767680.toInt(), if (dark) 0.18f else 0.08f)
    val glass = if (dark) alpha(0xFF1C1C1E.toInt(), 0.78f) else alpha(0xFFFFFFFF.toInt(), 0.78f)
    val red = if (dark) 0xFFFF453A.toInt() else 0xFFFF3B30.toInt()
    val green = if (dark) 0xFF30D158.toInt() else 0xFF34C759.toInt()

    // ---- The one accent ----
    val accent: Int = accentFor(Settings.accent, dark)

    // ---- Type scale (iOS text styles) ----
    val fontBody = Typeface.create("sans-serif", Typeface.NORMAL)
    val fontSemi = Typeface.create("sans-serif-medium", Typeface.NORMAL)
    val fontBold = Typeface.create("sans-serif", Typeface.BOLD)

    fun largeTitle(text: String): TextView = TextView(ctx).apply {
        this.text = text
        textSize = 34f
        setTextColor(label)
        typeface = fontBold
        letterSpacing = -0.01f
    }

    fun text(value: String, size: Float, color: Int, font: Typeface = fontBody): TextView = TextView(ctx).apply {
        this.text = value
        textSize = size
        setTextColor(color)
        typeface = font
    }

    /** Small grey section header above a list, as in iOS Settings. */
    fun header(value: String): TextView = text(value.uppercase(), 13f, labelSecondary).apply {
        setPadding(dp(32), dp(24), dp(32), dp(6))
        letterSpacing = 0.02f
    }

    /** Footnote under a list. */
    fun footer(value: String): TextView = text(value, 13f, labelSecondary).apply {
        setPadding(dp(32), dp(6), dp(32), 0)
    }

    /** One inset-grouped card. Rows are added to it. Corners are 12dp, the same as the rows' parent shape. */
    fun group(): LinearLayout = LinearLayout(ctx).apply {
        orientation = LinearLayout.VERTICAL
        background = rounded(bgCard, 12)
        clipToOutline = true
    }

    /** Adds a group to a page with the standard side margins. */
    fun addGroup(page: LinearLayout, g: LinearLayout) {
        page.addView(g, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
            setMargins(dp(16), 0, dp(16), 0)
        })
    }

    /**
     * A row: title, optional subtitle, and something on the right (a value, a switch, a chevron).
     * A hairline separator starts at the text, not the edge. The row is 44dp minimum for touch.
     */
    fun row(g: LinearLayout, title: String, subtitle: String? = null, danger: Boolean = false, right: View? = null, onTap: (() -> Unit)? = null) {
        if (g.childCount > 0) g.addView(separatorView())
        val r = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            minimumHeight = dp(44)
            setPadding(dp(16), dp(11), dp(16), dp(11))
            val textCol = LinearLayout(ctx).apply {
                orientation = LinearLayout.VERTICAL
                addView(text(title, 17f, if (danger) red else label))
                if (subtitle != null) addView(text(subtitle, 13f, labelSecondary).apply { setPadding(0, dp(2), 0, 0) })
            }
            addView(textCol, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
            if (right != null) addView(right, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { marginStart = dp(12) })
            if (onTap != null) {
                isClickable = true
                isFocusable = true
                ripple(this)
                setOnClickListener { onTap() }
            }
        }
        g.addView(r, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))
    }

    /** A value on the right with a chevron: "Engine  Groq cloud >" */
    fun valueRight(value: String, chevron: Boolean = true): LinearLayout = LinearLayout(ctx).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        addView(text(value, 17f, labelSecondary))
        if (chevron) addView(text("\u203A", 20f, labelTertiary).apply { setPadding(dp(6), 0, 0, dp(2)) })
    }

    /** A link-style row for an action: blue text, no chevron. */
    fun actionRow(g: LinearLayout, title: String, danger: Boolean = false, onTap: () -> Unit) =
        row(g, title, danger = danger, onTap = onTap, right = null).also {
            // the title itself is the action: colour it accent (or red) instead of label
            val r = g.getChildAt(g.childCount - 1) as LinearLayout
            val col = (r.getChildAt(0) as LinearLayout).getChildAt(0) as TextView
            col.setTextColor(if (danger) red else accent)
        }

    /** iOS switch, drawn. The track is green (or the accent), the knob slides with a short animation. */
    fun switchView(on: Boolean, onChange: (Boolean) -> Unit): View {
        var state = on
        val trackOn = accent
        val trackOff = fill
        val track = FrameLayout(ctx).apply { background = rounded(if (on) trackOn else trackOff, 16) }
        val knob = View(ctx).apply {
            background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(Color.WHITE) }
            elevation = dp(3).toFloat()
        }
        track.addView(knob, FrameLayout.LayoutParams(dp(27), dp(27), Gravity.START or Gravity.CENTER_VERTICAL).apply { marginStart = dp(2) })
        knob.translationX = if (on) dp(20).toFloat() else 0f
        track.layoutParams = LinearLayout.LayoutParams(dp(51), dp(31))
        track.isClickable = true
        track.setOnClickListener {
            state = !state
            val end = if (state) dp(20).toFloat() else 0f
            knob.animate().translationX(end).setDuration(260).start()
            ValueAnimator.ofObject(ArgbEvaluator(), if (state) trackOff else trackOn, if (state) trackOn else trackOff).apply {
                duration = 260
                addUpdateListener { track.background = rounded(it.animatedValue as Int, 16) }
                start()
            }
            onChange(state)
        }
        return track
    }

    /** iOS segmented control. The selected segment is a raised card. */
    fun segmented(options: List<String>, selected: Int, onSelect: (Int) -> Unit): LinearLayout {
        val bar = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            background = rounded(fillSoft, 9)
            setPadding(dp(2), dp(2), dp(2), dp(2))
        }
        options.forEachIndexed { i, opt ->
            val seg = TextView(ctx).apply {
                this.text = opt
                gravity = Gravity.CENTER
                textSize = 13f
                setTextColor(label)
                typeface = if (i == selected) fontSemi else fontBody
                minHeight = dp(28)
                setPadding(dp(12), dp(6), dp(12), dp(6))
                background = if (i == selected) rounded(bgElevated, 7) else null
                isClickable = true
                setOnClickListener { onSelect(i) }
            }
            bar.addView(seg, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        }
        return bar
    }

    /** Bottom tab bar in the translucent material, with the accent on the selected tab. */
    fun tabBar(items: List<String>, selected: Int, onSelect: (Int) -> Unit): LinearLayout {
        val bar = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            background = GradientDrawable().apply { setColor(glass) }
            setPadding(dp(8), dp(8), dp(8), dp(12))
        }
        items.forEachIndexed { i, name ->
            val t = TextView(ctx).apply {
                this.text = name
                gravity = Gravity.CENTER
                textSize = 11f
                typeface = if (i == selected) fontSemi else fontBody
                setTextColor(if (i == selected) accent else labelSecondary)
                setPadding(0, dp(6), 0, dp(4))
                isClickable = true
                setOnClickListener { onSelect(i) }
            }
            bar.addView(t, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        }
        return bar
    }

    /** A plain text field inside a group row. */
    fun field(hint: String, initial: String, multiline: Boolean): android.widget.EditText = android.widget.EditText(ctx).apply {
        this.hint = hint
        setText(initial)
        setHintTextColor(labelTertiary)
        setTextColor(label)
        textSize = 17f
        typeface = fontBody
        background = null
        setPadding(dp(16), dp(11), dp(16), dp(11))
        isSingleLine = !multiline
        if (multiline) { minLines = 4; gravity = Gravity.TOP }
    }

    /** Thin inset separator, starting at the text. */
    fun separatorView(): View = View(ctx).apply {
        setBackgroundColor(separator)
        layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 1).apply { marginStart = dp(16) }
    }

    fun rounded(color: Int, radiusDp: Int): GradientDrawable = GradientDrawable().apply {
        shape = GradientDrawable.RECTANGLE
        cornerRadius = dp(radiusDp).toFloat()
        setColor(color)
    }

    private fun ripple(v: View) {
        val tv = TypedValue()
        ctx.theme.resolveAttribute(android.R.attr.selectableItemBackground, tv, true)
        v.setBackgroundResource(tv.resourceId)
    }

    companion object {
        /** The five system accents, shown first in the picker. */
        val accents = listOf("blue", "green", "orange", "pink", "purple")

        /** A colour the user can pick. [id] is stored in settings. */
        data class Preset(val id: String, val name: String, val color: Int)

        /** Palettes from the earlier InfiniFlow themes, so the picker keeps the same brand colours. */
        val presets = listOf(
            Preset("solar", "Solar", 0xFFD97757.toInt()),
            Preset("solar-light", "Solar Light", 0xFFC15F3C.toInt()),
            Preset("infiniflow", "InfiniFlow Pink", 0xFFFF2E93.toInt()),
            Preset("midnight-teal", "Midnight Teal", 0xFF2EC4B6.toInt()),
            Preset("ember", "Ember", 0xFFFF7A1A.toInt()),
            Preset("paper-rose", "Paper Rose", 0xFFE0187A.toInt()),
            Preset("sage", "Sage Studio", 0xFF3E8E63.toInt()),
            Preset("riso-blue", "Riso Blue", 0xFF2F5BFF.toInt()),
            Preset("plum-night", "Plum Night", 0xFFC084FC.toInt()),
            Preset("forest-dark", "Forest Dark", 0xFF6BCB77.toInt()),
            Preset("slate-blue", "Slate Blue", 0xFF60A5FA.toInt()),
            Preset("sand-light", "Sand Light", 0xFFB45309.toInt()),
            Preset("ocean-light", "Ocean Light", 0xFF0E7490.toInt()),
            Preset("lavender-light", "Lavender Light", 0xFF7C3AED.toInt())
        )

        /** Settings value for a custom colour, for example "custom:#2F5BFF". */
        fun customValue(color: Int): String = String.format("custom:#%06X", 0xFFFFFF and color)

        /** Parses "#RRGGBB" or "RRGGBB". Returns null if the text is not a full six-digit colour. */
        fun parseHex(text: String): Int? {
            val h = text.trim().removePrefix("#")
            if (!Regex("[0-9A-Fa-f]{6}").matches(h)) return null
            return (0xFF000000L or h.toLong(16)).toInt()
        }

        fun accentFor(name: String, dark: Boolean): Int {
            if (name.startsWith("custom:")) parseHex(name.removePrefix("custom:"))?.let { return it }
            presets.firstOrNull { it.id == name }?.let { return it.color }
            return when (name) {
                "green" -> if (dark) 0xFF30D158.toInt() else 0xFF34C759.toInt()
                "orange" -> if (dark) 0xFFFF9F0A.toInt() else 0xFFFF9500.toInt()
                "pink" -> if (dark) 0xFFFF375F.toInt() else 0xFFFF2D55.toInt()
                "purple" -> if (dark) 0xFFBF5AF2.toInt() else 0xFFAF52DE.toInt()
                else -> if (dark) 0xFF0A84FF.toInt() else 0xFF007AFF.toInt()
            }
        }

        fun alpha(c: Int, a: Float): Int = Color.argb((a * 255).toInt(), Color.red(c), Color.green(c), Color.blue(c))
    }
}
