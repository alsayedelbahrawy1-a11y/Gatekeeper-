package com.alsayed.gatekeeper

import android.content.Context
import android.content.SharedPreferences
import java.util.Calendar

/**
 * كل حالة التطبيق في SharedPreferences واحدة:
 * مفتاح Gemini، التطبيقات المقيدة وحدودها، استهلاك كل تطبيق النهاردة،
 * والسماح المؤقت اللي بيديه الـGatekeeper.
 */
object Prefs {

    private const val FILE = "gatekeeper_prefs"

    private const val KEY_API = "gemini_api_key"
    private const val KEY_BLOCKED = "blocked_packages"
    private const val KEY_EMERGENCY_DATE = "emergency_date"
    private const val KEY_EMERGENCY_COUNT = "emergency_count"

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

    fun remainingSeconds(c: Context, pkg: String): Int {
        val limitSeconds = limitMinutes(c, pkg) * 60
        return (limitSeconds - usageSecondsToday(c, pkg)).coerceAtLeast(0)
    }

    // ---------- السماح المؤقت ----------

    fun bypassUntil(c: Context, pkg: String): Long = sp(c).getLong("bypass_" + pkg, 0L)

    fun setBypassUntil(c: Context, pkg: String, until: Long) {
        sp(c).edit().putLong("bypass_" + pkg, until).apply()
    }

    fun isBypassed(c: Context, pkg: String): Boolean = System.currentTimeMillis() < bypassUntil(c, pkg)

    // ---------- نهاية السماح المؤقت (اللي بيتجدول عليه الطرد) ----------

    /** وقت نهاية السماح بالميلي ثانية، أو 0 لو مفيش سماح. */
    fun getExpiry(c: Context, pkg: String): Long = sp(c).getLong("bypass_" + pkg, 0L)

    fun setExpiry(c: Context, pkg: String, at: Long) {
        sp(c).edit().putLong("bypass_" + pkg, at).apply()
    }

    fun clearExpiry(c: Context, pkg: String) {
        sp(c).edit().remove("bypass_" + pkg).apply()
    }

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

    private fun todayKey(): String {
        val cal = Calendar.getInstance()
        return "${cal.get(Calendar.YEAR)}-${cal.get(Calendar.DAY_OF_YEAR)}"
    }
}
