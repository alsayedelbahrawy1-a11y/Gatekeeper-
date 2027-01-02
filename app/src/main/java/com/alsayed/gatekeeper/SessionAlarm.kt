package com.alsayed.gatekeeper

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build

/**
 * منبّه نهاية الجلسة ومنبّه نهاية الاستراحة (برموز طلب مختلفة عشان ميغطوش على بعض).
 */
object SessionAlarm {

    private const val REQUEST_CODE_SESSION = 4301
    private const val REQUEST_CODE_BREAK = 4302
    private const val REQUEST_CODE_PAUSE_NUDGE = 4303
    const val PAUSE_NUDGE_DELAY_MS = 15L * 60_000L

    const val ACTION_SESSION_END = "com.alsayed.gatekeeper.ACTION_SESSION_END"
    const val ACTION_BREAK_END = "com.alsayed.gatekeeper.ACTION_BREAK_END"
    const val ACTION_PAUSE_NUDGE = "com.alsayed.gatekeeper.ACTION_PAUSE_NUDGE"

    fun canScheduleExact(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return true
        val manager = context.getSystemService(AlarmManager::class.java) ?: return false
        return try {
            manager.canScheduleExactAlarms()
        } catch (_: Throwable) {
            false
        }
    }

    private fun pending(context: Context, requestCode: Int, action: String): PendingIntent? = try {
        val intent = Intent(context, SessionAlarmReceiver::class.java).apply {
            this.action = action
        }
        PendingIntent.getBroadcast(
            context,
            requestCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    } catch (_: Throwable) {
        null
    }

    private fun scheduleAt(context: Context, endAt: Long, requestCode: Int, action: String) {
        if (endAt <= System.currentTimeMillis()) return
        val manager = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
        val intent = pending(context, requestCode, action) ?: return
        try {
            if (canScheduleExact(context)) {
                manager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, endAt, intent)
            } else {
                manager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, endAt, intent)
            }
        } catch (_: Throwable) {
            try {
                manager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, endAt, intent)
            } catch (_: Throwable) {
            }
        }
    }

    private fun cancelFor(context: Context, requestCode: Int, action: String) {
        val manager = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
        val intent = pending(context, requestCode, action) ?: return
        try {
            manager.cancel(intent)
            intent.cancel()
        } catch (_: Throwable) {
        }
    }

    fun schedule(context: Context, endAt: Long) {
        scheduleAt(context, endAt, REQUEST_CODE_SESSION, ACTION_SESSION_END)
    }

    fun cancel(context: Context) {
        cancelFor(context, REQUEST_CODE_SESSION, ACTION_SESSION_END)
    }

    fun scheduleBreak(context: Context, endAt: Long) {
        scheduleAt(context, endAt, REQUEST_CODE_BREAK, ACTION_BREAK_END)
    }

    fun cancelBreak(context: Context) {
        cancelFor(context, REQUEST_CODE_BREAK, ACTION_BREAK_END)
    }

    fun schedulePauseNudge(context: Context, delayMs: Long = -1L) {
        val effectiveDelay = if (delayMs > 0L) delayMs else Prefs.pauseNudgeMinutes(context) * 60_000L
        if (effectiveDelay <= 0L) return
        val manager = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
        val intent = pending(context, REQUEST_CODE_PAUSE_NUDGE, ACTION_PAUSE_NUDGE) ?: return
        val triggerAt = System.currentTimeMillis() + effectiveDelay
        try {
            manager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAt, intent)
        } catch (_: Throwable) {
        }
    }

    fun cancelPauseNudge(context: Context) {
        cancelFor(context, REQUEST_CODE_PAUSE_NUDGE, ACTION_PAUSE_NUDGE)
    }

    fun rearm(context: Context) {
        rearm(context, null)
    }

    fun rearm(
        context: Context,
        onAlertDone: (() -> Unit)?,
        allowForegroundService: Boolean = true
    ): Boolean {
        val now = System.currentTimeMillis()
        val sessionEnd = Prefs.getSessionEnd(context)
        val breakEnd = Prefs.getBreakEnd(context)
        var alerted = false

        when {
            sessionEnd > now -> schedule(context, sessionEnd)
            Prefs.sessionEndAlertPending(context) -> {
                alerted = SessionEndDispatch.alertIfDue(context, onAlertDone)
            }
        }

        when {
            breakEnd > now -> scheduleBreak(context, breakEnd)
            Prefs.breakEndAlertPending(context) && !alerted -> {
                alerted = SessionEndDispatch.alertBreakIfDue(context, onAlertDone, allowForegroundService)
            }
        }

        return alerted
    }
}
