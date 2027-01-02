package com.alsayed.gatekeeper

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews

class AwarenessWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        for (id in appWidgetIds) {
            updateOne(context, appWidgetManager, id)
        }
    }

    companion object {
        fun refreshAll(context: Context) {
            try {
                val app = context.applicationContext
                val mgr = AppWidgetManager.getInstance(app) ?: return
                // Keep the four newer widgets in step with the legacy one.
                try { AwarenessWidgets.refreshNew(app, mgr) } catch (_: Throwable) { }
                val ids = mgr.getAppWidgetIds(ComponentName(app, AwarenessWidgetProvider::class.java))
                if (ids == null || ids.isEmpty()) return
                for (id in ids) updateOne(app, mgr, id)
            } catch (_: Throwable) {
            }
        }

        private fun updateOne(context: Context, mgr: AppWidgetManager, id: Int) {
            val focusMin = Prefs.focusMinutesToday(context)
            val goalMin = Prefs.dailyGoalMinutes(context).let { if (it <= 0) 120 else it }
            val pct = ((focusMin * 100f) / goalMin.toFloat()).toInt()
            val live = Prefs.isAnySessionLive(context) || Prefs.isBreakActive(context) || Prefs.pendingBreakPlan(context) != null
            val lastId = Prefs.lastPresetId(context, isFlow = false)
            val tpl = Prefs.getTemplates(context).firstOrNull { !it.isFlow && it.id == lastId }

            val views = RemoteViews(context.packageName, R.layout.widget_awareness)
            views.setTextViewText(R.id.widget_eyebrow, "TODAY · GOAL ${Ui.formatDuration(goalMin)}")
            views.setTextViewText(R.id.widget_value, "${Ui.formatDuration(focusMin)}  ·  $pct%")
            views.setTextViewText(
                R.id.widget_cta,
                when {
                    Prefs.isBreakActive(context) -> "Break"
                    live -> "Open"
                    tpl != null -> "▶ ${tpl.minutes}m"
                    else -> "Focus"
                }
            )

            val rootIntent = Intent(context, MainActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                putExtra(MainActivity.EXTRA_SKIP_SPLASH, true)
            }
            val rootPi = PendingIntent.getActivity(
                context,
                4601,
                rootIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            views.setOnClickPendingIntent(R.id.widget_root, rootPi)

            val ctaIntent = if (live) {
                Intent(context, SessionActivity::class.java).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                }
            } else {
                Intent(context, MainActivity::class.java).apply {
                    action = if (tpl != null) MainActivity.ACTION_SHORTCUT_START_LAST else null
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                    putExtra(MainActivity.EXTRA_SHOW_FOCUS, true)
                    putExtra(MainActivity.EXTRA_SKIP_SPLASH, true)
                }
            }
            val ctaPi = PendingIntent.getActivity(
                context,
                4602,
                ctaIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            views.setOnClickPendingIntent(R.id.widget_cta, ctaPi)
            mgr.updateAppWidget(id, views)
        }
    }
}
