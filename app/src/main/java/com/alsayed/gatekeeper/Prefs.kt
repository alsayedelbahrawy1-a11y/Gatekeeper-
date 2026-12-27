package com.alsayed.gatekeeper

import android.content.Context
import android.content.SharedPreferences
import java.util.Calendar

/**
 * كل حالة التطبيق في SharedPreferences واحدة:
 * مفتاح Gemini، التطبيقات المقيدة، نافذة الفتح المؤقتة اللي بيديه الـGatekeeper،
 * وعدّاد الاستخدام (للعرض بس).
 *
 * من نسخة 1.3 مفيش «مسموح يومي»: التطبيق المقيد مقفول من الأول، والفتح بقى نافذة
 * مؤقتة بالدقايق بيديها الـGatekeeper لما يوافق على السبب. أول ما النافذة تخلص،
 * التطبيق بيتقفل تاني وأول فتح بعده بيرجع لشاشة الحجب.
 */
object Prefs {

    private const val FILE = "gatekeeper_prefs"

    private const val KEY_API = "gemini_api_key"

    /** آخر موديل Gemini اتأكد إنه شغال، عشان منرجعش لاسم قديم اتقفل. */
    private const val KEY_MODEL = "gemini_model"
    private const val KEY_BLOCKED = "blocked_packages"

    private const val KEY_EXPIRY_PREFIX = "expiry_"

    /** أقصى نافذة فتح ممكنة، حتى لو الموديل رجّع رقم أكبر. */
    private const val MAX_UNLOCK_MINUTES = 60

    private fun sp(c: Context): SharedPreferences =
        c.applicationContext.getSharedPreferences(FILE, Context.MODE_PRIVATE)

    // ---------- مفتاح Gemini ----------

    fun apiKey(c: Context): String = sp(c).getString(KEY_API, "") ?: ""

    fun setApiKey(c: Context, key: String) {
        sp(c).edit().putString(KEY_API, key.trim()).apply()
    }

    // ---------- الموديل الشغال ----------

    fun modelCache(c: Context): String = sp(c).getString(KEY_MODEL, "") ?: ""

    fun setModelCache(c: Context, model: String) {
        sp(c).edit().putString(KEY_MODEL, model.trim().removePrefix("models/")).apply()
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

    // ---------- نافذة الفتح المؤقتة ----------

    /** وقت نهاية النافذة بالميلي ثانية (0 لو مفيش نافذة شغالة). */
    fun getExpiry(c: Context, pkg: String): Long =
        sp(c).getLong(KEY_EXPIRY_PREFIX + pkg, 0L)

    /** بيدي نافذة فتح من دلوقتي لـ minutes دقيقة. */
    fun setExpiry(c: Context, pkg: String, minutes: Int) {
        if (pkg.isEmpty()) return
        val safe = minutes.coerceIn(1, MAX_UNLOCK_MINUTES)
        sp(c).edit()
            .putLong(KEY_EXPIRY_PREFIX + pkg, System.currentTimeMillis() + safe * 60_000L)
            .apply()
    }

    fun clearExpiry(c: Context, pkg: String) {
        sp(c).edit().remove(KEY_EXPIRY_PREFIX + pkg).apply()
    }

    fun isUnlocked(c: Context, pkg: String): Boolean =
        getExpiry(c, pkg) > System.currentTimeMillis()

    fun unlockRemainingMillis(c: Context, pkg: String): Long {
        val left = getExpiry(c, pkg) - System.currentTimeMillis()
        return if (left > 0L) left else 0L
    }

    /** هل التطبيق ممنوع يتفتح دلوقتي؟ (مقيد ومفيش نافذة فتح شغالة) */
    fun isBlockedNow(c: Context, pkg: String): Boolean =
        isRestricted(c, pkg) && !isUnlocked(c, pkg)

    // ---------- عدّاد الاستخدام (للعرض بس، مش حد يومي) ----------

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

    /** مفتاح اليوم المحلي، فالعدّاد بيتصفّر نص الليل. */
    private fun todayKey(): String {
        val cal = Calendar.getInstance()
        return "${cal.get(Calendar.YEAR)}-${cal.get(Calendar.DAY_OF_YEAR)}"
    }
}
