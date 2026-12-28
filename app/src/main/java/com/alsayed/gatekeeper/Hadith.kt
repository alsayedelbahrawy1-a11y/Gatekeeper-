package com.alsayed.gatekeeper

import android.content.Context
import org.json.JSONArray
import java.time.LocalDate
import java.util.Calendar

/**
 * حديث النهاردة اللي بيظهر تحت في تاب «النهاردة»: حديث واحد كل يوم من الـ100،
 * والنص بيتقرا زي ما هو من assets/hadith.json من غير أي تعديل.
 *
 * اليوم بيتحدد من نفس التاريخ اللي الستريك وإحصائيات اليوم بيستعملوه (Calendar
 * بتوقيت الجهاز، مش UTC)، فـ:
 * - نفس اليوم بيعرض نفس الحديث دايمًا،
 * - كل يوم بياخد اللي بعده في الليستة،
 * - والليستة بتلف على الـ100 كلها قبل ما تعيد أي حديث.
 *
 * مفيش أي تحكم يدوي، ومفيش حالة بتتخزن: الفهرس بيتحسب من التاريخ كل مرة.
 */
object Hadith {

    private const val ASSET = "hadith.json"

    @Volatile
    private var cached: List<String>? = null

    /** كل النصوص بترتيبها في الملف. */
    fun all(context: Context): List<String> {
        cached?.let { return it }
        val loaded = load(context)
        cached = loaded
        return loaded
    }

    /** حديث النهاردة، أو نص فاضي لو الملف مش مقروء. */
    fun today(context: Context): String {
        val lines = all(context)
        if (lines.isEmpty()) return ""
        val index = Math.floorMod(dayNumber(), lines.size.toLong()).toInt()
        return lines[index]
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

    private fun load(context: Context): List<String> = try {
        val text = String(context.assets.open(ASSET).use { it.readBytes() }, Charsets.UTF_8)
        val arr = JSONArray(text)
        val out = ArrayList<String>(arr.length())
        for (i in 0 until arr.length()) {
            val line = arr.getJSONObject(i).optString("display", "")
            if (line.isNotEmpty()) out.add(line)
        }
        out
    } catch (_: Throwable) {
        emptyList()
    }
}
