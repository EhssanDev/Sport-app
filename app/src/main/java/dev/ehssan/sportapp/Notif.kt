package dev.ehssan.sportapp

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.content.ContextCompat

/** A plain (non-foreground-service) ongoing notification showing today's remaining calories,
 *  kept in sync by calling [update] after anything that can change today's totals. Low-importance
 *  channel, no sound — it's a standing status line, not an alert. Shows a progress bar toward the
 *  day's goal and tints itself with the app's own accent color (or a danger color once over the
 *  goal) instead of the plain system default look. The user can turn it off from Settings (see
 *  Profile.notifEnabled). */
object Notif {
    private const val CH = "goal"
    private const val ID = 1

    private fun ensureChannel(ctx: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val nm = ctx.getSystemService(NotificationManager::class.java)
        if (nm.getNotificationChannel(CH) != null) return
        val ch = NotificationChannel(CH, "Daily calorie goal", NotificationManager.IMPORTANCE_LOW)
        ch.setShowBadge(false)
        nm.createNotificationChannel(ch)
    }

    fun update(ctx: Context) {
        L.load(ctx)
        if (!Profile.isSet(ctx)) return
        if (!Profile.notifEnabled(ctx)) {
            cancel(ctx)
            return
        }
        ensureChannel(ctx)
        val db = Db(ctx)
        val today = java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US).format(java.util.Date())
        val goal = Calc.effectiveGoal(ctx, db, today)
        val eaten = db.totalsForDate(today).calories
        val remaining = goal - eaten
        val over = remaining < 0
        val pct = if (goal > 0) ((eaten.toFloat() / goal.toFloat()) * 100f).toInt() else 0

        val title = if (over) "${-remaining} ${L.t("سعرة زيادة عن الهدف")}" else "${remaining} ${L.t("سعرة متبقية")}"
        val text = "$eaten / $goal ${L.t("سعرة")} · ${pct.coerceAtLeast(0)}% ${L.t("من الهدف")}"
        val accent = ContextCompat.getColor(ctx, if (over) R.color.danger else R.color.primary)

        val pi = PendingIntent.getActivity(
            ctx, 0, Intent(ctx, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val builder = Notification.Builder(ctx, CH)
            .setSmallIcon(R.drawable.ic_notif)
            .setColor(accent)
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(Notification.BigTextStyle().bigText(text))
            .setProgress(100, pct.coerceIn(0, 100), false)
            .setContentIntent(pi)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setShowWhen(false)
            .setVisibility(Notification.VISIBILITY_PUBLIC)
        val n = builder.build()
        try {
            ctx.getSystemService(NotificationManager::class.java).notify(ID, n)
        } catch (e: SecurityException) {
            // POST_NOTIFICATIONS not granted yet — nothing to show until the user allows it.
        }
    }

    fun cancel(ctx: Context) {
        try {
            ctx.getSystemService(NotificationManager::class.java).cancel(ID)
        } catch (e: Exception) {
        }
    }
}
