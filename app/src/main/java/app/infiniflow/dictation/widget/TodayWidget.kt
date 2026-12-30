package app.infiniflow.dictation.widget

import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.Context
import android.widget.RemoteViews
import app.infiniflow.dictation.R

/** "InfiniFlow: Today". Words dictated today, with the current and longest streak. */
class TodayWidget : AppWidgetProvider() {

    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        for (id in appWidgetIds) runCatching { draw(context, appWidgetManager, id) }
    }

    companion object {
        internal fun draw(ctx: Context, manager: AppWidgetManager, widgetId: Int) {
            val control = Widgets.controlRoom(ctx)
            val views = RemoteViews(ctx.packageName, if (control) R.layout.widget_today_control else R.layout.widget_today)
            val n = Widgets.numbers(ctx)
            views.setTextViewText(R.id.today_number, Widgets.format(n.today))
            views.setTextViewText(R.id.today_streak, if (n.streak == 1) "1 day streak" else "${n.streak} days streak")
            views.setTextViewText(R.id.today_best, "Longest: ${n.longest} ${if (n.longest == 1) "day" else "days"}")
            if (control) {
                Widgets.paintControl(
                    ctx, views,
                    accent = listOf(R.id.today_caption),
                    ink = listOf(R.id.today_number, R.id.today_streak),
                    muted = listOf(R.id.today_unit, R.id.today_best)
                )
            }
            views.setOnClickPendingIntent(R.id.widget_root, Widgets.openApp(ctx, 2))
            manager.updateAppWidget(widgetId, views)
        }
    }
}
