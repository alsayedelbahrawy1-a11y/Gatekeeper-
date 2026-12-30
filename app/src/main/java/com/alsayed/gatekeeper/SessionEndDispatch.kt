package com.alsayed.gatekeeper

import android.content.Context

/**
 * تنبيه نهاية الجلسة ونهاية الاستراحة من أي مكان بشكل ذري يمنع التكرار.
 */
object SessionEndDispatch {

    fun alertIfDue(context: Context): Boolean = alertIfDue(context, null)

    @Synchronized
    fun alertIfDue(context: Context, onComplete: (() -> Unit)?): Boolean {
        val plan = Prefs.claimAndCompleteSessionEnd(context) ?: return false
        SessionAlarm.cancel(context)
        DndSync.restoreIfNeeded(context)
        SessionEndNotifier.post(context, plan.minutes, plan.isLong)
        try {
            SessionEndAlert.fire(context, onComplete)
        } catch (_: Throwable) {
            onComplete?.invoke()
        }
        return true
    }

    fun alertBreakIfDue(context: Context): Boolean = alertBreakIfDue(context, null)

    @Synchronized
    fun alertBreakIfDue(context: Context, onComplete: (() -> Unit)?): Boolean {
        val breakMinutes = Prefs.claimAndEndBreak(context) ?: return false
        SessionAlarm.cancelBreak(context)
        SessionEndNotifier.postBreakEnd(context, breakMinutes)
        try {
            SessionEndAlert.fireBreakEnd(context, onComplete)
        } catch (_: Throwable) {
            onComplete?.invoke()
        }
        return true
    }
}
