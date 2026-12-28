package com.alsayed.gatekeeper

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build

/**
 * منبّه نهاية الجلسة: AlarmManager بيصحّي الجهاز في وقت النهاية حتى لو الموبايل نايم.
 * لو إذن المنبّهات الدقيقة مش متاح بنستخدم setAndAllowWhileIdle، اللي بيصحّي برضه
 * بس مش مضمون بالثانية.
 */
object SessionAlarm {

    private const val REQUEST_CODE = 4301

    fun canScheduleExact(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return true
        val manager = context.getSystemService(AlarmManager::class.java) ?: return false
        return try {
            manager.canScheduleExactAlarms()
        } catch (_: Throwable) {
            false
        }
    }

    private fun pending(context: Context): PendingIntent? = try {
        PendingIntent.getBroadcast(
            context,
            REQUEST_CODE,
            Intent(context, SessionAlarmReceiver::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    } catch (_: Throwable) {
        null
    }

    fun schedule(context: Context, endAt: Long) {
        if (endAt <= System.currentTimeMillis()) return
        val manager = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
        val intent = pending(context) ?: return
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

    fun cancel(context: Context) {
        val manager = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
        val intent = pending(context) ?: return
        try {
            manager.cancel(intent)
            intent.cancel()
        } catch (_: Throwable) {
        }
    }

    /** بعد ريستارت: بنعيد تسليح المنبّه لو الجلسة لسه شغالة، أو بننبّه فورًا لو فاتت. */
    fun rearm(context: Context) {
        rearm(context, null)
    }

    /** نفس [rearm] مع callback اختياري لبث الريستارت (goAsync) وبيرجّع true لو أطلق تنبيهًا. */
    fun rearm(context: Context, onAlertDone: (() -> Unit)?): Boolean {
        val end = Prefs.getSessionEnd(context)
        return when {
            end > System.currentTimeMillis() -> {
                schedule(context, end)
                false
            }
            Prefs.sessionEndAlertPending(context) -> SessionEndDispatch.alertIfDue(context, onAlertDone)
            else -> false
        }
    }
}
