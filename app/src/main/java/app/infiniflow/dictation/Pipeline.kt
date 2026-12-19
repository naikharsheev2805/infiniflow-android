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
    private val NEEDAI = Regex(
        """\b(actually|i mean|no wait|scratch that|rather)\b|\b(one|first)\b.*\b(two|second)\b|मेरा मतलब|नहीं,|सॉरी|મારો મતલબ|ના,|સોરી""",
        RegexOption.IGNORE_CASE
    )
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
        val text = ins.trim().trimEnd('.', '!')
        TONE_CMD.find(text)?.groupValues?.get(1)?.lowercase()?.let { word ->
            val tone = TONE_WORDS[word] ?: return@let
            Prefs.tone = tone
            lastNote = "Tone set to ${tone.replaceFirstChar { it.uppercase() }}"
            return tone
        }
        val word = STYLE_CMD.find(text)?.groupValues?.get(1)?.lowercase() ?: return null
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
        fun tokens(t: String) = Text.tokens(t)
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
        .filter { it.code >= 0x20 && it != '"' && it != '\\' }.take(400)

    fun basic(input: String): String {
        // English filler words only make sense for English text.
        var s = if (languageOf(input) == "en") FILL.replace(input, "") else input
        s = Regex("""\s+([,.!?])""").replace(s, "\$1")
        s = Regex("""\s{2,}""").replace(s, " ").trim()
        if (s.isEmpty()) return s
        s = s.substring(0, 1).uppercase() + s.substring(1)
        val end = if (languageOf(input) in setOf("hi", "mr")) "।" else "."
        if (!Regex("""[.!?।]$""").containsMatchIn(s)) s += end
        return s
    }

    /**
     * Matches a term as a whole word in any script. Java's \\b does not count Hindi or Gujarati
     * vowel signs as word characters, so letter lookarounds are used instead.
     */
    private fun wholeWord(term: String, suffix: String = ""): Regex = Regex(
        "(?<![\\p{L}\\p{M}\\p{N}])" + Regex.escape(term) + "(?![\\p{L}\\p{M}\\p{N}])" + suffix,
        RegexOption.IGNORE_CASE
    )

    fun applyDict(text: String): String {
        var s = text
        for (d in Prefs.dict) {
            if (d.from.isEmpty()) continue
            s = wholeWord(d.from).replace(s) { d.to }
        }
        return s
    }

    fun applySnips(text: String): String {
        var s = text
        for (n in Prefs.snips) {
            if (n.from.isEmpty()) continue
            s = wholeWord(n.from, "[.!]?").replace(s) { n.to }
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


    private val LANG_NAMES = mapOf(
        "en" to "English", "hi" to "Hindi", "gu" to "Gujarati", "mr" to "Marathi", "bn" to "Bengali",
        "pa" to "Punjabi", "ta" to "Tamil", "te" to "Telugu", "kn" to "Kannada", "ml" to "Malayalam",
        "ur" to "Urdu", "ar" to "Arabic"
    )

    private val SCRIPT_RANGES = listOf(
        "hi" to (0x0900..0x097F), "bn" to (0x0980..0x09FF), "pa" to (0x0A00..0x0A7F),
        "gu" to (0x0A80..0x0AFF), "ta" to (0x0B80..0x0BFF), "te" to (0x0C00..0x0C7F),
        "kn" to (0x0C80..0x0CFF), "ml" to (0x0D00..0x0D7F), "ar" to (0x0600..0x06FF)
    )

    /**
     * The language of the text. Native-script letters are counted against Latin letters:
     * if a native script is the majority, that language is used; otherwise the text is English.
     */
    fun languageOf(text: String): String {
        val counts = mutableMapOf<String, Int>()
        var latin = 0
        for (ch in text) {
            if (!ch.isLetter()) continue
            val code = ch.code
            val native = SCRIPT_RANGES.firstOrNull { code in it.second }
            if (native != null) {
                counts[native.first] = (counts[native.first] ?: 0) + 1
            } else if (ch in 'A'..'Z' || ch in 'a'..'z' || ch in '\u00C0'..'\u024F') {
                latin++
            }
        }
        val top = counts.maxByOrNull { it.value } ?: return "en"
        if (top.value <= latin) return "en"
        // Urdu is written in the Arabic script, so the chosen language tells the two apart.
        return if (top.key == "ar" && Prefs.lang == "ur") "ur" else top.key
    }

    private val HONORIFIC = setOf("hi", "gu", "mr", "bn", "pa", "ta", "te", "kn", "ml", "ur")

    /** Tells the cleanup model which language to keep, so it never translates. */
    private fun languageNote(text: String): String {
        val name = LANG_NAMES[languageOf(text)] ?: "English"
        return "The text is in $name. Write the result in $name, in its own script. Keep any English words in Latin letters exactly as spoken. Do not translate."
    }

    /** Respect level for the chosen tone, with the Hindi and Gujarati forms of address spelled out. */
    private fun toneInstruction(text: String): String {
        val honorific = languageOf(text) in HONORIFIC
        return when (Prefs.tone) {
            "respectful" -> if (honorific)
                "Use the respectful form of address and matching verb forms, as one writes to an elder or a superior (Hindi: आप; Gujarati: તમે)."
            else "Use a respectful, polite, formal tone."
            "casual" -> if (honorific)
                "Use the familiar, casual form of address with matching verb forms (Hindi: तुम; Gujarati: તું)."
            else "Use a relaxed, casual tone."
            else -> if (honorific)
                "Use the neutral, everyday form of address and verb forms, neither too formal nor too familiar."
            else "Use a neutral tone."
        }
    }

    private val TONE_CMD = Regex(
        "^(?:please\\s+)?(?:change|switch|set)\\s+(?:the\\s+)?(?:writing\\s+)?tone\\s+to\\s+(\\w+)",
        RegexOption.IGNORE_CASE
    )

    private val TONE_WORDS = mapOf(
        "respectful" to "respectful", "formal" to "respectful", "polite" to "respectful",
        "neutral" to "neutral", "casual" to "casual", "informal" to "casual", "friendly" to "casual"
    )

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
    private fun norm(s: String): String = Text.core(s)

    /** Whisper repeats the spelling hint (your wake word and dictionary) when the audio is quiet. */
    private fun isHintEcho(raw: String): Boolean {
        val vocab = (listOf(Prefs.wake) + Prefs.dict.map { it.to } + WAKE_VARIANTS)
            .map { norm(it) }.filter { it.isNotEmpty() }.toSet()
        return norm(raw) in vocab
    }

    fun isEmptySpeech(raw: String): Boolean {
        if (Text.contentLength(raw) < 2) return true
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
            val langSource = if (selected.isNotEmpty()) selected else ins
            val langLine = languageNote(langSource) + " " + toneInstruction(langSource)
            // "change the writing style to email" switches the style instead of rewriting text.
            styleCommand(ins)?.let { return Out("", false) }
            val prompt = if (selected.isNotEmpty())
                "You are a writing assistant inside a dictation app. Apply this spoken instruction to the selected text and return ONLY the rewritten text, nothing else.\nInstruction: $ins\nSelected text:\n\"\"\"$selected\"\"\"\n$langLine"
            else
                "You are a writing assistant inside a dictation app. Do what this spoken instruction asks and return ONLY the text to insert at the cursor, nothing else (no preamble, no quotes).\nInstruction: $ins\n$langLine"
            val out = ai(prompt, true) ?: return null
            return Out(out, false)
        }

        val vc = voiceCmds(raw)
        var s = applyDict(vc.s)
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
            val prompt = "$instr\n${languageNote(raw)}\n${toneInstruction(raw)}\nSpell these terms exactly: $terms.\nKeep any URLs or snippet text exactly as written. $SMART\nReturn ONLY the final text with no preamble, quotes or explanation.\nDictated text:\n\"\"\"$s\"\"\""
            val ai1 = ai(prompt, mode == "email" || mode == "custom")
            val polished = if (ai1 != null && !faithful(s, ai1)) {
                lastError = "the cleanup rewrote too much, so your words were kept"
                basic(s)
            } else {
                ai1 ?: basic(s)
            }
            out = applyDict(polished)
        }
        return Out(applySnips(fixTokens(out) + trail), vc.enter)
    }
}
