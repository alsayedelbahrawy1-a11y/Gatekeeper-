package com.alsayed.gatekeeper

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.os.SystemClock
import android.view.View
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

enum class SessionSceneStyle(val key: String, val label: String) {
    BOTANICAL("botanical", "Botanical"),
    SILK("silk", "Silk Waves"),
    CONTOUR("contour", "Contour");

    fun next(): SessionSceneStyle {
        val all = values()
        return all[(ordinal + 1) % all.size]
    }
}

object SessionScenePrefs {
    private const val PREF_NAME = "gatekeeper_ui_prefs"
    private const val KEY_STYLE = "session_scene_style"

    fun get(context: Context): SessionSceneStyle {
        val raw = context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .getString(KEY_STYLE, SessionSceneStyle.BOTANICAL.key)
        return SessionSceneStyle.values().firstOrNull { it.key == raw }
            ?: SessionSceneStyle.BOTANICAL
    }

    fun set(context: Context, style: SessionSceneStyle) {
        context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_STYLE, style.key)
            .apply()
    }
}

class SessionSceneView(context: Context) : View(context) {

    private val colBg = Color.parseColor("#0B0D0A")
    private val colCream = Color.parseColor("#F3EFE2")
    private val colSage = Color.parseColor("#C6D5B0")
    private val colGreen = Color.parseColor("#8FB56A")
    private val colAmber = Color.parseColor("#DDB06A")

    private var style: SessionSceneStyle = SessionScenePrefs.get(context)
    private var progress: Float = 0f
    private var bottomInsetPx: Float = 0f
    private val bandPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private var isPaused: Boolean = false
    private var isRunning: Boolean = false
    private var frameScheduled: Boolean = false
    private var simTime: Float = 0f
    private var lastFrameMs: Long = 0L

    private val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val glowPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }
    private val auraPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        shader = RadialGradient(
            0f, 0f, 1f,
            intArrayOf(Color.argb(255, 243, 239, 226), Color.argb(0, 243, 239, 226)),
            null,
            Shader.TileMode.CLAMP
        )
    }
    private val nibGlowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        shader = RadialGradient(
            0f, 0f, 1f,
            intArrayOf(
                Color.argb(242, 243, 239, 226),
                Color.argb(107, 198, 213, 176),
                Color.argb(0, 198, 213, 176)
            ),
            floatArrayOf(0f, 0.4f, 1f),
            Shader.TileMode.CLAMP
        )
    }
    private val silkMaskPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val path = Path()
    private val fillPath = Path()
    private val oval = RectF()

    private var cachedW = 0f
    private var cachedH = 0f
    private var cachedGlowY = -1f
    private var cachedGlowAlpha = -1f
    private var cachedSilkW = 0f
    private var cachedSilkH = 0f
    private val silkVeilShaders = arrayOfNulls<Shader>(6)

    // Reusable scratch fields so onDraw allocates nothing per frame.
    private var curveEndX = 0f
    private var curveEndY = 0f
    private val bloomX = FloatArray(8)
    private val bloomY = FloatArray(8)
    private val bloomScale = FloatArray(8)
    private val bloomG = FloatArray(8)
    private val bloomPetals = IntArray(8)

    private data class SubBough(
        val t: Float,
        val cdx: Float,
        val cdy: Float,
        val edx: Float,
        val edy: Float,
        val s: Float,
        val e: Float,
        val w: Float,
        val bloomAt: Float = -1f
    )

    private data class MainBough(
        val t: Float,
        val cdx: Float,
        val cdy: Float,
        val edx: Float,
        val edy: Float,
        val s: Float,
        val e: Float,
        val w: Float,
        val bloomAt: Float = -1f,
        val subs: List<SubBough> = emptyList()
    )

    private val botanicalBoughs = listOf(
        MainBough(0.26f, -0.26f, -0.12f, -0.62f, -0.32f, 0.12f, 0.56f, 1.7f, subs = listOf(
            SubBough(0.45f, -0.10f, -0.18f, -0.24f, -0.34f, 0.34f, 0.74f, 1.1f, 0.72f),
            SubBough(0.72f, -0.16f,  0.02f, -0.32f, -0.12f, 0.44f, 0.80f, 1.0f)
        )),
        MainBough(0.34f,  0.28f, -0.14f,  0.64f, -0.28f, 0.16f, 0.60f, 1.7f, subs = listOf(
            SubBough(0.42f,  0.12f, -0.18f,  0.26f, -0.36f, 0.38f, 0.76f, 1.1f, 0.76f),
            SubBough(0.74f,  0.18f,  0.02f,  0.34f, -0.10f, 0.48f, 0.82f, 1.0f)
        )),
        MainBough(0.55f,  0.12f, -0.18f, -0.18f, -0.42f, 0.25f, 0.68f, 1.4f, subs = listOf(
            SubBough(0.55f, -0.14f, -0.12f, -0.30f, -0.18f, 0.50f, 0.84f, 0.95f)
        )),
        MainBough(0.62f, -0.10f, -0.20f,  0.28f, -0.42f, 0.28f, 0.72f, 1.4f, subs = listOf(
            SubBough(0.52f,  0.14f, -0.10f,  0.30f, -0.16f, 0.52f, 0.86f, 0.95f)
        )),
        MainBough(0.85f, -0.10f, -0.16f, -0.22f, -0.30f, 0.40f, 0.78f, 1.25f, bloomAt = 0.82f),
        MainBough(0.88f,  0.10f, -0.15f,  0.20f, -0.28f, 0.42f, 0.80f, 1.25f)
    )

    private data class SilkBand(
        val y: Float,
        val amp: Float,
        val freq: Float,
        val speed: Float,
        val phase: Float,
        val hero: Boolean,
        val fillAlpha: Float
    )

    private val silkBands = listOf(
        SilkBand(0.52f, 54f, 2.1f,  0.54f, 0.0f, true,  0.065f),
        SilkBand(0.57f, 48f, 2.6f, -0.44f, 1.3f, false, 0.050f),
        SilkBand(0.62f, 58f, 1.8f,  0.62f, 2.7f, true,  0.055f),
        SilkBand(0.67f, 42f, 3.1f, -0.38f, 4.1f, false, 0.045f),
        SilkBand(0.72f, 48f, 2.3f,  0.48f, 5.2f, false, 0.040f),
        SilkBand(0.78f, 36f, 2.8f,  0.36f, 0.8f, false, 0.035f)
    )

    companion object {
        /** أقل نسبة نمو بتتعرض: 35% من الرسمة باينة من أول ثانية. */
        private const val FLOOR_MIN = 0.35f

        /**
         * الوضع الأفقي (2.9): الباندات اترفعت شوية عن 2.8 (0.28 ← 0.245 في معادلة المركز)،
         * والسعة اتقلّت شوية عشان قمم الموج تفضل تحت شريط التقدّم بمسافة واضحة.
         * الوضع الرأسي زي ما هو.
         */
        private const val SILK_LAND_LIFT = 0.245f
        private const val SILK_LAND_AMP = 0.64f
    }

    private fun needsContinuousAnimation(): Boolean =
        isRunning && !isPaused && style != SessionSceneStyle.CONTOUR

    private fun ensureFrameLoop() {
        if (!needsContinuousAnimation()) {
            removeCallbacks(frameRunnable)
            frameScheduled = false
            return
        }
        if (frameScheduled) return
        frameScheduled = true
        lastFrameMs = SystemClock.uptimeMillis()
        removeCallbacks(frameRunnable)
        postOnAnimation(frameRunnable)
    }

    private val frameRunnable = object : Runnable {
        override fun run() {
            frameScheduled = false
            if (!needsContinuousAnimation()) return
            val now = SystemClock.uptimeMillis()
            if (lastFrameMs > 0L) {
                val dt = ((now - lastFrameMs) / 1000f).coerceIn(0f, 0.05f)
                simTime += dt
            }
            lastFrameMs = now
            invalidate()
            if (needsContinuousAnimation()) {
                frameScheduled = true
                postOnAnimation(this)
            }
        }
    }

    fun setStyle(newStyle: SessionSceneStyle) {
        if (style != newStyle) {
            style = newStyle
            SessionScenePrefs.set(context, newStyle)
            cachedGlowY = -1f
            invalidate()
            ensureFrameLoop()
        }
    }

    fun getStyle(): SessionSceneStyle = style

    fun setProgress(value: Float) {
        val clamped = value.coerceIn(0f, 1f)
        if (clamped != progress) {
            progress = clamped
            invalidate()
        }
    }

    fun setPaused(paused: Boolean) {
        if (isPaused == paused) return
        isPaused = paused
        ensureFrameLoop()
    }

    fun startAnimating() {
        isRunning = true
        ensureFrameLoop()
    }

    fun stopAnimating() {
        isRunning = false
        frameScheduled = false
        removeCallbacks(frameRunnable)
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        startAnimating()
    }

    override fun onDetachedFromWindow() {
        stopAnimating()
        super.onDetachedFromWindow()
    }

    private fun lerp(a: Float, b: Float, t: Float): Float = a + (b - a) * t

    private fun clamp01(t: Float): Float = t.coerceIn(0f, 1f)

    /**
     * نسبة النمو المعروضة: أرضية ظاهرة من أول ثانية (FLOOR_MIN) وبعدها بتكبر
     * مع تقدّم الجلسة لحد 1f في الآخر. عشان المشهد ما يبقاش شاشة سودا في أول دقيقة.
     */
    private fun growthWithFloor(p: Float): Float = FLOOR_MIN + (1f - FLOOR_MIN) * clamp01(p)

    private fun smooth(t: Float): Float {
        val c = clamp01(t)
        return c * c * (3f - 2f * c)
    }

    private fun rangeProgress(p: Float, start: Float, end: Float): Float {
        if (end <= start) return if (p >= end) 1f else 0f
        return smooth((p - start) / (end - start))
    }

    /**
     * مرجع الحجم اللي الرسمة بتتكبّر بيه. في الوضع الرأسي أصغر بُعد زي الأصل،
     * وفي الأفقي أكبر بُعد (محدود) عشان الرسمة تملأ الشاشة العريضة بدل ما تبقى صغيرة في النص.
     */
    private fun sceneBase(w: Float, h: Float): Float {
        if (w <= h) return min(w, h)
        return min(max(w, h) * 0.60f, min(w, h) * 1.35f)
    }

    private fun ensureSilkShaders(w: Float, h: Float) {
        if (w == cachedSilkW && h == cachedSilkH && silkVeilShaders[0] != null) return
        cachedSilkW = w
        cachedSilkH = h
        val isLand = w > h
        val scale = sceneBase(w, h) / 386f
        silkBands.forEachIndexed { i, b ->
            val yCenter = h * (if (isLand) b.y + SILK_LAND_LIFT else b.y)
            val amp = b.amp * (if (isLand) SILK_LAND_AMP else 1.0f) * scale
            val aTop = (b.fillAlpha * 255f).toInt().coerceIn(0, 255)
            val aMid = (b.fillAlpha * 0.45f * 255f).toInt().coerceIn(0, 255)
            silkVeilShaders[i] = LinearGradient(
                0f, yCenter - amp, 0f, h,
                intArrayOf(
                    Color.argb(aTop, 198, 213, 176),
                    Color.argb(aMid, 143, 181, 106),
                    Color.argb(0, 11, 13, 10)
                ),
                floatArrayOf(0f, 0.45f, 1f),
                Shader.TileMode.CLAMP
            )
        }
        val cY = h * (if (isLand) 0.42f else 0.38f)
        val rMask = min(w, h) * 0.42f
        silkMaskPaint.shader = RadialGradient(
            w * 0.5f, cY, rMask.coerceAtLeast(1f),
            intArrayOf(
                Color.argb(184, 11, 13, 10),
                Color.argb(82, 11, 13, 10),
                Color.argb(0, 11, 13, 10)
            ),
            floatArrayOf(0f, 0.60f, 1f),
            Shader.TileMode.CLAMP
        )
    }

    private fun drawBaseBg(canvas: Canvas, w: Float, h: Float, glowYFrac: Float, glowAlpha: Float) {
        bgPaint.color = colBg
        canvas.drawRect(0f, 0f, w, h, bgPaint)

        if (w != cachedW || h != cachedH || kotlin.math.abs(glowYFrac - cachedGlowY) > 0.002f || kotlin.math.abs(glowAlpha - cachedGlowAlpha) > 0.005f) {
            cachedW = w
            cachedH = h
            cachedGlowY = glowYFrac
            cachedGlowAlpha = glowAlpha
            val a1 = (glowAlpha * 255f).toInt().coerceIn(0, 255)
            val a2 = (glowAlpha * 0.9f * 255f).toInt().coerceIn(0, 255)
            val r = max(w, h) * 0.65f
            glowPaint.shader = RadialGradient(
                w * 0.5f, h * glowYFrac, r.coerceAtLeast(1f),
                intArrayOf(
                    Color.argb(a1, 198, 213, 176),
                    Color.argb(a2, 38, 52, 39),
                    Color.argb(0, 11, 13, 10)
                ),
                floatArrayOf(0f, 0.55f, 1f),
                Shader.TileMode.CLAMP
            )
        }
        canvas.drawRect(0f, 0f, w, h, glowPaint)
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return

        val pSmooth = smooth(progress)
        val cut = bottomInsetPx.coerceIn(0f, h)
        val save = if (cut > 0f) canvas.save() else -1
        if (cut > 0f) canvas.clipRect(0f, 0f, w, h - cut)
        when (style) {
            SessionSceneStyle.BOTANICAL -> renderBotanical(canvas, w, h, pSmooth)
            SessionSceneStyle.SILK -> renderSilk(canvas, w, h)
            SessionSceneStyle.CONTOUR -> renderContour(canvas, w, h, pSmooth)
        }
        if (save >= 0) {
            canvas.restoreToCount(save)
            // الشريط السفلي بلونه الصريح: المشهد مبيعديش تحته ولا بيقطع البيل.
            bandPaint.color = Ui.BG
            canvas.drawRect(0f, h - cut, w, h, bandPaint)
        }
    }

    /* ==================== 1. INTRICATE BOTANICAL ==================== */

    private fun quadX(x0: Float, cx: Float, x1: Float, t: Float): Float {
        val inv = 1f - t
        return inv * inv * x0 + 2f * inv * t * cx + t * t * x1
    }

    private fun quadY(y0: Float, cy: Float, y1: Float, t: Float): Float {
        val inv = 1f - t
        return inv * inv * y0 + 2f * inv * t * cy + t * t * y1
    }

    private fun drawPartialCurve(
        canvas: Canvas,
        x0: Float, y0: Float, cx: Float, cy: Float, x1: Float, y1: Float,
        g: Float, widthPx: Float, color: Int
    ): Boolean {
        if (g <= 0.01f) return false
        val steps = 18
        strokePaint.color = color
        strokePaint.strokeWidth = widthPx
        path.reset()
        path.moveTo(x0, y0)
        var ex = x0
        var ey = y0
        for (i in 1..steps) {
            val t = (i.toFloat() / steps) * g
            ex = quadX(x0, cx, x1, t)
            ey = quadY(y0, cy, y1, t)
            path.lineTo(ex, ey)
        }
        canvas.drawPath(path, strokePaint)
        curveEndX = ex
        curveEndY = ey
        return true
    }

    private fun drawBotanicalLeaf(
        canvas: Canvas,
        x: Float, y: Float, angleRad: Float, len: Float,
        growth: Float, flip: Boolean, tone: Int, s: Float
    ) {
        if (growth <= 0.01f) return
        val g = smooth(growth)
        val sway = sin(simTime * 1.45f + x * 0.02f + y * 0.02f) * 0.055f
        val deg = ((angleRad + sway) * 180f / PI.toFloat())
        val lw = len * 0.40f
        val dir = if (flip) -1f else 1f

        canvas.save()
        canvas.translate(x, y)
        canvas.rotate(deg)
        canvas.scale(g, g)

        path.reset()
        path.moveTo(0f, 0f)
        path.quadTo(dir * lw, -len * 0.46f, 0f, -len)
        path.quadTo(-dir * lw * 0.78f, -len * 0.46f, 0f, 0f)

        fillPaint.shader = null
        fillPaint.color = if (tone == 1) Color.argb(31, 243, 239, 226) else Color.argb(36, 198, 213, 176)
        canvas.drawPath(path, fillPaint)

        strokePaint.color = if (tone == 1) Color.argb(184, 243, 239, 226) else Color.argb(209, 198, 213, 176)
        strokePaint.strokeWidth = 1.2f * s
        canvas.drawPath(path, strokePaint)

        strokePaint.color = Color.argb(97, 198, 213, 176)
        strokePaint.strokeWidth = 0.8f * s
        canvas.drawLine(0f, 0f, 0f, -len * 0.76f, strokePaint)

        canvas.restore()
    }

    private fun drawMultiLayerBlossom(
        canvas: Canvas,
        x: Float, y: Float, scale: Float, g: Float, petalCount: Int, s: Float
    ) {
        if (g <= 0.01f) return
        val auraR = (34f * scale * g * s).coerceAtLeast(1f)
        auraPaint.alpha = (82f * g).toInt().coerceIn(0, 255)
        canvas.save()
        canvas.translate(x, y)
        canvas.scale(auraR, auraR)
        canvas.drawCircle(0f, 0f, 1f, auraPaint)
        canvas.restore()

        for (i in 0 until petalCount) {
            val ang = (i - (petalCount - 1) * 0.5f) * lerp(0.12f, 0.52f, g) + sin(simTime * 1.2f + i) * 0.025f
            val len = 18f * scale * s * (0.4f + 0.6f * g)
            val pw = len * 0.45f
            canvas.save()
            canvas.translate(x, y)
            canvas.rotate(ang * 180f / PI.toFloat())
            path.reset()
            path.moveTo(0f, 0f)
            path.quadTo(pw, -len * 0.55f, 0f, -len)
            path.quadTo(-pw, -len * 0.55f, 0f, 0f)
            fillPaint.color = Color.argb(224, 243, 239, 226)
            canvas.drawPath(path, fillPaint)
            strokePaint.color = Color.argb(115, 198, 213, 176)
            strokePaint.strokeWidth = 0.8f * s
            canvas.drawPath(path, strokePaint)
            canvas.restore()
        }

        for (i in 0 until 4) {
            val ang = (i - 1.5f) * lerp(0.08f, 0.42f, g)
            val len = 11f * scale * s * (0.4f + 0.6f * g)
            canvas.save()
            canvas.translate(x, y)
            canvas.rotate(ang * 180f / PI.toFloat())
            path.reset()
            path.moveTo(0f, 0f)
            path.quadTo(len * 0.35f, -len * 0.5f, 0f, -len)
            path.quadTo(-len * 0.35f, -len * 0.5f, 0f, 0f)
            fillPaint.color = Color.argb(191, 198, 213, 176)
            canvas.drawPath(path, fillPaint)
            canvas.restore()
        }

        fillPaint.color = colAmber
        canvas.drawCircle(x, y - 2f * scale * s, 2.8f * scale * g * s, fillPaint)
    }

    private fun renderBotanical(canvas: Canvas, w: Float, h: Float, p: Float) {
        drawBaseBg(canvas, w, h, 0.76f, lerp(0.07f, 0.17f, p))

        // النمو مش بيبدأ من صفر: من أول ثانية الرسمة باينة بنسبة FLOOR_MIN وبعدها بتكبر
        // لحد شكلها الكامل في آخر الجلسة.
        val g = growthWithFloor(p)

        val isLand = w > h
        val baseY = h * (if (isLand) 0.71f else 0.84f)
        val unit = sceneBase(w, h) * (if (isLand) 0.25f else 0.27f)
        val s = unit / 104f
        val cx = w * 0.5f
        val breeze = sin(simTime * 1.15f) * 4.5f * s

        strokePaint.color = Color.argb(61, 198, 213, 176)
        strokePaint.strokeWidth = 1.2f * s
        path.reset()
        path.moveTo(cx - unit * 1.15f, baseY + 5f * s)
        path.quadTo(cx, baseY - 3f * s, cx + unit * 1.15f, baseY + 5f * s)
        canvas.drawPath(path, strokePaint)

        fillPaint.shader = null
        fillPaint.color = colCream
        oval.set(cx - 4.5f * s, baseY - 1.8f * s, cx + 4.5f * s, baseY + 3.8f * s)
        canvas.drawOval(oval, fillPaint)

        val trunkG = rangeProgress(g, 0.01f, 0.45f)
        val tTipX = cx + breeze * 0.35f
        val tTipY = baseY - unit * 0.78f
        val tCtrlX = cx - 8f * s + breeze * 0.15f
        val tCtrlY = baseY - unit * 0.40f
        if (!drawPartialCurve(canvas, cx, baseY, tCtrlX, tCtrlY, tTipX, tTipY, trunkG, 2.4f * s, colSage)) {
            return
        }

        var bloomCount = 0

        for (bi in botanicalBoughs.indices) {
            val b = botanicalBoughs[bi]
            if (trunkG < b.t || g < b.s) continue
            val ox = quadX(cx, tCtrlX, tTipX, b.t)
            val oy = quadY(baseY, tCtrlY, tTipY, b.t)
            val bg = rangeProgress(g, b.s, b.e)
            val sw = breeze * 0.55f
            val bcdx = b.cdx * unit
            val bcdy = b.cdy * unit
            val bedx = b.edx * unit
            val bedy = b.edy * unit
            val drewBough = drawPartialCurve(
                canvas, ox, oy, ox + bcdx + sw * 0.4f, oy + bcdy,
                ox + bedx + sw, oy + bedy, bg, b.w * s, Color.argb(235, 198, 213, 176)
            )
            val bEndX = curveEndX
            val bEndY = curveEndY

            if (bg > 0.35f) {
                val lx = quadX(ox, ox + bcdx + sw * 0.4f, ox + bedx + sw, 0.38f)
                val ly = quadY(oy, oy + bcdy, oy + bedy, 0.38f)
                drawBotanicalLeaf(canvas, lx, ly, if (bi % 2 == 0) -0.9f else 0.9f, 17f * s, rangeProgress(g, b.s + 0.12f, b.s + 0.32f), bi % 2 == 1, 0, s)
            }
            if (bg > 0.75f) {
                val lx = quadX(ox, ox + bcdx + sw * 0.4f, ox + bedx + sw, 0.78f)
                val ly = quadY(oy, oy + bcdy, oy + bedy, 0.78f)
                drawBotanicalLeaf(canvas, lx, ly, if (bi % 2 == 0) -0.4f else 0.4f, 20f * s, rangeProgress(g, b.s + 0.25f, b.s + 0.44f), bi % 2 == 0, 1, s)
            }

            if (b.bloomAt > 0f && drewBough && g >= b.bloomAt && bloomCount < bloomX.size) {
                bloomX[bloomCount] = bEndX
                bloomY[bloomCount] = bEndY
                bloomScale[bloomCount] = 0.62f
                bloomG[bloomCount] = rangeProgress(g, b.bloomAt, 1.0f)
                bloomPetals[bloomCount] = 5
                bloomCount++
            }

            for (si in b.subs.indices) {
                val sb = b.subs[si]
                if (bg < sb.t || g < sb.s) continue
                val sx = quadX(ox, ox + bcdx + sw * 0.4f, ox + bedx + sw, sb.t)
                val sy = quadY(oy, oy + bcdy, oy + bedy, sb.t)
                val sg = rangeProgress(g, sb.s, sb.e)
                val scdx = sb.cdx * unit
                val scdy = sb.cdy * unit
                val sedx = sb.edx * unit
                val sedy = sb.edy * unit
                val drewSub = drawPartialCurve(
                    canvas, sx, sy, sx + scdx + sw * 0.6f, sy + scdy,
                    sx + sedx + sw * 1.1f, sy + sedy, sg, sb.w * s, Color.argb(199, 198, 213, 176)
                )
                val sEndX = curveEndX
                val sEndY = curveEndY
                if (sg > 0.45f && drewSub) {
                    drawBotanicalLeaf(canvas, sEndX, sEndY, if ((si + bi) % 2 == 0) -0.65f else 0.65f, 15f * s, rangeProgress(g, sb.s + 0.14f, sb.s + 0.34f), si % 2 == 0, 0, s)
                    val mx = quadX(sx, sx + scdx + sw * 0.6f, sx + sedx + sw * 1.1f, 0.55f)
                    val my = quadY(sy, sy + scdy, sy + sedy, 0.55f)
                    drawBotanicalLeaf(canvas, mx, my, if ((si + bi) % 2 == 0) 0.8f else -0.8f, 13f * s, rangeProgress(g, sb.s + 0.10f, sb.s + 0.30f), si % 2 == 1, 1, s)
                }
                if (sb.bloomAt > 0f && drewSub && g >= sb.bloomAt && bloomCount < bloomX.size) {
                    bloomX[bloomCount] = sEndX
                    bloomY[bloomCount] = sEndY
                    bloomScale[bloomCount] = 0.68f
                    bloomG[bloomCount] = rangeProgress(g, sb.bloomAt, 1.0f)
                    bloomPetals[bloomCount] = 5
                    bloomCount++
                }
            }
        }

        if (trunkG >= 0.98f && g >= 0.68f && bloomCount < bloomX.size) {
            bloomX[bloomCount] = tTipX
            bloomY[bloomCount] = tTipY
            bloomScale[bloomCount] = 1.05f
            bloomG[bloomCount] = rangeProgress(g, 0.68f, 1.0f)
            bloomPetals[bloomCount] = 7
            bloomCount++
        }

        for (i in 0 until bloomCount) {
            drawMultiLayerBlossom(canvas, bloomX[i], bloomY[i], bloomScale[i], bloomG[i], bloomPetals[i], s)
        }
    }

    /* ==================== 2. TALL SILK WAVES ==================== */

    /** ارتفاع الشريط السفلي اللي المشهد مبيرسمش تحته (أزرار التحكم والبيل). */
    fun setBottomInset(px: Float) {
        val v = if (px < 0f) 0f else px
        if (v != bottomInsetPx) {
            bottomInsetPx = v
            invalidate()
        }
    }

    private fun renderSilk(canvas: Canvas, w: Float, h: Float) {
        drawBaseBg(canvas, w, h, 0.54f, 0.16f)
        ensureSilkShaders(w, h)

        val isLand = w > h
        val scale = sceneBase(w, h) / 386f
        // الطول الموجي بيتقاس على نفس المرجع في الوضعين (أصغر بُعد)، مش على عرض
        // الشاشة، عشان الموجة تبقى بنفس الطول في الرأسي والأفقي.
        val waveRef = min(w, h)
        val steps = 80
        val piF = PI.toFloat()

        for (i in silkBands.indices) {
            val b = silkBands[i]
            val yCenter = h * (if (isLand) b.y + SILK_LAND_LIFT else b.y)
            val amp = b.amp * (if (isLand) SILK_LAND_AMP else 1.0f) * scale

            path.reset()
            fillPath.reset()
            for (s in 0..steps) {
                val u = s.toFloat() / steps
                val x = u * w
                val env = 0.25f + 0.75f * sin(u * piF)
                val uWave = (x / waveRef).coerceAtLeast(0f)
                val y = yCenter +
                    sin(uWave * piF * b.freq + simTime * b.speed + b.phase) * amp * env +
                    cos(uWave * piF * (b.freq * 1.65f) - simTime * b.speed * 0.7f + i) * (amp * 0.32f) * env
                if (s == 0) {
                    path.moveTo(x, y)
                    fillPath.moveTo(x, y)
                } else {
                    path.lineTo(x, y)
                    fillPath.lineTo(x, y)
                }
            }

            fillPath.lineTo(w, h)
            fillPath.lineTo(0f, h)
            fillPath.close()

            fillPaint.shader = silkVeilShaders[i]
            canvas.drawPath(fillPath, fillPaint)
            fillPaint.shader = null

            strokePaint.color = if (b.hero) {
                Color.argb(148, 243, 239, 226)
            } else {
                Color.argb(((0.26f + (i % 2) * 0.12f) * 255f).toInt(), 198, 213, 176)
            }
            strokePaint.strokeWidth = (if (b.hero) 1.7f else 1.15f) * scale
            canvas.drawPath(path, strokePaint)
        }

        val cY = h * (if (isLand) 0.42f else 0.38f)
        val rMask = min(w, h) * 0.42f
        canvas.drawCircle(w * 0.5f, cY, rMask, silkMaskPaint)
    }

    /* ==================== 3. PEN-DRAWN CONTOUR ELEVATION ==================== */

    private fun contourX(cx: Float, maxR: Float, frac: Float, theta: Float, isLand: Boolean): Float {
        val rBase = lerp(maxR, maxR * 0.10f, frac)
        val org = 1f +
            sin(theta * 3f + frac * 2.4f) * 0.15f * (1f - frac * 0.45f) +
            cos(theta * 5f - frac * 1.8f) * 0.075f * (1f - frac * 0.5f)
        val rx = rBase * org * (if (isLand) 1.38f else 1.0f)
        return cx + cos(theta) * rx
    }

    private fun contourY(cy: Float, maxR: Float, frac: Float, theta: Float, isLand: Boolean, p: Float, s: Float): Float {
        val rBase = lerp(maxR, maxR * 0.10f, frac)
        val org = 1f +
            sin(theta * 3f + frac * 2.4f) * 0.15f * (1f - frac * 0.45f) +
            cos(theta * 5f - frac * 1.8f) * 0.075f * (1f - frac * 0.5f)
        val ry = rBase * org * (if (isLand) 0.68f else 0.74f)
        return cy + sin(theta) * ry - frac * (if (isLand) 18f else 26f) * s * p
    }

    private fun renderContour(canvas: Canvas, w: Float, h: Float, p: Float) {
        drawBaseBg(canvas, w, h, 0.66f, lerp(0.06f, 0.16f, p))

        val isLand = w > h
        val s = sceneBase(w, h) / 386f
        val cx = w * 0.5f
        val cy = h * (if (isLand) 0.72f else 0.66f)
        val maxR = sceneBase(w, h) * (if (isLand) 0.26f else 0.42f)
        val rings = 12
        // نفس فكرة النبات: جزء من الحلقات مرسوم من أول ثانية، والباقي بيكمل مع الوقت.
        val totalProgress = growthWithFloor(p) * rings
        val guideAlpha = lerp(52f, 20f, p).toInt().coerceIn(0, 255)
        val stepsPerRing = 96
        val twoPi = (PI * 2.0).toFloat()

        for (i in 0 until rings) {
            val frac = i.toFloat() / (rings - 1)
            val ringProg = clamp01(totalProgress - i)
            val startAngle = -(PI.toFloat() / 2f) + i * 0.38f

            path.reset()
            for (k in 0..stepsPerRing) {
                val a = startAngle + (k.toFloat() / stepsPerRing) * twoPi
                val px = contourX(cx, maxR, frac, a, isLand)
                val py = contourY(cy, maxR, frac, a, isLand, p, s)
                if (k == 0) path.moveTo(px, py) else path.lineTo(px, py)
            }
            strokePaint.color = Color.argb(guideAlpha, 198, 213, 176)
            strokePaint.strokeWidth = 0.85f * s
            canvas.drawPath(path, strokePaint)

            if (ringProg > 0.004f) {
                val maxK = max(1, (ringProg * stepsPerRing).toInt())
                path.reset()
                for (k in 0..maxK) {
                    val a = startAngle + (k.toFloat() / stepsPerRing) * twoPi
                    val px = contourX(cx, maxR, frac, a, isLand)
                    val py = contourY(cy, maxR, frac, a, isLand, p, s)
                    if (k == 0) path.moveTo(px, py) else path.lineTo(px, py)
                }

                val exactA = startAngle + ringProg * twoPi
                val nibX = contourX(cx, maxR, frac, exactA, isLand)
                val nibY = contourY(cy, maxR, frac, exactA, isLand, p, s)
                path.lineTo(nibX, nibY)

                val isActive = ringProg < 0.999f
                if (!isActive) {
                    fillPaint.shader = null
                    fillPaint.color = Color.argb(6, 198, 213, 176)
                    canvas.drawPath(path, fillPaint)
                }

                strokePaint.color = if (isActive) {
                    Color.argb(224, 243, 239, 226)
                } else {
                    Color.argb(((0.26f + frac * 0.36f) * 255f).toInt().coerceIn(0, 255), 198, 213, 176)
                }
                strokePaint.strokeWidth = (if (isActive) 1.7f else 1.15f) * s
                canvas.drawPath(path, strokePaint)

                if (isActive && p > 0.002f) {
                    val nr = 14f * s
                    canvas.save()
                    canvas.translate(nibX, nibY)
                    canvas.scale(nr, nr)
                    canvas.drawCircle(0f, 0f, 1f, nibGlowPaint)
                    canvas.restore()
                    fillPaint.shader = null
                    fillPaint.color = colCream
                    canvas.drawCircle(nibX, nibY, 2.3f * s, fillPaint)
                }
            }
        }

        val peakG = rangeProgress(p, 0.96f, 1.0f)
        if (peakG > 0.01f) {
            val py = cy - (if (isLand) 18f else 26f) * s * p
            val pr = (24f * peakG * s).coerceAtLeast(1f)
            auraPaint.alpha = (242f * peakG).toInt().coerceIn(0, 255)
            canvas.save()
            canvas.translate(cx, py)
            canvas.scale(pr, pr)
            canvas.drawCircle(0f, 0f, 1f, auraPaint)
            canvas.restore()
        }
    }
}
