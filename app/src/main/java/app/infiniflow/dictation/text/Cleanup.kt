package app.infiniflow.dictation.text

import app.infiniflow.dictation.data.Correction
import app.infiniflow.dictation.data.Snippet
import app.infiniflow.dictation.data.Term

/** Everything the rule-based cleanup needs, read from settings and the database once per dictation. */
data class CleanOptions(
    val style: String,               // casual, formal, notes, code
    val fillerLevel: String,         // off, light, full
    val spokenPunctuation: Boolean,
    val terms: List<Term>,
    val snippets: List<Snippet>,
    val corrections: List<Correction>
)

/**
 * Rule-based cleanup. It runs first and always, with no network needed.
 * Order: snippets, filler words, comma tidying, spoken punctuation, self-correction, repeated words,
 * dictionary, learned corrections, capitalisation and spacing, then style.
 *
 * A filler phrase is removed only when it is set off by commas or sits at the start of a sentence,
 * so "I like pizza", "well done team" and "do you know the answer" are left alone.
 */
object Cleanup {

    /**
     * Each phrase is recognised on its own and comes back with its own full stop or question mark. Joined, those
     * cut sentences in two. Before the model cleans the text, sentence punctuation is removed and the model puts it
     * back. Digits and decimals are kept, such as 9.30.
     */
    fun stripSentencePunctuation(t: String): String =
        t.replace(Regex("[.,!?;:\u2026\u0964]+(?=\\s|\\z)"), "").replace(Regex("\\s+"), " ").trim()

    // Sounds that are never words: removed at both levels.
    private val soundFillers = Regex("""(?i)(?<![\p{L}\p{N}])(um+|uh+|erm+|hmm+|er|ah+)(?![\p{L}\p{N}])[,]?\s*""")

    // Phrases removed at the "full" level when set off by commas.
    private val setOffPhrases = listOf(
        "you know", "I mean", "basically", "literally", "actually", "kind of", "sort of",
        "so yeah", "okay so", "ok so", "anyway", "well", "you see", "like"
    )

    // Of those, the ones that are fillers at the start of a sentence too.
    private val startOfSentencePhrases = listOf("you know", "I mean", "basically", "so yeah", "okay so", "ok so", "anyway", "you see")

    // "you know" after these words is a real question ("do you know", "if you know"), so it stays.
    private const val KEEP_AFTER = "(?<!\\b(?:do|did|don't|didn't|if|as|what|how|whether|who|where|when|why|that)\\s)"

    // Spoken punctuation commands. "period" is left out on purpose: people say it in ordinary sentences.
    private val punctuationMarks = mapOf(
        "new paragraph" to "\n\n",
        "next paragraph" to "\n\n",
        "new line" to "\n",
        "full stop" to ".",
        "question mark" to "?",
        "exclamation mark" to "!",
        "comma" to ",",
        "colon" to ":",
        "semicolon" to ";"
    )

    // Group 1: an opening quote. Group 3: the command. Group 5: a closing quote.
    private val punctuationRx = Regex(
        """(?i)(['"\u2018\u201C]?)(\s*)\b(""" +
            punctuationMarks.keys.sortedByDescending { it.length }.joinToString("|") { Regex.escape(it) } +
            """)\b(\s*)(['"\u2019\u201D]?)"""
    )

    // Words that say the command is being talked about, not given: "the word comma", "called semicolon".
    private val mentionWords = setOf("word", "words", "symbol", "symbols", "character", "sign", "called", "say", "spell", "spelled")
    // Words that make a command a noun instead: "the new line", "this comma".
    private val nounBefore = setOf("a", "an", "the", "this", "that", "my", "your", "our", "his", "her", "their")
    // Words that make a command a noun instead when they follow it: "new line of code", "comma separated".
    private val nounAfter = setOf("separated", "of", "in", "is", "was", "for", "with", "key", "symbol")

    /**
     * Decides, for each spoken command, whether to run it or keep it as words. The default is to run it.
     * - Quoted ('comma') or named after "word", "symbol" etc: the symbol is written inside single quotes: ','.
     * - Next to "the", "this", "of", "separated" etc: it is a noun, so the words stay as spoken.
     * - Otherwise the command runs: the symbol or line break is written.
     */
    private fun applySpokenPunctuation(t: String): String {
        val out = StringBuilder()
        var last = 0
        for (m in punctuationRx.findAll(t)) {
            val cmd = m.groupValues[3].lowercase()
            val mark = punctuationMarks[cmd] ?: continue
            val isNewline = mark.startsWith("\n")
            val quoted = m.groupValues[1].isNotEmpty() && m.groupValues[5].isNotEmpty()
            val before = t.substring(0, m.range.first).trim().split(Regex("\\s+")).filter { it.isNotEmpty() }.map { it.lowercase() }
            val after = t.substring(m.range.last + 1).trim().split(Regex("\\s+")).firstOrNull()?.lowercase() ?: ""
            val mention = before.takeLast(2).any { it in mentionWords }
            val noun = before.lastOrNull().orEmpty() in nounBefore || after in nounAfter

            out.append(t, last, m.range.first)
            last = m.range.last + 1
            when {
                // A newline cannot be shown inside quotes, so those keep the words.
                (quoted || mention) && isNewline -> out.append(m.value)
                quoted || mention -> {
                    if (out.isNotEmpty() && !out.last().isWhitespace()) out.append(' ')
                    out.append("'").append(mark).append("'")
                    if (last < t.length && !t[last].isWhitespace()) out.append(' ')
                }
                noun -> out.append(m.value)
                else -> out.append(if (isNewline) mark else "$mark ")
            }
        }
        out.append(t.substring(last))
        return out.toString()
    }

    // "meet Tuesday — no, Friday": the words before the dash are replaced by the words after "no".
    private val selfCorrectionRx = Regex(
        """([^,\u2014\u2013\-.!?\n]*?)\s*[,\u2014\u2013-]\s*(?:no|sorry|i mean)\s*,?\s+([^,\u2014\u2013\-.!?\n]+)""",
        RegexOption.IGNORE_CASE
    )

    // "the the best", "I I think": a word repeated straight after itself is kept once.
    // Only an exact double is a stutter. "blah blah blah" (three or more) is left alone.
    private val doubleRx = Regex("""(?i)\b(\p{L}+)\s+\1\b""")

    /**
     * Collapses an exact repeated word ("to to" becomes "to"). A run of three or more ("blah blah blah")
     * is left alone, because repetition there is usually deliberate.
     */
    fun collapseDoubles(t: String): String {
        val out = StringBuilder()
        var last = 0
        for (m in doubleRx.findAll(t)) {
            out.append(t, last, m.range.first)
            val word = m.groupValues[1]
            val next = Regex("""^\s+(\p{L}+)""").find(t.substring(m.range.last + 1))?.groupValues?.get(1)
            val partOfRun = next != null && next.equals(word, ignoreCase = true)
            out.append(if (partOfRun) m.value else word)
            last = m.range.last + 1
        }
        out.append(t, last, t.length)
        return out.toString()
    }

    private val trailingVague = Regex("""(?i)\s*,?\s*\bor (whatever|something|anything|something like that|stuff|things)\s*(?=[.!?]|$)""")

    fun run(raw: String, o: CleanOptions): String {
        var t = raw.trim()
        if (t.isEmpty()) return ""

        // 1. Snippets: whole-phrase triggers expand to their text.
        for (s in o.snippets) {
            t = wordRegex(s.trigger).replace(t) { s.text }
        }

        // 2. Filler words.
        if (o.fillerLevel != "off") {
            t = soundFillers.replace(t, "")
            if (o.fillerLevel == "full") {
                for (p in setOffPhrases) {
                    val esc = Regex.escape(p)
                    // "it was, you know, fine" -> "it was fine": both commas go with the filler.
                    t = Regex("""(?i),\s*$esc\s*,""").replace(t, " ")
                    // "I think you know we should" -> "I think we should", unless it is a question.
                    if (p == "you know") t = Regex("""(?i)$KEEP_AFTER$esc\s+(?=\p{L})""").replace(t, "")
                    // A filler at the start of a sentence: "Basically the plan". Only for the safe ones.
                    if (p in startOfSentencePhrases) {
                        t = Regex("""(?i)(?<=^|[.!?]\s)$esc\s+(?=\p{L})""").replace(t, "")
                    }
                    // A filler at the start of a sentence with a comma: "I mean, it's fine"
                    t = Regex("""(?i)(?<=^|[.!?]\s)$esc\s*,\s*""").replace(t, "")
                    // A filler at the end: "it was fine, you know."
                    t = Regex("""(?i),\s*$esc\s*(?=[.!?]|$)""").replace(t, "")
                }
                t = trailingVague.replace(t, "")
            }
        }

        // 3. Tidy commas left behind by removals: ", ," and " ,".
        t = t.replace(Regex(",\\s*,"), ",").replace(Regex("\\s+,"), ",").replace(Regex("\\s{2,}"), " ")

        // 4. Spoken punctuation commands.
        if (o.spokenPunctuation) t = applySpokenPunctuation(t)

        // 5. Self-correction.
        t = selfCorrectionRx.replace(t) { m ->
            val before = m.groupValues[1].trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
            val after = m.groupValues[2].trim()
            val afterWords = after.split(Regex("\\s+")).filter { it.isNotEmpty() }
            val keep = before.dropLast(minOf(afterWords.size, before.size))
            (keep + afterWords).joinToString(" ")
        }

        // 6. Repeated words.
        if (o.fillerLevel != "off") t = collapseDoubles(t)

        // 7. Dictionary: every alias becomes the canonical spelling, whole words only.
        for (term in o.terms) {
            for (alias in (term.aliases + term.canonical).distinct()) {
                if (alias.isEmpty()) continue
                t = wordRegex(alias).replace(t, Regex.escapeReplacement(term.canonical))
            }
        }

        // 8. Learned corrections, most frequent first.
        for (c in o.corrections) {
            t = wordRegex(c.from).replace(t, Regex.escapeReplacement(c.to))
        }

        // 9. Spacing and capitalisation (not for code).
        t = t.replace(Regex("[ \\t]+"), " ")
        t = t.replace(Regex(" +([,.!?;:])"), "$1")
        t = t.replace(Regex("^[,;:]\\s*"), "")
        t = t.replace(Regex(",\\s*([.!?])"), "$1")
        t = t.replace(Regex("([,.!?;:])(?=\\p{L})"), "$1 ")
        t = t.replace(Regex(" *\\n *"), "\n").trim()
        if (o.style != "code") {
            t = t.replace(Regex("(?<!\\p{L})i(?!\\p{L})"), "I")
            t = Regex("(^|[.!?]\\s+|\\n\\s*)(\\p{Ll})").replace(t) { it.groupValues[1] + it.groupValues[2].uppercase() }
        }

        // 10. Style: final punctuation depends on where the text is going.
        t = when (o.style) {
            "formal" -> if (t.isNotEmpty() && t.last() !in ".!?") "$t." else t
            "casual" -> if (t.endsWith(".") && !t.endsWith("..")) t.dropLast(1) else t
            else -> t
        }
        return t
    }

    /** Whole-word, case-insensitive match. Letters and digits on either side block the match. */
    private fun wordRegex(phrase: String): Regex =
        Regex("(?i)(?<![\\p{L}\\p{N}])${Regex.escape(phrase)}(?![\\p{L}\\p{N}])")

    private val wordSplit = Regex("[^\\p{L}\\p{N}]+")

    private val ordinalRx = Regex(
        """(?i)\b(first|second|third|fourth|fifth|sixth|seventh|eighth|ninth|tenth|finally|lastly)\b,?\s+"""
    )

    /** Lists first, then paragraph breaks. */
    fun format(text: String): String = paragraphs(listify(bullets(pausesToCommas(text))))

    private val pauseMarks = Regex("\\s*(\\.{2,}|\u2026)\\s*")

    /**
     * A pause while the speaker frames a sentence is not a paragraph break. The model often writes it as "..." or
     * an ellipsis, so those become a comma before any paragraph rule runs.
     */
    fun pausesToCommas(text: String): String = pauseMarks.replace(text, ", ")

    private val bulletLead = Regex("(?i)\\b(need|needs|bring|brings|take|takes|buy|get|gets|include|includes|including|require|requires|pack|packing|materials?|items?|things?|supplies)\\b")
    private val bulletSplit = Regex("\\s*,\\s*(?:and\\s+|or\\s+)?|\\s+and\\s+|\\s+or\\s+")
    private val bulletDeterminer = Regex("(?i)^(a|an|the|some|my|your|our|any|one|two|three)\\s+")

    /**
     * Turns three or more things the speaker lists into a bullet list. Bullets are plain "•" characters,
     * so every text field shows them. Two things stay in the sentence.
     */
    fun bullets(text: String): String = text.split("\n").joinToString("\n") { line ->
        if (line.isBlank() || listLine.containsMatchIn(line)) line
        else Regex("(?<=[.!?])\\s+").split(line.trim()).joinToString(" ") { bulletSentence(it) }
    }

    private fun bulletSentence(sentence: String): String {
        val lead = bulletLead.findAll(sentence).lastOrNull() ?: return sentence
        val head = sentence.substring(0, lead.range.last + 1)
        val tail = sentence.substring(lead.range.last + 1).trim().trimStart(':', ',', ';', ' ').trimEnd('.', '!', '?')
        val items = mutableListOf<String>()
        for (raw in tail.split(bulletSplit)) {
            val item = raw.trim().trim(',', ';', ':').replace(bulletDeterminer, "").trim()
            if (item.isEmpty()) continue
            // A long piece is the speaker's aside, not an item, so the list ends there.
            if (item.split(" ").size > 4) break
            items += item
        }
        if (items.size < 3) return sentence
        return head.trimEnd(':', ',', ' ') + ":\n" + items.joinToString("\n") { "• $it" }
    }

    private val paragraphStart = Regex(
        "(?i)^(however|moreover|furthermore|additionally|in addition|on the other hand|in conclusion|that said)\\b,?\\s"
    )
    private val listLine = Regex("^(\\d+\\.\\s|•\\s)")
    private val sentenceSplit = Regex("(?<=[.!?])\\s+")
    private val contentWord = Regex("[\\p{L}]{4,}")

    /**
     * Context engine: decides where a new paragraph starts. A new paragraph starts when
     *  - a sentence opens with a link word that marks a new point ("Also,", "However,", "Similarly,"),
     *  - the topic shifts: the sentence shares almost no content words with the paragraph so far,
     *    and that paragraph already has at least two sentences,
     *  - the paragraph has grown long, about 80 words.
     * Numbered list lines are left alone.
     */
    fun paragraphs(text: String): String =
        text.split("\n").joinToString("\n") { line ->
            if (line.isBlank() || listLine.containsMatchIn(line)) line else paragraphLine(line)
        }

    private fun paragraphLine(line: String): String {
        val sentences = sentenceSplit.split(line.trim()).filter { it.isNotBlank() }
        if (sentences.size < 3) return line.trim()
        val paras = mutableListOf<MutableList<String>>()
        var words = 0
        for (s in sentences) {
            val count = s.trim().split(Regex("\\s+")).size
            val cur = paras.lastOrNull()
            if (cur == null) {
                paras += mutableListOf(s)
                words = count
                continue
            }
            // A break needs real length behind it, so short sentences stay together.
            val marker = paragraphStart.containsMatchIn(s) && words >= 45
            val shift = cur.size >= 3 && words >= 50 &&
                contentWord.findAll(s.lowercase()).count() >= 4 && overlapWith(cur, s) < 0.05f
            val long = words >= 90
            if (marker || shift || long) {
                paras += mutableListOf(s)
                words = count
            } else {
                cur += s
                words += count
            }
        }
        return paras.joinToString("\n\n") { it.joinToString(" ") }
    }

    /** Share of the sentence's content words already used in the paragraph so far. */
    private fun overlapWith(cur: List<String>, s: String): Float {
        val before = cur.flatMap { contentWord.findAll(it.lowercase()).map { m -> m.value } }.toSet()
        val now = contentWord.findAll(s.lowercase()).map { it.value }.toSet()
        if (now.isEmpty() || before.isEmpty()) return 1f
        return now.count { it in before }.toFloat() / now.size
    }

    /**
     * Turns spoken lists ("first ..., second ..., third ...") into a numbered list.
     * Needs "first" and at least one more ordinal, so a single "first" in a sentence is left alone.
     */
    fun listify(text: String): String {
        // "first" as in "my first time" is not a step. A list needs three steps in order.
        // "first of all", "second of all", "third of all" are ways of opening a point, not list steps.
        val transition = Regex("(?i)^\\s*of\\s+all\\b")
        val hits = ordinalRx.findAll(text).toList().filter { m ->
            val after = text.substring(m.range.last + 1)
            !transition.containsMatchIn(after) &&
                !(m.value.lowercase().startsWith("first") &&
                    Regex("(?i)^\\s*(time|thing|place|day|step|try)\\b").containsMatchIn(after))
        }
        if (hits.size < 3 || !hits.first().value.lowercase().startsWith("first")) return text
        val head = text.substring(0, hits.first().range.first).trimEnd()
        val sb = StringBuilder()
        if (head.isNotEmpty()) sb.append(head).append("\n")
        for ((i, m) in hits.withIndex()) {
            val end = if (i + 1 < hits.size) hits[i + 1].range.first else text.length
            val item = text.substring(m.range.last + 1, end).trim().trimEnd(',', ';').trim()
            if (item.isEmpty()) return text
            if (i > 0) sb.append("\n")
            sb.append("${i + 1}. ").append(item.replaceFirstChar { it.uppercase() })
        }
        return sb.toString()
    }

    /**
     * Checks a paraphrase. Sentences are rewritten, so only the basics are checked:
     * the text is not empty, it has not grown into an essay, and every number the speaker said is still there.
     */
    fun acceptParaphrase(raw: String, out: String, languages: Set<String>): Boolean {
        if (out.isBlank() || out.length > raw.length * 2 + 40) return false
        // A reply in a writing system the user did not pick is a translation or noise, never the dictation.
        if (!app.infiniflow.dictation.asr.TextGuard.fitsLanguages(out, languages)) return false
        val outNums = Regex("\\d+").findAll(out).map { it.value }.toSet()
        return Regex("\\d+").findAll(raw).all { it.value in outNums }
    }

    /**
     * Checks a cloud-polished text. Accept it only if it reuses the dictated words and does not grow much.
     * This stops a model from answering the speaker or adding content.
     */
    fun acceptPolish(raw: String, polished: String, languages: Set<String>): Boolean {
        val rawWords = raw.lowercase().split(wordSplit).filter { it.isNotEmpty() }.toSet()
        val words = polished.lowercase().split(wordSplit).filter { it.isNotEmpty() }
        if (words.isEmpty()) return false
        // A reply in a writing system the user did not pick is a translation or noise, never the dictation.
        if (!app.infiniflow.dictation.asr.TextGuard.fitsLanguages(polished, languages)) return false
        // As in the original: only invented words count against a reply. Removing filler is expected.
        val novel = words.count { it !in rawWords }
        return novel <= maxOf(2, words.size / 4) &&
            polished.length <= raw.length * 1.5 + 20
    }

    /**
     * For a user correction: pairs up words that were replaced, when both versions have the same word count.
     * Only those pairs are learned, so a rewritten sentence doesn't teach random swaps.
     */
    fun wordSubstitutions(before: String, after: String): List<Pair<String, String>> {
        val a = before.split(Regex("\\s+")).filter { it.isNotEmpty() }
        val b = after.split(Regex("\\s+")).filter { it.isNotEmpty() }
        if (a.isEmpty() || b.isEmpty()) return emptyList()
        // Align the two word lists (longest common subsequence). Each run of changed words becomes one correction,
        // so edits that add or remove words still teach the change they really made.
        val n = a.size
        val m = b.size
        val dp = Array(n + 1) { IntArray(m + 1) }
        for (i in n - 1 downTo 0) for (j in m - 1 downTo 0) {
            dp[i][j] = if (a[i] == b[j]) dp[i + 1][j + 1] + 1 else maxOf(dp[i + 1][j], dp[i][j + 1])
        }
        val out = mutableListOf<Pair<String, String>>()
        val oldRun = mutableListOf<String>()
        val newRun = mutableListOf<String>()
        fun flush() {
            if (oldRun.isNotEmpty() && newRun.isNotEmpty()) {
                val x = oldRun.joinToString(" ")
                val y = newRun.joinToString(" ")
                val xt = x.trim(',', '.', '!', '?')
                val yt = y.trim(',', '.', '!', '?')
                // Only the punctuation changed ("right." to "right?"): learn it with its punctuation.
                val pair = if (xt == yt) x to y else xt to yt
                if (pair.first.isNotEmpty() && pair.second.isNotEmpty() && pair.first != pair.second) out.add(pair)
            }
            oldRun.clear()
            newRun.clear()
        }
        var i = 0
        var j = 0
        while (i < n || j < m) {
            when {
                i < n && j < m && a[i] == b[j] -> { flush(); i++; j++ }
                j >= m || (i < n && dp[i + 1][j] >= dp[i][j + 1]) -> { oldRun.add(a[i]); i++ }
                else -> { newRun.add(b[j]); j++ }
            }
        }
        flush()
        return out
    }

    /**
     * How many words cleanup changed: words that were in the raw dictation but not in the result.
     * Uses the longest common run of words, so reordering a sentence does not count as a flood of fixes.
     */
    fun countFixes(raw: String, cleaned: String): Int {
        val a = raw.lowercase().split(wordSplit).filter { it.isNotEmpty() }
        val b = cleaned.lowercase().split(wordSplit).filter { it.isNotEmpty() }
        if (a.isEmpty()) return 0
        // Longest common subsequence, computed row by row.
        var prev = IntArray(b.size + 1)
        for (i in 1..a.size) {
            val cur = IntArray(b.size + 1)
            for (j in 1..b.size) {
                cur[j] = if (a[i - 1] == b[j - 1]) prev[j - 1] + 1 else maxOf(prev[j], cur[j - 1])
            }
            prev = cur
        }
        return a.size - prev[b.size]
    }
}
