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
                } else if (Prefs.isSessionActive(app)) {
                    Prefs.pauseSession(app)
                    SessionAlarm.cancel(app)
                    DndSync.sync(app, shouldBeActive = false)
                }
            }
            ACTION_RESUME -> {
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
                val newEnd = Prefs.addSessionMinutes(app, 5)
                if (newEnd > System.currentTimeMillis()) {
                    SessionAlarm.schedule(app, newEnd)
                }
            }
        }
        GatekeeperService.instance?.ensureTickerRunning()
    }

    companion object {
        const val ACTION_PAUSE = "com.alsayed.gatekeeper.SESSION_ACTION_PAUSE"
        const val ACTION_RESUME = "com.alsayed.gatekeeper.SESSION_ACTION_RESUME"
        const val ACTION_ADD_5M = "com.alsayed.gatekeeper.SESSION_ACTION_ADD_5M"
    }
}
