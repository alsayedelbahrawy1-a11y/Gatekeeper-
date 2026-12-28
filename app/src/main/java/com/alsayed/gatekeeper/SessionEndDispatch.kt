package com.alsayed.gatekeeper

import android.content.Context

/**
 * تنبيه نهاية الجلسة من أي مكان: الخدمة، منبّه المنبّه (AlarmManager)، أو الشاشة.
 * المكان الوحيد اللي بيقرر إذا كان التنبيه لسه مستحق — والعلامة وتسجيل الجلسة وحفظ
 * الاستراحة المعلّقة بيتنفّذوا بشكل ذري قبل الإطلاق، فالاستدعاء مرتين لنفس الجلسة
 * مبينبّهش ولا بيسجّل ولا بيعمل إشعار تاني.
 */
object SessionEndDispatch {

    /** بيرجّع true لو التنبيه اتطلق من الاستدعاء ده. */
    fun alertIfDue(context: Context): Boolean = alertIfDue(context, null)

    /** نفس [alertIfDue] مع callback اختياري يتنادى بعد ما صوت التنبيه يخلص (للـBroadcastReceiver). */
    @Synchronized
    fun alertIfDue(context: Context, onComplete: (() -> Unit)?): Boolean {
        val plan = Prefs.claimAndCompleteSessionEnd(context) ?: return false
        SessionAlarm.cancel(context)
        SessionEndNotifier.post(context, plan.minutes, plan.isLong)
        try {
            SessionEndAlert.fire(context, onComplete)
        } catch (_: Throwable) {
            onComplete?.invoke()
        }
        return true
    }
}
