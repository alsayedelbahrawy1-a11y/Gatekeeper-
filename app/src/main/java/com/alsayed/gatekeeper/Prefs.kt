package com.alsayed.gatekeeper

import android.content.Context
import android.content.SharedPreferences
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

/**
 * كل حالة التطبيق في SharedPreferences واحدة اسمها gatekeeper_prefs
 * (الخدمة بتسجّل listener على نفس الاسم، فمتغيّرش الاسم):
 * مفتاح Gemini، التطبيقات المقيدة، نافذة الفتح المؤقتة، جلسة التركيز،
 * حالة الإعداد الأول، وأرقام اليوم (وقت محمي / محاولات / نافذة مفتوحة / سلسلة أيام).
 */
object Prefs {

    const val FILE = "gatekeeper_prefs"

    private const val KEY_API = "gemini_api_key"
    private const val KEY_BLOCKED = "blocked_packages"
    private const val KEY_EXPIRY_PREFIX = "expiry_"

    /** امتى النافذة اتفتحت، والدقايق اللي اتفتحت بيها — للنافذة نفسها وللشريط اللي بيعدّي. */
    private const val KEY_EXPIRY_SET_PREFIX = "expiry_set_"
    private const val KEY_EXPIRY_MIN_PREFIX = "expiry_min_"

    /** آخر تصريح عادي مستني الختم (Done / Cutoff / Drifted) بعد ما وقته يخلص. */
    private const val KEY_VERDICT_ID_PREFIX = "verdict_id_"
    private const val KEY_VERDICT_TS_PREFIX = "verdict_ts_"
    private const val KEY_VERDICT_MIN_PREFIX = "verdict_min_"
    private const val KEY_VERDICT_REASON_PREFIX = "verdict_reason_"
    private const val VERDICT_TTL_MS = 48L * 60L * 60L * 1000L

    private const val KEY_SESSION_END = "session_end_at"
    private const val KEY_SESSION_MINUTES = "session_minutes"
    private const val KEY_SESSION_PAUSED_LEFT = "session_paused_left"
    private const val KEY_SESSION_PENDING = "session_pending_minutes"
    private const val KEY_SESSION_ID = "session_id"
    /** يوم سجل الجلسة الأساسية، عشان نعرف التمديد عدّى نص الليل ولا لأ. */
    private const val KEY_EXT_BASE_DAY = "ext_base_day"
    private const val KEY_SESSION_TASK = "session_task"
    private const val KEY_LAST_SESSION_MINUTES = "last_session_minutes"
    private const val KEY_CONTINUE_TASK = "continue_task"

    /** الاستراحة اللي بعد الجلسة: آخر لحظة فيها، طولها، وهل هي الطويلة. */
    private const val KEY_BREAK_END = "break_end_at"
    private const val KEY_BREAK_MINUTES = "break_minutes"
    private const val KEY_BREAK_LONG = "break_is_long"
    private const val KEY_ALERTED_BREAK_END = "alerted_break_end_at"
    private const val KEY_BREAK_ALARM_RINGING = "break_alarm_ringing"
    private const val KEY_BREAK_ALARM_MIN = "break_alarm_ringing_minutes"
    private const val KEY_BREAK_ALARM_LONG = "break_alarm_ringing_is_long"



    /** عدّاد الجلسات الكاملة في اليوم، عشان استراحة كل ٤ جلسات. */
    private const val KEY_SESSIONS_DAY = "sessions_day"
    private const val KEY_SESSIONS_COUNT = "sessions_completed_today"

    /** آخر نهاية جلسة اتطلق لها تنبيه — عشان التنبيه ميلعبش مرتين لنفس الجلسة. */
    private const val KEY_ALERTED_SESSION_END = "alerted_session_end_at"

    /** استراحة معلّقة بعد جلسة خلصت، مستنية المستخدم يوافق عليها (من 2.9). */
    private const val KEY_PENDING_BREAK_MINUTES = "pending_break_minutes"
    private const val KEY_PENDING_BREAK_LONG = "pending_break_is_long"
    private const val KEY_PENDING_BREAK_SESSION = "pending_break_session_minutes"
    private const val KEY_PENDING_BREAK_DONE = "pending_break_completed_today"
    private const val KEY_PENDING_BREAK_AT = "pending_break_set_at"
    private const val KEY_PENDING_BREAK_TASK = "pending_break_task"
    private const val KEY_PENDING_BREAK_SESSION_ID = "pending_break_session_id"
    private const val KEY_PENDING_BREAK_TASK_DONE = "pending_break_task_done"
    private const val KEY_PENDING_BREAK_FROM_FLOW = "pending_break_from_flow"

    private const val KEY_SESSION_EXT_BASE_MINUTES = "session_ext_base_minutes"
    private const val KEY_SESSION_EXT_DONE_COUNT = "session_ext_done_count"
    private const val KEY_SESSION_EXT_TASK_DONE = "session_ext_task_done"
    private const val KEY_SESSION_EXT_ORIG_DAY = "session_ext_orig_day"

    private const val KEY_TOMORROW_PRIORITY = "tomorrow_priority"
    private const val KEY_TOMORROW_CUE = "tomorrow_cue"
    private const val KEY_TOMORROW_FIRST_STEP = "tomorrow_first_step"
    private const val KEY_TOMORROW_PRIORITY_DAY = "tomorrow_priority_target_day"
    private const val KEY_ACTIVE_CUE_LINE = "active_cue_line"
    private const val KEY_ACTIVE_CUE_DAY = "active_cue_day"

    private const val KEY_THOUGHT_PAD = "session_thought_pad_json"
    private const val KEY_SESSION_STRICT = "session_strict_mode"
    private const val KEY_STRICT_PAUSES_USED = "session_strict_pauses_used"
    private const val KEY_FLOW_HORIZON_MIN = "flow_horizon_min"
    private const val KEY_FLOW_HORIZON_FIRED = "flow_horizon_fired"
    private const val KEY_PAUSE_NUDGE_MIN = "pause_nudge_minutes"
    private const val KEY_BIOMETRIC_GUARD = "biometric_guard_enabled"
    private const val KEY_APP_FRICTION_PREFIX = "app_friction_"
    private const val KEY_GUARD_WINDOWS = "guard_windows_json"

    /** الاستراحة المعلّقة بتتساب قد إيه قبل ما تبقى قديمة ومتتحسبش (٣ ساعات). */
    private const val PENDING_BREAK_TTL_MS = 3L * 60L * 60L * 1000L

    /** ترتيب نص إشعار نهاية الجلسة، عشان يلف على التلات نسخ (من 2.9). */
    private const val KEY_NOTIF_VARIANT = "session_end_notif_variant"

    /** صوت الخلفية في الجلسة: off / rain / morning / custom. */
    private const val KEY_SESSION_SOUND = "session_sound"
    private const val KEY_SOUND_VOLUME = "sound_volume"
    private const val KEY_SOUND_CUSTOM_URI = "sound_custom_uri"
    private const val KEY_SOUND_CUSTOM_NAME = "sound_custom_name"

    /** مزامنة وضع عدم الإزعاج تلقائيًا أثناء الجلسة. */
    private const val KEY_DND_SYNC = "dnd_sync_enabled"
    private const val KEY_DND_SET_BY_APP = "dnd_set_by_app"
    private const val KEY_DND_PREV_FILTER = "dnd_prev_filter"

    /** شاشة الحجب: وقفة التنفس ومدة الحجز الأساسية وسجل الرفضات للتصعيد الهادئ. */
    private const val KEY_BREATH_PAUSE = "breath_pause_enabled"
    private const val KEY_BASE_HOLD_MIN = "base_hold_minutes"
    private const val KEY_DENIALS_PREFIX = "denials_ts_"
    private const val DENIAL_WINDOW_MS = 60L * 60L * 1000L
    private const val MAX_ESCALATED_HOLD_MIN = 15

    /** قوالب الجلسات المفضلة (بدون مجموعات تطبيقات). */
    private const val KEY_TEMPLATES = "session_templates_json"
    private const val KEY_LAST_CD_PRESET_ID = "last_countdown_preset_id"
    private const val KEY_LAST_FLOW_PRESET_ID = "last_flow_preset_id"

    /** دليل الأذونات اللي بيظهر مرة واحدة بس عند بدء الجلسة. */
    private const val KEY_PERMISSION_RECAP = "permission_recap_shown"

    private const val KEY_ONBOARDED = "onboarding_done"
    private const val KEY_NAME = "user_name"
    private const val KEY_GOALS = "user_goals"
    private const val KEY_DAILY_GOAL = "daily_goal_minutes"

    private const val KEY_STAT_DAY = "stat_day"
    private const val KEY_STAT_FOCUS = "stat_focus_minutes"
    private const val KEY_STAT_BLOCKS = "stat_blocks"
    private const val KEY_STAT_PASSES = "stat_passes"
    private const val KEY_STAT_PASS_MINUTES = "stat_pass_minutes"
    private const val KEY_STREAK_LAST = "streak_last_day"
    private const val KEY_STREAK_COUNT = "streak_count"
    private const val KEY_BEST_STREAK = "best_streak_count"
    private const val KEY_STREAK_GRACE_WEEK = "streak_grace_week"
    private const val KEY_REST_SHIELD_USED_DATE = "rest_shield_used_date"
    private const val KEY_REST_SHIELD_DATES = "rest_shield_dates"
    private const val KEY_FAV_HADITHS = "favorite_hadith_ids"
    const val STREAK_MIN_MINUTES = 30

    /** بادئة مفاتيح سجل اليوم الواحد في آخر ٧ أيام: day_yyyy-MM-dd_<الحقل>. */
    private const val DAY_PREFIX = "day_"
    private const val DAY_FOCUS = "focus"
    private const val DAY_BLOCKS = "blocks"
    private const val DAY_PASSES = "passes"
    private const val DAY_PASS_MINUTES = "pass_minutes"

    /** عدد أيام السجل اللي بنقراها ونحتفظ بيها في Prefs. */
    private const val HISTORY_DAYS = 7

    /** أقصى نافذة فتح ممكنة، حتى لو الموديل رجّع رقم أكبر. */
    private const val MAX_UNLOCK_MINUTES = 60

    /** أقصى طول جلسة تركيز (10 ساعات) — حماية من رقم غلط في الحقل المخصص. */
    private const val MAX_SESSION_MINUTES = 600

    /** أقصى طول جلسة بعد استخدام +5m. */
    private const val MAX_EXTENDED_SESSION_MINUTES = 720

    /** أقصى طول استراحة طويلة يطابق جلسة 600 دقيقة (120 * 3). */
    private const val MAX_LONG_BREAK_MINUTES = 360

    // المظهر ومذكرة الموسم والاحتفال اليومي.
    private const val KEY_THEME_MODE = "theme_mode" // "dark" | "light" | "system"
    private const val KEY_KEEP_FOCUS_DARK = "keep_focus_dark" // false افتراضيًا
    private const val KEY_SEASON_NOTE = "season_note"
    private const val KEY_GOAL_CELEBRATED_DAY = "goal_celebrated_day"
    private const val KEY_LAST_BACKUP_AT = "last_backup_exported_at"

    // إشعار الإيصال اليومي آخر اليوم.
    private const val KEY_RECEIPT_NOTIF_ENABLED = "receipt_notif_enabled"
    private const val KEY_RECEIPT_NOTIF_HOUR = "receipt_notif_hour"
    private const val KEY_RECEIPT_NOTIF_MINUTE = "receipt_notif_minute"
    private const val KEY_RECEIPT_NOTIF_LAST_DAY = "receipt_notif_last_day"

    // Round 3: first-time hints, Gatekeeper tone/language, week start & 24h clock
    private const val KEY_HINT_ZEN_SEEN = "hint_zen_tap_seen"
    private const val KEY_HINT_RECEIPT_SWIPE_SEEN = "hint_receipt_swipe_seen"
    private const val KEY_HINT_PASS_TEAR_SEEN = "hint_pass_tear_seen"
    private const val KEY_GK_TONE = "gatekeeper_tone"
    private const val KEY_GK_LANG = "gatekeeper_reply_lang"
    private const val KEY_WEEK_START = "week_start_day"
    private const val KEY_CLOCK_24H = "clock_24h_enabled"

    // جلسة Flow الحر (عدّاد تصاعدي) — مفاتيح مؤقتة مش بتتصدّر في النسخ الاحتياطي.
    private const val KEY_SESSION_FLOW = "session_is_flow"
    private const val KEY_SESSION_START_AT = "session_start_at"
    private const val KEY_SESSION_PAUSED_ELAPSED = "session_paused_elapsed"

    private fun sp(c: Context): SharedPreferences =
        c.applicationContext.getSharedPreferences(FILE, Context.MODE_PRIVATE)

    private fun dayKey(offsetDays: Int = 0): String {
        val cal = Calendar.getInstance()
        if (offsetDays != 0) cal.add(Calendar.DAY_OF_YEAR, offsetDays)
        return SimpleDateFormat("yyyy-MM-dd", Locale.US).format(cal.time)
    }

    private fun dayKeyFor(ms: Long): String =
        SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date(ms))

    /** مفتاح رقم واحد من أرقام يوم معيّن في السجل. */
    private fun dayStatKey(date: String, field: String): String =
        DAY_PREFIX + date + "_" + field

    /**
     * بعد استرجاع السجل من نسخة احتياطية، بنعيد بناء مفاتيح الأيام اللي رسم آخر ٧ أيام بيقراها،
     * عشان الرسم يبان زي ما كان بدل ما يفضل فاضي لآخر ٦ أيام.
     * [skipToday] بيتخطى يوم النهاردة لما تكون فيه جلسة أو بريك شغّالين، عشان أرقامهم متمسحش.
     */
    fun importDayStatKeys(c: Context, daysObj: JSONObject, skipToday: Boolean) {
        if (daysObj.length() == 0) return
        val today = dayKey()
        val editor = sp(c).edit()
        var wrote = false
        for (key in daysObj.keys()) {
            if (skipToday && key == today) continue
            val o = daysObj.optJSONObject(key) ?: continue
            editor.putInt(dayStatKey(key, DAY_FOCUS), o.optInt("f", 0))
            editor.putInt(dayStatKey(key, DAY_BLOCKS), o.optInt("b", 0))
            editor.putInt(dayStatKey(key, DAY_PASSES), o.optInt("p", 0))
            editor.putInt(dayStatKey(key, DAY_PASS_MINUTES), o.optInt("pm", 0))
            wrote = true
        }
        if (wrote) editor.apply()
    }

    // ---------- الإعداد الأول ----------

    // ---------- المظهر ومذكرة الموسم والاحتفال ----------
    fun themeMode(c: Context): String = sp(c).getString(KEY_THEME_MODE, "dark") ?: "dark"

    fun setThemeMode(c: Context, mode: String) {
        val safe = if (mode in setOf("dark", "light", "system")) mode else "dark"
        sp(c).edit().putString(KEY_THEME_MODE, safe).apply()
    }

    fun isKeepFocusDarkEnabled(c: Context): Boolean = sp(c).getBoolean(KEY_KEEP_FOCUS_DARK, false)

    fun setKeepFocusDarkEnabled(c: Context, enabled: Boolean) {
        sp(c).edit().putBoolean(KEY_KEEP_FOCUS_DARK, enabled).apply()
    }

    fun seasonNote(c: Context): String = sp(c).getString(KEY_SEASON_NOTE, "") ?: ""

    fun setSeasonNote(c: Context, note: String) {
        sp(c).edit().putString(KEY_SEASON_NOTE, note.trim().take(280)).apply()
    }

    fun hasCelebratedGoalToday(c: Context): Boolean =
        sp(c).getString(KEY_GOAL_CELEBRATED_DAY, "") == dayKey()

    fun markGoalCelebratedToday(c: Context) {
        sp(c).edit().putString(KEY_GOAL_CELEBRATED_DAY, dayKey()).apply()
    }

    fun lastBackupAtMs(c: Context): Long = sp(c).getLong(KEY_LAST_BACKUP_AT, 0L)

    fun markBackupExportedNow(c: Context) {
        sp(c).edit().putLong(KEY_LAST_BACKUP_AT, System.currentTimeMillis()).apply()
    }

    // ---------- إشعار الإيصال اليومي ----------
    fun isReceiptNotifEnabled(c: Context): Boolean = sp(c).getBoolean(KEY_RECEIPT_NOTIF_ENABLED, true)

    fun setReceiptNotifEnabled(c: Context, enabled: Boolean) {
        sp(c).edit().putBoolean(KEY_RECEIPT_NOTIF_ENABLED, enabled).apply()
    }

    fun receiptNotifHour(c: Context): Int = sp(c).getInt(KEY_RECEIPT_NOTIF_HOUR, 22).coerceIn(0, 23)

    fun receiptNotifMinute(c: Context): Int = sp(c).getInt(KEY_RECEIPT_NOTIF_MINUTE, 0).coerceIn(0, 59)

    fun setReceiptNotifTime(c: Context, hour: Int, minute: Int) {
        sp(c).edit()
            .putInt(KEY_RECEIPT_NOTIF_HOUR, hour.coerceIn(0, 23))
            .putInt(KEY_RECEIPT_NOTIF_MINUTE, minute.coerceIn(0, 59))
            .apply()
    }

    fun receiptNotifLastDay(c: Context): String = sp(c).getString(KEY_RECEIPT_NOTIF_LAST_DAY, "") ?: ""

    fun markReceiptNotifSentToday(c: Context, date: String) {
        sp(c).edit().putString(KEY_RECEIPT_NOTIF_LAST_DAY, date).apply()
    }

    // ---------- وضع Flow الحر (عدّاد تصاعدي) ----------
    fun isFlowSession(c: Context): Boolean = sp(c).getBoolean(KEY_SESSION_FLOW, false)

    fun isFlowActive(c: Context): Boolean =
        isFlowSession(c) && sp(c).getLong(KEY_SESSION_START_AT, 0L) > 0L

    fun isFlowPaused(c: Context): Boolean =
        isFlowSession(c) && sp(c).getLong(KEY_SESSION_START_AT, 0L) <= 0L &&
            sp(c).getLong(KEY_SESSION_PAUSED_ELAPSED, -1L) >= 0L

    fun isAnySessionActive(c: Context): Boolean = isSessionActive(c) || isFlowActive(c)

    fun isAnySessionPaused(c: Context): Boolean = isSessionPaused(c) || isFlowPaused(c)

    fun isAnySessionLive(c: Context): Boolean = isAnySessionActive(c) || isAnySessionPaused(c)

    fun flowElapsedMs(c: Context): Long {
        val s = sp(c)
        if (!s.getBoolean(KEY_SESSION_FLOW, false)) return 0L
        val start = s.getLong(KEY_SESSION_START_AT, 0L)
        return if (start > 0L) (System.currentTimeMillis() - start).coerceAtLeast(0L)
        else s.getLong(KEY_SESSION_PAUSED_ELAPSED, 0L).coerceAtLeast(0L)
    }

    fun startFlowSession(c: Context, task: String = ""): Long {
        val now = System.currentTimeMillis()
        val cleanTask = task.trim()
        val editor = sp(c).edit()
        for (pkg in getBlockedPackages(c)) {
            editor.remove(KEY_EXPIRY_PREFIX + pkg)
            editor.remove(KEY_EXPIRY_SET_PREFIX + pkg)
            editor.remove(KEY_EXPIRY_MIN_PREFIX + pkg)
        }
        editor.remove(KEY_SESSION_END).remove(KEY_SESSION_MINUTES).remove(KEY_SESSION_PAUSED_LEFT)
            .remove(KEY_ALERTED_SESSION_END).remove(KEY_ALERTED_BREAK_END)
            .remove(KEY_BREAK_END).remove(KEY_BREAK_MINUTES).remove(KEY_BREAK_LONG)
            .remove(KEY_PENDING_BREAK_MINUTES).remove(KEY_PENDING_BREAK_LONG)
            .remove(KEY_PENDING_BREAK_SESSION).remove(KEY_PENDING_BREAK_DONE)
            .remove(KEY_PENDING_BREAK_AT).remove(KEY_PENDING_BREAK_TASK)
            .remove(KEY_PENDING_BREAK_SESSION_ID).remove(KEY_PENDING_BREAK_TASK_DONE)
            .remove(KEY_PENDING_BREAK_FROM_FLOW)
            .remove(KEY_BREAK_ALARM_RINGING)
            .remove(KEY_BREAK_ALARM_MIN)
            .remove(KEY_BREAK_ALARM_LONG)
            .remove(KEY_SESSION_EXT_BASE_MINUTES).remove(KEY_SESSION_EXT_DONE_COUNT).remove(KEY_SESSION_EXT_TASK_DONE)
            .remove(KEY_SESSION_EXT_ORIG_DAY)
            .putBoolean(KEY_SESSION_FLOW, true)
            .putLong(KEY_SESSION_START_AT, now)
            .putLong(KEY_SESSION_PAUSED_ELAPSED, 0L)
            .putString(KEY_SESSION_ID, "f_$now")
            .putString(KEY_SESSION_TASK, cleanTask)
            .putInt(KEY_STRICT_PAUSES_USED, 0)
            .putBoolean(KEY_FLOW_HORIZON_FIRED, false).apply {
                if (cleanTask.isNotEmpty()) remove(KEY_ACTIVE_CUE_LINE).remove(KEY_ACTIVE_CUE_DAY)
            }
            .apply()
        return now
    }

    fun pauseFlowSession(c: Context) {
        if (!isFlowActive(c)) return
        if (isSessionStrict(c) && strictPausesUsed(c) >= 1) return
        val elapsed = flowElapsedMs(c)
        val ed = sp(c).edit().putLong(KEY_SESSION_PAUSED_ELAPSED, elapsed).remove(KEY_SESSION_START_AT)
        if (isSessionStrict(c)) ed.putInt(KEY_STRICT_PAUSES_USED, strictPausesUsed(c) + 1)
        ed.apply()
    }

    fun resumeFlowSession(c: Context) {
        if (!isFlowPaused(c)) return
        val elapsed = sp(c).getLong(KEY_SESSION_PAUSED_ELAPSED, 0L).coerceAtLeast(0L)
        sp(c).edit().putLong(KEY_SESSION_START_AT, System.currentTimeMillis() - elapsed)
            .remove(KEY_SESSION_PAUSED_ELAPSED).apply()
    }

    @Synchronized
    fun finishFlowSessionPendingBreak(c: Context): BreakPlan? {
        if (!isFlowSession(c)) return null
        val elapsedMin = (flowElapsedMs(c) / 60_000L).toInt()
        val task = sessionTask(c)
        val sid = sessionId(c).ifBlank { "f_${System.currentTimeMillis()}" }
        val now = System.currentTimeMillis()
        sp(c).edit()
            .remove(KEY_SESSION_FLOW).remove(KEY_SESSION_START_AT).remove(KEY_SESSION_PAUSED_ELAPSED)
            .remove(KEY_SESSION_ID).remove(KEY_SESSION_TASK)
            .remove(KEY_SESSION_STRICT).remove(KEY_STRICT_PAUSES_USED)
            .remove(KEY_FLOW_HORIZON_MIN).remove(KEY_FLOW_HORIZON_FIRED)
            .apply()
        if (elapsedMin < 1) return null
        addFocusMinutes(c, elapsedMin)
        HistoryStore.recordSession(c, sid, now, elapsedMin, elapsedMin, partial = false, task = task, taskDone = false)
        if (elapsedMin >= ArchiveStore.MIN_SESSION_MINUTES) {
            try {
                ArchiveStore.recordSessionCompleted(
                    c,
                    sid,
                    elapsedMin,
                    sessionWasClean(c, now, elapsedMin),
                    fromFlow = true
                )
            } catch (_: Throwable) {
            }
        }
        if (task.isNotBlank()) setContinueTask(c, task)
        val done = noteCompletedSession(c)
        val isLong = done % SESSIONS_PER_LONG_BREAK == 0
        val breakLen = if (isLong) longBreakMinutesFor(elapsedMin) else breakMinutesFor(elapsedMin)
        sp(c).edit()
            .putInt(KEY_PENDING_BREAK_MINUTES, breakLen)
            .putBoolean(KEY_PENDING_BREAK_LONG, isLong)
            .putInt(KEY_PENDING_BREAK_SESSION, elapsedMin)
            .putInt(KEY_PENDING_BREAK_DONE, done)
            .putLong(KEY_PENDING_BREAK_AT, now)
            .putString(KEY_PENDING_BREAK_TASK, task)
            .putString(KEY_PENDING_BREAK_SESSION_ID, sid)
            .putBoolean(KEY_PENDING_BREAK_TASK_DONE, false)
            .putBoolean(KEY_PENDING_BREAK_FROM_FLOW, true)
            .apply()
        return BreakPlan(breakLen, isLong, elapsedMin, done)
    }

    fun isOnboarded(c: Context): Boolean = sp(c).getBoolean(KEY_ONBOARDED, false)

    fun setOnboarded(c: Context, done: Boolean) {
        sp(c).edit().putBoolean(KEY_ONBOARDED, done).apply()
    }

    fun getName(c: Context): String = sp(c).getString(KEY_NAME, "") ?: ""

    fun setName(c: Context, name: String) {
        sp(c).edit().putString(KEY_NAME, name.trim()).apply()
    }

    fun getGoals(c: Context): List<String> {
        val raw = sp(c).getString(KEY_GOALS, "") ?: ""
        return if (raw.isBlank()) emptyList() else raw.split("|").filter { it.isNotBlank() }
    }

    fun setGoals(c: Context, goals: List<String>) {
        sp(c).edit().putString(KEY_GOALS, goals.joinToString("|")).apply()
    }

    // ---------- مفتاح Gemini ----------

    fun getApiKey(c: Context): String = sp(c).getString(KEY_API, "") ?: ""

    fun setApiKey(c: Context, key: String) {
        val cleaned = key.filterNot {
            it.isWhitespace() || it.isISOControl() || it == '\u200B' || it == '\uFEFF'
        }
        sp(c).edit().putString(KEY_API, cleaned).apply()
    }

    // ---------- التطبيقات المقيدة ----------

    fun getBlockedPackages(c: Context): Set<String> {
        val stored = sp(c).getStringSet(KEY_BLOCKED, null) ?: return emptySet()
        return HashSet(stored)
    }

    fun setBlockedPackages(c: Context, packages: Set<String>) {
        val next = HashSet(packages)
        val removed = getBlockedPackages(c) - next
        val editor = sp(c).edit().putStringSet(KEY_BLOCKED, next)
        if (removed.isNotEmpty()) {
            val uiEditor = c.applicationContext
                .getSharedPreferences("gatekeeper_ui_prefs", Context.MODE_PRIVATE)
                .edit()
            for (pkg in removed) {
                editor.remove(KEY_EXPIRY_PREFIX + pkg)
                editor.remove(KEY_EXPIRY_SET_PREFIX + pkg)
                editor.remove(KEY_EXPIRY_MIN_PREFIX + pkg)
                editor.remove(KEY_VERDICT_ID_PREFIX + pkg)
                editor.remove(KEY_VERDICT_TS_PREFIX + pkg)
                editor.remove(KEY_VERDICT_MIN_PREFIX + pkg)
                editor.remove(KEY_VERDICT_REASON_PREFIX + pkg)
                editor.remove(KEY_DENIALS_PREFIX + pkg)
                uiEditor.remove("hold_until_$pkg")
                uiEditor.remove("hold_escalated_$pkg")
            }
            uiEditor.apply()
        }
        editor.apply()
    }

    // ---------- نافذة الفتح المؤقتة ----------

    /** وقت نهاية النافذة بالميلي ثانية (0 لو مفيش نافذة شغالة). */
    fun getExpiry(c: Context, pkg: String): Long =
        sp(c).getLong(KEY_EXPIRY_PREFIX + pkg, 0L)

    /** بيدي نافذة فتح من دلوقتي لـ minutes دقيقة. */
    fun setExpiry(c: Context, pkg: String, minutes: Int) {
        if (pkg.isEmpty() || minutes <= 0) return
        val safe = minutes.coerceIn(1, MAX_UNLOCK_MINUTES)
        val now = System.currentTimeMillis()
        sp(c).edit()
            .putLong(KEY_EXPIRY_PREFIX + pkg, now + safe * 60_000L)
            .putLong(KEY_EXPIRY_SET_PREFIX + pkg, now)
            .putInt(KEY_EXPIRY_MIN_PREFIX + pkg, safe)
            .apply()
    }

    fun clearExpiry(c: Context, pkg: String) {
        sp(c).edit()
            .remove(KEY_EXPIRY_PREFIX + pkg)
            .remove(KEY_EXPIRY_SET_PREFIX + pkg)
            .remove(KEY_EXPIRY_MIN_PREFIX + pkg)
            .apply()
    }

    /** الدقايق اللي النافذة المفتوحة اتفتحت بيها (0 لو مفيش نافذة). */
    fun grantedMinutes(c: Context, pkg: String): Int =
        sp(c).getInt(KEY_EXPIRY_MIN_PREFIX + pkg, 0)

    fun isUnlocked(c: Context, pkg: String): Boolean =
        getExpiry(c, pkg) > System.currentTimeMillis()

    fun hasAnyActiveUnlock(c: Context): Boolean {
        val now = System.currentTimeMillis()
        return getBlockedPackages(c).any { getExpiry(c, it) > now }
    }

    // ---------- محاكمة التصريح السابق (Post-Pass Verdict) ----------

    data class PendingVerdict(
        val checkInId: String,
        val pkg: String,
        val grantedAtMs: Long,
        val minutes: Int,
        val reason: String
    )

    fun setPendingVerdict(
        c: Context,
        pkg: String,
        checkInId: String,
        grantedAtMs: Long,
        minutes: Int,
        reason: String
    ) {
        if (pkg.isBlank() || checkInId.isBlank()) return
        val safeMin = minutes.coerceIn(1, MAX_UNLOCK_MINUTES)
        sp(c).edit()
            .putString(KEY_VERDICT_ID_PREFIX + pkg, checkInId)
            .putLong(KEY_VERDICT_TS_PREFIX + pkg, grantedAtMs)
            .putInt(KEY_VERDICT_MIN_PREFIX + pkg, safeMin)
            .putString(KEY_VERDICT_REASON_PREFIX + pkg, reason.trim().take(240))
            .apply()
    }

    /** يرجّع أحدث تصريح عادي منتظر الختم، أو null لو فات عليه أكتر من 48 ساعة. */
    fun getPendingVerdict(c: Context, pkg: String): PendingVerdict? {
        if (pkg.isBlank()) return null
        val s = sp(c)
        val id = s.getString(KEY_VERDICT_ID_PREFIX + pkg, "") ?: ""
        if (id.isBlank()) return null
        val grantedAt = s.getLong(KEY_VERDICT_TS_PREFIX + pkg, 0L)
        val minutes = s.getInt(KEY_VERDICT_MIN_PREFIX + pkg, 0)
        val reason = s.getString(KEY_VERDICT_REASON_PREFIX + pkg, "") ?: ""
        if (grantedAt <= 0L || minutes <= 0) {
            clearPendingVerdict(c, pkg)
            return null
        }
        val expiredAt = grantedAt + minutes * 60_000L
        if (System.currentTimeMillis() - expiredAt > VERDICT_TTL_MS) {
            clearPendingVerdict(c, pkg)
            return null
        }
        return PendingVerdict(id, pkg, grantedAt, minutes, reason)
    }

    fun clearPendingVerdict(c: Context, pkg: String) {
        if (pkg.isBlank()) return
        sp(c).edit()
            .remove(KEY_VERDICT_ID_PREFIX + pkg)
            .remove(KEY_VERDICT_TS_PREFIX + pkg)
            .remove(KEY_VERDICT_MIN_PREFIX + pkg)
            .remove(KEY_VERDICT_REASON_PREFIX + pkg)
            .apply()
    }

    // ---------- جلسة التركيز (Pomodoro) ----------

    /** وقت نهاية الجلسة بالميلي ثانية (0 لو مفيش جلسة). */
    fun getSessionEnd(c: Context): Long = sp(c).getLong(KEY_SESSION_END, 0L)

    /** طول الجلسة بالدقايق اللي ابدأت بيه (للعداد والنسبة). */
    fun getSessionMinutes(c: Context): Int = sp(c).getInt(KEY_SESSION_MINUTES, 0)

    /** آخر طول جلسة اختاره/بدأه المستخدم (لزر Start next session بعد البريك). */
    fun lastSessionMinutes(c: Context): Int = sp(c).getInt(KEY_LAST_SESSION_MINUTES, 25).coerceIn(1, MAX_SESSION_MINUTES)

    /** اسم التاسك بتاع الجلسة الشغالة (مش بيتعرض تحت العدّاد ولا في الإشعار). */
    fun sessionTask(c: Context): String = sp(c).getString(KEY_SESSION_TASK, "") ?: ""

    fun sessionId(c: Context): String = sp(c).getString(KEY_SESSION_ID, "") ?: ""

    /** تاسك ماخلصتش في آخر جلسة — بتتعبّى تلقائي لو المستخدم بدأ جلسة متتابعة. */
    fun continueTask(c: Context): String = sp(c).getString(KEY_CONTINUE_TASK, "") ?: ""

    fun setContinueTask(c: Context, task: String) {
        val clean = task.trim()
        if (clean.isEmpty()) {
            sp(c).edit().remove(KEY_CONTINUE_TASK).remove(KEY_ACTIVE_CUE_LINE).remove(KEY_ACTIVE_CUE_DAY).apply()
        } else {
            sp(c).edit().putString(KEY_CONTINUE_TASK, clean).apply()
        }
    }

    fun tomorrowPriority(c: Context): String = sp(c).getString(KEY_TOMORROW_PRIORITY, "") ?: ""
    fun tomorrowCue(c: Context): String = sp(c).getString(KEY_TOMORROW_CUE, "") ?: ""
    fun tomorrowFirstStep(c: Context): String = sp(c).getString(KEY_TOMORROW_FIRST_STEP, "") ?: ""
    fun activeCueLine(c: Context): String {
        val s = sp(c)
        val line = s.getString(KEY_ACTIVE_CUE_LINE, "") ?: ""
        if (line.isBlank()) return ""
        val day = s.getString(KEY_ACTIVE_CUE_DAY, "") ?: ""
        if (day.isNotBlank() && day != dayKey()) {
            clearActiveCueLine(c)
            return ""
        }
        return line
    }
    fun clearActiveCueLine(c: Context) { sp(c).edit().remove(KEY_ACTIVE_CUE_LINE).remove(KEY_ACTIVE_CUE_DAY).apply() }
    fun tomorrowPriorityTargetDay(c: Context): String = sp(c).getString(KEY_TOMORROW_PRIORITY_DAY, "") ?: ""

    fun setTomorrowPriority(c: Context, text: String) {
        val clean = text.trim().take(120)
        val editor = sp(c).edit()
        if (clean.isEmpty()) {
            editor.remove(KEY_TOMORROW_PRIORITY)
            if (tomorrowCue(c).isBlank() && tomorrowFirstStep(c).isBlank()) editor.remove(KEY_TOMORROW_PRIORITY_DAY)
        } else {
            editor.putString(KEY_TOMORROW_PRIORITY, clean)
            editor.putString(KEY_TOMORROW_PRIORITY_DAY, dayKey(1))
        }
        editor.apply()
    }

    fun setTomorrowPlan(c: Context, task: String, cue: String, firstStep: String) {
        val t = task.trim().take(120)
        val q = cue.trim().take(80)
        val st = firstStep.trim().take(100)
        val ed = sp(c).edit()
        if (t.isEmpty() && q.isEmpty() && st.isEmpty()) {
            ed.remove(KEY_TOMORROW_PRIORITY).remove(KEY_TOMORROW_CUE)
                .remove(KEY_TOMORROW_FIRST_STEP).remove(KEY_TOMORROW_PRIORITY_DAY)
        } else {
            ed.putString(KEY_TOMORROW_PRIORITY, t)
                .putString(KEY_TOMORROW_CUE, q)
                .putString(KEY_TOMORROW_FIRST_STEP, st)
                .putString(KEY_TOMORROW_PRIORITY_DAY, dayKey(1))
        }
        ed.apply()
    }

    fun consumeTomorrowPriorityIfDue(c: Context): Boolean {
        val saved = tomorrowPriority(c).trim()
        val cue = tomorrowCue(c).trim()
        val step = tomorrowFirstStep(c).trim()
        val target = tomorrowPriorityTargetDay(c).trim()
        if (target.isEmpty() || (saved.isEmpty() && cue.isEmpty() && step.isEmpty())) return false
        if (dayKey() < target) return false
        if (saved.isNotEmpty()) setContinueTask(c, saved)
        val combined = listOfNotNull(
            cue.takeIf { it.isNotEmpty() },
            step.takeIf { it.isNotEmpty() }?.let { "First: $it" }
        ).joinToString(" · ")
        val ed = sp(c).edit()
            .remove(KEY_TOMORROW_PRIORITY)
            .remove(KEY_TOMORROW_CUE)
            .remove(KEY_TOMORROW_FIRST_STEP)
            .remove(KEY_TOMORROW_PRIORITY_DAY)
        if (combined.isNotEmpty()) ed.putString(KEY_ACTIVE_CUE_LINE, combined).putString(KEY_ACTIVE_CUE_DAY, dayKey())
        ed.apply()
        return true
    }

    fun isSessionActive(c: Context): Boolean =
        getSessionEnd(c) > System.currentTimeMillis()

    fun isSessionPaused(c: Context): Boolean =
        !isSessionActive(c) && sp(c).getLong(KEY_SESSION_PAUSED_LEFT, 0L) > 0L

    fun pausedLeftMs(c: Context): Long = sp(c).getLong(KEY_SESSION_PAUSED_LEFT, 0L)

    fun sessionLeftMs(c: Context): Long {
        if (isSessionPaused(c)) return pausedLeftMs(c)
        val left = getSessionEnd(c) - System.currentTimeMillis()
        return if (left < 0L) 0L else left
    }

    /**
     * بتبدأ جلسة تركيز: التطبيقات المقيدة كلها بتقفل لحد آخر الجلسة،
     * وأي نافذة فتح مفتوحة بتتلغي — الجلسة وقت تركيز، مش وقت استثناءات.
     */
    fun startSession(c: Context, minutes: Int, task: String = ""): Long {
        val safe = minutes.coerceIn(1, MAX_SESSION_MINUTES)
        val now = System.currentTimeMillis()
        val end = now + safe * 60_000L
        val cleanTask = task.trim()
        val sid = "s_$now"
        val editor = sp(c).edit()
        for (pkg in getBlockedPackages(c)) {
            editor.remove(KEY_EXPIRY_PREFIX + pkg)
            editor.remove(KEY_EXPIRY_SET_PREFIX + pkg)
            editor.remove(KEY_EXPIRY_MIN_PREFIX + pkg)
        }
        editor.remove(KEY_SESSION_PAUSED_LEFT)
        editor.remove(KEY_SESSION_FLOW)
        editor.remove(KEY_SESSION_START_AT)
        editor.remove(KEY_SESSION_PAUSED_ELAPSED)
        editor.remove(KEY_ALERTED_SESSION_END)
        editor.remove(KEY_ALERTED_BREAK_END)
        editor.remove(KEY_BREAK_END)
        editor.remove(KEY_BREAK_MINUTES)
        editor.remove(KEY_BREAK_LONG)
        editor.remove(KEY_PENDING_BREAK_MINUTES)
        editor.remove(KEY_PENDING_BREAK_LONG)
        editor.remove(KEY_PENDING_BREAK_SESSION)
        editor.remove(KEY_PENDING_BREAK_DONE)
        editor.remove(KEY_PENDING_BREAK_AT)
        editor.remove(KEY_PENDING_BREAK_TASK)
        editor.remove(KEY_PENDING_BREAK_SESSION_ID)
        editor.remove(KEY_PENDING_BREAK_TASK_DONE)
        editor.remove(KEY_PENDING_BREAK_FROM_FLOW)
        editor.remove(KEY_BREAK_ALARM_RINGING)
        editor.remove(KEY_BREAK_ALARM_MIN)
        editor.remove(KEY_BREAK_ALARM_LONG)
        editor.remove(KEY_SESSION_EXT_BASE_MINUTES)
        editor.remove(KEY_SESSION_EXT_DONE_COUNT)
        editor.remove(KEY_SESSION_EXT_TASK_DONE)
        editor.remove(KEY_SESSION_EXT_ORIG_DAY)
        editor.putLong(KEY_SESSION_END, end)
        editor.putInt(KEY_SESSION_MINUTES, safe)
        editor.putInt(KEY_LAST_SESSION_MINUTES, safe)
        editor.putInt(KEY_SESSION_PENDING, safe)
        editor.putString(KEY_SESSION_ID, sid)
        editor.putString(KEY_SESSION_TASK, cleanTask)
        editor.putInt(KEY_STRICT_PAUSES_USED, 0)
        if (cleanTask.isNotEmpty()) editor.remove(KEY_ACTIVE_CUE_LINE).remove(KEY_ACTIVE_CUE_DAY)
        editor.apply()
        return end
    }

    /** يضيف دقائق (مثل +5m) للجلسة النشطة أو المتوقفة، ويرجّع وقت النهاية الجديد (أو 0 لو متوقفة). */
    @Synchronized
    fun addSessionMinutes(c: Context, extraMinutes: Int): Long {
        val safeExtra = extraMinutes.coerceIn(1, 60)
        val s = sp(c)
        val currentTotal = s.getInt(KEY_SESSION_MINUTES, 0)
        val newTotal = (currentTotal + safeExtra).coerceIn(1, MAX_EXTENDED_SESSION_MINUTES)
        val addedMin = newTotal - currentTotal
        if (addedMin <= 0) return getSessionEnd(c)
        val addedMs = addedMin * 60_000L
        val currentPending = s.getInt(KEY_SESSION_PENDING, currentTotal)
        val newPending = (currentPending + addedMin).coerceAtMost(MAX_EXTENDED_SESSION_MINUTES)

        return if (isSessionActive(c)) {
            val newEnd = getSessionEnd(c) + addedMs
            s.edit()
                .putLong(KEY_SESSION_END, newEnd)
                .putInt(KEY_SESSION_MINUTES, newTotal)
                .putInt(KEY_SESSION_PENDING, newPending)
                .remove(KEY_ALERTED_SESSION_END)
                .apply()
            newEnd
        } else if (isSessionPaused(c)) {
            val newLeft = pausedLeftMs(c) + addedMs
            s.edit()
                .putLong(KEY_SESSION_PAUSED_LEFT, newLeft)
                .putInt(KEY_SESSION_MINUTES, newTotal)
                .putInt(KEY_SESSION_PENDING, newPending)
                .apply()
            0L
        } else {
            0L
        }
    }

    fun pauseSession(c: Context) {
        if (isSessionStrict(c) && strictPausesUsed(c) >= 1) return
        val left = sessionLeftMs(c)
        if (left <= 0L) return
        val ed = sp(c).edit()
            .putLong(KEY_SESSION_PAUSED_LEFT, left)
            .remove(KEY_SESSION_END)
        if (isSessionStrict(c)) ed.putInt(KEY_STRICT_PAUSES_USED, strictPausesUsed(c) + 1)
        ed.apply()
    }

    fun resumeSession(c: Context) {
        val left = pausedLeftMs(c)
        if (left <= 0L) return
        sp(c).edit()
            .putLong(KEY_SESSION_END, System.currentTimeMillis() + left)
            .remove(KEY_SESSION_PAUSED_LEFT)
            .apply()
    }

    /** الدقايق اللي اتقعدت فعلًا في الجلسة، عشان تتسجل مرة واحدة في أرقام اليوم. */
    fun setPendingMinutes(c: Context, minutes: Int) {
        sp(c).edit().putInt(KEY_SESSION_PENDING, minutes.coerceAtLeast(0)).apply()
    }

    fun settleSession(c: Context) {
        val pending = sp(c).getInt(KEY_SESSION_PENDING, 0)
        if (pending <= 0) return
        sp(c).edit().putInt(KEY_SESSION_PENDING, 0).apply()
        addFocusMinutes(c, pending)
    }

    fun endSession(c: Context) {
        sp(c).edit()
            .remove(KEY_SESSION_END)
            .remove(KEY_SESSION_MINUTES)
            .remove(KEY_SESSION_PAUSED_LEFT)
            .remove(KEY_SESSION_FLOW)
            .remove(KEY_SESSION_START_AT)
            .remove(KEY_SESSION_PAUSED_ELAPSED)
            .remove(KEY_SESSION_ID)
            .remove(KEY_SESSION_TASK)
            .remove(KEY_SESSION_EXT_BASE_MINUTES)
            .remove(KEY_SESSION_EXT_DONE_COUNT)
            .remove(KEY_SESSION_EXT_TASK_DONE)
            .remove(KEY_SESSION_EXT_ORIG_DAY)
            .remove(KEY_SESSION_STRICT)
            .remove(KEY_STRICT_PAUSES_USED)
            .apply()
    }

    /**
     * Ends the active session early. For a +5m focus extension, atomically extends
     * the original session entry by only the newly elapsed extra minutes.
     */
    @Synchronized
    fun endSessionEarlyAndRecord(c: Context): Int {
        val s = sp(c)
        val extBase = s.getInt(KEY_SESSION_EXT_BASE_MINUTES, 0)
        val pendingMin = s.getInt(KEY_SESSION_PENDING, 0).coerceAtLeast(0)
        val total = getSessionMinutes(c).coerceAtLeast(1)
        val left = if (isSessionPaused(c)) pausedLeftMs(c) else sessionLeftMs(c)
        val task = sessionTask(c)
        val sid = sessionId(c).ifBlank { "s_${System.currentTimeMillis()}" }
        val now = System.currentTimeMillis()

        if (extBase > 0) {
            val extraElapsed = ((pendingMin * 60_000L - left).coerceAtLeast(0L) / 60_000L)
                .toInt()
                .coerceIn(0, pendingMin)
            val baseDay = s.getString(KEY_EXT_BASE_DAY, "") ?: ""
            val today = dayKey()
            setPendingMinutes(c, extraElapsed)
            endSession(c)
            settleSession(c)
            if (extraElapsed >= 1) {
                if (baseDay.isNotBlank() && baseDay != today) {
                    HistoryStore.recordSession(
                        c,
                        id = "${sid}_x$now",
                        timestamp = now,
                        minutes = extraElapsed,
                        plannedMinutes = extraElapsed,
                        partial = true,
                        task = task,
                        taskDone = false
                    )
                } else {
                    val updated = extBase + extraElapsed
                    HistoryStore.extendSession(c, sid, updated, updated, partial = false)
                }
            }
            return extraElapsed
        }

        val totalMs = total * 60_000L
        val elapsed = ((totalMs - left).coerceAtLeast(0L) / 60_000L).toInt()
        setPendingMinutes(c, elapsed)
        endSession(c)
        settleSession(c)
        if (elapsed >= 1) {
            HistoryStore.recordSession(
                c,
                id = sid,
                timestamp = now,
                minutes = elapsed,
                plannedMinutes = total,
                partial = true,
                task = task,
                taskDone = false
            )
            try {
                ArchiveStore.recordDraftSketch(c, sid, now, elapsed, total, task)
            } catch (_: Throwable) {
            }
            if (task.isNotBlank()) setContinueTask(c, task)
        }
        return elapsed
    }

    // ---------- الاستراحة اللي بعد الجلسة ----------

    /** بعد كل كام جلسة كاملة تيجي استراحة طويلة. */
    const val SESSIONS_PER_LONG_BREAK = 4

    /**
     * طول الاستراحة العادية: حوالي ٢٠٪ من طول الجلسة، مقرّبة لأقرب ٥ دقايق، وبحد أدنى ٥.
     */
    fun breakMinutesFor(sessionMinutes: Int): Int {
        val raw = sessionMinutes.coerceAtLeast(1) * 0.2
        val rounded = (Math.round(raw / 5.0) * 5).toInt()
        return rounded.coerceAtLeast(5)
    }

    /** الاستراحة الطويلة: ٣ أضعاف العادية. */
    fun longBreakMinutesFor(sessionMinutes: Int): Int = breakMinutesFor(sessionMinutes) * 3

    /** عدد الجلسات الكاملة النهاردة (بيتصفّر أول ما اليوم يتغيّر). */
    fun completedSessionsToday(c: Context): Int {
        val s = sp(c)
        if (s.getString(KEY_SESSIONS_DAY, "") != dayKey()) return 0
        return s.getInt(KEY_SESSIONS_COUNT, 0)
    }

    private fun noteCompletedSession(c: Context): Int {
        val today = dayKey()
        val s = sp(c)
        val base = if (s.getString(KEY_SESSIONS_DAY, "") == today) s.getInt(KEY_SESSIONS_COUNT, 0) else 0
        val next = base + 1
        s.edit().putString(KEY_SESSIONS_DAY, today).putInt(KEY_SESSIONS_COUNT, next).apply()
        return next
    }

    private fun resetCompletedSessions(c: Context) {
        sp(c).edit().putString(KEY_SESSIONS_DAY, dayKey()).putInt(KEY_SESSIONS_COUNT, 0).apply()
    }

    /** وقت نهاية الاستراحة بالميلي ثانية (0 لو مفيش استراحة). */
    fun getBreakEnd(c: Context): Long = sp(c).getLong(KEY_BREAK_END, 0L)

    /** طول الاستراحة الحالية بالدقايق (0 لو مفيش استراحة). */
    fun breakMinutes(c: Context): Int = sp(c).getInt(KEY_BREAK_MINUTES, 0)

    fun isLongBreak(c: Context): Boolean = sp(c).getBoolean(KEY_BREAK_LONG, false)

    fun isBreakActive(c: Context): Boolean = getBreakEnd(c) > System.currentTimeMillis()

    fun breakLeftMs(c: Context): Long {
        val left = getBreakEnd(c) - System.currentTimeMillis()
        return if (left < 0L) 0L else left
    }

    /** بتبدأ استراحة من دلوقتي وبترجّع وقت نهايتها لجدولة المنبّه. */
    fun startBreak(c: Context, minutes: Int, isLong: Boolean): Long {
        val safe = minutes.coerceIn(1, MAX_LONG_BREAK_MINUTES)
        val end = System.currentTimeMillis() + safe * 60_000L
        sp(c).edit()
            .putLong(KEY_BREAK_END, end)
            .putInt(KEY_BREAK_MINUTES, safe)
            .putBoolean(KEY_BREAK_LONG, isLong)
            .remove(KEY_ALERTED_BREAK_END)
            .remove(KEY_BREAK_ALARM_RINGING)
            .remove(KEY_BREAK_ALARM_MIN)
            .remove(KEY_BREAK_ALARM_LONG)
            .apply()
        if (isLong) resetCompletedSessions(c)
        return end
    }

    fun endBreak(c: Context) {
        sp(c).edit()
            .remove(KEY_BREAK_END)
            .remove(KEY_BREAK_MINUTES)
            .remove(KEY_BREAK_LONG)
            .apply()
    }

    fun isBreakAlarmRinging(c: Context): Boolean = sp(c).getBoolean(KEY_BREAK_ALARM_RINGING, false)

    fun breakAlarmMinutes(c: Context): Int = sp(c).getInt(KEY_BREAK_ALARM_MIN, 0)

    fun isBreakAlarmLong(c: Context): Boolean = sp(c).getBoolean(KEY_BREAK_ALARM_LONG, false)

    fun setBreakAlarmRinging(c: Context, ringing: Boolean, minutes: Int = 0, isLong: Boolean = false) {
        val editor = sp(c).edit()
        if (ringing) {
            editor.putBoolean(KEY_BREAK_ALARM_RINGING, true)
            editor.putBoolean(KEY_BREAK_ALARM_LONG, isLong)
            if (minutes > 0) editor.putInt(KEY_BREAK_ALARM_MIN, minutes.coerceAtLeast(1))
        } else {
            editor.remove(KEY_BREAK_ALARM_RINGING)
            editor.remove(KEY_BREAK_ALARM_MIN)
            editor.remove(KEY_BREAK_ALARM_LONG)
        }
        editor.apply()
    }

    fun alertedBreakEnd(c: Context): Long = sp(c).getLong(KEY_ALERTED_BREAK_END, 0L)

    fun markBreakEndAlerted(c: Context, endAt: Long) {
        if (endAt <= 0L) return
        sp(c).edit().putLong(KEY_ALERTED_BREAK_END, endAt).apply()
    }

    fun breakEndAlertPending(c: Context): Boolean {
        val end = getBreakEnd(c)
        if (end <= 0L) return false
        if (System.currentTimeMillis() < end) return false
        return alertedBreakEnd(c) != end
    }

    fun breakAlertWatch(c: Context): Boolean {
        val end = getBreakEnd(c)
        if (end <= 0L) return false
        return System.currentTimeMillis() < end || alertedBreakEnd(c) != end
    }

    /** يحجز إطلاق تنبيه نهاية الاستراحة بشكل ذري ويقفل الاستراحة. */
    @Synchronized
    fun claimAndEndBreakPlan(c: Context): Pair<Int, Boolean>? {
        val end = getBreakEnd(c)
        if (end <= 0L || System.currentTimeMillis() < end) return null
        if (alertedBreakEnd(c) == end) return null
        val mins = breakMinutes(c).coerceAtLeast(1)
        val isLong = isLongBreak(c)
        sp(c).edit()
            .putLong(KEY_ALERTED_BREAK_END, end)
            .putBoolean(KEY_BREAK_ALARM_LONG, isLong)
            .remove(KEY_BREAK_END)
            .remove(KEY_BREAK_MINUTES)
            .remove(KEY_BREAK_LONG)
            .apply()
        return mins to isLong
    }

    @Synchronized
    fun claimAndEndBreak(c: Context): Int? = claimAndEndBreakPlan(c)?.first

    fun completeSessionPendingBreak(c: Context): BreakPlan? {
        val length = getSessionMinutes(c)
        if (length <= 0 && getSessionEnd(c) <= 0L && pausedLeftMs(c) <= 0L) return null
        val minutes = length.coerceAtLeast(1)
        val task = sessionTask(c)
        val sid = sessionId(c).ifBlank { "s_${System.currentTimeMillis()}" }
        val now = System.currentTimeMillis()
        endSession(c)
        settleSession(c)
        HistoryStore.recordSession(c, sid, now, minutes, minutes, partial = false, task = task, taskDone = false)
        if (minutes >= ArchiveStore.MIN_SESSION_MINUTES) {
            try {
                ArchiveStore.recordSessionCompleted(
                    c,
                    sid,
                    minutes,
                    sessionWasClean(c, now, minutes),
                    fromFlow = false
                )
            } catch (_: Throwable) {
            }
        }
        if (task.isNotBlank()) setContinueTask(c, task)
        val done = noteCompletedSession(c)
        val isLong = done % SESSIONS_PER_LONG_BREAK == 0
        val breakLength = if (isLong) longBreakMinutesFor(minutes) else breakMinutesFor(minutes)
        sp(c).edit()
            .putInt(KEY_PENDING_BREAK_MINUTES, breakLength)
            .putBoolean(KEY_PENDING_BREAK_LONG, isLong)
            .putInt(KEY_PENDING_BREAK_SESSION, minutes)
            .putInt(KEY_PENDING_BREAK_DONE, done)
            .putLong(KEY_PENDING_BREAK_AT, now)
            .putString(KEY_PENDING_BREAK_TASK, task)
            .putString(KEY_PENDING_BREAK_SESSION_ID, sid)
            .putBoolean(KEY_PENDING_BREAK_TASK_DONE, false)
            .putBoolean(KEY_PENDING_BREAK_FROM_FLOW, false)
            .apply()
        return BreakPlan(breakLength, isLong, minutes, done)
    }

    @Synchronized
    fun claimAndCompleteSessionEnd(c: Context): BreakPlan? {
        val end = getSessionEnd(c)
        if (end <= 0L) return null
        val now = System.currentTimeMillis()
        if (now < end) return null
        if (alertedSessionEnd(c) == end) return null

        val s = sp(c)
        val extBase = s.getInt(KEY_SESSION_EXT_BASE_MINUTES, 0)
        val extDone = s.getInt(KEY_SESSION_EXT_DONE_COUNT, 0)
        val extTaskDone = s.getBoolean(KEY_SESSION_EXT_TASK_DONE, false)
        val extOrigDay = s.getString(KEY_SESSION_EXT_ORIG_DAY, "") ?: ""
        val isExtension = extBase > 0

        val rawMinutes = getSessionMinutes(c).coerceAtLeast(1)
        val pendingMinutes = s.getInt(KEY_SESSION_PENDING, 0).coerceAtLeast(0)
        val loggedMinutes = if (isExtension) {
            (extBase + pendingMinutes).coerceAtLeast(1)
        } else {
            rawMinutes
        }
        val task = s.getString(KEY_SESSION_TASK, "") ?: ""
        val sid = (s.getString(KEY_SESSION_ID, "") ?: "").ifBlank { "s_$end" }
        val today = dayKey()
        val sameExtDay = extOrigDay.isBlank() || extOrigDay == today
        val baseDone = if (s.getString(KEY_SESSIONS_DAY, "") == today) {
            s.getInt(KEY_SESSIONS_COUNT, 0)
        } else {
            0
        }
        val done = if (isExtension) {
            if (sameExtDay && extDone > 0) extDone else baseDone.coerceAtLeast(1)
        } else {
            baseDone + 1
        }
        val isLong = done % SESSIONS_PER_LONG_BREAK == 0
        val breakLength = if (isLong) longBreakMinutesFor(loggedMinutes) else breakMinutesFor(loggedMinutes)

        val editor = s.edit()
        val sameStatDay = s.getString(KEY_STAT_DAY, "") == today
        if (!sameStatDay) {
            editor
                .putString(KEY_STAT_DAY, today)
                .putInt(KEY_STAT_FOCUS, 0)
                .putInt(KEY_STAT_BLOCKS, 0)
                .putInt(KEY_STAT_PASSES, 0)
                .putInt(KEY_STAT_PASS_MINUTES, 0)
            val stale = dayKey(-HISTORY_DAYS - 1)
            for (field in listOf(DAY_FOCUS, DAY_BLOCKS, DAY_PASSES, DAY_PASS_MINUTES)) {
                editor.remove(dayStatKey(stale, field))
            }
            for (pkg in getBlockedPackages(c)) {
                val exp = s.getLong(KEY_EXPIRY_PREFIX + pkg, 0L)
                if (exp in 1L..now) {
                    editor.remove(KEY_EXPIRY_PREFIX + pkg)
                    editor.remove(KEY_EXPIRY_SET_PREFIX + pkg)
                    editor.remove(KEY_EXPIRY_MIN_PREFIX + pkg)
                }
            }
        }
        val endDay = dayKeyFor(end)
        val creditToday = endDay == today
        val curFocus = if (sameStatDay) s.getInt(KEY_STAT_FOCUS, 0) else 0
        val curBlocks = if (sameStatDay) s.getInt(KEY_STAT_BLOCKS, 0) else 0
        val curPasses = if (sameStatDay) s.getInt(KEY_STAT_PASSES, 0) else 0
        val curPassMin = if (sameStatDay) s.getInt(KEY_STAT_PASS_MINUTES, 0) else 0
        val newTodayFocus = if (creditToday) curFocus + pendingMinutes else curFocus
        if (pendingMinutes > 0) {
            if (creditToday) {
                editor
                    .putInt(KEY_STAT_FOCUS, newTodayFocus)
                    .putInt(dayStatKey(today, DAY_FOCUS), newTodayFocus)
                applyStreakToEditorIfQualified(s, editor, today, newTodayFocus)
            } else {
                val endDayNewFocus = s.getInt(dayStatKey(endDay, DAY_FOCUS), 0) + pendingMinutes
                editor.putInt(dayStatKey(endDay, DAY_FOCUS), endDayNewFocus)
                val lastStreakDay = s.getString(KEY_STREAK_LAST, "") ?: ""
                if (endDayNewFocus >= STREAK_MIN_MINUTES && (lastStreakDay.isBlank() || lastStreakDay < endDay)) {
                    applyStreakToEditorIfQualified(s, editor, endDay, endDayNewFocus)
                }
            }
        }

        editor
            .putLong(KEY_ALERTED_SESSION_END, end)
            .remove(KEY_SESSION_END)
            .remove(KEY_SESSION_MINUTES)
            .remove(KEY_SESSION_PAUSED_LEFT)
            .remove(KEY_SESSION_TASK)
            .remove(KEY_SESSION_ID)
            .remove(KEY_SESSION_EXT_BASE_MINUTES)
            .remove(KEY_SESSION_EXT_DONE_COUNT)
            .remove(KEY_SESSION_EXT_TASK_DONE)
            .remove(KEY_SESSION_EXT_ORIG_DAY)
            .putInt(KEY_SESSION_PENDING, 0)
            .putString(KEY_SESSIONS_DAY, today)
            .putInt(KEY_SESSIONS_COUNT, done)
            .putInt(KEY_PENDING_BREAK_MINUTES, breakLength)
            .putBoolean(KEY_PENDING_BREAK_LONG, isLong)
            .putInt(KEY_PENDING_BREAK_SESSION, loggedMinutes)
            .putInt(KEY_PENDING_BREAK_DONE, done)
            .putLong(KEY_PENDING_BREAK_AT, now)
            .putString(KEY_PENDING_BREAK_TASK, task)
            .putString(KEY_PENDING_BREAK_SESSION_ID, sid)
            .putBoolean(KEY_PENDING_BREAK_TASK_DONE, if (isExtension) extTaskDone else false)
            .putBoolean(KEY_PENDING_BREAK_FROM_FLOW, false)
        // Preserve the user's base preset duration when extending a finished session.
        if (!isExtension) {
            editor.putInt(KEY_LAST_SESSION_MINUTES, rawMinutes)
        }
        if (task.isNotBlank() && !(isExtension && extTaskDone)) {
            editor.putString(KEY_CONTINUE_TASK, task)
        }
        editor.apply()

        if (creditToday) {
            HistoryStore.syncDay(c, today, newTodayFocus, curBlocks, curPasses, curPassMin)
        } else if (pendingMinutes > 0) {
            HistoryStore.addFocusToDay(c, endDay, pendingMinutes)
        }
        if (isExtension) {
            val baseDay = s.getString(KEY_EXT_BASE_DAY, "") ?: ""
            if (baseDay.isNotBlank() && baseDay != endDay && pendingMinutes > 0) {
                HistoryStore.recordSession(
                    c, "${sid}_x$end", end, pendingMinutes, pendingMinutes,
                    partial = false, task = task, taskDone = extTaskDone
                )
            } else {
                HistoryStore.extendSession(c, sid, loggedMinutes, loggedMinutes, partial = false)
            }
        } else {
            HistoryStore.recordSession(c, sid, end, loggedMinutes, loggedMinutes, partial = false, task = task, taskDone = false)
            s.edit().putString(KEY_EXT_BASE_DAY, endDay).apply()
        }

        try {
            // One stamp per session id: 15m + 5m earns one stamp; 25m + 20m does not mint a second.
            if (loggedMinutes >= ArchiveStore.MIN_SESSION_MINUTES) {
                ArchiveStore.recordSessionCompleted(
                    c,
                    sid,
                    loggedMinutes,
                    sessionWasClean(c, end, loggedMinutes),
                    fromFlow = false
                )
            }
        } catch (_: Throwable) {
        }

        return BreakPlan(breakLength, isLong, loggedMinutes, done)
    }

    /**
     * Resumes a just-completed countdown session for +5m (default) while keeping blocked apps locked.
     * Does NOT overwrite KEY_LAST_SESSION_MINUTES and does NOT increment completedSessionsToday.
     */
    @Synchronized
    fun extendCompletedSession(c: Context, extraMinutes: Int = 5): Long {
        if (pendingBreakPlan(c) == null || isPendingBreakFromFlow(c)) return 0L
        val s = sp(c)
        val safeExtra = extraMinutes.coerceIn(1, 60)
        val baseLoggedMin = s.getInt(KEY_PENDING_BREAK_SESSION, 0).coerceAtLeast(1)
        val prevDone = s.getInt(KEY_PENDING_BREAK_DONE, 1).coerceAtLeast(1)
        val task = s.getString(KEY_PENDING_BREAK_TASK, "") ?: ""
        val taskDone = s.getBoolean(KEY_PENDING_BREAK_TASK_DONE, false)
        val origAtMs = s.getLong(KEY_PENDING_BREAK_AT, System.currentTimeMillis())
        val origDay = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(java.util.Date(origAtMs))
        val sid = (s.getString(KEY_PENDING_BREAK_SESSION_ID, "") ?: "").ifBlank { "s_${System.currentTimeMillis()}" }
        val newTotal = (baseLoggedMin + safeExtra).coerceAtMost(MAX_EXTENDED_SESSION_MINUTES)
        val addedMin = newTotal - baseLoggedMin
        if (addedMin <= 0) return 0L
        val newEnd = System.currentTimeMillis() + addedMin * 60_000L

        val editor = s.edit()
        for (pkg in getBlockedPackages(c)) {
            editor.remove(KEY_EXPIRY_PREFIX + pkg)
            editor.remove(KEY_EXPIRY_SET_PREFIX + pkg)
            editor.remove(KEY_EXPIRY_MIN_PREFIX + pkg)
        }
        editor
            .remove(KEY_SESSION_PAUSED_LEFT)
            .remove(KEY_SESSION_FLOW)
            .remove(KEY_SESSION_START_AT)
            .remove(KEY_SESSION_PAUSED_ELAPSED)
            .remove(KEY_ALERTED_SESSION_END)
            .remove(KEY_PENDING_BREAK_MINUTES)
            .remove(KEY_PENDING_BREAK_LONG)
            .remove(KEY_PENDING_BREAK_SESSION)
            .remove(KEY_PENDING_BREAK_DONE)
            .remove(KEY_PENDING_BREAK_AT)
            .remove(KEY_PENDING_BREAK_TASK)
            .remove(KEY_PENDING_BREAK_SESSION_ID)
            .remove(KEY_PENDING_BREAK_TASK_DONE)
            .remove(KEY_PENDING_BREAK_FROM_FLOW)
            .putLong(KEY_SESSION_END, newEnd)
            .putInt(KEY_SESSION_MINUTES, newTotal)
            .putInt(KEY_SESSION_PENDING, addedMin)
            .putString(KEY_SESSION_ID, sid)
            .putString(KEY_SESSION_TASK, task)
            .putInt(KEY_SESSION_EXT_BASE_MINUTES, baseLoggedMin)
            .putInt(KEY_SESSION_EXT_DONE_COUNT, prevDone)
            .putBoolean(KEY_SESSION_EXT_TASK_DONE, taskDone)
            .putString(KEY_SESSION_EXT_ORIG_DAY, origDay)
            .apply()
        return newEnd
    }

    fun isPendingBreakFromFlow(c: Context): Boolean = sp(c).getBoolean(KEY_PENDING_BREAK_FROM_FLOW, false)

    /** الاستراحة اللي مستنية موافقة المستخدم، أو null لو مفيش. */
    fun pendingBreakPlan(c: Context): BreakPlan? {
        val s = sp(c)
        val minutes = s.getInt(KEY_PENDING_BREAK_MINUTES, 0)
        if (minutes <= 0) return null
        val setAt = s.getLong(KEY_PENDING_BREAK_AT, 0L)
        if (setAt <= 0L || System.currentTimeMillis() - setAt > PENDING_BREAK_TTL_MS) {
            // الاستراحة المعلّقة عدّى عليها أكتر من ٣ ساعات: مفاتيحها بتتشال بدل ما تفضل سايبة.
            if (setAt > 0L) {
                s.edit()
                    .remove(KEY_PENDING_BREAK_MINUTES)
                    .remove(KEY_PENDING_BREAK_LONG)
                    .remove(KEY_PENDING_BREAK_SESSION)
                    .remove(KEY_PENDING_BREAK_DONE)
                    .remove(KEY_PENDING_BREAK_AT)
                    .remove(KEY_PENDING_BREAK_TASK)
                    .remove(KEY_PENDING_BREAK_SESSION_ID)
                    .remove(KEY_PENDING_BREAK_TASK_DONE)
                    .remove(KEY_PENDING_BREAK_FROM_FLOW)
                    .apply()
            }
            return null
        }
        return BreakPlan(
            minutes,
            s.getBoolean(KEY_PENDING_BREAK_LONG, false),
            s.getInt(KEY_PENDING_BREAK_SESSION, 0),
            s.getInt(KEY_PENDING_BREAK_DONE, 0)
        )
    }

    fun pendingBreakTask(c: Context): String = sp(c).getString(KEY_PENDING_BREAK_TASK, "") ?: ""

    fun pendingBreakSessionId(c: Context): String = sp(c).getString(KEY_PENDING_BREAK_SESSION_ID, "") ?: ""

    fun isPendingBreakTaskDone(c: Context): Boolean = sp(c).getBoolean(KEY_PENDING_BREAK_TASK_DONE, false)

    fun setPendingBreakTaskDone(c: Context, done: Boolean) {
        val sid = pendingBreakSessionId(c)
        val task = pendingBreakTask(c)
        sp(c).edit().putBoolean(KEY_PENDING_BREAK_TASK_DONE, done).apply()
        if (sid.isNotBlank()) {
            HistoryStore.updateSessionTaskDone(c, sid, done)
            ArchiveStore.refreshPendingBreakGrade(c, sid)
        }
        if (done) {
            setContinueTask(c, "")
            clearActiveCueLine(c)
        } else if (task.isNotBlank()) {
            setContinueTask(c, task)
        }
    }

    fun clearPendingBreak(c: Context) {
        sp(c).edit()
            .remove(KEY_PENDING_BREAK_MINUTES)
            .remove(KEY_PENDING_BREAK_LONG)
            .remove(KEY_PENDING_BREAK_SESSION)
            .remove(KEY_PENDING_BREAK_DONE)
            .remove(KEY_PENDING_BREAK_AT)
            .remove(KEY_PENDING_BREAK_TASK)
            .remove(KEY_PENDING_BREAK_SESSION_ID)
            .remove(KEY_PENDING_BREAK_TASK_DONE)
            .remove(KEY_PENDING_BREAK_FROM_FLOW)
            .apply()
    }

    /** رقم نسخة نص إشعار نهاية الجلسة (0 لحد count-1)، وبيقدّم العدّاد كل مرة. */
    fun nextSessionEndNotificationVariant(c: Context, count: Int): Int {
        if (count <= 0) return 0
        val s = sp(c)
        val next = (s.getInt(KEY_NOTIF_VARIANT, 0) % count + count) % count
        s.edit().putInt(KEY_NOTIF_VARIANT, (next + 1) % count).apply()
        return next
    }

    // ---------- تنبيه آخر الجلسة ----------

    fun alertedSessionEnd(c: Context): Long = sp(c).getLong(KEY_ALERTED_SESSION_END, 0L)

    fun markSessionEndAlerted(c: Context, endAt: Long) {
        if (endAt <= 0L) return
        sp(c).edit().putLong(KEY_ALERTED_SESSION_END, endAt).apply()
    }

    fun sessionEndAlertPending(c: Context): Boolean {
        val end = getSessionEnd(c)
        if (end <= 0L) return false
        if (System.currentTimeMillis() < end) return false
        return alertedSessionEnd(c) != end
    }

    // ---------- صوت الجلسة المحيطي ----------

    fun sessionSound(c: Context): String = sp(c).getString(KEY_SESSION_SOUND, "off") ?: "off"

    fun setSessionSound(c: Context, sound: String) {
        sp(c).edit().putString(KEY_SESSION_SOUND, sound).apply()
    }

    fun soundVolume(c: Context): Float = sp(c).getFloat(KEY_SOUND_VOLUME, 0.6f).coerceIn(0.05f, 1.0f)

    fun setSoundVolume(c: Context, volume: Float) {
        sp(c).edit().putFloat(KEY_SOUND_VOLUME, volume.coerceIn(0.05f, 1.0f)).apply()
    }

    fun soundCustomUri(c: Context): String = sp(c).getString(KEY_SOUND_CUSTOM_URI, "") ?: ""

    fun soundCustomName(c: Context): String = sp(c).getString(KEY_SOUND_CUSTOM_NAME, "") ?: ""

    fun setSoundCustom(c: Context, uri: String, name: String) {
        sp(c).edit()
            .putString(KEY_SOUND_CUSTOM_URI, uri.trim())
            .putString(KEY_SOUND_CUSTOM_NAME, name.trim())
            .apply()
    }

    fun clearSoundCustom(c: Context) {
        val editor = sp(c).edit()
            .remove(KEY_SOUND_CUSTOM_URI)
            .remove(KEY_SOUND_CUSTOM_NAME)
        if (sessionSound(c) == "custom") {
            editor.putString(KEY_SESSION_SOUND, "off")
        }
        editor.apply()
    }

    // ---------- عدم الإزعاج التلقائي ----------

    fun isDndSyncEnabled(c: Context): Boolean = sp(c).getBoolean(KEY_DND_SYNC, false)

    fun setDndSyncEnabled(c: Context, enabled: Boolean) {
        sp(c).edit().putBoolean(KEY_DND_SYNC, enabled).apply()
    }

    fun isDndSetByApp(c: Context): Boolean = sp(c).getBoolean(KEY_DND_SET_BY_APP, false)

    fun getDndPrevFilter(c: Context): Int = sp(c).getInt(KEY_DND_PREV_FILTER, -1)

    fun markDndApplied(c: Context, prevFilter: Int) {
        sp(c).edit()
            .putBoolean(KEY_DND_SET_BY_APP, true)
            .putInt(KEY_DND_PREV_FILTER, prevFilter)
            .apply()
    }

    fun clearDndApplied(c: Context) {
        sp(c).edit()
            .putBoolean(KEY_DND_SET_BY_APP, false)
            .remove(KEY_DND_PREV_FILTER)
            .apply()
    }

    // ---------- وقفة التنفس وتصعيد الحجز الهادئ ----------

    fun isBreathPauseEnabled(c: Context): Boolean = sp(c).getBoolean(KEY_BREATH_PAUSE, true)

    fun setBreathPauseEnabled(c: Context, enabled: Boolean) {
        sp(c).edit().putBoolean(KEY_BREATH_PAUSE, enabled).apply()
    }

    fun baseHoldMinutes(c: Context): Int = sp(c).getInt(KEY_BASE_HOLD_MIN, 5).coerceIn(1, 15)

    fun setBaseHoldMinutes(c: Context, minutes: Int) {
        sp(c).edit().putInt(KEY_BASE_HOLD_MIN, minutes.coerceIn(1, 15)).apply()
    }

    /**
     * يسجّل رفضًا جديدًا للتطبيق: أول رفضين في ساعة = المدة الأساسية (5 د)،
     * ومن التالت في نفس الساعة تتصاعد لضعف المدة بسقف 15 دقيقة (10 د لو الأساسية 5).
     */
    fun recordDenialAndGetHoldMinutes(c: Context, pkg: String): Int {
        val base = baseHoldMinutes(c)
        if (pkg.isBlank()) return base
        val s = sp(c)
        val now = System.currentTimeMillis()
        val raw = s.getString(KEY_DENIALS_PREFIX + pkg, "") ?: ""
        val kept = raw.split(",")
            .mapNotNull { it.toLongOrNull() }
            .filter { now - it in 0..DENIAL_WINDOW_MS }
            .toMutableList()
        kept.add(now)
        s.edit().putString(KEY_DENIALS_PREFIX + pkg, kept.joinToString(",")).apply()
        return if (kept.size >= 3) (base * 2).coerceAtMost(MAX_ESCALATED_HOLD_MIN) else base
    }

    fun clearDenials(c: Context, pkg: String) {
        if (pkg.isBlank()) return
        sp(c).edit().remove(KEY_DENIALS_PREFIX + pkg).apply()
    }

    // ---------- قوالب الجلسات المفضلة (بدون مجموعات تطبيقات) ----------

    fun isSessionStrict(c: Context): Boolean = sp(c).getBoolean(KEY_SESSION_STRICT, false)
    fun setSessionStrict(c: Context, strict: Boolean) { sp(c).edit().putBoolean(KEY_SESSION_STRICT, strict).apply() }
    fun strictPausesUsed(c: Context): Int = sp(c).getInt(KEY_STRICT_PAUSES_USED, 0)

    fun flowHorizonMin(c: Context): Int = sp(c).getInt(KEY_FLOW_HORIZON_MIN, 0)
    fun setFlowHorizonMin(c: Context, mins: Int) {
        sp(c).edit().putInt(KEY_FLOW_HORIZON_MIN, mins.coerceAtLeast(0)).putBoolean(KEY_FLOW_HORIZON_FIRED, false).apply()
    }
    fun isFlowHorizonFired(c: Context): Boolean = sp(c).getBoolean(KEY_FLOW_HORIZON_FIRED, false)
    fun markFlowHorizonFired(c: Context) { sp(c).edit().putBoolean(KEY_FLOW_HORIZON_FIRED, true).apply() }

    fun pauseNudgeMinutes(c: Context): Int = sp(c).getInt(KEY_PAUSE_NUDGE_MIN, 15).coerceIn(5, 60)
    fun setPauseNudgeMinutes(c: Context, mins: Int) {
        sp(c).edit().putInt(KEY_PAUSE_NUDGE_MIN, mins.coerceIn(5, 60)).apply()
    }

    fun isBiometricGuardEnabled(c: Context): Boolean = sp(c).getBoolean(KEY_BIOMETRIC_GUARD, false)
    fun setBiometricGuardEnabled(c: Context, enabled: Boolean) {
        sp(c).edit().putBoolean(KEY_BIOMETRIC_GUARD, enabled).apply()
    }

    // F01: Parked thoughts scratchpad
    fun parkedThoughts(c: Context): List<String> {
        val raw = sp(c).getString(KEY_THOUGHT_PAD, "") ?: ""
        if (raw.isBlank()) return emptyList()
        return try {
            val arr = JSONArray(raw)
            (0 until arr.length()).mapNotNull { arr.optString(it, "").trim().takeIf(String::isNotEmpty) }
        } catch (_: Throwable) {
            emptyList()
        }
    }

    fun addParkedThought(c: Context, text: String) {
        val clean = text.trim().take(140)
        if (clean.isEmpty()) return
        val list = parkedThoughts(c).toMutableList()
        list.add(clean)
        while (list.size > 20) list.removeAt(0)
        val arr = JSONArray()
        list.forEach { arr.put(it) }
        sp(c).edit().putString(KEY_THOUGHT_PAD, arr.toString()).apply()
    }

    fun removeParkedThoughtAt(c: Context, index: Int) {
        val list = parkedThoughts(c).toMutableList()
        if (index !in list.indices) return
        list.removeAt(index)
        val arr = JSONArray()
        list.forEach { arr.put(it) }
        sp(c).edit().putString(KEY_THOUGHT_PAD, arr.toString()).apply()
    }

    fun clearParkedThoughts(c: Context) { sp(c).edit().remove(KEY_THOUGHT_PAD).apply() }

    // F07: Per-app friction profile
    fun appFriction(c: Context, pkg: String): AppFriction {
        if (pkg.isBlank()) return AppFriction.STANDARD
        val raw = sp(c).getString(KEY_APP_FRICTION_PREFIX + pkg, AppFriction.STANDARD.key)
        return AppFriction.fromKey(raw)
    }

    fun setAppFriction(c: Context, pkg: String, tier: AppFriction) {
        if (pkg.isBlank()) return
        sp(c).edit().putString(KEY_APP_FRICTION_PREFIX + pkg, tier.key).apply()
    }

    // F03: Scheduled Guard Windows (2 calm slots, disabled by default)
    fun guardWindows(c: Context): List<GuardWindow> {
        val defaults = listOf(
            GuardWindow(false, 23, 30, 5, 30, "Sleep Curfew"),
            GuardWindow(false, 6, 0, 8, 30, "Morning Deep")
        )
        val raw = sp(c).getString(KEY_GUARD_WINDOWS, "") ?: ""
        if (raw.isBlank()) return defaults
        return try {
            val arr = JSONArray(raw)
            val out = ArrayList<GuardWindow>(2)
            for (i in 0 until 2) {
                val o = arr.optJSONObject(i)
                if (o == null) {
                    out.add(defaults[i])
                } else {
                    out.add(
                        GuardWindow(
                            enabled = o.optBoolean("on", false),
                            startHour = o.optInt("sh", defaults[i].startHour).coerceIn(0, 23),
                            startMin = o.optInt("sm", defaults[i].startMin).coerceIn(0, 59),
                            endHour = o.optInt("eh", defaults[i].endHour).coerceIn(0, 23),
                            endMin = o.optInt("em", defaults[i].endMin).coerceIn(0, 59),
                            label = o.optString("lbl", defaults[i].label).ifBlank { defaults[i].label }
                        )
                    )
                }
            }
            out
        } catch (_: Throwable) {
            defaults
        }
    }

    fun saveGuardWindows(c: Context, windows: List<GuardWindow>) {
        val arr = JSONArray()
        for (w in windows.take(2)) {
            arr.put(JSONObject().apply {
                put("on", w.enabled); put("sh", w.startHour); put("sm", w.startMin)
                put("eh", w.endHour); put("em", w.endMin); put("lbl", w.label)
            })
        }
        sp(c).edit().putString(KEY_GUARD_WINDOWS, arr.toString()).apply()
    }

    fun activeGuardWindowNow(c: Context): GuardWindow? {
        val cal = Calendar.getInstance()
        val nowMin = cal.get(Calendar.HOUR_OF_DAY) * 60 + cal.get(Calendar.MINUTE)
        for (w in guardWindows(c)) {
            if (!w.enabled) continue
            val start = w.startHour * 60 + w.startMin
            val end = w.endHour * 60 + w.endMin
            val inside = if (start == end) true
            else if (start < end) nowMin in start until end
            else (nowMin >= start || nowMin < end)
            if (inside) return w
        }
        return null
    }

    fun getTemplates(c: Context): List<SessionTemplate> {
        val raw = sp(c).getString(KEY_TEMPLATES, "") ?: ""
        if (raw.isBlank()) return emptyList()
        return try {
            val arr = JSONArray(raw)
            val out = ArrayList<SessionTemplate>(arr.length())
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val id = obj.optString("id", "").ifBlank { "tpl_$i" }
                val name = obj.optString("name", "").trim()
                val minutes = obj.optInt("min", 25).coerceIn(1, MAX_SESSION_MINUTES)
                val isFlow = obj.optBoolean("flow", false)
                val scene = obj.optString("scene", if (isFlow) "guilloche" else "mist")
                val sound = obj.optString("sound", "off")
                val task = obj.optString("task", "")
                val strict = obj.optBoolean("strict", false)
                val horizon = obj.optInt("horizon", 0).coerceAtLeast(0)
                if (name.isNotBlank()) {
                    out.add(SessionTemplate(id, name, minutes, scene, sound, task, isFlow, strict, horizon))
                }
            }
            out
        } catch (_: Throwable) {
            emptyList()
        }
    }

    fun saveTemplates(c: Context, templates: List<SessionTemplate>) {
        val arr = JSONArray()
        for (t in templates) {
            arr.put(
                JSONObject().apply {
                    put("id", t.id)
                    put("name", t.name.trim())
                    put("min", t.minutes.coerceIn(1, MAX_SESSION_MINUTES))
                    put("scene", t.sceneStyle)
                    put("sound", t.soundKey)
                    put("task", t.task.trim())
                    put("flow", t.isFlow)
                    put("strict", t.strictMode)
                    put("horizon", t.softHorizonMin.coerceAtLeast(0))
                }
            )
        }
        sp(c).edit().putString(KEY_TEMPLATES, arr.toString()).apply()
    }

    fun lastPresetId(c: Context, isFlow: Boolean): String? {
        val key = if (isFlow) KEY_LAST_FLOW_PRESET_ID else KEY_LAST_CD_PRESET_ID
        return sp(c).getString(key, null)?.takeIf { it.isNotBlank() }
    }

    fun setLastPresetId(c: Context, isFlow: Boolean, id: String?) {
        val key = if (isFlow) KEY_LAST_FLOW_PRESET_ID else KEY_LAST_CD_PRESET_ID
        val editor = sp(c).edit()
        if (id.isNullOrBlank()) editor.remove(key) else editor.putString(key, id.trim())
        editor.apply()
    }

    /** في جلسة شغالة أو استراحة أو مستنية تنبيه — الخدمة بتفضل صاحية عليها. */
    fun sessionAlertWatch(c: Context): Boolean {
        val end = getSessionEnd(c)
        val sessionWatch = end > 0L && (System.currentTimeMillis() < end || alertedSessionEnd(c) != end)
        return sessionWatch || breakAlertWatch(c)
    }

    // ---------- دليل الأذونات ----------

    fun permissionRecapShown(c: Context): Boolean = sp(c).getBoolean(KEY_PERMISSION_RECAP, false)

    fun setPermissionRecapShown(c: Context, shown: Boolean) {
        sp(c).edit().putBoolean(KEY_PERMISSION_RECAP, shown).apply()
    }

    // ---------- أرقام اليوم والسلسلة ----------

    fun dailyGoalMinutes(c: Context): Int = sp(c).getInt(KEY_DAILY_GOAL, 120)

    fun setDailyGoalMinutes(c: Context, minutes: Int) {
        if (minutes <= 0) return
        sp(c).edit().putInt(KEY_DAILY_GOAL, minutes).apply()
    }

    @Synchronized
    private fun rollDay(c: Context) {
        val s = sp(c)
        val today = dayKey()
        if (s.getString(KEY_STAT_DAY, "") != today) {
            val editor = s.edit()
                .putString(KEY_STAT_DAY, today)
                .putInt(KEY_STAT_FOCUS, 0)
                .putInt(KEY_STAT_BLOCKS, 0)
                .putInt(KEY_STAT_PASSES, 0)
                .putInt(KEY_STAT_PASS_MINUTES, 0)
            val stale = dayKey(-HISTORY_DAYS - 1)
            for (field in listOf(DAY_FOCUS, DAY_BLOCKS, DAY_PASSES, DAY_PASS_MINUTES)) {
                editor.remove(dayStatKey(stale, field))
            }
            val now = System.currentTimeMillis()
            for (pkg in getBlockedPackages(c)) {
                val exp = s.getLong(KEY_EXPIRY_PREFIX + pkg, 0L)
                if (exp in 1L..now) {
                    editor.remove(KEY_EXPIRY_PREFIX + pkg)
                    editor.remove(KEY_EXPIRY_SET_PREFIX + pkg)
                    editor.remove(KEY_EXPIRY_MIN_PREFIX + pkg)
                }
            }
            editor.apply()
        }
    }

    fun focusMinutesToday(c: Context): Int {
        rollDay(c)
        return sp(c).getInt(KEY_STAT_FOCUS, 0)
    }

    fun blocksToday(c: Context): Int {
        rollDay(c)
        return sp(c).getInt(KEY_STAT_BLOCKS, 0)
    }

    fun passesToday(c: Context): Int {
        rollDay(c)
        return sp(c).getInt(KEY_STAT_PASSES, 0)
    }

    fun passMinutesToday(c: Context): Int {
        rollDay(c)
        return sp(c).getInt(KEY_STAT_PASS_MINUTES, 0)
    }

    @Synchronized
    fun addFocusMinutes(c: Context, minutes: Int) {
        if (minutes <= 0) return
        rollDay(c)
        val s = sp(c)
        val today = dayKey()
        val total = s.getInt(KEY_STAT_FOCUS, 0) + minutes
        s.edit()
            .putInt(KEY_STAT_FOCUS, total)
            .putInt(dayStatKey(today, DAY_FOCUS), total)
            .apply()
        HistoryStore.syncDay(c, today, total, s.getInt(KEY_STAT_BLOCKS, 0), s.getInt(KEY_STAT_PASSES, 0), s.getInt(KEY_STAT_PASS_MINUTES, 0))
        if (total >= STREAK_MIN_MINUTES) {
            val editor = s.edit()
            applyStreakToEditorIfQualified(s, editor, today, total)
            editor.apply()
        }
    }

    @Synchronized
    fun noteBlock(c: Context) {
        rollDay(c)
        val s = sp(c)
        val today = dayKey()
        val total = s.getInt(KEY_STAT_BLOCKS, 0) + 1
        s.edit()
            .putInt(KEY_STAT_BLOCKS, total)
            .putInt(dayStatKey(today, DAY_BLOCKS), total)
            .apply()
        HistoryStore.syncDay(c, today, s.getInt(KEY_STAT_FOCUS, 0), total, s.getInt(KEY_STAT_PASSES, 0), s.getInt(KEY_STAT_PASS_MINUTES, 0))
    }

    @Synchronized
    fun notePass(c: Context, minutes: Int) {
        rollDay(c)
        val s = sp(c)
        val today = dayKey()
        val passes = s.getInt(KEY_STAT_PASSES, 0) + 1
        val passMinutes = s.getInt(KEY_STAT_PASS_MINUTES, 0) + minutes
        s.edit()
            .putInt(KEY_STAT_PASSES, passes)
            .putInt(KEY_STAT_PASS_MINUTES, passMinutes)
            .putInt(dayStatKey(today, DAY_PASSES), passes)
            .putInt(dayStatKey(today, DAY_PASS_MINUTES), passMinutes)
            .apply()
        HistoryStore.syncDay(c, today, s.getInt(KEY_STAT_FOCUS, 0), s.getInt(KEY_STAT_BLOCKS, 0), passes, passMinutes)
    }

    /** قراءة خام لآخر ٧ أيام بدون استدعاء HistoryStore (تُستخدم أثناء الترحيل الأول فقط). */
    internal fun last7DaysRaw(c: Context): List<DayStats> {
        val s = sp(c)
        val out = ArrayList<DayStats>(HISTORY_DAYS)
        for (offset in -(HISTORY_DAYS - 1)..0) {
            val date = dayKey(offset)
            var focus = s.getInt(dayStatKey(date, DAY_FOCUS), 0)
            var blocks = s.getInt(dayStatKey(date, DAY_BLOCKS), 0)
            var passes = s.getInt(dayStatKey(date, DAY_PASSES), 0)
            var passMinutes = s.getInt(dayStatKey(date, DAY_PASS_MINUTES), 0)
            if (offset == 0 && s.getString(KEY_STAT_DAY, "") == date) {
                focus = maxOf(focus, s.getInt(KEY_STAT_FOCUS, 0))
                blocks = maxOf(blocks, s.getInt(KEY_STAT_BLOCKS, 0))
                passes = maxOf(passes, s.getInt(KEY_STAT_PASSES, 0))
                passMinutes = maxOf(passMinutes, s.getInt(KEY_STAT_PASS_MINUTES, 0))
            }
            out.add(DayStats(date, focus, blocks, passes, passMinutes))
        }
        return out
    }

    @Synchronized
    fun last7Days(c: Context): List<DayStats> {
        rollDay(c)
        return last7DaysRaw(c)
    }

    @Synchronized
    fun syncLast7DaysFromDaysJson(c: Context, daysObj: JSONObject) {
        val s = sp(c)
        val editor = s.edit()
        val today = dayKey()
        for (offset in -(HISTORY_DAYS - 1)..0) {
            val date = dayKey(offset)
            val obj = daysObj.optJSONObject(date)
            val f = obj?.optInt("f", 0)?.coerceAtLeast(0) ?: 0
            val b = obj?.optInt("b", 0)?.coerceAtLeast(0) ?: 0
            val p = obj?.optInt("p", 0)?.coerceAtLeast(0) ?: 0
            val pm = obj?.optInt("pm", 0)?.coerceAtLeast(0) ?: 0
            editor.putInt(dayStatKey(date, DAY_FOCUS), f)
            editor.putInt(dayStatKey(date, DAY_BLOCKS), b)
            editor.putInt(dayStatKey(date, DAY_PASSES), p)
            editor.putInt(dayStatKey(date, DAY_PASS_MINUTES), pm)
            if (date == today) {
                val curF = if (s.getString(KEY_STAT_DAY, "") == today) s.getInt(KEY_STAT_FOCUS, 0) else 0
                val curB = if (s.getString(KEY_STAT_DAY, "") == today) s.getInt(KEY_STAT_BLOCKS, 0) else 0
                val curP = if (s.getString(KEY_STAT_DAY, "") == today) s.getInt(KEY_STAT_PASSES, 0) else 0
                val curPm = if (s.getString(KEY_STAT_DAY, "") == today) s.getInt(KEY_STAT_PASS_MINUTES, 0) else 0
                val finalF = maxOf(curF, f)
                val finalB = maxOf(curB, b)
                val finalP = maxOf(curP, p)
                val finalPm = maxOf(curPm, pm)
                editor.putString(KEY_STAT_DAY, today)
                editor.putInt(KEY_STAT_FOCUS, finalF)
                editor.putInt(KEY_STAT_BLOCKS, finalB)
                editor.putInt(KEY_STAT_PASSES, finalP)
                editor.putInt(KEY_STAT_PASS_MINUTES, finalPm)
                editor.putInt(dayStatKey(today, DAY_FOCUS), finalF)
                editor.putInt(dayStatKey(today, DAY_BLOCKS), finalB)
                editor.putInt(dayStatKey(today, DAY_PASSES), finalP)
                editor.putInt(dayStatKey(today, DAY_PASS_MINUTES), finalPm)
            }
        }
        editor.apply()
    }

    private fun currentWeekKey(c: Context? = null): String {
        val start = if (c != null) weekStartDay(c) else Calendar.SATURDAY
        val cal = Calendar.getInstance().apply {
            firstDayOfWeek = start
            minimalDaysInFirstWeek = 4
        }
        return "${cal.weekYear}-W${cal.get(Calendar.WEEK_OF_YEAR)}"
    }

    private fun daysBetweenKeys(older: String, newer: String): Int {
        if (older.isBlank() || newer.isBlank()) return 999
        val fmt = SimpleDateFormat("yyyy-MM-dd", Locale.US)
        return try {
            val d1 = fmt.parse(older) ?: return 999
            val d2 = fmt.parse(newer) ?: return 999
            val c1 = Calendar.getInstance().apply {
                time = d1
                set(Calendar.HOUR_OF_DAY, 12)
                set(Calendar.MINUTE, 0)
                set(Calendar.SECOND, 0)
                set(Calendar.MILLISECOND, 0)
            }
            val c2 = Calendar.getInstance().apply {
                time = d2
                set(Calendar.HOUR_OF_DAY, 12)
                set(Calendar.MINUTE, 0)
                set(Calendar.SECOND, 0)
                set(Calendar.MILLISECOND, 0)
            }
            Math.round((c2.timeInMillis - c1.timeInMillis) / 86_400_000.0).toInt()
        } catch (_: Throwable) {
            999
        }
    }

    fun isRestShieldReady(c: Context): Boolean =
        sp(c).getString(KEY_STREAK_GRACE_WEEK, "") != currentWeekKey(c)

    /** اليوم اللي اتستهلك فيه درع الراحة، بصيغة yyyy-MM-dd، أو نص فاضي لو مااتستهلكش. */
    fun restShieldUsedDate(c: Context): String =
        sp(c).getString(KEY_REST_SHIELD_USED_DATE, "") ?: ""

    /** كل الأيام اللي اتستهلك فيها درع الراحة. */
    fun restShieldUsedDates(c: Context): Set<String> {
        val s = sp(c)
        val set = s.getStringSet(KEY_REST_SHIELD_DATES, emptySet()) ?: emptySet()
        val single = s.getString(KEY_REST_SHIELD_USED_DATE, "") ?: ""
        return if (single.isBlank()) set.toSet() else (set + single)
    }

    fun streakCount(c: Context): Int {
        val s = sp(c)
        val last = s.getString(KEY_STREAK_LAST, "") ?: ""
        val count = s.getInt(KEY_STREAK_COUNT, 0)
        if (last.isBlank() || count <= 0) return 0
        val diff = daysBetweenKeys(last, dayKey())
        return when {
            diff <= 1 -> count
            diff == 2 && s.getString(KEY_STREAK_GRACE_WEEK, "") != currentWeekKey(c) -> count
            else -> 0
        }
    }

    fun bestStreakCount(c: Context): Int {
        val s = sp(c)
        return maxOf(s.getInt(KEY_BEST_STREAK, 0), streakCount(c))
    }

    private fun applyStreakToEditorIfQualified(
        s: SharedPreferences,
        editor: SharedPreferences.Editor,
        today: String,
        todayFocusMinutes: Int
    ) {
        if (todayFocusMinutes < STREAK_MIN_MINUTES) return
        val last = s.getString(KEY_STREAK_LAST, "") ?: ""
        if (last == today) return
        val count = s.getInt(KEY_STREAK_COUNT, 0)
        val diff = if (last.isBlank()) 999 else daysBetweenKeys(last, today)
        val storedStart = s.getInt(KEY_WEEK_START, Calendar.SATURDAY).let {
            if (it == Calendar.SATURDAY || it == Calendar.SUNDAY || it == Calendar.MONDAY) it else Calendar.SATURDAY
        }
        val cal = Calendar.getInstance().apply {
            firstDayOfWeek = storedStart
            minimalDaysInFirstWeek = 4
        }
        val week = "${cal.weekYear}-W${cal.get(Calendar.WEEK_OF_YEAR)}"
        val graceReady = s.getString(KEY_STREAK_GRACE_WEEK, "") != week
        val next = when {
            diff == 1 -> count + 1
            diff == 2 && graceReady -> {
                editor.putString(KEY_STREAK_GRACE_WEEK, week)
                editor.putString(KEY_REST_SHIELD_USED_DATE, today)
                val used = (s.getStringSet(KEY_REST_SHIELD_DATES, emptySet()) ?: emptySet()).toMutableSet()
                used.add(today)
                editor.putStringSet(KEY_REST_SHIELD_DATES, used.toSet())
                count + 1
            }
            else -> 1
        }
        val best = maxOf(s.getInt(KEY_BEST_STREAK, 0), next)
        editor
            .putString(KEY_STREAK_LAST, today)
            .putInt(KEY_STREAK_COUNT, next)
            .putInt(KEY_BEST_STREAK, best)
    }

    // C03: Self-dismissing first-time signifiers
    fun hasSeenZenHint(c: Context): Boolean = sp(c).getBoolean(KEY_HINT_ZEN_SEEN, false)
    fun markZenHintSeen(c: Context) { sp(c).edit().putBoolean(KEY_HINT_ZEN_SEEN, true).apply() }

    fun hasSeenReceiptSwipeHint(c: Context): Boolean = sp(c).getBoolean(KEY_HINT_RECEIPT_SWIPE_SEEN, false)
    fun markReceiptSwipeHintSeen(c: Context) { sp(c).edit().putBoolean(KEY_HINT_RECEIPT_SWIPE_SEEN, true).apply() }

    fun hasSeenPassTearHint(c: Context): Boolean = sp(c).getBoolean(KEY_HINT_PASS_TEAR_SEEN, false)
    fun markPassTearHintSeen(c: Context) { sp(c).edit().putBoolean(KEY_HINT_PASS_TEAR_SEEN, true).apply() }

    // P02: Gatekeeper tone & reply language
    fun gatekeeperTone(c: Context): GatekeeperTone =
        GatekeeperTone.fromKey(sp(c).getString(KEY_GK_TONE, GatekeeperTone.CALM.key))

    fun setGatekeeperTone(c: Context, tone: GatekeeperTone) {
        sp(c).edit().putString(KEY_GK_TONE, tone.key).apply()
    }

    fun gatekeeperLang(c: Context): GatekeeperLanguage =
        GatekeeperLanguage.fromKey(sp(c).getString(KEY_GK_LANG, GatekeeperLanguage.EG.key))

    fun setGatekeeperLang(c: Context, lang: GatekeeperLanguage) {
        sp(c).edit().putString(KEY_GK_LANG, lang.key).apply()
    }

    // P06: Week start (default Saturday) & 12/24h clock (default 12h)
    fun weekStartDay(c: Context): Int {
        val raw = sp(c).getInt(KEY_WEEK_START, Calendar.SATURDAY)
        return if (raw == Calendar.SATURDAY || raw == Calendar.SUNDAY || raw == Calendar.MONDAY) raw else Calendar.SATURDAY
    }

    fun setWeekStartDay(c: Context, calendarDay: Int) {
        val safe = if (calendarDay == Calendar.SATURDAY || calendarDay == Calendar.SUNDAY || calendarDay == Calendar.MONDAY) {
            calendarDay
        } else {
            Calendar.SATURDAY
        }
        sp(c).edit().putInt(KEY_WEEK_START, safe).apply()
    }

    fun is24HourClock(c: Context): Boolean = sp(c).getBoolean(KEY_CLOCK_24H, false)

    fun set24HourClock(c: Context, enabled: Boolean) {
        sp(c).edit().putBoolean(KEY_CLOCK_24H, enabled).apply()
    }

    fun favoriteHadithIds(c: Context): Set<Int> {
        val raw = sp(c).getString(KEY_FAV_HADITHS, "") ?: ""
        if (raw.isBlank()) return emptySet()
        return raw.split(",").mapNotNull { it.toIntOrNull() }.toSet()
    }

    fun isFavoriteHadith(c: Context, id: Int): Boolean = id in favoriteHadithIds(c)

    fun toggleFavoriteHadith(c: Context, id: Int): Boolean {
        val set = favoriteHadithIds(c).toMutableSet()
        val nowSaved = if (set.contains(id)) {
            set.remove(id)
            false
        } else {
            set.add(id)
            true
        }
        sp(c).edit().putString(KEY_FAV_HADITHS, set.sorted().joinToString(",")).apply()
        return nowSaved
    }

    // ---------- تصدير واستيراد الإعدادات للنسخة الاحتياطية ----------

    /** هل الجلسة دي عدّت من غير أي محاولة فتح لتطبيق محجوب؟ */
    private fun sessionWasClean(c: Context, endAt: Long, minutes: Int): Boolean {
        val from = endAt - minutes.coerceAtLeast(1) * 60_000L
        val fmt = SimpleDateFormat("yyyy-MM-dd", Locale.US)
        val dates = setOf(fmt.format(Date(from)), fmt.format(Date(endAt)))
        return try {
            HistoryStore.checkInsForDates(c, dates).none { it.timestamp in from..endAt }
        } catch (_: Throwable) {
            true
        }
    }

    fun exportPrefsJson(c: Context, includeApiKey: Boolean): JSONObject {
        val s = sp(c)
        val blockedArr = JSONArray()
        getBlockedPackages(c).forEach { blockedArr.put(it) }
        val goalsArr = JSONArray()
        getGoals(c).forEach { goalsArr.put(it) }
        return JSONObject().apply {
            put(KEY_ONBOARDED, isOnboarded(c))
            put(KEY_NAME, getName(c))
            put(KEY_GOALS, goalsArr)
            put(KEY_DAILY_GOAL, dailyGoalMinutes(c))
            put(KEY_BLOCKED, blockedArr)
            put(KEY_SESSION_SOUND, sessionSound(c))
            put(KEY_SOUND_VOLUME, soundVolume(c).toDouble())
            put(KEY_DND_SYNC, isDndSyncEnabled(c))
            put(KEY_BREATH_PAUSE, isBreathPauseEnabled(c))
            put(KEY_BASE_HOLD_MIN, baseHoldMinutes(c))
            put(KEY_LAST_SESSION_MINUTES, lastSessionMinutes(c))
            put(KEY_CONTINUE_TASK, continueTask(c))
            put(KEY_TOMORROW_PRIORITY, tomorrowPriority(c))
            put(KEY_TOMORROW_CUE, tomorrowCue(c))
            put(KEY_TOMORROW_FIRST_STEP, tomorrowFirstStep(c))
            put(KEY_TOMORROW_PRIORITY_DAY, tomorrowPriorityTargetDay(c))
            put(KEY_PAUSE_NUDGE_MIN, pauseNudgeMinutes(c))
            put(KEY_BIOMETRIC_GUARD, isBiometricGuardEnabled(c))
            put(KEY_GUARD_WINDOWS, s.getString(KEY_GUARD_WINDOWS, "") ?: "")
            put(KEY_THEME_MODE, themeMode(c))
            put(KEY_KEEP_FOCUS_DARK, isKeepFocusDarkEnabled(c))
            put(KEY_SEASON_NOTE, seasonNote(c))
            put(KEY_RECEIPT_NOTIF_ENABLED, isReceiptNotifEnabled(c))
            put(KEY_RECEIPT_NOTIF_HOUR, receiptNotifHour(c))
            put(KEY_RECEIPT_NOTIF_MINUTE, receiptNotifMinute(c))
            put(KEY_BEST_STREAK, bestStreakCount(c))
            put(KEY_TEMPLATES, s.getString(KEY_TEMPLATES, "[]") ?: "[]")
            put(KEY_STAT_DAY, s.getString(KEY_STAT_DAY, "") ?: "")
            put(KEY_STAT_FOCUS, s.getInt(KEY_STAT_FOCUS, 0))
            put(KEY_STAT_BLOCKS, s.getInt(KEY_STAT_BLOCKS, 0))
            put(KEY_STAT_PASSES, s.getInt(KEY_STAT_PASSES, 0))
            put(KEY_STAT_PASS_MINUTES, s.getInt(KEY_STAT_PASS_MINUTES, 0))
            put(KEY_STREAK_LAST, s.getString(KEY_STREAK_LAST, "") ?: "")
            put(KEY_STREAK_COUNT, s.getInt(KEY_STREAK_COUNT, 0))
            put(KEY_STREAK_GRACE_WEEK, s.getString(KEY_STREAK_GRACE_WEEK, "") ?: "")
            put(KEY_REST_SHIELD_USED_DATE, s.getString(KEY_REST_SHIELD_USED_DATE, "") ?: "")
            val shieldArr = JSONArray()
            for (d in s.getStringSet(KEY_REST_SHIELD_DATES, emptySet<String>()) ?: emptySet<String>()) shieldArr.put(d)
            put(KEY_REST_SHIELD_DATES, shieldArr)
            put(KEY_GK_TONE, gatekeeperTone(c).key)
            put(KEY_GK_LANG, gatekeeperLang(c).key)
            put(KEY_WEEK_START, weekStartDay(c))
            put(KEY_CLOCK_24H, is24HourClock(c))
            put(KEY_FAV_HADITHS, s.getString(KEY_FAV_HADITHS, "") ?: "")
            val frictionsObj = JSONObject()
            for ((k, v) in s.all) {
                if (k.startsWith(KEY_APP_FRICTION_PREFIX) && v is String) {
                    frictionsObj.put(k.removePrefix(KEY_APP_FRICTION_PREFIX), v)
                }
            }
            put("app_frictions", frictionsObj)
            if (includeApiKey) {
                put(KEY_API, getApiKey(c))
            }
        }
    }

    fun importPrefsJson(c: Context, obj: JSONObject, skipRuntimeTimers: Boolean): Boolean {
        val editor = sp(c).edit()
        var apiKeyImported = false
        if (obj.has(KEY_ONBOARDED)) editor.putBoolean(KEY_ONBOARDED, obj.optBoolean(KEY_ONBOARDED, true))
        if (obj.has(KEY_NAME)) editor.putString(KEY_NAME, obj.optString(KEY_NAME, ""))
        if (obj.has(KEY_GOALS)) {
            val arr = obj.optJSONArray(KEY_GOALS)
            if (arr != null) {
                val list = ArrayList<String>(arr.length())
                for (i in 0 until arr.length()) {
                    val g = arr.optString(i, "").trim()
                    if (g.isNotEmpty()) list.add(g)
                }
                editor.putString(KEY_GOALS, list.joinToString("|"))
            }
        }
        if (obj.has(KEY_DAILY_GOAL)) {
            val g = obj.optInt(KEY_DAILY_GOAL, 120)
            if (g > 0) editor.putInt(KEY_DAILY_GOAL, g)
        }
        if (obj.has(KEY_BLOCKED)) {
            val arr = obj.optJSONArray(KEY_BLOCKED)
            if (arr != null) {
                val set = HashSet<String>()
                for (i in 0 until arr.length()) {
                    val p = arr.optString(i, "").trim()
                    if (p.isNotEmpty()) set.add(p)
                }
                editor.putStringSet(KEY_BLOCKED, set)
            }
        }
        if (obj.has(KEY_SESSION_SOUND)) {
            val snd = obj.optString(KEY_SESSION_SOUND, "off")
            // مسار الصوت المخصص مربوط بإذن الجهاز، فبيرجع off لو مش موجود هنا.
            editor.putString(KEY_SESSION_SOUND, if (snd == "custom") "off" else snd)
        }
        if (obj.has(KEY_SOUND_VOLUME)) {
            editor.putFloat(KEY_SOUND_VOLUME, obj.optDouble(KEY_SOUND_VOLUME, 0.6).toFloat().coerceIn(0.05f, 1.0f))
        }
        if (obj.has(KEY_DND_SYNC)) editor.putBoolean(KEY_DND_SYNC, obj.optBoolean(KEY_DND_SYNC, false))
        if (obj.has(KEY_BREATH_PAUSE)) editor.putBoolean(KEY_BREATH_PAUSE, obj.optBoolean(KEY_BREATH_PAUSE, true))
        if (obj.has(KEY_BASE_HOLD_MIN)) editor.putInt(KEY_BASE_HOLD_MIN, obj.optInt(KEY_BASE_HOLD_MIN, 5).coerceIn(1, 15))
        if (obj.has(KEY_LAST_SESSION_MINUTES)) editor.putInt(KEY_LAST_SESSION_MINUTES, obj.optInt(KEY_LAST_SESSION_MINUTES, 25).coerceIn(1, MAX_SESSION_MINUTES))
        if (obj.has(KEY_CONTINUE_TASK)) editor.putString(KEY_CONTINUE_TASK, obj.optString(KEY_CONTINUE_TASK, ""))
        if (obj.has(KEY_TOMORROW_PRIORITY)) editor.putString(KEY_TOMORROW_PRIORITY, obj.optString(KEY_TOMORROW_PRIORITY, "").trim().take(120))
        if (obj.has(KEY_TOMORROW_CUE)) editor.putString(KEY_TOMORROW_CUE, obj.optString(KEY_TOMORROW_CUE, "").trim().take(80))
        if (obj.has(KEY_TOMORROW_FIRST_STEP)) editor.putString(KEY_TOMORROW_FIRST_STEP, obj.optString(KEY_TOMORROW_FIRST_STEP, "").trim().take(100))
        if (obj.has(KEY_TOMORROW_PRIORITY_DAY)) editor.putString(KEY_TOMORROW_PRIORITY_DAY, obj.optString(KEY_TOMORROW_PRIORITY_DAY, ""))
        if (obj.has(KEY_PAUSE_NUDGE_MIN)) editor.putInt(KEY_PAUSE_NUDGE_MIN, obj.optInt(KEY_PAUSE_NUDGE_MIN, 15).coerceIn(5, 60))
        if (obj.has(KEY_BIOMETRIC_GUARD)) editor.putBoolean(KEY_BIOMETRIC_GUARD, obj.optBoolean(KEY_BIOMETRIC_GUARD, false))
        if (obj.has(KEY_GUARD_WINDOWS)) {
            val rawGw = obj.optString(KEY_GUARD_WINDOWS, "")
            if (rawGw.isNotBlank()) editor.putString(KEY_GUARD_WINDOWS, rawGw)
        }
        if (obj.has(KEY_THEME_MODE)) {
            val mode = obj.optString(KEY_THEME_MODE, "dark")
            editor.putString(KEY_THEME_MODE, if (mode in setOf("dark", "light", "system")) mode else "dark")
        }
        if (obj.has(KEY_KEEP_FOCUS_DARK)) editor.putBoolean(KEY_KEEP_FOCUS_DARK, obj.optBoolean(KEY_KEEP_FOCUS_DARK, false))
        if (obj.has(KEY_SEASON_NOTE)) editor.putString(KEY_SEASON_NOTE, obj.optString(KEY_SEASON_NOTE, "").take(280))
        if (obj.has(KEY_RECEIPT_NOTIF_ENABLED)) editor.putBoolean(KEY_RECEIPT_NOTIF_ENABLED, obj.optBoolean(KEY_RECEIPT_NOTIF_ENABLED, true))
        if (obj.has(KEY_RECEIPT_NOTIF_HOUR)) editor.putInt(KEY_RECEIPT_NOTIF_HOUR, obj.optInt(KEY_RECEIPT_NOTIF_HOUR, 22).coerceIn(0, 23))
        if (obj.has(KEY_RECEIPT_NOTIF_MINUTE)) editor.putInt(KEY_RECEIPT_NOTIF_MINUTE, obj.optInt(KEY_RECEIPT_NOTIF_MINUTE, 0).coerceIn(0, 59))
        if (obj.has(KEY_BEST_STREAK)) editor.putInt(KEY_BEST_STREAK, obj.optInt(KEY_BEST_STREAK, 0).coerceAtLeast(0))
        if (obj.has(KEY_TEMPLATES)) {
            val rawTpl = obj.optString(KEY_TEMPLATES, "[]")
            try {
                JSONArray(rawTpl)
                editor.putString(KEY_TEMPLATES, rawTpl)
            } catch (_: Throwable) {
            }
        }
        if (!skipRuntimeTimers) {
            if (obj.has(KEY_STAT_DAY)) editor.putString(KEY_STAT_DAY, obj.optString(KEY_STAT_DAY, ""))
            if (obj.has(KEY_STAT_FOCUS)) editor.putInt(KEY_STAT_FOCUS, obj.optInt(KEY_STAT_FOCUS, 0).coerceAtLeast(0))
            if (obj.has(KEY_STAT_BLOCKS)) editor.putInt(KEY_STAT_BLOCKS, obj.optInt(KEY_STAT_BLOCKS, 0).coerceAtLeast(0))
            if (obj.has(KEY_STAT_PASSES)) editor.putInt(KEY_STAT_PASSES, obj.optInt(KEY_STAT_PASSES, 0).coerceAtLeast(0))
            if (obj.has(KEY_STAT_PASS_MINUTES)) editor.putInt(KEY_STAT_PASS_MINUTES, obj.optInt(KEY_STAT_PASS_MINUTES, 0).coerceAtLeast(0))
            if (obj.has(KEY_STREAK_LAST)) editor.putString(KEY_STREAK_LAST, obj.optString(KEY_STREAK_LAST, ""))
            if (obj.has(KEY_STREAK_COUNT)) editor.putInt(KEY_STREAK_COUNT, obj.optInt(KEY_STREAK_COUNT, 0).coerceAtLeast(0))
            if (obj.has(KEY_STREAK_GRACE_WEEK)) editor.putString(KEY_STREAK_GRACE_WEEK, obj.optString(KEY_STREAK_GRACE_WEEK, ""))
            if (obj.has(KEY_REST_SHIELD_USED_DATE)) editor.putString(KEY_REST_SHIELD_USED_DATE, obj.optString(KEY_REST_SHIELD_USED_DATE, ""))
            obj.optJSONArray(KEY_REST_SHIELD_DATES)?.let { arr ->
                val set = HashSet<String>()
                for (i in 0 until arr.length()) {
                    val d = arr.optString(i, "")
                    if (d.isNotBlank()) set.add(d)
                }
                editor.putStringSet(KEY_REST_SHIELD_DATES, set)
            }
        }
        if (obj.has(KEY_GK_TONE)) editor.putString(KEY_GK_TONE, GatekeeperTone.fromKey(obj.optString(KEY_GK_TONE, "calm")).key)
        if (obj.has(KEY_GK_LANG)) editor.putString(KEY_GK_LANG, GatekeeperLanguage.fromKey(obj.optString(KEY_GK_LANG, "eg")).key)
        if (obj.has(KEY_WEEK_START)) {
            val ws = obj.optInt(KEY_WEEK_START, Calendar.SATURDAY)
            if (ws == Calendar.SATURDAY || ws == Calendar.SUNDAY || ws == Calendar.MONDAY) editor.putInt(KEY_WEEK_START, ws)
        }
        if (obj.has(KEY_CLOCK_24H)) editor.putBoolean(KEY_CLOCK_24H, obj.optBoolean(KEY_CLOCK_24H, false))
        if (obj.has(KEY_FAV_HADITHS)) editor.putString(KEY_FAV_HADITHS, obj.optString(KEY_FAV_HADITHS, ""))
        obj.optJSONObject("app_frictions")?.let { fObj ->
            for (pkg in fObj.keys()) {
                if (pkg.isNotBlank()) {
                    editor.putString(KEY_APP_FRICTION_PREFIX + pkg, AppFriction.fromKey(fObj.optString(pkg, AppFriction.STANDARD.key)).key)
                }
            }
        }
        if (obj.has(KEY_API)) {
            val k = obj.optString(KEY_API, "").trim()
            if (k.length >= 10) {
                editor.putString(KEY_API, k)
                apiKeyImported = true
            }
        }
        editor.apply()
        return apiKeyImported
    }
}

/**
 * أرقام يوم واحد في سجل الأيام.
 * date بصيغة yyyy-MM-dd بالتوقيت المحلي للجهاز.
 */
data class DayStats(
    val date: String,
    val focusMinutes: Int,
    val blocks: Int,
    val passes: Int,
    val passMinutes: Int
)

/** الاستراحة اللي ابدأت بعد جلسة كاملة. */
enum class GatekeeperTone(val key: String, val label: String) {
    CALM("calm", "Calm"),
    STRICT("strict", "Direct"),
    SOCRATIC("socratic", "Reflective");

    companion object {
        fun fromKey(raw: String?): GatekeeperTone = values().firstOrNull { it.key == raw } ?: CALM
    }
}

enum class GatekeeperLanguage(val key: String, val label: String) {
    EG("eg", "Egyptian"),
    AR("ar", "Arabic (MSA)"),
    EN("en", "English");

    companion object {
        fun fromKey(raw: String?): GatekeeperLanguage = values().firstOrNull { it.key == raw } ?: EG
    }
}

data class BreakPlan(
    val minutes: Int,
    val isLong: Boolean,
    val sessionMinutes: Int,
    val completedToday: Int
)

/** قالب جلسة محفوظ (بدون مجموعات تطبيقات). */
enum class AppFriction(val key: String, val label: String) {
    UTILITY("utility", "Quick Utility"),
    STANDARD("standard", "Standard"),
    DEEP("deep", "Deep Friction");

    companion object {
        fun fromKey(raw: String?): AppFriction =
            values().firstOrNull { it.key == raw } ?: STANDARD
    }
}

data class GuardWindow(
    val enabled: Boolean,
    val startHour: Int,
    val startMin: Int,
    val endHour: Int,
    val endMin: Int,
    val label: String
)

data class SessionTemplate(
    val id: String,
    val name: String,
    val minutes: Int,
    val sceneStyle: String,
    val soundKey: String,
    val task: String,
    val isFlow: Boolean = false,
    val strictMode: Boolean = false,
    val softHorizonMin: Int = 0
)
