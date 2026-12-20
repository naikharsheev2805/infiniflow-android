package app.infiniflow.dictation.bubble

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.graphics.Color
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.style.BackgroundColorSpan
import android.text.style.ForegroundColorSpan
import android.widget.TextView
import kotlin.random.Random

/**
 * Morphs the words in a TextView into new words, one change at a time.
 * Words that stay put are not touched. A changed word glows in the accent colour, then settles:
 * a replaced word swaps in, a removed word fades out, an added word fades in.
 * It works from whatever is showing now, so live text can keep growing without starting over.
 */
internal class CleanupAnimator(private val view: TextView) {

    private class Tok(var text: String, var colour: Int, var glow: Float = 0f)

    /** kind: 'r' replace, 'd' delete, 'i' insert. pos is the word's index on screen when the step runs. */
    private class Op(val kind: Char, val pos: Int, val newText: String?) {
        var tok: Tok? = null
    }

    private val tokens = mutableListOf<Tok>()
    private val runs = mutableListOf<ValueAnimator>()
    private var accent = 0
    private var ink = 0

    /** Morphs from [raw] to [cleaned]. Returns the total time in ms. */
    fun play(raw: String, cleaned: String, accent: Int, ink: Int, muted: Int): Long {
        cancel()
        this.accent = accent
        this.ink = ink
        val before = words(raw)
        tokens.clear()
        before.forEach { tokens += Tok(it, muted) }
        render()
        return animate(before, words(cleaned), LEAD_IN_MS)
    }

    /** Morphs whatever is showing now into [target]. Returns the total time in ms. */
    fun playFrom(target: String, accent: Int, ink: Int, muted: Int, leadMs: Long): Long {
        cancel()
        this.accent = accent
        this.ink = ink
        val before = tokens.map { it.text }
        tokens.clear()
        before.forEach { tokens += Tok(it, ink) }
        render()
        return animate(before, words(target), leadMs)
    }

    /**
     * Live text while you speak. Words that were already shown stay. Only the new words are added,
     * one at a time, each after a short random pause of 45 to 110 ms, and each fades in.
     * If the earlier words changed, those words are replaced at once and the rest fades in after them.
     */
    fun appendLive(target: String, accent: Int, ink: Int, muted: Int) {
        this.accent = accent
        this.ink = ink
        val now = words(target)
        val old = tokens.map { it.text }
        var same = 0
        while (same < old.size && same < now.size && old[same] == now[same]) same++
        runs.forEach { it.cancel() }
        runs.clear()
        while (tokens.size > same) tokens.removeAt(tokens.size - 1)
        render()
        var at = 0L
        for (k in same until now.size) {
            at += LIVE_GAP_MIN_MS + Random.nextLong(LIVE_GAP_RANGE_MS)
            val tok = Tok(now[k], ink)
            schedule(at, LIVE_FADE_MS,
                onStart = { tokens += tok; render() },
                onUpdate = { f -> tok.glow = 1f - f; render() },
                onEnd = { tok.glow = 0f; render() })
        }
    }

    /** Shows [target] at once, with no word-by-word change. Used for live updates while you speak. */
    fun showInstant(target: String, accent: Int, ink: Int, muted: Int) {
        cancel()
        this.accent = accent
        this.ink = ink
        tokens.clear()
        words(target).forEach { tokens += Tok(it, ink) }
        render()
    }

    fun cancel() {
        runs.forEach { it.cancel() }
        runs.clear()
    }

    private fun animate(before: List<String>, after: List<String>, leadMs: Long): Long {
        val ops = plan(before, after)
        val step = if (ops.isEmpty()) 0L else (TOTAL_MS / ops.size).coerceIn(MIN_STEP_MS, MAX_STEP_MS)
        var at = leadMs
        for (op in ops) {
            schedule(at, step, onStart = { begin(op) }, onUpdate = { f -> glow(op, f) }, onEnd = { settle(op) })
            at += step
        }
        schedule(at, 1L, onStart = {}, onUpdate = {}, onEnd = { finish(after) })
        return at + 200L
    }

    private fun schedule(delay: Long, length: Long, onStart: () -> Unit, onUpdate: (Float) -> Unit, onEnd: () -> Unit) {
        val run = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = length
            startDelay = delay
            addListener(object : AnimatorListenerAdapter() {
                override fun onAnimationStart(animation: Animator) = onStart()
                override fun onAnimationEnd(animation: Animator) = onEnd()
            })
            addUpdateListener { onUpdate(it.animatedFraction) }
        }
        runs += run
        run.start()
    }

    private fun begin(op: Op) {
        when (op.kind) {
            'r' -> tokens.getOrNull(op.pos)?.let { t ->
                t.text = op.newText.orEmpty()
                t.colour = accent
                t.glow = 1f
                op.tok = t
            }
            'd' -> tokens.getOrNull(op.pos)?.let { t ->
                t.colour = accent
                t.glow = 1f
                op.tok = t
            }
            'i' -> {
                val t = Tok(op.newText.orEmpty(), accent, 1f)
                tokens.add(op.pos.coerceAtMost(tokens.size), t)
                op.tok = t
            }
        }
        render()
    }

    private fun glow(op: Op, f: Float) {
        val t = op.tok ?: return
        t.glow = 1f - f
        t.colour = blend(accent, ink, f)
        render()
    }

    private fun settle(op: Op) {
        val t = op.tok ?: return
        if (op.kind == 'd') tokens.remove(t) else {
            t.colour = ink
            t.glow = 0f
        }
        render()
    }

    private fun finish(after: List<String>) {
        tokens.clear()
        after.forEach { tokens += Tok(it, ink) }
        render()
    }

    private fun render() {
        val sb = SpannableStringBuilder()
        tokens.forEachIndexed { i, t ->
            val afterBreak = i == 0 || tokens[i - 1].text == "\n"
            if (!afterBreak && t.text != "\n") sb.append(' ')
            val start = sb.length
            sb.append(t.text)
            val end = sb.length
            sb.setSpan(ForegroundColorSpan(t.colour), start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            if (t.glow > 0f) {
                val a = (t.glow * 0x66).toInt().coerceIn(0, 255)
                sb.setSpan(BackgroundColorSpan((a shl 24) or (accent and 0x00FFFFFF)), start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            }
        }
        view.text = sb
    }

    /** Words, with a "\n" token wherever the text has a line break, so lists keep their lines. */
    private fun words(s: String): List<String> = Regex("\\n|[^\\s]+").findAll(s.trim()).map { it.value }.toList()

    /** The edits from one word list to another, using a longest-common-subsequence table. */
    private fun plan(a: List<String>, b: List<String>): List<Op> {
        val n = a.size
        val m = b.size
        val lcs = Array(n + 1) { IntArray(m + 1) }
        for (i in n - 1 downTo 0) for (j in m - 1 downTo 0) {
            lcs[i][j] = if (a[i] == b[j]) lcs[i + 1][j + 1] + 1 else maxOf(lcs[i + 1][j], lcs[i][j + 1])
        }
        val ops = mutableListOf<Op>()
        var i = 0
        var j = 0
        var pos = 0
        while (i < n || j < m) {
            if (i < n && j < m && a[i] == b[j]) {
                i++
                j++
                pos++
                continue
            }
            if (j >= m || (i < n && lcs[i + 1][j] >= lcs[i][j + 1])) {
                ops += Op('d', pos, null)
                i++
            } else {
                val last = ops.lastOrNull()
                if (last != null && last.kind == 'd' && last.pos == pos) {
                    ops[ops.size - 1] = Op('r', pos, b[j])
                } else {
                    ops += Op('i', pos, b[j])
                }
                pos++
                j++
            }
        }
        return ops
    }

    private fun blend(a: Int, b: Int, t: Float): Int {
        fun channel(shift: Int): Int {
            val x = (a shr shift) and 0xFF
            val y = (b shr shift) and 0xFF
            return (x + (y - x) * t).toInt()
        }
        return Color.rgb(channel(16), channel(8), channel(0))
    }

    private companion object {
        const val LEAD_IN_MS = 500L
        const val LIVE_GAP_MIN_MS = 45L
        const val LIVE_GAP_RANGE_MS = 65L
        const val LIVE_FADE_MS = 180L
        const val TOTAL_MS = 3200L
        const val MIN_STEP_MS = 160L
        const val MAX_STEP_MS = 420L
    }
}
