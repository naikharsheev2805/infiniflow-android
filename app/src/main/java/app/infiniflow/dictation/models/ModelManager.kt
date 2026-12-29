package app.infiniflow.dictation.models

import android.content.Context
import app.infiniflow.dictation.Settings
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
    /** Set by the Cancel button. Checked while files download. */
    @Volatile private var cancelRequested = false

    fun cancelDownload() {
        cancelRequested = true
    }

    /** The files a pack needs, from the manifest. */
    fun requiredFiles(ctx: Context, pack: String): List<String> {
        val arr = manifest(ctx).optJSONObject("packs")?.optJSONObject(pack)?.optJSONArray("files") ?: return emptyList()
        return (0 until arr.length()).map { arr.getJSONObject(it).getString("name") }
    }

    /** The name and short description a pack shows in Settings. */
    fun label(ctx: Context, pack: String): String =
        manifest(ctx).optJSONObject("packs")?.optJSONObject(pack)?.optString("label", pack) ?: pack

    /** The phone's total RAM in GB. Read from the system; needs no permission. */
    fun deviceRamGb(ctx: Context): Double {
        val am = ctx.getSystemService(android.app.ActivityManager::class.java)
        val info = android.app.ActivityManager.MemoryInfo()
        am.getMemoryInfo(info)
        return info.totalMem / 1_073_741_824.0
    }

    /** Shows the pack's size, its RAM need, and whether this phone has enough. */
    fun description(ctx: Context, pack: String): String {
        val entry = manifest(ctx).optJSONObject("packs")?.optJSONObject(pack) ?: return ""
        val base = entry.optString("description", "")
        val need = entry.optDouble("minRamGb", 0.0)
        if (need <= 0.0) return base
        val have = deviceRamGb(ctx)
        val fit = if (have + 0.3 >= need) "Your phone has about ${"%.1f".format(have)} GB, enough." else "Your phone has about ${"%.1f".format(have)} GB, which is below this model's need. It may be slow or fail."
        return "$base Needs about $need GB RAM. $fit"
    }

    private val http = OkHttpClient.Builder()
        .connectTimeout(30, TimeUnit.SECONDS)
        .readTimeout(120, TimeUnit.SECONDS)
        .build()

    fun packDir(ctx: Context, pack: String): File = File(ctx.filesDir, "models/$pack")

    fun isInstalled(ctx: Context, pack: String): Boolean {
        val dir = packDir(ctx, pack)
        val needed = requiredFiles(ctx, pack)
        return needed.isNotEmpty() && needed.all { File(dir, it).exists() }
    }

    fun manifest(ctx: Context): JSONObject =
        JSONObject(ctx.assets.open("models/manifest.json").bufferedReader().use { it.readText() })

    /** Speech packs (not the cleanup model) that are downloaded. */
    fun installedSpeechPacks(ctx: Context): List<String> =
        packNames(ctx).filter { !it.startsWith("gemma") && isInstalled(ctx, it) }

    /**
     * The on-device speech pack to use for these languages, or null if none fits.
     * A pack fits when it covers every selected language. The selected pack is preferred when it fits.
     */
    fun speechPackFor(ctx: Context, languages: Set<String>): String? {
        val fits = installedSpeechPacks(ctx).filter { covers(ctx, it, languages) }
        return fits.firstOrNull { it == Settings.pack } ?: fits.firstOrNull()
    }

    /**
     * True if [pack] can transcribe every language in [languages]. A pack with no language list in the
     * manifest covers all languages. Auto-detect needs such a pack, because it could be any language.
     */
    fun covers(ctx: Context, pack: String, languages: Set<String>): Boolean {
        val list = manifest(ctx).optJSONObject("packs")?.optJSONObject(pack)?.optJSONArray("languages")
            ?: return true
        val supported = (0 until list.length()).map { list.getString(it) }.toSet()
        val wanted = languages.ifEmpty { setOf("en") }
        if ("auto" in wanted) return false
        return wanted.all { it in supported }
    }

    fun packNames(ctx: Context): List<String> {
        val packs = manifest(ctx).optJSONObject("packs") ?: return emptyList()
        val names = mutableListOf<String>()
        val keys = packs.keys()
        while (keys.hasNext()) names.add(keys.next())
        return names
    }

    /** Downloads every file of [pack]. [progress] receives short status lines for the UI. */
    /** The pack currently downloading, or null. Deletion is refused while it is set. */
    @Volatile private var activePack: String? = null

    fun isDownloading(pack: String): Boolean = activePack == pack

    fun download(ctx: Context, pack: String, progress: (String) -> Unit) {
        activePack = pack
        try {
            downloadFiles(ctx, pack, progress)
        } finally {
            activePack = null
        }
    }

    private fun downloadFiles(ctx: Context, pack: String, progress: (String) -> Unit) {
        val files = manifest(ctx).optJSONObject("packs")?.optJSONObject(pack)?.optJSONArray("files")
            ?: throw IOException("Unknown pack: $pack")
        val dir = packDir(ctx, pack).apply { mkdirs() }
        cancelRequested = false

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
            val parts = f.optJSONArray("parts")
            if (parts != null) {
                // A large file is stored as parts: download each one, then join them in order.
                for (j in 0 until parts.length()) {
                    val part = parts.getJSONObject(j)
                    val partName = part.getString("name")
                    progress("Downloading $name, part ${j + 1} of ${parts.length()}")
                    fetchTo(part.getString("url"), part.optString("sha256", ""), File(dir, partName), partName)
                }
                tmp.outputStream().use { out ->
                    for (j in 0 until parts.length()) {
                        File(dir, parts.getJSONObject(j).getString("name")).inputStream().use { it.copyTo(out) }
                    }
                }
                for (j in 0 until parts.length()) File(dir, parts.getJSONObject(j).getString("name")).delete()
            } else {
                fetchTo(url, "", tmp, name)
            }
            if (!sha256(tmp).equals(sha, ignoreCase = true)) {
                tmp.delete()
                throw IOException("Checksum mismatch for $name. The file was deleted.")
            }
            if (!tmp.renameTo(target)) throw IOException("Could not save $name")
        }
        progress(if (isInstalled(ctx, pack)) "Model ready" else "Some files are still missing")
    }

    /** Downloads one file to [target]. If [sha] is given, the file is checked against it. */
    private fun fetchTo(url: String, sha: String, target: File, label: String) {
        if (sha.isNotBlank() && target.exists() && sha256(target).equals(sha, ignoreCase = true)) return
        val tmp = File(target.parentFile, "${target.name}.dl")
        val req = okhttp3.Request.Builder().url(url).build()
        http.newCall(req).execute().use { r ->
            if (!r.isSuccessful) throw IOException("Download of $label failed (${r.code})")
            val input = r.body?.byteStream() ?: throw IOException("Empty file for $label")
            input.use { inp ->
                tmp.outputStream().use { out ->
                    val buf = ByteArray(1 shl 16)
                    while (true) {
                        if (cancelRequested) {
                            tmp.delete()
                            throw IOException("Download cancelled")
                        }
                        val n = inp.read(buf)
                        if (n < 0) break
                        out.write(buf, 0, n)
                    }
                }
            }
        }
        if (sha.isNotBlank() && !sha256(tmp).equals(sha, ignoreCase = true)) {
            tmp.delete()
            throw IOException("Checksum mismatch for $label. The file was deleted.")
        }
        if (!tmp.renameTo(target)) throw IOException("Could not save $label")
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
