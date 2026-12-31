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

/** تقدّم كوكبة بعد جلسة: الكوكبة، عدد النجوم الممتلئة، وهل خلصت. */
data class ConstellationProgress(
    val def: ConstellationDef,
    val filled: Int,
    val completed: Boolean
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

    /** Seven titles, one every two levels, ending on the app's own name. */
    val TITLES = listOf("Stargazer", "Watcher", "Seeker", "Keeper", "Navigator", "Sage", "Meridian")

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

    // ---------- constellations ----------

    /** الكوكبات المشتراة بالغبار (فوق اللي اتفتحت بالمستوى). */
    fun purchasedIds(context: Context): Set<String> {
        val raw = Prefs.skyOwnedRaw(context)
        if (raw.isBlank()) return emptySet()
        return try {
            val arr = JSONArray(raw)
            val set = HashSet<String>()
            for (i in 0 until arr.length()) {
                val id = arr.optString(i, "").trim()
                if (id.isNotEmpty()) set.add(id)
            }
            set
        } catch (_: Throwable) {
            emptySet()
        }
    }

    fun isOwned(context: Context, def: ConstellationDef): Boolean {
        if (purchasedIds(context).contains(def.id)) return true
        if (isCompleted(context, def.id)) return true
        if (activeId(context) == def.id) return true
        return levelFor(stardust(context)) >= def.levelGate
    }

    /**
     * تثبيت اللي اتفتح بالمستوى: الشراء بيقلّل الغبار، ومش مطلوب إن كوكبة كانت مفتوحة
     * تقفل تاني لمجرد إن الرصيد نزل. بنسجّل المفتوح بالمستوى في نفس قائمة الملكية.
     */
    fun syncLevelUnlocks(context: Context) {
        val level = levelFor(stardust(context))
        val owned = purchasedIds(context).toMutableSet()
        var changed = false
        for (d in Constellations.ALL) {
            if (level >= d.levelGate && owned.add(d.id)) changed = true
        }
        if (changed) Prefs.setSkyOwnedRaw(context, JSONArray(owned.toList()).toString())
    }

    fun purchase(context: Context, def: ConstellationDef): Boolean {
        syncLevelUnlocks(context)
        if (isOwned(context, def)) return false
        val balance = stardust(context)
        if (balance < def.price) return false
        val owned = ArrayList(purchasedIds(context))
        if (owned.contains(def.id)) return false
        owned.add(def.id)
        Prefs.setSkyOwnedRaw(context, JSONArray(owned).toString())
        Prefs.setSkyStardust(context, balance - def.price)
        return true
    }

    fun activeId(context: Context): String = Prefs.skyActiveId(context)

    fun setActive(context: Context, id: String) {
        Prefs.setSkyActiveId(context, id)
    }

    /** عدد النجوم الممتلئة في كوكبة. */
    fun filledCount(context: Context, id: String): Int {
        val raw = Prefs.skyProgressRaw(context)
        if (raw.isBlank()) return 0
        return try {
            JSONObject(raw).optInt(id, 0).coerceAtLeast(0)
        } catch (_: Throwable) {
            0
        }
    }

    fun completedAt(context: Context, id: String): Long {
        val raw = Prefs.skyCompletedRaw(context)
        if (raw.isBlank()) return 0L
        return try {
            JSONObject(raw).optLong(id, 0L)
        } catch (_: Throwable) {
            0L
        }
    }

    fun isCompleted(context: Context, id: String): Boolean = completedAt(context, id) > 0L

    fun completedIds(context: Context): List<String> =
        Constellations.ALL.map { it.id }.filter { isCompleted(context, it) }

    private fun bumpProgress(context: Context, id: String, value: Int) {
        val raw = Prefs.skyProgressRaw(context)
        val obj = try {
            if (raw.isBlank()) JSONObject() else JSONObject(raw)
        } catch (_: Throwable) {
            JSONObject()
        }
        obj.put(id, value.coerceAtLeast(0))
        Prefs.setSkyProgressRaw(context, obj.toString())
    }

    private fun markCompleted(context: Context, id: String) {
        val raw = Prefs.skyCompletedRaw(context)
        val obj = try {
            if (raw.isBlank()) JSONObject() else JSONObject(raw)
        } catch (_: Throwable) {
            JSONObject()
        }
        obj.put(id, System.currentTimeMillis())
        Prefs.setSkyCompletedRaw(context, obj.toString())
    }

    /** جلسة خلصت: بتكمّل نجمة في الكوكبة النشطة، ولو خلصت بتتقفل وتتحفظ. */
    @Synchronized
    fun advanceActiveConstellation(context: Context): ConstellationProgress? {
        val id = activeId(context)
        if (id.isBlank()) return null
        val def = Constellations.byId(id) ?: return null
        if (isCompleted(context, id)) return null
        if (!isOwned(context, def)) return null
        val before = filledCount(context, id)
        if (before >= def.starCount) {
            markCompleted(context, id)
            return ConstellationProgress(def, def.starCount, true)
        }
        val after = (before + 1).coerceAtMost(def.starCount)
        bumpProgress(context, id, after)
        val done = after >= def.starCount
        if (done) markCompleted(context, id)
        return ConstellationProgress(def, after, done)
    }

    /** موضع كل كوكبة على السما: شبكة ٣ × ٤ عشان مفيش شكل يركب على التاني. */
    fun anchorFor(index: Int): Pair<Float, Float> {
        val col = index % 3
        val row = index / 3
        val x = 0.20f + col * 0.30f
        val y = 0.17f + row * 0.21f
        return x to y
    }

    /** أشكال الكوكبات اللي بتترسم دلوقتي: المكتملة كاملة، والنشطة باللي امتلى منها. */
    fun shapes(context: Context): List<SkyShape> {
        val out = ArrayList<SkyShape>()
        val active = activeId(context)
        Constellations.ALL.forEachIndexed { index, def ->
            val completed = isCompleted(context, def.id)
            val filled = when {
                completed -> def.starCount
                def.id == active -> filledCount(context, def.id)
                else -> 0
            }
            if (filled <= 0) return@forEachIndexed
            val (cx, cy) = anchorFor(index)
            out.add(SkyShape(def, filled, completed, cx, cy, 0.26f, 0.15f))
        }
        return out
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
