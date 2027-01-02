package com.alsayed.gatekeeper

import android.content.Context

object SessionEndDispatch {

    fun alertIfDue(context: Context): Boolean = alertIfDue(context, null)

    @Synchronized
    fun alertIfDue(context: Context, onComplete: (() -> Unit)?): Boolean {
        val plan = Prefs.claimAndCompleteSessionEnd(context) ?: return false
        SessionAlarm.cancel(context)
        SessionCountdownNotifier.cancel(context)
        DndSync.restoreIfNeeded(context)
        SessionEndNotifier.post(context, plan.minutes, plan.isLong)
        AwarenessWidgets.refreshAll(context)
        try {
            SessionEndAlert.fire(context, onComplete)
        } catch (_: Throwable) {
            onComplete?.invoke()
        }
        return true
    }

    fun alertBreakIfDue(context: Context): Boolean = alertBreakIfDue(context, null, true)

    fun alertBreakIfDue(context: Context, onComplete: (() -> Unit)?): Boolean =
        alertBreakIfDue(context, onComplete, true)

    @Synchronized
    fun alertBreakIfDue(
        context: Context,
        onComplete: (() -> Unit)?,
        allowForegroundService: Boolean
    ): Boolean {
        val (breakMinutes, isLong) = Prefs.claimAndEndBreakPlan(context) ?: return false
        SessionAlarm.cancelBreak(context)
        BreakAlarmService.start(context, breakMinutes, allowForegroundService, isLong)
        AwarenessWidgets.refreshAll(context)
        onComplete?.invoke()
        return true
    }
}
