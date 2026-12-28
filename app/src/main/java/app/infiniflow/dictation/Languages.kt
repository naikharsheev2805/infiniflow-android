package app.infiniflow.dictation

/** The languages a user can dictate in. Several can be selected at once, for example Hindi and English. */
object Languages {
    /**
     * [romanizable] is true when the language's script can be written in English letters.
     * [scripts] are the writing systems the language uses. The text checker keeps only letters from these.
     */
    data class Lang(val code: String, val name: String, val romanizable: Boolean, val scripts: Set<Character.UnicodeScript>)

    private val LATIN = Character.UnicodeScript.LATIN

    private fun lang(code: String, name: String, vararg scripts: Character.UnicodeScript, romanizable: Boolean = false) =
        Lang(code, name, romanizable, if (scripts.isEmpty()) setOf(LATIN) else scripts.toSet())

    /**
     * The languages the speech models cover, minus the ones the text checker cannot judge reliably: languages
     * written in two scripts (Serbian, Azerbaijani, Kazakh, Uzbek, Sindhi) and Latin, which nobody dictates in.
     */
    private val known: List<Lang> = listOf(
        lang("en", "English"),
        lang("af", "Afrikaans"),
        lang("am", "Amharic", Character.UnicodeScript.ETHIOPIC),
        lang("ar", "Arabic", Character.UnicodeScript.ARABIC),
        lang("hy", "Armenian", Character.UnicodeScript.ARMENIAN),
        lang("as", "Assamese", Character.UnicodeScript.BENGALI),
        lang("ba", "Bashkir", Character.UnicodeScript.CYRILLIC),
        lang("eu", "Basque"),
        lang("be", "Belarusian", Character.UnicodeScript.CYRILLIC),
        lang("bn", "Bengali", Character.UnicodeScript.BENGALI),
        lang("bs", "Bosnian"),
        lang("br", "Breton"),
        lang("bg", "Bulgarian", Character.UnicodeScript.CYRILLIC),
        lang("my", "Burmese", Character.UnicodeScript.MYANMAR),
        lang("ca", "Catalan"),
        lang("yue", "Cantonese", Character.UnicodeScript.HAN),
        lang("zh", "Chinese", Character.UnicodeScript.HAN),
        lang("hr", "Croatian"),
        lang("cs", "Czech"),
        lang("da", "Danish"),
        lang("nl", "Dutch"),
        lang("et", "Estonian"),
        lang("fo", "Faroese"),
        lang("fi", "Finnish"),
        lang("fr", "French"),
        lang("gl", "Galician"),
        lang("ka", "Georgian", Character.UnicodeScript.GEORGIAN),
        lang("de", "German"),
        lang("el", "Greek", Character.UnicodeScript.GREEK),
        lang("gu", "Gujarati", Character.UnicodeScript.GUJARATI, romanizable = true),
        lang("ht", "Haitian Creole"),
        lang("ha", "Hausa"),
        lang("haw", "Hawaiian"),
        lang("he", "Hebrew", Character.UnicodeScript.HEBREW),
        lang("hi", "Hindi", Character.UnicodeScript.DEVANAGARI, romanizable = true),
        lang("hu", "Hungarian"),
        lang("is", "Icelandic"),
        lang("id", "Indonesian"),
        lang("it", "Italian"),
        lang("ja", "Japanese", Character.UnicodeScript.HAN, Character.UnicodeScript.HIRAGANA, Character.UnicodeScript.KATAKANA),
        lang("jw", "Javanese"),
        lang("kn", "Kannada", Character.UnicodeScript.KANNADA),
        lang("km", "Khmer", Character.UnicodeScript.KHMER),
        lang("ko", "Korean", Character.UnicodeScript.HANGUL),
        lang("lo", "Lao", Character.UnicodeScript.LAO),
        lang("lv", "Latvian"),
        lang("ln", "Lingala"),
        lang("lt", "Lithuanian"),
        lang("lb", "Luxembourgish"),
        lang("mk", "Macedonian", Character.UnicodeScript.CYRILLIC),
        lang("mg", "Malagasy"),
        lang("ms", "Malay"),
        lang("ml", "Malayalam", Character.UnicodeScript.MALAYALAM),
        lang("mt", "Maltese"),
        lang("mi", "Maori"),
        lang("mr", "Marathi", Character.UnicodeScript.DEVANAGARI, romanizable = true),
        lang("mn", "Mongolian", Character.UnicodeScript.CYRILLIC),
        lang("ne", "Nepali", Character.UnicodeScript.DEVANAGARI),
        lang("no", "Norwegian"),
        lang("nn", "Norwegian Nynorsk"),
        lang("oc", "Occitan"),
        lang("ps", "Pashto", Character.UnicodeScript.ARABIC),
        lang("fa", "Persian", Character.UnicodeScript.ARABIC),
        lang("pl", "Polish"),
        lang("pt", "Portuguese"),
        lang("pa", "Punjabi", Character.UnicodeScript.GURMUKHI),
        lang("ro", "Romanian"),
        lang("ru", "Russian", Character.UnicodeScript.CYRILLIC),
        lang("sa", "Sanskrit", Character.UnicodeScript.DEVANAGARI),
        lang("sn", "Shona"),
        lang("si", "Sinhala", Character.UnicodeScript.SINHALA),
        lang("sk", "Slovak"),
        lang("sl", "Slovenian"),
        lang("so", "Somali"),
        lang("es", "Spanish"),
        lang("su", "Sundanese"),
        lang("sw", "Swahili"),
        lang("sv", "Swedish"),
        lang("tl", "Tagalog"),
        lang("tg", "Tajik", Character.UnicodeScript.CYRILLIC),
        lang("ta", "Tamil", Character.UnicodeScript.TAMIL),
        lang("tt", "Tatar", Character.UnicodeScript.CYRILLIC),
        lang("te", "Telugu", Character.UnicodeScript.TELUGU),
        lang("th", "Thai", Character.UnicodeScript.THAI),
        lang("bo", "Tibetan", Character.UnicodeScript.TIBETAN),
        lang("tk", "Turkmen"),
        lang("tr", "Turkish"),
        lang("uk", "Ukrainian", Character.UnicodeScript.CYRILLIC),
        lang("ur", "Urdu", Character.UnicodeScript.ARABIC),
        lang("vi", "Vietnamese"),
        lang("cy", "Welsh"),
        lang("yi", "Yiddish", Character.UnicodeScript.HEBREW),
        lang("yo", "Yoruba"),
    )

    /** Everything the user can pick: Auto-detect first, then the languages by name. */
    val all: List<Lang> = listOf(Lang("auto", "Auto-detect", false, setOf(LATIN))) + known.sortedBy { it.name }

    fun name(code: String): String = all.firstOrNull { it.code == code }?.name ?: code

    /** The writing systems a language uses. Unknown codes count as Latin. */
    fun scriptsOf(code: String): Set<Character.UnicodeScript> = known.firstOrNull { it.code == code }?.scripts ?: setOf(LATIN)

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
