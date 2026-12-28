package app.infiniflow.dictation.asr

/**
 * Removes text the speech models invent from silence or noise: "thank you" and similar sign-offs,
 * and stray punctuation with no words in it.
 */
internal object TextGuard {
    /** Phrases the models make up from quiet audio. Dropped only when they are the whole utterance. */
    private val invented = setOf(
        "thankyou", "thankyouforwatching", "thanksforwatching", "thanksforlistening",
        "thankyouverymuch", "thanks", "subscribe", "pleasesubscribe", "bye", "byebye", "you"
    )

    fun clean(text: String): String {
        val trimmed = text.trim()
        if (trimmed.count { it.isLetter() } < 2) return ""
        val key = trimmed.filter { it.isLetter() }.lowercase()
        return if (key in invented) "" else trimmed
    }

    /**
     * Every writing system the user picked. Latin is always allowed: English words and names are Latin.
     * Auto-detect allows every writing system, so nothing is removed.
     */
    fun allowedScripts(languages: Set<String>): Set<Character.UnicodeScript> {
        if ("auto" in languages) return Character.UnicodeScript.values().toSet()
        val set = mutableSetOf(Character.UnicodeScript.LATIN)
        languages.forEach { set += app.infiniflow.dictation.Languages.scriptsOf(it) }
        return set
    }

    /** True if every letter in the text belongs to a writing system the user picked. */
    fun fitsLanguages(text: String, languages: Set<String>): Boolean {
        val allowed = allowedScripts(languages)
        return text.all { ch -> !ch.isLetter() || Character.UnicodeScript.of(ch.code) in allowed }
    }

    /** Removes letters from writing systems the user did not pick (for example Hangul when only English and Hindi are chosen). */
    fun stripForeign(text: String, languages: Set<String>): String {
        val allowed = allowedScripts(languages)
        return text.filter { ch -> !ch.isLetter() || Character.UnicodeScript.of(ch.code) in allowed }
            .replace(Regex("\\s{2,}"), " ").trim()
    }
}
