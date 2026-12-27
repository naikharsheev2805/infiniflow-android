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

    /** The writing systems each language uses. A word in another system is a misheard language. */
    private val scriptsFor: Map<String, Set<Character.UnicodeScript>> = mapOf(
        "en" to setOf(Character.UnicodeScript.LATIN),
        "hi" to setOf(Character.UnicodeScript.DEVANAGARI, Character.UnicodeScript.LATIN),
        "mr" to setOf(Character.UnicodeScript.DEVANAGARI, Character.UnicodeScript.LATIN),
        "gu" to setOf(Character.UnicodeScript.GUJARATI, Character.UnicodeScript.LATIN),
        "bn" to setOf(Character.UnicodeScript.BENGALI, Character.UnicodeScript.LATIN),
        "ta" to setOf(Character.UnicodeScript.TAMIL, Character.UnicodeScript.LATIN),
        "te" to setOf(Character.UnicodeScript.TELUGU, Character.UnicodeScript.LATIN),
        "pa" to setOf(Character.UnicodeScript.GURMUKHI, Character.UnicodeScript.LATIN),
        "ur" to setOf(Character.UnicodeScript.ARABIC, Character.UnicodeScript.LATIN),
        "ar" to setOf(Character.UnicodeScript.ARABIC, Character.UnicodeScript.LATIN),
        "ko" to setOf(Character.UnicodeScript.HANGUL, Character.UnicodeScript.LATIN),
        "ja" to setOf(Character.UnicodeScript.HIRAGANA, Character.UnicodeScript.KATAKANA, Character.UnicodeScript.HAN, Character.UnicodeScript.LATIN),
        "zh" to setOf(Character.UnicodeScript.HAN, Character.UnicodeScript.LATIN),
        "ru" to setOf(Character.UnicodeScript.CYRILLIC, Character.UnicodeScript.LATIN)
    )

    /** Every writing system the user picked. Latin is always allowed: English words and names are Latin. */
    fun allowedScripts(languages: Set<String>): Set<Character.UnicodeScript> {
        val set = mutableSetOf(Character.UnicodeScript.LATIN)
        languages.forEach { set += scriptsFor[it] ?: setOf(Character.UnicodeScript.LATIN) }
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
