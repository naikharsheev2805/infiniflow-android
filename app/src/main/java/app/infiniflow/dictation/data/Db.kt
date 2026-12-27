package app.infiniflow.dictation.data

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper

data class Term(val id: Long, val canonical: String, val aliases: List<String>)
data class Snippet(val id: Long, val trigger: String, val text: String)
data class Correction(val from: String, val to: String, val count: Int)
data class HistoryItem(val id: Long, val time: Long, val raw: String, val cleaned: String, val style: String, val engine: String, val clip: String? = null)

/** One dictation, as used by the Insights screen. */
data class DictationStat(val time: Long, val words: Int, val secs: Double, val fixes: Int, val style: String, val engine: String)

/**
 * The local store: dictionary terms, snippets, learned corrections, history and stats.
 * Everything stays on the phone. Nothing here is ever uploaded.
 */
/** Tells the screens that history changed, so they redraw at once. */
object HistoryBus {
    private val count = kotlinx.coroutines.flow.MutableStateFlow(0)
    val version: kotlinx.coroutines.flow.StateFlow<Int> = count
    fun changed() { count.value = count.value + 1 }
}

class Db private constructor(c: Context) : SQLiteOpenHelper(c.applicationContext, "infiniflow.db", null, 4) {

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL("CREATE TABLE terms(id INTEGER PRIMARY KEY, canonical TEXT NOT NULL UNIQUE, aliases TEXT NOT NULL DEFAULT '')")
        db.execSQL("CREATE TABLE snippets(id INTEGER PRIMARY KEY, trigger TEXT NOT NULL UNIQUE, text TEXT NOT NULL)")
        db.execSQL("CREATE TABLE corrections(id INTEGER PRIMARY KEY, from_text TEXT NOT NULL, to_text TEXT NOT NULL, count INTEGER NOT NULL DEFAULT 1, UNIQUE(from_text, to_text))")
        db.execSQL("CREATE TABLE history(id INTEGER PRIMARY KEY, time INTEGER NOT NULL, raw TEXT NOT NULL, cleaned TEXT NOT NULL, style TEXT NOT NULL, engine TEXT NOT NULL, words INTEGER NOT NULL DEFAULT 0, secs REAL NOT NULL DEFAULT 0, fixes INTEGER NOT NULL DEFAULT 0, hidden INTEGER NOT NULL DEFAULT 0, clip TEXT)")
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        if (oldVersion < 3) db.execSQL("ALTER TABLE history ADD COLUMN hidden INTEGER NOT NULL DEFAULT 0")
        if (oldVersion < 4) db.execSQL("ALTER TABLE history ADD COLUMN clip TEXT")
        if (oldVersion < 2) {
            db.execSQL("ALTER TABLE history ADD COLUMN words INTEGER NOT NULL DEFAULT 0")
            db.execSQL("ALTER TABLE history ADD COLUMN secs REAL NOT NULL DEFAULT 0")
            db.execSQL("ALTER TABLE history ADD COLUMN fixes INTEGER NOT NULL DEFAULT 0")
        }
    }

    // ---- Dictionary terms: canonical spelling plus the ways speech recognition gets it wrong ----

    fun terms(): List<Term> = readableDatabase.rawQuery("SELECT id, canonical, aliases FROM terms ORDER BY canonical", null).use { c ->
        val out = mutableListOf<Term>()
        while (c.moveToNext()) {
            val aliases = c.getString(2).split("|").map { it.trim() }.filter { it.isNotEmpty() }
            out.add(Term(c.getLong(0), c.getString(1), aliases))
        }
        out
    }

    /** Replaces the whole dictionary. Input lines look like: `Canonical | alias one, alias two` */
    fun replaceTerms(lines: List<String>) {
        writableDatabase.beginTransaction()
        try {
            writableDatabase.delete("terms", null, null)
            for (line in lines) {
                val parts = line.split("|", limit = 2)
                val canonical = parts[0].trim()
                if (canonical.isEmpty()) continue
                val aliases = if (parts.size > 1) parts[1].split(",").map { it.trim() }.filter { it.isNotEmpty() } else emptyList()
                writableDatabase.insertWithOnConflict("terms", null, ContentValues().apply {
                    put("canonical", canonical)
                    put("aliases", aliases.joinToString("|"))
                }, SQLiteDatabase.CONFLICT_REPLACE)
            }
            writableDatabase.setTransactionSuccessful()
        } finally {
            writableDatabase.endTransaction()
        }
    }

    // ---- Snippets: a short trigger phrase that expands into longer text ----

    fun snippets(): List<Snippet> = readableDatabase.rawQuery("SELECT id, trigger, text FROM snippets ORDER BY length(trigger) DESC", null).use { c ->
        val out = mutableListOf<Snippet>()
        while (c.moveToNext()) out.add(Snippet(c.getLong(0), c.getString(1), c.getString(2)))
        out
    }

    /** Replaces all snippets. Input lines look like: `trigger phrase | expansion text` */
    fun replaceSnippets(lines: List<String>) {
        writableDatabase.beginTransaction()
        try {
            writableDatabase.delete("snippets", null, null)
            for (line in lines) {
                val parts = line.split("|", limit = 2)
                if (parts.size < 2) continue
                val trigger = parts[0].trim()
                val text = parts[1].trim()
                if (trigger.isEmpty() || text.isEmpty()) continue
                writableDatabase.insertWithOnConflict("snippets", null, ContentValues().apply {
                    put("trigger", trigger)
                    put("text", text)
                }, SQLiteDatabase.CONFLICT_REPLACE)
            }
            writableDatabase.setTransactionSuccessful()
        } finally {
            writableDatabase.endTransaction()
        }
    }

    // ---- Learned corrections: "you wrote X, you meant Y" from the user's explicit edits ----

    fun corrections(): List<Correction> = readableDatabase.rawQuery("SELECT from_text, to_text, count FROM corrections ORDER BY count DESC", null).use { c ->
        val out = mutableListOf<Correction>()
        while (c.moveToNext()) out.add(Correction(c.getString(0), c.getString(1), c.getInt(2)))
        out
    }

    fun addCorrection(from: String, to: String) {
        if (from.isBlank() || to.isBlank() || from == to) return
        writableDatabase.execSQL(
            "INSERT INTO corrections(from_text, to_text, count) VALUES(?, ?, 1) " +
                "ON CONFLICT(from_text, to_text) DO UPDATE SET count = count + 1",
            arrayOf(from, to)
        )
    }

    /** Saves the text the user corrected in the history. */
    fun updateCleaned(id: Long, cleaned: String) {
        writableDatabase.update("history", ContentValues().apply { put("cleaned", cleaned) }, "id = ?", arrayOf(id.toString()))
    }

    fun deleteCorrection(from: String, to: String) {
        writableDatabase.delete("corrections", "from_text = ? AND to_text = ?", arrayOf(from, to))
    }

    // ---- History: local only, can be switched off or cleared ----

    fun addHistory(time: Long, raw: String, cleaned: String, style: String, engine: String, words: Int, secs: Double, fixes: Int, clip: String? = null) {
        writableDatabase.insert("history", null, ContentValues().apply {
            put("time", time); put("raw", raw); put("cleaned", cleaned); put("style", style); put("engine", engine)
            put("words", words); put("secs", secs); put("fixes", fixes)
        })
        HistoryBus.changed()
    }

    fun history(limit: Int = 30): List<HistoryItem> = readableDatabase.rawQuery(
        "SELECT id, time, raw, cleaned, style, engine, clip FROM history WHERE hidden = 0 ORDER BY id DESC LIMIT ?", arrayOf(limit.toString())
    ).use { c ->
        val out = mutableListOf<HistoryItem>()
        while (c.moveToNext()) out.add(HistoryItem(c.getLong(0), c.getLong(1), c.getString(2), c.getString(3), c.getString(4), c.getString(5), c.getString(6)))
        out
    }

    /** Removes one dictation from history for good. */
    fun deleteHistory(id: Long) {
        HistoryBus.changed()
        // Hidden from history, but still counted in the stats, so the totals never drop.
        writableDatabase.execSQL("UPDATE history SET hidden = 1 WHERE id = ?", arrayOf<Any>(id))
    }

    /** Every stored dictation, for the Insights screen. */
    fun allStats(): List<DictationStat> = readableDatabase.rawQuery(
        "SELECT time, words, secs, fixes, style, engine FROM history ORDER BY time", null
    ).use { c ->
        val out = mutableListOf<DictationStat>()
        while (c.moveToNext()) out.add(DictationStat(c.getLong(0), c.getInt(1), c.getDouble(2), c.getInt(3), c.getString(4), c.getString(5)))
        out
    }

    fun clearHistory() {
        HistoryBus.changed()
        writableDatabase.execSQL("UPDATE history SET hidden = 1")
    }

    companion object {
        @Volatile private var instance: Db? = null
        fun get(c: Context): Db = instance ?: synchronized(this) {
            instance ?: Db(c).also { instance = it }
        }
    }
}
