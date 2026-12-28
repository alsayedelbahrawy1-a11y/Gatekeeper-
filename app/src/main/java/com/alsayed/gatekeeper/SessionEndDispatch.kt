package com.alsayed.gatekeeper

import android.content.Context

/**
 * تنبيه نهاية الجلسة من أي مكان: الخدمة، منبّه المنبّه (AlarmManager)، أو الشاشة.
 * المكان الوحيد اللي بيقرر إذا كان التنبيه لسه مستحق — والعلامة بتتسجّل قبل الإطلاق،
 * فالاستدعاء مرتين لنفس الجلسة مبينبّهش تاني.
 */
object SessionEndDispatch {

    /** بيرجّع true لو التنبيه اتطلق من الاستدعاء ده. */
    fun alertIfDue(context: Context): Boolean {
        val end = Prefs.getSessionEnd(context)
        if (end <= 0L) return false
        if (System.currentTimeMillis() < end) return false
        if (Prefs.alertedSessionEnd(context) == end) return false
        Prefs.markSessionEndAlerted(context, end)
        SessionEndAlert.fire(context)
        val plan = SessionEndNotifier.previewBreak(context)
        SessionEndNotifier.post(context, plan.first, plan.second)
        return true
    }
}
