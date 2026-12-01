package dev.ehssan.sportapp

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews
import android.widget.Toast

/** Home-screen widget that adds one specific, pre-chosen favorite food straight to today's log —
 *  no need to open the app at all. Which favorite each placed widget represents is chosen once in
 *  [QuickAddConfigActivity] and stored per widget id. */
class QuickAddWidget : AppWidgetProvider() {

    companion object {
        const val ACTION_ADD = "dev.ehssan.sportapp.ACTION_QUICK_ADD"
        private const val P = "sa_widgets"

        fun setFavoriteFor(ctx: Context, widgetId: Int, favoriteId: Long) {
            ctx.getSharedPreferences(P, Context.MODE_PRIVATE).edit().putLong("fav_$widgetId", favoriteId).apply()
        }

        private fun favoriteFor(ctx: Context, widgetId: Int): Long? {
            val v = ctx.getSharedPreferences(P, Context.MODE_PRIVATE).getLong("fav_$widgetId", -1L)
            return if (v <= 0L) null else v
        }

        private fun clear(ctx: Context, widgetId: Int) {
            ctx.getSharedPreferences(P, Context.MODE_PRIVATE).edit().remove("fav_$widgetId").apply()
        }

        fun refresh(ctx: Context, widgetId: Int) {
            AppWidgetManager.getInstance(ctx).updateAppWidget(widgetId, build(ctx, widgetId))
        }

        fun build(ctx: Context, widgetId: Int): RemoteViews {
            L.load(ctx)
            val views = RemoteViews(ctx.packageName, R.layout.widget_quickadd)
            val favId = favoriteFor(ctx, widgetId)
            val fav = favId?.let { Db(ctx).favorite(it) }
            if (fav == null) {
                views.setTextViewText(R.id.widget_quickadd_name, "?")
                views.setTextViewText(R.id.widget_quickadd_cal, "")
            } else {
                views.setTextViewText(R.id.widget_quickadd_name, fav.name)
                views.setTextViewText(R.id.widget_quickadd_cal, "+${fav.calories} ${L.t("سعرة")}")
                val addIntent = Intent(ctx, QuickAddWidget::class.java).also {
                    it.action = ACTION_ADD
                    it.putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, widgetId)
                    it.data = android.net.Uri.parse("sportapp://widget/$widgetId")
                }
                val pi = PendingIntent.getBroadcast(ctx, widgetId, addIntent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
                views.setOnClickPendingIntent(R.id.widget_quickadd_root, pi)
            }
            return views
        }
    }

    override fun onUpdate(ctx: Context, mgr: AppWidgetManager, ids: IntArray) {
        for (id in ids) mgr.updateAppWidget(id, build(ctx, id))
    }

    override fun onDeleted(ctx: Context, ids: IntArray) {
        for (id in ids) clear(ctx, id)
    }

    override fun onReceive(ctx: Context, intent: Intent) {
        super.onReceive(ctx, intent)
        if (intent.action != ACTION_ADD) return
        L.load(ctx)
        val widgetId = intent.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, -1)
        if (widgetId == -1) return
        val fav = favoriteFor(ctx, widgetId)?.let { Db(ctx).favorite(it) } ?: return
        val today = java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US).format(java.util.Date())
        Db(ctx).addFood(today, fav.name, fav.calories, fav.protein, fav.carbs, fav.fat)
        RemainingWidget.updateAll(ctx)
        Notif.update(ctx)
        Toast.makeText(ctx, "${fav.name} +${fav.calories} ${L.t("سعرة")}", Toast.LENGTH_SHORT).show()
    }
}
