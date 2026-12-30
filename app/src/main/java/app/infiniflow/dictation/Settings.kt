package app.infiniflow.dictation

import android.content.Context
import android.content.SharedPreferences

/** All user settings, in one place. Every setting has a default, so a fresh install works. */
object Settings {
    private lateinit var sp: SharedPreferences

    fun init(c: Context) {
        if (!::sp.isInitialized) sp = c.applicationContext.getSharedPreferences("infiniflow", Context.MODE_PRIVATE)
        app.infiniflow.dictation.audio.MicIndicator.init(c)
        app.infiniflow.dictation.bubble.FlowLog.init(c)
    }

    private fun str(k: String, d: String) = sp.getString(k, d) ?: d
    private fun bool(k: String, d: Boolean) = sp.getBoolean(k, d)
    private fun put(k: String, v: String) = sp.edit().putString(k, v).apply()
    private fun putB(k: String, v: Boolean) = sp.edit().putBoolean(k, v).apply()

    /** Groq API key. Cloud engine and optional cleanup use it. Stored app-private, never backed up. */
    var groqKey: String
        get() = str("groqKey", "")
        set(v) = put("groqKey", v.trim())

    /** "cloud" = Groq Whisper, "offline" = on-device model pack. */
    var engine: String
        get() = str("engine", "cloud")
        set(v) = put("engine", v)

    /** Offline model pack folder name, see models/manifest.json. */
    var pack: String
        get() = str("pack", "whisper-small-en")
        set(v) = put("pack", v)

    /** "auto", "en" or "hi". Auto lets the engine decide. */
    /** Every language the user picked, such as "en" and "hi". "auto" means the speech model detects it. */
    var languages: Set<String>
        get() {
            val raw = if (sp.contains("languages")) str("languages", "") else str("language", "en")
            val set = raw.split(",").map { it.trim() }.filter { it.isNotEmpty() }.toSet()
            return if (set.isEmpty()) setOf("en") else set
        }
        set(v) = put("languages", v.joinToString(","))

    /**
     * The one code the speech engine is asked for. A single language is passed on. Auto, or several
     * languages, is "auto": the speech model then works out the language from the audio.
     */
    val language: String
        get() {
            val l = languages
            return if ("auto" in l || l.size > 1) "auto" else l.first()
        }

    /** What the on-device cleanup did last time, shown in Settings so a problem can be reported. */
    var cleanupStatus: String
        get() = str("cleanupStatus", "")
        set(v) = put("cleanupStatus", v)

    /** "native" writes Hindi, Marathi and Gujarati in their own script. "roman" writes them in English letters. */
    var script: String
        get() = str("script", "native")
        set(v) = put("script", v)

    /** "auto" picks a style from the app you are typing in. Otherwise: casual, formal, notes or code. */
    var style: String
        get() = str("style", "auto")
        set(v) = put("style", v)

    /** "off", "light" (um, uh, repeated words) or "full" (also you know, like, I mean, basically...). */
    var fillerLevel: String
        get() = str("fillerLevel", "full")
        set(v) = put("fillerLevel", v)

    var spokenPunctuation: Boolean
        get() = bool("spokenPunctuation", true)
        set(v) = putB("spokenPunctuation", v)

    /** Send the rule-cleaned text to a Groq model for polish. It only replaces the result if it keeps the same words. */
    /** "rules" = the built-in cleanup only: offline, instant, no internet. "cloud" = the cloud model also tidies it. */
    var cleanupEngine: String
        get() = str("cleanupEngine", "cloud")
        set(v) = put("cleanupEngine", v)

    /** Which on-device cleanup model is used: a cleanup pack name from the manifest. */
    var cleanupModel: String
        get() = str("cleanupModel", "gemma3-1b-it")
        set(v) = put("cleanupModel", v)

    var llmCleanup: Boolean
        get() = bool("llmCleanup", true)
        set(v) = putB("llmCleanup", v)

    /** When on, slang and swear words are kept exactly as spoken. When off, the cloud cleanup may drop them. */
    var keepSlang: Boolean
        get() = bool("keepSlang", false)
        set(v) = putB("keepSlang", v)

    /** When on, a cloud model rewrites the dictation in clear written language, keeping every fact. */
    var paraphrase: Boolean
        get() = bool("paraphrase", false)
        set(v) = putB("paraphrase", v)

    /** The accent: a system colour (blue, green...), a preset id, or "custom:#RRGGBB". Everything else is neutral. */
    var accent: String
        get() = str("accent", "orange")
        set(v) = put("accent", v)

    /** The colours the user has made, as JSON. Read and written through [Appearance.presets]. */
    var customPresets: String
        get() = str("customPresets", "[]")
        set(v) = put("customPresets", v)

    var keepHistory: Boolean
        get() = bool("keepHistory", true)
        set(v) = putB("keepHistory", v)

    /** FlowDot diameter in dp (10 to 44). */
    var dotSize: Int
        get() = sp.getInt("dotSize", 18)
        set(v) = sp.edit().putInt("dotSize", v).apply()

    /** When on, the flow ring follows the flow circle's size. When off, it has its own size. */
    var syncFlow: Boolean
        get() = sp.getBoolean("syncFlow", true)
        set(v) = sp.edit().putBoolean("syncFlow", v).apply()

    /** The flow ring's own size in dp, used only when the sync switch is off. */
    var ringSize: Int
        get() = sp.getInt("ringSize", 39)
        set(v) = sp.edit().putInt("ringSize", v).apply()

    /** FlowDot opacity in percent (20 to 100). */
    var dotOpacity: Int
        get() = sp.getInt("dotOpacity", 100)
        set(v) = sp.edit().putInt("dotOpacity", v).apply()

    /** Whether the user uses FlowDot at all. Off: it never appears anywhere. */
    var dotEnabled: Boolean
        get() = bool("dotEnabled", true)
        set(v) = putB("dotEnabled", v)

    /** The last visibility decision from the text-field check, for the status line. */
    var visCheck: String
        get() = str("visCheck", "No field check yet")
        set(v) = put("visCheck", v)

    /** What FlowDot last reported when it started: "Running", or the error that stopped it. */
    var dotStatus: String
        get() = str("dotStatus", "Not started yet")
        set(v) = put("dotStatus", v)

    /** When on, FlowDot follows the app's light or dark theme and the system accent colour. */
    var dotAmbient: Boolean
        get() = bool("dotAmbient", true)
        set(v) = putB("dotAmbient", v)

    /** System, Light or Dark. */
    /** Show FlowDot automatically when a text field has the cursor, and hide it shortly after. */
    var autoDot: Boolean
        get() = bool("autoDot", true)
        set(v) = putB("autoDot", v)

    /** Keep the audio of each dictation, so it can be played back from Home. Off: it is deleted once transcribed. */
    var keepAudio: Boolean
        get() = bool("keepAudio", false)
        set(v) = putB("keepAudio", v)

    /** When on, FlowDot stays visible all the time and ignores the text-field rule. */
    var dotAlways: Boolean
        get() = bool("dotAlways", false)
        set(v) = putB("dotAlways", v)

    /** The app's look: "classic", "original" or "voice". Separate from the dictation writing style. */
    /** Download new builds in the background as soon as they are found. Installing still waits for the user. */
    var autoDownloadUpdates: Boolean
        get() = sp.getBoolean("autoDownloadUpdates", false)
        set(v) = sp.edit().putBoolean("autoDownloadUpdates", v).apply()

    var uiStyle: String
        get() = str("uiStyle", "classic")
        set(v) = put("uiStyle", v)

    /** Speak each dictation aloud after it is inserted. */
    var readBack: Boolean
        get() = bool("readBack", false)
        set(v) = putB("readBack", v)

    /** Developer mode: spoken casing and symbols ("camel case user id", "open paren") become code. */
    var devMode: Boolean
        get() = bool("devMode", false)
        set(v) = putB("devMode", v)

    /** Show a button to set an alarm when a dictation says "remind me at ...". */
    /** Whether the intro has been shown. It plays once after sign-in, and again from the Tutorial tab. */
    var introSeen: Boolean
        get() = bool("introSeen", false)
        set(v) = putB("introSeen", v)

    var voiceAlarms: Boolean
        get() = bool("voiceAlarms", false)
        set(v) = putB("voiceAlarms", v)

    var appearance: String
        get() = str("appearance", "system")
        set(v) = put("appearance", v)
}
