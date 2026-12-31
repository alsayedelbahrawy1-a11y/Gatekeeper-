package com.alsayed.gatekeeper

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import kotlin.random.Random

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
    SOVEREIGN("Sovereign", "Rare sustained mastery", "Unlocks Obsidian Gold & Secret mastery path")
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
    val secretAlsoUnlockedId: String? = null
)

object ArchiveStore {
    const val MIN_SESSION_MINUTES = 20
    const val BRASS_SESSION_MINUTES = 45
    const val GILDED_SESSION_MINUTES = 90
    const val MAX_DISPATCHES_PER_DAY = 3
    const val DEFLECTIONS_FOR_SEAL = 5
    private const val PITY_BRASS_THRESHOLD = 5
    private const val PITY_GILDED_THRESHOLD = 15
    private const val DUPES_TO_UPGRADE = 2
    private const val MAX_DRAFTS = 60
    private const val MAX_PENDING = 24
    private const val FILE_NAME = "awareness_archive.json"

    private const val STAMP_FIRST_LIGHT = "first_light"
    private const val STAMP_UNBROKEN_90 = "unbroken_90"
    private const val STAMP_ZERO_DRIFT = "zero_drift"
    private const val STAMP_IRON_WALL = "iron_wall"
    private const val STAMP_ARCHIVIST = "archivist_cel"
    private const val STAMP_SOVEREIGN_WEEK = "sovereign_week"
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
        val sealedDates: MutableSet<String> = HashSet()
    )

    private val lock = Any()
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
        maybeMigrateLegacySkyLocked(context, state)
        maybeGrantWelcomeDispatchLocked(context, state)
        cached = state
        return state
    }

    private fun maybeGrantWelcomeDispatchLocked(context: Context, state: State) {
        if (state.welcomeGranted) return
        state.welcomeGranted = true
        if (state.unlocked.isEmpty() && state.dispatches.isEmpty()) {
            val id = "welcome_archive_01"
            if (state.awardedSessionIds.add(id)) {
                state.dispatches.add(
                    PendingDispatch(
                        id = id,
                        kind = "WELCOME",
                        earnedAtMs = System.currentTimeMillis(),
                        sessionMinutes = 25,
                        cleanSession = true,
                        minRarity = ArchiveRarity.SAGE
                    )
                )
                state.lastEarnedAtMs = System.currentTimeMillis()
                state.lastEarnedLabel = "Welcome Dispatch ready"
            }
        }
        saveLocked(context, state)
    }

    private fun maybeMigrateLegacySkyLocked(context: Context, state: State) {
        if (state.legacySkyMigrated) return
        state.legacySkyMigrated = true
        val legacyDust = try {
            context.applicationContext
                .getSharedPreferences(Prefs.FILE, Context.MODE_PRIVATE)
                .getInt("sky_stardust", 0)
        } catch (_: Throwable) {
            0
        }
        if (legacyDust >= 25) {
            val id = "legacy_sky_welcome"
            if (state.awardedSessionIds.add(id)) {
                state.dispatches.add(
                    PendingDispatch(
                        id = id,
                        kind = "LEGACY",
                        earnedAtMs = System.currentTimeMillis(),
                        sessionMinutes = legacyDust.coerceAtMost(90),
                        cleanSession = true,
                        minRarity = ArchiveRarity.BRASS
                    )
                )
            }
        }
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
        "${st.unlocked.size}|${st.dispatches.size}|${st.stamps.size}|${st.deflectionCount}|${st.dailyCount}|${st.paperStyle}|${st.drafts.size}|${today in st.contractClaimedDates}|${today in st.sealedDates}"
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
        return synchronized(lock) {
            val st = loadLocked(context)
            if (!st.contractClaimedDates.add(contract.date)) return@synchronized null
            val id = "contract_${contract.date}"
            val dispatch = PendingDispatch(
                id = id,
                kind = "CONTRACT",
                earnedAtMs = System.currentTimeMillis(),
                sessionMinutes = contract.target,
                cleanSession = true,
                minRarity = ArchiveRarity.GILDED
            )
            st.dispatches.add(dispatch)
            st.lastEarnedAtMs = System.currentTimeMillis()
            st.lastEarnedLabel = "Contract 2x Gilded Dispatch"
            saveLocked(context, st)
            dispatch
        }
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

    fun recentUnlockedPlateIds(context: Context, limit: Int = 3): List<String> = synchronized(lock) {
        loadLocked(context).unlocked.values
            .filter { !ArchiveCatalog.isHadithItemId(it.itemId) }
            .sortedByDescending { it.unlockedAtMs }
            .take(limit)
            .map { it.itemId }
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
        val celDone = ArchiveCatalog.itemsInSeries(context, "celestial")
            .filter { it.rarityPool != ArchiveRarity.SECRET }
            .count { unlockedMap(context).containsKey(it.id) }
        val hadithDone = unlockedMap(context).keys.count { ArchiveCatalog.isHadithItemId(it) }
        val out = LinkedHashSet<String>()
        out.add("standard")
        if (celDone >= 12 || rank.ordinal >= TrustRank.TRUSTED.ordinal) out.add("indigo")
        if (hadithDone >= 15 || totalCards >= 18) out.add("parchment")
        if (rank == TrustRank.SOVEREIGN || totalCards >= 30) out.add("obsidian_gold")
        return out
    }

    fun trustRank(context: Context): TrustRank {
        val (done, _, drifted) = HistoryStore.followThrough30d(context)
        val total = done + drifted
        val ratio = if (total > 0) done.toFloat() / total.toFloat() else 0f
        return when {
            done >= 25 && ratio >= 0.85f -> TrustRank.SOVEREIGN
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
            PassportStamp(STAMP_ZERO_DRIFT, "3/3", "Zero Drift", "3/3 DONE stamps in one day", false, ts(STAMP_ZERO_DRIFT)),
            PassportStamp(STAMP_IRON_WALL, "V", "Iron Wall", "5 clean deflections in one day", false, ts(STAMP_IRON_WALL)),
            PassportStamp(STAMP_SOVEREIGN_WEEK, "VII", "Sovereign Week", "Reach a 7-day focus streak", false, ts(STAMP_SOVEREIGN_WEEK)),
            PassportStamp(STAMP_ARCHIVIST, "XII", "Archivist", "Collect all 12 Celestial plates", false, ts(STAMP_ARCHIVIST)),
            PassportStamp(STAMP_QUIET_MIDNIGHT, "?", "????", "Hidden seal · keep focusing late", true, ts(STAMP_QUIET_MIDNIGHT))
        )
    }

    private fun grantStampLocked(state: State, stampId: String, now: Long) {
        if (!state.stamps.containsKey(stampId)) {
            state.stamps[stampId] = now
        }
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
            if (hour in 4..6) grantStampLocked(st, STAMP_FIRST_LIGHT, now)
            if (hour >= 23 || hour < 3) grantStampLocked(st, STAMP_QUIET_MIDNIGHT, now)
            if (minutes >= GILDED_SESSION_MINUTES) {
                st.long90Count++
                grantStampLocked(st, STAMP_UNBROKEN_90, now)
            }
            if (Prefs.streakCount(context) >= 7) {
                grantStampLocked(st, STAMP_SOVEREIGN_WEEK, now)
            }
            try {
                val todayCheckIns = HistoryStore.checkInsForDate(context, todayKey())
                    .filter { it.decision == "YES" && !it.emergency && it.outcome.isNotBlank() }
                if (todayCheckIns.size >= 3 && todayCheckIns.all { it.outcome == HistoryStore.OUTCOME_DONE }) {
                    grantStampLocked(st, STAMP_ZERO_DRIFT, now)
                }
            } catch (_: Throwable) {
            }

            if (st.dailyCount >= MAX_DISPATCHES_PER_DAY) {
                saveLocked(context, st)
                return@synchronized null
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
            unlockSecretIfEligibleLocked(context, st, now)
            saveLocked(context, st)
            dispatch
        }
    }

    /** Records a clean deflection once per hold window on BlockActivity. Returns true if 5/5 Brass Seal unlocked. */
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
            if (st.deflectionCount >= DEFLECTIONS_FOR_SEAL && st.deflectionSealDate != stateToday(st)) {
                st.deflectionSealDate = stateToday(st)
                grantStampLocked(st, STAMP_IRON_WALL, now)
                val bountyId = "bounty_${st.deflectionSealDate}"
                if (st.awardedSessionIds.add(bountyId)) {
                    st.dispatches.add(
                        PendingDispatch(
                            id = bountyId,
                            kind = "BOUNTY",
                            earnedAtMs = now,
                            sessionMinutes = 0,
                            cleanSession = true,
                            minRarity = ArchiveRarity.BRASS
                        )
                    )
                    st.lastEarnedAtMs = now
                    st.lastEarnedLabel = "Brass Shield Seal earned"
                    sealEarned = true
                }
            }
            saveLocked(context, st)
            sealEarned
        }
    }

    private fun stateToday(st: State): String = st.deflectionDate.ifBlank { todayKey() }

    private fun unlockSecretIfEligibleLocked(context: Context, st: State, now: Long): String? {
        val active = ArchiveCatalog.activeSeries(context) ?: return null
        val secretId = active.secretItemId
        if (secretId.isBlank() || st.unlocked.containsKey(secretId)) return null
        val regulars = ArchiveCatalog.itemsInSeries(context, active.id)
            .filter { it.rarityPool != ArchiveRarity.SECRET }
        val completedAll = regulars.isNotEmpty() && regulars.all { st.unlocked.containsKey(it.id) }
        val mastery90 = st.long90Count >= 10
        val sovereign = trustRank(context) == TrustRank.SOVEREIGN
        if (completedAll) grantStampLocked(st, STAMP_ARCHIVIST, now)
        if (completedAll || mastery90 || sovereign) {
            st.unlocked[secretId] = ArchiveUnlock(secretId, ArchiveRarity.SECRET, 1, now, 90)
            return secretId
        }
        return null
    }

    fun unlockSecretIfEligible(context: Context): String? = synchronized(lock) {
        val st = loadLocked(context)
        val granted = unlockSecretIfEligibleLocked(context, st, System.currentTimeMillis())
        if (granted != null) saveLocked(context, st)
        granted
    }

    private fun rollRarity(st: State, dispatch: PendingDispatch): ArchiveRarity {
        val rolled = when {
            st.pityGold >= PITY_GILDED_THRESHOLD - 1 -> ArchiveRarity.GILDED
            dispatch.minRarity == ArchiveRarity.GILDED -> {
                if (Random.nextFloat() < (if (dispatch.cleanSession) 0.55f else 0.42f)) ArchiveRarity.GILDED else ArchiveRarity.BRASS
            }
            st.pityBrass >= PITY_BRASS_THRESHOLD - 1 -> ArchiveRarity.BRASS
            dispatch.minRarity == ArchiveRarity.BRASS -> {
                val p = Random.nextFloat()
                when {
                    p < (if (dispatch.cleanSession) 0.14f else 0.08f) -> ArchiveRarity.GILDED
                    p < 0.56f -> ArchiveRarity.BRASS
                    else -> ArchiveRarity.SAGE
                }
            }
            else -> {
                val p = Random.nextFloat()
                when {
                    p < (if (dispatch.cleanSession) 0.06f else 0.03f) -> ArchiveRarity.BRASS
                    p < 0.40f -> ArchiveRarity.SAGE
                    else -> ArchiveRarity.INK
                }
            }
        }
        when (rolled) {
            ArchiveRarity.GILDED, ArchiveRarity.SECRET -> {
                st.pityGold = 0
                st.pityBrass = 0
            }
            ArchiveRarity.BRASS -> {
                st.pityBrass = 0
                st.pityGold++
            }
            else -> {
                st.pityBrass++
                st.pityGold++
            }
        }
        return rolled
    }

    fun tearDispatch(context: Context, dispatchId: String? = null): TearResult? = synchronized(lock) {
        val st = loadLocked(context)
        if (st.dispatches.isEmpty()) return@synchronized null
        val idx = if (dispatchId.isNullOrBlank()) 0 else st.dispatches.indexOfFirst { it.id == dispatchId }
        if (idx < 0) return@synchronized null
        val dispatch = st.dispatches.removeAt(idx)
        val rolledRarity = rollRarity(st, dispatch)

        val activeSeries = ArchiveCatalog.activeSeries(context)
        val regularPlates = if (activeSeries != null) {
            ArchiveCatalog.itemsInSeries(context, activeSeries.id).filter { it.rarityPool != ArchiveRarity.SECRET }
        } else {
            emptyList()
        }
        val hadiths = Hadith.entries(context)
        val pickHadith = regularPlates.isEmpty() || (hadiths.isNotEmpty() && Random.nextFloat() < 0.35f)

        val chosenId: String
        val isHadith: Boolean
        if (pickHadith && hadiths.isNotEmpty()) {
            val missing = hadiths.filter { !st.unlocked.containsKey(ArchiveCatalog.hadithItemId(it.id)) }
            val chosen = if (missing.isNotEmpty()) missing[Random.nextInt(missing.size)] else hadiths[Random.nextInt(hadiths.size)]
            chosenId = ArchiveCatalog.hadithItemId(chosen.id)
            isHadith = true
        } else {
            val matching = regularPlates.filter { it.rarityPool.rank <= rolledRarity.rank }
            val pool = if (matching.isNotEmpty()) matching else regularPlates
            val missing = pool.filter { !st.unlocked.containsKey(it.id) }
            val chosen = when {
                missing.isNotEmpty() && Random.nextFloat() < 0.78f -> missing[Random.nextInt(missing.size)]
                pool.isNotEmpty() -> pool[Random.nextInt(pool.size)]
                else -> return@synchronized null
            }
            chosenId = chosen.id
            isHadith = false
        }

        val now = System.currentTimeMillis()
        val prev = st.unlocked[chosenId]
        val finalResult = if (prev == null) {
            st.unlocked[chosenId] = ArchiveUnlock(chosenId, rolledRarity, 1, now, dispatch.sessionMinutes)
            TearResult(dispatch, chosenId, isHadith, rolledRarity, true, null, 1)
        } else {
            var nextRarity = if (rolledRarity.rank > prev.rarity.rank) rolledRarity else prev.rarity
            var nextCopies = prev.copies + 1
            var upgradedFrom: ArchiveRarity? = null
            if (nextCopies >= DUPES_TO_UPGRADE) {
                val up = nextRarity.nextUpgrade()
                if (up != null) {
                    upgradedFrom = nextRarity
                    nextRarity = up
                    nextCopies = 0
                }
            }
            st.unlocked[chosenId] = prev.copy(rarity = nextRarity, copies = nextCopies)
            TearResult(dispatch, chosenId, isHadith, nextRarity, false, upgradedFrom, nextCopies)
        }

        val secretId = unlockSecretIfEligibleLocked(context, st, now)
        saveLocked(context, st)
        finalResult.copy(secretAlsoUnlockedId = secretId)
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
