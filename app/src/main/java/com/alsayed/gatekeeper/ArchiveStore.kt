package com.alsayed.gatekeeper

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

data class MonthlyStamp(
    val id: String,
    val name: String,
    val tier: ArchiveRarity?,
    val denomination: String,
    val dateEarned: String,
    val requirementTag: String,
    val centerDetail: String
)

data class MonthLedger(
    val monthKey: String,
    val label: String,
    val roman: String,
    val daysInMonth: Int,
    val totalMinutes: Int,
    val totalHours: String,
    val passesTotal: Int,
    val depthMinutes: Int,
    val depthDate: String,
    val goalDays: List<Int>,
    val passDays: List<Int>,
    val cleanGoalDaysCount: Int,
    val passDaysCount: Int,
    val streakPeak: Int,
    val dawnCount: Int,
    val dawnTime: String,
    val dawnDate: String,
    val reboundCount: Int,
    val reboundDate: String
)

data class WeeklyRelief(
    val weekId: String,
    val dateRange: String,
    val focusTotalDuration: String,
    val passesTotal: Int,
    val allGoalClean: Boolean,
    val focusByHour: IntArray,
    val driftByHour: IntArray
)

data class PendingDispatch(
    val id: String,
    val kind: String,
    val earnedAtMs: Long,
    val sessionMinutes: Int,
    val cleanSession: Boolean,
    val minRarity: ArchiveRarity,
    val fromFlow: Boolean = false
)

data class ArchiveUnlock(
    val itemId: String,
    val rarity: ArchiveRarity,
    val copies: Int,
    val unlockedAtMs: Long,
    val sessionMinutes: Int
)

data class DraftSketch(
    val id: String,
    val timestamp: Long,
    val elapsedMinutes: Int,
    val plannedMinutes: Int,
    val task: String
)

enum class TrustRank(val label: String, val summary: String, val perk: String) {
    PROBATION("Probation", "Building follow-through record", "Standard strict Gatekeeper coaching"),
    STEADY("Steady", "Consistent honest check-ins", "Unlocks Weekly Dossier insight badge"),
    TRUSTED("Trusted", "Strong 30d follow-through", "Unlocks Celestial Indigo archive accent"),
    MASTER("Master", "Rare sustained mastery", "Unlocks Obsidian Gold & Secret mastery path")
}

data class PassportStamp(
    val id: String,
    val symbol: String,
    val title: String,
    val requirement: String,
    val secret: Boolean,
    val unlockedAtMs: Long
)

data class MorningContract(
    val date: String,
    val title: String,
    val progress: Int,
    val target: Int,
    val completed: Boolean,
    val claimed: Boolean
)

data class GhostPace(
    val todayMinutes: Int,
    val lastWeekMinutes: Int,
    val deltaMinutes: Int,
    val lastWeekLabel: String
)

data class TearResult(
    val dispatch: PendingDispatch,
    val itemId: String,
    val isHadith: Boolean,
    val rarity: ArchiveRarity,
    val isNew: Boolean,
    val upgradedFrom: ArchiveRarity?,
    val copies: Int,
    val secretAlsoUnlockedId: String? = null,
    val spec: StampSpec? = null
)

object ArchiveStore {
    const val MIN_SESSION_MINUTES = 20
    const val BRASS_SESSION_MINUTES = 45
    const val GILDED_SESSION_MINUTES = 90
    const val DEFLECTIONS_FOR_SEAL = 5
    private const val MAX_DRAFTS = 60
    private const val MAX_PENDING = 24
    private const val FILE_NAME = "awareness_archive.json"

    private const val STAMP_FIRST_LIGHT = "first_light"
    private const val STAMP_UNBROKEN_90 = "unbroken_90"
    private const val STAMP_IRON_WALL = "iron_wall"
    private const val STAMP_SEVEN_DAYS = "sovereign_week"
    private const val STAMP_QUIET_MIDNIGHT = "quiet_midnight"

    private data class State(
        val dispatches: MutableList<PendingDispatch> = ArrayList(),
        val awardedSessionIds: MutableSet<String> = HashSet(),
        val unlocked: MutableMap<String, ArchiveUnlock> = LinkedHashMap(),
        val stamps: MutableMap<String, Long> = LinkedHashMap(),
        val drafts: MutableList<DraftSketch> = ArrayList(),
        var pityBrass: Int = 0,
        var pityGold: Int = 0,
        var dailyDate: String = "",
        var dailyCount: Int = 0,
        var deflectionDate: String = "",
        var deflectionCount: Int = 0,
        val deflectionHoldKeys: MutableSet<String> = HashSet(),
        var deflectionSealDate: String = "",
        var long90Count: Int = 0,
        var paperStyle: String = "standard",
        var lastEarnedAtMs: Long = 0L,
        var lastEarnedLabel: String = "",
        var legacySkyMigrated: Boolean = false,
        var welcomeGranted: Boolean = false,
        val contractClaimedDates: MutableSet<String> = HashSet(),
        val sealedDates: MutableSet<String> = HashSet(),
        val mountedStamps: MutableMap<String, Long> = LinkedHashMap(),
        val keptSpecimens: MutableMap<String, MutableList<String>> = LinkedHashMap(),
        val stampedGrades: MutableMap<String, Int> = LinkedHashMap(),
        val closedMonthTiers: MutableMap<String, String> = LinkedHashMap(),
    )

    private val lock = Any()

    /** أقصى عدد طوابع محفوظة كاملة في الشهر الواحد. */
    const val KEPT_SPECIMEN_CAP = 4
    private var cached: State? = null

    private fun todayKey(): String =
        SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())

    private fun archiveFile(context: Context): File =
        File(context.applicationContext.filesDir, FILE_NAME)

    private fun writeAtomic(target: File, content: String) {
        val tmp = File(target.parentFile, target.name + ".tmp")
        tmp.writeText(content, Charsets.UTF_8)
        if (!tmp.renameTo(target)) {
            tmp.copyTo(target, overwrite = true)
            tmp.delete()
        }
    }

    private fun loadLocked(context: Context): State {
        cached?.let { return it }
        val file = archiveFile(context)
        val state = if (!file.exists()) {
            State()
        } else {
            try {
                decode(JSONObject(file.readText(Charsets.UTF_8)))
            } catch (_: Throwable) {
                State()
            }
        }
        maybeGrantWelcomeDispatchLocked(context, state)
        cached = state
        return state
    }

    private fun maybeGrantWelcomeDispatchLocked(context: Context, state: State) {
        if (state.welcomeGranted) return
        state.welcomeGranted = true
        saveLocked(context, state)
    }

    private fun saveLocked(context: Context, state: State) {
        try {
            writeAtomic(archiveFile(context), encode(state).toString())
        } catch (_: Throwable) {
        }
    }

    private fun rollDailyCounters(state: State) {
        val today = todayKey()
        if (state.dailyDate != today) {
            state.dailyDate = today
            state.dailyCount = 0
        }
        if (state.deflectionDate != today) {
            state.deflectionDate = today
            state.deflectionCount = 0
            state.deflectionHoldKeys.clear()
        }
    }

    fun signature(context: Context): String = synchronized(lock) {
        val st = loadLocked(context)
        rollDailyCounters(st)
        val today = todayKey()
        val keptSig = st.keptSpecimens.entries.sortedBy { it.key }.joinToString(",") { "${it.key}:${it.value.joinToString(".")}" }
        "${st.unlocked.size}|${st.dispatches.size}|${st.mountedStamps.size}|${st.stampedGrades.size}|${st.closedMonthTiers.size}|$keptSig|${st.stamps.size}|${st.deflectionCount}|${st.dailyCount}|${st.paperStyle}|${st.drafts.size}|${today in st.contractClaimedDates}|${today in st.sealedDates}"
    }

    fun pendingDispatches(context: Context): List<PendingDispatch> = synchronized(lock) {
        ArrayList(loadLocked(context).dispatches)
    }

    fun pendingCount(context: Context): Int = synchronized(lock) {
        loadLocked(context).dispatches.size
    }

    fun unlockedMap(context: Context): Map<String, ArchiveUnlock> = synchronized(lock) {
        LinkedHashMap(loadLocked(context).unlocked)
    }

    fun unlockedCount(context: Context): Int = synchronized(lock) {
        loadLocked(context).unlocked.size
    }

    fun recentDrafts(context: Context, limit: Int = 10): List<DraftSketch> = synchronized(lock) {
        loadLocked(context).drafts.sortedByDescending { it.timestamp }.take(limit)
    }

    fun pityProgress(context: Context): Pair<Int, Int> = synchronized(lock) {
        val st = loadLocked(context)
        st.pityBrass to st.pityGold
    }

    fun dailyDispatchesUsed(context: Context): Int = synchronized(lock) {
        val st = loadLocked(context)
        rollDailyCounters(st)
        st.dailyCount
    }

    fun deflectionsToday(context: Context): Int = synchronized(lock) {
        val st = loadLocked(context)
        rollDailyCounters(st)
        st.deflectionCount
    }

    fun lastEarnedSummary(context: Context): Pair<Long, String> = synchronized(lock) {
        val st = loadLocked(context)
        st.lastEarnedAtMs to st.lastEarnedLabel
    }

    fun paperStyle(context: Context): String = synchronized(lock) {
        loadLocked(context).paperStyle
    }

    fun setPaperStyle(context: Context, style: String): Boolean = synchronized(lock) {
        if (style !in unlockedPaperStyles(context)) return@synchronized false
        val st = loadLocked(context)
        st.paperStyle = style
        saveLocked(context, st)
        true
    }

    fun unlockedPaperStyles(context: Context): Set<String> {
        val rank = trustRank(context)
        val totalCards = unlockedCount(context)
        val out = LinkedHashSet<String>()
        out.add("standard")
        if (rank.ordinal >= TrustRank.STEADY.ordinal || totalCards >= 6) out.add("indigo")
        if (rank.ordinal >= TrustRank.TRUSTED.ordinal || totalCards >= 12) out.add("parchment")
        if (rank == TrustRank.MASTER || totalCards >= 24) out.add("obsidian_gold")
        return out
    }

    fun trustRank(context: Context): TrustRank {
        val (done, _, drifted) = HistoryStore.followThrough30d(context)
        val total = done + drifted
        val ratio = if (total > 0) done.toFloat() / total.toFloat() else 0f
        return when {
            done >= 25 && ratio >= 0.85f -> TrustRank.MASTER
            done >= 12 && ratio >= 0.72f -> TrustRank.TRUSTED
            done >= 5 && ratio >= 0.55f -> TrustRank.STEADY
            else -> TrustRank.PROBATION
        }
    }

    fun passportStamps(context: Context): List<PassportStamp> = synchronized(lock) {
        val st = loadLocked(context)
        fun ts(id: String): Long = st.stamps[id] ?: 0L
        listOf(
            PassportStamp(STAMP_FIRST_LIGHT, "06h", "First Light", "Finish a session before 07:00", false, ts(STAMP_FIRST_LIGHT)),
            PassportStamp(STAMP_UNBROKEN_90, "90m", "Unbroken", "Complete a 90m+ focus session", false, ts(STAMP_UNBROKEN_90)),
            PassportStamp(STAMP_IRON_WALL, "V", "Iron Wall", "5 clean deflections in one day", false, ts(STAMP_IRON_WALL)),
            PassportStamp(STAMP_SEVEN_DAYS, "VII", "Seven Days", "Reach a 7-day focus streak", false, ts(STAMP_SEVEN_DAYS)),
            PassportStamp(STAMP_QUIET_MIDNIGHT, "?", "????", "Hidden seal · keep focusing late", true, ts(STAMP_QUIET_MIDNIGHT))
        )
    }

    fun isTrophyUnlocked(context: Context, milestone: String): Boolean {
        val stats = HistoryStore.lifetimeStats(context)
        return when (milestone) {
            "100h" -> stats.totalFocusMinutes >= 6_000
            "30d" -> stats.bestStreak >= 30
            "500h" -> stats.totalFocusMinutes >= 30_000
            else -> false
        }
    }

    fun morningContract(context: Context): MorningContract {
        val today = todayKey()
        val claimed = synchronized(lock) { today in loadLocked(context).contractClaimedDates }
        val kind = kotlin.math.abs(today.hashCode()) % 3
        val focusToday = Prefs.focusMinutesToday(context)
        val goalHalf = (Prefs.dailyGoalMinutes(context).let { if (it <= 0) 120 else it } / 2).coerceAtLeast(30)
        return when (kind) {
            0 -> {
                val target = 45
                MorningContract(today, "Focus 45m today", focusToday.coerceAtMost(target), target, focusToday >= target, claimed)
            }
            1 -> {
                val defs = deflectionsToday(context)
                val target = 3
                MorningContract(today, "3 clean holds on Block screen", defs.coerceAtMost(target), target, defs >= target, claimed)
            }
            else -> MorningContract(today, "Reach ${Ui.formatDuration(goalHalf)} focus", focusToday.coerceAtMost(goalHalf), goalHalf, focusToday >= goalHalf, claimed)
        }
    }

    fun claimMorningContract(context: Context): PendingDispatch? {
        val contract = morningContract(context)
        if (!contract.completed || contract.claimed) return null
        synchronized(lock) {
            val st = loadLocked(context)
            if (st.contractClaimedDates.add(contract.date)) {
                saveLocked(context, st)
            }
        }
        return null
    }

    fun isDaySealed(context: Context, date: String): Boolean = synchronized(lock) {
        date in loadLocked(context).sealedDates
    }

    fun sealDay(context: Context, date: String) {
        if (date.isBlank()) return
        synchronized(lock) {
            val st = loadLocked(context)
            if (st.sealedDates.add(date)) {
                saveLocked(context, st)
            }
        }
    }

    fun ghostPaceToday(context: Context): GhostPace {
        val cal = Calendar.getInstance().apply { add(Calendar.DAY_OF_YEAR, -7) }
        val prevKey = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(cal.time)
        val prevLbl = SimpleDateFormat("EEE", Locale.US).format(cal.time)
        val todayMin = Prefs.focusMinutesToday(context)
        val prevMin = try {
            HistoryStore.dayStatsForDate(context, prevKey).focusMinutes
        } catch (_: Throwable) {
            0
        }
        return GhostPace(todayMin, prevMin, todayMin - prevMin, prevLbl)
    }

    fun recordDraftSketch(
        context: Context,
        sessionId: String,
        timestamp: Long,
        elapsedMinutes: Int,
        plannedMinutes: Int,
        task: String
    ) {
        if (elapsedMinutes < 1) return
        synchronized(lock) {
            val st = loadLocked(context)
            val id = sessionId.ifBlank { "d_$timestamp" }
            st.drafts.removeAll { it.id == id }
            st.drafts.add(
                DraftSketch(
                    id = id,
                    timestamp = timestamp,
                    elapsedMinutes = elapsedMinutes.coerceAtLeast(1),
                    plannedMinutes = plannedMinutes.coerceAtLeast(elapsedMinutes),
                    task = task.trim().take(80)
                )
            )
            while (st.drafts.size > MAX_DRAFTS) {
                st.drafts.removeAt(0)
            }
            saveLocked(context, st)
        }
    }

    fun recordSessionCompleted(
        context: Context,
        sessionId: String,
        minutes: Int,
        clean: Boolean,
        fromFlow: Boolean = false
    ): PendingDispatch? {
        if (minutes < MIN_SESSION_MINUTES) return null
        val safeId = sessionId.ifBlank { "s_${System.currentTimeMillis()}" }
        return synchronized(lock) {
            val st = loadLocked(context)
            rollDailyCounters(st)
            if (!st.awardedSessionIds.add(safeId)) return@synchronized null

            val now = System.currentTimeMillis()
            val cal = Calendar.getInstance().apply { timeInMillis = now }
            val hour = cal.get(Calendar.HOUR_OF_DAY)
            if (hour in 4..6) st.stamps[STAMP_FIRST_LIGHT] = now
            if (hour >= 23 || hour < 3) st.stamps[STAMP_QUIET_MIDNIGHT] = now
            if (minutes >= GILDED_SESSION_MINUTES) {
                st.long90Count++
                st.stamps[STAMP_UNBROKEN_90] = now
            }
            if (Prefs.streakCount(context) >= 7) {
                st.stamps[STAMP_SEVEN_DAYS] = now
            }

            val (kind, minRarity, label) = when {
                minutes >= GILDED_SESSION_MINUTES -> Triple("GILDED", ArchiveRarity.GILDED, "Gilded Dispatch earned")
                minutes >= BRASS_SESSION_MINUTES -> Triple("BRASS", ArchiveRarity.BRASS, "Brass Dispatch earned")
                else -> Triple("STANDARD", ArchiveRarity.INK, "Sealed Dispatch earned")
            }

            val dispatch = PendingDispatch(
                id = safeId,
                kind = kind,
                earnedAtMs = now,
                sessionMinutes = minutes,
                cleanSession = clean,
                minRarity = minRarity,
                fromFlow = fromFlow
            )
            st.dailyCount++
            st.dispatches.add(dispatch)
            while (st.dispatches.size > MAX_PENDING) {
                st.dispatches.removeAt(0)
            }
            st.lastEarnedAtMs = now
            st.lastEarnedLabel = label
            saveLocked(context, st)
            dispatch
        }
    }

    fun recordCleanDeflection(context: Context, pkg: String, holdUntilMs: Long): Boolean {
        if (pkg.isBlank() || holdUntilMs <= 0L) return false
        val holdToken = "$pkg|$holdUntilMs"
        return synchronized(lock) {
            val st = loadLocked(context)
            rollDailyCounters(st)
            if (!st.deflectionHoldKeys.add(holdToken)) return@synchronized false
            st.deflectionCount++
            val now = System.currentTimeMillis()
            var sealEarned = false
            if (st.deflectionCount >= DEFLECTIONS_FOR_SEAL && st.deflectionSealDate != st.deflectionDate) {
                st.deflectionSealDate = st.deflectionDate
                st.stamps[STAMP_IRON_WALL] = now
                st.lastEarnedAtMs = now
                st.lastEarnedLabel = "Iron Wall seal earned"
                sealEarned = true
            }
            saveLocked(context, st)
            sealEarned
        }
    }

    fun tearDispatch(context: Context, dispatchId: String? = null): TearResult? = synchronized(lock) {
        val st = loadLocked(context)
        if (st.dispatches.isEmpty()) return@synchronized null
        var droppedLegacy = false
        var dispatch: PendingDispatch? = null
        var spec: StampSpec? = null
        while (st.dispatches.isNotEmpty()) {
            val idx = if (dispatchId.isNullOrBlank()) 0 else st.dispatches.indexOfFirst { it.id == dispatchId }
            if (idx < 0) break
            val candidate = st.dispatches.removeAt(idx)
            val candidateSpec = StampSpecs.forDispatch(context, candidate)
            if (candidateSpec != null) {
                dispatch = candidate
                spec = candidateSpec
                break
            }
            droppedLegacy = true
            if (!dispatchId.isNullOrBlank()) break
        }
        if (dispatch == null || spec == null) {
            if (droppedLegacy) saveLocked(context, st)
            return@synchronized null
        }
        val now = System.currentTimeMillis()
        st.mountedStamps[dispatch.id] = now
        if (!st.stampedGrades.containsKey(dispatch.id)) {
            st.stampedGrades[dispatch.id] = spec.grade.coerceIn(1, 5)
        }
        while (st.mountedStamps.size > 4000) {
            val first = st.mountedStamps.keys.firstOrNull() ?: break
            st.mountedStamps.remove(first)
        }
        while (st.stampedGrades.size > 4000) {
            val first = st.stampedGrades.keys.firstOrNull() ?: break
            st.stampedGrades.remove(first)
        }
        saveLocked(context, st)
        val frozenGrade = st.stampedGrades[dispatch.id] ?: spec.grade
        val mappedRarity = when (frozenGrade) {
            5 -> ArchiveRarity.GILDED
            4 -> ArchiveRarity.BRASS
            2, 3 -> ArchiveRarity.SAGE
            else -> ArchiveRarity.INK
        }
        TearResult(
            dispatch = dispatch,
            itemId = dispatch.id,
            isHadith = false,
            rarity = mappedRarity,
            isNew = true,
            upgradedFrom = null,
            copies = 1,
            secretAlsoUnlockedId = null,
            spec = spec
        )
    }

    /** عدد الطوابع اللي اتركّبت. */
    fun mountedCount(context: Context): Int = synchronized(lock) {
        loadLocked(context).mountedStamps.size
    }

    /** عدد الطوابع اللي اتركّبت في الشهر الحالي. */
    fun mountedThisMonth(context: Context): Int = synchronized(lock) {
        val fmt = SimpleDateFormat("yyyy-MM", Locale.US)
        val prefix = fmt.format(Date())
        loadLocked(context).mountedStamps.values.count { fmt.format(Date(it)) == prefix }
    }

    /** Returns the frozen grade previously stored for [sessionId], or null if never earned/frozen. */
    fun storedStampGrade(context: Context, sessionId: String): Int? = synchronized(lock) {
        if (sessionId.isBlank()) return@synchronized null
        loadLocked(context).stampedGrades[sessionId]
    }

    /** Write-once grade freeze: stores [grade] only if [sessionId] has no grade yet, returns the frozen value. */
    fun saveStampGradeIfAbsent(context: Context, sessionId: String, grade: Int): Int = synchronized(lock) {
        val clamped = grade.coerceIn(1, 5)
        if (sessionId.isBlank()) return@synchronized clamped
        val st = loadLocked(context)
        val existing = st.stampedGrades[sessionId]
        if (existing != null) return@synchronized existing
        st.stampedGrades[sessionId] = clamped
        while (st.stampedGrades.size > 4000) {
            val first = st.stampedGrades.keys.firstOrNull() ?: break
            st.stampedGrades.remove(first)
        }
        saveLocked(context, st)
        clamped
    }

    /**
     * تثبيت درجة كل طابع اتركّب قبل 7.6.6، مرة واحدة.
     * بتحسب الدرجة بقواعد G1..G5 الحالية وتحفظها، وبعد كده مفيش إعادة حساب أبدًا.
     */
    fun backfillStampedGrades(context: Context) {
        val missing = synchronized(lock) {
            val st = loadLocked(context)
            st.mountedStamps.keys.filter { it !in st.stampedGrades }
        }
        if (missing.isEmpty()) return
        val sessions = try {
            HistoryStore.allSessions(context)
        } catch (_: Throwable) {
            return
        }
        val byId = HashMap<String, SessionEntry>(sessions.size)
        for (s in sessions) byId[s.id] = s
        for (id in missing) {
            if (storedStampGrade(context, id) != null) continue
            val s = byId[id] ?: continue
            if (s.minutes < MIN_SESSION_MINUTES) continue
            val d = PendingDispatch(
                id = id,
                kind = "STANDARD",
                earnedAtMs = s.timestamp,
                sessionMinutes = s.minutes,
                cleanSession = true,
                minRarity = ArchiveRarity.INK
            )
            val spec = try {
                StampSpecs.forDispatch(context, d)
            } catch (_: Throwable) {
                null
            } ?: continue
            saveStampGradeIfAbsent(context, id, spec.grade)
        }
    }

    /** Returns frozen monthly stamp tiers for a closed [monthKey], or null if not yet frozen. */
    fun closedMonthTiers(context: Context, monthKey: String): Map<String, Int>? = synchronized(lock) {
        val raw = loadLocked(context).closedMonthTiers[monthKey] ?: return@synchronized null
        val out = LinkedHashMap<String, Int>()
        for (pair in raw.split(',')) {
            val id = pair.substringBefore(':').trim()
            val tier = pair.substringAfter(':', "").trim().toIntOrNull()
            if (id.isNotEmpty() && tier != null && tier in 0..3) out[id] = tier
        }
        if (out.isEmpty()) null else out
    }

    /** Write-once freeze for past months (monthKey < current yyyy-MM). Returns the frozen map. */
    fun freezeClosedMonthTiersIfAbsent(context: Context, monthKey: String, computed: Map<String, Int>): Map<String, Int> = synchronized(lock) {
        val existing = closedMonthTiers(context, monthKey)
        if (existing != null) return@synchronized existing
        val nowMonth = SimpleDateFormat("yyyy-MM", Locale.US).format(Date())
        if (monthKey >= nowMonth) return@synchronized computed
        val st = loadLocked(context)
        st.closedMonthTiers[monthKey] = computed.entries.joinToString(",") { "${it.key}:${it.value.coerceIn(0, 3)}" }
        saveLocked(context, st)
        computed
    }

    /** سقف المحفوظات: ٤ طوابع كاملة في الشهر، مش أكتر. */
    fun keptForMonth(context: Context, monthKey: String): List<String> = synchronized(lock) {
        loadLocked(context).keptSpecimens[monthKey]?.toList() ?: emptyList()
    }

    fun isKept(context: Context, monthKey: String, sessionId: String): Boolean = synchronized(lock) {
        loadLocked(context).keptSpecimens[monthKey]?.contains(sessionId) == true
    }

    /**
     * بيحفظ أو بيشيل طابع من محفوظات الشهر.
     * بيرجع true لو الطابع محفوظ بعد العملية، وfalse لو اتشال أو اترفض بسبب السقف.
     */
    fun toggleKept(context: Context, monthKey: String, sessionId: String): Boolean = synchronized(lock) {
        if (sessionId.isBlank()) return@synchronized false
        val st = loadLocked(context)
        val list = st.keptSpecimens.getOrPut(monthKey) { ArrayList() }
        if (list.remove(sessionId)) {
            if (list.isEmpty()) st.keptSpecimens.remove(monthKey)
            saveLocked(context, st)
            return@synchronized false
        }
        if (list.size >= KEPT_SPECIMEN_CAP) return@synchronized false
        list.add(sessionId)
        saveLocked(context, st)
        true
    }

    fun getMonthLedger(context: Context, monthKey: String): MonthLedger {
        val cal = Calendar.getInstance()
        val fmt = SimpleDateFormat("yyyy-MM", Locale.US)
        val parsed = try { fmt.parse(monthKey) ?: Date() } catch (_: Throwable) { Date() }
        cal.time = parsed
        cal.set(Calendar.DAY_OF_MONTH, 1)
        val daysInMonth = cal.getActualMaximum(Calendar.DAY_OF_MONTH)
        val monthRoman = when (cal.get(Calendar.MONTH) + 1) {
            1 -> "I"; 2 -> "II"; 3 -> "III"; 4 -> "IV"; 5 -> "V"; 6 -> "VI"
            7 -> "VII"; 8 -> "VIII"; 9 -> "IX"; 10 -> "X"; 11 -> "XI"; else -> "XII"
        }
        val monthDates = (1..daysInMonth).map { String.format(Locale.US, "%s-%02d", monthKey, it) }.toSet()
        val sessions = HistoryStore.sessionsForDates(context, monthDates)
        val checkIns = HistoryStore.checkInsForDates(context, monthDates)
        val dayStats = HistoryStore.dayStatsForDates(context, monthDates)
        val goalMin = Prefs.dailyGoalMinutes(context).let { if (it <= 0) 120 else it }

        var maxDepth = 0
        var maxDepthDate = ""
        var dawnSessions = 0
        var latestDawnTime = ""
        var latestDawnDate = ""
        val timeFmt = SimpleDateFormat("HH:mm", Locale.US)

        val startCal = Calendar.getInstance()
        for (s in sessions) {
            if (!s.partial && s.minutes > maxDepth) {
                maxDepth = s.minutes
                maxDepthDate = s.date
            }
            val startMs = s.timestamp - s.minutes * 60_000L
            startCal.timeInMillis = startMs
            val hr = startCal.get(Calendar.HOUR_OF_DAY)
            if (hr in 4..6 && !s.partial && s.minutes >= 30) {
                dawnSessions++
                latestDawnTime = timeFmt.format(Date(startMs))
                latestDawnDate = s.date
            }
        }

        val goalDaysList = ArrayList<Int>()
        val passDaysList = ArrayList<Int>()
        for (d in 1..daysInMonth) {
            val dateStr = String.format(Locale.US, "%s-%02d", monthKey, d)
            val ds = dayStats[dateStr]
            val fMin = ds?.focusMinutes ?: 0
            val pMin = ds?.passMinutes ?: 0
            if (fMin >= goalMin) goalDaysList.add(d)
            if (pMin > 0) passDaysList.add(d)
        }

        val totalFocusMin = dayStats.values.sumOf { it.focusMinutes }
        val totalPasses = dayStats.values.sumOf { it.passes }
        val cleanGoalDays = goalDaysList.filter { !passDaysList.contains(it) }.size

        return MonthLedger(
            monthKey = monthKey,
            label = SimpleDateFormat("MMM yyyy", Locale.US).format(parsed).uppercase(Locale.US),
            roman = "${cal.get(Calendar.YEAR)} \u00B7 $monthRoman",
            daysInMonth = daysInMonth,
            totalMinutes = totalFocusMin,
            totalHours = Ui.formatDuration(totalFocusMin),
            passesTotal = totalPasses,
            depthMinutes = maxDepth,
            depthDate = maxDepthDate,
            goalDays = goalDaysList,
            passDays = passDaysList,
            cleanGoalDaysCount = cleanGoalDays,
            passDaysCount = passDaysList.size,
            streakPeak = monthStreakPeak(context, monthKey, daysInMonth),
            dawnCount = dawnSessions,
            dawnTime = latestDawnTime,
            dawnDate = latestDawnDate,
            reboundCount = reboundRecoveries(context, monthKey, daysInMonth, dayStats, goalMin),
            reboundDate = reboundLastDate(context, monthKey, daysInMonth, dayStats, goalMin)
        )
    }

    /**
     * أطول سلسلة كانت شغالة خلال الشهر ده.
     * اليوم نشط لو تركيزه ٣٠ دقيقة أو أكتر، والسلسلة بتزيد يوم ورا يوم،
     * ومسموح بيوم فايت واحد في الأسبوع زي Prefs.streakCount بالظبط،
     * عشان الرقم اللي في الطابع ما يطلعش أقل من الرقم اللي على الشاشة.
     * بنقرا ١٢٠ يوم قبله عشان السلسلة اللي بدأت قبل الشهر تتحسب بطولها الحقيقي،
     * والقمة بتتاخد من الأيام اللي جوّه الشهر بس، فالطابع القديم ما بيتغيرش بعد كده.
     */
    private fun monthStreakPeak(context: Context, monthKey: String, daysInMonth: Int): Int {
        val fmt = SimpleDateFormat("yyyy-MM-dd", Locale.US)
        val start = try { fmt.parse("$monthKey-01") } catch (_: Throwable) { null } ?: return 0
        val window = LinkedHashSet<String>()
        val cal = Calendar.getInstance().apply {
            time = start
            add(Calendar.DAY_OF_MONTH, -120)
        }
        val total = 120 + daysInMonth
        for (i in 0 until total) {
            window.add(fmt.format(cal.time))
            cal.add(Calendar.DAY_OF_MONTH, 1)
        }
        val stats = try { HistoryStore.dayStatsForDates(context, window) } catch (_: Throwable) { emptyMap() }
        val active = stats.values
            .filter { it.focusMinutes >= Prefs.STREAK_MIN_MINUTES }
            .map { it.date }
            .sorted()
        if (active.isEmpty()) return 0
        val prefix = "$monthKey-"
        var best = 0
        var run = 0
        var prevMs: Long? = null
        val graceWeeks = HashSet<String>()
        for (dateStr in active) {
            val parsed = try { fmt.parse(dateStr) } catch (_: Throwable) { null } ?: continue
            val c = Calendar.getInstance().apply {
                time = parsed
                set(Calendar.HOUR_OF_DAY, 12)
                set(Calendar.MINUTE, 0)
                set(Calendar.SECOND, 0)
                set(Calendar.MILLISECOND, 0)
            }
            val curMs = c.timeInMillis
            val prev = prevMs
            run = if (prev == null) {
                1
            } else {
                val diffDays = Math.round((curMs - prev) / 86_400_000.0).toInt()
                when {
                    diffDays == 1 -> run + 1
                    diffDays == 2 -> if (graceWeeks.add(weekKeyFor(curMs))) run + 1 else 1
                    else -> 1
                }
            }
            if (dateStr.startsWith(prefix) && run > best) best = run
            prevMs = curMs
        }
        return best
    }

    /** نفس مفتاح الأسبوع اللي Prefs بيستخدمه في درع الراحة: يبدأ الاتنين، وأول أسبوع لازم ٤ أيام. */
    private fun weekKeyFor(ms: Long): String {
        val cal = Calendar.getInstance().apply {
            timeInMillis = ms
            firstDayOfWeek = Calendar.MONDAY
            minimalDaysInFirstWeek = 4
        }
        return "${cal.weekYear}-W${cal.get(Calendar.WEEK_OF_YEAR)}"
    }

    /** الأيام اللي رجعت فيها للهدف بعد يوم فايت، أو اللي اتستهلك فيها درع الراحة. */
    private fun reboundRecoveries(
        context: Context,
        monthKey: String,
        daysInMonth: Int,
        dayStats: Map<String, DayStats>,
        goalMin: Int
    ): Int = reboundDates(context, monthKey, daysInMonth, dayStats, goalMin).size

    private fun reboundLastDate(
        context: Context,
        monthKey: String,
        daysInMonth: Int,
        dayStats: Map<String, DayStats>,
        goalMin: Int
    ): String = reboundDates(context, monthKey, daysInMonth, dayStats, goalMin).lastOrNull() ?: ""

    private fun reboundDates(
        context: Context,
        monthKey: String,
        daysInMonth: Int,
        dayStats: Map<String, DayStats>,
        goalMin: Int
    ): List<String> {
        val fmt = SimpleDateFormat("yyyy-MM-dd", Locale.US)
        val shieldDates = Prefs.restShieldUsedDates(context)
        val out = ArrayList<String>()
        for (d in 1..daysInMonth) {
            val dateStr = String.format(Locale.US, "%s-%02d", monthKey, d)
            val met = (dayStats[dateStr]?.focusMinutes ?: 0) >= goalMin
            if (!met) continue
            val cal = try { fmt.parse(dateStr) } catch (_: Throwable) { null } ?: continue
            val prevCal = Calendar.getInstance().apply { time = cal; add(Calendar.DAY_OF_MONTH, -1) }
            val prevKey = fmt.format(prevCal.time)
            val prevFocus = dayStats[prevKey]?.focusMinutes
                ?: try { HistoryStore.dayStatsForDate(context, prevKey).focusMinutes } catch (_: Throwable) { 0 }
            if (prevFocus < goalMin) out.add(dateStr)
        }
        return out
    }

    fun computeMonthlyStamps(m: MonthLedger): List<MonthlyStamp> {
        val depthTier = when {
            m.depthMinutes >= 90 -> ArchiveRarity.GILDED
            m.depthMinutes >= 60 -> ArchiveRarity.SAGE
            m.depthMinutes >= 30 -> ArchiveRarity.INK
            else -> null
        }
        val goalTier = when {
            m.goalDays.size >= 18 -> ArchiveRarity.GILDED
            m.goalDays.size >= 7 -> ArchiveRarity.SAGE
            m.goalDays.isNotEmpty() -> ArchiveRarity.INK
            else -> null
        }
        val cadTier = when {
            m.streakPeak >= 21 -> ArchiveRarity.GILDED
            m.streakPeak >= 10 -> ArchiveRarity.SAGE
            m.streakPeak >= 3 -> ArchiveRarity.INK
            else -> null
        }
        val resTier = when {
            m.cleanGoalDaysCount >= 15 -> ArchiveRarity.GILDED
            m.cleanGoalDaysCount >= 5 -> ArchiveRarity.SAGE
            m.cleanGoalDaysCount >= 1 -> ArchiveRarity.INK
            else -> null
        }
        val dawnTier = when {
            m.dawnCount >= 12 -> ArchiveRarity.GILDED
            m.dawnCount >= 5 -> ArchiveRarity.SAGE
            m.dawnCount >= 1 -> ArchiveRarity.INK
            else -> null
        }
        val rebTier = when {
            m.reboundCount >= 4 -> ArchiveRarity.GILDED
            m.reboundCount >= 2 -> ArchiveRarity.SAGE
            m.reboundCount >= 1 -> ArchiveRarity.INK
            else -> null
        }

        return listOf(
            MonthlyStamp("depth", "Depth", depthTier, if (m.depthMinutes > 0) "${m.depthMinutes}m" else "30m", m.depthDate, "30m session", "${m.depthMinutes / 15} dial arcs"),
            MonthlyStamp("goal", "Goal", goalTier, "${m.goalDays.size}/${m.daysInMonth}", "", "1d Goal", "${m.goalDays.size} goal days"),
            MonthlyStamp("cadence", "Cadence", cadTier, "${m.streakPeak}d", "", "3d Streak", "${m.streakPeak} streak ticks"),
            MonthlyStamp("restraint", "Restraint", resTier, "${m.cleanGoalDaysCount}d\u00B70P", "", "1d \u00B7 0P", "${m.cleanGoalDaysCount} zero-pass days"),
            MonthlyStamp("dawn", "Dawn", dawnTier, m.dawnTime.ifBlank { "<07:00" }, m.dawnDate, "<07:00", "${m.dawnCount} early sessions"),
            MonthlyStamp("rebound", "Rebound", rebTier, if (m.reboundCount > 0) "+${m.reboundCount}" else "Recover", m.reboundDate, "Recover", "${m.reboundCount} recoveries")
        )
    }

    fun getWeeklyRelief(context: Context, offsetWeeks: Int = 0): WeeklyRelief {
        val cal = Calendar.getInstance().apply {
            firstDayOfWeek = Calendar.MONDAY
            set(Calendar.DAY_OF_WEEK, Calendar.MONDAY)
            add(Calendar.WEEK_OF_YEAR, -offsetWeeks)
        }
        val inFmt = SimpleDateFormat("yyyy-MM-dd", Locale.US)
        val outFmt = SimpleDateFormat("MMM d", Locale.US)
        val weekDates = (0..6).map {
            val d = inFmt.format(cal.time)
            cal.add(Calendar.DAY_OF_YEAR, 1)
            d
        }
        cal.add(Calendar.DAY_OF_YEAR, -7)
        val startDate = inFmt.parse(weekDates.first()) ?: Date()
        val endDate = inFmt.parse(weekDates.last()) ?: Date()
        val rangeStr = "${outFmt.format(startDate)} \u2013 ${outFmt.format(endDate)}"
        val weekId = "W${cal.get(Calendar.WEEK_OF_YEAR)}"

        val sessions = HistoryStore.sessionsForDates(context, weekDates.toSet())
        val checkIns = HistoryStore.checkInsForDates(context, weekDates.toSet())
        val dayStats = HistoryStore.dayStatsForDates(context, weekDates.toSet())

        val focusByHour = IntArray(24)
        val driftByHour = IntArray(24)

        for (s in sessions) {
            var rem = s.minutes
            var cursor = s.timestamp - s.minutes * 60_000L
            while (rem > 0) {
                cal.timeInMillis = cursor
                val hr = cal.get(Calendar.HOUR_OF_DAY)
                val hrEnd = cursor - (cursor % 3_600_000L) + 3_600_000L
                val slice = minOf(rem, ((hrEnd - cursor) / 60_000L).toInt().coerceAtLeast(1))
                focusByHour[hr] += slice
                rem -= slice
                cursor += slice * 60_000L
            }
        }
        for (c in checkIns) {
            if (c.decision == "YES" || c.decision == "BLOCK") {
                cal.timeInMillis = c.timestamp
                driftByHour[cal.get(Calendar.HOUR_OF_DAY)]++
            }
        }

        val totalFMin = dayStats.values.sumOf { it.focusMinutes }
        val totalP = dayStats.values.sumOf { it.passes }
        val goalMin = Prefs.dailyGoalMinutes(context).let { if (it <= 0) 120 else it }
        // أسبوع كامل: الأيام السبعة موجودة، وكل واحد فيهم وصل الهدف ومن غير أي pass.
        val allClean = weekDates.all { d ->
            val ds = dayStats[d]
            ds != null && ds.focusMinutes >= goalMin && ds.passes == 0
        }

        return WeeklyRelief(
            weekId = weekId,
            dateRange = rangeStr,
            focusTotalDuration = Ui.formatDuration(totalFMin),
            passesTotal = totalP,
            allGoalClean = allClean,
            focusByHour = focusByHour,
            driftByHour = driftByHour
        )
    }

    fun drawStamp(canvas: android.graphics.Canvas, stamp: MonthlyStamp, month: MonthLedger, w: Float, h: Float) {
        MonthlyStampView.drawStamp(canvas, stamp, month, w, h)
    }

    fun drawRelief(canvas: android.graphics.Canvas, relief: WeeklyRelief, w: Float, h: Float) {
        ReliefAtlasView.drawRelief(canvas, relief, w, h)
    }

    fun exportToJson(context: Context): JSONObject = synchronized(lock) {
        encode(loadLocked(context))
    }

    fun restoreFromJson(context: Context, obj: JSONObject?) {
        if (obj == null) return
        synchronized(lock) {
            val restored = decode(obj)
            cached = restored
            saveLocked(context, restored)
        }
    }

    private fun encode(st: State): JSONObject = JSONObject().apply {
        put("pityBrass", st.pityBrass)
        put("pityGold", st.pityGold)
        put("dailyDate", st.dailyDate)
        put("dailyCount", st.dailyCount)
        put("deflectionDate", st.deflectionDate)
        put("deflectionCount", st.deflectionCount)
        put("deflectionSealDate", st.deflectionSealDate)
        put("long90Count", st.long90Count)
        put("paperStyle", st.paperStyle)
        put("lastEarnedAtMs", st.lastEarnedAtMs)
        put("lastEarnedLabel", st.lastEarnedLabel)
        put("legacySkyMigrated", st.legacySkyMigrated)
        put("welcomeGranted", st.welcomeGranted)

        val ccArr = JSONArray()
        for (d in st.contractClaimedDates.toList().takeLast(60)) ccArr.put(d)
        put("contractDates", ccArr)

        val sdArr = JSONArray()
        for (d in st.sealedDates.toList().takeLast(120)) sdArr.put(d)
        put("sealedDates", sdArr)


        val dArr = JSONArray()
        for (d in st.dispatches) {
            dArr.put(JSONObject().apply {
                put("id", d.id)
                put("kind", d.kind)
                put("at", d.earnedAtMs)
                put("min", d.sessionMinutes)
                put("clean", d.cleanSession)
                put("rar", d.minRarity.key)
                put("flow", d.fromFlow)
            })
        }
        put("dispatches", dArr)

        val mtObj = JSONObject()
        for ((k, v) in st.mountedStamps) mtObj.put(k, v)
        put("mounted", mtObj)

        val kpObj = JSONObject()
        for ((k, v) in st.keptSpecimens) {
            val arr = JSONArray()
            for (id in v) arr.put(id)
            kpObj.put(k, arr)
        }
        put("kept", kpObj)

        val sgObj = JSONObject()
        for ((k, v) in st.stampedGrades) sgObj.put(k, v)
        put("stampedGrades", sgObj)

        val cmObj = JSONObject()
        for ((k, v) in st.closedMonthTiers) cmObj.put(k, v)
        put("closedMonthTiers", cmObj)

        val awArr = JSONArray()
        for (id in st.awardedSessionIds.toList().takeLast(500)) awArr.put(id)
        put("awarded", awArr)

        val defArr = JSONArray()
        for (k in st.deflectionHoldKeys) defArr.put(k)
        put("defKeys", defArr)

        val uArr = JSONArray()
        for (u in st.unlocked.values) {
            uArr.put(JSONObject().apply {
                put("id", u.itemId)
                put("rar", u.rarity.key)
                put("c", u.copies)
                put("at", u.unlockedAtMs)
                put("m", u.sessionMinutes)
            })
        }
        put("unlocked", uArr)

        val stObj = JSONObject()
        for ((k, v) in st.stamps) stObj.put(k, v)
        put("stamps", stObj)

        val drArr = JSONArray()
        for (dr in st.drafts) {
            drArr.put(JSONObject().apply {
                put("id", dr.id)
                put("ts", dr.timestamp)
                put("em", dr.elapsedMinutes)
                put("pm", dr.plannedMinutes)
                put("t", dr.task)
            })
        }
        put("drafts", drArr)
    }

    private fun decode(obj: JSONObject): State {
        val st = State(
            pityBrass = obj.optInt("pityBrass", 0).coerceAtLeast(0),
            pityGold = obj.optInt("pityGold", 0).coerceAtLeast(0),
            dailyDate = obj.optString("dailyDate", ""),
            dailyCount = obj.optInt("dailyCount", 0).coerceAtLeast(0),
            deflectionDate = obj.optString("deflectionDate", ""),
            deflectionCount = obj.optInt("deflectionCount", 0).coerceAtLeast(0),
            deflectionSealDate = obj.optString("deflectionSealDate", ""),
            long90Count = obj.optInt("long90Count", 0).coerceAtLeast(0),
            paperStyle = obj.optString("paperStyle", "standard"),
            lastEarnedAtMs = obj.optLong("lastEarnedAtMs", 0L),
            lastEarnedLabel = obj.optString("lastEarnedLabel", ""),
            legacySkyMigrated = obj.optBoolean("legacySkyMigrated", false),
            welcomeGranted = obj.optBoolean("welcomeGranted", (obj.optJSONArray("unlocked")?.length() ?: 0) > 0)
        )
        obj.optJSONArray("contractDates")?.let { arr ->
            for (i in 0 until arr.length()) {
                val d = arr.optString(i, "")
                if (d.isNotBlank()) st.contractClaimedDates.add(d)
            }
        }
        obj.optJSONArray("sealedDates")?.let { arr ->
            for (i in 0 until arr.length()) {
                val d = arr.optString(i, "")
                if (d.isNotBlank()) st.sealedDates.add(d)
            }
        }
        obj.optJSONArray("dispatches")?.let { arr ->
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val id = o.optString("id", "")
                if (id.isBlank()) continue
                st.dispatches.add(
                    PendingDispatch(
                        id = id,
                        kind = o.optString("kind", "STANDARD"),
                        earnedAtMs = o.optLong("at", 0L),
                        sessionMinutes = o.optInt("min", 25),
                        cleanSession = o.optBoolean("clean", true),
                        minRarity = ArchiveRarity.fromKey(o.optString("rar", "INK")),
                        fromFlow = o.optBoolean("flow", false)
                    )
                )
            }
        }
        obj.optJSONObject("mounted")?.let { o ->
            for (k in o.keys()) {
                val v = o.optLong(k, 0L)
                if (v > 0L) st.mountedStamps[k] = v
            }
        }
        obj.optJSONObject("kept")?.let { o ->
            for (k in o.keys()) {
                val arr = o.optJSONArray(k) ?: continue
                val list = ArrayList<String>()
                for (i in 0 until arr.length()) {
                    val id = arr.optString(i, "")
                    if (id.isNotBlank() && !list.contains(id)) list.add(id)
                }
                if (list.isNotEmpty()) st.keptSpecimens[k] = list
            }
        }
        obj.optJSONObject("stampedGrades")?.let { o ->
            for (k in o.keys()) {
                val v = o.optInt(k, 0)
                if (v in 1..5) st.stampedGrades[k] = v
            }
        }
        obj.optJSONObject("closedMonthTiers")?.let { o ->
            for (k in o.keys()) {
                val v = o.optString(k, "")
                if (v.isNotBlank()) st.closedMonthTiers[k] = v
            }
        }
        obj.optJSONArray("awarded")?.let { arr ->
            for (i in 0 until arr.length()) {
                val id = arr.optString(i, "")
                if (id.isNotBlank()) st.awardedSessionIds.add(id)
            }
        }
        obj.optJSONArray("defKeys")?.let { arr ->
            for (i in 0 until arr.length()) {
                val k = arr.optString(i, "")
                if (k.isNotBlank()) st.deflectionHoldKeys.add(k)
            }
        }
        obj.optJSONArray("unlocked")?.let { arr ->
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val id = o.optString("id", "")
                if (id.isBlank()) continue
                st.unlocked[id] = ArchiveUnlock(
                    itemId = id,
                    rarity = ArchiveRarity.fromKey(o.optString("rar", "INK")),
                    copies = o.optInt("c", 1).coerceAtLeast(0),
                    unlockedAtMs = o.optLong("at", 0L),
                    sessionMinutes = o.optInt("m", 0).coerceAtLeast(0)
                )
            }
        }
        obj.optJSONObject("stamps")?.let { sObj ->
            for (k in sObj.keys()) {
                val v = sObj.optLong(k, 0L)
                if (v > 0L) st.stamps[k] = v
            }
        }
        obj.optJSONArray("drafts")?.let { arr ->
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val id = o.optString("id", "")
                if (id.isBlank()) continue
                st.drafts.add(
                    DraftSketch(
                        id = id,
                        timestamp = o.optLong("ts", 0L),
                        elapsedMinutes = o.optInt("em", 1).coerceAtLeast(1),
                        plannedMinutes = o.optInt("pm", 1).coerceAtLeast(1),
                        task = o.optString("t", "")
                    )
                )
            }
        }
        return st
    }
}
