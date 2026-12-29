package app.infiniflow.dictation

import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import android.content.res.Configuration
import app.infiniflow.dictation.ui.compose.Style

/**
 * The launcher icon follows the accent colour and the theme. Each accent has a dark and a light
 * activity-alias in the manifest, and only one is enabled at a time. The light icon is for Classic in
 * light mode; Control Room is always dark. Wallpaper has no icon of its own, so the current one stays.
 */
object LauncherIcon {
    private val colours = mapOf("orange" to "Orange", "blue" to "Blue", "green" to "Green", "purple" to "Purple", "pink" to "Pink")

    /** The alias that is enabled in the manifest, before any switch has been made. */
    private const val DEFAULT_ALIAS = "LauncherOrange"

    /** Call on a settings change, and on a cold start. Switches only when the icon really changes. */
    fun follow(c: Context) {
        runCatching {
            val app = c.applicationContext
            val colour = colours[Settings.accent] ?: return@runCatching
            val target = "Launcher" + colour + if (wantsLight(app)) "Light" else ""
            val pm = app.packageManager
            val pkg = app.packageName
            val base = LauncherIcon::class.java.name.substringBeforeLast('.')
            fun componentFor(alias: String) = ComponentName(pkg, "$base.$alias")

            val targetCn = componentFor(target)
            if (isOn(pm, targetCn, target)) return@runCatching
            // Turn the new icon on before turning the old one off, so the app always has a launcher icon.
            pm.setComponentEnabledSetting(targetCn, PackageManager.COMPONENT_ENABLED_STATE_ENABLED, PackageManager.DONT_KILL_APP)
            allAliases().filter { it != target }.forEach { alias ->
                val cn = componentFor(alias)
                if (isOn(pm, cn, alias)) {
                    pm.setComponentEnabledSetting(cn, PackageManager.COMPONENT_ENABLED_STATE_DISABLED, PackageManager.DONT_KILL_APP)
                }
            }
        }
    }

    /** Light icon only for Classic in light mode. Mirrors how the app decides its theme. */
    private fun wantsLight(c: Context): Boolean {
        if (Style.from(Settings.uiStyle) == Style.CONTROL_ROOM) return false
        return when (Settings.appearance) {
            "light" -> true
            "dark" -> false
            else -> (c.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) != Configuration.UI_MODE_NIGHT_YES
        }
    }

    private fun allAliases(): List<String> = colours.values.flatMap { listOf("Launcher$it", "Launcher${it}Light") }

    private fun isOn(pm: PackageManager, cn: ComponentName, alias: String): Boolean =
        when (pm.getComponentEnabledSetting(cn)) {
            PackageManager.COMPONENT_ENABLED_STATE_ENABLED -> true
            PackageManager.COMPONENT_ENABLED_STATE_DEFAULT -> alias == DEFAULT_ALIAS
            else -> false
        }
}
