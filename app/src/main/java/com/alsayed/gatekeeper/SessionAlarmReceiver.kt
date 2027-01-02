package com.alsayed.gatekeeper

import android.app.AlarmManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Handler
import android.os.Looper
import java.util.concurrent.atomic.AtomicBoolean

private fun runAlertReceiver(receiver: BroadcastReceiver, dispatch: (onDone: () -> Unit) -> Boolean) {
    val pendingResult = try {
        receiver.goAsync()
    } catch (_: Throwable) {
        null
    }
    val finished = AtomicBoolean(false)
    val handler = Handler(Looper.getMainLooper())
    lateinit var timeout: Runnable
    fun finish() {
        if (finished.compareAndSet(false, true)) {
            handler.removeCallbacks(timeout)
            try {
                pendingResult?.finish()
            } catch (_: Throwable) {
            }
        }
    }
    timeout = Runnable { finish() }
    try {
        val alerted = dispatch { finish() }
        if (alerted && pendingResult != null) {
            if (!finished.get()) {
                handler.postDelayed(timeout, 4000L)
            }
        } else {
            finish()
        }
    } catch (_: Throwable) {
        finish()
    }
}

/** المنبّه اللي بيصحّي الجهاز لنهاية الجلسة أو نهاية الاستراحة. */
class SessionAlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context?, intent: Intent?) {
        val app = context?.applicationContext ?: return
        val action = intent?.action
        if (action == SessionAlarm.ACTION_PAUSE_NUDGE) {
            if (Prefs.isSessionPaused(app) || Prefs.isFlowPaused(app)) {
                SessionCountdownNotifier.postPauseNudge(app)
            }
            return
        }
        runAlertReceiver(this) { onDone ->
            if (action == SessionAlarm.ACTION_BREAK_END) {
                SessionEndDispatch.alertBreakIfDue(app, onDone)
            } else {
                SessionEndDispatch.alertIfDue(app, onDone)
            }
        }
    }
}

/** بعد ريستارت أو منح إذن المنبّهات الدقيقة، بنعيد تسليح منبّهات الجلسة والاستراحة. */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context?, intent: Intent?) {
        val app = context?.applicationContext ?: return
        val action = intent?.action
        val isBoot = action == Intent.ACTION_BOOT_COMPLETED
        val isExactAlarmChanged = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
            action == AlarmManager.ACTION_SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED
        if (!isBoot && !isExactAlarmChanged) return
        // الحدث ده أُضيف في أندرويد 12: على 8..11 أي تطبيق يقدر يبعته بنفس الاسم، فمش بنقبله.
        if (action == AlarmManager.ACTION_SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED &&
            Build.VERSION.SDK_INT < Build.VERSION_CODES.S
        ) return
        // ريستارت في نص جلسة كان ممكن يسيب الهاتف في وضع عدم الإزعاج:
        // بنرجّع الفلتر اللي كان قبل الجلسة من نفس مسار البوت.
        try {
            DndSync.restoreIfNeeded(app)
        } catch (_: Throwable) {
        }
        try {
            if (!BreakAlarmService.isRinging()) {
                Prefs.setBreakAlarmRinging(app, false)
            }
        } catch (_: Throwable) {
        }
        try {
            ReceiptAlarm.scheduleNext(app)
        } catch (_: Throwable) {
        }
        try {
            AwarenessWidgets.refreshAll(app)
        } catch (_: Throwable) {
        }
        val allowFgs = action != Intent.ACTION_BOOT_COMPLETED
        runAlertReceiver(this) { onDone ->
            SessionAlarm.rearm(app, onDone, allowForegroundService = allowFgs)
        }
    }
}
