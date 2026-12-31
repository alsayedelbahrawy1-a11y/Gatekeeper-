package com.alsayed.gatekeeper

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent

/**
 * إشعار نهاية جلسة التركيز وإشعار نهاية الاستراحة.
 * القنوات ساكتة عن قصد لأن الصوت والرجّة بيطلعوا من SessionEndAlert على ستريم المنبّه.
 */
object SessionEndNotifier {

    const val CHANNEL_ID = "session_end_v3"
    private val LEGACY_CHANNEL_IDS = listOf("session_end", "session_end_v2")
    private const val NOTIFICATION_ID = 4210

    const val BREAK_CHANNEL_ID = "break_end_v1"
    const val BREAK_NOTIFICATION_ID = 4212
    private const val REQ_START_NEXT = 4230
    private const val REQ_STOP_ALARM = 4231

    fun ensureChannel(context: Context) {
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
        try {
            if (manager.getNotificationChannel(CHANNEL_ID) == null) {
                val channel = NotificationChannel(
                    CHANNEL_ID,
                    "Session end",
                    NotificationManager.IMPORTANCE_HIGH
                ).apply {
                    description = "Alerts you when a focus session ends and a break is ready"
                    setSound(null, null)
                    enableVibration(false)
                }
                manager.createNotificationChannel(channel)
            }
            if (manager.getNotificationChannel(BREAK_CHANNEL_ID) == null) {
                val breakChannel = NotificationChannel(
                    BREAK_CHANNEL_ID,
                    "Break end",
                    NotificationManager.IMPORTANCE_HIGH
                ).apply {
                    description = "Alerts you when a break finishes so you can start the next session"
                    setSound(null, null)
                    enableVibration(false)
                }
                manager.createNotificationChannel(breakChannel)
            }
            LEGACY_CHANNEL_IDS.forEach { manager.deleteNotificationChannel(it) }
        } catch (_: Throwable) {
        }
    }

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
            val builder = Notification.Builder(context, CHANNEL_ID)
            val notification = builder
                .setSmallIcon(R.drawable.ic_stat_meridian)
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

    fun postBreakEnd(context: Context, breakMinutes: Int) {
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
            val openPending = PendingIntent.getActivity(
                context,
                BREAK_NOTIFICATION_ID,
                open,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )

            val nextMins = Prefs.lastSessionMinutes(context)
            val startNext = Intent(context, SessionActivity::class.java).apply {
                addFlags(
                    Intent.FLAG_ACTIVITY_NEW_TASK or
                        Intent.FLAG_ACTIVITY_CLEAR_TOP or
                        Intent.FLAG_ACTIVITY_SINGLE_TOP
                )
                putExtra(SessionActivity.EXTRA_START_MINUTES, nextMins)
            }
            val startNextPending = PendingIntent.getActivity(
                context,
                REQ_START_NEXT,
                startNext,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )

            val builder = Notification.Builder(context, BREAK_CHANNEL_ID)
            val nextAction = Notification.Action.Builder(
                0,
                "Start next session (${Ui.formatDuration(nextMins)})",
                startNextPending
            ).build()
            val safe = breakMinutes.coerceAtLeast(1)
            val notification = builder
                .setSmallIcon(R.drawable.ic_stat_meridian)
                .setContentTitle("Break finished")
                .setContentText("Your $safe-minute break is over. Ready for the next block?")
                .setAutoCancel(true)
                .setContentIntent(openPending)
                .addAction(nextAction)
                .setCategory(Notification.CATEGORY_ALARM)
                .build()
            manager.notify(BREAK_NOTIFICATION_ID, notification)
        } catch (_: Throwable) {
        }
    }

    fun buildBreakAlarmNotification(context: Context, breakMinutes: Int): Notification {
        ensureChannel(context)
        val open = Intent(context, SessionActivity::class.java).apply {
            addFlags(
                Intent.FLAG_ACTIVITY_NEW_TASK or
                    Intent.FLAG_ACTIVITY_CLEAR_TOP or
                    Intent.FLAG_ACTIVITY_SINGLE_TOP
            )
        }
        val openPending = PendingIntent.getActivity(
            context,
            BREAK_NOTIFICATION_ID,
            open,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val stopIntent = Intent(context, SessionActionReceiver::class.java).apply {
            action = SessionActionReceiver.ACTION_STOP_BREAK_ALARM
        }
        val stopPending = PendingIntent.getBroadcast(
            context,
            REQ_STOP_ALARM,
            stopIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val nextMins = Prefs.lastSessionMinutes(context)
        val startNext = Intent(context, SessionActivity::class.java).apply {
            addFlags(
                Intent.FLAG_ACTIVITY_NEW_TASK or
                    Intent.FLAG_ACTIVITY_CLEAR_TOP or
                    Intent.FLAG_ACTIVITY_SINGLE_TOP
            )
            putExtra(SessionActivity.EXTRA_START_MINUTES, nextMins)
        }
        val startNextPending = PendingIntent.getActivity(
            context,
            REQ_START_NEXT,
            startNext,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val safe = breakMinutes.coerceAtLeast(1)
        return Notification.Builder(context, BREAK_CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_meridian)
            .setContentTitle("Break finished \u2014 alarm")
            .setContentText("Your $safe-minute break is over. Tap Stop alarm when you\u2019re back.")
            .setOngoing(true)
            .setAutoCancel(false)
            .setCategory(Notification.CATEGORY_ALARM)
            .setVisibility(Notification.VISIBILITY_PUBLIC)
            .setContentIntent(openPending)
            .setDeleteIntent(stopPending)
            .addAction(Notification.Action.Builder(0, "Stop alarm", stopPending).build())
            .addAction(
                Notification.Action.Builder(
                    0,
                    "Start next session (${Ui.formatDuration(nextMins)})",
                    startNextPending
                ).build()
            )
            .build()
    }

    fun postBreakAlarmFallback(context: Context, breakMinutes: Int) {
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
        try {
            manager.notify(BREAK_NOTIFICATION_ID, buildBreakAlarmNotification(context, breakMinutes))
        } catch (_: Throwable) {
        }
    }

    fun cancelBreakEnd(context: Context) {
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
        try {
            manager.cancel(BREAK_NOTIFICATION_ID)
        } catch (_: Throwable) {
        }
    }
}
