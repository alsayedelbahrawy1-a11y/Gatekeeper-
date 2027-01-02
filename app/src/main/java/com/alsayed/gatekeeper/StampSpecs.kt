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

    /** Format and base paper family rotate by MONTH ((month - 1) % 3): JAN=PORTRAIT, FEB=LANDSCAPE, MAR=WIDE. */
    fun issueFor(dateKey: String): StampIssue {
        val parsed = try {
            dateFmt.parse(dateKey)
        } catch (_: Throwable) {
            null
        }
        val cal = Calendar.getInstance()
        if (parsed != null) cal.time = parsed
        val monthIdx = cal.get(Calendar.MONTH) // 0..11
        return when (monthIdx % 3) {
            0 -> StampIssue.ARCH
            1 -> StampIssue.BOTANICAL
            else -> StampIssue.ASTRO
        }
    }

    fun formatFor(issue: StampIssue): StampFormat = when (issue) {
        StampIssue.ARCH -> StampFormat.PORTRAIT
        StampIssue.BOTANICAL -> StampFormat.LANDSCAPE
        StampIssue.ASTRO -> StampFormat.WIDE
    }

    /** Engraving motif rotates across the 4 fixed notebooks inside each month: W1(1-7), W2(8-14), W3(15-21), W4(22-end). */
    fun motifFor(dateKey: String): StampMotif {
        val parsed = try {
            dateFmt.parse(dateKey)
        } catch (_: Throwable) {
            null
        } ?: return StampMotif.ARCH
        val cal = Calendar.getInstance().apply { time = parsed }
        return when (BookShelfStore.notebookOfDay(cal.get(Calendar.DAY_OF_MONTH))) {
            1 -> StampMotif.ARCH
            2 -> StampMotif.BOTANICAL
            3 -> StampMotif.ASTRO
            else -> StampMotif.CONTOUR
        }
    }

    fun dayMonthLabel(dateKey: String): String {
        val parsed = try {
            dateFmt.parse(dateKey)
        } catch (_: Throwable) {
            null
        } ?: return dateKey
        val cal = Calendar.getInstance().apply { time = parsed }
        val day = cal.get(Calendar.DAY_OF_MONTH)
        val mon = BookShelfStore.formatMonthName(cal.get(Calendar.MONTH) + 1)
        return "$day $mon"
    }

    fun yearLabel(dateKey: String): String {
        val parsed = try {
            dateFmt.parse(dateKey)
        } catch (_: Throwable) {
            null
        } ?: return ""
        val cal = Calendar.getInstance().apply { time = parsed }
        return cal.get(Calendar.YEAR).toString()
    }

    fun dateLabel(dateKey: String): String {
        val dm = dayMonthLabel(dateKey)
        val yr = yearLabel(dateKey)
        return if (yr.isNotBlank()) "$dm $yr" else dm
    }

    /**
     * Immutable G1–G5 ladder (no holds requirement, no dailyGoal exploit):
     * G1 >= 20m | G2 >= 45m clean | G3 >= 60m clean | G4 >= 90m clean |
     * G5 >= 90m clean + taskDone + >= 2 clean 90m+ sessions in [endDate-6d..endDate] with timestamp <= endMs.
     */
    fun gradeFor(
        minutes: Int,
        partial: Boolean,
        passes: Int,
        taskDone: Boolean,
        clean90Last7dUpToEnd: Int
    ): Int {
        val clean = passes == 0
        return when {
            minutes >= 90 && !partial && clean && taskDone && clean90Last7dUpToEnd >= 2 -> 5
            minutes >= 90 && !partial && clean -> 4
            minutes >= 60 && !partial && clean -> 3
            minutes >= 45 && !partial && clean -> 2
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
        val entry = try {
            HistoryStore.allSessions(context).firstOrNull { it.id == d.id }
        } catch (_: Throwable) {
            null
        }
        val task = entry?.task ?: ""
        val taskDone = entry?.taskDone ?: false
        val checks = checkInsInWindow(context, startDateKey, dateKey)
        val holds = ArrayList<Int>()
        val passes = ArrayList<Int>()
        for (c in checks) {
            if (c.timestamp < startMs || c.timestamp > endMs) continue
            val offset = ((c.timestamp - startMs) / 60_000L).toInt().coerceIn(0, minutes)
            if (c.decision == "YES") passes.add(offset) else holds.add(offset)
        }
        val issue = issueFor(dateKey)
        val motif = motifFor(dateKey)
        val isClean = passes.isEmpty()
        val skipStored = d.id == Prefs.pendingBreakSessionId(context)
        val stored = if (skipStored) null else ArchiveStore.storedStampGrade(context, d.id)
        val grade = stored ?: run {
            val clean90 = if (minutes >= 90 && isClean) {
                clean90CountUpTo(context, dateKey, endMs, d.id, currentCountsAsClean90 = true)
            } else 0
            gradeFor(minutes, false, passes.size, taskDone, clean90)
        }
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
            format = formatFor(issue),
            motif = motif,
            dayMonthLabel = dayMonthLabel(dateKey),
            yearLabel = yearLabel(dateKey),
            isImperforate = minutes >= 150 && isClean
        )
    }

    /** آخر [limit] جلسة مكتملة، الأحدث الأول، كل واحدة بطابعها (تُجمَّد الدرجة عند أول حساب). */
    fun recent(context: Context, limit: Int = 12): List<StampSpec> {
        val sessions = try {
            HistoryStore.allSessions(context)
        } catch (_: Throwable) {
            emptyList()
        }
        if (sessions.isEmpty()) return emptyList()
        val out = ArrayList<StampSpec>(limit)
        for (s in sessions.sortedByDescending { it.timestamp }) {
            if (out.size >= limit) break
            if (s.minutes < ArchiveStore.MIN_SESSION_MINUTES || s.partial) continue
            out.add(buildAndFreezeSessionSpec(context, s))
        }
        return out
    }

    /** كل طوابع شهر معيّن، الأحدث الأول، من الجلسات الحقيقية بس (الدرجة ثابتة لا تتغير بأثر رجعي). */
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
        val out = ArrayList<StampSpec>(sessions.size)
        for (s in sessions.sortedByDescending { it.timestamp }) {
            if (s.minutes < ArchiveStore.MIN_SESSION_MINUTES || s.partial) continue
            out.add(buildAndFreezeSessionSpec(context, s))
        }
        return out
    }

    fun computeFreshGrade(context: Context, s: SessionEntry): Int {
        val endMs = s.timestamp
        val startMs = endMs - s.minutes * 60_000L
        val checks = checkInsInWindow(context, dateFmt.format(Date(startMs)), dateFmt.format(Date(endMs)))
        var passes = 0
        for (c in checks) {
            if (c.timestamp in startMs..endMs && c.decision == "YES") passes++
        }
        val clean = passes == 0
        val clean90 = if (s.minutes >= 90 && clean) clean90CountUpTo(context, s.date, endMs, s.id, currentCountsAsClean90 = true) else 0
        return gradeFor(s.minutes, s.partial, passes, s.taskDone, clean90)
    }

    private fun buildAndFreezeSessionSpec(context: Context, s: SessionEntry): StampSpec {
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
        val issue = issueFor(s.date)
        val motif = motifFor(s.date)
        val isClean = passes.isEmpty()
        val stillPendingOutcome = (s.id == Prefs.pendingBreakSessionId(context)) || ArchiveStore.hasPendingDispatch(context, s.id)
        val frozenGrade = if (stillPendingOutcome) {
            val clean90 = if (s.minutes >= 90 && isClean) {
                clean90CountUpTo(context, s.date, endMs, s.id, currentCountsAsClean90 = true)
            } else 0
            gradeFor(s.minutes, s.partial, passes.size, s.taskDone, clean90)
        } else {
            ArchiveStore.storedStampGrade(context, s.id) ?: run {
                val clean90 = if (s.minutes >= 90 && isClean) clean90CountUpTo(context, s.date, endMs, s.id, currentCountsAsClean90 = true) else 0
                ArchiveStore.saveStampGradeIfAbsent(context, s.id, gradeFor(s.minutes, s.partial, passes.size, s.taskDone, clean90))
            }
        }
        return StampSpec(
            sessionId = s.id,
            task = s.task,
            minutes = s.minutes,
            startMinuteOfDay = startMinute,
            endMinuteOfDay = startMinute + s.minutes,
            dateLabel = dateLabel(s.date),
            holds = holds.sorted(),
            passes = passes.sorted(),
            grade = frozenGrade,
            issue = issue,
            format = formatFor(issue),
            motif = motif,
            dayMonthLabel = dayMonthLabel(s.date),
            yearLabel = yearLabel(s.date),
            isImperforate = s.minutes >= 150 && isClean
        )
    }

    /** Counts clean 90m+ completed sessions strictly in [endDate - 6d .. endDate] with timestamp <= endMs. */
    private fun clean90CountUpTo(
        context: Context,
        endDate: String,
        endMs: Long,
        currentSessionId: String,
        currentCountsAsClean90: Boolean
    ): Int {
        val end = try {
            dateFmt.parse(endDate)
        } catch (_: Throwable) {
            null
        } ?: return if (currentCountsAsClean90) 1 else 0
        val cal = Calendar.getInstance().apply { time = end }
        val keys = HashSet<String>(8)
        for (i in 0 until 7) {
            keys.add(dateFmt.format(cal.time))
            cal.add(Calendar.DAY_OF_MONTH, -1)
        }
        val candidates = try {
            HistoryStore.sessionsForDates(context, keys)
        } catch (_: Throwable) {
            emptyList()
        }.filter { !it.partial && it.minutes >= 90 && it.timestamp <= endMs }

        var count = 0
        var sawCurrent = false
        for (cand in candidates) {
            if (cand.id == currentSessionId) {
                sawCurrent = true
                if (currentCountsAsClean90) count++
                continue
            }
            val cEnd = cand.timestamp
            val cStart = cEnd - cand.minutes * 60_000L
            val checks = checkInsInWindow(
                context,
                dateFmt.format(Date(cStart)),
                dateFmt.format(Date(cEnd))
            )
            val hasPass = checks.any { it.timestamp in cStart..cEnd && it.decision == "YES" }
            if (!hasPass) count++
        }
        if (currentCountsAsClean90 && !sawCurrent) count++
        return count
    }

    fun gradeLabel(grade: Int): String = when (grade) {
        1 -> "G1 \u00B7 LETTERPRESS"
        2 -> "G2 \u00B7 INTAGLIO"
        3 -> "G3 \u00B7 BICHROME"
        4 -> "G4 \u00B7 BLIND EMBOSS"
        else -> "G5 \u00B7 OBSIDIAN GILT"
    }

    fun issueLabel(issue: StampIssue): String = when (issue) {
        StampIssue.ARCH -> "PORTRAIT \u00B7 CREAM STOCK"
        StampIssue.BOTANICAL -> "LANDSCAPE \u00B7 SAGE STOCK"
        StampIssue.ASTRO -> "WIDE \u00B7 SLATE STOCK"
    }

    fun nowDateKey(): String = dateFmt.format(Date())
}
