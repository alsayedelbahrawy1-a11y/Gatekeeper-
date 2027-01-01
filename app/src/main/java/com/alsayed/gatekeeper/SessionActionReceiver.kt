package com.alsayed.gatekeeper

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/**
 * يستقبل أزرار الإشعار التفاعلي للجلسة: Pause / Resume / +5m.
 * (زر End early وهو Paused بيفتح SessionActivity مباشرة عشان المستخدم يضغط 5 ثوانٍ.)
 */
class SessionActionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context?, intent: Intent?) {
        val app = context?.applicationContext ?: return
        when (intent?.action) {
            ACTION_PAUSE -> {
                if (Prefs.isFlowActive(app)) {
                    Prefs.pauseFlowSession(app)
                    DndSync.sync(app, shouldBeActive = false)
                    SessionAlarm.schedulePauseNudge(app)
                } else if (Prefs.isSessionActive(app)) {
                    Prefs.pauseSession(app)
                    SessionAlarm.cancel(app)
                    DndSync.sync(app, shouldBeActive = false)
                    SessionAlarm.schedulePauseNudge(app)
                }
            }
            ACTION_RESUME -> {
                SessionAlarm.cancelPauseNudge(app)
                SessionCountdownNotifier.cancelPauseNudge(app)
                if (Prefs.isFlowPaused(app)) {
                    Prefs.resumeFlowSession(app)
                    DndSync.sync(app, shouldBeActive = true)
                } else if (Prefs.isSessionPaused(app)) {
                    Prefs.resumeSession(app)
                    val end = Prefs.getSessionEnd(app)
                    if (end > System.currentTimeMillis()) {
                        SessionAlarm.schedule(app, end)
                        DndSync.sync(app, shouldBeActive = true)
                    } else {
                        SessionEndDispatch.alertIfDue(app)
                    }
                }
            }
            ACTION_ADD_5M -> {
                val wasActive = Prefs.isSessionActive(app)
                val newEnd = Prefs.addSessionMinutes(app, 5)
                if (newEnd > System.currentTimeMillis()) {
                    SessionAlarm.schedule(app, newEnd)
                } else if (wasActive) {
                    SessionEndDispatch.alertIfDue(app)
                }
            }
            ACTION_STOP_BREAK_ALARM -> {
                BreakAlarmService.stop(app, repostQuietNotification = true)
            }
        }
        // الإشعار بيتحدّث من هنا مباشرةً، عشان الأزرار تشتغل حتى لو خدمة إمكانية الوصول مقفولة.
        syncCountdownNotification(app)
        GatekeeperService.instance?.ensureTickerRunning()
    }

    /** يعكس حالة الجلسة الحالية على إشعار العدّاد من غير ما يستنى الخدمة. */
    private fun syncCountdownNotification(app: Context) {
        try {
            when {
                Prefs.isFlowActive(app) || Prefs.isFlowPaused(app) -> {
                    SessionCountdownNotifier.updateFlow(
                        app,
                        Prefs.flowElapsedMs(app),
                        paused = Prefs.isFlowPaused(app)
                    )
                }
                Prefs.isSessionActive(app) -> {
                    val total = Prefs.getSessionMinutes(app).coerceAtLeast(1)
                    SessionCountdownNotifier.update(app, total, Prefs.sessionLeftMs(app), paused = false)
                }
                Prefs.isSessionPaused(app) -> {
                    val total = Prefs.getSessionMinutes(app).coerceAtLeast(1)
                    SessionCountdownNotifier.update(app, total, Prefs.pausedLeftMs(app), paused = true)
                }
                else -> SessionCountdownNotifier.cancel(app)
            }
        } catch (_: Throwable) {
        }
    }

    companion object {
        const val ACTION_PAUSE = "com.alsayed.gatekeeper.SESSION_ACTION_PAUSE"
        const val ACTION_RESUME = "com.alsayed.gatekeeper.SESSION_ACTION_RESUME"
        const val ACTION_ADD_5M = "com.alsayed.gatekeeper.SESSION_ACTION_ADD_5M"
        const val ACTION_STOP_BREAK_ALARM = "com.alsayed.gatekeeper.ACTION_STOP_BREAK_ALARM"
    }
}
