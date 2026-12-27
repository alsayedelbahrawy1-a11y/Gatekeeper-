package com.alsayed.gatekeeper

import android.content.Context
import android.content.SharedPreferences

/**
 * كل حالة التطبيق في SharedPreferences واحدة اسمها gatekeeper_prefs
 * (الخدمة بتسجّل listener على نفس الاسم، فمتغيّرش الاسم):
 * مفتاح Gemini، التطبيقات المقيدة، ونافذة الفتح المؤقتة اللي بيديه الـGatekeeper.
 */
object Prefs {

    const val FILE = "gatekeeper_prefs"

    private const val KEY_API = "gemini_api_key"
    private const val KEY_BLOCKED = "blocked_packages"
    private const val KEY_EXPIRY_PREFIX = "expiry_"
    private const val KEY_SESSION_END = "session_end_at"
    private const val KEY_SESSION_MINUTES = "session_minutes"

    /** أقصى نافذة فتح ممكنة، حتى لو الموديل رجّع رقم أكبر. */
    private const val MAX_UNLOCK_MINUTES = 60

    /** أقصى طول جلسة تركيز (10 ساعات) — حماية من رقم غلط في الحقل المخصص. */
    private const val MAX_SESSION_MINUTES = 600

    private fun sp(c: Context): SharedPreferences =
        c.applicationContext.getSharedPreferences(FILE, Context.MODE_PRIVATE)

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
        sp(c).edit()
            .putLong(KEY_EXPIRY_PREFIX + pkg, System.currentTimeMillis() + safe * 60_000L)
            .apply()
    }

    fun clearExpiry(c: Context, pkg: String) {
        sp(c).edit().remove(KEY_EXPIRY_PREFIX + pkg).apply()
    }

    fun isUnlocked(c: Context, pkg: String): Boolean =
        getExpiry(c, pkg) > System.currentTimeMillis()

    // ---------- جلسة التركيز (Pomodoro) ----------

    /** وقت نهاية الجلسة بالميلي ثانية (0 لو مفيش جلسة). */
    fun getSessionEnd(c: Context): Long = sp(c).getLong(KEY_SESSION_END, 0L)

    /** طول الجلسة بالدقايق اللي ابدأت بيه (للعداد والنسبة). */
    fun getSessionMinutes(c: Context): Int = sp(c).getInt(KEY_SESSION_MINUTES, 0)

    fun isSessionActive(c: Context): Boolean =
        getSessionEnd(c) > System.currentTimeMillis()

    fun sessionLeftMs(c: Context): Long {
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
        }
        editor.putLong(KEY_SESSION_END, end)
        editor.putInt(KEY_SESSION_MINUTES, safe)
        editor.apply()
        return end
    }

    fun endSession(c: Context) {
        sp(c).edit().remove(KEY_SESSION_END).remove(KEY_SESSION_MINUTES).apply()
    }
}
