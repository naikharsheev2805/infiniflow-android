package app.infiniflow.dictation.text

import java.text.Normalizer

/**
 * Writes Hindi, Marathi and Gujarati words in English letters, the way people usually type them
 * (phonetic, casual spelling: "ghar", "raha", "hai"). Roman Hindi has no standard spelling, so the
 * most common words use one fixed spelling each. Other words are converted letter by letter, with
 * the silent vowel at the end of a word left out. English and anything else passes through unchanged.
 */
object Romanize {
    // Devanagari danda (U+0964, U+0965) is punctuation, so it is left out of a word.
    private val wordRx = Regex("[\\u0900-\\u0963\\u0966-\\u097F\\u0A80-\\u0AFF]+")

    // Consonants carry an inherent "a", unless a vowel sign or virama replaces it.
    private val consonants: Map<Char, String> = mapOf(
        // Devanagari
        'क' to "k", 'ख' to "kh", 'ग' to "g", 'घ' to "gh", 'ङ' to "n", 'च' to "ch", 'छ' to "chh", 'ज' to "j",
        'झ' to "jh", 'ञ' to "n", 'ट' to "t", 'ठ' to "th", 'ड' to "d", 'ढ' to "dh", 'ण' to "n", 'त' to "t",
        'थ' to "th", 'द' to "d", 'ध' to "dh", 'न' to "n", 'प' to "p", 'फ' to "ph", 'ब' to "b", 'भ' to "bh",
        'म' to "m", 'य' to "y", 'र' to "r", 'ल' to "l", 'व' to "v", 'श' to "sh", 'ष' to "sh", 'स' to "s", 'ह' to "h",
        '\u0958' to "q", '\u0959' to "kh", '\u095A' to "g", '\u095B' to "z", '\u095C' to "r", '\u095D' to "rh",
        '\u095E' to "f", '\u095F' to "y",
        // Gujarati
        'ક' to "k", 'ખ' to "kh", 'ગ' to "g", 'ઘ' to "gh", 'ઙ' to "n", 'ચ' to "ch", 'છ' to "chh", 'જ' to "j",
        'ઝ' to "jh", 'ઞ' to "n", 'ટ' to "t", 'ઠ' to "th", 'ડ' to "d", 'ઢ' to "dh", 'ણ' to "n", 'ત' to "t",
        'થ' to "th", 'દ' to "d", 'ધ' to "dh", 'ન' to "n", 'પ' to "p", 'ફ' to "ph", 'બ' to "b", 'ભ' to "bh",
        'મ' to "m", 'ય' to "y", 'ર' to "r", 'લ' to "l", 'ળ' to "l", 'વ' to "v", 'શ' to "sh", 'ષ' to "sh",
        'સ' to "s", 'હ' to "h"
    )

    // Vowels written on their own, at the start of a word.
    private val vowels: Map<Char, String> = mapOf(
        'अ' to "a", 'आ' to "aa", 'इ' to "i", 'ई' to "ee", 'उ' to "u", 'ऊ' to "oo", 'ए' to "ae", 'ऐ' to "ai", 'ओ' to "o", 'औ' to "au",
        'અ' to "a", 'આ' to "aa", 'ઇ' to "i", 'ઈ' to "ee", 'ઉ' to "u", 'ઊ' to "oo", 'ઋ' to "ri", 'એ' to "ae", 'ઐ' to "ai", 'ઓ' to "o", 'ઔ' to "au"
    )

    // Vowel signs, written after a consonant. They replace the inherent "a".
    private val matras: Map<Char, String> = mapOf(
        'ा' to "aa", 'ि' to "i", 'ी' to "ee", 'ु' to "u", 'ू' to "oo", 'े' to "e", 'ै' to "ai", 'ो' to "o", 'ौ' to "au",
        'ા' to "aa", 'િ' to "i", 'ી' to "ee", 'ુ' to "u", 'ૂ' to "oo", 'ૃ' to "ri", 'ે' to "e", 'ૈ' to "ai", 'ો' to "o", 'ૌ' to "au"
    )

    // Virama removes the inherent "a" (a consonant cluster such as "st").
    private val virama = setOf('\u094D', '\u0ACD')
    // Nasal marks (anusvara, chandrabindu) and visarga.
    private val nasal = setOf('\u0902', '\u0901', '\u0A82', '\u0A81')
    private val visarga = setOf('\u0903', '\u0A83')

    // Common words with one fixed spelling. Roman Hindi and Gujarati have no standard spelling,
    // so these are chosen to match what most people type.
    private val fixed: Map<String, String> = mapOf(
        "मैं" to "main", "मै" to "main", "में" to "mein", "मे" to "mein",
        "है" to "hai", "हैं" to "hain", "हूँ" to "hoon", "हूं" to "hoon", "हो" to "ho", "हों" to "hon",
        "था" to "tha", "थी" to "thi", "थे" to "the", "का" to "ka", "की" to "ki", "के" to "ke", "को" to "ko",
        "से" to "se", "पर" to "par", "और" to "aur", "या" to "ya", "नहीं" to "nahi", "नही" to "nahi",
        "हाँ" to "haan", "हां" to "haan", "क्या" to "kya", "ये" to "ye", "यह" to "yeh", "वो" to "woh",
        "वह" to "woh", "तो" to "to", "भी" to "bhi", "ही" to "hi", "कि" to "ki", "ठीक" to "theek",
        "अच्छा" to "accha", "बहुत" to "bahut", "अभी" to "abhi", "कल" to "kal", "आज" to "aaj", "ना" to "na",
        "हम" to "hum", "तुम" to "tum", "आप" to "aap", "मेरा" to "mera", "मेरी" to "meri", "मेरे" to "mere",
        "एक" to "ek", "એક" to "ek", "छे" to "che", "છે" to "che", "છું" to "chu", "છો" to "cho", "હું" to "hu", "અને" to "ane",
        "નથી" to "nathi", "શું" to "shu", "કેમ" to "kem", "થી" to "thi", "માટે" to "mate", "પણ" to "pan",
        "નો" to "no", "ની" to "ni", "નું" to "nu", "માં" to "ma", "તે" to "te", "એ" to "e", "કે" to "ke",
        "ના" to "na", "ને" to "ne"
    )

    /** Converts every Hindi, Marathi or Gujarati word in [text] to English letters. Other text is unchanged. */
    fun text(text: String): String {
        val normal = Normalizer.normalize(text, Normalizer.Form.NFC)
        // The Hindi full stop (।) becomes a normal full stop in English letters.
        return wordRx.replace(normal) { word(it.value) }.replace('\u0964', '.')
    }

    private fun word(w: String): String {
        fixed[w]?.let { return it }
        val out = StringBuilder()
        var pendingA = false // the last consonant still has its inherent "a"
        var afterVowel = false // the last sound written was a vowel
        var pendingAt = -1 // position of the consonant that still has its inherent "a"
        for ((i, ch) in w.withIndex()) {
            when {
                consonants.containsKey(ch) -> {
                    val dropMedial = pendingAt > 0 && i + 1 < w.length && matras.containsKey(w[i + 1])
                    if (pendingA && !dropMedial) out.append("a")
                    out.append(consonants.getValue(ch))
                    pendingA = true
                    pendingAt = i
                    afterVowel = false
                }
                matras.containsKey(ch) -> {
                    out.append(matras.getValue(ch))
                    pendingA = false
                    afterVowel = true
                }
                vowels.containsKey(ch) -> {
                    if (pendingA) out.append("a")
                    // ए after another vowel is a "y" glide: आए is "aaye", not "aaae".
                    if ((ch == 'ए' || ch == 'એ') && afterVowel) out.append("ye")
                    else out.append(vowels.getValue(ch))
                    pendingA = false
                    afterVowel = true
                }
                ch in virama -> { pendingA = false; afterVowel = false }
                ch in nasal -> {
                    if (pendingA) out.append("a")
                    out.append("n")
                    pendingA = false
                    afterVowel = false
                }
                ch in visarga -> {
                    if (pendingA) out.append("a")
                    out.append("h")
                    pendingA = false
                    afterVowel = false
                }
                else -> out.append(ch)
            }
        }
        // A consonant still waiting for its "a" at the end of the word is silent: "ghar", not "ghara".
        return out.toString()
    }
}
