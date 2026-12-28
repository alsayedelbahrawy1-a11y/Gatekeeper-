package com.alsayed.gatekeeper

import android.content.Context
import android.content.SharedPreferences
import java.text.SimpleDateFormat
import java.util.Calendar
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
    private const val KEY_SESSION_END = "session_end_at"
    private const val KEY_SESSION_MINUTES = "session_minutes"
    private const val KEY_SESSION_PAUSED_LEFT = "session_paused_left"
    private const val KEY_SESSION_PENDING = "session_pending_minutes"

    /** الاستراحة اللي بعد الجلسة: آخر لحظة فيها، طولها، وهل هي الطويلة. */
    private const val KEY_BREAK_END = "break_end_at"
    private const val KEY_BREAK_MINUTES = "break_minutes"
    private const val KEY_BREAK_LONG = "break_is_long"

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

    /** الاستراحة المعلّقة بتتساب قد إيه قبل ما تبقى قديمة ومتتحسبش (٣ ساعات). */
    private const val PENDING_BREAK_TTL_MS = 3L * 60L * 60L * 1000L

    /** ترتيب نص إشعار نهاية الجلسة، عشان يلف على التلات نسخ (من 2.9). */
    private const val KEY_NOTIF_VARIANT = "session_end_notif_variant"

    /** صوت الخلفية في الجلسة: off / rain / morning. */
    private const val KEY_SESSION_SOUND = "session_sound"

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

    /** بادئة مفاتيح سجل اليوم الواحد في آخر ٧ أيام: day_yyyy-MM-dd_<الحقل>. */
    private const val DAY_PREFIX = "day_"
    private const val DAY_FOCUS = "focus"
    private const val DAY_BLOCKS = "blocks"
    private const val DAY_PASSES = "passes"
    private const val DAY_PASS_MINUTES = "pass_minutes"

    /** عدد أيام السجل اللي بنقراها ونحتفظ بيها. */
    private const val HISTORY_DAYS = 7

    /** أقصى نافذة فتح ممكنة، حتى لو الموديل رجّع رقم أكبر. */
    private const val MAX_UNLOCK_MINUTES = 60

    /** أقصى طول جلسة تركيز (10 ساعات) — حماية من رقم غلط في الحقل المخصص. */
    private const val MAX_SESSION_MINUTES = 600

    /** أقصى طول استراحة طويلة يطابق جلسة 600 دقيقة (120 * 3). */
    private const val MAX_LONG_BREAK_MINUTES = 360

    private fun sp(c: Context): SharedPreferences =
        c.applicationContext.getSharedPreferences(FILE, Context.MODE_PRIVATE)

    private fun dayKey(offsetDays: Int = 0): String {
        val cal = Calendar.getInstance()
        if (offsetDays != 0) cal.add(Calendar.DAY_OF_YEAR, offsetDays)
        return SimpleDateFormat("yyyy-MM-dd", Locale.US).format(cal.time)
    }

    /** مفتاح رقم واحد من أرقام يوم معيّن في السجل. */
    private fun dayStatKey(date: String, field: String): String =
        DAY_PREFIX + date + "_" + field

    // ---------- الإعداد الأول ----------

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
        sp(c).edit().putString(KEY_API, key.trim()).apply()
    }

    // ---------- التطبيقات المقيدة ----------

    fun getBlockedPackages(c: Context): Set<String> {
        val stored = sp(c).getStringSet(KEY_BLOCKED, null) ?: return emptySet()
        return HashSet(stored)
    }

    fun setBlockedPackages(c: Context, packages: Set<String>) {
        sp(c).edit().putStringSet(KEY_BLOCKED, HashSet(packages)).apply()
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

    // ---------- جلسة التركيز (Pomodoro) ----------

    /** وقت نهاية الجلسة بالميلي ثانية (0 لو مفيش جلسة). */
    fun getSessionEnd(c: Context): Long = sp(c).getLong(KEY_SESSION_END, 0L)

    /** طول الجلسة بالدقايق اللي ابدأت بيه (للعداد والنسبة). */
    fun getSessionMinutes(c: Context): Int = sp(c).getInt(KEY_SESSION_MINUTES, 0)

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
    fun startSession(c: Context, minutes: Int): Long {
        val safe = minutes.coerceIn(1, MAX_SESSION_MINUTES)
        val end = System.currentTimeMillis() + safe * 60_000L
        val editor = sp(c).edit()
        for (pkg in getBlockedPackages(c)) {
            editor.remove(KEY_EXPIRY_PREFIX + pkg)
            editor.remove(KEY_EXPIRY_SET_PREFIX + pkg)
            editor.remove(KEY_EXPIRY_MIN_PREFIX + pkg)
        }
        editor.remove(KEY_SESSION_PAUSED_LEFT)
        editor.remove(KEY_ALERTED_SESSION_END)
        editor.remove(KEY_BREAK_END)
        editor.remove(KEY_BREAK_MINUTES)
        editor.remove(KEY_BREAK_LONG)
        editor.remove(KEY_PENDING_BREAK_MINUTES)
        editor.remove(KEY_PENDING_BREAK_LONG)
        editor.remove(KEY_PENDING_BREAK_SESSION)
        editor.remove(KEY_PENDING_BREAK_DONE)
        editor.remove(KEY_PENDING_BREAK_AT)
        editor.putLong(KEY_SESSION_END, end)
        editor.putInt(KEY_SESSION_MINUTES, safe)
        editor.putInt(KEY_SESSION_PENDING, safe)
        editor.apply()
        touchStreak(c)
        return end
    }

    fun pauseSession(c: Context) {
        val left = sessionLeftMs(c)
        if (left <= 0L) return
        sp(c).edit()
            .putLong(KEY_SESSION_PAUSED_LEFT, left)
            .remove(KEY_SESSION_END)
            .apply()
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
            .apply()
    }

    // ---------- الاستراحة اللي بعد الجلسة ----------

    /** بعد كل كام جلسة كاملة تيجي استراحة طويلة. */
    const val SESSIONS_PER_LONG_BREAK = 4

    /**
     * طول الاستراحة العادية: حوالي ٢٠٪ من طول الجلسة، مقرّبة لأقرب ٥ دقايق، وبحد أدنى ٥.
     * ٢٥ ← ٥، ٥٠ ← ١٠، ٩٠ ← ٢٠، وأي طول مخصص بيتحسب بنفس القاعدة.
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

    /** بتبدأ استراحة من دلوقتي. الاستراحة الطويلة بتصفّر عدّاد الجلسات بعدها. */
    fun startBreak(c: Context, minutes: Int, isLong: Boolean) {
        val safe = minutes.coerceIn(1, MAX_LONG_BREAK_MINUTES)
        sp(c).edit()
            .putLong(KEY_BREAK_END, System.currentTimeMillis() + safe * 60_000L)
            .putInt(KEY_BREAK_MINUTES, safe)
            .putBoolean(KEY_BREAK_LONG, isLong)
            .apply()
        if (isLong) resetCompletedSessions(c)
    }

    fun endBreak(c: Context) {
        sp(c).edit()
            .remove(KEY_BREAK_END)
            .remove(KEY_BREAK_MINUTES)
            .remove(KEY_BREAK_LONG)
            .apply()
    }

    /**
     * بتقفل جلسة خلصت لآخرها: بتسجّل دقايقها، بتعدّ جلسة كاملة، وبتبدأ الاستراحة اللي بعدها
     * (عادية، أو طويلة كل ٤ جلسات). بترجّع null لو مفيش جلسة مسجّلة تتقفل.
     */
    fun completeSession(c: Context): BreakPlan? {
        val length = getSessionMinutes(c)
        if (length <= 0 && getSessionEnd(c) <= 0L && pausedLeftMs(c) <= 0L) return null
        val minutes = length.coerceAtLeast(1)
        endSession(c)
        settleSession(c)
        val done = noteCompletedSession(c)
        val isLong = done % SESSIONS_PER_LONG_BREAK == 0
        val breakLength = if (isLong) longBreakMinutesFor(minutes) else breakMinutesFor(minutes)
        startBreak(c, breakLength, isLong)
        return BreakPlan(breakLength, isLong, minutes, done)
    }

    /**
     * زي [completeSession] بالظبط، بس من غير ما تبدأ الاستراحة: بتسجّل الجلسة وتعدّها،
     * وبتسيب الاستراحة معلّقة لحد ما المستخدم يدوس "Start break" (من 2.9).
     */
    fun completeSessionPendingBreak(c: Context): BreakPlan? {
        val length = getSessionMinutes(c)
        if (length <= 0 && getSessionEnd(c) <= 0L && pausedLeftMs(c) <= 0L) return null
        val minutes = length.coerceAtLeast(1)
        endSession(c)
        settleSession(c)
        val done = noteCompletedSession(c)
        val isLong = done % SESSIONS_PER_LONG_BREAK == 0
        val breakLength = if (isLong) longBreakMinutesFor(minutes) else breakMinutesFor(minutes)
        sp(c).edit()
            .putInt(KEY_PENDING_BREAK_MINUTES, breakLength)
            .putBoolean(KEY_PENDING_BREAK_LONG, isLong)
            .putInt(KEY_PENDING_BREAK_SESSION, minutes)
            .putInt(KEY_PENDING_BREAK_DONE, done)
            .putLong(KEY_PENDING_BREAK_AT, System.currentTimeMillis())
            .apply()
        return BreakPlan(breakLength, isLong, minutes, done)
    }

    /**
     * يتحقق إذا كانت نهاية الجلسة مستحقة ولم يُنبَّه عليها بعد، ثم يسجّل علامة التنبيه
     * ويقفل الجلسة ويسجّل دقائقها ويحفظ الاستراحة المعلّقة في عملية متزامنة واحدة.
     * يرجّع خطة الاستراحة لو هذا الاستدعاء هو اللي استحق التنبيه، أو null غير ذلك.
     */
    @Synchronized
    fun claimAndCompleteSessionEnd(c: Context): BreakPlan? {
        val end = getSessionEnd(c)
        if (end <= 0L) return null
        val now = System.currentTimeMillis()
        if (now < end) return null
        if (alertedSessionEnd(c) == end) return null

        val s = sp(c)
        val minutes = getSessionMinutes(c).coerceAtLeast(1)
        val pendingMinutes = s.getInt(KEY_SESSION_PENDING, 0)
        val today = dayKey()
        val baseDone = if (s.getString(KEY_SESSIONS_DAY, "") == today) {
            s.getInt(KEY_SESSIONS_COUNT, 0)
        } else {
            0
        }
        val done = baseDone + 1
        val isLong = done % SESSIONS_PER_LONG_BREAK == 0
        val breakLength = if (isLong) longBreakMinutesFor(minutes) else breakMinutesFor(minutes)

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
            val todayStart = dayStartMs()
            for (pkg in getBlockedPackages(c)) {
                val grantedAt = s.getLong(KEY_EXPIRY_SET_PREFIX + pkg, 0L)
                if (grantedAt in 1 until todayStart) {
                    editor.remove(KEY_EXPIRY_PREFIX + pkg)
                    editor.remove(KEY_EXPIRY_SET_PREFIX + pkg)
                    editor.remove(KEY_EXPIRY_MIN_PREFIX + pkg)
                }
            }
        }
        if (pendingMinutes > 0) {
            val baseFocus = if (sameStatDay) s.getInt(KEY_STAT_FOCUS, 0) else 0
            val newFocus = baseFocus + pendingMinutes
            editor
                .putInt(KEY_STAT_FOCUS, newFocus)
                .putInt(dayStatKey(today, DAY_FOCUS), newFocus)
            val last = s.getString(KEY_STREAK_LAST, "") ?: ""
            if (last != today) {
                val nextStreak = if (last == dayKey(-1)) s.getInt(KEY_STREAK_COUNT, 0) + 1 else 1
                editor
                    .putString(KEY_STREAK_LAST, today)
                    .putInt(KEY_STREAK_COUNT, nextStreak)
            }
        }

        editor
            .putLong(KEY_ALERTED_SESSION_END, end)
            .remove(KEY_SESSION_END)
            .remove(KEY_SESSION_MINUTES)
            .remove(KEY_SESSION_PAUSED_LEFT)
            .putInt(KEY_SESSION_PENDING, 0)
            .putString(KEY_SESSIONS_DAY, today)
            .putInt(KEY_SESSIONS_COUNT, done)
            .putInt(KEY_PENDING_BREAK_MINUTES, breakLength)
            .putBoolean(KEY_PENDING_BREAK_LONG, isLong)
            .putInt(KEY_PENDING_BREAK_SESSION, minutes)
            .putInt(KEY_PENDING_BREAK_DONE, done)
            .putLong(KEY_PENDING_BREAK_AT, now)
            .apply()

        return BreakPlan(breakLength, isLong, minutes, done)
    }

    /** الاستراحة اللي مستنية موافقة المستخدم، أو null لو مفيش. */
    fun pendingBreakPlan(c: Context): BreakPlan? {
        val s = sp(c)
        val minutes = s.getInt(KEY_PENDING_BREAK_MINUTES, 0)
        if (minutes <= 0) return null
        val setAt = s.getLong(KEY_PENDING_BREAK_AT, 0L)
        if (setAt <= 0L || System.currentTimeMillis() - setAt > PENDING_BREAK_TTL_MS) return null
        return BreakPlan(
            minutes,
            s.getBoolean(KEY_PENDING_BREAK_LONG, false),
            s.getInt(KEY_PENDING_BREAK_SESSION, 0),
            s.getInt(KEY_PENDING_BREAK_DONE, 0)
        )
    }

    fun clearPendingBreak(c: Context) {
        sp(c).edit()
            .remove(KEY_PENDING_BREAK_MINUTES)
            .remove(KEY_PENDING_BREAK_LONG)
            .remove(KEY_PENDING_BREAK_SESSION)
            .remove(KEY_PENDING_BREAK_DONE)
            .remove(KEY_PENDING_BREAK_AT)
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

    /** آخر نهاية جلسة اتطلق لها تنبيه (0 لو مفيش). */
    fun alertedSessionEnd(c: Context): Long = sp(c).getLong(KEY_ALERTED_SESSION_END, 0L)

    /** بتسجّل إن تنبيه نهاية الجلسة دي اتاخد خلاص. */
    fun markSessionEndAlerted(c: Context, endAt: Long) {
        if (endAt <= 0L) return
        sp(c).edit().putLong(KEY_ALERTED_SESSION_END, endAt).apply()
    }

    /** الجلسة عدّت ومحتاجة تنبيه لسه ما اتطلقش. */
    fun sessionEndAlertPending(c: Context): Boolean {
        val end = getSessionEnd(c)
        if (end <= 0L) return false
        if (System.currentTimeMillis() < end) return false
        return alertedSessionEnd(c) != end
    }

    // ---------- صوت الجلسة ----------

    /** صوت الخلفية المختار للجلسة (off افتراضيًا). */
    fun sessionSound(c: Context): String = sp(c).getString(KEY_SESSION_SOUND, "off") ?: "off"

    fun setSessionSound(c: Context, sound: String) {
        sp(c).edit().putString(KEY_SESSION_SOUND, sound).apply()
    }

    /** في جلسة شغالة أو مستنية تنبيه — الخدمة بتفضل صاحية عليها. */
    fun sessionAlertWatch(c: Context): Boolean {
        val end = getSessionEnd(c)
        if (end <= 0L) return false
        return System.currentTimeMillis() < end || alertedSessionEnd(c) != end
    }

    // ---------- دليل الأذونات ----------

    /** هل دليل الأذونات اللي بيظهر عند بدء الجلسة اتفرج عليه قبل كده (مرة واحدة في عمر التثبيت). */
    fun permissionRecapShown(c: Context): Boolean = sp(c).getBoolean(KEY_PERMISSION_RECAP, false)

    fun setPermissionRecapShown(c: Context, shown: Boolean) {
        sp(c).edit().putBoolean(KEY_PERMISSION_RECAP, shown).apply()
    }

    // ---------- أرقام اليوم والسلسلة ----------

    fun dailyGoalMinutes(c: Context): Int = sp(c).getInt(KEY_DAILY_GOAL, 120)

    /** بيحفظ الهدف اليومي بالدقايق. القيمة اللي بتتبعت هي اللي بتتخزن زي ما هي. */
    fun setDailyGoalMinutes(c: Context, minutes: Int) {
        if (minutes <= 0) return
        sp(c).edit().putInt(KEY_DAILY_GOAL, minutes).apply()
    }

    /** أول لحظة في اليوم (بالتوقيت المحلي) بالميلي ثانية. */
    private fun dayStartMs(): Long {
        val cal = Calendar.getInstance()
        cal.set(Calendar.HOUR_OF_DAY, 0)
        cal.set(Calendar.MINUTE, 0)
        cal.set(Calendar.SECOND, 0)
        cal.set(Calendar.MILLISECOND, 0)
        return cal.timeInMillis
    }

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
            // اليوم اللي خرج بره الـ٧ أيام مبقاش له لازمة، فبيتشال وقت التبديل.
            val stale = dayKey(-HISTORY_DAYS - 1)
            for (field in listOf(DAY_FOCUS, DAY_BLOCKS, DAY_PASSES, DAY_PASS_MINUTES)) {
                editor.remove(dayStatKey(stale, field))
            }
            // نافذة الفتح مبتعديش نص الليل: أي نافذة اتفتحت قبل أول اليوم بتتقفل
            // (اللي اتفتحت النهاردة نفسه بتفضل شغالة عادي).
            val todayStart = dayStartMs()
            for (pkg in getBlockedPackages(c)) {
                val grantedAt = s.getLong(KEY_EXPIRY_SET_PREFIX + pkg, 0L)
                if (grantedAt in 1 until todayStart) {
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

    fun addFocusMinutes(c: Context, minutes: Int) {
        if (minutes <= 0) return
        rollDay(c)
        val s = sp(c)
        val total = s.getInt(KEY_STAT_FOCUS, 0) + minutes
        s.edit()
            .putInt(KEY_STAT_FOCUS, total)
            .putInt(dayStatKey(dayKey(), DAY_FOCUS), total)
            .apply()
        touchStreak(c)
    }

    fun noteBlock(c: Context) {
        rollDay(c)
        val s = sp(c)
        val total = s.getInt(KEY_STAT_BLOCKS, 0) + 1
        s.edit()
            .putInt(KEY_STAT_BLOCKS, total)
            .putInt(dayStatKey(dayKey(), DAY_BLOCKS), total)
            .apply()
        touchStreak(c)
    }

    fun notePass(c: Context, minutes: Int) {
        rollDay(c)
        val s = sp(c)
        val passes = s.getInt(KEY_STAT_PASSES, 0) + 1
        val passMinutes = s.getInt(KEY_STAT_PASS_MINUTES, 0) + minutes
        s.edit()
            .putInt(KEY_STAT_PASSES, passes)
            .putInt(KEY_STAT_PASS_MINUTES, passMinutes)
            .putInt(dayStatKey(dayKey(), DAY_PASSES), passes)
            .putInt(dayStatKey(dayKey(), DAY_PASS_MINUTES), passMinutes)
            .apply()
        touchStreak(c)
    }

    /**
     * آخر ٧ أيام بالترتيب: الأقدم الأول (dayKey(-6)) والنهاردة آخر واحد (dayKey()).
     * كل يوم معاه وقته المحمي، عدد محاولات الحجب، عدد التصاريح، والدقايق اللي اتفتحت بيها.
     * النهاردة بيتقرا من العدادات الحالية لو كانت أكبر، عشان الترقية في نص اليوم متضيّعش أرقامه.
     */
    fun last7Days(c: Context): List<DayStats> {
        rollDay(c)
        val s = sp(c)
        val out = ArrayList<DayStats>(HISTORY_DAYS)
        for (offset in -(HISTORY_DAYS - 1)..0) {
            val date = dayKey(offset)
            var focus = s.getInt(dayStatKey(date, DAY_FOCUS), 0)
            var blocks = s.getInt(dayStatKey(date, DAY_BLOCKS), 0)
            var passes = s.getInt(dayStatKey(date, DAY_PASSES), 0)
            var passMinutes = s.getInt(dayStatKey(date, DAY_PASS_MINUTES), 0)
            if (offset == 0) {
                focus = maxOf(focus, s.getInt(KEY_STAT_FOCUS, 0))
                blocks = maxOf(blocks, s.getInt(KEY_STAT_BLOCKS, 0))
                passes = maxOf(passes, s.getInt(KEY_STAT_PASSES, 0))
                passMinutes = maxOf(passMinutes, s.getInt(KEY_STAT_PASS_MINUTES, 0))
            }
            out.add(DayStats(date, focus, blocks, passes, passMinutes))
        }
        return out
    }

    /** عدد الأيام المتتالية اللي فيها حاجة اتعملت (جلسة أو حجب). */
    fun streakCount(c: Context): Int {
        val s = sp(c)
        val last = s.getString(KEY_STREAK_LAST, "") ?: ""
        val count = s.getInt(KEY_STREAK_COUNT, 0)
        return when (last) {
            dayKey() -> count
            dayKey(-1) -> count
            else -> 0
        }
    }

    private fun touchStreak(c: Context) {
        val s = sp(c)
        val last = s.getString(KEY_STREAK_LAST, "") ?: ""
        if (last == dayKey()) return
        val next = if (last == dayKey(-1)) s.getInt(KEY_STREAK_COUNT, 0) + 1 else 1
        s.edit()
            .putString(KEY_STREAK_LAST, dayKey())
            .putInt(KEY_STREAK_COUNT, next)
            .apply()
    }
}

/**
 * أرقام يوم واحد في سجل آخر ٧ أيام.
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
data class BreakPlan(
    val minutes: Int,
    val isLong: Boolean,
    val sessionMinutes: Int,
    val completedToday: Int
)
