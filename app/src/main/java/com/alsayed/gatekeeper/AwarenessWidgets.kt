package com.alsayed.gatekeeper

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.os.Bundle
import android.text.Layout
import android.text.StaticLayout
import android.text.TextDirectionHeuristics
import android.text.TextPaint
import android.text.TextUtils
import android.widget.RemoteViews

object AwarenessWidgets {

    fun isSystemNight(context: Context): Boolean {
        val mask = context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK
        return mask == Configuration.UI_MODE_NIGHT_YES
    }

    fun refreshAll(context: Context) {
        try {
            val app = context.applicationContext
            val mgr = AppWidgetManager.getInstance(app) ?: return
            refreshNew(app, mgr)
            AwarenessWidgetProvider.refreshLegacyOnly(app)
        } catch (_: Throwable) {
        }
    }

    /** Updates only the four new widgets; safe to call from the legacy provider without recursion. */
    fun refreshNew(app: Context, mgr: AppWidgetManager) {
        listOf(
            WidgetPulseProvider::class.java,
            WidgetRingProvider::class.java,
            WidgetWeekProvider::class.java,
            WidgetHadithProvider::class.java
        ).forEach { cls ->
            try {
                val ids = mgr.getAppWidgetIds(ComponentName(app, cls))
                if (ids != null && ids.isNotEmpty()) {
                    for (id in ids) {
                        val opts = mgr.getAppWidgetOptions(id)
                        when (cls) {
                            WidgetPulseProvider::class.java -> WidgetPulseProvider.update(app, mgr, id, opts)
                            WidgetRingProvider::class.java -> WidgetRingProvider.update(app, mgr, id, opts)
                            WidgetWeekProvider::class.java -> WidgetWeekProvider.update(app, mgr, id, opts)
                            else -> WidgetHadithProvider.update(app, mgr, id, opts)
                        }
                    }
                }
            } catch (_: Throwable) {
            }
        }
    }

    fun openMainPending(context: Context, req: Int, focusTab: Boolean = false, action: String? = null): PendingIntent {
        val intent = Intent(context, MainActivity::class.java).apply {
            this.action = action
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            putExtra(MainActivity.EXTRA_SKIP_SPLASH, true)
            if (focusTab) putExtra(MainActivity.EXTRA_SHOW_FOCUS, true)
        }
        return PendingIntent.getActivity(context, req, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
    }

    fun renderRingBitmap(context: Context, ratio: Float, pct: Int, sizePx: Int = 188): Bitmap {
        Ui.initFonts(context)
        val dark = isSystemNight(context)
        val bmp = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val stroke = sizePx * 0.11f
        val pad = stroke * 0.65f
        val rect = RectF(pad, pad, sizePx - pad, sizePx - pad)
        val trackP = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE; strokeWidth = stroke
            color = if (dark) Color.parseColor("#22271F") else Color.parseColor("#E0DAC9")
        }
        val arcP = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE; strokeWidth = stroke; strokeCap = Paint.Cap.ROUND
            color = if (dark) Color.parseColor("#C6D5B0") else Color.parseColor("#446437")
        }
        c.drawOval(rect, trackP)
        if (ratio > 0.005f) c.drawArc(rect, -90f, 360f * ratio.coerceIn(0f, 1f), false, arcP)
        val tP = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = Ui.SERIF; textSize = sizePx * 0.23f; textAlign = Paint.Align.CENTER
            color = if (dark) Color.parseColor("#F2F1E8") else Color.parseColor("#16180F")
        }
        val fm = tP.fontMetrics
        c.drawText("$pct%", sizePx * 0.5f, sizePx * 0.5f - (fm.ascent + fm.descent) * 0.5f, tP)
        return bmp
    }

    fun renderWeekChartBitmap(context: Context, days: List<DayStats>, wPx: Int = 400, hPx: Int = 132): Bitmap {
        Ui.initFonts(context)
        val dark = isSystemNight(context)
        val bmp = Bitmap.createBitmap(wPx, hPx, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val maxVal = (days.maxOfOrNull { it.focusMinutes } ?: 0).coerceAtLeast(30)
        val bestIdx = if ((days.maxOfOrNull { it.focusMinutes } ?: 0) > 0) days.indexOfFirst { it.focusMinutes == maxVal } else -1
        val colW = wPx / 7f
        val barW = colW * 0.48f
        val lblH = 26f
        val maxBarH = hPx - lblH - 12f
        val barP = Paint(Paint.ANTI_ALIAS_FLAG)
        val lblP = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = Ui.MONO; textSize = 18f; textAlign = Paint.Align.CENTER
        }
        val gold = if (dark) Color.parseColor("#E2BE78") else Color.parseColor("#8A6112")
        val sage = if (dark) Color.parseColor("#C6D5B0") else Color.parseColor("#446437")
        val empty = if (dark) Color.parseColor("#2A3027") else Color.parseColor("#DDD7C7")
        val dim = if (dark) Color.parseColor("#8E9589") else Color.parseColor("#5B6154")
        val rect = RectF()
        days.forEachIndexed { idx, d ->
            val cx = colW * idx + colW * 0.5f
            val h = if (d.focusMinutes > 0) ((d.focusMinutes / maxVal.toFloat()) * maxBarH).coerceAtLeast(8f) else 6f
            barP.color = when {
                idx == bestIdx -> gold
                d.focusMinutes > 0 -> sage
                else -> empty
            }
            rect.set(cx - barW * 0.5f, hPx - lblH - h, cx + barW * 0.5f, hPx - lblH)
            c.drawRoundRect(rect, 7f, 7f, barP)
            lblP.color = if (idx == bestIdx) gold else dim
            c.drawText(Ui.dayShortLabel(d.date), cx, hPx - 5f, lblP)
        }
        return bmp
    }

    fun renderHadithBitmap(context: Context, entry: Hadith.HadithEntry, wPx: Int = 520, hPx: Int = 156): Bitmap {
        Ui.initFonts(context)
        val dark = isSystemNight(context)
        val bmp = Bitmap.createBitmap(wPx, hPx, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val text = if (entry.arabic.isNotBlank()) "قال النبي \uFDFA: \u00AB${entry.arabic.trim()}\u00BB" else entry.display
        val tp = TextPaint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply {
            typeface = Ui.ARABIC_SERIF
            textSize = if (text.length > 130) 24f else 28f
            color = if (dark) Color.parseColor("#F2F1E8") else Color.parseColor("#16180F")
        }
        val layout = StaticLayout.Builder.obtain(text, 0, text.length, tp, wPx - 16)
            .setAlignment(Layout.Alignment.ALIGN_CENTER)
            .setTextDirection(TextDirectionHeuristics.RTL)
            .setIncludePad(false)
            .setMaxLines(4)
            .setEllipsize(TextUtils.TruncateAt.END)
            .setLineSpacing(0f, 1.02f)
            .build()
        val y = ((hPx - layout.height) * 0.5f).coerceAtLeast(0f)
        c.save(); c.translate(8f, y); layout.draw(c); c.restore()
        return bmp
    }
}

class WidgetPulseProvider : AppWidgetProvider() {
    override fun onUpdate(context: Context, mgr: AppWidgetManager, ids: IntArray) {
        ids.forEach { update(context, mgr, it, mgr.getAppWidgetOptions(it)) }
    }
    override fun onAppWidgetOptionsChanged(context: Context, mgr: AppWidgetManager, id: Int, opts: Bundle) {
        update(context, mgr, id, opts)
    }
    companion object {
        fun update(context: Context, mgr: AppWidgetManager, id: Int, opts: Bundle?) {
            val minW = opts?.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 110) ?: 110
            val focus = Prefs.focusMinutesToday(context)
            val goal = Prefs.dailyGoalMinutes(context).let { if (it <= 0) 120 else it }
            val pct = ((focus * 100f) / goal).toInt()
            val rv = RemoteViews(context.packageName, R.layout.widget_pulse)
            rv.setTextViewText(R.id.wp_eye, if (minW >= 180) "TODAY · GOAL ${Ui.formatDuration(goal)}" else "TODAY")
            rv.setTextViewText(R.id.wp_val, Ui.formatDuration(focus))
            rv.setTextViewText(R.id.wp_pct, "$pct%")
            rv.setOnClickPendingIntent(R.id.wp_root, AwarenessWidgets.openMainPending(context, 4611, focusTab = true))
            mgr.updateAppWidget(id, rv)
        }
    }
}

class WidgetRingProvider : AppWidgetProvider() {
    override fun onUpdate(context: Context, mgr: AppWidgetManager, ids: IntArray) {
        ids.forEach { update(context, mgr, it, mgr.getAppWidgetOptions(it)) }
    }
    override fun onAppWidgetOptionsChanged(context: Context, mgr: AppWidgetManager, id: Int, opts: Bundle) {
        update(context, mgr, id, opts)
    }
    companion object {
        fun update(context: Context, mgr: AppWidgetManager, id: Int, opts: Bundle?) {
            val minW = opts?.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 120) ?: 120
            val focus = Prefs.focusMinutesToday(context)
            val goal = Prefs.dailyGoalMinutes(context).let { if (it <= 0) 120 else it }
            val ratio = (focus.toFloat() / goal).coerceIn(0f, 1f)
            val pct = ((focus * 100f) / goal).toInt()
            val px = if (minW >= 190) 240 else 184
            val rv = RemoteViews(context.packageName, R.layout.widget_ring)
            rv.setImageViewBitmap(R.id.wr_img, AwarenessWidgets.renderRingBitmap(context, ratio, pct, px))
            rv.setTextViewText(R.id.wr_label, "${Ui.formatDuration(focus)} / ${Ui.formatDuration(goal)}")
            rv.setOnClickPendingIntent(R.id.wr_root, AwarenessWidgets.openMainPending(context, 4612, focusTab = true))
            mgr.updateAppWidget(id, rv)
        }
    }
}

class WidgetWeekProvider : AppWidgetProvider() {
    override fun onUpdate(context: Context, mgr: AppWidgetManager, ids: IntArray) {
        ids.forEach { update(context, mgr, it, mgr.getAppWidgetOptions(it)) }
    }
    override fun onAppWidgetOptionsChanged(context: Context, mgr: AppWidgetManager, id: Int, opts: Bundle) {
        update(context, mgr, id, opts)
    }
    companion object {
        fun update(context: Context, mgr: AppWidgetManager, id: Int, opts: Bundle?) {
            val minW = opts?.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 250) ?: 250
            val focus = Prefs.focusMinutesToday(context)
            val streak = Prefs.streakCount(context)
            val days = Prefs.last7Days(context)
            val rv = RemoteViews(context.packageName, R.layout.widget_week)
            rv.setTextViewText(R.id.ww_eye, if (streak > 0) "TODAY · ${streak}D" else "TODAY")
            rv.setTextViewText(R.id.ww_val, Ui.formatDuration(focus))
            rv.setImageViewBitmap(R.id.ww_chart, AwarenessWidgets.renderWeekChartBitmap(context, days, if (minW >= 320) 440 else 340, 128))
            rv.setOnClickPendingIntent(R.id.ww_root, AwarenessWidgets.openMainPending(context, 4613))
            rv.setOnClickPendingIntent(R.id.ww_start, AwarenessWidgets.openMainPending(context, 4614, action = MainActivity.ACTION_SHORTCUT_START_LAST))
            rv.setOnClickPendingIntent(R.id.ww_flow, AwarenessWidgets.openMainPending(context, 4615, action = MainActivity.ACTION_SHORTCUT_START_FLOW))
            mgr.updateAppWidget(id, rv)
        }
    }
}

class WidgetHadithProvider : AppWidgetProvider() {
    override fun onUpdate(context: Context, mgr: AppWidgetManager, ids: IntArray) {
        ids.forEach { update(context, mgr, it, mgr.getAppWidgetOptions(it)) }
    }
    override fun onAppWidgetOptionsChanged(context: Context, mgr: AppWidgetManager, id: Int, opts: Bundle) {
        update(context, mgr, id, opts)
    }
    companion object {
        fun update(context: Context, mgr: AppWidgetManager, id: Int, opts: Bundle?) {
            val minH = opts?.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, 96) ?: 96
            val entry = Hadith.todayEntry(context) ?: return
            val rv = RemoteViews(context.packageName, R.layout.widget_hadith)
            rv.setImageViewBitmap(R.id.wh_img, AwarenessWidgets.renderHadithBitmap(context, entry, 520, if (minH >= 150) 200 else 148))
            rv.setTextViewText(R.id.wh_src, entry.attribution.ifBlank { "Daily Hadith" })
            rv.setOnClickPendingIntent(R.id.wh_root, AwarenessWidgets.openMainPending(context, 4616))
            mgr.updateAppWidget(id, rv)
        }
    }
}
