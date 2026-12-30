package com.alsayed.gatekeeper

import android.content.Context
import org.json.JSONArray
import java.time.LocalDate
import java.util.Calendar
import java.util.Locale
import kotlin.random.Random

/**
 * حديث النهاردة اللي بيظهر تحت في تاب «النهاردة»: حديث واحد كل يوم من الـ100،
 * وكمان «حديث اللحظة» في شاشة الـHold وأوقات السهر اعتمادًا على حقل theme
 * الموجود جوه assets/hadith.json بدون أي تعديل في الملف.
 */
object Hadith {

    private const val ASSET = "hadith.json"
    private const val UI_PREFS = "gatekeeper_ui_prefs"
    private const val KEY_RECENT_IDS = "recent_hadith_ids"
    private const val RECENT_LIMIT = 5

    data class HadithEntry(
        val id: Int,
        val theme: String,
        val arabic: String,
        val narrator: String,
        val collection: String,
        val book: String,
        val number: String,
        val grade: String,
        val attribution: String,
        val display: String
    )

    enum class HadithMoment {
        HOLD,
        ESCALATED_HOLD,
        LATE_NIGHT,
        FOCUS
    }

    @Volatile
    private var cachedEntries: List<HadithEntry>? = null

    @Volatile
    private var cached: List<String>? = null

    /** كل العناصر الكاملة بترتيبها في الملف. */
    fun entries(context: Context): List<HadithEntry> {
        cachedEntries?.let { return it }
        val loaded = loadEntries(context)
        cachedEntries = loaded
        return loaded
    }

    /** كل النصوص بترتيبها في الملف (متوافق مع تاب النهاردة). */
    fun all(context: Context): List<String> {
        cached?.let { return it }
        val loaded = entries(context).mapNotNull { it.display.takeIf { d -> d.isNotEmpty() } }
        cached = loaded
        return loaded
    }

    fun todayEntry(context: Context): HadithEntry? {
        val list = entries(context).filter { it.display.isNotEmpty() || it.arabic.isNotEmpty() }
        if (list.isEmpty()) return null
        val index = Math.floorMod(dayNumber(), list.size.toLong()).toInt()
        return list[index]
    }

    /** حديث النهاردة، أو نص فاضي لو الملف مش مقروء. */
    fun today(context: Context): String = todayEntry(context)?.display ?: ""

    /**
     * يختار حديث مناسب للموقف (فضل الوقت / العلم / الجد في العمل / الصبر وضبط النفس)
     * مع تجنّب آخر 5 أحاديث اتعرضت عشان مفيش تكرار ممل.
     */
    fun forMoment(context: Context, moment: HadithMoment): HadithEntry? {
        val allEntries = entries(context)
        if (allEntries.isEmpty()) return null

        val keywords = when (moment) {
            HadithMoment.ESCALATED_HOLD -> listOf(
                "patience", "patient", "restraint", "anger", "control", "self", "discipline",
                "tongue", "guard", "time", "waste", "idle", "diligen", "work", "effort",
                "striv", "persist", "steadfast", "deed", "knowledge", "learn", "character", "encourag", "quran", "scholar",
                "صبر", "غضب", "نفس", "لسان", "عمل", "وقت", "رقاق", "أدب", "علم"
            )
            HadithMoment.LATE_NIGHT -> listOf(
                "time", "bless", "health", "spare", "free", "night", "sleep", "rest",
                "balance", "moderat", "body", "right", "hereafter", "patience", "discipline", "character", "encourag", "quran", "scholar",
                "وقت", "فراغ", "صحة", "ليل", "نوم", "رقاق", "صبر", "عمل"
            )
            HadithMoment.HOLD -> listOf(
                "time", "bless", "knowledge", "learn", "seek", "work", "deed", "diligen",
                "effort", "excellence", "ihsan", "sincer", "intention", "patience",
                "discipline", "wisdom", "benefit", "persist", "purpose", "character", "encourag", "quran", "scholar",
                "وقت", "علم", "عمل", "إتقان", "نية", "صبر", "إخلاص", "رقاق"
            )
            HadithMoment.FOCUS -> listOf(
                "knowledge", "learn", "seek", "work", "deed", "excellence", "master",
                "diligen", "effort", "persist", "intention", "benefit",
                "علم", "عمل", "إتقان", "نية"
            )
        }

        val matched = allEntries.filter { entry ->
            val hay = (entry.theme + " " + entry.book + " " + entry.collection).lowercase(Locale.ROOT)
            keywords.any { kw -> hay.contains(kw) }
        }
        val favIds = Prefs.favoriteHadithIds(context)
        val favPool = if ((moment == HadithMoment.HOLD || moment == HadithMoment.ESCALATED_HOLD) && favIds.isNotEmpty()) {
            allEntries.filter { it.id in favIds }
        } else {
            emptyList()
        }
        val pool = when {
            favPool.isNotEmpty() && Random.nextFloat() < 0.65f -> favPool
            matched.isNotEmpty() -> matched
            else -> allEntries
        }

        val recent = readRecentIds(context)
        val fresh = pool.filter { it.id !in recent }
        val finalPool = if (fresh.isNotEmpty()) fresh else pool
        val picked = finalPool[Random.nextInt(finalPool.size)]
        saveRecentId(context, picked.id, recent)
        return picked
    }

    /** نص الإسناد والمصدر لعرضه بهدوء تحت الحديث. */
    fun sourceLine(entry: HadithEntry): String {
        val parts = ArrayList<String>(3)
        if (entry.narrator.isNotBlank()) parts.add("عن ${entry.narrator}")
        if (entry.attribution.isNotBlank()) {
            val num = entry.number.trim()
            parts.add(if (num.isNotBlank()) "${entry.attribution} ($num)" else entry.attribution)
        } else if (entry.collection.isNotBlank()) {
            parts.add(entry.collection)
        }
        if (entry.book.isNotBlank()) parts.add(entry.book)
        return parts.joinToString(" · ")
    }

    /**
     * رقم اليوم من 1970 بتوقيت الجهاز — نفس اليوم اللي Prefs.dayKey بيبنيه من Calendar.
     * LocalDate بتشيل مشاكل التوقيت الصيفي (يوم 23 أو 25 ساعة).
     */
    fun dayNumber(): Long {
        val cal = Calendar.getInstance()
        return LocalDate.of(
            cal.get(Calendar.YEAR),
            cal.get(Calendar.MONTH) + 1,
            cal.get(Calendar.DAY_OF_MONTH)
        ).toEpochDay()
    }

    private fun readRecentIds(context: Context): List<Int> {
        val raw = context.applicationContext
            .getSharedPreferences(UI_PREFS, Context.MODE_PRIVATE)
            .getString(KEY_RECENT_IDS, "") ?: ""
        if (raw.isBlank()) return emptyList()
        return raw.split(",").mapNotNull { it.toIntOrNull() }
    }

    private fun saveRecentId(context: Context, id: Int, previous: List<Int>) {
        val updated = (previous.filter { it != id } + id).takeLast(RECENT_LIMIT)
        context.applicationContext
            .getSharedPreferences(UI_PREFS, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_RECENT_IDS, updated.joinToString(","))
            .apply()
    }

    private fun loadEntries(context: Context): List<HadithEntry> = try {
        val text = String(context.assets.open(ASSET).use { it.readBytes() }, Charsets.UTF_8)
        val arr = JSONArray(text)
        val out = ArrayList<HadithEntry>(arr.length())
        for (i in 0 until arr.length()) {
            val obj = arr.optJSONObject(i) ?: continue
            val display = obj.optString("display", "")
            val arabic = obj.optString("arabic", "")
            if (display.isEmpty() && arabic.isEmpty()) continue
            out.add(
                HadithEntry(
                    id = obj.optInt("id", i + 1),
                    theme = obj.optString("theme", ""),
                    arabic = arabic,
                    narrator = obj.optString("narrator", ""),
                    collection = obj.optString("collection", ""),
                    book = obj.optString("book", ""),
                    number = obj.optString("number", ""),
                    grade = obj.optString("grade", ""),
                    attribution = obj.optString("attribution", ""),
                    display = display
                )
            )
        }
        out
    } catch (_: Throwable) {
        emptyList()
    }
}
