package com.alsayed.gatekeeper

import android.content.Context
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

/**
 * بيحوّل جلسة حقيقية من التاريخ لمواصفات طابع.
 * كل رقم هنا جاي من الجلسة نفسها: مدتها، وقتها، والمحاولات اللي جواها.
 * مفيش أي رقم مخترع.
 */
object StampSpecs {

    private val dateFmt = SimpleDateFormat("yyyy-MM-dd", Locale.US)
    private val romanMonths = arrayOf(
        "I", "II", "III", "IV", "V", "VI", "VII", "VIII", "IX", "X", "XI", "XII"
    )

    /** الإصدار بيدور مع أسبوع السنة: W01 ثم W02 ثم W03 ثم يرجع. */
    fun issueFor(dateKey: String): StampIssue {
        val cal = Calendar.getInstance().apply {
            firstDayOfWeek = Calendar.MONDAY
            minimalDaysInFirstWeek = 4
        }
        val parsed = try {
            dateFmt.parse(dateKey)
        } catch (_: Throwable) {
            null
        }
        if (parsed != null) cal.time = parsed
        val week = cal.get(Calendar.WEEK_OF_YEAR)
        return when ((((week - 1) % 3) + 3) % 3) {
            0 -> StampIssue.ARCH
            1 -> StampIssue.BOTANICAL
            else -> StampIssue.ASTRO
        }
    }

    /** الإصدار هو اللي بيحدد الشكل. */
    fun formatFor(issue: StampIssue): StampFormat = when (issue) {
        StampIssue.ARCH -> StampFormat.PORTRAIT
        StampIssue.BOTANICAL -> StampFormat.LANDSCAPE
        StampIssue.ASTRO -> StampFormat.WIDE
    }

    fun dateLabel(dateKey: String): String {
        val parsed = try {
            dateFmt.parse(dateKey)
        } catch (_: Throwable) {
            null
        } ?: return dateKey
        val cal = Calendar.getInstance().apply { time = parsed }
        val day = cal.get(Calendar.DAY_OF_MONTH)
        val month = romanMonths[cal.get(Calendar.MONTH)]
        val year = cal.get(Calendar.YEAR)
        return "$day $month $year"
    }

    /** الدرجة من قواعد الطباعة: كل درجة بتضيف تقنية، ومش بتنزل. */
    fun gradeFor(
        minutes: Int,
        partial: Boolean,
        holds: Int,
        passes: Int,
        startMinuteOfDay: Int,
        goalDaysLast10: Int
    ): Int {
        val dawnOrNight = startMinuteOfDay < 7 * 60 || startMinuteOfDay >= 23 * 60
        val clean = passes == 0
        return when {
            minutes >= 90 && !partial && clean && holds >= 2 && goalDaysLast10 >= 7 -> 5
            minutes >= 60 && !partial && clean && (holds >= 1 || dawnOrNight) -> 4
            minutes >= 45 && !partial && clean -> 3
            minutes >= 30 && !partial && clean -> 2
            else -> 1
        }
    }

    private fun checkInsInWindow(context: Context, startDateKey: String, endDateKey: String) =
        try {
            HistoryStore.checkInsForDates(context, setOf(startDateKey, endDateKey))
        } catch (_: Throwable) {
            emptyList()
        }

    /** Returns null for non-session/legacy dispatches or durations below MIN_SESSION_MINUTES. */
    fun forDispatch(context: Context, d: PendingDispatch): StampSpec? {
        if (d.sessionMinutes < ArchiveStore.MIN_SESSION_MINUTES ||
            d.kind == "BOUNTY" || d.kind == "WELCOME" || d.kind == "CONTRACT"
        ) return null
        val endMs = if (d.earnedAtMs > 0L) d.earnedAtMs else System.currentTimeMillis()
        val minutes = d.sessionMinutes
        val startMs = endMs - minutes * 60_000L
        val dateKey = dateFmt.format(Date(endMs))
        val startDateKey = dateFmt.format(Date(startMs))
        val cal = Calendar.getInstance().apply { timeInMillis = startMs }
        val startMinute = cal.get(Calendar.HOUR_OF_DAY) * 60 + cal.get(Calendar.MINUTE)
        val task = try {
            HistoryStore.allSessions(context).firstOrNull { it.id == d.id }?.task ?: ""
        } catch (_: Throwable) {
            ""
        }
        val checks = checkInsInWindow(context, startDateKey, dateKey)
        val holds = ArrayList<Int>()
        val passes = ArrayList<Int>()
        for (c in checks) {
            if (c.timestamp < startMs || c.timestamp > endMs) continue
            val offset = ((c.timestamp - startMs) / 60_000L).toInt().coerceIn(0, minutes)
            if (c.decision == "YES") passes.add(offset) else holds.add(offset)
        }
        val goalMin = Prefs.dailyGoalMinutes(context).let { if (it <= 0) 120 else it }
        val goalDays = goalDaysEndingAt(context, dateKey, 10, goalMin)
        val issue = issueFor(dateKey)
        val grade = gradeFor(minutes, false, holds.size, passes.size, startMinute, goalDays)
        return StampSpec(
            sessionId = d.id,
            task = task,
            minutes = minutes,
            startMinuteOfDay = startMinute,
            endMinuteOfDay = startMinute + minutes,
            dateLabel = dateLabel(dateKey),
            holds = holds.sorted(),
            passes = passes.sorted(),
            grade = grade,
            issue = issue,
            format = formatFor(issue)
        )
    }

    /** آخر [limit] جلسة مكتملة، الأحدث الأول، كل واحدة بطابعها. */
    fun recent(context: Context, limit: Int = 12): List<StampSpec> {
        val sessions = try {
            HistoryStore.allSessions(context)
        } catch (_: Throwable) {
            emptyList()
        }
        if (sessions.isEmpty()) return emptyList()
        val goalMin = Prefs.dailyGoalMinutes(context).let { if (it <= 0) 120 else it }
        val out = ArrayList<StampSpec>(limit)
        for (s in sessions.sortedByDescending { it.timestamp }) {
            if (out.size >= limit) break
            if (s.minutes < ArchiveStore.MIN_SESSION_MINUTES || s.partial) continue
            val endMs = s.timestamp
            val startMs = endMs - s.minutes * 60_000L
            val startDateKey = dateFmt.format(Date(startMs))
            val endDateKey = dateFmt.format(Date(endMs))
            val checks = checkInsInWindow(context, startDateKey, endDateKey)
            val holds = ArrayList<Int>()
            val passes = ArrayList<Int>()
            for (c in checks) {
                if (c.timestamp < startMs || c.timestamp > endMs) continue
                val offset = ((c.timestamp - startMs) / 60_000L).toInt().coerceIn(0, s.minutes)
                if (c.decision == "YES") passes.add(offset) else holds.add(offset)
            }
            val cal = Calendar.getInstance().apply { timeInMillis = startMs }
            val startMinute = cal.get(Calendar.HOUR_OF_DAY) * 60 + cal.get(Calendar.MINUTE)
            val goalDays = goalDaysEndingAt(context, s.date, 10, goalMin)
            val issue = issueFor(s.date)
            val grade = gradeFor(s.minutes, s.partial, holds.size, passes.size, startMinute, goalDays)
            out.add(
                StampSpec(
                    sessionId = s.id,
                    task = s.task,
                    minutes = s.minutes,
                    startMinuteOfDay = startMinute,
                    endMinuteOfDay = startMinute + s.minutes,
                    dateLabel = dateLabel(s.date),
                    holds = holds.sorted(),
                    passes = passes.sorted(),
                    grade = grade,
                    issue = issue,
                    format = formatFor(issue)
                )
            )
        }
        return out
    }

    /** كل طوابع شهر معيّن، الأحدث الأول، من الجلسات الحقيقية بس. */
    fun monthSpecs(context: Context, monthKey: String): List<StampSpec> {
        val cal = Calendar.getInstance()
        val parsed = try {
            SimpleDateFormat("yyyy-MM", Locale.US).parse(monthKey)
        } catch (_: Throwable) {
            null
        } ?: return emptyList()
        cal.time = parsed
        val days = cal.getActualMaximum(Calendar.DAY_OF_MONTH)
        val dates = HashSet<String>(days)
        for (d in 1..days) dates.add(String.format(Locale.US, "%s-%02d", monthKey, d))
        val sessions = try {
            HistoryStore.sessionsForDates(context, dates)
        } catch (_: Throwable) {
            emptyList()
        }
        if (sessions.isEmpty()) return emptyList()
        val goalMin = Prefs.dailyGoalMinutes(context).let { if (it <= 0) 120 else it }
        val out = ArrayList<StampSpec>(sessions.size)
        for (s in sessions.sortedByDescending { it.timestamp }) {
            if (s.minutes < ArchiveStore.MIN_SESSION_MINUTES || s.partial) continue
            val endMs = s.timestamp
            val startMs = endMs - s.minutes * 60_000L
            val startDateKey = dateFmt.format(Date(startMs))
            val endDateKey = dateFmt.format(Date(endMs))
            val checks = checkInsInWindow(context, startDateKey, endDateKey)
            val holds = ArrayList<Int>()
            val passes = ArrayList<Int>()
            for (c in checks) {
                if (c.timestamp < startMs || c.timestamp > endMs) continue
                val offset = ((c.timestamp - startMs) / 60_000L).toInt().coerceIn(0, s.minutes)
                if (c.decision == "YES") passes.add(offset) else holds.add(offset)
            }
            val sc = Calendar.getInstance().apply { timeInMillis = startMs }
            val startMinute = sc.get(Calendar.HOUR_OF_DAY) * 60 + sc.get(Calendar.MINUTE)
            val goalDays = goalDaysEndingAt(context, s.date, 10, goalMin)
            val issue = issueFor(s.date)
            out.add(
                StampSpec(
                    sessionId = s.id,
                    task = s.task,
                    minutes = s.minutes,
                    startMinuteOfDay = startMinute,
                    endMinuteOfDay = startMinute + s.minutes,
                    dateLabel = dateLabel(s.date),
                    holds = holds.sorted(),
                    passes = passes.sorted(),
                    grade = gradeFor(s.minutes, s.partial, holds.size, passes.size, startMinute, goalDays),
                    issue = issue,
                    format = formatFor(issue)
                )
            )
        }
        return out
    }

    /** عدد الأيام اللي وصلت الهدف في آخر [days] يوم قبل [endDate] وبنفس اليوم. */
    private fun goalDaysEndingAt(context: Context, endDate: String, days: Int, goalMin: Int): Int {
        val cal = Calendar.getInstance()
        val end = try {
            dateFmt.parse(endDate)
        } catch (_: Throwable) {
            null
        } ?: return 0
        cal.time = end
        val keys = HashSet<String>()
        for (i in 0 until days) {
            keys.add(dateFmt.format(cal.time))
            cal.add(Calendar.DAY_OF_MONTH, -1)
        }
        val stats = try {
            HistoryStore.dayStatsForDates(context, keys)
        } catch (_: Throwable) {
            return 0
        }
        var count = 0
        for ((_, v) in stats) if (v.focusMinutes >= goalMin) count++
        return count
    }

    fun gradeLabel(grade: Int): String = when (grade) {
        1 -> "I \u00B7 LETTERPRESS"
        2 -> "II \u00B7 INTAGLIO"
        3 -> "III \u00B7 BICHROME"
        4 -> "IV \u00B7 BLIND EMBOSS"
        else -> "V \u00B7 OBSIDIAN GILT"
    }

    fun issueLabel(issue: StampIssue): String = when (issue) {
        StampIssue.ARCH -> "W01 \u00B7 ARCHITECTURAL"
        StampIssue.BOTANICAL -> "W02 \u00B7 BOTANICAL"
        StampIssue.ASTRO -> "W03 \u00B7 ASTRONOMICAL"
    }

    fun nowDateKey(): String = dateFmt.format(Date())
}
