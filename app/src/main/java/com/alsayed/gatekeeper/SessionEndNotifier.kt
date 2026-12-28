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

    /** قناة جديدة عشان اللي اتخلقت في 2.5 كانت بصوت ورجّة، وإعدادات القناة مبتتغيّرش بعد الإنشاء. */
    const val CHANNEL_ID = "session_end_v2"
    private const val LEGACY_CHANNEL_ID = "session_end"
    private const val NOTIFICATION_ID = 4210

    /** بتتعمل مرة واحدة بس، ولو موجودة بتتساب زي ما هي. */
    fun ensureChannel(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
        try {
            if (manager.getNotificationChannel(CHANNEL_ID) != null) {
                manager.deleteNotificationChannel(LEGACY_CHANNEL_ID)
                return
            }
            val channel = NotificationChannel(
                CHANNEL_ID,
                "نهاية جلسة التركيز",
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = "تنبيه لما وقت الجلسة يخلص ويبدأ وقت الاستراحة"
                setSound(null, null)
                enableVibration(false)
            }
            manager.createNotificationChannel(channel)
            // القناة القديمة كانت بصوت ورجّة، فبنشيلها عشان ميلعبش التنبيه مرتين.
            manager.deleteNotificationChannel(LEGACY_CHANNEL_ID)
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
     * تلات نسخ من نص الإشعار (عنوان + جسم) بالعامية المصرية، بتلف واحدة ورا التانية عشان
     * الإشعار ميبقاش شبه رسالة سيستم ولا يتكرر بنفس الكلام. الجسم فيه طول الاستراحة
     * بنفس قواعد الاستراحة العادية/الطويلة، وقصير عشان يتقرا على شاشة القفل.
     */
    fun copy(context: Context, breakMinutes: Int, isLong: Boolean): Pair<String, String> {
        val safe = breakMinutes.coerceAtLeast(1)
        val length = if (isLong) {
            when (safe) {
                1 -> "استراحة طويلة دقيقة"
                2 -> "استراحة طويلة دقيقتين"
                in 3..10 -> "استراحة طويلة $safe دقايق"
                else -> "استراحة طويلة $safe دقيقة"
            }
        } else {
            when (safe) {
                1 -> "استراحة دقيقة"
                2 -> "استراحة دقيقتين"
                in 3..10 -> "استراحة $safe دقايق"
                else -> "استراحة $safe دقيقة"
            }
        }
        val variants = listOf(
            "خلصت الجلسة" to "خد $length، ارتاح شوية وارجع كمّل.",
            "برافو عليك" to "الجلسة خلصت. خد $length وارجع كمّل.",
            "شغل حلو" to "دلوقتي $length، وارجع كمّل بعدها."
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
