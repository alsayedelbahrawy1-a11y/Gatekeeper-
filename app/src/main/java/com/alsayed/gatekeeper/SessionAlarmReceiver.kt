package com.alsayed.gatekeeper

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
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

/** المنبّه اللي بيصحّي الجهاز في وقت نهاية الجلسة. آمن لو اتنده أكتر من مرة. */
class SessionAlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context?, intent: Intent?) {
        val app = context?.applicationContext ?: return
        runAlertReceiver(this) { onDone ->
            SessionEndDispatch.alertIfDue(app, onDone)
        }
    }
}

/** بعد ما الجهاز يقوم من ريستارت، منعيد تسليح منبّه الجلسة. */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context?, intent: Intent?) {
        val app = context?.applicationContext ?: return
        if (intent?.action != Intent.ACTION_BOOT_COMPLETED) return
        runAlertReceiver(this) { onDone ->
            SessionAlarm.rearm(app, onDone)
        }
    }
}
