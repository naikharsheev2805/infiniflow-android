package app.infiniflow.dictation

/** The languages a user can dictate in. Several can be selected at once, for example Hindi and English. */
object Languages {
    /** [romanizable] is true when the language's script can be written in English letters. */
    data class Lang(val code: String, val name: String, val romanizable: Boolean)

    /** The codes are the ones the speech model understands. "auto" lets the model detect the language. */
    val all: List<Lang> = listOf(
        Lang("auto", "Auto-detect", false),
        Lang("en", "English", false),
        Lang("hi", "Hindi", true),
        Lang("gu", "Gujarati", true),
        Lang("mr", "Marathi", true),
        Lang("pa", "Punjabi", false),
        Lang("bn", "Bengali", false),
        Lang("ta", "Tamil", false),
        Lang("te", "Telugu", false),
        Lang("kn", "Kannada", false),
        Lang("ml", "Malayalam", false),
        Lang("ur", "Urdu", false),
        Lang("es", "Spanish", false),
        Lang("fr", "French", false),
        Lang("de", "German", false),
        Lang("ar", "Arabic", false)
    )

    fun name(code: String): String = all.firstOrNull { it.code == code }?.name ?: code

    /**
     * Selecting "auto" replaces everything else. Selecting a language removes "auto".
     * Deselecting the last language falls back to "auto".
     */
    fun toggle(current: Set<String>, code: String): Set<String> = when {
        code == "auto" -> if ("auto" in current) emptySet() else setOf("auto")
        code in current -> (current - code).ifEmpty { setOf("auto") }
        else -> (current - "auto") + code
    }

    /** A short label for the Settings row: "Auto-detect", or the selected names. */
    fun summary(codes: Set<String>): String =
        if (codes.isEmpty() || "auto" in codes) "Auto-detect"
        else codes.joinToString(", ") { name(it) }
}
