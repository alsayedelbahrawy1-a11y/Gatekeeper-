package com.alsayed.gatekeeper

import android.content.Context
import android.view.Gravity
import android.widget.LinearLayout
import android.widget.TextView
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

/**
 * صدى حقيقي من تاريخه هو، مش رسالة آلية.
 * بياخد آخر جلسة قبل النهاردة وبيقولها بالتفصيل: المهمة، اليوم، الساعة، والمحاولات اللي صمدت.
 */
object MorningBriefing {

    data class Echo(
        val task: String,
        val weekday: String,
        val clock: String,
        val minutes: Int,
        val holds: Int,
        val sessionsSoFar: Int,
        val totalMinutes: Int
    )

    private val dayFmt = SimpleDateFormat("EEEE", Locale.US)

    fun echo(context: Context): Echo? {
        val sessions = try {
            HistoryStore.allSessions(context)
        } catch (_: Throwable) {
            return null
        }
        if (sessions.isEmpty()) return null
        val today = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
        val past = sessions.filter { it.date != today && it.task.isNotBlank() && it.minutes > 0 }
        if (past.isEmpty()) return null
        val last = past.maxByOrNull { it.timestamp } ?: return null
        val startMs = last.timestamp - last.minutes * 60_000L
        val cal = Calendar.getInstance().apply { timeInMillis = startMs }
        val clock = String.format(Locale.US, "%02d:%02d", cal.get(Calendar.HOUR_OF_DAY), cal.get(Calendar.MINUTE))
        val weekday = try {
            dayFmt.format(Date(startMs))
        } catch (_: Throwable) {
            ""
        }
        var holds = 0
        try {
            for (c in HistoryStore.checkInsForDate(context, last.date)) {
                if (c.timestamp < startMs || c.timestamp > last.timestamp) continue
                if (c.decision != "YES") holds++
            }
        } catch (_: Throwable) {
        }
        val key = last.task.trim()
        val sameTask = sessions.filter { it.task.trim().equals(key, ignoreCase = true) }
        return Echo(
            task = key,
            weekday = weekday,
            clock = clock,
            minutes = last.minutes,
            holds = holds,
            sessionsSoFar = sameTask.size,
            totalMinutes = sameTask.sumOf { it.minutes }
        )
    }

    /** كارت الصبح: آخر جلسة حقيقية، وبعدها المهمة اللي سابها مفتوحة. */
    fun card(context: Context, onOpen: (Echo) -> Unit): LinearLayout? {
        val e = echo(context) ?: return null
        val card = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            background = Ui.cardBg(context, Ui.SURFACE, 22)
            setPadding(Ui.dp(context, 16), Ui.dp(context, 13), Ui.dp(context, 16), Ui.dp(context, 13))
            isClickable = true
            setOnClickListener { onOpen(e) }
        }
        card.addView(LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            addView(Ui.capsLabel(context, "Morning briefing", Ui.SAGE, 10f), LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
            addView(Ui.noBreak(TextView(context).apply {
                text = "REAL ECHO"
                typeface = Ui.MONO
                textSize = 9f
                setTextColor(Ui.MUTED)
            }))
        })
        val held = if (e.holds > 0) " and held through ${e.holds} distraction${if (e.holds == 1) "" else "s"}" else ""
        card.addView(Ui.singleLineEllipsize(TextView(context).apply {
            text = "Last time you studied ${e.task} was ${e.weekday} at ${e.clock} - a ${e.minutes}-minute session$held."
            typeface = Ui.SANS
            textSize = 12f
            setTextColor(Ui.TEXT)
            setPadding(0, Ui.dp(context, 4), 0, 0)
        }))
        card.addView(Ui.singleLineEllipsize(TextView(context).apply {
            text = "Open thread: ${e.task} - session ${e.sessionsSoFar + 1} - ${Ui.formatDuration(e.totalMinutes)} so far"
            typeface = Ui.SANS_MEDIUM
            textSize = 11f
            setTextColor(Ui.GOLD)
            setPadding(0, Ui.dp(context, 3), 0, 0)
        }))
        return card
    }
}
