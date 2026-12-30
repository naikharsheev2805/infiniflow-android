package app.infiniflow.dictation.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews
import app.infiniflow.dictation.Permissions
import app.infiniflow.dictation.R
import app.infiniflow.dictation.bubble.FlowDotService

/** "InfiniFlow: Dictate". The words dictated today, and a Dictate button that shows the floating dot. */
class DictateWidget : AppWidgetProvider() {

    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        for (id in appWidgetIds) runCatching { draw(context, appWidgetManager, id) }
    }

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        if (intent.action == ACTION_DICTATE) runCatching { FlowDotService.start(context, manual = true) }
    }

    companion object {
        const val ACTION_DICTATE = "app.infiniflow.dictation.widget.DICTATE"

        /** Called after a dictation or a settings change. Redraws every InfiniFlow widget. Never throws. */
        fun refresh(ctx: Context) = Widgets.refreshAll(ctx)

        internal fun draw(ctx: Context, manager: AppWidgetManager, widgetId: Int) {
            val control = Widgets.controlRoom(ctx)
            val views = RemoteViews(ctx.packageName, if (control) R.layout.widget_dictate_control else R.layout.widget_dictate)
            views.setTextViewText(R.id.widget_words, Widgets.format(Widgets.numbers(ctx).today))
            if (control) Widgets.paintControl(ctx, views, accent = listOf(R.id.widget_caption, R.id.widget_dictate), ink = listOf(R.id.widget_words), muted = emptyList())
            val button = if (Permissions.overlay(ctx)) {
                // A broadcast to this receiver, which then starts the dot. Only used when the overlay is allowed.
                PendingIntent.getBroadcast(
                    ctx, 0,
                    Intent(ctx, DictateWidget::class.java).setAction(ACTION_DICTATE),
                    PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
                )
            } else {
                Widgets.openApp(ctx, 1)
            }
            views.setOnClickPendingIntent(R.id.widget_dictate, button)
            manager.updateAppWidget(widgetId, views)
        }
    }
}
