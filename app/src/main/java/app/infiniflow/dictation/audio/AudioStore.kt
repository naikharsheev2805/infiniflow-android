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
        return try {
            val rows = JSONArray(f.readText())
            MutableList(rows.length()) { i ->
                val o = rows.getJSONObject(i)
                Clip(o.getString("id"), o.getLong("createdMs"), o.getDouble("seconds"), o.getBoolean("pending"))
            }
        } catch (e: Exception) {
            // A damaged index must not crash the Home screen. The audio files stay on disk.
            mutableListOf()
        }
    }

    private fun write(ctx: Context, list: List<Clip>) {
        val rows = JSONArray()
        list.forEach { c ->
            rows.put(JSONObject().put("id", c.id).put("createdMs", c.createdMs).put("seconds", c.seconds).put("pending", c.pending))
        }
        // Written to a temporary file first, so a crash mid-write cannot leave a half-written index.
        val tmp = File(index(ctx).parentFile, "index.json.tmp")
        tmp.writeText(rows.toString())
        if (!tmp.renameTo(index(ctx))) {
            index(ctx).delete()
            tmp.renameTo(index(ctx))
        }
    }

    /** Saves a clip of 16 kHz speech. Returns the saved entry. */
    fun save(ctx: Context, samples: FloatArray, pending: Boolean, claim: Boolean = false): Clip = synchronized(lock) {
        val clip = Clip(UUID.randomUUID().toString(), System.currentTimeMillis(), samples.size / 16000.0, pending)
        file(ctx, clip.id).writeBytes(app.infiniflow.dictation.audio.Wav.fromSamples(samples))
        val list = read(ctx)
        list.add(clip)
        write(ctx, list)
        // A live dictation that claims the clip here is never picked up by the background sender.
        if (claim) synchronized(inFlight) { inFlight.add(clip.id) }
        clip
    }

    /** Takes a clip for one sender. False if another sender or a live dictation already has it. */
    fun claim(id: String): Boolean = synchronized(inFlight) { inFlight.add(id) }

    fun release(id: String) { synchronized(inFlight) { inFlight.remove(id) } }

    /** A waiting clip that has been sent, and whose audio is kept: it becomes a normal saved clip. */
    fun markKept(ctx: Context, id: String) = synchronized(lock) {
        write(ctx, read(ctx).map { if (it.id == id) it.copy(pending = false) else it }.toMutableList())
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
