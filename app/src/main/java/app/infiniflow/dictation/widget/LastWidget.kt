package app.infiniflow.dictation.widget

import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.Context
import android.widget.RemoteViews
import app.infiniflow.dictation.R
import app.infiniflow.dictation.data.Db
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** "InfiniFlow: Last dictation". The last thing dictated, and when. Tap to open the app. */
class LastWidget : AppWidgetProvider() {

    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        for (id in appWidgetIds) runCatching { draw(context, appWidgetManager, id) }
    }

    companion object {
        internal fun draw(ctx: Context, manager: AppWidgetManager, widgetId: Int) {
            val control = Widgets.controlRoom(ctx)
            val views = RemoteViews(ctx.packageName, if (control) R.layout.widget_last_control else R.layout.widget_last)
            val last = runCatching { Db.get(ctx).history(1).firstOrNull() }.getOrNull()
            if (last == null) {
                views.setTextViewText(R.id.last_time, "")
                views.setTextViewText(R.id.last_text, ctx.getString(R.string.widget_nothing_yet))
            } else {
                views.setTextViewText(R.id.last_time, SimpleDateFormat("EEE h:mm a", Locale.getDefault()).format(Date(last.time)))
                views.setTextViewText(R.id.last_text, last.cleaned.ifBlank { ctx.getString(R.string.widget_nothing_yet) })
            }
            if (control) {
                Widgets.paintControl(
                    ctx, views,
                    accent = listOf(R.id.last_caption),
                    ink = listOf(R.id.last_text),
                    muted = listOf(R.id.last_time, R.id.last_hint)
                )
            }
            views.setOnClickPendingIntent(R.id.widget_root, Widgets.openApp(ctx, 3))
            manager.updateAppWidget(widgetId, views)
        }
    }
}
