package com.alsayed.gatekeeper

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent

/**
 * عدّاد الجلسة الهادئ في شريط الإشعارات: زرارين بس، وبدون عرض اسم التاسك.
 */
object SessionCountdownNotifier {

    const val CHANNEL_ID = "session_countdown"
    const val NOTIFICATION_ID = 4211
    const val PAUSE_NUDGE_CHANNEL_ID = "pause_nudge_v1"
    const val PAUSE_NUDGE_NOTIFICATION_ID = 4214

    private const val REQ_PAUSE = 4221
    private const val REQ_RESUME = 4222
    private const val REQ_ADD_5M = 4223
    private const val REQ_OPEN_FOR_END = 4224
    private const val REQ_PAUSE_NUDGE_RESUME = 4232
    private const val REQ_PAUSE_NUDGE_OPEN = 4233

    private fun notifyManager(context: Context): NotificationManager? =
        context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager

    fun ensureChannel(context: Context) {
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

    private fun ensurePauseNudgeChannel(context: Context) {
        val manager = notifyManager(context) ?: return
        try {
            if (manager.getNotificationChannel(PAUSE_NUDGE_CHANNEL_ID) != null) return
            val channel = NotificationChannel(
                PAUSE_NUDGE_CHANNEL_ID,
                "Paused session reminder",
                NotificationManager.IMPORTANCE_DEFAULT
            ).apply {
                description = "A single quiet reminder when a focus session stays paused for 15 minutes"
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
            val builder = Notification.Builder(context, CHANNEL_ID)
            builder
                .setSmallIcon(R.drawable.ic_stat_meridian)
                .setContentTitle("Flow session")
                // الخدمة بتحدّث الإشعار كل دقيقة، فالثواني كانت بتظهر متجمّدة: بنعرض الدقايق بس.
                .setContentText(
                    if (paused) "Paused \u00B7 ${approxElapsedText(elapsedMs)}"
                    else approxElapsedText(elapsedMs)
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
            val builder = Notification.Builder(context, CHANNEL_ID)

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

    fun postPauseNudge(context: Context) {
        val isCdPaused = Prefs.isSessionPaused(context)
        val isFlowPaused = Prefs.isFlowPaused(context)
        if (!isCdPaused && !isFlowPaused) return
        val manager = notifyManager(context) ?: return
        ensurePauseNudgeChannel(context)
        try {
            val mins = Prefs.pauseNudgeMinutes(context)
            val titleTxt = if (isFlowPaused) "Flow paused for ${mins}m" else "Session paused for ${mins}m"
            val bodyTxt = if (isFlowPaused) {
                "${approxElapsedText(Prefs.flowElapsedMs(context))} recorded so far. Resume when ready, or finish it."
            } else {
                "${Ui.formatDuration(Prefs.getSessionMinutes(context))} countdown waiting \u00B7 ${Ui.formatClock(Prefs.pausedLeftMs(context))} left."
            }
            val openLabel = if (isFlowPaused) "Open to finish" else "Open to end"
            val notification = Notification.Builder(context, PAUSE_NUDGE_CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_stat_meridian)
                .setContentTitle(titleTxt)
                .setContentText(bodyTxt)
                .setAutoCancel(true)
                .setOnlyAlertOnce(true)
                .setVisibility(Notification.VISIBILITY_PUBLIC)
                .setCategory(Notification.CATEGORY_REMINDER)
                .setContentIntent(openSessionPending(context, PAUSE_NUDGE_NOTIFICATION_ID))
                .addAction(
                    Notification.Action.Builder(
                        0,
                        "Resume",
                        broadcastPending(context, REQ_PAUSE_NUDGE_RESUME, SessionActionReceiver.ACTION_RESUME)
                    ).build()
                )
                .addAction(
                    Notification.Action.Builder(
                        0,
                        openLabel,
                        openSessionPending(context, REQ_PAUSE_NUDGE_OPEN)
                    ).build()
                )
                .build()
            manager.notify(PAUSE_NUDGE_NOTIFICATION_ID, notification)
        } catch (_: Throwable) {
        }
    }

    fun cancelPauseNudge(context: Context) {
        val manager = notifyManager(context) ?: return
        try {
            manager.cancel(PAUSE_NUDGE_NOTIFICATION_ID)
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
