package app.infiniflow.dictation

/** Result of one dictation: the text to insert and whether to press Enter after. */
class Out(val text: String, val enter: Boolean)

/**
 * Port of the desktop text pipeline: filler removal, dictionary, snippets,
 * voice commands, modes, Command Mode and token fixing. Pure logic, no platform code.
 */
object Pipeline {
    val MODES: Map<String, String> = linkedMapOf(
        "clean" to "Clean up this dictated text: remove filler words (um, uh, like, you know), false starts and repetitions, fix punctuation, capitalization and obvious mis-hearings. Keep the speaker's wording, tone and meaning. If the speaker corrects themselves (\"no wait, I mean...\"), keep only the correction.",
        "email" to "Turn this dictated text into a polished, friendly, professional email body. Use short paragraphs. Keep every fact and request. Do not invent a subject, names or a signature that were not said.",
        "chat" to "Turn this dictated text into a short, casual chat message for Slack or a text. Lowercase is fine, no greeting or sign-off, keep it brief and natural.",
        "prompt" to "Turn this dictated text into a clear, well-structured prompt for an AI coding assistant. Keep every requirement, file name and technical term exactly. Use short paragraphs or a numbered list of steps where it helps. Do not add requirements that were not said.",
        "notes" to "Turn this dictated text into concise bullet-point notes using \"- \" bullets. Keep every fact, number, name and action item.",
        "custom" to "",
        "raw" to ""
    )

    private const val SMART = "Also: if the speaker corrects themselves (\"actually\", \"I mean\", \"no wait\", \"scratch that\"), keep only the corrected version. If they list things with number or sequence words (\"one … two …\", \"first … second …\"), format them as a numbered list with one item per line. Keep the tokens [[NL]] and [[NP]] exactly as written."

    private val FILL = Regex("""\b(um+|uh+|erm|uhm|you know|i mean|sort of|kind of)\b[,.]?\s*""", RegexOption.IGNORE_CASE)
    private val NEEDAI = Regex("""\b(actually|i mean|no wait|scratch that|rather)\b|\b(one|first)\b.*\b(two|second)\b""", RegexOption.IGNORE_CASE)
    private val TAIL = Regex("""(\[\[N[PL]\]\]\s*)+$""")
    private val NP = Regex("""\s*\[\[NP\]\]\s*""")
    private val NL = Regex("""\s*\[\[NL\]\]\s*""")
    private val AFTER_NL = Regex("(\n)([a-z])")

    fun words(s: String): Int = Regex("\\S+").findAll(s).count()

    /** Vocabulary hint sent to Whisper, as on desktop. */
    fun hint(): String = Prefs.dict.joinToString(", ") { it.to }
        .replace(Regex("[^\\w ,.\\-]"), "").take(400)

    fun basic(input: String): String {
        var s = FILL.replace(input, "")
        s = Regex("""\s+([,.!?])""").replace(s, "\$1")
        s = Regex("""\s{2,}""").replace(s, " ").trim()
        if (s.isEmpty()) return s
        s = s.substring(0, 1).uppercase() + s.substring(1)
        if (!Regex("""[.!?]$""").containsMatchIn(s)) s += "."
        return s
    }

    fun applyDict(text: String): String {
        var s = text
        for (d in Prefs.dict) {
            if (d.from.isEmpty()) continue
            s = Regex("\\b" + Regex.escape(d.from) + "\\b", RegexOption.IGNORE_CASE).replace(s) { d.to }
        }
        return s
    }

    fun applySnips(text: String): String {
        var s = text
        for (n in Prefs.snips) {
            if (n.from.isEmpty()) continue
            s = Regex("\\b" + Regex.escape(n.from) + "\\b[.!]?", RegexOption.IGNORE_CASE).replace(s) { n.to }
        }
        return s
    }

    private data class Vc(val s: String, val enter: Boolean)

    private fun voiceCmds(raw: String): Vc {
        var enter = false
        var s = Regex("""[\s,.]*\b(press|hit)\s+enter\b[\s.!]*$""", RegexOption.IGNORE_CASE).replace(raw) {
            enter = true
            ""
        }
        s = Regex("""[\s,.]*\bnew\s+paragraph\b[\s,.]*""", RegexOption.IGNORE_CASE).replace(s, " [[NP]] ")
        s = Regex("""[\s,.]*\b(new\s+line|next\s+line)\b[\s,.]*""", RegexOption.IGNORE_CASE).replace(s, " [[NL]] ")
        return Vc(s.trim(), enter)
    }

    private fun fixTokens(input: String): String {
        var s = NP.replace(input, "\n\n")
        s = NL.replace(s, "\n")
        s = AFTER_NL.replace(s) { it.groupValues[1] + it.groupValues[2].uppercase() }
        return s.trim()
    }

    private fun ai(prompt: String, big: Boolean): String? =
        try { Groq.chat(prompt, big, Prefs.groqKey) } catch (e: Exception) { null }

    /**
     * Full pipeline. [selected] is the text currently selected in the host app;
     * used only by Command Mode ("Hey InfiniFlow, make this formal").
     * Returns null only when Command Mode could not reach Groq.
     */
    fun run(raw: String, selected: String): Out? {
        val wakeRx = Regex(
            "^\\s*(hey|ok|okay),?\\s+" + Prefs.wake.replace(Regex("[^\\w]"), "") + "[,.!]?\\s*",
            RegexOption.IGNORE_CASE
        )
        if (wakeRx.containsMatchIn(raw)) {
            val ins = wakeRx.replaceFirst(raw, "")
            val prompt = if (selected.isNotEmpty())
                "You are a writing assistant inside a dictation app. Apply this spoken instruction to the selected text and return ONLY the rewritten text, nothing else.\nInstruction: $ins\nSelected text:\n\"\"\"$selected\"\"\""
            else
                "You are a writing assistant inside a dictation app. Do what this spoken instruction asks and return ONLY the text to insert at the cursor, nothing else (no preamble, no quotes).\nInstruction: $ins"
            val out = ai(prompt, true) ?: return null
            return Out(out, false)
        }

        val vc = voiceCmds(raw)
        var s = applySnips(applyDict(vc.s))
        var trail = ""
        s = TAIL.replace(s) { m ->
            trail = if (m.value.contains("NP")) "\n\n" else "\n"
            ""
        }

        val mode = Prefs.mode
        val out: String
        if (mode == "raw" || !Prefs.aiClean || (mode == "clean" && words(s) < 7 && !NEEDAI.containsMatchIn(s))) {
            out = if (mode == "raw") s else basic(s)
        } else {
            val instr = if (mode == "custom") Prefs.custom else (MODES[mode] ?: "")
            val terms = Prefs.dict.map { it.to }.filter { it.isNotEmpty() }.joinToString(", ").ifEmpty { "(none)" }
            val prompt = "$instr\nSpell these terms exactly: $terms.\nKeep any URLs or snippet text exactly as written. $SMART\nReturn ONLY the final text with no preamble, quotes or explanation.\nDictated text:\n\"\"\"$s\"\"\""
            val polished = ai(prompt, mode == "email" || mode == "custom") ?: basic(s)
            out = applyDict(polished)
        }
        return Out(fixTokens(out) + trail, vc.enter)
    }
}
