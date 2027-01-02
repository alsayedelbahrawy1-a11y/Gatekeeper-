package com.alsayed.gatekeeper

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale
import java.util.concurrent.TimeUnit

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
    val emergency: Boolean,
    val outcome: String = "" // "" | "DONE" | "CUTOFF" | "DRIFTED"
)

data class AppMemoryStats(
    val recentCheckIns: List<CheckInEntry>, // آخر 8 محاولات (بدون BLOCK) خلال 3 أيام، الأحدث أولًا
    val doneCount30d: Int,
    val cutoffCount30d: Int,
    val driftedCount30d: Int,
    val emergencyCount14d: Int,
    val last3StampedOutcomes: List<String>,
    val quickRetryCount14d: Int,
    val medianGapMinutes14d: Int, // 0 لو مفيش بيانات كافية
    val repeatedReasonCount7d: Int,
    val repeatedDone7d: Int,
    val repeatedCutoff7d: Int,
    val repeatedDrifted7d: Int,
    val cutoffStreak: Int,
    val quickPasses1h: Int = 0
)

/**
 * جلسة واحدة. [timestamp] هو وقت **نهاية** الجلسة، مش بدايتها:
 * كل اللي بيسجل جلسة بيمرر وقت الخلوص، فأي قارئ بيحسب الساعة بيحسبها على إنها ساعة الخلوص.
 */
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

/** سياق عابر للتطبيقات يغذّي إشارات Gemini الذكية. */
data class CrossAppContext(
    val otherAppDenials15m: List<Pair<String, Int>>, // appLabel -> minutesAgo
    val minutesSinceLastFocusEnd: Int, // -1 لو مفيش جلسة النهاردة
    val lastFocusDurationMinutes: Int,
    val peakFocusWindow: String, // مثال: "08:00-12:00" أو "" لو بيانات قليلة
    val weakDriftWindow: String, // مثال: "23:00-03:00" أو "" لو بيانات قليلة
    val todayDoneAllApps: Int,
    val todayCutoffAllApps: Int,
    val todayDriftedAllApps: Int,
    val focusByHour30d: IntArray = IntArray(24),
    val driftByHour30d: IntArray = IntArray(24)
)

data class TaskSummary(
    val task: String,
    val totalMinutes: Int,
    val sessionCount: Int,
    val partialCount: Int,
    val done: Boolean
)

data class CalibrationStats(
    val completedCount: Int,
    val partialCount: Int,
    val avgPlannedMin: Int,
    val avgActualMin: Int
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

    const val OUTCOME_DONE = "DONE"
    const val OUTCOME_CUTOFF = "CUTOFF"
    const val OUTCOME_DRIFTED = "DRIFTED"
    private val VALID_OUTCOMES = setOf(OUTCOME_DONE, OUTCOME_CUTOFF, OUTCOME_DRIFTED)

    private const val DAYS_FILE = "awareness_days.json"
    private const val CHECKINS_FILE = "awareness_checkins.jsonl"
    private const val SESSIONS_FILE = "awareness_sessions.jsonl"
    private const val SEEDED_KEY = "history_seeded_v1"

    private const val DAY_MS = 24L * 60L * 60L * 1000L

    private val FILLER_WORDS = setOf(
        "عايز", "عاوز", "محتاج", "هشوف", "اشوف", "شوف", "بس", "شويه", "شوية",
        "دقايق", "دقيقه", "دقيقة", "عشان", "علشان", "من", "في", "على", "علي",
        "الي", "إلى", "الى", "ده", "دي", "دا", "يا", "انا", "أنا", "ممكن",
        "لازم", "ضروري", "سريع", "سريعه", "سريعة", "مهم", "مهمه", "مهمة",
        "need", "want", "just", "check", "open", "for", "the", "to", "a", "an",
        "quick", "min", "mins", "minute", "minutes", "really", "please", "pls",
        "app", "back", "now", "fast", "some", "my", "on", "in", "it", "is"
    )

    private val lock = Any()
    /** منفّذ واحد لكتابة ملف الأيام، عشان الترتيب يفضل محفوظ والـ main thread يفضل فاضي. */
    private val dayWriter = java.util.concurrent.Executors.newSingleThreadExecutor()
    private var sessionsCache: List<SessionEntry>? = null
    private var sessionsCacheLen: Long = -1L
    private var sessionsCacheMtime: Long = -1L
    private var checkInsCache: List<CheckInEntry>? = null
    private var checkInsCacheLen: Long = -1L
    private var checkInsCacheMtime: Long = -1L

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

    fun newCheckInId(pkg: String): String = "c_${System.currentTimeMillis()}_${pkg.hashCode()}"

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
        // الكتابة على منفّذ واحد مرتّب في الخلفية بدل الـ main thread، فالترتيب محفوظ.
        val app = context.applicationContext
        val f = focusMinutes.coerceAtLeast(0)
        val b = blocks.coerceAtLeast(0)
        val p = passes.coerceAtLeast(0)
        val pm = passMinutes.coerceAtLeast(0)
        dayWriter.execute {
            synchronized(lock) {
                try {
                    ensureSeededLocked(app)
                    val days = readDaysLocked(app)
                    val obj = JSONObject().apply {
                        put("f", f)
                        put("b", b)
                        put("p", p)
                        put("pm", pm)
                    }
                    days.put(date, obj)
                    writeAtomic(daysFile(app), days.toString())
                } catch (_: Throwable) {
                }
            }
        }
    }

    /** Adds focus minutes directly to a specific historical date (used when a session ends right across midnight). */
    fun addFocusToDay(context: Context, date: String, deltaMinutes: Int) {
        if (date.isBlank() || deltaMinutes <= 0) return
        val app = context.applicationContext
        dayWriter.execute {
            synchronized(lock) {
                try {
                    ensureSeededLocked(app)
                    val days = readDaysLocked(app)
                    val prev = days.optJSONObject(date)
                    val obj = JSONObject().apply {
                        put("f", (prev?.optInt("f", 0) ?: 0) + deltaMinutes)
                        put("b", prev?.optInt("b", 0) ?: 0)
                        put("p", prev?.optInt("p", 0) ?: 0)
                        put("pm", prev?.optInt("pm", 0) ?: 0)
                    }
                    days.put(date, obj)
                    writeAtomic(daysFile(app), days.toString())
                } catch (_: Throwable) {
                }
            }
        }
    }

    /** يسجّل محاولة فتح لتطبيق محجوب (لإحصائيات Top Apps وملخّص اليوم). */
    fun recordBlockEvent(context: Context, pkg: String, appLabel: String) {
        if (pkg.isBlank()) return
        val now = System.currentTimeMillis()
        val obj = JSONObject().apply {
            put("t", "c")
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
                checkInsCache = null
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
        emergency: Boolean = false,
        id: String = ""
    ): String {
        if (pkg.isBlank()) return ""
        val now = System.currentTimeMillis()
        val entryId = id.ifBlank { "c_${now}_${pkg.hashCode()}" }
        val normDec = if (decision.equals("YES", ignoreCase = true)) "YES" else "NO"
        val obj = JSONObject().apply {
            put("t", "c")
            put("id", entryId)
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
                checkInsCache = null
            } catch (_: Throwable) {
            }
        }
        return entryId
    }

    /** يضيف ختم نتيجة تصريح سابق (DONE / CUTOFF / DRIFTED) بدون إعادة كتابة الملف. */
    fun updateCheckInOutcome(context: Context, checkInId: String, outcome: String) {
        val norm = outcome.trim().uppercase(Locale.ROOT)
        if (checkInId.isBlank() || norm !in VALID_OUTCOMES) return
        val obj = JSONObject().apply {
            put("t", "v")
            put("id", checkInId)
            put("v", norm)
        }
        synchronized(lock) {
            try {
                checkInsFile(context).appendText(obj.toString() + "\n", Charsets.UTF_8)
                checkInsCache = null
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
                sessionsCache = null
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
                sessionsCache = null
            } catch (_: Throwable) {
            }
        }
    }

    /** Atomically extends an existing session entry without duplicating it or altering its timestamp/task. */
    fun extendSession(
        context: Context,
        sessionId: String,
        newMinutes: Int,
        newPlannedMinutes: Int,
        partial: Boolean = false
    ) {
        if (sessionId.isBlank() || newMinutes <= 0) return
        val obj = JSONObject().apply {
            put("t", "e")
            put("id", sessionId)
            put("min", newMinutes.coerceAtLeast(1))
            put("plan", newPlannedMinutes.coerceAtLeast(1))
            put("part", partial)
        }
        synchronized(lock) {
            try {
                sessionsFile(context).appendText(obj.toString() + "\n", Charsets.UTF_8)
                sessionsCache = null
            } catch (_: Throwable) {
            }
        }
    }

    private fun allCheckInsLocked(context: Context): List<CheckInEntry> {
        val file = checkInsFile(context)
        if (!file.exists()) {
            checkInsCache = null
            checkInsCacheLen = -1L
            checkInsCacheMtime = -1L
            return emptyList()
        }
        val len = file.length()
        val mtime = file.lastModified()
        checkInsCache?.let { cached ->
            if (len == checkInsCacheLen && mtime == checkInsCacheMtime) return cached
        }
        val out = ArrayList<CheckInEntry>()
        val patchedOutcomes = HashMap<String, String>()
        try {
            file.useLines(Charsets.UTF_8) { lines ->
                for (line in lines) {
                    if (line.isBlank()) continue
                    val obj = try {
                        JSONObject(line)
                    } catch (_: Throwable) {
                        continue
                    }
                    // سطور الختم ملهاش pkg/d، فلازم تتجمع كلها قبل الفلترة.
                    if (obj.optString("t", "c") == "v") {
                        val id = obj.optString("id", "")
                        val v = obj.optString("v", "").uppercase(Locale.ROOT)
                        if (id.isNotBlank() && v in VALID_OUTCOMES) {
                            patchedOutcomes[id] = v
                        }
                        continue
                    }
                    val pkg = obj.optString("pkg", "")
                    val date = obj.optString("d", "")
                    val inlineOutcome = obj.optString("v", "").uppercase(Locale.ROOT)
                        .takeIf { it in VALID_OUTCOMES } ?: ""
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
                            emergency = obj.optBoolean("em", false),
                            outcome = inlineOutcome
                        )
                    )
                }
            }
        } catch (_: Throwable) {
        }
        val resolved = if (patchedOutcomes.isEmpty()) out else out.map { e ->
            val patched = patchedOutcomes[e.id]
            if (patched != null) e.copy(outcome = patched) else e
        }
        checkInsCache = resolved
        checkInsCacheLen = len
        checkInsCacheMtime = mtime
        return resolved
    }

    private fun parseCheckInsLocked(
        context: Context,
        filterPkg: String? = null,
        filterDate: String? = null
    ): List<CheckInEntry> {
        val all = allCheckInsLocked(context)
        if (filterPkg == null && filterDate == null) return all
        return all.filter {
            (filterPkg == null || it.pkg == filterPkg) &&
                (filterDate == null || it.date == filterDate)
        }
    }

    private fun parseSessionsLocked(context: Context): List<SessionEntry> {
        val file = sessionsFile(context)
        if (!file.exists()) {
            sessionsCache = null
            sessionsCacheLen = -1L
            sessionsCacheMtime = -1L
            return emptyList()
        }
        val len = file.length()
        val mtime = file.lastModified()
        sessionsCache?.let { cached ->
            if (len == sessionsCacheLen && mtime == sessionsCacheMtime) return cached
        }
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
                    when (type) {
                        "p" -> {
                            val existing = byId[id]
                            if (existing != null) {
                                byId[id] = existing.copy(taskDone = obj.optBoolean("done", existing.taskDone))
                            }
                        }
                        "e" -> {
                            val existing = byId[id]
                            if (existing != null) {
                                byId[id] = existing.copy(
                                    minutes = obj.optInt("min", existing.minutes).coerceAtLeast(1),
                                    plannedMinutes = obj.optInt("plan", existing.plannedMinutes).coerceAtLeast(1),
                                    partial = obj.optBoolean("part", existing.partial)
                                )
                            }
                        }
                        else -> {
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
            }
        } catch (_: Throwable) {
        }
        val resolved = byId.values.toList()
        sessionsCache = resolved
        sessionsCacheLen = len
        sessionsCacheMtime = mtime
        return resolved
    }

    // ---------- تطبيع ومقارنة الأعذار محليًا ----------

    private fun normalizeReason(raw: String): String {
        val sb = StringBuilder(raw.length)
        for (ch in raw.lowercase(Locale.ROOT)) {
            when (ch) {
                in '\u064B'..'\u065F', '\u0670', '\u0640' -> Unit // تشكيل وتطويل
                'أ', 'إ', 'آ', 'ٱ' -> sb.append('ا')
                'ى' -> sb.append('ي')
                'ة' -> sb.append('ه')
                'ؤ' -> sb.append('و')
                'ئ' -> sb.append('ي')
                else -> if (ch.isLetterOrDigit() || ch.isWhitespace()) sb.append(ch) else sb.append(' ')
            }
        }
        return sb.toString().trim().replace(Regex("\\s+"), " ")
    }

    private fun extractTokens(norm: String): Set<String> {
        if (norm.isEmpty()) return emptySet()
        return norm.split(' ')
            .filter { it.length >= 2 && it !in FILLER_WORDS }
            .toSet()
    }

    private fun isSimilarReason(curNorm: String, curTokens: Set<String>, pastRaw: String): Boolean {
        if (curNorm.length < 3) return false
        val pastNorm = normalizeReason(pastRaw)
        if (pastNorm.length < 3) return false
        if (curNorm == pastNorm) return true
        val pastTokens = extractTokens(pastNorm)
        if (curTokens.isEmpty() || pastTokens.isEmpty()) return false
        val intersection = curTokens.count { it in pastTokens }
        if (intersection == 0) return false
        val union = curTokens.size + pastTokens.size - intersection
        val jaccard = intersection.toDouble() / union.toDouble()
        return when {
            curTokens.size == 1 && pastTokens.size == 1 -> intersection == 1
            else -> intersection >= 2 && jaccard >= 0.55
        }
    }

    /** ذاكرة التطبيق المدمجة لـ Gemini (آخر 3 أيام + بصمة 14/30 يوم + كاشف تكرار الأعذار). */
    fun appMemoryStats(context: Context, pkg: String, currentReason: String): AppMemoryStats {
        val now = System.currentTimeMillis()
        val cut3d = now - 3L * DAY_MS
        val cut7d = now - 7L * DAY_MS
        val cut14d = now - 14L * DAY_MS
        val cut30d = now - 30L * DAY_MS

        val curNorm = normalizeReason(currentReason)
        val curTokens = extractTokens(curNorm)

        synchronized(lock) {
            val all = parseCheckInsLocked(context, filterPkg = pkg)
                .filter { it.decision != "BLOCK" }
                .sortedByDescending { it.timestamp }

            val recent = all.filter { it.timestamp >= cut3d }.take(8)
            val regular30d = all.filter { it.decision == "YES" && !it.emergency && it.timestamp >= cut30d }
            val done30d = regular30d.count { it.outcome == OUTCOME_DONE }
            val cutoff30d = regular30d.count { it.outcome == OUTCOME_CUTOFF }
            val drifted30d = regular30d.count { it.outcome == OUTCOME_DRIFTED }

            val stamped30d = regular30d.filter { it.outcome.isNotBlank() }
            val last3 = stamped30d.take(3).map { it.outcome }
            var cutoffStreak = 0
            for (e in stamped30d) {
                if (e.outcome == OUTCOME_CUTOFF) cutoffStreak++ else break
            }

            val cut1h = now - 60L * 60_000L
            val quickPasses1h = all.count {
                it.decision == "YES" && !it.emergency && it.timestamp >= cut1h
            }
            val emergency14d = all.count { it.emergency && it.timestamp >= cut14d }

            val entries14dAsc = all.filter { it.timestamp >= cut14d }.sortedBy { it.timestamp }
            val gaps = ArrayList<Int>()
            var quickRetries = 0
            for (i in 0 until entries14dAsc.lastIndex) {
                val cur = entries14dAsc[i]
                if (cur.decision == "YES" && !cur.emergency) {
                    val next = entries14dAsc[i + 1]
                    val rawGapMin = ((next.timestamp - cur.timestamp) / 60_000L).toInt()
                    if (rawGapMin > 0) {
                        val afterExpiryMin = (rawGapMin - cur.minutes).coerceAtLeast(0)
                        gaps.add(afterExpiryMin)
                        if (afterExpiryMin <= 30) quickRetries++
                    }
                }
            }
            val medianGap = if (gaps.isEmpty()) {
                0
            } else {
                gaps.sort()
                val mid = gaps.size / 2
                if (gaps.size % 2 == 1) gaps[mid] else (gaps[mid - 1] + gaps[mid]) / 2
            }

            var repCount = 0
            var repDone = 0
            var repCutoff = 0
            var repDrifted = 0
            if (curNorm.length >= 3) {
                for (e in all) {
                    if (e.timestamp < cut7d) break
                    if (e.reason.isNotBlank() && isSimilarReason(curNorm, curTokens, e.reason)) {
                        repCount++
                        when (e.outcome) {
                            OUTCOME_DONE -> repDone++
                            OUTCOME_CUTOFF -> repCutoff++
                            OUTCOME_DRIFTED -> repDrifted++
                        }
                    }
                }
            }

            return AppMemoryStats(
                recentCheckIns = recent,
                doneCount30d = done30d,
                cutoffCount30d = cutoff30d,
                driftedCount30d = drifted30d,
                emergencyCount14d = emergency14d,
                last3StampedOutcomes = last3,
                quickRetryCount14d = quickRetries,
                medianGapMinutes14d = medianGap,
                repeatedReasonCount7d = repCount,
                repeatedDone7d = repDone,
                repeatedCutoff7d = repCutoff,
                repeatedDrifted7d = repDrifted,
                cutoffStreak = cutoffStreak,
                quickPasses1h = quickPasses1h
            )
        }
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

    /** خريطة إحصائيات اليوم لكل التطبيقات — لتاب Apps. */
    fun appTodayStatsMap(context: Context): Map<String, AppTodayStats> {
        val today = todayKey()
        synchronized(lock) {
            val entries = parseCheckInsLocked(context, filterDate = today)
            val map = HashMap<String, IntArray>() // [blocks, denials, passes, passMin]
            for (e in entries) {
                val arr = map.getOrPut(e.pkg) { IntArray(4) }
                when (e.decision) {
                    "BLOCK" -> arr[0]++
                    "NO" -> arr[1]++
                    "YES" -> {
                        arr[2]++
                        arr[3] += e.minutes
                    }
                }
            }
            return map.mapValues { (_, a) -> AppTodayStats(a[0], a[1], a[2], a[3]) }
        }
    }

    /** إشارات السياق الذكي العابر للتطبيقات (التنطيط، الزخم، ساعات الذروة والضعف). */
    fun crossAppContext(context: Context, currentPkg: String): CrossAppContext {
        val now = System.currentTimeMillis()
        val today = todayKey()
        val cut15m = now - 15L * 60_000L
        val cut30d = now - 30L * DAY_MS

        synchronized(lock) {
            val allCheckIns = parseCheckInsLocked(context)
            val otherDenials = allCheckIns
                .filter { it.pkg != currentPkg && it.decision == "NO" && it.timestamp >= cut15m }
                .sortedByDescending { it.timestamp }
                .distinctBy { it.pkg }
                .take(4)
                .map { it.appLabel to (((now - it.timestamp) / 60_000L).toInt().coerceAtLeast(0)) }

            var tDone = 0
            var tCutoff = 0
            var tDrift = 0
            val driftByHour = IntArray(24)
            var totalDrift30d = 0
            val cal = Calendar.getInstance()
            for (c in allCheckIns) {
                if (c.date == today && c.decision == "YES" && !c.emergency) {
                    when (c.outcome) {
                        OUTCOME_DONE -> tDone++
                        OUTCOME_CUTOFF -> tCutoff++
                        OUTCOME_DRIFTED -> tDrift++
                    }
                }
                if (c.timestamp >= cut30d && c.outcome == OUTCOME_DRIFTED) {
                    cal.timeInMillis = c.timestamp
                    driftByHour[cal.get(Calendar.HOUR_OF_DAY)]++
                    totalDrift30d++
                }
            }

            val sessions = parseSessionsLocked(context)
            val todayLast = sessions.filter { it.date == today }.maxByOrNull { it.timestamp }
            val minSinceFocus = if (todayLast != null) {
                ((now - todayLast.timestamp) / 60_000L).toInt().coerceAtLeast(0)
            } else -1
            val lastDur = todayLast?.minutes ?: 0

            val focusByHour = IntArray(24)
            var sessionCount30d = 0
            for (s in sessions) {
                if (s.timestamp >= cut30d) {
                    // الجلسة بتتوزّع على الساعات اللي اشتغلت فيها فعلاً، مش كلها في ساعة نهايتها.
                    var remaining = s.minutes
                    var cursor = s.timestamp - s.minutes * 60_000L
                    while (remaining > 0) {
                        cal.timeInMillis = cursor
                        val hour = cal.get(Calendar.HOUR_OF_DAY)
                        val hourEnd = cursor - (cursor % 3_600_000L) + 3_600_000L
                        val slice = minOf(remaining, ((hourEnd - cursor) / 60_000L).toInt().coerceAtLeast(1))
                        focusByHour[hour] += slice
                        remaining -= slice
                        cursor += slice * 60_000L
                    }
                    sessionCount30d++
                }
            }

            fun best4hWindow(buckets: IntArray): String {
                var bestStart = 0
                var bestSum = -1
                for (h in 0 until 24) {
                    val sum = buckets[h] + buckets[(h + 1) % 24] + buckets[(h + 2) % 24] + buckets[(h + 3) % 24]
                    if (sum > bestSum) {
                        bestSum = sum
                        bestStart = h
                    }
                }
                val endH = (bestStart + 4) % 24
                return String.format(Locale.US, "%02d:00-%02d:00", bestStart, endH)
            }

            val peakWin = if (sessionCount30d >= 5) best4hWindow(focusByHour) else ""
            val weakWin = if (totalDrift30d >= 4) best4hWindow(driftByHour) else ""

            return CrossAppContext(
                otherAppDenials15m = otherDenials,
                minutesSinceLastFocusEnd = minSinceFocus,
                lastFocusDurationMinutes = lastDur,
                peakFocusWindow = peakWin,
                weakDriftWindow = weakWin,
                todayDoneAllApps = tDone,
                todayCutoffAllApps = tCutoff,
                todayDriftedAllApps = tDrift,
                focusByHour30d = focusByHour,
                driftByHour30d = driftByHour
            )
        }
    }

    /** إجمالي ختومات آخر 30 يوم لكل التطبيقات (Done / Cutoff / Drifted) لسطر Patterns في Stats. */
    fun followThrough30d(context: Context): Triple<Int, Int, Int> {
        val cut30d = System.currentTimeMillis() - 30L * DAY_MS
        synchronized(lock) {
            var done = 0
            var cutoff = 0
            var drifted = 0
            for (c in parseCheckInsLocked(context)) {
                if (c.timestamp >= cut30d && c.decision == "YES" && !c.emergency) {
                    when (c.outcome) {
                        OUTCOME_DONE -> done++
                        OUTCOME_CUTOFF -> cutoff++
                        OUTCOME_DRIFTED -> drifted++
                    }
                }
            }
            return Triple(done, cutoff, drifted)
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

    /** كل أحداث يوم معيّن (مرتبة تصاعديًا من الصبح لليل) — للإيصال الورقي. */
    fun normalizeReasonKey(raw: String): String = normalizeReason(raw)

    fun checkInsForDate(context: Context, date: String): List<CheckInEntry> {
        synchronized(lock) {
            return parseCheckInsLocked(context, filterDate = date)
                .sortedBy { it.timestamp }
        }
    }

    fun checkInsForDates(context: Context, dates: Set<String>): List<CheckInEntry> {
        if (dates.isEmpty()) return emptyList()
        synchronized(lock) {
            return parseCheckInsLocked(context)
                .filter { it.date in dates }
                .sortedBy { it.timestamp }
        }
    }

    fun sessionsForDates(context: Context, dates: Set<String>): List<SessionEntry> {
        if (dates.isEmpty()) return emptyList()
        synchronized(lock) {
            return parseSessionsLocked(context)
                .filter { it.date in dates }
                .sortedBy { it.timestamp }
        }
    }

    /** أرقام يوم واحد، مع قراءة حيّة من Prefs لو اليوم هو النهاردة. */
    /**
     * نسخة مجمّعة من [dayStatsForDate]: بتقرأ ملف الأيام مرة واحدة وترجّع كل التواريخ المطلوبة،
     * بدل ما كل تاريخ يعيد قراءة الملف من أوله لآخره.
     */
    fun dayStatsForDates(context: Context, dates: Collection<String>): Map<String, DayStats> {
        if (dates.isEmpty()) return emptyMap()
        val today = todayKey()
        synchronized(lock) {
            ensureSeededLocked(context)
            val days = readDaysLocked(context)
            val out = HashMap<String, DayStats>(dates.size)
            for (date in dates) {
                val obj = days.optJSONObject(date)
                val f = obj?.optInt("f", 0) ?: 0
                val b = obj?.optInt("b", 0) ?: 0
                val p = obj?.optInt("p", 0) ?: 0
                val pm = obj?.optInt("pm", 0) ?: 0
                out[date] = if (date == today) {
                    DayStats(
                        date = date,
                        focusMinutes = maxOf(f, Prefs.focusMinutesToday(context)),
                        blocks = maxOf(b, Prefs.blocksToday(context)),
                        passes = maxOf(p, Prefs.passesToday(context)),
                        passMinutes = maxOf(pm, Prefs.passMinutesToday(context))
                    )
                } else {
                    DayStats(date, f, b, p, pm)
                }
            }
            return out
        }
    }

    fun dayStatsForDate(context: Context, date: String): DayStats {
        val isToday = date == todayKey()
        synchronized(lock) {
            ensureSeededLocked(context)
            val obj = readDaysLocked(context).optJSONObject(date)
            val f = obj?.optInt("f", 0) ?: 0
            val b = obj?.optInt("b", 0) ?: 0
            val p = obj?.optInt("p", 0) ?: 0
            val pm = obj?.optInt("pm", 0) ?: 0
            return if (isToday) {
                DayStats(
                    date = date,
                    focusMinutes = maxOf(f, Prefs.focusMinutesToday(context)),
                    blocks = maxOf(b, Prefs.blocksToday(context)),
                    passes = maxOf(p, Prefs.passesToday(context)),
                    passMinutes = maxOf(pm, Prefs.passMinutesToday(context))
                )
            } else {
                DayStats(date, f, b, p, pm)
            }
        }
    }

    /** ملخّص كل التطبيقات، مرتّب حسب أكثرها محاولات حجب وتصاريح. */
    fun appSummaries(context: Context, sinceMs: Long = 0L): List<AppSummary> {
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
                if (sinceMs > 0L && e.timestamp < sinceMs) continue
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
            if (d.focusMinutes >= Prefs.STREAK_MIN_MINUTES) activeDates.add(d.date)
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

    fun calibrationStats(context: Context, daysBack: Int = 30): CalibrationStats {
        val cutMs = System.currentTimeMillis() - daysBack.coerceAtLeast(1) * DAY_MS
        synchronized(lock) {
            val sessions = parseSessionsLocked(context).filter { it.timestamp >= cutMs && it.plannedMinutes > 0 }
            if (sessions.isEmpty()) return CalibrationStats(0, 0, 0, 0)
            val completed = sessions.count { !it.partial }
            val partial = sessions.count { it.partial }
            val avgPlanned = (sessions.sumOf { it.plannedMinutes }.toFloat() / sessions.size).toInt()
            val avgActual = (sessions.sumOf { it.minutes }.toFloat() / sessions.size).toInt()
            return CalibrationStats(completed, partial, avgPlanned, avgActual)
        }
    }

    fun taskCalibration(context: Context, task: String): Pair<Int, Int>? {
        val clean = task.trim().lowercase(Locale.ROOT)
        if (clean.length < 2) return null
        synchronized(lock) {
            val matched = parseSessionsLocked(context)
                .filter { it.plannedMinutes > 0 && it.task.trim().lowercase(Locale.ROOT) == clean }
                .sortedByDescending { it.timestamp }
                .take(6)
            if (matched.size < 2) return null
            val avgPlanned = (matched.sumOf { it.plannedMinutes }.toFloat() / matched.size).toInt()
            val avgActual = (matched.sumOf { it.minutes }.toFloat() / matched.size).toInt()
            return avgPlanned to avgActual
        }
    }

    fun appPassTrend7d(context: Context, pkg: String): Int? = appPassTrendMap7d(context)[pkg]

    fun appPassTrendMap7d(context: Context): Map<String, Int> {
        val now = System.currentTimeMillis()
        val cut7 = now - 7L * DAY_MS
        val cut14 = now - 14L * DAY_MS
        synchronized(lock) {
            val curr = HashMap<String, Int>()
            val prev = HashMap<String, Int>()
            for (c in parseCheckInsLocked(context)) {
                if (c.decision != "YES") continue
                when {
                    c.timestamp >= cut7 -> curr[c.pkg] = (curr[c.pkg] ?: 0) + c.minutes
                    c.timestamp >= cut14 -> prev[c.pkg] = (prev[c.pkg] ?: 0) + c.minutes
                }
            }
            val pkgs = curr.keys + prev.keys
            val out = HashMap<String, Int>(pkgs.size)
            for (p in pkgs) {
                val cVal = curr[p] ?: 0
                val pVal = prev[p] ?: 0
                if (pVal <= 0) continue
                out[p] = Math.round(((cVal - pVal) * 100f) / pVal.toFloat())
            }
            return out
        }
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
                        put("t", "c")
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
                        if (c.outcome.isNotBlank()) put("v", c.outcome)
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
        // Flush any queued syncDay/addFocusToDay writes outside lock so they cannot overwrite restored data.
        try {
            dayWriter.submit {}.get(2L, TimeUnit.SECONDS)
        } catch (_: Throwable) {
        }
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
                val type = obj.optString("t", "c")
                if (type == "v") {
                    if (obj.optString("id", "").isBlank()) continue
                } else {
                    if (obj.optString("pkg", "").isBlank()) continue
                    if (!obj.has("t")) obj.put("t", "c")
                }
                checkInsSb.append(obj.toString()).append('\n')
            }
            writeAtomic(checkInsFile(context), checkInsSb.toString())
            sessionsCache = null
            checkInsCache = null

            appContext(context)
                .getSharedPreferences(Prefs.FILE, Context.MODE_PRIVATE)
                .edit()
                .putBoolean(SEEDED_KEY, true)
                .apply()
        }
    }
}
