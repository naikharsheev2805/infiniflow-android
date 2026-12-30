package app.infiniflow.dictation.text

/**
 * Developer mode. Spoken casing commands and symbol words become the text a programmer would type:
 * "camel case user id" gives userId, "open paren" gives (, "file dot kt" gives file.kt.
 * Only used when developer mode is on, so ordinary dictation keeps its words.
 */
object CodeSpeech {
    private val casing = Regex("(?i)\\b(camel|snake|pascal|kebab|constant) case ([\\p{L}\\p{N}]+(?: [\\p{L}\\p{N}]+){0,2})")

    private val symbols: List<Pair<Regex, String>> = listOf(
        "double equals" to "==", "equals sign" to "=", "equals" to "=",
        "open paren" to "(", "close paren" to ")", "open bracket" to "[", "close bracket" to "]",
        "open brace" to "{", "close brace" to "}", "open quote" to "\"", "close quote" to "\"",
        "underscore" to "_", "dot" to ".", "slash" to "/", "backslash" to "\\", "at sign" to "@",
        "semicolon" to ";", "colon" to ":", "arrow" to "->", "pipe" to "|", "ampersand" to "&", "hash" to "#"
    ).map { (word, sym) -> Regex("(?i)\\s*\\b${word}\\b\\s*") to sym }

    fun apply(text: String): String {
        var t = casing.replace(text) { m -> convert(m.groupValues[1].lowercase(), m.groupValues[2]) }
        // Each symbol word takes the spaces around it, so "user dot kt" becomes user.kt.
        for ((re, sym) in symbols) t = re.replace(t) { sym }
        return t
    }

    private fun convert(style: String, phrase: String): String {
        val words = phrase.trim().split(Regex("\\s+")).map { it.lowercase() }
        val capped = words.joinToString("") { w -> w.replaceFirstChar { it.uppercaseChar() } }
        return when (style) {
            "camel" -> words.first() + words.drop(1).joinToString("") { w -> w.replaceFirstChar { it.uppercaseChar() } }
            "pascal" -> capped
            "snake" -> words.joinToString("_")
            "kebab" -> words.joinToString("-")
            else -> words.joinToString("_").uppercase()
        }
    }
}
