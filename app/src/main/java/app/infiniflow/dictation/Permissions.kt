package app.infiniflow.dictation

import android.Manifest
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import app.infiniflow.dictation.access.InsertAccessibilityService

/**
 * Each permission the app needs, with how to check it and where to send the user to grant it.
 * Microphone and notifications are normal dialogs. The other two are switched on by the user in system screens.
 */
object Permissions {

    fun microphone(ctx: Context) =
        ctx.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED

    /** Android 13+ only. Older Android shows the notification without asking. */
    fun notifications(ctx: Context) =
        Build.VERSION.SDK_INT < 33 || ctx.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

    /** "Display over other apps", needed for the floating bubble. */
    fun overlay(ctx: Context) = Settings.canDrawOverlays(ctx)

    fun overlayScreen(ctx: Context) = Intent(
        Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
        Uri.parse("package:${ctx.packageName}")
    )

    /** Needed only for inserting text straight into other apps. Without it, text goes to the clipboard. */
    fun accessibility(ctx: Context): Boolean {
        val enabled = Settings.Secure.getString(ctx.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES)
            ?: return false
        val mine = ComponentName(ctx, InsertAccessibilityService::class.java).flattenToString()
        return enabled.split(":").any { it.equals(mine, ignoreCase = true) }
    }

    fun accessibilityScreen() = Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)
}
