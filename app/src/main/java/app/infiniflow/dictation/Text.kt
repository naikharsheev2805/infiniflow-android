package app.infiniflow.dictation

/**
 * Text helpers that work for every script. Java's letter check drops vowel signs in Hindi and
 * Gujarati (for example the "ा" in "का"), so word comparisons use these instead.
 */
object Text {

    /** True for punctuation marks, including the Hindi full stop "।". */
    fun isPunct(c: Char): Boolean = when (Character.getType(c).toByte()) {
        Character.CONNECTOR_PUNCTUATION, Character.DASH_PUNCTUATION, Character.START_PUNCTUATION,
        Character.END_PUNCTUATION, Character.INITIAL_QUOTE_PUNCTUATION, Character.FINAL_QUOTE_PUNCTUATION,
        Character.OTHER_PUNCTUATION -> true
        else -> false
    }

    /** Lowercase text with whitespace and punctuation removed. Keeps every letter and vowel sign. */
    fun core(s: String): String = buildString {
        for (c in s.lowercase()) {
            if (!c.isWhitespace() && !isPunct(c)) append(c)
        }
    }

    /** Words of the text, each reduced with [core]. */
    fun tokens(s: String): List<String> =
        s.split(Regex("\\s+")).map { core(it) }.filter { it.isNotEmpty() }

    /** How many characters are real content (not spaces or punctuation). */
    fun contentLength(s: String): Int = s.count { !it.isWhitespace() && !isPunct(it) }
}
