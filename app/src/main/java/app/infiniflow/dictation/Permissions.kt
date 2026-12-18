package app.infiniflow.dictation

import android.Manifest
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings

/** One place for every permission check and the intent that opens its settings page. */
object Perms {
    fun mic(c: Context) =
        c.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED

    fun overlay(c: Context) = Settings.canDrawOverlays(c)

    fun overlayIntent(c: Context) = Intent(
        Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
        Uri.parse("package:${c.packageName}")
    )

    fun accessibility(c: Context): Boolean {
        val want = ComponentName(c, InfiniFlowAccessibilityService::class.java).flattenToString()
        val enabled = Settings.Secure.getString(c.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES)
            ?: return false
        return enabled.split(':').any { it.equals(want, ignoreCase = true) }
    }

    fun keyboardEnabled(c: Context): Boolean {
        val want = "${c.packageName}/.InfiniFlowKeyboardService"
        val enabled = Settings.Secure.getString(c.contentResolver, Settings.Secure.ENABLED_INPUT_METHODS) ?: return false
        return enabled.split(':').any { it.equals(want, ignoreCase = true) || it.endsWith(".InfiniFlowKeyboardService") }
    }
}
