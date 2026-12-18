package app.infiniflow.dictation

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.text.Editable
import android.text.InputType
import android.text.TextWatcher
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.animation.DecelerateInterpolator
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView

/**
 * Claude-style building blocks: warm rounded cards, soft borders, calm type,
 * and small motion (press squish, staggered reveal, count-up numbers, animated bars).
 */
class Ui(private val ctx: Context, val p: Palette) {

    val line: Int = (p.mute and 0x00FFFFFF) or 0x33000000
    private val wrap = ViewGroup.LayoutParams.WRAP_CONTENT
    private val match = ViewGroup.LayoutParams.MATCH_PARENT

    fun dp(v: Int): Int = TypedValue.applyDimension(
        TypedValue.COMPLEX_UNIT_DIP, v.toFloat(), ctx.resources.displayMetrics
    ).toInt()

    fun rounded(color: Int, radiusDp: Int, strokeColor: Int? = null): GradientDrawable =
        GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = dp(radiusDp).toFloat()
            setColor(color)
            if (strokeColor != null) setStroke(dp(1), strokeColor)
        }

    fun text(s: String, size: Float, color: Int, bold: Boolean = false): TextView =
        TextView(ctx).apply {
            this.text = s
            textSize = size
            setTextColor(color)
            typeface = if (bold) Typeface.create("sans-serif-medium", Typeface.NORMAL)
                       else Typeface.create("sans-serif", Typeface.NORMAL)
            setLineSpacing(0f, 1.18f)
        }

    /** A tinted vector icon from res/drawable, sized in dp. */
    fun icon(res: Int, color: Int, sizeDp: Int = 20): ImageView = ImageView(ctx).apply {
        setImageResource(res)
        setColorFilter(color)
        layoutParams = LinearLayout.LayoutParams(dp(sizeDp), dp(sizeDp)).apply { setMargins(0, 0, dp(12), 0) }
    }

    fun column(): LinearLayout = LinearLayout(ctx).apply {
        orientation = LinearLayout.VERTICAL
        layoutParams = LinearLayout.LayoutParams(match, wrap)
    }

    fun row(): LinearLayout = LinearLayout(ctx).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        layoutParams = LinearLayout.LayoutParams(match, wrap)
    }

    fun title(s: String): TextView = text(s, 26f, p.ink, true).apply {
        setPadding(0, dp(8), 0, dp(2))
    }

    fun caption(s: String): TextView = text(s, 13f, p.mute).apply {
        setPadding(0, dp(2), 0, dp(8))
    }

    fun section(s: String): TextView = text(s.uppercase(), 11f, p.mute, true).apply {
        setPadding(dp(4), dp(22), 0, dp(8))
        letterSpacing = 0.1f
    }

    fun card(): LinearLayout = column().apply {
        background = rounded(p.card, 18, line)
        setPadding(dp(18), dp(16), dp(18), dp(16))
        layoutParams = LinearLayout.LayoutParams(match, wrap).apply { setMargins(0, 0, 0, dp(12)) }
    }

    fun button(label: String, primary: Boolean = false, onClick: () -> Unit): TextView =
        TextView(ctx).apply {
            text = label
            textSize = 14f
            gravity = Gravity.CENTER
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            setTextColor(if (primary) 0xFFFFFFFF.toInt() else p.ink)
            background = rounded(if (primary) p.accent else p.card, 12, if (primary) null else line)
            setPadding(dp(16), dp(10), dp(16), dp(10))
            isClickable = true
            setOnTouchListener { v, e -> press(v, e); false }
            setOnClickListener { onClick() }
            layoutParams = LinearLayout.LayoutParams(wrap, wrap).apply { setMargins(0, dp(6), dp(8), 0) }
        }

    fun chip(label: String, selected: Boolean, onClick: () -> Unit): TextView =
        TextView(ctx).apply {
            text = label
            textSize = 14f
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            setTextColor(if (selected) 0xFFFFFFFF.toInt() else p.ink)
            background = rounded(if (selected) p.accent else p.card, 999, if (selected) null else line)
            setPadding(dp(14), dp(8), dp(14), dp(8))
            isClickable = true
            setOnTouchListener { v, e -> press(v, e); false }
            setOnClickListener { onClick() }
            layoutParams = LinearLayout.LayoutParams(wrap, wrap).apply { setMargins(0, dp(4), dp(8), dp(4)) }
        }

    fun chipRow(chips: List<TextView>): HorizontalScrollView = HorizontalScrollView(ctx).apply {
        isHorizontalScrollBarEnabled = false
        layoutParams = LinearLayout.LayoutParams(match, wrap)
        addView(LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            chips.forEach { addView(it) }
        })
    }

    fun input(
        hint: String,
        value: String,
        multi: Boolean = false,
        password: Boolean = false,
        onChange: (String) -> Unit
    ): EditText = EditText(ctx).apply {
        this.hint = hint
        setText(value)
        setTextColor(p.ink)
        setHintTextColor(p.mute)
        textSize = 15f
        background = rounded(p.card, 12, line)
        setPadding(dp(14), dp(12), dp(14), dp(12))
        when {
            password -> inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
            multi -> {
                inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE
                minLines = 2
            }
        }
        layoutParams = LinearLayout.LayoutParams(match, wrap).apply { setMargins(0, dp(4), 0, dp(4)) }
        // Registered after setText, so loading a value never triggers a save.
        addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                onChange(s?.toString().orEmpty())
            }
            override fun afterTextChanged(s: Editable?) {}
        })
    }

    /** Fade and rise into place. Staggered by [delay] ms when several items appear together. */
    fun reveal(v: View, delay: Long = 0L) {
        v.alpha = 0f
        v.translationY = dp(10).toFloat()
        v.animate()
            .alpha(1f)
            .translationY(0f)
            .setStartDelay(delay)
            .setDuration(280)
            .setInterpolator(DecelerateInterpolator())
            .start()
    }

    /** Animates a number from zero to [target]. */
    fun countUp(tv: TextView, target: Double, format: (Double) -> String) {
        ValueAnimator.ofFloat(0f, target.toFloat()).apply {
            duration = 700
            interpolator = DecelerateInterpolator()
            addUpdateListener { tv.text = format((it.animatedValue as Float).toDouble()) }
            start()
        }
    }

    /** A thin track with a filled bar that grows to [fraction] (0 to 1). */
    fun progressBar(fraction: Float): FrameLayout = FrameLayout(ctx).apply {
        background = rounded(line, 4)
        layoutParams = LinearLayout.LayoutParams(match, dp(8)).apply { setMargins(0, dp(10), 0, dp(4)) }
        val fill = View(ctx).apply {
            background = rounded(p.accent, 4)
            pivotX = 0f
            scaleX = 0f
            layoutParams = FrameLayout.LayoutParams(match, match)
        }
        addView(fill)
        post {
            fill.animate()
                .scaleX(fraction.coerceIn(0f, 1f))
                .setStartDelay(150)
                .setDuration(900)
                .setInterpolator(DecelerateInterpolator())
                .start()
        }
    }

    /** Squish slightly while pressed, spring back on release. Returns false so clicks still fire. */
    private fun press(v: View, e: MotionEvent) {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> v.animate().scaleX(0.96f).scaleY(0.96f).setDuration(90).start()
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL ->
                v.animate().scaleX(1f).scaleY(1f).setDuration(180).setInterpolator(DecelerateInterpolator()).start()
        }
    }
}
