package app.infiniflow.dictation.models

import android.content.Context
import okhttp3.OkHttpClient
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import java.util.concurrent.TimeUnit

/**
 * Downloads and checks offline model packs. Every file must match the SHA-256 in
 * assets/models/manifest.json, or it is deleted and the download fails.
 */
object ModelManager {
    /** Files a pack must have to run. The same names the Shruti pack uses. */
    val required = listOf("preprocess.onnx", "encode.onnx", "uncached_decode.onnx", "cached_decode.onnx", "tokens.txt")

    private val http = OkHttpClient.Builder()
        .connectTimeout(30, TimeUnit.SECONDS)
        .readTimeout(120, TimeUnit.SECONDS)
        .build()

    fun packDir(ctx: Context, pack: String): File = File(ctx.filesDir, "models/$pack")

    fun isInstalled(ctx: Context, pack: String): Boolean {
        val dir = packDir(ctx, pack)
        return required.all { File(dir, it).exists() }
    }

    fun manifest(ctx: Context): JSONObject =
        JSONObject(ctx.assets.open("models/manifest.json").bufferedReader().use { it.readText() })

    fun packNames(ctx: Context): List<String> {
        val packs = manifest(ctx).optJSONObject("packs") ?: return emptyList()
        val names = mutableListOf<String>()
        val keys = packs.keys()
        while (keys.hasNext()) names.add(keys.next())
        return names
    }

    /** Downloads every file of [pack]. [progress] receives short status lines for the UI. */
    fun download(ctx: Context, pack: String, progress: (String) -> Unit) {
        val files = manifest(ctx).optJSONObject("packs")?.optJSONObject(pack)?.optJSONArray("files")
            ?: throw IOException("Unknown pack: $pack")
        val dir = packDir(ctx, pack).apply { mkdirs() }

        for (i in 0 until files.length()) {
            val f = files.getJSONObject(i)
            val name = f.getString("name")
            val url = f.optString("url", "")
            val sha = f.optString("sha256", "")
            if (url.isBlank()) throw IOException("No download link for $name. Add it to assets/models/manifest.json.")
            if (sha.isBlank()) throw IOException("No checksum for $name. Refusing to download an unchecked file.")

            val target = File(dir, name)
            if (target.exists() && sha256(target).equals(sha, ignoreCase = true)) {
                progress("$name already here")
                continue
            }
            progress("Downloading $name (${i + 1}/${files.length()})")
            val tmp = File(dir, "$name.part")
            val req = okhttp3.Request.Builder().url(url).build()
            http.newCall(req).execute().use { r ->
                if (!r.isSuccessful) throw IOException("Download of $name failed (${r.code})")
                tmp.outputStream().use { out -> r.body?.byteStream()?.copyTo(out) ?: throw IOException("Empty file for $name") }
            }
            if (!sha256(tmp).equals(sha, ignoreCase = true)) {
                tmp.delete()
                throw IOException("Checksum mismatch for $name. The file was deleted.")
            }
            if (!tmp.renameTo(target)) throw IOException("Could not save $name")
        }
        progress(if (isInstalled(ctx, pack)) "Model ready" else "Some files are still missing")
    }

    fun sha256(f: File): String {
        val md = MessageDigest.getInstance("SHA-256")
        f.inputStream().use { input ->
            val buf = ByteArray(1 shl 16)
            while (true) {
                val n = input.read(buf)
                if (n <= 0) break
                md.update(buf, 0, n)
            }
        }
        return md.digest().joinToString("") { "%02x".format(it) }
    }
}
