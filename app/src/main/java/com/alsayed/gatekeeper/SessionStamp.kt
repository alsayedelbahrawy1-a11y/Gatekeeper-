package com.alsayed.gatekeeper

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.text.Layout
import android.text.StaticLayout
import android.text.TextDirectionHeuristics
import android.text.TextPaint
import android.text.TextUtils
import android.util.LruCache
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * طابع الجلسة: ورقة مطبوعة واحدة بتحكي جلسة واحدة.
 * كل حاجة فيه مرسومة بالكود، ومفيش أي صورة أو ملف من برّه.
 * المرجع البصري: awareness-archive-v7 — نفس النسب والألوان وتقنيات الطباعة.
 */
enum class StampIssue(val title: String) {
    ARCH("W01"),
    BOTANICAL("W02"),
    ASTRO("W03");

    /** ورق كل درجة، من الأولى للخامسة. */
    fun paper(grade: Int): Int = when (this) {
        ARCH -> when (grade) {
            1 -> 0xFFEDE0CA.toInt()
            2 -> 0xFFF7F2E7.toInt()
            3 -> 0xFFEFE2CC.toInt()
            4 -> 0xFF252A2E.toInt()
            else -> 0xFF100E0B.toInt()
        }
        BOTANICAL -> when (grade) {
            1 -> 0xFFD8E6D2.toInt()
            2 -> 0xFFE8F1E5.toInt()
            3 -> 0xFFC7DAC5.toInt()
            4 -> 0xFF1C2B26.toInt()
            else -> 0xFF0C1210.toInt()
        }
        ASTRO -> when (grade) {
            1 -> 0xFFD6DFEA.toInt()
            2 -> 0xFFE9EEF5.toInt()
            3 -> 0xFFC5D3E3.toInt()
            4 -> 0xFF1D2430.toInt()
            else -> 0xFF0D0F14.toInt()
        }
    }

    /** حبر الورقة: غامق على الورق الفاتح، فاتح على الغامق. */
    fun ink(grade: Int): Int {
        val dark = grade >= 4
        return when (this) {
            ARCH -> if (dark) 0xFFE4DFD4.toInt() else 0xFF1E211D.toInt()
            BOTANICAL -> if (dark) 0xFFDCE8E1.toInt() else 0xFF192B24.toInt()
            ASTRO -> if (dark) 0xFFDCE3EE.toInt() else 0xFF182636.toInt()
        }
    }

    /** حبر الختم التاني، للدرجتين التالتة والرابعة بس. */
    fun accent(grade: Int): Int {
        val dark = grade >= 4
        return when (this) {
            ARCH -> if (dark) 0xFFBF5F54.toInt() else 0xFF7E2E26.toInt()
            BOTANICAL -> if (dark) 0xFF6BA894.toInt() else 0xFF1D5446.toInt()
            ASTRO -> if (dark) 0xFF7FA5D1.toInt() else 0xFF1E3D66.toInt()
        }
    }

    /** قطر ثقب الخرم كنسبة من عرض الورقة. */
    fun perfBase(): Float = when (this) {
        ARCH -> 0.022f
        BOTANICAL -> 0.030f
        ASTRO -> 0.017f
    }

    /** المسافة بين ثقبين كنسبة من نصف القطر. */
    fun perfStep(): Float = when (this) {
        ARCH -> 2.08f
        BOTANICAL -> 2.24f
        ASTRO -> 2.02f
    }
}

/** شكل الطابع: الشهر هو اللي بيحدده (JAN=PORTRAIT, FEB=LANDSCAPE, MAR=WIDE...). */
enum class StampFormat { PORTRAIT, LANDSCAPE, WIDE }

/** الزخرفة الداخلية: بتتبدّل عبر الـ 4 مذكرات الثابتة جوه كل شهر. */
enum class StampMotif { ARCH, BOTANICAL, ASTRO, CONTOUR }

/** كل اللي الطابع محتاجه، محسوب من الجلسة نفسها. */
data class StampSpec(
    val sessionId: String,
    val task: String,
    val minutes: Int,
    val startMinuteOfDay: Int,
    val endMinuteOfDay: Int,
    val dateLabel: String,
    val holds: List<Int>,
    val passes: List<Int>,
    val grade: Int,
    val issue: StampIssue,
    val format: StampFormat,
    val motif: StampMotif = StampMotif.ARCH,
    val dayMonthLabel: String = "",
    val yearLabel: String = "",
    val isImperforate: Boolean = false
) {
    val timeWindow: String get() = fmtTime(startMinuteOfDay) + " \u2013 " + fmtTime(endMinuteOfDay)

    fun signature(): String = buildString(128) {
        append(sessionId).append('|').append(grade).append('|').append(issue.name)
        append('|').append(format.name).append('|').append(motif.name).append('|')
        append(isImperforate).append('|').append(minutes).append('|')
        append(startMinuteOfDay).append('|').append(dateLabel).append('|')
        append(dayMonthLabel).append('|').append(yearLabel).append('|')
        append(task).append('|').append(holds.joinToString(",")).append('|')
        append(passes.joinToString(","))
    }

    companion object {
        fun fmtTime(totalMin: Int): String {
            val m = ((totalMin % 1440) + 1440) % 1440
            val hh = (m / 60).toString().padStart(2, '0')
            val mm = (m % 60).toString().padStart(2, '0')
            return "$hh:$mm"
        }
    }
}

/** بيرسم الطابع على Canvas، وبيكاش البت MAP بحجم العرض الفعلي. */
object SessionStamp {

    const val CACHE_BYTES = 8 * 1024 * 1024

    private val cache = object : LruCache<String, Bitmap>(CACHE_BYTES) {
        override fun sizeOf(key: String, value: Bitmap): Int = value.byteCount
    }

    fun bitmap(
        spec: StampSpec,
        widthPx: Int,
        heightPx: Int,
        hideTask: Boolean = false
    ): Bitmap? {
        if (widthPx <= 0 || heightPx <= 0) return null
        val key = spec.signature() + "|priv:" + hideTask + "@" + widthPx + "x" + heightPx
        cache.get(key)?.let { return it }
        val bmp = Bitmap.createBitmap(widthPx, heightPx, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        draw(canvas, spec, widthPx.toFloat(), heightPx.toFloat(), hideTask)
        cache.put(key, bmp)
        return bmp
    }

    fun clearCache() = cache.evictAll()

    /** أبعاد التصميم لكل شكل، والنسب كلها متحسوبة عليها. */
    private fun designW(format: StampFormat): Float = when (format) {
        StampFormat.PORTRAIT -> 256f
        StampFormat.LANDSCAPE -> 368f
        StampFormat.WIDE -> 412f
    }

    private fun designH(format: StampFormat): Float = when (format) {
        StampFormat.PORTRAIT -> 380f
        StampFormat.LANDSCAPE -> 252f
        StampFormat.WIDE -> 216f
    }

    /** نسبة الطابع نفسه، عشان الصندوق اللي حواليه يبقى على نفس المقاس. */
    fun aspect(format: StampFormat): Float = designH(format) / designW(format)

    fun draw(
        canvas: Canvas,
        spec: StampSpec,
        w: Float,
        h: Float,
        hideTask: Boolean = false
    ) {
        val W = designW(spec.format)
        val H = designH(spec.format)
        if (W <= 0f || H <= 0f) return
        canvas.save()
        canvas.scale(w / W, h / H)

        val grade = spec.grade.coerceIn(1, 5)
        val imperf = spec.isImperforate
        val dark = imperf || grade >= 4
        val gold = imperf || grade == 5
        val paper = if (imperf) 0xFF14110B.toInt() else spec.issue.paper(grade)
        val ink = spec.issue.ink(grade)
        val mainInk = if (gold) 0xFFEBD08A.toInt() else ink
        val sealInk = when {
            gold -> 0xFFE2BE78.toInt()
            grade >= 3 -> spec.issue.accent(grade)
            else -> ink
        }
        val ruleCol = if (gold) 0xFFE2BE78.toInt() else ink
        val perfR = max(0.015f, spec.issue.perfBase() + perfDelta(grade))
        val perfStep = spec.issue.perfStep()
        val paperPath = if (imperf) {
            Path().apply { addRect(0f, 0f, W, H, Path.Direction.CW) }
        } else {
            buildPerforatedPath(W, H, W * perfR, perfStep)
        }

        // Clip cleanly to the perforated silhouette instead of PorterDuff.CLEAR so stamps compose over DailyReceipt paper.
        canvas.save()
        canvas.clipPath(paperPath)

        val paperPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = paper }
        canvas.drawRect(0f, 0f, W, H, paperPaint)
        drawFibers(canvas, spec.issue, if (dark) 4 else grade, W, H)

        val goldShader = if (gold) goldGradient(W, H) else null

        val geo = geometry(spec.format)
        drawBorder(canvas, W, H, geo, spec.motif, if (gold) 5 else grade, ruleCol, imperf)

        if (dark) drawEmbossRing(canvas, geo.sealCx, geo.sealCy, geo.rOut + 4.5f, true)
        drawCollar(canvas, geo, spec.motif, if (gold) 5 else grade, sealInk, goldShader)
        drawFigure(canvas, geo, spec.motif, spec.startMinuteOfDay, spec.minutes, sealInk, goldShader)
        drawSealArc(canvas, geo, spec.minutes, spec.holds, spec.passes, mainInk, paper)
        drawCrest(canvas, geo.crestX, geo.crestY, geo.crestScale, if (gold) 0xFFE2BE78.toInt() else mainInk)
        drawBrand(canvas, geo, mainInk, ruleCol)
        drawNumeral(canvas, geo, spec.issue, spec.minutes, mainInk, ruleCol)
        drawTask(canvas, geo, spec.task, mainInk, hideTask, grade, imperf)

        val bridgeText = spec.dayMonthLabel.ifBlank { spec.dateLabel }
        val yearText = spec.yearLabel
        drawSwissBridgePostmark(
            canvas, geo.pmCx, geo.pmCy, geo.pmR, geo.pmRotDeg,
            if (gold) 0xFFE2BE78.toInt() else ink,
            if (gold) 0.50f else 0.45f,
            spec.timeWindow, bridgeText, yearText
        )

        canvas.restore()

        // إطار واضح لسنون التخريم على الورق الغامق والذهبي، وإطار قطع مستقيم مميّز للـ Imperforate.
        if (!imperf && grade >= 4) {
            val rimPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                color = if (grade == 5) 0xFFE8CA7E.toInt() else 0xFFE4DFD4.toInt()
                alpha = if (grade == 5) 210 else 142
                strokeWidth = if (grade == 5) 1.6f else 1.25f
            }
            canvas.drawPath(paperPath, rimPaint)
        } else if (imperf) {
            val cutPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                color = 0xFFE8CA7E.toInt()
                alpha = 225
                strokeWidth = 1.4f
            }
            canvas.drawRect(0.7f, 0.7f, W - 0.7f, H - 0.7f, cutPaint)
        }

        canvas.restore()
    }

    private fun perfDelta(grade: Int): Float = when (grade) {
        1 -> 0.004f
        2 -> 0.001f
        3 -> 0.000f
        4 -> -0.001f
        else -> -0.002f
    }

    private class Geo(
        val W: Float,
        val H: Float,
        val outer: Float,
        val inner: Float,
        val sealCx: Float,
        val sealCy: Float,
        val rOut: Float,
        val rIn: Float,
        val pmCx: Float,
        val pmCy: Float,
        val pmR: Float,
        val pmRotDeg: Float,
        val crestX: Float,
        val crestY: Float,
        val crestScale: Float,
        val brandY: Float,
        val ruleY: Float,
        val numeralY: Float,
        val rule2Y: Float,
        val taskY: Float,
        val taskWidth: Float,
        val landscapeSplit: Boolean
    )

    private fun geometry(format: StampFormat): Geo = when (format) {
        StampFormat.PORTRAIT -> Geo(
            W = 256f, H = 380f, outer = 16f, inner = 22f,
            sealCx = 128f, sealCy = 146f, rOut = 58f, rIn = 47.5f,
            pmCx = 48f, pmCy = 342f, pmR = 44f, pmRotDeg = -8f,
            crestX = 128f, crestY = 40f, crestScale = 0.46f,
            brandY = 67f, ruleY = 77f, numeralY = 238f, rule2Y = 252f, taskY = 278f,
            taskWidth = 196f, landscapeSplit = false
        )
        StampFormat.LANDSCAPE -> Geo(
            W = 368f, H = 252f, outer = 14f, inner = 20f,
            sealCx = 102f, sealCy = 106f, rOut = 56f, rIn = 46f,
            pmCx = 52f, pmCy = 212f, pmR = 41f, pmRotDeg = -8f,
            crestX = 274f, crestY = 56f, crestScale = 0.44f,
            brandY = 84f, ruleY = 95f, numeralY = 142f, rule2Y = 158f, taskY = 186f,
            taskWidth = 152f, landscapeSplit = true
        )
        StampFormat.WIDE -> Geo(
            W = 412f, H = 216f, outer = 14f, inner = 20f,
            sealCx = 98f, sealCy = 95f, rOut = 49f, rIn = 40.5f,
            pmCx = 48f, pmCy = 182f, pmR = 37f, pmRotDeg = -7f,
            crestX = 292f, crestY = 48f, crestScale = 0.40f,
            brandY = 74f, ruleY = 85f, numeralY = 125f, rule2Y = 139f, taskY = 166f,
            taskWidth = 194f, landscapeSplit = true
        )
    }

    private fun goldGradient(W: Float, H: Float): Shader = LinearGradient(
        0f, 0f, W, H,
        intArrayOf(
            0xFFC9A452.toInt(), 0xFFE8CA7E.toInt(), 0xFFFFF1B8.toInt(),
            0xFFE2BE78.toInt(), 0xFFF4DE9A.toInt(), 0xFFC7A049.toInt()
        ),
        floatArrayOf(0f, 0.24f, 0.46f, 0.68f, 0.86f, 1f),
        Shader.TileMode.CLAMP
    )

    /** ألياف الورق: خطوط خفيفة ثابتة، مش عشوائية. */
    private fun drawFibers(canvas: Canvas, issue: StampIssue, grade: Int, W: Float, H: Float) {
        val dark = grade >= 4
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = if (dark) Color.WHITE else 0xFF3C362C.toInt()
            strokeWidth = 0.6f
        }
        when (issue) {
            StampIssue.BOTANICAL -> {
                paint.alpha = if (dark) 14 else 19
                var x = 0f
                while (x < W) {
                    canvas.drawLine(x, 0f, x, H, paint)
                    x += 14f
                }
                paint.alpha = if (dark) 6 else 7
                paint.strokeWidth = 0.45f
                var y = 0f
                while (y < H) {
                    canvas.drawLine(0f, y, W, y, paint)
                    y += 7f
                }
            }
            StampIssue.ASTRO -> {
                paint.alpha = if (dark) 9 else 11
                paint.strokeWidth = 0.5f
                var y = 0f
                while (y < H) {
                    canvas.drawLine(0f, y, W, y, paint)
                    y += 12f
                }
            }
            StampIssue.ARCH -> {
                val base = if (dark) 10 else 20
                var ty = 0f
                while (ty < H) {
                    var tx = 0f
                    while (tx < W) {
                        paint.alpha = base
                        paint.strokeWidth = 0.6f
                        canvas.drawLine(tx + 2f, ty + 6f, tx + 7f, ty + 6f, paint)
                        paint.alpha = (base * 0.8f).roundToInt()
                        canvas.drawLine(tx + 17f, ty + 18f, tx + 21f, ty + 18f, paint)
                        paint.alpha = (base * 0.75f).roundToInt()
                        paint.strokeWidth = 1.0f
                        canvas.drawLine(tx + 10f, ty + 23f, tx + 11.2f, ty + 23f, paint)
                        tx += 28f
                    }
                    ty += 28f
                }
            }
        }
    }

    private fun drawBorder(canvas: Canvas, W: Float, H: Float, geo: Geo, motif: StampMotif, grade: Int, col: Int, imperf: Boolean) {
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            color = col
        }
        if (imperf) {
            p.strokeWidth = 1.35f
            p.alpha = 230
            val o = geo.outer - 4f
            canvas.drawRect(o, o, W - o, H - o, p)
            p.strokeWidth = 0.65f
            p.alpha = 135
            val i = geo.outer + 1.5f
            canvas.drawRect(i, i, W - i, H - i, p)
            // علامات قص أركان مستقيمة (Crop Ticks) لتمييز Imperforate عن G5 المخرّم.
            p.strokeWidth = 1.0f
            p.alpha = 190
            val tk = 6f
            canvas.drawLine(0f, o, tk, o, p); canvas.drawLine(o, 0f, o, tk, p)
            canvas.drawLine(W - tk, o, W, o, p); canvas.drawLine(W - o, 0f, W - o, tk, p)
            canvas.drawLine(0f, H - o, tk, H - o, p); canvas.drawLine(o, H - tk, o, H, p)
            canvas.drawLine(W - tk, H - o, W, H - o, p); canvas.drawLine(W - o, H - tk, W - o, H, p)
            return
        }
        if (motif == StampMotif.ASTRO) return
        p.strokeWidth = if (motif == StampMotif.ARCH) 1.0f else 0.88f
        p.alpha = if (grade == 5) 173 else if (motif == StampMotif.CONTOUR) 120 else 145
        canvas.drawRect(geo.outer, geo.outer, W - geo.outer, H - geo.outer, p)
        if (motif == StampMotif.CONTOUR) {
            p.strokeWidth = 0.7f
            p.alpha = 140
            canvas.drawLine(W * 0.5f, geo.outer - 4f, W * 0.5f, geo.outer + 4f, p)
            canvas.drawLine(W * 0.5f, H - geo.outer - 4f, W * 0.5f, H - geo.outer + 4f, p)
            return
        }
        if (grade < 2) return

        if (motif == StampMotif.ARCH) {
            p.strokeWidth = 0.72f
            p.alpha = 128
            canvas.drawRect(geo.inner, geo.inner, W - geo.inner, H - geo.inner, p)
            val off = geo.inner + 8.5f
            val corners = arrayOf(
                floatArrayOf(off, off), floatArrayOf(W - off, off),
                floatArrayOf(off, H - off), floatArrayOf(W - off, H - off)
            )
            p.alpha = 158
            for (c in corners) {
                val path = Path().apply {
                    moveTo(c[0], c[1] - 5f)
                    lineTo(c[0] + 5f, c[1])
                    lineTo(c[0], c[1] + 5f)
                    lineTo(c[0] - 5f, c[1])
                    close()
                }
                canvas.drawPath(path, p)
                val dot = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = col; alpha = 158 }
                canvas.drawCircle(c[0], c[1], 1.4f, dot)
            }
        } else {
            // أركان نباتية: ربع دايرة مقعّرة + ثلاث شُعيرات
            val cr = 16f
            p.strokeWidth = 0.8f
            p.alpha = 133
            val rect = RectF()
            val corners = arrayOf(
                floatArrayOf(geo.outer, geo.outer, 1f, 1f),
                floatArrayOf(W - geo.outer, geo.outer, -1f, 1f),
                floatArrayOf(geo.outer, H - geo.outer, 1f, -1f),
                floatArrayOf(W - geo.outer, H - geo.outer, -1f, -1f)
            )
            val ray = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                color = col
                strokeWidth = 0.55f
                alpha = 77
            }
            for (c in corners) {
                val x = c[0]; val y = c[1]; val dx = c[2]; val dy = c[3]
                val left = if (dx > 0) x else x - cr
                val top = if (dy > 0) y else y - cr
                rect.set(left, top, left + cr, top + cr)
                val startAngle = when {
                    dx > 0 && dy > 0 -> 90f
                    dx < 0 && dy > 0 -> 180f
                    dx > 0 && dy < 0 -> 0f
                    else -> 270f
                }
                canvas.drawArc(rect, startAngle, 90f, false, p)
                for (t in floatArrayOf(0.25f, 0.5f, 0.75f)) {
                    val ang = t * PI.toFloat() * 0.5f
                    val ax = x + dx * cos(ang) * cr
                    val ay = y + dy * sin(ang) * cr
                    canvas.drawLine(x, y, ax, ay, ray)
                }
            }
        }
    }

    /** بروز جاف مسطّح: حلقتين متزحزحتين، من غير أي ظل داكن. */
    private fun drawEmbossRing(canvas: Canvas, cx: Float, cy: Float, r: Float, dark: Boolean) {
        val hi = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            color = Color.WHITE
            alpha = if (dark) 51 else 199
            strokeWidth = 0.9f
        }
        val sh = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            color = Color.BLACK
            alpha = if (dark) 82 else 46
            strokeWidth = 0.9f
        }
        canvas.drawCircle(cx - 0.7f, cy - 0.7f, r, hi)
        canvas.drawCircle(cx + 0.8f, cy + 0.8f, r, sh)
    }

    private fun drawCollar(canvas: Canvas, geo: Geo, motif: StampMotif, grade: Int, sealInk: Int, goldShader: Shader?) {
        val cx = geo.sealCx
        val cy = geo.sealCy
        val rOut = geo.rOut
        val rIn = geo.rIn
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            color = sealInk
            goldShader?.let { shader = it }
        }
        if (grade == 1) {
            p.strokeWidth = 1.1f
            p.alpha = 189
            canvas.drawCircle(cx, cy, rOut - 1f, p)
            p.strokeWidth = 0.65f
            p.alpha = 87
            canvas.drawCircle(cx, cy, rIn, p)
            return
        }
        p.strokeWidth = if (grade == 5) 1.2f else 1.0f
        p.alpha = 224
        canvas.drawCircle(cx, cy, rOut, p)

        val tick = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            color = sealInk
            goldShader?.let { shader = it }
        }
        when (motif) {
            StampMotif.ARCH -> {
                for (i in 0 until 120) {
                    val a = (i / 120f) * PI.toFloat() * 2f
                    val t0 = if (i % 5 == 0) rIn + 1.0f else rIn + 3.2f
                    tick.strokeWidth = if (i % 5 == 0) 0.9f else 0.52f
                    tick.alpha = if (i % 5 == 0) 209 else 112
                    canvas.drawLine(
                        cx + cos(a) * t0, cy + sin(a) * t0,
                        cx + cos(a) * (rOut - 1.4f), cy + sin(a) * (rOut - 1.4f), tick
                    )
                }
            }
            StampMotif.BOTANICAL -> {
                val rMid = (rOut + rIn) * 0.5f
                val path = Path()
                val steps = 160
                for (i in 0..steps) {
                    val ang = (i / steps.toFloat()) * PI.toFloat() * 2f
                    val rr = rMid + sin(ang * 24f) * 2.8f
                    val x = cx + cos(ang) * rr
                    val y = cy + sin(ang) * rr
                    if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
                }
                tick.strokeWidth = 0.9f
                tick.alpha = 173
                canvas.drawPath(path, tick)
            }
            StampMotif.ASTRO -> {
                for (i in 0 until 36) {
                    val a = (i / 36f) * PI.toFloat() * 2f
                    val card = i % 9 == 0
                    val t0 = when {
                        card -> rIn - 2f
                        i % 3 == 0 -> rIn + 1.2f
                        else -> rIn + 4f
                    }
                    val t1 = if (card) rOut + 2.5f else rOut - 1.5f
                    tick.strokeWidth = if (card) 1.4f else 0.7f
                    tick.alpha = if (card) 230 else 133
                    canvas.drawLine(
                        cx + cos(a) * t0, cy + sin(a) * t0,
                        cx + cos(a) * t1, cy + sin(a) * t1, tick
                    )
                }
            }
            StampMotif.CONTOUR -> {
                for (i in 0 until 24) {
                    val a = (i / 24f) * PI.toFloat() * 2f
                    val card = i % 6 == 0
                    val t0 = if (card) rIn - 1f else rIn + 3f
                    val t1 = if (card) rOut + 1.5f else rOut - 1.2f
                    tick.strokeWidth = if (card) 1.25f else 0.6f
                    tick.alpha = if (card) 224 else 118
                    canvas.drawLine(
                        cx + cos(a) * t0, cy + sin(a) * t0,
                        cx + cos(a) * t1, cy + sin(a) * t1, tick
                    )
                }
            }
        }
        p.strokeWidth = 0.95f
        p.alpha = 219
        canvas.drawCircle(cx, cy, rIn, p)
    }

    /** الشكل الواحد المتصل جوه الختم: معامِلاته من أرقام الجلسة نفسها. */
    private fun drawFigure(canvas: Canvas, geo: Geo, motif: StampMotif, startMin: Int, dur: Int, sealInk: Int, goldShader: Shader?) {
        val cx = geo.sealCx
        val cy = geo.sealCy
        val rMax = geo.rIn - 11.5f
        if (rMax <= 2f) return
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            color = sealInk
            goldShader?.let { shader = it }
            strokeWidth = 1.1f
            strokeJoin = Paint.Join.MITER
        }
        val rot = (startMin % 60) * 1.5f

        when (motif) {
            StampMotif.ARCH -> {
                val sides = when {
                    dur <= 25 -> 5
                    dur <= 45 -> 6
                    dur <= 60 -> 8
                    dur <= 90 -> 10
                    else -> 12
                }
                val rOuter = rMax * 0.88f
                val rInner = rMax * (0.46f + (startMin % 18) / 100f)
                val outerX = FloatArray(sides)
                val outerY = FloatArray(sides)
                val innerX = FloatArray(sides)
                val innerY = FloatArray(sides)
                for (i in 0 until sides) {
                    val a = (i / sides.toFloat()) * PI.toFloat() * 2f - PI.toFloat() / 2f
                    val b = a + PI.toFloat() / sides
                    outerX[i] = cx + cos(a) * rOuter
                    outerY[i] = cy + sin(a) * rOuter
                    innerX[i] = cx + cos(b) * rInner
                    innerY[i] = cy + sin(b) * rInner
                }
                canvas.save()
                canvas.rotate(rot, cx, cy)
                val outerPath = Path()
                val innerPath = Path()
                for (i in 0 until sides) {
                    if (i == 0) {
                        outerPath.moveTo(outerX[i], outerY[i])
                        innerPath.moveTo(innerX[i], innerY[i])
                    } else {
                        outerPath.lineTo(outerX[i], outerY[i])
                        innerPath.lineTo(innerX[i], innerY[i])
                    }
                }
                outerPath.close()
                innerPath.close()
                canvas.drawPath(outerPath, p)
                canvas.drawPath(innerPath, p)
                for (i in 0 until sides) {
                    val ni = (i + 1) % sides
                    canvas.drawLine(outerX[i], outerY[i], innerX[i], innerY[i], p)
                    canvas.drawLine(outerX[ni], outerY[ni], innerX[i], innerY[i], p)
                }
                canvas.drawCircle(cx, cy, rInner * 0.36f, p)
                canvas.restore()
            }
            StampMotif.BOTANICAL -> {
                val petals = when {
                    dur <= 25 -> 6
                    dur <= 60 -> 8
                    dur <= 90 -> 10
                    else -> 12
                }
                val tipR = rMax * 0.90f
                val ctrlW = rMax * (0.20f + (startMin % 20) / 160f)
                canvas.save()
                canvas.rotate(rot * 0.4f, cx, cy)
                val petal = Path()
                for (i in 0 until petals) {
                    canvas.save()
                    canvas.rotate((i / petals.toFloat()) * 360f, cx, cy)
                    petal.reset()
                    petal.moveTo(cx, cy - 5f)
                    petal.quadTo(cx + ctrlW, cy - tipR * 0.58f, cx, cy - tipR)
                    petal.quadTo(cx - ctrlW, cy - tipR * 0.58f, cx, cy - 5f)
                    petal.close()
                    canvas.drawPath(petal, p)
                    val vein = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        style = Paint.Style.STROKE
                        color = sealInk
                        goldShader?.let { shader = it }
                        strokeWidth = 0.7f
                        alpha = 115
                    }
                    canvas.drawLine(cx, cy - 8f, cx, cy - tipR * 0.80f, vein)
                    canvas.restore()
                }
                canvas.drawCircle(cx, cy, rMax * 0.16f, p)
                canvas.restore()
            }
            StampMotif.ASTRO -> {
                val R = rMax * 0.88f
                val tilt = -24f + (startMin % 48)
                val meridians = when {
                    dur <= 45 -> 2
                    dur <= 90 -> 3
                    else -> 4
                }
                val parallels = when {
                    dur <= 45 -> 1
                    dur <= 90 -> 2
                    else -> 3
                }
                canvas.save()
                canvas.rotate(tilt, cx, cy)
                canvas.drawCircle(cx, cy, R, p)
                for (k in -parallels..parallels) {
                    if (k == 0) continue
                    val ly = cy + (k / (parallels + 1.2f)) * R
                    val dy = ly - cy
                    val half = sqrt(max(0f, R * R - dy * dy))
                    val chord = Paint(p).apply { alpha = 173 }
                    canvas.drawLine(cx - half, ly, cx + half, ly, chord)
                }
                for (m in 0 until meridians) {
                    val rx = R * ((m + 0.55f) / (meridians + 0.2f))
                    val ell = Paint(p).apply { alpha = 209 }
                    canvas.drawOval(RectF(cx - rx, cy - R, cx + rx, cy + R), ell)
                }
                val equator = Paint(p).apply { strokeWidth = 1.35f }
                canvas.drawOval(RectF(cx - R, cy - R * 0.24f, cx + R, cy + R * 0.24f), equator)
                val axis = Paint(p).apply { alpha = 140 }
                canvas.drawLine(cx, cy - R - 3f, cx, cy + R + 3f, axis)
                canvas.restore()
            }
            StampMotif.CONTOUR -> {
                val rings = when {
                    dur <= 45 -> 3
                    dur <= 90 -> 4
                    else -> 5
                }
                val phase = (startMin % 60) / 60f * PI.toFloat() * 2f
                val path = Path()
                for (k in 1..rings) {
                    val baseR = rMax * (0.24f + (k / rings.toFloat()) * 0.66f)
                    val frac = k / rings.toFloat()
                    path.reset()
                    val steps = 48
                    for (i in 0..steps) {
                        val a = (i / steps.toFloat()) * PI.toFloat() * 2f
                        val wob = sin(a * 3f + phase) * 0.11f + cos(a * 2f - phase) * 0.07f
                        val rr = baseR * (1f + wob * frac)
                        val x = cx + cos(a) * rr
                        val y = cy + sin(a) * rr
                        if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
                    }
                    path.close()
                    val ringP = Paint(p).apply {
                        alpha = ((0.45f + 0.48f * (1f - k / (rings + 1f))) * 255f).roundToInt().coerceIn(0, 255)
                    }
                    canvas.drawPath(path, ringP)
                }
                val cross = Paint(p).apply {
                    strokeWidth = 0.65f
                    alpha = 88
                }
                canvas.drawLine(cx - rMax * 0.88f, cy, cx + rMax * 0.88f, cy, cross)
                canvas.drawLine(cx, cy - rMax * 0.88f, cx, cy + rMax * 0.88f, cross)
                val dot = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = sealInk
                    goldShader?.let { shader = it }
                }
                canvas.drawCircle(cx, cy, 2.2f, dot)
            }
        }
    }

    /** قوس التمبرة: قوس متصل لو الجلسة هادئة، ومربعات للحظات الصمود، وشرطة للـpass. */
    private fun drawSealArc(canvas: Canvas, geo: Geo, dur: Int, holds: List<Int>, passes: List<Int>, ink: Int, paper: Int) {
        if (dur <= 0) return
        val cx = geo.sealCx
        val cy = geo.sealCy
        val r = geo.rIn - 5.8f
        if (r <= 2f) return
        val startDeg = 135f
        val sweepDeg = 270f
        val arcPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            color = ink
            strokeWidth = 2.9f
            strokeCap = Paint.Cap.ROUND
        }
        val rect = RectF(cx - r, cy - r, cx + r, cy + r)
        val sortedPasses = passes.sorted()
        val gapMin = dur * 0.095f
        var cur = 0f
        for (pm in sortedPasses) {
            val segEnd = max(cur, pm - gapMin * 0.5f)
            if (segEnd > cur) {
                canvas.drawArc(rect, startDeg + (cur / dur) * sweepDeg, ((segEnd - cur) / dur) * sweepDeg, false, arcPaint)
            }
            val deg = startDeg + (pm / dur.toFloat()) * sweepDeg
            val a = deg * PI.toFloat() / 180f
            val px = cx + cos(a) * r
            val py = cy + sin(a) * r
            val hole = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = paper }
            canvas.drawCircle(px, py, 5.2f, hole)
            val ring = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                color = ink
                strokeWidth = 1.9f
            }
            canvas.drawCircle(px, py, 5.2f, ring)
            cur = min(dur.toFloat(), pm + gapMin * 0.5f)
        }
        if (cur < dur) {
            canvas.drawArc(rect, startDeg + (cur / dur) * sweepDeg, ((dur - cur) / dur) * sweepDeg, false, arcPaint)
        }
        val pip = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = ink }
        val pipEdge = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            color = paper
            strokeWidth = 1.05f
        }
        for (hm in holds) {
            val deg = startDeg + (hm / dur.toFloat()) * sweepDeg
            val a = deg * PI.toFloat() / 180f
            val hx = cx + cos(a) * r
            val hy = cy + sin(a) * r
            canvas.save()
            canvas.translate(hx, hy)
            canvas.rotate(deg)
            val diamond = Path().apply {
                moveTo(-6f, 0f)
                lineTo(0f, -4.4f)
                lineTo(6f, 0f)
                lineTo(0f, 4.4f)
                close()
            }
            canvas.drawPath(diamond, pip)
            canvas.drawPath(diamond, pipEdge)
            canvas.restore()
        }
    }

    private fun drawCrest(canvas: Canvas, cx: Float, cy: Float, scale: Float, fill: Int) {
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = fill }
        canvas.save()
        canvas.translate(cx, cy)
        canvas.scale(scale, scale)
        canvas.translate(-54f, -54.2f)
        canvas.drawPath(CrestPaths.LEFT, p)
        canvas.drawPath(CrestPaths.RIGHT, p)
        canvas.drawPath(CrestPaths.TORSO, p)
        canvas.drawCircle(54f, 42.8f, 5.6f, p)
        canvas.restore()
    }

    private fun drawBrand(canvas: Canvas, geo: Geo, ink: Int, ruleCol: Int) {
        if (geo.landscapeSplit) {
            val divider = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = ruleCol
                alpha = 82
                strokeWidth = 0.7f
            }
            val dx = if (geo.W > 390f) 172f else 184f
            canvas.drawLine(dx, geo.outer + 22f, dx, geo.H - geo.outer - 44f, divider)
        }
        val p = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = ink
            textSize = if (geo.landscapeSplit) 9.8f else 10.2f
            typeface = Ui.SERIF
            letterSpacing = 0.32f
            textAlign = Paint.Align.CENTER
        }
        canvas.drawText("AWARENESS", geo.crestX, geo.brandY, p)
        val rule = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = ruleCol
            alpha = 112
            strokeWidth = 0.72f
        }
        val half = if (geo.landscapeSplit) 51f else 68f
        canvas.drawLine(geo.crestX - half, geo.ruleY, geo.crestX + half, geo.ruleY, rule)
    }

    private fun drawNumeral(canvas: Canvas, geo: Geo, issue: StampIssue, minutes: Int, ink: Int, ruleCol: Int) {
        val cx = geo.crestX
        val y = geo.numeralY
        val p = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = ink
            textAlign = Paint.Align.CENTER
            when (issue) {
                StampIssue.ARCH -> {
                    typeface = Typeface.create(Ui.SERIF, Typeface.BOLD)
                    textSize = 28f
                }
                StampIssue.BOTANICAL -> {
                    typeface = Typeface.create(Ui.SERIF, Typeface.BOLD_ITALIC)
                    textSize = 30f
                }
                StampIssue.ASTRO -> {
                    typeface = Typeface.create(Ui.SERIF, Typeface.BOLD)
                    textSize = 26f
                }
            }
        }
        if (issue == StampIssue.ASTRO) {
            val line = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = ruleCol
                alpha = 115
                strokeWidth = 0.75f
            }
            canvas.drawLine(cx - 58f, y - 9f, cx - 36f, y - 9f, line)
            canvas.drawLine(cx + 36f, y - 9f, cx + 58f, y - 9f, line)
        }
        val numText = minutes.toString()
        val unitText = "MIN"
        val unit = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = ink
            alpha = 209
            typeface = Typeface.create(Ui.SANS_MEDIUM, Typeface.NORMAL)
            textSize = if (issue == StampIssue.BOTANICAL) 8.8f else 9.5f
            letterSpacing = 0.24f
            textAlign = Paint.Align.LEFT
        }
        val numWidth = p.measureText(numText)
        val unitWidth = unit.measureText(unitText)
        val gap = 4.5f
        val startX = cx - (numWidth + gap + unitWidth) * 0.5f
        p.textAlign = Paint.Align.LEFT
        canvas.drawText(numText, startX, y, p)
        canvas.drawText(unitText, startX + numWidth + gap, y, unit)

        val rule = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = ruleCol
            alpha = 92
            strokeWidth = 0.68f
        }
        val half = if (geo.landscapeSplit) 39f else 44f
        canvas.drawLine(cx - half, geo.rule2Y, cx + half, geo.rule2Y, rule)
    }

    private fun drawTask(
        canvas: Canvas,
        geo: Geo,
        task: String,
        ink: Int,
        hideTask: Boolean,
        grade: Int,
        isImperforate: Boolean
    ) {
        val text = if (hideTask) {
            if (isImperforate) "IMPERFORATE \u00B7 PROOF" else StampSpecs.gradeLabel(grade)
        } else {
            task.trim().ifBlank { " " }
        }
        val tp = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = ink
            alpha = 235
            textSize = if (hideTask) 8.4f else 12.8f
            letterSpacing = if (hideTask) 0.08f else 0f
            typeface = if (hideTask) Ui.MONO else if (containsArabic(text)) Ui.ARABIC_SERIF else Ui.SERIF
        }
        val layout = StaticLayout.Builder
            .obtain(text, 0, text.length, tp, geo.taskWidth.toInt().coerceAtLeast(40))
            .setAlignment(Layout.Alignment.ALIGN_CENTER)
            .setTextDirection(TextDirectionHeuristics.FIRSTSTRONG_LTR)
            .setMaxLines(1)
            .setEllipsize(TextUtils.TruncateAt.END)
            .setIncludePad(false)
            .build()
        canvas.save()
        canvas.translate(geo.crestX - geo.taskWidth / 2f, geo.taskY - layout.height.toFloat())
        layout.draw(canvas)
        canvas.restore()
    }

    private fun containsArabic(s: String): Boolean {
        for (ch in s) {
            if (ch.code in 0x0600..0x06FF || ch.code in 0x0750..0x077F || ch.code in 0xFB50..0xFDFF || ch.code in 0xFE70..0xFEFF) return true
        }
        return false
    }

    /** Swiss Bridge postmark: upright day+month ("14 NOV") on center horizontal bar, full time window above, year below. */
    private fun drawSwissBridgePostmark(
        canvas: Canvas,
        cx: Float,
        cy: Float,
        rOut: Float,
        rotDeg: Float,
        ink: Int,
        opacity: Float,
        timeWindow: String,
        dayMonth: String,
        yearStr: String
    ) {
        val rIn = rOut * 0.89f
        val by = rOut * 0.21f
        val chord = sqrt(max(0f, rIn * rIn - by * by))
        val fsArc = rOut * 0.145f
        val fsBridge = rOut * 0.235f
        val alphaInt = (opacity * 255).toInt().coerceIn(0, 255)
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            color = ink
            alpha = alphaInt
            strokeWidth = 1.1f
        }
        canvas.save()
        canvas.translate(cx, cy)
        canvas.rotate(rotDeg)
        canvas.drawCircle(0f, 0f, rOut, p)
        p.strokeWidth = 0.72f
        canvas.drawCircle(0f, 0f, rIn, p)
        p.strokeWidth = 0.85f
        canvas.drawLine(-chord, -by, chord, -by, p)
        canvas.drawLine(-chord, by, chord, by, p)

        val bridgePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = ink
            alpha = alphaInt
            textSize = fsBridge
            typeface = Typeface.create(Ui.SERIF, Typeface.BOLD)
            letterSpacing = 0.10f
            textAlign = Paint.Align.CENTER
        }
        canvas.drawText(dayMonth, 0f, fsBridge * 0.36f, bridgePaint)
        drawArcText(canvas, timeWindow, rOut * 0.64f, fsArc, 0.08f, false, ink, opacity)
        if (yearStr.isNotBlank()) {
            drawArcText(canvas, yearStr, rOut * 0.72f, fsArc * 1.04f, 0.22f, true, ink, opacity)
        }
        canvas.restore()
    }

    private fun charWidth(ch: Char): Float = when (ch) {
        'I' -> 0.42f
        ' ' -> 0.42f
        '\u2013' -> 0.62f
        ':' -> 0.34f
        '0' -> 0.62f
        '1' -> 0.52f
        '2', '3', '5' -> 0.58f
        '4', '6', '8', '9' -> 0.60f
        '7' -> 0.56f
        'V' -> 0.66f
        'X' -> 0.66f
        else -> 0.62f
    }

    private fun drawArcText(canvas: Canvas, text: String, r: Float, fs: Float, tracking: Float, bottom: Boolean, ink: Int, opacity: Float) {
        if (text.isEmpty() || r <= 0f) return
        val paint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = ink
            alpha = (opacity * 255).toInt().coerceIn(0, 255)
            textSize = fs
            typeface = Typeface.create(Ui.SERIF, Typeface.BOLD)
            textAlign = Paint.Align.CENTER
        }
        val widths = FloatArray(text.length) { charWidth(text[it]) * fs }
        val tr = tracking * fs
        var totalArc = 0f
        for (i in widths.indices) {
            totalArc += widths[i] + if (i < widths.size - 1) tr else 0f
        }
        val totalDeg = (totalArc / r) * (180f / PI.toFloat())
        var deg = if (bottom) 90f + totalDeg * 0.5f else -90f - totalDeg * 0.5f
        for (i in text.indices) {
            val mid = if (bottom) deg - ((widths[i] * 0.5f) / r) * (180f / PI.toFloat())
            else deg + ((widths[i] * 0.5f) / r) * (180f / PI.toFloat())
            val rad = mid * PI.toFloat() / 180f
            val x = cos(rad) * r
            val y = sin(rad) * r
            canvas.save()
            canvas.translate(x, y)
            canvas.rotate(if (bottom) mid - 90f else mid + 90f)
            canvas.drawText(text[i].toString(), 0f, 0f, paint)
            canvas.restore()
            deg += (if (bottom) -1f else 1f) * ((widths[i] + tr) / r) * (180f / PI.toFloat())
        }
    }

    /** Builds the outer paper silhouette minus semicircular perforation bites (safe for clipping and dark-stock rim outlines). */
    private fun buildPerforatedPath(W: Float, H: Float, r: Float, stepFactor: Float): Path {
        val outer = Path().apply { addRect(0f, 0f, W, H, Path.Direction.CW) }
        if (r <= 0f) return outer
        val step = r * stepFactor
        val holes = Path()
        val nX = max(2, ((W - r * 0.9f) / step).toInt())
        val sx = (W - (nX - 1) * step) * 0.5f
        for (i in 0 until nX) {
            val x = sx + i * step
            holes.addCircle(x, 0f, r, Path.Direction.CW)
            holes.addCircle(x, H, r, Path.Direction.CW)
        }
        val baseNy = max(2, ((H - r * 0.9f) / step).toInt())
        var bestNy = baseNy
        var best = Float.MAX_VALUE
        var c = baseNy - 1
        while (c <= baseNy + 1) {
            val sy = (H - (c - 1) * step) * 0.5f
            if (sy >= r * 1.15f) {
                val score = abs(sy - (sx + step * 0.5f))
                if (score < best) {
                    best = score
                    bestNy = c
                }
            }
            c++
        }
        val sy = (H - (bestNy - 1) * step) * 0.5f
        for (i in 0 until bestNy) {
            val y = sy + i * step
            holes.addCircle(0f, y, r, Path.Direction.CW)
            holes.addCircle(W, y, r, Path.Direction.CW)
        }
        outer.op(holes, Path.Op.DIFFERENCE)
        return outer
    }
}

/** مسارات الشعار الرسمي، ١٠٨×١٠٨، نفس ملف الأيقونة. */
internal object CrestPaths {
    val LEFT: Path = Path().apply {
        moveTo(47.60f, 78.40f)
        cubicTo(27.20f, 66.80f, 27.20f, 41.20f, 47.60f, 29.60f)
        cubicTo(35.20f, 42.40f, 35.20f, 65.60f, 47.60f, 78.40f)
        close()
    }
    val RIGHT: Path = Path().apply {
        moveTo(60.40f, 78.40f)
        cubicTo(80.80f, 66.80f, 80.80f, 41.20f, 60.40f, 29.60f)
        cubicTo(72.80f, 42.40f, 72.80f, 65.60f, 60.40f, 78.40f)
        close()
    }
    val TORSO: Path = Path().apply {
        moveTo(54.00f, 51.60f)
        cubicTo(59.92f, 54.16f, 59.28f, 66.00f, 54.00f, 78.80f)
        cubicTo(48.72f, 66.00f, 48.08f, 54.16f, 54.00f, 51.60f)
        close()
    }
}
