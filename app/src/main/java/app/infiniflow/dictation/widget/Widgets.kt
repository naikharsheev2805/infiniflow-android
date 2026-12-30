package app.infiniflow.dictation.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews
import app.infiniflow.dictation.Appearance
import app.infiniflow.dictation.Settings
import app.infiniflow.dictation.data.Db
import app.infiniflow.dictation.insights.Stats
import app.infiniflow.dictation.ui.MainActivity
import app.infiniflow.dictation.ui.compose.Style
import java.text.NumberFormat
import java.time.LocalDate

/** Shared pieces for every InfiniFlow widget: the style, the numbers they show, and what a tap does. */
object Widgets {
    /** Redraws every InfiniFlow widget on the home screen. Never throws. */
    fun refreshAll(ctx: Context) {
        runCatching {
            val manager = AppWidgetManager.getInstance(ctx)
            manager.getAppWidgetIds(ComponentName(ctx, DictateWidget::class.java)).forEach { DictateWidget.draw(ctx, manager, it) }
            manager.getAppWidgetIds(ComponentName(ctx, TodayWidget::class.java)).forEach { TodayWidget.draw(ctx, manager, it) }
            manager.getAppWidgetIds(ComponentName(ctx, LastWidget::class.java)).forEach { LastWidget.draw(ctx, manager, it) }
        }
    }

    /** True when the Control Room style is chosen. Reads the setting itself, because a widget can run without the app open. */
    fun controlRoom(ctx: Context): Boolean {
        runCatching { Settings.init(ctx) }
        return Style.from(Settings.uiStyle) == Style.CONTROL_ROOM
    }

    /** Words dictated today, the current streak, and the longest streak. Zeros if the history cannot be read. */
    class Numbers(val today: Int, val streak: Int, val longest: Int)

    fun numbers(ctx: Context): Numbers = runCatching {
        val s = Stats.summarise(Db.get(ctx).allStats())
        Numbers(s.perDay[LocalDate.now()] ?: 0, s.currentStreak, s.longestStreak)
    }.getOrDefault(Numbers(0, 0, 0))

    fun format(n: Int): String = NumberFormat.getIntegerInstance().format(n.toLong())

    /** Opens the app when the widget is tapped. */
    fun openApp(ctx: Context, requestCode: Int): PendingIntent = PendingIntent.getActivity(
        ctx, requestCode,
        Intent(ctx, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
    )

    /**
     * Control Room widgets: a square dark or light panel, and the accent for the labels the app shows in its own accent.
     * [accent], [ink] and [muted] are the text ids for each colour role.
     */
    fun paintControl(ctx: Context, views: RemoteViews, accent: List<Int>, ink: List<Int>, muted: List<Int>) {
        val dark = Appearance.isDark(ctx)
        val a = Appearance.primary(dark, Settings.accent)
        val bg = if (dark) 0xFF141414.toInt() else 0xFFF2F2F2.toInt()
        val fg = if (dark) 0xFFEDEDED.toInt() else 0xFF111111.toInt()
        val mu = if (dark) 0xFFA0A0A0.toInt() else 0xFF6E6E6E.toInt()
        views.setInt(app.infiniflow.dictation.R.id.widget_root, "setBackgroundColor", bg)
        accent.forEach { views.setTextColor(it, a) }
        ink.forEach { views.setTextColor(it, fg) }
        muted.forEach { views.setTextColor(it, mu) }
    }
}
