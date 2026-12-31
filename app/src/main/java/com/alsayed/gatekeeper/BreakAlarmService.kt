package com.alsayed.gatekeeper

import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager

class BreakAlarmService : Service() {

    private val handler = Handler(Looper.getMainLooper())
    private var wakeLock: PowerManager.WakeLock? = null
    private var currentBreakMinutes: Int = 5
    private var currentIsLongBreak: Boolean = false
    private var foregroundActive: Boolean = false

    private val autoStopRunnable = Runnable {
        stopSelfInternal(repostQuiet = true)
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopSelfInternal(repostQuiet = true)
            return START_NOT_STICKY
        }

        if (foregroundActive) {
            handler.removeCallbacks(autoStopRunnable)
            handler.postDelayed(autoStopRunnable, MAX_ALARM_DURATION_MS)
            return START_NOT_STICKY
        }

        val passedMinutes = intent?.getIntExtra(EXTRA_BREAK_MINUTES, 0) ?: 0
        currentBreakMinutes = when {
            passedMinutes > 0 -> passedMinutes
            Prefs.breakAlarmMinutes(this) > 0 -> Prefs.breakAlarmMinutes(this)
            else -> 5
        }
        currentIsLongBreak = intent?.getBooleanExtra(EXTRA_BREAK_IS_LONG, Prefs.isBreakAlarmLong(this))
            ?: Prefs.isBreakAlarmLong(this)

        val notification = SessionEndNotifier.buildBreakAlarmNotification(this, currentBreakMinutes)
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                startForeground(
                    SessionEndNotifier.BREAK_NOTIFICATION_ID,
                    notification,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK
                )
            } else {
                startForeground(SessionEndNotifier.BREAK_NOTIFICATION_ID, notification)
            }
        } catch (_: Throwable) {
            if (ringing && Prefs.isBreakAlarmRinging(this)) {
                SessionEndNotifier.postBreakAlarmFallback(this, currentBreakMinutes)
                SessionEndAlert.startBreakAlarmLoop(this)
            }
            stopSelf()
            return START_NOT_STICKY
        }

        if (!ringing || !Prefs.isBreakAlarmRinging(this)) {
            try {
                stopForeground(STOP_FOREGROUND_REMOVE)
            } catch (_: Throwable) {
            }
            stopSelf()
            return START_NOT_STICKY
        }

        foregroundActive = true
        acquireWakeLock()
        Prefs.setBreakAlarmRinging(this, true, currentBreakMinutes, currentIsLongBreak)
        SessionEndAlert.startBreakAlarmLoop(this)

        handler.removeCallbacks(autoStopRunnable)
        handler.postDelayed(autoStopRunnable, MAX_ALARM_DURATION_MS)
        return START_NOT_STICKY
    }

    private fun acquireWakeLock() {
        try {
            val existing = wakeLock
            if (existing != null && existing.isHeld) return
            val pm = getSystemService(Context.POWER_SERVICE) as? PowerManager ?: return
            val wl = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "awareness:break_alarm")
            wl.setReferenceCounted(false)
            wl.acquire(MAX_ALARM_DURATION_MS + 5_000L)
            wakeLock = wl
        } catch (_: Throwable) {
        }
    }

    private fun releaseWakeLock() {
        val wl = wakeLock ?: return
        wakeLock = null
        try {
            if (wl.isHeld) wl.release()
        } catch (_: Throwable) {
        }
    }

    private fun stopSelfInternal(repostQuiet: Boolean) {
        handler.removeCallbacks(autoStopRunnable)
        foregroundActive = false
        ringing = false
        Prefs.setBreakAlarmRinging(this, false)
        SessionEndAlert.stopBreakAlarmLoop()
        releaseWakeLock()
        try {
            stopForeground(STOP_FOREGROUND_REMOVE)
        } catch (_: Throwable) {
        }
        if (repostQuiet) {
            SessionEndNotifier.postBreakEnd(this, currentBreakMinutes)
        } else {
            SessionEndNotifier.cancelBreakEnd(this)
        }
        stopSelf()
    }

    override fun onDestroy() {
        handler.removeCallbacks(autoStopRunnable)
        foregroundActive = false
        ringing = false
        SessionEndAlert.stopBreakAlarmLoop()
        releaseWakeLock()
        super.onDestroy()
    }

    companion object {
        const val ACTION_START = "com.alsayed.gatekeeper.BREAK_ALARM_START"
        const val ACTION_STOP = "com.alsayed.gatekeeper.BREAK_ALARM_STOP"
        const val EXTRA_BREAK_MINUTES = "extra_break_minutes"
        const val EXTRA_BREAK_IS_LONG = "extra_break_is_long"
        private const val MAX_ALARM_DURATION_MS = 10L * 60_000L

        @Volatile
        private var ringing: Boolean = false

        fun isRinging(): Boolean = ringing

        fun start(
            context: Context,
            breakMinutes: Int,
            allowForegroundService: Boolean = true,
            isLongBreak: Boolean = false
        ) {
            val app = context.applicationContext
            val safeMinutes = breakMinutes.coerceAtLeast(1)
            if (!allowForegroundService) {
                ringing = false
                Prefs.setBreakAlarmRinging(app, false)
                SessionEndNotifier.postBreakEnd(app, safeMinutes)
                SessionEndAlert.fireBreakEnd(app, null)
                return
            }

            ringing = true
            Prefs.setBreakAlarmRinging(app, true, safeMinutes, isLongBreak)
            val intent = Intent(app, BreakAlarmService::class.java).apply {
                action = ACTION_START
                putExtra(EXTRA_BREAK_MINUTES, safeMinutes)
                putExtra(EXTRA_BREAK_IS_LONG, isLongBreak)
            }
            try {
                app.startForegroundService(intent)
            } catch (_: Throwable) {
                SessionEndNotifier.postBreakAlarmFallback(app, safeMinutes)
                SessionEndAlert.startBreakAlarmLoop(app)
            }
        }

        fun stop(context: Context, repostQuietNotification: Boolean = false) {
            val app = context.applicationContext
            val mins = Prefs.breakAlarmMinutes(app).coerceAtLeast(1)
            val wasActive = ringing || Prefs.isBreakAlarmRinging(app)
            ringing = false
            Prefs.setBreakAlarmRinging(app, false)
            SessionEndAlert.stopBreakAlarmLoop()
            try {
                app.stopService(Intent(app, BreakAlarmService::class.java))
            } catch (_: Throwable) {
            }
            if (repostQuietNotification && wasActive) {
                SessionEndNotifier.postBreakEnd(app, mins)
            } else if (!repostQuietNotification) {
                SessionEndNotifier.cancelBreakEnd(app)
            }
        }
    }
}
