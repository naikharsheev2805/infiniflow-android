package app.infiniflow.dictation.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews
import app.infiniflow.dictation.Appearance
import app.infiniflow.dictation.Permissions
import app.infiniflow.dictation.Settings
import app.infiniflow.dictation.ui.compose.Style
import app.infiniflow.dictation.R
import app.infiniflow.dictation.bubble.FlowDotService
import app.infiniflow.dictation.data.Db
import app.infiniflow.dictation.insights.Stats
import app.infiniflow.dictation.ui.MainActivity
import java.text.NumberFormat
import java.time.LocalDate

/** Home screen widget: words dictated today, and a button that shows the floating dot. */
class DictateWidget : AppWidgetProvider() {

    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        for (id in appWidgetIds) {
            runCatching { draw(context, appWidgetManager, id) }
        }
    }

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        if (intent.action == ACTION_DICTATE) {
            runCatching { FlowDotService.start(context, manual = true) }
        }
    }

    companion object {
        const val ACTION_DICTATE = "app.infiniflow.dictation.widget.DICTATE"

        /** Called after a dictation is saved, so the count on the widget is current. Never throws. */
        fun refresh(ctx: Context) {
            runCatching {
                val manager = AppWidgetManager.getInstance(ctx)
                val ids = manager.getAppWidgetIds(ComponentName(ctx, DictateWidget::class.java))
                for (id in ids) draw(ctx, manager, id)
            }
        }

        private fun draw(ctx: Context, manager: AppWidgetManager, widgetId: Int) {
            runCatching { Settings.init(ctx) }
            val control = Style.from(Settings.uiStyle) == Style.CONTROL_ROOM
            val views = RemoteViews(ctx.packageName, if (control) R.layout.widget_dictate_control else R.layout.widget_dictate)
            views.setTextViewText(R.id.widget_words, wordsToday(ctx))
            if (control) {
                // Control Room: a square dark or light panel, monospace text, in the accent colour.
                val dark = Appearance.isDark(ctx)
                val accent = Appearance.primary(dark, Settings.accent)
                views.setInt(R.id.widget_root, "setBackgroundColor", if (dark) 0xFF141414.toInt() else 0xFFF2F2F2.toInt())
                views.setTextColor(R.id.widget_words, if (dark) 0xFFEDEDED.toInt() else 0xFF111111.toInt())
                views.setTextColor(R.id.widget_caption, accent)
                views.setTextColor(R.id.widget_dictate, accent)
            }
            val button = if (Permissions.overlay(ctx)) {
                // A broadcast to this receiver, which then starts the dot. It is only used when the overlay is allowed.
                PendingIntent.getBroadcast(
                    ctx, 0,
                    Intent(ctx, DictateWidget::class.java).setAction(ACTION_DICTATE),
                    PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
                )
            } else {
                PendingIntent.getActivity(
                    ctx, 1,
                    Intent(ctx, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                    PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
                )
            }
            views.setOnClickPendingIntent(R.id.widget_dictate, button)
            manager.updateAppWidget(widgetId, views)
        }

        private fun wordsToday(ctx: Context): String {
            val words = runCatching {
                Stats.summarise(Db.get(ctx).allStats()).perDay[LocalDate.now()] ?: 0
            }.getOrDefault(0)
            return NumberFormat.getIntegerInstance().format(words.toLong())
        }
    }
}
