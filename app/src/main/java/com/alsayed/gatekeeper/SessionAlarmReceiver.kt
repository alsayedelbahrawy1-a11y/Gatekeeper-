package com.alsayed.gatekeeper

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/** المنبّه اللي بيصحّي الجهاز في وقت نهاية الجلسة. آمن لو اتنده أكتر من مرة. */
class SessionAlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context?, intent: Intent?) {
        val app = context?.applicationContext ?: return
        try {
            SessionEndDispatch.alertIfDue(app)
        } catch (_: Throwable) {
        }
    }
}

/** بعد ما الجهاز يقوم من ريستارت، منعيد تسليح منبّه الجلسة. */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context?, intent: Intent?) {
        val app = context?.applicationContext ?: return
        if (intent?.action != Intent.ACTION_BOOT_COMPLETED) return
        try {
            SessionAlarm.rearm(app)
        } catch (_: Throwable) {
        }
    }
}
