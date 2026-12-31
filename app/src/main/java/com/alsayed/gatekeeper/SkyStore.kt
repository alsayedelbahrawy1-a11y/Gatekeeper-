package com.alsayed.gatekeeper

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.abs

/** نجمة واحدة في سماء التطبيق: موقعها ثابت، وبتتولد مع جلسة خلصت. */
data class SkyStar(
    val id: String,
    val timestamp: Long,
    val x: Float,
    val y: Float,
    val minutes: Int
)

/** نتيجة منح النجوم بعد جلسة: النجمة اللي اتولدت، والغبار اللي اتضاف، والمستوى قبل وبعد. */
data class SkyAward(
    val star: SkyStar,
    val gained: Int,
    val levelBefore: Int,
    val levelAfter: Int
)

/**
 * سماء التطبيق: نجوم بتتجمّع، وغبار نجوم كعملة، ومستويات وألقاب.
 * كل الحساب هنا نقي، والتخزين في Prefs عشان النسخة الاحتياطية تشيله معاها.
 */
object SkyStore {

    /** تكلفة أول مستوى. */
    const val BASE_COST = 300

    /** الزيادة الهادية في تكلفة كل مستوى بعده. */
    const val COST_GROWTH = 25

    /** غبار النجوم لكل دقيقة تركيز. */
    const val STARDUST_PER_MINUTE = 1

    /** مكافأة الجلسة اللي بتخلص من غير أي محاولة فتح لتطبيق محجوب. */
    const val CLEAN_SESSION_BONUS = 10

    /** أقصى عدد نجوم بنحتفظ بيهم؛ الأقدم بيتشال الأول. */
    const val MAX_STARS = 720

    /** سبع ألقاب من راصد لمُرشد. */
    val TITLES = listOf("راصد", "مُتأمّل", "مُثابر", "حافظ", "راسخ", "مُتمكّن", "مُرشد")

    /** غبار النجوم المطلوب للانتقال من [level] للمستوى اللي بعده. */
    fun levelCost(level: Int): Int = BASE_COST + COST_GROWTH * (level.coerceAtLeast(1) - 1)

    /** إجمالي غبار النجوم المطلوب للوصول لبداية [level]. */
    fun stardustToReach(level: Int): Int {
        var total = 0
        for (l in 1 until level.coerceAtLeast(1)) total += levelCost(l)
        return total
    }

    /** المستوى الحالي من إجمالي الغبار. */
    fun levelFor(stardust: Int): Int {
        val total = stardust.coerceAtLeast(0)
        var level = 1
        while (level < 200 && stardustToReach(level + 1) <= total) level++
        return level
    }

    /** اللقب المقابل للمستوى: كل مستويين لقب، وآخر لقب بيفضل معاك. */
    fun titleFor(level: Int): String =
        TITLES[((level.coerceAtLeast(1) - 1) / 2).coerceIn(0, TITLES.lastIndex)]

    /** (المستوى، الغبار جوّه المستوى، المطلوب للمستوى اللي بعده). */
    fun levelProgress(stardust: Int): Triple<Int, Int, Int> {
        val level = levelFor(stardust)
        val floor = stardustToReach(level)
        val need = levelCost(level)
        return Triple(level, (stardust - floor).coerceIn(0, need), need)
    }

    /** غبار النجوم اللي جلسة بمدة [minutes] بتستحقه. */
    fun sessionStardust(minutes: Int, clean: Boolean): Int =
        minutes.coerceAtLeast(1) * STARDUST_PER_MINUTE + if (clean) CLEAN_SESSION_BONUS else 0

    /** موقع ثابت للنجمة من معرّف الجلسة: بيوزّع النجوم على السما بنفس الترتيب كل مرة. */
    fun positionFor(seed: String): Pair<Float, Float> {
        var h = 1125899906842597L
        for (ch in seed) h = 31L * h + ch.code
        val a = (h xor (h ushr 33)).toDouble()
        val b = (h * 6364136223846793005L + 1442695040888963407L)
        val r1 = abs(a % 10007.0) / 10007.0
        val r2 = abs((b xor (b ushr 29)) % 10009L).toDouble() / 10009.0
        val x = (0.07 + r1 * 0.86).toFloat()
        val y = (0.07 + r2 * 0.78).toFloat()
        return x to y
    }

    fun stars(context: Context): List<SkyStar> {
        val raw = Prefs.skyStarsRaw(context)
        if (raw.isBlank()) return emptyList()
        return try {
            val arr = JSONArray(raw)
            val list = ArrayList<SkyStar>(arr.length())
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val id = o.optString("id", "")
                if (id.isBlank()) continue
                list.add(
                    SkyStar(
                        id = id,
                        timestamp = o.optLong("ts", 0L),
                        x = o.optDouble("x", 0.5).toFloat().coerceIn(0f, 1f),
                        y = o.optDouble("y", 0.5).toFloat().coerceIn(0f, 1f),
                        minutes = o.optInt("m", 0).coerceAtLeast(0)
                    )
                )
            }
            list
        } catch (_: Throwable) {
            emptyList()
        }
    }

    fun stardust(context: Context): Int = Prefs.skyStardust(context)

    fun level(context: Context): Int = levelFor(stardust(context))

    fun title(context: Context): String = titleFor(level(context))

    /**
     * بتسجّل نجمة الجلسة وغبارها مرة واحدة. آمنة للتكرار: لو النجمة بنفس المعرّف موجودة مش بتتضاف تاني.
     */
    @Synchronized
    fun awardForSession(context: Context, sessionId: String, minutes: Int, clean: Boolean): SkyAward? {
        val id = sessionId.ifBlank { "s_${System.currentTimeMillis()}" }
        val existing = stars(context)
        if (existing.any { it.id == id }) return null
        val gained = sessionStardust(minutes, clean)
        val before = stardust(context)
        val after = before + gained
        val (x, y) = positionFor(id)
        val star = SkyStar(
            id = id,
            timestamp = System.currentTimeMillis(),
            x = x,
            y = y,
            minutes = minutes.coerceAtLeast(1)
        )
        val list = ArrayList<SkyStar>(existing.size + 1)
        list.addAll(existing)
        list.add(star)
        while (list.size > MAX_STARS) list.removeAt(0)
        Prefs.setSkyStarsRaw(context, encode(list))
        Prefs.setSkyStardust(context, after)
        Prefs.setSkyLastAward(context, gained, levelFor(after))
        return SkyAward(star, gained, levelFor(before), levelFor(after))
    }

    private fun encode(list: List<SkyStar>): String {
        val arr = JSONArray()
        for (s in list) {
            arr.put(
                JSONObject().apply {
                    put("id", s.id)
                    put("ts", s.timestamp)
                    put("x", s.x.toDouble())
                    put("y", s.y.toDouble())
                    put("m", s.minutes)
                }
            )
        }
        return arr.toString()
    }
}
