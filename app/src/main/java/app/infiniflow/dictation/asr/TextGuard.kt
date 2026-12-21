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
}
