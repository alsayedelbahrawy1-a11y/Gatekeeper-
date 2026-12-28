package com.alsayed.gatekeeper

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.RingtoneManager
import android.os.Build

/**
 * إشعار نهاية جلسة التركيز: بيظهر في شريط الإشعارات، والضغط عليه بيفتح شاشة الجلسة
 * (والاستراحة لو كانت لسه شغالة). القناة بتتعمل مرة واحدة، والاسم والوصف بالعربي.
 */
object SessionEndNotifier {

    const val CHANNEL_ID = "session_end"
    private const val NOTIFICATION_ID = 4210

    private val soundAttributes: AudioAttributes by lazy {
        AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_NOTIFICATION)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
            .build()
    }

    /** بتتعمل مرة واحدة بس، ولو موجودة بتتساب زي ما هي. */
    fun ensureChannel(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
        try {
            if (manager.getNotificationChannel(CHANNEL_ID) != null) return
            val channel = NotificationChannel(
                CHANNEL_ID,
                "نهاية جلسة التركيز",
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = "تنبيه لما وقت الجلسة يخلص ويبدأ وقت الاستراحة"
                enableVibration(true)
                vibrationPattern = longArrayOf(0L, 220L, 140L, 220L, 140L, 420L)
                setSound(RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION), soundAttributes)
            }
            manager.createNotificationChannel(channel)
        } catch (_: Throwable) {
        }
    }

    /**
     * الاستراحة اللي هتيجي بعد الجلسة اللي خلصت، محسوبة بنفس قواعد Prefs
     * من غير ما نغيّر أي حالة (الخدمة مش بتقفل الجلسة ولا بتبدأ استراحة).
     */
    fun previewBreak(context: Context): Pair<Int, Boolean> {
        val minutes = Prefs.getSessionMinutes(context).coerceAtLeast(1)
        val completed = Prefs.completedSessionsToday(context) + 1
        val isLong = completed % Prefs.SESSIONS_PER_LONG_BREAK == 0
        val length = if (isLong) Prefs.longBreakMinutesFor(minutes) else Prefs.breakMinutesFor(minutes)
        return length to isLong
    }

    fun post(context: Context, breakMinutes: Int, isLong: Boolean) {
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
        ensureChannel(context)
        try {
            val open = Intent(context, SessionActivity::class.java).apply {
                addFlags(
                    Intent.FLAG_ACTIVITY_NEW_TASK or
                        Intent.FLAG_ACTIVITY_CLEAR_TOP or
                        Intent.FLAG_ACTIVITY_SINGLE_TOP
                )
            }
            val pending = PendingIntent.getActivity(
                context,
                0,
                open,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            val length = if (isLong) "Long break \u00B7 $breakMinutes min" else "Break \u00B7 $breakMinutes min"
            val notification = Notification.Builder(context, CHANNEL_ID)
                .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
                .setContentTitle("Focus session finished")
                .setContentText("$length \u00B7 protected apps stay locked until it ends.")
                .setAutoCancel(true)
                .setContentIntent(pending)
                .setCategory(Notification.CATEGORY_ALARM)
                .build()
            manager.notify(NOTIFICATION_ID, notification)
        } catch (_: Throwable) {
        }
    }
}
