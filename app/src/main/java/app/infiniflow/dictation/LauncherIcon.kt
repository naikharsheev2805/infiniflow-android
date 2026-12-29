package app.infiniflow.dictation

import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager

/**
 * The launcher icon follows the accent colour. Each accent has its own activity alias in the manifest,
 * and only one alias is enabled at a time. Wallpaper has no icon of its own, so the current one stays.
 */
object LauncherIcon {
    /** Accent id to the manifest alias name. */
    private val aliases = mapOf(
        "orange" to "LauncherOrange",
        "blue" to "LauncherBlue",
        "green" to "LauncherGreen",
        "purple" to "LauncherPurple",
        "pink" to "LauncherPink",
    )

    /** The alias that is enabled in the manifest, before any switch has been made. */
    private const val DEFAULT_ALIAS = "LauncherOrange"

    fun follow(c: Context, accent: String) {
        val target = aliases[accent] ?: return
        runCatching {
            val app = c.applicationContext
            val pm = app.packageManager
            val pkg = app.packageName
            val base = LauncherIcon::class.java.name.substringBeforeLast('.')
            fun componentFor(alias: String) = ComponentName(pkg, "$base.$alias")

            val targetCn = componentFor(target)
            if (isOn(pm, targetCn, target)) return@runCatching
            // Turn the new icon on before turning the old one off, so the app always has a launcher icon.
            pm.setComponentEnabledSetting(targetCn, PackageManager.COMPONENT_ENABLED_STATE_ENABLED, PackageManager.DONT_KILL_APP)
            aliases.values.filter { it != target }.forEach { alias ->
                val cn = componentFor(alias)
                if (isOn(pm, cn, alias)) {
                    pm.setComponentEnabledSetting(cn, PackageManager.COMPONENT_ENABLED_STATE_DISABLED, PackageManager.DONT_KILL_APP)
                }
            }
        }
    }

    private fun isOn(pm: PackageManager, cn: ComponentName, alias: String): Boolean =
        when (pm.getComponentEnabledSetting(cn)) {
            PackageManager.COMPONENT_ENABLED_STATE_ENABLED -> true
            PackageManager.COMPONENT_ENABLED_STATE_DEFAULT -> alias == DEFAULT_ALIAS
            else -> false
        }
}
