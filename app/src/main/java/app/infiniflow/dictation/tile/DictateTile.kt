package app.infiniflow.dictation.tile

import android.app.PendingIntent
import android.content.Intent
import android.graphics.drawable.Icon
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import app.infiniflow.dictation.Permissions
import app.infiniflow.dictation.R
import app.infiniflow.dictation.bubble.FlowDotService
import app.infiniflow.dictation.ui.MainActivity

/** Quick Settings tile: one tap shows the floating dictation dot, or opens the app if it cannot draw over other apps yet. */
class DictateTile : TileService() {

    override fun onStartListening() {
        super.onStartListening()
        val tile = qsTile ?: return
        tile.label = getString(R.string.tile_dictate)
        tile.icon = Icon.createWithResource(this, R.drawable.ic_notification_flow)
        tile.state = if (Permissions.overlay(this)) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
        tile.updateTile()
    }

    override fun onClick() {
        super.onClick()
        if (Permissions.overlay(this)) {
            FlowDotService.start(this, manual = true)
        } else {
            openApp()
        }
    }

    @Suppress("DEPRECATION")
    private fun openApp() {
        val intent = Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (Build.VERSION.SDK_INT >= 34) {
            val pending = PendingIntent.getActivity(this, 0, intent, PendingIntent.FLAG_IMMUTABLE)
            startActivityAndCollapse(pending)
        } else {
            startActivityAndCollapse(intent)
        }
    }
}
