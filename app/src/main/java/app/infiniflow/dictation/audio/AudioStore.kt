package app.infiniflow.dictation.audio

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.UUID

/**
 * Stores recorded clips as WAV files, with a small index beside them. Two kinds:
 *  - pending: the connection dropped. The clip is kept until it has been transcribed, then deleted.
 *  - kept: saved because "Save audio" is on. It stays until the user deletes it, and it can be played.
 * Nothing else reads these files, so the rules for when they go live in one place: here and in PendingAudio.
 */
object AudioStore {
    /** Clips a live dictation is still retrying. The background sender leaves these alone, so nothing is sent twice. */
    val inFlight: MutableSet<String> = java.util.Collections.synchronizedSet(HashSet())

    data class Clip(val id: String, val createdMs: Long, val seconds: Double, val pending: Boolean)

    private const val HEADER = 44
    private val lock = Any()

    private fun dir(ctx: Context): File = File(ctx.filesDir, "audio").apply { mkdirs() }
    private fun index(ctx: Context): File = File(dir(ctx), "index.json")
    fun file(ctx: Context, id: String): File = File(dir(ctx), "$id.wav")

    private fun read(ctx: Context): MutableList<Clip> {
        val f = index(ctx)
        if (!f.exists()) return mutableListOf()
        val rows = JSONArray(f.readText())
        return MutableList(rows.length()) { i ->
            val o = rows.getJSONObject(i)
            Clip(o.getString("id"), o.getLong("createdMs"), o.getDouble("seconds"), o.getBoolean("pending"))
        }
    }

    private fun write(ctx: Context, list: List<Clip>) {
        val rows = JSONArray()
        list.forEach { c ->
            rows.put(JSONObject().put("id", c.id).put("createdMs", c.createdMs).put("seconds", c.seconds).put("pending", c.pending))
        }
        index(ctx).writeText(rows.toString())
    }

    /** Saves a clip of 16 kHz speech. Returns the saved entry. */
    fun save(ctx: Context, samples: FloatArray, pending: Boolean): Clip = synchronized(lock) {
        val clip = Clip(UUID.randomUUID().toString(), System.currentTimeMillis(), samples.size / 16000.0, pending)
        file(ctx, clip.id).writeBytes(app.infiniflow.dictation.audio.Wav.fromSamples(samples))
        val list = read(ctx)
        list.add(clip)
        write(ctx, list)
        clip
    }

    /**
     * Once, after this build: deletes the saved clips that earlier builds made, which were one per pause.
     * Clips still waiting for the connection are kept, so no unsent speech is lost.
     */
    fun clearOldOnce(ctx: Context) {
        try {
            val p = ctx.applicationContext.getSharedPreferences("audio", Context.MODE_PRIVATE)
            if (p.getBoolean("fragments-cleared", false)) return
            all(ctx).filter { !it.pending }.forEach { remove(ctx, it.id) }
            p.edit().putBoolean("fragments-cleared", true).apply()
        } catch (_: Exception) {
        }
    }

    fun all(ctx: Context): List<Clip> = synchronized(lock) { read(ctx) }

    fun pending(ctx: Context): List<Clip> = all(ctx).filter { it.pending }

    /** Deletes a clip's file and its index entry. */
    fun remove(ctx: Context, id: String) = synchronized(lock) {
        file(ctx, id).delete()
        write(ctx, read(ctx).filterNot { it.id == id })
    }

    /** Reads a clip back as 16 kHz samples, or null if the file is missing or too short. */
    fun samples(ctx: Context, id: String): FloatArray? {
        val f = file(ctx, id)
        if (!f.exists()) return null
        val bytes = f.readBytes()
        if (bytes.size <= HEADER) return null
        val bb = ByteBuffer.wrap(bytes, HEADER, bytes.size - HEADER).order(ByteOrder.LITTLE_ENDIAN)
        return FloatArray((bytes.size - HEADER) / 2) { bb.short / 32768f }
    }
}
