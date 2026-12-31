package app.infiniflow.dictation

import android.content.Context
import app.infiniflow.dictation.asr.AsrRouter
import app.infiniflow.dictation.asr.GroqClient
import app.infiniflow.dictation.data.Db
import app.infiniflow.dictation.models.ModelManager
import app.infiniflow.dictation.text.CleanOptions
import app.infiniflow.dictation.text.Cleanup

/** One dictation from audio to final text: speech engine, rule cleanup, optional polish, history. */
object Dictation {

    data class Result(val raw: String, val cleaned: String)

    fun process(ctx: Context, samples: FloatArray, style: String): Result {
        val raw = AsrRouter.transcribe(ctx, samples, Settings.language).trim()
        return finish(ctx, raw, samples, style)
    }

    /** Cleanup, polish and history for text that has already been recognised. */
    /**
     * Cleanup, polish and history for text that has already been recognised.
     * [onStep] reports how many of the five stages are done: 1 analysing, 3 fillers and dictionary, 4 correcting, 5 finished.
     */
    fun finish(ctx: Context, raw: String, samples: FloatArray, style: String, clip: String? = null, onStep: (Int) -> Unit = {}): Result {
        if (raw.isEmpty()) return Result("", "")
        onStep(1)

        val db = Db.get(ctx)
        // The cloud model only runs when the chosen engine is "cloud". "rules" never sends the text anywhere.
        // "device" runs the on-device model when its pack is installed. "cloud" runs the Groq model.
        // Developer mode keeps the model out of it: code words must come out exactly as spoken.
        val devMode = Settings.devMode
        val deviceReady = !devMode && Settings.cleanupEngine == "device" && ModelManager.isInstalled(ctx, app.infiniflow.dictation.ai.LlmCleaner.pack())
        val polish = !devMode && (deviceReady || (Settings.cleanupEngine == "cloud" &&
            (Settings.llmCleanup || Settings.paraphrase) && GroqClient.validKey(Settings.groqKey)))

        // With a model cleanup, the phrases' own punctuation is removed so the model punctuates the whole text.
        val modelInput = if (polish) Cleanup.stripSentencePunctuation(raw) else raw

        // With context-aware polish on, the rules leave fillers alone: the model reads the whole sentence
        // and decides which words are really filler. Without it, the rules do the filler removal.
        fun rules(text: String, filler: String) = Cleanup.run(text, CleanOptions(
            style = style,
            fillerLevel = filler,
            spokenPunctuation = Settings.spokenPunctuation,
            terms = db.terms(),
            snippets = db.snippets(),
            corrections = db.corrections()
        ))

        var cleaned = rules(raw, if (polish) "off" else Settings.fillerLevel)
        onStep(3)
        var usedModel = false
        if (deviceReady && raw.isNotBlank()) {
            // Records what happened, so the Settings row can show it. A silent fallback hid the cause before.
            val attempt = runCatching { app.infiniflow.dictation.ai.LlmCleaner.clean(ctx, devicePrompt(modelInput)) }
            attempt.onFailure { e ->
                Settings.cleanupStatus = "Failed: ${e.javaClass.simpleName}: ${(e.message ?: "").take(160)}"
            }
            attempt.getOrNull()?.let { reply ->
                if (Cleanup.acceptPolish(modelInput, reply, Settings.languages)) {
                    cleaned = rules(reply, "off")
                    usedModel = true
                    Settings.cleanupStatus = "Used. Model reply: ${reply.take(200)}"
                } else {
                    Settings.cleanupStatus = "Rejected (failed the check). Model reply: ${reply.take(200)}"
                }
            }
        } else if (polish && raw.isNotBlank()) {
            try {
                if (Settings.paraphrase) {
                    // Paraphrase: the model rewrites the sentences; the check only keeps the numbers and length sane.
                    val rewritten = GroqClient.polish(paraphrasePrompt(modelInput), Settings.groqKey)
                    if (Cleanup.acceptParaphrase(modelInput, rewritten, Settings.languages)) {
                        cleaned = rules(rewritten, "off")
                        usedModel = true
                    }
                } else {
                    // The model reads the speaker's own words, as the original did. The rules then tidy its reply.
                    val polished = GroqClient.polish(polishPrompt(modelInput), Settings.groqKey)
                    if (Cleanup.acceptPolish(modelInput, polished, Settings.languages)) {
                        cleaned = rules(polished, "off")
                        usedModel = true
                    }
                }
            } catch (_: Exception) {
                // The model is optional. A failure falls back to the rules below.
            }
        }
        onStep(4)
        if (polish && !usedModel) cleaned = rules(raw, Settings.fillerLevel)
        cleaned = Cleanup.format(cleaned)
        if (devMode) cleaned = app.infiniflow.dictation.text.CodeSpeech.apply(cleaned)
        if (Settings.script == "roman") cleaned = app.infiniflow.dictation.text.Romanize.text(cleaned)

        if (Settings.keepHistory) {
            val words = cleaned.split(Regex("\\s+")).count { it.isNotBlank() }
            val secs = samples.size / 16000.0
            db.addHistory(
                System.currentTimeMillis(), raw, cleaned, style,
                if (Settings.engine == "offline") "offline" else "groq",
                words, secs, Cleanup.countFixes(raw, cleaned), clip
            )
        }
        app.infiniflow.dictation.widget.DictateWidget.refresh(ctx)
        onStep(5)
        return Result(raw, cleaned)
    }

    /** Quick rule-based cleanup for the live preview in the dot. No network. */
    fun preview(ctx: Context, raw: String): String {
        val db = Db.get(ctx)
        return Cleanup.format(Cleanup.run(raw, CleanOptions(
            style = styleFor(null),
            fillerLevel = Settings.fillerLevel,
            spokenPunctuation = Settings.spokenPunctuation,
            terms = db.terms(),
            snippets = db.snippets(),
            corrections = db.corrections()
        )))
    }

    /** Picks a writing style from the app being typed in, unless the user chose one. */
    fun styleFor(packageName: String?): String {
        val chosen = Settings.style
        if (chosen != "auto") return chosen
        val p = (packageName ?: "").lowercase()
        return when {
            listOf("android.gm", "mail", "outlook", "protonmail").any { p.contains(it) } -> "formal"
            listOf("whatsapp", "telegram", "messages", "instagram", "snapchat", "discord", "signal").any { p.contains(it) } -> "casual"
            listOf("termux", "vscode", "sublime", "jetbrains", "acode", "code").any { p.contains(it) } -> "code"
            else -> "notes"
        }
    }

    /** Sent to the model with the whole sentence. It decides word by word, from context, what is filler. */
    private fun paraphrasePrompt(text: String) = """You rewrite a transcript of someone speaking into clear, well-written text.

- Paraphrase each sentence in natural written language, in the same language and script as the text. Never translate. Remove filler words and false starts.
- Keep every fact, name, number, date and technical term exactly. Keep the speaker's meaning and the order of ideas.
- Add punctuation and capital letters. The text may have none.
- Start a new paragraph, with a blank line, wherever the topic or point changes.
- Write a numbered list only when the speaker clearly enumerates separate items, such as "three things: X, Y and Z". Never make a list from ordinal words used as transitions, such as "first of all", "second of all", "third of all", "firstly", "secondly" or "finally". Write those as ordinary sentences, keeping the words as spoken.
${slangRule()}- Never add, answer, or explain anything. Output only the rewritten text.

TEXT:
$text"""

    /**
     * Sent to the on-device model. It is much smaller than the cloud model, so it gets a short list of
     * plain rules rather than the long cloud prompt, which it cannot follow reliably.
     */
    private fun devicePrompt(text: String) = """Fix this dictated text. Rules:
1. Delete filler sounds such as um, uh and er, and repeated words.
2. When the speaker corrects themselves with words like "no sorry", "oh sorry", "no wait" or "I mean", delete the wrong part and keep only the correction.
3. Write times with numerals and a.m. or p.m., for example "one pm" or "1 p. M." becomes "1 p.m.".
4. Keep every other word, in the same language and script as the text. Never translate. Do not add, explain or reword anything.
5. Add punctuation and capital letters: full stops, commas, question marks, and a capital at the start of each sentence. The text may have none, so add it where the meaning needs it.
6. Output only the fixed text.

Text:
$text"""

    /** Tells the cloud model to keep slang and swear words, when the user has turned that on. */
    private fun slangRule(): String =
        if (Settings.keepSlang) "Keep every word the speaker said, including slang and swear words. Never censor, soften or remove them.\n" else ""

    private fun polishPrompt(text: String) = """You clean up a transcript of someone speaking. They are often explaining something, so their words usually carry meaning.

Remove only:
- sounds such as "um", "uh", "er", "hmm"
- false starts and repeated words ("the the", "I I think")
- verbal tics that add nothing in their sentence, such as "you know", "I mean", "basically", "like", "or whatever", "kind of", "sort of", when they are used as filler

Keep any word that carries meaning in its sentence, for example:
- "like" meaning "similar to", "for example", or "said"
- "you know" used as a real question
- "basically" or "actually" when it qualifies or contrasts a point
- "I mean" when it introduces what the speaker intends

${slangRule()}Apply these formatting habits where the context calls for them, and never reword anything else:
- When the speaker gives alternatives or a list of two status words, join them with a slash, for example "listening or working" becomes "listening/working".
- When the speaker describes a message, error or text to be shown, put it in double quotation marks and capitalise its first letter, for example "the error says connection failed" becomes the error says "Connection failed."
- Add brackets only around an aside the speaker clearly marks as one.
- Keep every word that carries meaning.
- Never shorten a sentence just because a shorter one says roughly the same. Keep emphasis, deliberate repetition, qualifiers such as "really", "maybe" and "genuinely", and conversational wording. Remove only filler sounds, accidental repetition, and abandoned phrases the speaker clearly corrected.
- Keep names, numbers, dates, URLs, acronyms and technical terms exactly as spoken. Never swap an unfamiliar word for a familiar one.
Never change names, numbers, technical terms, or the order of ideas. Keep the same language and script as the text, and never translate it. Never add, answer, or explain anything. Add punctuation and capitalisation where the meaning needs them, and fix spacing. The text may have no punctuation at all. Output only the cleaned text.

TEXT:
$text"""
}
