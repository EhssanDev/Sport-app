package dev.ehssan.sportapp

import android.app.Activity
import android.appwidget.AppWidgetManager
import android.content.Intent
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.core.content.ContextCompat

/** Shown once, right when the user drags the "quick add" widget onto their home screen —
 *  lets them pick which favorite food that particular widget should log on tap. */
class QuickAddConfigActivity : Activity() {

    private var widgetId = AppWidgetManager.INVALID_APPWIDGET_ID

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        L.load(this)
        setResult(RESULT_CANCELED)

        widgetId = intent?.extras?.getInt(AppWidgetManager.EXTRA_APPWIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID)
            ?: AppWidgetManager.INVALID_APPWIDGET_ID
        if (widgetId == AppWidgetManager.INVALID_APPWIDGET_ID) {
            finish()
            return
        }

        val cWindowBg = color(R.color.window_bg)
        val cSurface = color(R.color.surface)
        val cOutline = color(R.color.outline)
        val cOnSurface = color(R.color.on_surface)
        val cOnSurfaceMuted = color(R.color.on_surface_variant)
        val cPrimary = color(R.color.primary)

        val root = FrameLayout(this)
        root.setBackgroundColor(cWindowBg)
        root.layoutDirection = L.dir()

        val scroll = ScrollView(this)
        val col = LinearLayout(this)
        col.orientation = LinearLayout.VERTICAL
        col.setPadding(dp(20), dp(24), dp(20), dp(24))

        val title = TextView(this)
        title.text = L.t("إضافة سريعة")
        title.textSize = 20f
        title.setTextColor(cOnSurface)
        title.setTypeface(title.typeface, Typeface.BOLD)
        col.addView(title)

        val subtitle = TextView(this)
        subtitle.text = L.t("اختر طعاماً من المفضلة ليُضاف مباشرة عند الضغط على الويدجت")
        subtitle.textSize = 13.5f
        subtitle.setTextColor(cOnSurfaceMuted)
        subtitle.setPadding(0, dp(6), 0, dp(16))
        col.addView(subtitle)

        val favorites = Db(this).favoritesAll()
        if (favorites.isEmpty()) {
            val empty = TextView(this)
            empty.text = L.t("لا توجد مفضلة بعد — أضف طعاماً للمفضلة أولاً من داخل التطبيق")
            empty.textSize = 14f
            empty.setTextColor(cOnSurfaceMuted)
            col.addView(empty)
        } else {
            for (f in favorites) {
                val row = LinearLayout(this)
                row.orientation = LinearLayout.HORIZONTAL
                row.gravity = Gravity.CENTER_VERTICAL
                row.setPadding(dp(16), dp(14), dp(16), dp(14))
                val g = GradientDrawable()
                g.setColor(cSurface)
                g.cornerRadius = dp(14).toFloat()
                g.setStroke(dp(1), cOutline)
                row.background = g
                rippleBg(row, cPrimary)

                val name = TextView(this)
                name.text = f.name
                name.textSize = 15f
                name.setTextColor(cOnSurface)
                row.addView(name, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))

                val cal = TextView(this)
                cal.text = "${f.calories} ${L.t("سعرة")}"
                cal.textSize = 13f
                cal.setTextColor(cOnSurfaceMuted)
                row.addView(cal)

                row.setOnClickListener { choose(f.id) }
                col.addView(row, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).also { it.topMargin = dp(10) })
            }
        }

        scroll.addView(col)
        root.addView(scroll, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))
        setContentView(root)
    }

    private fun choose(favoriteId: Long) {
        QuickAddWidget.setFavoriteFor(this, widgetId, favoriteId)
        QuickAddWidget.refresh(this, widgetId)
        val result = Intent()
        result.putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, widgetId)
        setResult(RESULT_OK, result)
        finish()
    }

    private fun color(res: Int) = ContextCompat.getColor(this, res)
    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    private fun rippleBg(view: View, @Suppress("UNUSED_PARAMETER") accent: Int) {
        val out = TypedValue()
        theme.resolveAttribute(android.R.attr.selectableItemBackground, out, true)
        if (out.resourceId != 0) view.foreground = getDrawable(out.resourceId)
        view.isClickable = true
        view.isFocusable = true
    }
}
