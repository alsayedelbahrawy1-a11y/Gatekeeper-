package com.alsayed.gatekeeper

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build

/**
 * إشعار نهاية جلسة التركيز: بيظهر في شريط الإشعارات، والضغط عليه بيفتح شاشة الجلسة
 * (والاستراحة لو كانت لسه شغالة).
 *
 * القناة ساكتة عن قصد: الرجّة والصوت بيتطلعوا من SessionEndAlert على ستريم المنبّه،
 * فالإشعار بيدي شريط بس ومبيكررش نفس الصوت ولا نفس الرجّة. أهميته عالية عشان يطلع
 * في وش المستخدم (heads-up) من غير ما يزوّد صوت.
 */
object SessionEndNotifier {

    /**
     * قناة v3: اللي اتخلقت في 2.5 و2.6 كان اسمها عربي، وأندرويد مبيسيبهاش تغيّر اسم
     * قناة بعد إنشائها — فبنعمل قناة جديدة بالاسم الإنجليزي ونستعملها، والقديمة بتتشال.
     */
    const val CHANNEL_ID = "session_end_v3"
    private val LEGACY_CHANNEL_IDS = listOf("session_end", "session_end_v2")
    private const val NOTIFICATION_ID = 4210

    /** بتتعمل مرة واحدة بس، ولو موجودة بتتساب زي ما هي. */
    fun ensureChannel(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
        try {
            if (manager.getNotificationChannel(CHANNEL_ID) == null) {
                val channel = NotificationChannel(
                    CHANNEL_ID,
                    "Session end",
                    NotificationManager.IMPORTANCE_HIGH
                ).apply {
                    description = "Alerts you when a focus session ends and a break starts"
                    setSound(null, null)
                    enableVibration(false)
                }
                manager.createNotificationChannel(channel)
            }
            // القنوات القديمة (العربية في 2.5 و2.6) بتتشال: كان صوتها ورجّة، واسمها
            // العربي مش بيتغيّر، فمش عايزينها تبان في الإعدادات جانب القناة الجديدة.
            for (legacy in LEGACY_CHANNEL_IDS) manager.deleteNotificationChannel(legacy)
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

    /**
     * Three English variants of the notification copy (title + body), rotated one after the
     * other so the notification does not read like a system message or repeat itself.
     * The body carries the break length and stays short enough to read on a lock screen.
     */
    fun copy(context: Context, breakMinutes: Int, isLong: Boolean): Pair<String, String> {
        val safe = breakMinutes.coerceAtLeast(1)
        val length = if (isLong) "a $safe-minute long break" else "a $safe-minute break"
        val variants = listOf(
            "Session complete" to "Take $length, then come back and keep going.",
            "Nice work" to "Session done. Take $length and pick it back up after.",
            "Focus logged" to "You earned $length. Stand up, then come back."
        )
        val index = Prefs.nextSessionEndNotificationVariant(context, variants.size)
        return variants[index]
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
            val texts = copy(context, breakMinutes, isLong)
            val builder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                Notification.Builder(context, CHANNEL_ID)
            } else {
                @Suppress("DEPRECATION")
                Notification.Builder(context)
                    .setPriority(Notification.PRIORITY_HIGH)
            }
            val notification = builder
                .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
                .setContentTitle(texts.first)
                .setContentText(texts.second)
                .setAutoCancel(true)
                .setContentIntent(pending)
                .setCategory(Notification.CATEGORY_ALARM)
                .build()
            manager.notify(NOTIFICATION_ID, notification)
        } catch (_: Throwable) {
        }
    }
}
