package com.alsayed.gatekeeper

import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Handler
import android.os.Looper
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.concurrent.atomic.AtomicBoolean

/**
 * جدولة وإرسال إشعار الإيصال اليومي آخر اليوم (حتى لو اليوم فاضي بدون نشاط).
 */
object ReceiptAlarm {

    const val CHANNEL_ID = "daily_receipt_v1"
    const val NOTIFICATION_ID = 4290
    private const val REQUEST_CODE = 4390
    const val ACTION_DAILY_RECEIPT = "com.alsayed.gatekeeper.ACTION_DAILY_RECEIPT"

    private fun pending(context: Context): PendingIntent? = try {
        val intent = Intent(context, ReceiptAlarmReceiver::class.java).apply {
            action = ACTION_DAILY_RECEIPT
        }
        PendingIntent.getBroadcast(
            context,
            REQUEST_CODE,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    } catch (_: Throwable) {
        null
    }

    fun ensureChannel(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
        try {
            if (manager.getNotificationChannel(CHANNEL_ID) != null) return
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Daily receipt",
                NotificationManager.IMPORTANCE_DEFAULT
            ).apply {
                description = "A calm nightly notification linking to your daily receipt"
                setShowBadge(false)
            }
            manager.createNotificationChannel(channel)
        } catch (_: Throwable) {
        }
    }

    fun cancel(context: Context) {
        val manager = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
        val pi = pending(context) ?: return
        try {
            manager.cancel(pi)
            pi.cancel()
        } catch (_: Throwable) {
        }
    }

    fun scheduleNext(context: Context) {
        val app = context.applicationContext
        if (!Prefs.isOnboarded(app) || !Prefs.isReceiptNotifEnabled(app)) {
            cancel(app)
            return
        }
        val manager = app.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
        val pi = pending(app) ?: return
        val hour = Prefs.receiptNotifHour(app)
        val minute = Prefs.receiptNotifMinute(app)
        val cal = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, hour)
            set(Calendar.MINUTE, minute)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
            if (timeInMillis <= System.currentTimeMillis() + 5_000L) {
                add(Calendar.DAY_OF_YEAR, 1)
            }
        }
        val triggerAt = cal.timeInMillis
        try {
            if (SessionAlarm.canScheduleExact(app)) {
                manager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAt, pi)
            } else {
                manager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAt, pi)
            }
        } catch (_: Throwable) {
            try {
                manager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAt, pi)
            } catch (_: Throwable) {
            }
        }
    }

    fun postNow(context: Context) {
        val app = context.applicationContext
        if (!Prefs.isOnboarded(app) || !Prefs.isReceiptNotifEnabled(app)) return
        val today = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
        if (Prefs.receiptNotifLastDay(app) == today) return

        // إذن الإشعارات مقفول: مفيش إشعار بيوصل، فمش بنعلّم اليوم كأنه اتبعت.
        if (AppPermissions.notificationsState(app) != AppPermissions.State.ON) return

        // المنبّه ممكن يوصل بعد نص الليل لو الموبايل كان مقفول. اليوم بقى يوم جديد،
        // فمش بنبعت إيصال فاضي عنه ولا بنعلّمه؛ بنستنى ميعاد بكرة.
        val nowCal = Calendar.getInstance()
        val nowMinute = nowCal.get(Calendar.HOUR_OF_DAY) * 60 + nowCal.get(Calendar.MINUTE)
        val dueMinute = Prefs.receiptNotifHour(app) * 60 + Prefs.receiptNotifMinute(app)
        if (nowMinute < dueMinute - 180) return

        val manager = app.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
        ensureChannel(app)

        val model = try {
            DailyReceipt.buildModel(app, today)
        } catch (_: Throwable) {
            return
        }

        val isEmpty = model.focusMinutes == 0 && model.heldCount == 0 && model.passesCount == 0
        val title = if (isEmpty) "Today\u2019s receipt is empty" else "Your daily receipt is ready"
        val body = if (isEmpty) {
            "Quiet day \u2014 nothing recorded today. Tap to view."
        } else {
            "${Ui.formatDuration(model.focusMinutes)} focused \u00B7 ${model.heldCount} held \u00B7 ${model.passesCount} passes. Tap to view."
        }

        val open = Intent(app, MainActivity::class.java).apply {
            addFlags(
                Intent.FLAG_ACTIVITY_NEW_TASK or
                    Intent.FLAG_ACTIVITY_CLEAR_TOP or
                    Intent.FLAG_ACTIVITY_SINGLE_TOP
            )
            putExtra(MainActivity.EXTRA_OPEN_RECEIPT_DATE, today)
        }
        val openPending = PendingIntent.getActivity(
            app,
            NOTIFICATION_ID,
            open,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        try {
            val builder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                Notification.Builder(app, CHANNEL_ID)
            } else {
                @Suppress("DEPRECATION")
                Notification.Builder(app).setPriority(Notification.PRIORITY_DEFAULT)
            }
            val notification = builder
                .setSmallIcon(R.drawable.ic_stat_meridian)
                .setContentTitle(title)
                .setContentText(body)
                .setAutoCancel(true)
                .setContentIntent(openPending)
                .build()
            manager.notify(NOTIFICATION_ID, notification)
            Prefs.markReceiptNotifSentToday(app, today)
        } catch (_: Throwable) {
        }
    }
}

class ReceiptAlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context?, intent: Intent?) {
        val app = context?.applicationContext ?: return
        if (intent?.action != ReceiptAlarm.ACTION_DAILY_RECEIPT) return
        val pendingResult = try {
            goAsync()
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
        if (pendingResult != null) {
            handler.postDelayed(timeout, 6000L)
        }
        Thread {
            try {
                ReceiptAlarm.postNow(app)
                ReceiptAlarm.scheduleNext(app)
            } catch (_: Throwable) {
            } finally {
                finish()
            }
        }.start()
    }
}
