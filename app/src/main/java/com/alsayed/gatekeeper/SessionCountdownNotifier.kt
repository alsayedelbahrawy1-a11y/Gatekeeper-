package com.alsayed.gatekeeper

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build

/**
 * عدّاد الجلسة الهادئ في شريط الإشعارات: زرارين بس، وبدون عرض اسم التاسك.
 */
object SessionCountdownNotifier {

    const val CHANNEL_ID = "session_countdown"
    const val NOTIFICATION_ID = 4211

    private const val REQ_PAUSE = 4221
    private const val REQ_RESUME = 4222
    private const val REQ_ADD_5M = 4223
    private const val REQ_OPEN_FOR_END = 4224

    private fun notifyManager(context: Context): NotificationManager? =
        context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager

    fun ensureChannel(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = notifyManager(context) ?: return
        try {
            if (manager.getNotificationChannel(CHANNEL_ID) != null) return
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Focus session countdown",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "A quiet ongoing notification with the time left in a focus session"
                setSound(null, null)
                enableVibration(false)
                setShowBadge(false)
            }
            manager.createNotificationChannel(channel)
        } catch (_: Throwable) {
        }
    }

    fun title(totalMinutes: Int): String {
        val minutes = totalMinutes.coerceAtLeast(1)
        return if (minutes == 1) "1-minute focus session" else "$minutes-minute focus session"
    }

    fun leftText(leftMs: Long): String = "${Ui.formatClock(leftMs)} left"

    fun approxLeftText(leftMs: Long): String {
        val clamped = leftMs.coerceAtLeast(0L)
        if (clamped < 60_000L) return "< 1m left"
        val totalMin = ((clamped + 59_999L) / 60_000L).toInt()
        return "${Ui.formatDuration(totalMin)} left"
    }

    fun approxElapsedText(elapsedMs: Long): String {
        val totalMin = (elapsedMs.coerceAtLeast(0L) / 60_000L).toInt()
        return "${Ui.formatDuration(totalMin)} elapsed"
    }

    fun pausedText(leftMs: Long): String = "Paused \u00B7 ${Ui.formatClock(leftMs)} left"

    private fun broadcastPending(context: Context, reqCode: Int, action: String): PendingIntent {
        val intent = Intent(context, SessionActionReceiver::class.java).apply {
            this.action = action
        }
        return PendingIntent.getBroadcast(
            context,
            reqCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    private fun openSessionPending(context: Context, reqCode: Int): PendingIntent {
        val open = Intent(context, SessionActivity::class.java).apply {
            addFlags(
                Intent.FLAG_ACTIVITY_NEW_TASK or
                    Intent.FLAG_ACTIVITY_CLEAR_TOP or
                    Intent.FLAG_ACTIVITY_SINGLE_TOP
            )
        }
        return PendingIntent.getActivity(
            context,
            reqCode,
            open,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    /** إشعار جلسة Flow: عدّاد تصاعدي، Pause/Resume و Finish. */
    fun updateFlow(context: Context, elapsedMs: Long, paused: Boolean) {
        val manager = notifyManager(context) ?: return
        ensureChannel(context)
        try {
            val builder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                Notification.Builder(context, CHANNEL_ID)
            } else {
                @Suppress("DEPRECATION")
                Notification.Builder(context).setPriority(Notification.PRIORITY_LOW)
            }
            builder
                .setSmallIcon(R.drawable.ic_stat_meridian)
                .setContentTitle("Flow session")
                // الخدمة بتحدّث الإشعار كل دقيقة، فالثواني كانت بتظهر متجمّدة: بنعرض الدقايق بس.
                .setContentText(
                    if (paused) "Paused \u00B7 ${elapsedMs / 60_000L} min elapsed"
                    else "${elapsedMs / 60_000L} min elapsed"
                )
                .setOngoing(true)
                .setAutoCancel(false)
                .setOnlyAlertOnce(true)
                .setShowWhen(false)
                .setVisibility(Notification.VISIBILITY_PUBLIC)
                .setCategory(Notification.CATEGORY_STOPWATCH)
                .setContentIntent(openSessionPending(context, NOTIFICATION_ID))

            if (paused) {
                builder.addAction(
                    Notification.Action.Builder(
                        0,
                        "Resume",
                        broadcastPending(context, REQ_RESUME, SessionActionReceiver.ACTION_RESUME)
                    ).build()
                )
                builder.addAction(
                    Notification.Action.Builder(
                        0,
                        "Finish",
                        openSessionPending(context, REQ_OPEN_FOR_END)
                    ).build()
                )
            } else {
                builder.addAction(
                    Notification.Action.Builder(
                        0,
                        "Pause",
                        broadcastPending(context, REQ_PAUSE, SessionActionReceiver.ACTION_PAUSE)
                    ).build()
                )
            }
            manager.notify(NOTIFICATION_ID, builder.build())
        } catch (_: Throwable) {
        }
    }

    fun update(context: Context, totalMinutes: Int, leftMs: Long, paused: Boolean) {
        val manager = notifyManager(context) ?: return
        ensureChannel(context)
        try {
            val builder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                Notification.Builder(context, CHANNEL_ID)
            } else {
                @Suppress("DEPRECATION")
                Notification.Builder(context).setPriority(Notification.PRIORITY_LOW)
            }

            builder
                .setSmallIcon(R.drawable.ic_stat_meridian)
                .setContentTitle(title(totalMinutes))
                .setContentText(if (paused) pausedText(leftMs) else approxLeftText(leftMs))
                .setOngoing(true)
                .setAutoCancel(false)
                .setOnlyAlertOnce(true)
                .setShowWhen(!paused)
                .setUsesChronometer(!paused)
                .setChronometerCountDown(true)
                .setWhen(System.currentTimeMillis() + leftMs.coerceAtLeast(0L))
                .setVisibility(Notification.VISIBILITY_PUBLIC)
                .setCategory(Notification.CATEGORY_STOPWATCH)
                .setContentIntent(openSessionPending(context, NOTIFICATION_ID))

            if (paused) {
                builder.addAction(
                    Notification.Action.Builder(
                        0,
                        "Resume",
                        broadcastPending(context, REQ_RESUME, SessionActionReceiver.ACTION_RESUME)
                    ).build()
                )
                // يفتح التطبيق لإتمام ضغطة الـ 5 ثواني على End early.
                builder.addAction(
                    Notification.Action.Builder(
                        0,
                        "End early",
                        openSessionPending(context, REQ_OPEN_FOR_END)
                    ).build()
                )
            } else {
                builder.addAction(
                    Notification.Action.Builder(
                        0,
                        "Pause",
                        broadcastPending(context, REQ_PAUSE, SessionActionReceiver.ACTION_PAUSE)
                    ).build()
                )
                builder.addAction(
                    Notification.Action.Builder(
                        0,
                        "+5m",
                        broadcastPending(context, REQ_ADD_5M, SessionActionReceiver.ACTION_ADD_5M)
                    ).build()
                )
            }

            manager.notify(NOTIFICATION_ID, builder.build())
        } catch (_: Throwable) {
        }
    }

    fun cancel(context: Context) {
        val manager = notifyManager(context) ?: return
        try {
            manager.cancel(NOTIFICATION_ID)
        } catch (_: Throwable) {
        }
    }
}
