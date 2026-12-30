package app.infiniflow.dictation

import android.content.Context
import android.content.res.Configuration
import androidx.core.graphics.ColorUtils

/** One accent colour: its primary for the dark theme and for the light theme (ARGB). */
class Accent(val id: String, val label: String, val dark: Long, val light: Long)

/** A colour the user made and saved under a name. Its accent id is "custom:" followed by [id]. */
data class Preset(val id: String, val name: String, val argb: Int)

/** The app's colour and theme choices. The app icon is orange, so orange is the default. */
object Appearance {
    val accents = listOf(
        Accent("orange", "Orange", 0xFFF0A080, 0xFFB4502C),
        Accent("blue", "Blue", 0xFFA8C8FF, 0xFF2F5FB0),
        Accent("green", "Green", 0xFF9FD8A8, 0xFF2E6B3F),
        Accent("purple", "Purple", 0xFFD0BCFF, 0xFF6750A4),
        Accent("pink", "Pink", 0xFFFFB0CC, 0xFF9E2F5C),
    )

    /**
     * The accent for an id. Built-in ids are listed above. A colour the user made has the id "custom:<preset id>",
     * and its light and dark primaries are worked out from the colour they picked.
     */
    fun accent(id: String): Accent {
        if (id.startsWith("custom:")) {
            val p = presets().firstOrNull { "custom:${it.id}" == id } ?: return accents[0]
            val onDark = ColorUtils.blendARGB(p.argb, 0xFFFFFFFF.toInt(), 0.35f)
            val onLight = ColorUtils.blendARGB(p.argb, 0xFF000000.toInt(), 0.2f)
            return Accent(id, p.name, onDark.toLong() and 0xFFFFFFFFL, onLight.toLong() and 0xFFFFFFFFL)
        }
        return accents.firstOrNull { it.id == id } ?: accents[0]
    }

    /** The colours the user has saved, oldest first. Never throws: bad data reads as no presets. */
    fun presets(): List<Preset> = runCatching {
        val arr = org.json.JSONArray(Settings.customPresets)
        (0 until arr.length()).map { i ->
            val o = arr.getJSONObject(i)
            Preset(o.getString("id"), o.getString("name"), o.getInt("argb"))
        }
    }.getOrDefault(emptyList())

    private fun savePresets(list: List<Preset>) {
        val arr = org.json.JSONArray()
        list.forEach { p -> arr.put(org.json.JSONObject().put("id", p.id).put("name", p.name).put("argb", p.argb)) }
        Settings.customPresets = arr.toString()
    }

    /** Saves a new colour under [name], and returns it. */
    fun addPreset(name: String, argb: Int): Preset {
        val p = Preset(java.lang.Long.toString(System.currentTimeMillis(), 36), cleanName(name), argb)
        savePresets(presets() + p)
        return p
    }

    fun updatePreset(id: String, name: String, argb: Int) =
        savePresets(presets().map { if (it.id == id) it.copy(name = cleanName(name), argb = argb) else it })

    fun deletePreset(id: String) = savePresets(presets().filterNot { it.id == id })

    private fun cleanName(name: String): String = name.trim().ifEmpty { "My colour" }.take(24)

    /** Whether the app shows its dark theme, following the Settings choice (System, Light or Dark). */
    fun isDark(ctx: Context): Boolean = when {
        // Control Room is always dark, like a terminal.
        Settings.uiStyle == "control" -> true
        Settings.appearance == "light" -> false
        Settings.appearance == "dark" -> true
        else -> (ctx.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES
    }

    /** The accent's primary colour for the given theme, as an ARGB int. */
    fun primary(dark: Boolean, id: String): Int {
        val a = accent(id)
        return (if (dark) a.dark else a.light).toInt()
    }
}
