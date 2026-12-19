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
    private val NEEDAI = Regex("""(actually|i mean|no wait|scratch that|rather)|(one|first).*(two|second)""", RegexOption.IGNORE_CASE)
    private val TAIL = Regex("""(\[\[N[PL]\]\]\s*)+$""")
    private val NP = Regex("""\s*\[\[NP\]\]\s*""")
    private val NL = Regex("""\s*\[\[NL\]\]\s*""")
    private val AFTER_NL = Regex("(\n)([a-z])")


    /** Note shown on screen when a command changes something instead of producing text. */
    @Volatile var lastNote: String? = null

    /** Ways the engine may hear the wake word, because the recognizer spells it differently each time. */
    private val WAKE_VARIANTS = listOf("InfiniFlow", "Infini Flow", "Infinity Flow", "Infinite Flow", "Infiniflow")

    /** Matches "Hey InfiniFlow", "Hey Infinity Flow", and the same with the user's own wake word. */
    fun wakeRegex(): Regex {
        val names = (WAKE_VARIANTS + Prefs.wake)
            .map { n -> n.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }.joinToString("\\s*") { Regex.escape(it) } }
            .filter { it.isNotEmpty() }
            .distinct()
        return Regex("^\\s*(hey|ok|okay),?\\s+(?:" + names.joinToString("|") + ")[,.!]?\\s*", RegexOption.IGNORE_CASE)
    }

    private val STYLE_CMD = Regex(
        "^(?:please\\s+)?(?:change|switch|set)\\s+(?:the\\s+)?(?:writing\\s+)?(?:style|mode)\\s+to\\s+(?:the\\s+)?(?:writing\\s+)?(?:style\\s+)?(\\w+)",
        RegexOption.IGNORE_CASE
    )

    private val STYLE_WORDS = mapOf(
        "clean" to "clean", "cleanup" to "clean", "email" to "email", "chat" to "chat",
        "prompt" to "prompt", "ai" to "prompt", "notes" to "notes", "note" to "notes",
        "custom" to "custom", "raw" to "raw"
    )

    /** Switches the style when the command asks for it. Returns the new style id, or null if it isn't a style command. */
    private fun styleCommand(ins: String): String? {
        val word = STYLE_CMD.find(ins.trim().trimEnd('.', '!'))?.groupValues?.get(1)?.lowercase() ?: return null
        val id = STYLE_WORDS[word] ?: return null
        Prefs.mode = id
        lastNote = "Style set to " + (MODES.keys.firstOrNull { it == id } ?: id).replaceFirstChar { it.uppercase() }
        return id
    }

    /**
     * Accepts a cleanup only if it mostly reuses the speaker's words. Corrections ("no, I mean...")
     * are allowed to change more, because that's the point of them.
     */
    private fun faithful(input: String, output: String): Boolean {
        if (NEEDAI.containsMatchIn(input)) return true
        fun tokens(t: String) = t.lowercase().split(Regex("\\s+")).map { it.filter { c -> c.isLetter() } }.filter { it.isNotEmpty() }
        val inWords = tokens(input).toSet()
        val outWords = tokens(output)
        if (outWords.isEmpty()) return false
        val novel = outWords.count { it !in inWords }
        return novel <= maxOf(2, outWords.size / 4)
    }

    fun words(s: String): Int = Regex("\\S+").findAll(s).count()

    /** Vocabulary hint sent to Whisper, as on desktop. */
    fun hint(): String = (listOf(Prefs.wake) + Prefs.dict.map { it.to })
        .filter { it.isNotBlank() }.distinct().joinToString(", ")
        .replace(Regex("""[^\w ,.\-]"""), "").take(400)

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

    /** Last cleanup error, shown on screen so a failed cleanup is never silent. */
    @Volatile var lastError: String? = null

    private fun ai(prompt: String, big: Boolean): String? = try {
        Groq.chat(prompt, big, Prefs.groqKey).also { lastError = null }
    } catch (e: Exception) {
        lastError = e.message ?: e.javaClass.simpleName
        null
    }

    /**
     * Full pipeline. [selected] is the text currently selected in the host app;
     * used only by Command Mode ("Hey InfiniFlow, make this formal").
     * Returns null only when Command Mode could not reach Groq.
     */
    /** Whisper returns filler like "Thank you." or just punctuation when nothing was said. Treat that as silence. */
    private fun norm(s: String): String = s.lowercase().filter { it.isLetter() }

    /** Whisper repeats the spelling hint (your wake word and dictionary) when the audio is quiet. */
    private fun isHintEcho(raw: String): Boolean {
        val vocab = (listOf(Prefs.wake) + Prefs.dict.map { it.to } + WAKE_VARIANTS)
            .map { norm(it) }.filter { it.isNotEmpty() }.toSet()
        return norm(raw) in vocab
    }

    fun isEmptySpeech(raw: String): Boolean {
        val letters = raw.count { it.isLetter() }
        if (letters < 2) return true
        if (isHintEcho(raw)) return true
        val norm = raw.lowercase().trim().trimEnd('.', '!', '?', ',')
        return norm in setOf("thank you", "thanks for watching", "thank you for watching", "you", "bye", "bye bye")
    }

    fun run(raw: String, selected: String): Out? {
        lastError = null
        if (isEmptySpeech(raw)) {
            lastNote = "Nothing heard"
            return Out("", false)
        }
        lastNote = null
        val wakeRx = wakeRegex()
        if (wakeRx.containsMatchIn(raw)) {
            val ins = wakeRx.replaceFirst(raw, "")
            // "change the writing style to email" switches the style instead of rewriting text.
            styleCommand(ins)?.let { return Out("", false) }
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
            val ai1 = ai(prompt, mode == "email" || mode == "custom")
            val polished = if (ai1 != null && !faithful(s, ai1)) {
                lastError = "the cleanup rewrote too much, so your words were kept"
                basic(s)
            } else {
                ai1 ?: basic(s)
            }
            out = applyDict(polished)
        }
        return Out(fixTokens(out) + trail, vc.enter)
    }
}
