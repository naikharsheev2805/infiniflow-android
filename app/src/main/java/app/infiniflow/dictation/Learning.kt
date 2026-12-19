package app.infiniflow.dictation

import org.json.JSONArray
import org.json.JSONObject

/**
 * Learns word swaps from your edits to past dictations. Nothing is applied until you approve it
 * under Settings → Suggested fixes. Rejected swaps are remembered and never suggested again.
 */
object Learning {

    data class Suggestion(val from: String, val to: String, val count: Int)

    private fun norm(t: String) = t.lowercase().filter { it.isLetterOrDigit() }

    private fun tokens(s: String) = s.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }

    private fun clean(s: String) = s.trim().trim { !it.isLetterOrDigit() }

    /** Word-level swaps between the original text and the edited text. Only short, clear swaps are kept. */
    fun diff(before: String, after: String): List<Pair<String, String>> {
        val a = tokens(before)
        val b = tokens(after)
        val an = a.map { norm(it) }
        val bn = b.map { norm(it) }
        val n = a.size
        val m = b.size
        val lcs = Array(n + 1) { IntArray(m + 1) }
        for (i in n - 1 downTo 0) {
            for (j in m - 1 downTo 0) {
                lcs[i][j] = if (an[i].isNotEmpty() && an[i] == bn[j]) lcs[i + 1][j + 1]
                else maxOf(lcs[i + 1][j], lcs[i][j + 1])
            }
        }
        val result = mutableListOf<Pair<String, String>>()
        val removed = mutableListOf<String>()
        val added = mutableListOf<String>()
        fun flush() {
            if (removed.isNotEmpty() && added.isNotEmpty() && removed.size <= 3 && added.size <= 3) {
                result.add(clean(removed.joinToString(" ")) to clean(added.joinToString(" ")))
            }
            removed.clear()
            added.clear()
        }
        var i = 0
        var j = 0
        while (i < n || j < m) {
            if (i < n && j < m && an[i].isNotEmpty() && an[i] == bn[j]) {
                flush()
                i++
                j++
            } else if (j < m && (i >= n || lcs[i][j + 1] >= lcs[i + 1][j])) {
                added.add(b[j])
                j++
            } else {
                removed.add(a[i])
                i++
            }
        }
        flush()
        return result.filter {
            it.first.isNotBlank() && it.second.isNotBlank() &&
                it.first.lowercase() != it.second.lowercase()
        }
    }

    private fun key(from: String, to: String) = from.lowercase() + "\u0001" + to.lowercase()

    fun pending(): List<Suggestion> {
        val a = JSONArray(Prefs.pendingJson)
        return (0 until a.length()).map {
            val o = a.getJSONObject(it)
            Suggestion(o.getString("from"), o.getString("to"), o.getInt("count"))
        }
    }

    private fun savePending(list: List<Suggestion>) {
        Prefs.pendingJson = JSONArray(list.map {
            JSONObject().put("from", it.from).put("to", it.to).put("count", it.count)
        }).toString()
    }

    private fun rejectedKeys(): Set<String> {
        val a = JSONArray(Prefs.rejectedJson)
        return (0 until a.length()).map { a.getString(it) }.toSet()
    }

    /** Called when you save an edit to a past dictation. Only adds suggestions; changes nothing. */
    fun learnFrom(originalOutput: String, edited: String) {
        val known = Prefs.dict.map { key(it.from, it.to) }.toSet()
        val rejected = rejectedKeys()
        val list = pending().toMutableList()
        for ((from, to) in diff(originalOutput, edited)) {
            val k = key(from, to)
            if (k in known || k in rejected) continue
            val idx = list.indexOfFirst { key(it.from, it.to) == k }
            if (idx >= 0) list[idx] = list[idx].copy(count = list[idx].count + 1)
            else list.add(Suggestion(from, to, 1))
        }
        savePending(list.sortedByDescending { it.count }.take(50))
    }

    /** Adds the swap to your dictionary. It applies from now on, as whole words. */
    fun approve(s: Suggestion) {
        Prefs.dict = Prefs.dict + Rule(s.from, s.to)
        savePending(pending().filterNot { key(it.from, it.to) == key(s.from, s.to) })
        Cloud.pushLists()
    }

    /** Dismisses the swap for good. */
    fun reject(s: Suggestion) {
        val keys = JSONArray(Prefs.rejectedJson).put(key(s.from, s.to))
        Prefs.rejectedJson = keys.toString()
        savePending(pending().filterNot { key(it.from, it.to) == key(s.from, s.to) })
    }
}
