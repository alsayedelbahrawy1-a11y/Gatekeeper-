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
    private var isPaused: Boolean = false
    private var isRunning: Boolean = false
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
        /**
         * الوضع الأفقي (2.9): الباندات اترفعت شوية عن 2.8 (0.28 ← 0.245 في معادلة المركز)،
         * والسعة اتقلّت شوية عشان قمم الموج تفضل تحت شريط التقدّم بمسافة واضحة.
         * الوضع الرأسي زي ما هو.
         */
        private const val SILK_LAND_LIFT = 0.245f
        private const val SILK_LAND_AMP = 0.64f
    }

    private val frameRunnable = object : Runnable {
        override fun run() {
            if (!isRunning) return
            val now = SystemClock.uptimeMillis()
            if (lastFrameMs > 0L && !isPaused) {
                val dt = ((now - lastFrameMs) / 1000f).coerceIn(0f, 0.05f)
                simTime += dt
            }
            lastFrameMs = now
            invalidate()
            postOnAnimationDelayed(this, 16L)
        }
    }

    fun setStyle(newStyle: SessionSceneStyle) {
        if (style != newStyle) {
            style = newStyle
            SessionScenePrefs.set(context, newStyle)
            cachedGlowY = -1f
            invalidate()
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
        isPaused = paused
    }

    fun startAnimating() {
        if (isRunning) return
        isRunning = true
        lastFrameMs = SystemClock.uptimeMillis()
        removeCallbacks(frameRunnable)
        postOnAnimation(frameRunnable)
    }

    fun stopAnimating() {
        isRunning = false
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
        when (style) {
            SessionSceneStyle.BOTANICAL -> renderBotanical(canvas, w, h, pSmooth)
            SessionSceneStyle.SILK -> renderSilk(canvas, w, h)
            SessionSceneStyle.CONTOUR -> renderContour(canvas, w, h, pSmooth)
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
    ): Pair<Float, Float>? {
        if (g <= 0.01f) return null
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
        return ex to ey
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
        fillPaint.shader = RadialGradient(
            x, y, auraR,
            intArrayOf(Color.argb((82 * g).toInt().coerceIn(0, 255), 243, 239, 226), Color.argb(0, 243, 239, 226)),
            null,
            Shader.TileMode.CLAMP
        )
        canvas.drawCircle(x, y, auraR, fillPaint)
        fillPaint.shader = null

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

        val trunkG = rangeProgress(p, 0.01f, 0.45f)
        val tTipX = cx + breeze * 0.35f
        val tTipY = baseY - unit * 0.78f
        val tCtrlX = cx - 8f * s + breeze * 0.15f
        val tCtrlY = baseY - unit * 0.40f
        drawPartialCurve(canvas, cx, baseY, tCtrlX, tCtrlY, tTipX, tTipY, trunkG, 2.4f * s, colSage)
            ?: return

        val boughs = listOf(
            MainBough(0.26f, -unit * 0.26f, -unit * 0.12f, -unit * 0.62f, -unit * 0.32f, 0.12f, 0.56f, 1.7f * s, subs = listOf(
                SubBough(0.45f, -unit * 0.10f, -unit * 0.18f, -unit * 0.24f, -unit * 0.34f, 0.34f, 0.74f, 1.1f * s, 0.72f),
                SubBough(0.72f, -unit * 0.16f,  unit * 0.02f, -unit * 0.32f, -unit * 0.12f, 0.44f, 0.80f, 1.0f * s)
            )),
            MainBough(0.34f,  unit * 0.28f, -unit * 0.14f,  unit * 0.64f, -unit * 0.28f, 0.16f, 0.60f, 1.7f * s, subs = listOf(
                SubBough(0.42f,  unit * 0.12f, -unit * 0.18f,  unit * 0.26f, -unit * 0.36f, 0.38f, 0.76f, 1.1f * s, 0.76f),
                SubBough(0.74f,  unit * 0.18f,  unit * 0.02f,  unit * 0.34f, -unit * 0.10f, 0.48f, 0.82f, 1.0f * s)
            )),
            MainBough(0.55f,  unit * 0.12f, -unit * 0.18f, -unit * 0.18f, -unit * 0.42f, 0.25f, 0.68f, 1.4f * s, subs = listOf(
                SubBough(0.55f, -unit * 0.14f, -unit * 0.12f, -unit * 0.30f, -unit * 0.18f, 0.50f, 0.84f, 0.95f * s)
            )),
            MainBough(0.62f, -unit * 0.10f, -unit * 0.20f,  unit * 0.28f, -unit * 0.42f, 0.28f, 0.72f, 1.4f * s, subs = listOf(
                SubBough(0.52f,  unit * 0.14f, -unit * 0.10f,  unit * 0.30f, -unit * 0.16f, 0.52f, 0.86f, 0.95f * s)
            )),
            MainBough(0.85f, -unit * 0.10f, -unit * 0.16f, -unit * 0.22f, -unit * 0.30f, 0.40f, 0.78f, 1.25f * s, bloomAt = 0.82f),
            MainBough(0.88f,  unit * 0.10f, -unit * 0.15f,  unit * 0.20f, -unit * 0.28f, 0.42f, 0.80f, 1.25f * s)
        )

        val blooms = mutableListOf<FloatArray>() // x, y, sc, g, count

        for (bi in boughs.indices) {
            val b = boughs[bi]
            if (trunkG < b.t || p < b.s) continue
            val ox = quadX(cx, tCtrlX, tTipX, b.t)
            val oy = quadY(baseY, tCtrlY, tTipY, b.t)
            val bg = rangeProgress(p, b.s, b.e)
            val sw = breeze * 0.55f
            val endPt = drawPartialCurve(
                canvas, ox, oy, ox + b.cdx + sw * 0.4f, oy + b.cdy,
                ox + b.edx + sw, oy + b.edy, bg, b.w, Color.argb(235, 198, 213, 176)
            )

            if (bg > 0.35f) {
                val lx = quadX(ox, ox + b.cdx + sw * 0.4f, ox + b.edx + sw, 0.38f)
                val ly = quadY(oy, oy + b.cdy, oy + b.edy, 0.38f)
                drawBotanicalLeaf(canvas, lx, ly, if (bi % 2 == 0) -0.9f else 0.9f, 17f * s, rangeProgress(p, b.s + 0.12f, b.s + 0.32f), bi % 2 == 1, 0, s)
            }
            if (bg > 0.75f) {
                val lx = quadX(ox, ox + b.cdx + sw * 0.4f, ox + b.edx + sw, 0.78f)
                val ly = quadY(oy, oy + b.cdy, oy + b.edy, 0.78f)
                drawBotanicalLeaf(canvas, lx, ly, if (bi % 2 == 0) -0.4f else 0.4f, 20f * s, rangeProgress(p, b.s + 0.25f, b.s + 0.44f), bi % 2 == 0, 1, s)
            }

            if (b.bloomAt > 0f && endPt != null && p >= b.bloomAt) {
                blooms.add(floatArrayOf(endPt.first, endPt.second, 0.62f, rangeProgress(p, b.bloomAt, 1.0f), 5f))
            }

            for (si in b.subs.indices) {
                val sb = b.subs[si]
                if (bg < sb.t || p < sb.s) continue
                val sx = quadX(ox, ox + b.cdx + sw * 0.4f, ox + b.edx + sw, sb.t)
                val sy = quadY(oy, oy + b.cdy, oy + b.edy, sb.t)
                val sg = rangeProgress(p, sb.s, sb.e)
                val sEnd = drawPartialCurve(
                    canvas, sx, sy, sx + sb.cdx + sw * 0.6f, sy + sb.cdy,
                    sx + sb.edx + sw * 1.1f, sy + sb.edy, sg, sb.w, Color.argb(199, 198, 213, 176)
                )
                if (sg > 0.45f && sEnd != null) {
                    drawBotanicalLeaf(canvas, sEnd.first, sEnd.second, if ((si + bi) % 2 == 0) -0.65f else 0.65f, 15f * s, rangeProgress(p, sb.s + 0.14f, sb.s + 0.34f), si % 2 == 0, 0, s)
                    val mx = quadX(sx, sx + sb.cdx + sw * 0.6f, sx + sb.edx + sw * 1.1f, 0.55f)
                    val my = quadY(sy, sy + sb.cdy, sy + sb.edy, 0.55f)
                    drawBotanicalLeaf(canvas, mx, my, if ((si + bi) % 2 == 0) 0.8f else -0.8f, 13f * s, rangeProgress(p, sb.s + 0.10f, sb.s + 0.30f), si % 2 == 1, 1, s)
                }
                if (sb.bloomAt > 0f && sEnd != null && p >= sb.bloomAt) {
                    blooms.add(floatArrayOf(sEnd.first, sEnd.second, 0.68f, rangeProgress(p, sb.bloomAt, 1.0f), 5f))
                }
            }
        }

        if (trunkG >= 0.98f && p >= 0.68f) {
            blooms.add(floatArrayOf(tTipX, tTipY, 1.05f, rangeProgress(p, 0.68f, 1.0f), 7f))
        }

        for (bl in blooms) {
            drawMultiLayerBlossom(canvas, bl[0], bl[1], bl[2], bl[3], bl[4].toInt(), s)
        }
    }

    /* ==================== 2. TALL SILK WAVES ==================== */

    private fun renderSilk(canvas: Canvas, w: Float, h: Float) {
        drawBaseBg(canvas, w, h, 0.54f, 0.16f)
        ensureSilkShaders(w, h)

        val isLand = w > h
        val scale = sceneBase(w, h) / 386f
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
                val y = yCenter +
                    sin(u * piF * b.freq + simTime * b.speed + b.phase) * amp * env +
                    cos(u * piF * (b.freq * 1.65f) - simTime * b.speed * 0.7f + i) * (amp * 0.32f) * env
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
        val totalProgress = p * rings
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
            strokePaint.color = Color.argb(14, 198, 213, 176)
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
                    fillPaint.shader = RadialGradient(
                        nibX, nibY, nr,
                        intArrayOf(
                            Color.argb(242, 243, 239, 226),
                            Color.argb(107, 198, 213, 176),
                            Color.argb(0, 198, 213, 176)
                        ),
                        floatArrayOf(0f, 0.4f, 1f),
                        Shader.TileMode.CLAMP
                    )
                    canvas.drawCircle(nibX, nibY, nr, fillPaint)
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
            fillPaint.shader = RadialGradient(
                cx, py, pr,
                intArrayOf(Color.argb((242 * peakG).toInt().coerceIn(0, 255), 243, 239, 226), Color.argb(0, 243, 239, 226)),
                null,
                Shader.TileMode.CLAMP
            )
            canvas.drawCircle(cx, py, pr, fillPaint)
            fillPaint.shader = null
        }
    }
}
