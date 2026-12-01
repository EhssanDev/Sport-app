package dev.ehssan.sportapp

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Home-screen widget showing today's remaining calories. Updated on its own schedule by
 *  Android, and pushed immediately by the app itself (via [updateAll]) whenever food is logged. */
class RemainingWidget : AppWidgetProvider() {

    override fun onUpdate(ctx: Context, mgr: AppWidgetManager, ids: IntArray) {
        for (id in ids) mgr.updateAppWidget(id, build(ctx))
    }

    companion object {
        fun updateAll(ctx: Context) {
            val mgr = AppWidgetManager.getInstance(ctx)
            val ids = mgr.getAppWidgetIds(android.content.ComponentName(ctx, RemainingWidget::class.java))
            if (ids.isEmpty()) return
            val views = build(ctx)
            for (id in ids) mgr.updateAppWidget(id, views)
        }

        private fun build(ctx: Context): RemoteViews {
            L.load(ctx)
            val views = RemoteViews(ctx.packageName, R.layout.widget_remaining)
            if (!Profile.isSet(ctx)) {
                views.setTextViewText(R.id.widget_remaining_number, "•")
                views.setTextViewText(R.id.widget_remaining_label, L.t("الهدف اليومي"))
            } else {
                val db = Db(ctx)
                val today = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
                val goal = Calc.effectiveGoal(ctx, db, today)
                val eaten = db.totalsForDate(today).calories
                val remaining = goal - eaten
                val over = remaining < 0
                views.setTextViewText(R.id.widget_remaining_number, Math.abs(remaining).toString())
                views.setTextViewText(R.id.widget_remaining_label, L.t(if (over) "متجاوَز" else "المتبقي"))
                views.setTextColor(R.id.widget_remaining_number, if (over) ctx.getColor(R.color.danger) else ctx.getColor(R.color.on_surface))
            }
            val pi = PendingIntent.getActivity(
                ctx, 0, Intent(ctx, MainActivity::class.java),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
            )
            views.setOnClickPendingIntent(R.id.widget_remaining_root, pi)
            return views
        }
    }
}
