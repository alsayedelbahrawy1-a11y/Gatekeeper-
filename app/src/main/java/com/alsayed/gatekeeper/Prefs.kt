package com.alsayed.gatekeeper

import android.content.Context
import android.content.SharedPreferences
import java.util.Calendar

/**
 * كل حالة التطبيق في SharedPreferences واحدة:
 * مفتاح Gemini، التطبيقات المقيدة وحدودها، استهلاك كل تطبيق النهاردة،
 * والدقايق الزيادة اللي بيديه الـGatekeeper، وعلامة «خلص النهاردة» لكل تطبيق.
 *
 * كل حاجة يومية متخزنة بتاريخ اليوم، فبترجع صفر لوحدها أول ما اليوم يتغيّر (نص الليل).
 */
object Prefs {

    private const val FILE = "gatekeeper_prefs"

    private const val KEY_API = "gemini_api_key"
    private const val KEY_BLOCKED = "blocked_packages"
    private const val KEY_EMERGENCY_DATE = "emergency_date"
    private const val KEY_EMERGENCY_COUNT = "emergency_count"

    /** أقل وقت بنحسبه: لو فضل ثانية واحدة، التطبيق يعتبر خلص. */
    private const val MIN_REMAINING_SECONDS = 0

    private fun sp(c: Context): SharedPreferences =
        c.applicationContext.getSharedPreferences(FILE, Context.MODE_PRIVATE)

    // ---------- مفتاح Gemini ----------

    fun apiKey(c: Context): String = sp(c).getString(KEY_API, "") ?: ""

    fun setApiKey(c: Context, key: String) {
        sp(c).edit().putString(KEY_API, key.trim()).apply()
    }

    // ---------- التطبيقات المقيدة ----------

    fun blockedPackages(c: Context): Set<String> {
        val stored = sp(c).getStringSet(KEY_BLOCKED, null) ?: return emptySet()
        return HashSet(stored)
    }

    fun setBlockedPackages(c: Context, packages: Set<String>) {
        sp(c).edit().putStringSet(KEY_BLOCKED, HashSet(packages)).apply()
    }

    fun isRestricted(c: Context, pkg: String): Boolean = blockedPackages(c).contains(pkg)

    // ---------- الحد اليومي بالدقايق ----------

    fun limitMinutes(c: Context, pkg: String): Int = sp(c).getInt("limit_" + pkg, 30)

    fun setLimitMinutes(c: Context, pkg: String, minutes: Int) {
        sp(c).edit().putInt("limit_" + pkg, minutes.coerceIn(1, 600)).apply()
    }

    // ---------- استهلاك اليوم ----------

    fun usageSecondsToday(c: Context, pkg: String): Int {
        val s = sp(c)
        if (s.getString("usage_date_" + pkg, "") != todayKey()) return 0
        return s.getInt("usage_seconds_" + pkg, 0)
    }

    fun addUsageSeconds(c: Context, pkg: String, seconds: Int) {
        if (seconds <= 0) return
        val s = sp(c)
        val today = todayKey()
        val base = if (s.getString("usage_date_" + pkg, "") == today) s.getInt("usage_seconds_" + pkg, 0) else 0
        s.edit()
            .putString("usage_date_" + pkg, today)
            .putInt("usage_seconds_" + pkg, base + seconds)
            .apply()
    }

    fun usageMinutesToday(c: Context, pkg: String): Int {
        val seconds = usageSecondsToday(c, pkg)
        return (seconds + 59) / 60
    }

    // ---------- دقايق زيادة من الـGatekeeper (بتتصفّر كل يوم) ----------

    fun bonusSecondsToday(c: Context, pkg: String): Int {
        val s = sp(c)
        if (s.getString("bonus_date_" + pkg, "") != todayKey()) return 0
        return s.getInt("bonus_seconds_" + pkg, 0)
    }

    fun addBonusSeconds(c: Context, pkg: String, seconds: Int) {
        if (seconds <= 0) return
        val s = sp(c)
        val today = todayKey()
        val base = if (s.getString("bonus_date_" + pkg, "") == today) s.getInt("bonus_seconds_" + pkg, 0) else 0
        s.edit()
            .putString("bonus_date_" + pkg, today)
            .putInt("bonus_seconds_" + pkg, base + seconds)
            .apply()
    }

    // ---------- الحساب ----------

    /** المسموح الكلي النهاردة: الحد + الدقايق الزيادة. */
    fun allowanceSeconds(c: Context, pkg: String): Int =
        limitMinutes(c, pkg) * 60 + bonusSecondsToday(c, pkg)

    fun remainingSeconds(c: Context, pkg: String): Int {
        val left = allowanceSeconds(c, pkg) - usageSecondsToday(c, pkg)
        return if (left > MIN_REMAINING_SECONDS) left else 0
    }

    fun allowanceMinutes(c: Context, pkg: String): Int = (allowanceSeconds(c, pkg) + 59) / 60

    // ---------- خلص النهاردة ----------

    /**
     * علامة إن التطبيق استهلك كل المسموح بتاعه النهاردة.
     * مربوطة بتاريخ اليوم، فأول ما التاريخ يتغيّر بترجع false لوحدها.
     * مبنمسحش الاستهلاك نفسه — ده اللي كان بيخلي التطبيق يرجع يفتح عادي.
     */
    fun isExhaustedToday(c: Context, pkg: String): Boolean =
        sp(c).getString("exhausted_date_" + pkg, "") == todayKey()

    fun markExhausted(c: Context, pkg: String) {
        sp(c).edit().putString("exhausted_date_" + pkg, todayKey()).apply()
    }

    fun clearExhausted(c: Context, pkg: String) {
        sp(c).edit().remove("exhausted_date_" + pkg).apply()
    }

    /** هل التطبيق ده ممنوع يتفتح دلوقتي؟ (مقيد + خلص وقته أو خلص النهاردة) */
    fun isBlockedNow(c: Context, pkg: String): Boolean {
        if (!isRestricted(c, pkg)) return false
        if (isExhaustedToday(c, pkg)) return true
        return remainingSeconds(c, pkg) <= 0
    }

    /** وقت فاضل بالميلي ثانية لحد ما المسموح يخلص (0 لو خلص). */
    fun remainingMillis(c: Context, pkg: String): Long = remainingSeconds(c, pkg) * 1000L

    // ---------- Emergency Pass (٢ في اليوم) ----------

    fun emergencyUsedToday(c: Context): Int {
        val s = sp(c)
        if (s.getString(KEY_EMERGENCY_DATE, "") != todayKey()) return 0
        return s.getInt(KEY_EMERGENCY_COUNT, 0)
    }

    fun addEmergencyUse(c: Context) {
        val used = emergencyUsedToday(c)
        sp(c).edit()
            .putString(KEY_EMERGENCY_DATE, todayKey())
            .putInt(KEY_EMERGENCY_COUNT, used + 1)
            .apply()
    }

    /** مفتاح اليوم المحلي (سنة-يوم السنة)، فكل حاجة يومية بتتصفّر نص الليل. */
    private fun todayKey(): String {
        val cal = Calendar.getInstance()
        return "${cal.get(Calendar.YEAR)}-${cal.get(Calendar.DAY_OF_YEAR)}"
    }
}
