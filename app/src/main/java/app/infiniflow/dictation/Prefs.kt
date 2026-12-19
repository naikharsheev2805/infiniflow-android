package app.infiniflow.dictation

import android.content.Context
import android.content.SharedPreferences
import org.json.JSONArray
import org.json.JSONObject

/** Dictionary entries (from -> to) and snippets (trigger -> text) share this shape. */
data class Rule(val from: String, val to: String)

data class Hist(
    val t: Long,
    val raw: String,
    val out: String,
    val words: Int,
    val secs: Double,
    val mode: String
)

/** Port of the desktop st.cfg / st.dict / st.snips / st.hist store. */
object Prefs {
    private lateinit var sp: SharedPreferences

    fun init(c: Context) {
        if (!::sp.isInitialized) sp = c.applicationContext.getSharedPreferences("infiniflow", Context.MODE_PRIVATE)
    }

    var groqKey: String
        get() = sp.getString("groqKey", "")!!
        set(v) { sp.edit().putString("groqKey", v.trim()).apply() }

    var lang: String
        get() = sp.getString("lang", "en")!!
        set(v) { sp.edit().putString("lang", v).apply() }

    var mode: String
        get() = sp.getString("mode", "clean")!!
        set(v) { sp.edit().putString("mode", v).apply() }

    var theme: String
        get() = sp.getString("theme", Themes.DEFAULT)!!
        set(v) { sp.edit().putString("theme", v).apply() }

    var ambient: Boolean
        get() = sp.getBoolean("ambient", false)
        set(v) { sp.edit().putBoolean("ambient", v).apply() }

    /** Island position from dragging, as insets from the bottom-right. -1 means automatic. */
    var islandX: Int
        get() = sp.getInt("islandX", -1)
        set(v) { sp.edit().putInt("islandX", v).apply() }

    var islandY: Int
        get() = sp.getInt("islandY", -1)
        set(v) { sp.edit().putInt("islandY", v).apply() }

    var aiClean: Boolean
        get() = sp.getBoolean("aiClean", true)
        set(v) { sp.edit().putBoolean("aiClean", v).apply() }

    var wake: String
        get() = sp.getString("wake", "InfiniFlow")!!
        set(v) { sp.edit().putString("wake", v.trim().ifEmpty { "InfiniFlow" }).apply() }

    /** Respectful, neutral, or casual. For Hindi and Gujarati this changes the form of address. */
    var tone: String
        get() = sp.getString("tone", "neutral")!!
        set(v) { sp.edit().putString("tone", v).apply() }

    var custom: String
        get() = sp.getString("custom", "Write like a confident founder: short sentences, no fluff.")!!
        set(v) { sp.edit().putString("custom", v).apply() }

    var dict: List<Rule>
        get() = readRules("dict")
        set(v) = writeRules("dict", v)

    var snips: List<Rule>
        get() = readRules("snips")
        set(v) = writeRules("snips", v)

    var history: List<Hist>
        get() = readArr("hist").map {
            Hist(it.getLong("t"), it.getString("raw"), it.getString("out"),
                 it.getInt("words"), it.getDouble("secs"), it.getString("mode"))
        }
        set(v) = writeArr("hist", v.take(200).map {
            JSONObject().put("t", it.t).put("raw", it.raw).put("out", it.out)
                .put("words", it.words).put("secs", it.secs).put("mode", it.mode)
        })

    fun addHistory(h: Hist) {
        history = listOf(h) + history
        Cloud.pushDictation(h)
    }

    /** Suggested fixes waiting for approval, and the ones you rejected. Stored on this phone only. */
    var pendingJson: String
        get() = sp.getString("pendingJson", "[]")!!
        set(v) { sp.edit().putString("pendingJson", v).apply() }

    var rejectedJson: String
        get() = sp.getString("rejectedJson", "[]")!!
        set(v) { sp.edit().putString("rejectedJson", v).apply() }

    /** Anonymous cloud session, stored on the phone. The access token expires, so it's refreshed. */
    var cloudAccess: String
        get() = sp.getString("cloudAccess", "")!!
        set(v) { sp.edit().putString("cloudAccess", v).apply() }

    var cloudRefresh: String
        get() = sp.getString("cloudRefresh", "")!!
        set(v) { sp.edit().putString("cloudRefresh", v).apply() }

    /** Email or phone the account is signed in with, and whether it has been verified. */
    var cloudContact: String
        get() = sp.getString("cloudContact", "")!!
        set(v) { sp.edit().putString("cloudContact", v).apply() }

    var cloudLinked: Boolean
        get() = sp.getBoolean("cloudLinked", false)
        set(v) { sp.edit().putBoolean("cloudLinked", v).apply() }

    var cloudUser: String
        get() = sp.getString("cloudUser", "")!!
        set(v) { sp.edit().putString("cloudUser", v).apply() }

    var cloudExpiry: Long
        get() = sp.getLong("cloudExpiry", 0L)
        set(v) { sp.edit().putLong("cloudExpiry", v).apply() }

    private fun readArr(k: String): List<JSONObject> {
        val a = JSONArray(sp.getString(k, "[]"))
        return (0 until a.length()).map { a.getJSONObject(it) }
    }

    private fun writeArr(k: String, items: List<JSONObject>) {
        sp.edit().putString(k, JSONArray(items).toString()).apply()
    }

    private fun readRules(k: String) = readArr(k).map { Rule(it.getString("from"), it.getString("to")) }

    private fun writeRules(k: String, v: List<Rule>) =
        writeArr(k, v.map { JSONObject().put("from", it.from).put("to", it.to) })
}
