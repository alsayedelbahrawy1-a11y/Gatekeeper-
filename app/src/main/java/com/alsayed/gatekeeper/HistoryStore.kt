package com.alsayed.gatekeeper

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale

data class CheckInEntry(
    val id: String,
    val timestamp: Long,
    val date: String,
    val pkg: String,
    val appLabel: String,
    val decision: String, // "YES" | "NO" | "BLOCK"
    val minutes: Int,
    val reason: String,
    val reply: String,
    val emergency: Boolean
)

data class SessionEntry(
    val id: String,
    val timestamp: Long,
    val date: String,
    val minutes: Int,
    val plannedMinutes: Int,
    val partial: Boolean,
    val task: String,
    val taskDone: Boolean
)

data class AppSummary(
    val pkg: String,
    val appLabel: String,
    val blocks: Int,
    val denials: Int,
    val passes: Int,
    val passMinutes: Int,
    val emergencyCount: Int,
    val lastTimestamp: Long
)

data class AppTodayStats(
    val blocks: Int,
    val denials: Int,
    val passes: Int,
    val passMinutes: Int
)

data class TaskSummary(
    val date: String,
    val task: String,
    val totalMinutes: Int,
    val sessionCount: Int,
    val partialCount: Int,
    val done: Boolean
)

data class LifetimeStats(
    val totalFocusMinutes: Int,
    val totalSessions: Int,
    val totalBlocks: Int,
    val totalPasses: Int,
    val totalPassMinutes: Int,
    val activeDays: Int,
    val bestStreak: Int
)

/**
 * تخزين دائم وكامل للتاريخ على الجهاز (بدون حذف بيانات قديمة).
 * الأرقام اليومية في awareness_days.json، والأحداث في ملفات JSONL
 * عشان الإضافة تبقى فورية وما نعيدش كتابة الملف بالكامل في كل مرة.
 */
object HistoryStore {

    private const val DAYS_FILE = "awareness_days.json"
    private const val CHECKINS_FILE = "awareness_checkins.jsonl"
    private const val SESSIONS_FILE = "awareness_sessions.jsonl"
    private const val SEEDED_KEY = "history_seeded_v1"

    private val lock = Any()

    private fun appContext(context: Context): Context = context.applicationContext

    private fun daysFile(context: Context): File = File(appContext(context).filesDir, DAYS_FILE)

    private fun checkInsFile(context: Context): File = File(appContext(context).filesDir, CHECKINS_FILE)

    private fun sessionsFile(context: Context): File = File(appContext(context).filesDir, SESSIONS_FILE)

    private fun dateOf(ms: Long): String {
        val cal = Calendar.getInstance()
        cal.timeInMillis = ms
        return SimpleDateFormat("yyyy-MM-dd", Locale.US).format(cal.time)
    }

    private fun todayKey(): String = dateOf(System.currentTimeMillis())

    private fun writeAtomic(target: File, content: String) {
        val tmp = File(target.parentFile, target.name + ".tmp")
        tmp.writeText(content, Charsets.UTF_8)
        if (!tmp.renameTo(target)) {
            tmp.copyTo(target, overwrite = true)
            tmp.delete()
        }
    }

    private fun readDaysLocked(context: Context): JSONObject {
        val file = daysFile(context)
        if (!file.exists()) return JSONObject()
        return try {
            val raw = file.readText(Charsets.UTF_8)
            if (raw.isBlank()) JSONObject() else JSONObject(raw)
        } catch (_: Throwable) {
            JSONObject()
        }
    }

    /** بينقل آخر 7 أيام من Prefs أول مرة فقط عشان مفيش أرقام قديمة تضيع. */
    private fun ensureSeededLocked(context: Context) {
        val sp = appContext(context).getSharedPreferences(Prefs.FILE, Context.MODE_PRIVATE)
        if (sp.getBoolean(SEEDED_KEY, false)) return
        val days = readDaysLocked(context)
        val existing = Prefs.last7DaysRaw(context)
        var changed = false
        for (d in existing) {
            if (d.focusMinutes <= 0 && d.blocks <= 0 && d.passes <= 0 && d.passMinutes <= 0) continue
            val prev = days.optJSONObject(d.date)
            val obj = JSONObject().apply {
                put("f", maxOf(d.focusMinutes, prev?.optInt("f", 0) ?: 0))
                put("b", maxOf(d.blocks, prev?.optInt("b", 0) ?: 0))
                put("p", maxOf(d.passes, prev?.optInt("p", 0) ?: 0))
                put("pm", maxOf(d.passMinutes, prev?.optInt("pm", 0) ?: 0))
            }
            days.put(d.date, obj)
            changed = true
        }
        if (changed) {
            try {
                writeAtomic(daysFile(context), days.toString())
            } catch (_: Throwable) {
            }
        }
        sp.edit().putBoolean(SEEDED_KEY, true).apply()
    }

    /** يحدّث أرقام يوم واحد من Prefs لتبقى مطابقة بدقة من غير تكرار حساب. */
    fun syncDay(
        context: Context,
        date: String,
        focusMinutes: Int,
        blocks: Int,
        passes: Int,
        passMinutes: Int
    ) {
        if (date.isBlank()) return
        synchronized(lock) {
            try {
                ensureSeededLocked(context)
                val days = readDaysLocked(context)
                val obj = JSONObject().apply {
                    put("f", focusMinutes.coerceAtLeast(0))
                    put("b", blocks.coerceAtLeast(0))
                    put("p", passes.coerceAtLeast(0))
                    put("pm", passMinutes.coerceAtLeast(0))
                }
                days.put(date, obj)
                writeAtomic(daysFile(context), days.toString())
            } catch (_: Throwable) {
            }
        }
    }

    /** يسجّل محاولة فتح لتطبيق محجوب (لإحصائيات Top Apps وملخّص اليوم). */
    fun recordBlockEvent(context: Context, pkg: String, appLabel: String) {
        if (pkg.isBlank()) return
        val now = System.currentTimeMillis()
        val obj = JSONObject().apply {
            put("id", "b_${now}_${pkg.hashCode()}")
            put("ts", now)
            put("d", dateOf(now))
            put("pkg", pkg)
            put("label", appLabel.ifBlank { pkg })
            put("dec", "BLOCK")
            put("min", 0)
            put("r", "")
            put("rep", "")
            put("em", false)
        }
        synchronized(lock) {
            try {
                checkInsFile(context).appendText(obj.toString() + "\n", Charsets.UTF_8)
            } catch (_: Throwable) {
            }
        }
    }

    /** يسجّل محاولة فحص مع Gemini أو فتح طوارئ كامل بالسبب والرد. */
    fun recordCheckIn(
        context: Context,
        pkg: String,
        appLabel: String,
        decision: String,
        minutes: Int,
        reason: String,
        reply: String,
        emergency: Boolean = false
    ) {
        if (pkg.isBlank()) return
        val now = System.currentTimeMillis()
        val normDec = if (decision.equals("YES", ignoreCase = true)) "YES" else "NO"
        val obj = JSONObject().apply {
            put("id", "c_${now}_${pkg.hashCode()}")
            put("ts", now)
            put("d", dateOf(now))
            put("pkg", pkg)
            put("label", appLabel.ifBlank { pkg })
            put("dec", normDec)
            put("min", minutes.coerceAtLeast(0))
            put("r", reason)
            put("rep", reply)
            put("em", emergency)
        }
        synchronized(lock) {
            try {
                checkInsFile(context).appendText(obj.toString() + "\n", Charsets.UTF_8)
            } catch (_: Throwable) {
            }
        }
    }

    /** يسجّل جلسة تركيز (مكتملة أو Partial) بمعرّف ثابت عشان مفيش تكرار. */
    fun recordSession(
        context: Context,
        id: String,
        timestamp: Long,
        minutes: Int,
        plannedMinutes: Int,
        partial: Boolean,
        task: String,
        taskDone: Boolean = false
    ) {
        if (id.isBlank() || minutes <= 0) return
        val obj = JSONObject().apply {
            put("t", "s")
            put("id", id)
            put("ts", timestamp)
            put("d", dateOf(timestamp))
            put("min", minutes.coerceAtLeast(1))
            put("plan", plannedMinutes.coerceAtLeast(1))
            put("part", partial)
            put("task", task.trim())
            put("done", taskDone)
        }
        synchronized(lock) {
            try {
                sessionsFile(context).appendText(obj.toString() + "\n", Charsets.UTF_8)
            } catch (_: Throwable) {
            }
        }
    }

    /** يحدّث حالة تاسك جلسة معيّنة (In progress / Done) بدون إعادة كتابة الملف. */
    fun updateSessionTaskDone(context: Context, sessionId: String, done: Boolean) {
        if (sessionId.isBlank()) return
        val obj = JSONObject().apply {
            put("t", "p")
            put("id", sessionId)
            put("done", done)
        }
        synchronized(lock) {
            try {
                sessionsFile(context).appendText(obj.toString() + "\n", Charsets.UTF_8)
            } catch (_: Throwable) {
            }
        }
    }

    private fun parseCheckInsLocked(context: Context, filterPkg: String? = null, filterDate: String? = null): List<CheckInEntry> {
        val file = checkInsFile(context)
        if (!file.exists()) return emptyList()
        val out = ArrayList<CheckInEntry>()
        try {
            file.useLines(Charsets.UTF_8) { lines ->
                for (line in lines) {
                    if (line.isBlank()) continue
                    val obj = try {
                        JSONObject(line)
                    } catch (_: Throwable) {
                        continue
                    }
                    val pkg = obj.optString("pkg", "")
                    if (filterPkg != null && pkg != filterPkg) continue
                    val date = obj.optString("d", "")
                    if (filterDate != null && date != filterDate) continue
                    out.add(
                        CheckInEntry(
                            id = obj.optString("id", ""),
                            timestamp = obj.optLong("ts", 0L),
                            date = date,
                            pkg = pkg,
                            appLabel = obj.optString("label", pkg),
                            decision = obj.optString("dec", "NO"),
                            minutes = obj.optInt("min", 0),
                            reason = obj.optString("r", ""),
                            reply = obj.optString("rep", ""),
                            emergency = obj.optBoolean("em", false)
                        )
                    )
                }
            }
        } catch (_: Throwable) {
        }
        return out
    }

    private fun parseSessionsLocked(context: Context): List<SessionEntry> {
        val file = sessionsFile(context)
        if (!file.exists()) return emptyList()
        val byId = LinkedHashMap<String, SessionEntry>()
        try {
            file.useLines(Charsets.UTF_8) { lines ->
                for (line in lines) {
                    if (line.isBlank()) continue
                    val obj = try {
                        JSONObject(line)
                    } catch (_: Throwable) {
                        continue
                    }
                    val type = obj.optString("t", "s")
                    val id = obj.optString("id", "")
                    if (id.isBlank()) continue
                    if (type == "p") {
                        val existing = byId[id]
                        if (existing != null) {
                            byId[id] = existing.copy(taskDone = obj.optBoolean("done", existing.taskDone))
                        }
                    } else {
                        val prev = byId[id]
                        byId[id] = SessionEntry(
                            id = id,
                            timestamp = obj.optLong("ts", 0L),
                            date = obj.optString("d", ""),
                            minutes = obj.optInt("min", 0),
                            plannedMinutes = obj.optInt("plan", 0),
                            partial = obj.optBoolean("part", false),
                            task = obj.optString("task", ""),
                            taskDone = prev?.taskDone ?: obj.optBoolean("done", false)
                        )
                    }
                }
            }
        } catch (_: Throwable) {
        }
        return byId.values.toList()
    }

    /** أرقام اليوم لتطبيق واحد — بتتبعت لـ Gemini كسياق رقمي محايد. */
    fun appTodayStats(context: Context, pkg: String): AppTodayStats {
        val today = todayKey()
        synchronized(lock) {
            val entries = parseCheckInsLocked(context, filterPkg = pkg, filterDate = today)
            var blocks = 0
            var denials = 0
            var passes = 0
            var passMin = 0
            for (e in entries) {
                when (e.decision) {
                    "BLOCK" -> blocks++
                    "NO" -> denials++
                    "YES" -> {
                        passes++
                        passMin += e.minutes
                    }
                }
            }
            return AppTodayStats(blocks, denials, passes, passMin)
        }
    }

    /** سجل المحادثات (الأسباب والردود فقط بدون سطور BLOCK) لتطبيق واحد، الأحدث أولًا. */
    fun checkInsForApp(context: Context, pkg: String): List<CheckInEntry> {
        synchronized(lock) {
            return parseCheckInsLocked(context, filterPkg = pkg)
                .filter { it.decision != "BLOCK" }
                .sortedByDescending { it.timestamp }
        }
    }

    /** ملخّص كل التطبيقات، مرتّب حسب أكثرها محاولات حجب وتصاريح. */
    fun appSummaries(context: Context): List<AppSummary> {
        synchronized(lock) {
            val entries = parseCheckInsLocked(context)
            data class Acc(
                var label: String,
                var blocks: Int = 0,
                var denials: Int = 0,
                var passes: Int = 0,
                var passMin: Int = 0,
                var emergency: Int = 0,
                var lastTs: Long = 0L
            )
            val map = HashMap<String, Acc>()
            for (e in entries) {
                val acc = map.getOrPut(e.pkg) { Acc(e.appLabel) }
                if (e.timestamp >= acc.lastTs) {
                    acc.lastTs = e.timestamp
                    if (e.appLabel.isNotBlank()) acc.label = e.appLabel
                }
                when (e.decision) {
                    "BLOCK" -> acc.blocks++
                    "NO" -> acc.denials++
                    "YES" -> {
                        acc.passes++
                        acc.passMin += e.minutes
                        if (e.emergency) acc.emergency++
                    }
                }
            }
            return map.entries.map { (pkg, acc) ->
                AppSummary(
                    pkg = pkg,
                    appLabel = acc.label,
                    blocks = acc.blocks,
                    denials = acc.denials,
                    passes = acc.passes,
                    passMinutes = acc.passMin,
                    emergencyCount = acc.emergency,
                    lastTimestamp = acc.lastTs
                )
            }.sortedWith(
                compareByDescending<AppSummary> { it.blocks + it.denials + it.passes }
                    .thenByDescending { it.passMinutes }
                    .thenBy { it.appLabel.lowercase(Locale.ROOT) }
            )
        }
    }

    /** كل الأيام المخزّنة مرتّبة من الأقدم للأحدث. */
    fun allDays(context: Context): List<DayStats> {
        synchronized(lock) {
            ensureSeededLocked(context)
            val days = readDaysLocked(context)
            val keys = ArrayList<String>()
            val iter = days.keys()
            while (iter.hasNext()) keys.add(iter.next())
            keys.sort()
            return keys.map { date ->
                val obj = days.optJSONObject(date)
                DayStats(
                    date = date,
                    focusMinutes = obj?.optInt("f", 0) ?: 0,
                    blocks = obj?.optInt("b", 0) ?: 0,
                    passes = obj?.optInt("p", 0) ?: 0,
                    passMinutes = obj?.optInt("pm", 0) ?: 0
                )
            }
        }
    }

    /** آخر N يوم للخريطة الحرارية (من الأقدم للأحدث، بما فيهم الأيام الفاضية). */
    fun recentDaysGrid(context: Context, count: Int = 90): List<DayStats> {
        val safeCount = count.coerceIn(7, 365)
        synchronized(lock) {
            ensureSeededLocked(context)
            val days = readDaysLocked(context)
            val cal = Calendar.getInstance()
            val fmt = SimpleDateFormat("yyyy-MM-dd", Locale.US)
            cal.add(Calendar.DAY_OF_YEAR, -(safeCount - 1))
            val out = ArrayList<DayStats>(safeCount)
            for (i in 0 until safeCount) {
                val date = fmt.format(cal.time)
                val obj = days.optJSONObject(date)
                out.add(
                    DayStats(
                        date = date,
                        focusMinutes = obj?.optInt("f", 0) ?: 0,
                        blocks = obj?.optInt("b", 0) ?: 0,
                        passes = obj?.optInt("p", 0) ?: 0,
                        passMinutes = obj?.optInt("pm", 0) ?: 0
                    )
                )
                cal.add(Calendar.DAY_OF_YEAR, 1)
            }
            return out
        }
    }

    /** كل الجلسات مرتّبة من الأحدث للأقدم. */
    fun allSessions(context: Context): List<SessionEntry> {
        synchronized(lock) {
            return parseSessionsLocked(context).sortedByDescending { it.timestamp }
        }
    }

    /** الجلسات ليوم معيّن مرتّبة من الأحدث للأقدم. */
    fun sessionsForDate(context: Context, date: String): List<SessionEntry> {
        synchronized(lock) {
            return parseSessionsLocked(context)
                .filter { it.date == date }
                .sortedByDescending { it.timestamp }
        }
    }

    /**
     * يجمع الجلسات اللي لها نفس التاسك في يوم واحد في سطر واحد:
     * مثال: "Study Ch 4 · 1h 15m (3 blocks) · Done"
     */
    fun groupedTasksForDate(context: Context, date: String): List<TaskSummary> {
        val sessions = sessionsForDate(context, date)
        if (sessions.isEmpty()) return emptyList()
        data class Acc(
            val display: String,
            var totalMin: Int = 0,
            var count: Int = 0,
            var partials: Int = 0,
            var latestTs: Long = -1L,
            var latestDone: Boolean = false
        )
        val groups = LinkedHashMap<String, Acc>()
        for (s in sessions) {
            val clean = s.task.trim()
            if (clean.isEmpty()) continue
            val key = clean.lowercase(Locale.ROOT)
            val acc = groups.getOrPut(key) { Acc(clean) }
            acc.totalMin += s.minutes
            acc.count++
            if (s.partial) acc.partials++
            if (s.timestamp >= acc.latestTs) {
                acc.latestTs = s.timestamp
                acc.latestDone = s.taskDone
            }
        }
        return groups.values.map { acc ->
            TaskSummary(
                date = date,
                task = acc.display,
                totalMinutes = acc.totalMin,
                sessionCount = acc.count,
                partialCount = acc.partials,
                done = acc.latestDone
            )
        }
    }

    /** حساب أطول سلسلة أيام نشطة عبر كل السجل التاريخي. */
    private fun computeBestStreakLocked(days: List<DayStats>): Int {
        if (days.isEmpty()) return 0
        val fmt = SimpleDateFormat("yyyy-MM-dd", Locale.US)
        val activeDates = HashSet<String>()
        for (d in days) {
            if (d.focusMinutes > 0 || d.blocks > 0 || d.passes > 0) activeDates.add(d.date)
        }
        if (activeDates.isEmpty()) return 0
        val sorted = activeDates.toList().sorted()
        var best = 0
        var run = 0
        var prevMs: Long? = null
        val cal = Calendar.getInstance()
        for (dateStr in sorted) {
            val parsed = try {
                fmt.parse(dateStr)
            } catch (_: Throwable) {
                null
            } ?: continue
            cal.time = parsed
            cal.set(Calendar.HOUR_OF_DAY, 12)
            cal.set(Calendar.MINUTE, 0)
            cal.set(Calendar.SECOND, 0)
            cal.set(Calendar.MILLISECOND, 0)
            val curMs = cal.timeInMillis
            val prev = prevMs
            if (prev != null) {
                val diffDays = Math.round((curMs - prev) / 86_400_000.0).toInt()
                run = if (diffDays == 1) run + 1 else 1
            } else {
                run = 1
            }
            if (run > best) best = run
            prevMs = curMs
        }
        return best
    }

    fun lifetimeStats(context: Context): LifetimeStats {
        val currentBest = Prefs.bestStreakCount(context)
        synchronized(lock) {
            ensureSeededLocked(context)
            val days = readDaysLocked(context)
            val list = ArrayList<DayStats>()
            val iter = days.keys()
            while (iter.hasNext()) {
                val date = iter.next()
                val obj = days.optJSONObject(date)
                list.add(
                    DayStats(
                        date = date,
                        focusMinutes = obj?.optInt("f", 0) ?: 0,
                        blocks = obj?.optInt("b", 0) ?: 0,
                        passes = obj?.optInt("p", 0) ?: 0,
                        passMinutes = obj?.optInt("pm", 0) ?: 0
                    )
                )
            }
            val sessions = parseSessionsLocked(context)
            val totalFocus = list.sumOf { it.focusMinutes }
            val totalBlocks = list.sumOf { it.blocks }
            val totalPasses = list.sumOf { it.passes }
            val totalPassMin = list.sumOf { it.passMinutes }
            val activeDays = list.count { it.focusMinutes > 0 || it.blocks > 0 || it.passes > 0 }
            val computedBest = computeBestStreakLocked(list)
            return LifetimeStats(
                totalFocusMinutes = totalFocus,
                totalSessions = sessions.size,
                totalBlocks = totalBlocks,
                totalPasses = totalPasses,
                totalPassMinutes = totalPassMin,
                activeDays = activeDays,
                bestStreak = maxOf(currentBest, computedBest)
            )
        }
    }

    // ---------- تصدير واستيراد النسخة الاحتياطية ----------

    fun exportToJson(context: Context): Triple<JSONObject, JSONArray, JSONArray> {
        synchronized(lock) {
            ensureSeededLocked(context)
            val days = readDaysLocked(context)
            val sessionsArr = JSONArray()
            for (s in parseSessionsLocked(context)) {
                sessionsArr.put(
                    JSONObject().apply {
                        put("t", "s")
                        put("id", s.id)
                        put("ts", s.timestamp)
                        put("d", s.date)
                        put("min", s.minutes)
                        put("plan", s.plannedMinutes)
                        put("part", s.partial)
                        put("task", s.task)
                        put("done", s.taskDone)
                    }
                )
            }
            val checkInsArr = JSONArray()
            for (c in parseCheckInsLocked(context)) {
                checkInsArr.put(
                    JSONObject().apply {
                        put("id", c.id)
                        put("ts", c.timestamp)
                        put("d", c.date)
                        put("pkg", c.pkg)
                        put("label", c.appLabel)
                        put("dec", c.decision)
                        put("min", c.minutes)
                        put("r", c.reason)
                        put("rep", c.reply)
                        put("em", c.emergency)
                    }
                )
            }
            return Triple(days, sessionsArr, checkInsArr)
        }
    }

    fun restoreFromJson(
        context: Context,
        daysObj: JSONObject,
        sessionsArr: JSONArray,
        checkInsArr: JSONArray
    ) {
        synchronized(lock) {
            writeAtomic(daysFile(context), daysObj.toString())

            val sessionsSb = StringBuilder()
            for (i in 0 until sessionsArr.length()) {
                val obj = sessionsArr.optJSONObject(i) ?: continue
                if (obj.optString("id", "").isBlank()) continue
                if (!obj.has("t")) obj.put("t", "s")
                sessionsSb.append(obj.toString()).append('\n')
            }
            writeAtomic(sessionsFile(context), sessionsSb.toString())

            val checkInsSb = StringBuilder()
            for (i in 0 until checkInsArr.length()) {
                val obj = checkInsArr.optJSONObject(i) ?: continue
                if (obj.optString("pkg", "").isBlank()) continue
                checkInsSb.append(obj.toString()).append('\n')
            }
            writeAtomic(checkInsFile(context), checkInsSb.toString())

            appContext(context)
                .getSharedPreferences(Prefs.FILE, Context.MODE_PRIVATE)
                .edit()
                .putBoolean(SEEDED_KEY, true)
                .apply()
        }
    }
}
