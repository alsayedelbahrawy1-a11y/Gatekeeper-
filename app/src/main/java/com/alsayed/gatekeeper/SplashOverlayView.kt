package com.alsayed.gatekeeper

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.os.SystemClock
import android.view.View
import kotlin.math.PI
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin

/**
 * Cold-start animated splash storyboard (2.65s total, tap anywhere to skip):
 * 1) 0.00s - 0.52s: Calm figure appears (Pearl Drop + Body Bloom)
 * 2) 0.66s - 0.86s: Distraction pings emerge and rush inward
 * 3) 0.86s - 1.24s: Sovereign Shield blades split from the central spine
 * 4) 1.28s - 1.92s: 3-Wave Fortress Volley (left +4.8, right +4.8, dual +6.2)
 * 5) 1.94s - 2.65s: Sanctuary Dome Aura + 6 twinkling 4-point concave stars + AWARENESS wordmark
 */
class SplashOverlayView(
    context: Context,
    private val lightMode: Boolean,
    private val onFinished: (View) -> Unit
) : View(context) {

    private val leftPath = Path().apply {
        moveTo(42.0f, 76.5f)
        cubicTo(16.5f, 62.0f, 16.5f, 30.0f, 42.0f, 15.5f)
        cubicTo(26.5f, 31.5f, 26.5f, 60.5f, 42.0f, 76.5f)
        close()
    }
    private val rightPath = Path().apply {
        moveTo(58.0f, 76.5f)
        cubicTo(83.5f, 62.0f, 83.5f, 30.0f, 58.0f, 15.5f)
        cubicTo(73.5f, 31.5f, 73.5f, 60.5f, 58.0f, 76.5f)
        close()
    }
    private val torsoPath = Path().apply {
        moveTo(50f, 43.0f)
        cubicTo(57.4f, 46.2f, 56.6f, 61.0f, 50f, 77.0f)
        cubicTo(43.4f, 61.0f, 42.6f, 46.2f, 50f, 43.0f)
        close()
    }
    private val starPath = Path()
    private val pingRect = RectF()

    private val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val glowPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val auraPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val shieldPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val flashPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 2.1f
        strokeJoin = Paint.Join.ROUND
    }
    private val corePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val pingPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val starPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val wordPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply {
        textAlign = Paint.Align.CENTER
        typeface = Ui.SERIF
        letterSpacing = 0.15f
    }
    private val tagPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply {
        textAlign = Paint.Align.CENTER
        typeface = Ui.SANS_MEDIUM
        letterSpacing = 0.14f
    }

    private data class StarSpec(val x: Float, val y: Float, val r: Float, val delay: Float, val rot: Float)

    private val stars = listOf(
        StarSpec(20f, 21f, 3.1f, 0.00f, 18f),
        StarSpec(81f, 23f, 2.8f, 0.04f, -18f),
        StarSpec(13f, 47f, 2.4f, 0.08f, 24f),
        StarSpec(87f, 45f, 2.6f, 0.12f, -22f),
        StarSpec(27f, 72f, 2.2f, 0.16f, 15f),
        StarSpec(74f, 71f, 2.5f, 0.20f, -16f)
    )

    private val colMain = if (lightMode) Color.parseColor("#26311F") else Color.parseColor("#C6D5B0")
    private val colPearl = if (lightMode) Color.parseColor("#446437") else Color.parseColor("#F3EFE2")
    private val colFlash = if (lightMode) Color.parseColor("#446437") else Color.parseColor("#FFFDF4")
    private val colStar = if (lightMode) Color.parseColor("#446437") else Color.parseColor("#FFF9E4")
    private val colWord = if (lightMode) Color.parseColor("#16180F") else Color.parseColor("#F2F1E8")
    private val colTag = if (lightMode) Color.parseColor("#52584B") else Color.parseColor("#A8AEA2")
    private val colPingRed = Color.parseColor("#D9756B")
    private val colPingAmber = Color.parseColor("#DDB06A")
    private val colPingSlate = Color.parseColor("#7FA2BD")
    private val colPingHeavy = Color.parseColor("#E0877D")

    private var startMs = 0L
    private var elapsedSec = 0f
    private var dismissing = false
    private var running = false
    private var cachedBgW = 0f
    private var cachedBgH = 0f

    private val frameRunnable = object : Runnable {
        override fun run() {
            if (!running || !isAttachedToWindow) return
            elapsedSec = ((SystemClock.uptimeMillis() - startMs) / 1000f).coerceAtLeast(0f)
            invalidate()
            if (elapsedSec >= 2.65f && !dismissing) {
                finishNow()
                return
            }
            postOnAnimation(this)
        }
    }

    init {
        isClickable = true
        isFocusable = true
        setOnClickListener { finishNow() }
    }

    private fun finishNow() {
        if (dismissing) return
        dismissing = true
        running = false
        removeCallbacks(frameRunnable)
        animate()
            .alpha(0f)
            .setDuration(220L)
            .setInterpolator(Ui.SMOOTH_INTERPOLATOR)
            .withEndAction { onFinished(this) }
            .start()
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        startMs = SystemClock.uptimeMillis()
        running = true
        postOnAnimation(frameRunnable)
    }

    override fun onDetachedFromWindow() {
        running = false
        removeCallbacks(frameRunnable)
        animate().cancel()
        super.onDetachedFromWindow()
    }

    private fun clamp01(x: Float): Float = x.coerceIn(0f, 1f)

    private fun easeEditorial(x: Float): Float = Ui.SMOOTH_INTERPOLATOR.getInterpolation(clamp01(x))

    private fun easeOutBack(x: Float): Float {
        val c1 = 1.35f
        val c3 = c1 + 1f
        return 1f + c3 * (x - 1f).pow(3) + c1 * (x - 1f).pow(2)
    }

    private fun recoil(t: Float, hitT: Float, amp: Float, dur: Float): Float {
        if (t < hitT || t > hitT + dur) return 0f
        val x = (t - hitT) / dur
        return amp * sin((PI * x.toDouble().pow(0.5)).toFloat()) * (1f - x).pow(0.9f)
    }

    private fun flashCurve(t: Float, hitT: Float, dur: Float): Float {
        if (t < hitT || t > hitT + dur) return 0f
        return sin((PI * ((t - hitT) / dur)).toFloat())
    }

    private fun drawPing(
        canvas: Canvas,
        color: Int,
        w: Float,
        h: Float,
        sx: Float,
        sy: Float,
        hitX: Float,
        endX: Float,
        endY: Float,
        rotDeg: Float,
        startT: Float,
        hitT: Float,
        t: Float
    ) {
        if (t < startT) return
        val px: Float
        val py: Float
        val rot: Float
        val alpha: Float
        if (t < hitT) {
            val p = easeEditorial((t - startT) / (hitT - startT))
            px = sx + (hitX - sx) * p
            py = sy
            rot = 0f
            alpha = min(0.95f, p * 1.7f)
        } else {
            val p = easeEditorial((t - hitT) / 0.36f)
            px = hitX + (endX - hitX) * p
            py = sy + (endY - sy) * p
            rot = rotDeg * p
            alpha = 0.95f * (1f - p)
        }
        if (alpha <= 0.01f) return
        pingPaint.color = color
        pingPaint.alpha = (alpha * 255f).toInt().coerceIn(0, 255)
        canvas.save()
        if (rot != 0f) canvas.rotate(rot, px, py)
        pingRect.set(px, py, px + w, py + h)
        canvas.drawRoundRect(pingRect, h * 0.5f, h * 0.5f, pingPaint)
        canvas.restore()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return

        val t = elapsedSec

        if (w != cachedBgW || h != cachedBgH) {
            cachedBgW = w
            cachedBgH = h
            bgPaint.color = if (lightMode) Color.parseColor("#EFEBE0") else Color.parseColor("#0B0D0A")
            val glowCore = if (lightMode) Color.parseColor("#DCE6D1") else Color.parseColor("#1E2C1C")
            glowPaint.shader = RadialGradient(
                w * 0.5f,
                h * 0.42f,
                maxOf(w, h) * 0.56f,
                intArrayOf(glowCore, Color.TRANSPARENT),
                floatArrayOf(0f, 1f),
                Shader.TileMode.CLAMP
            )
        }
        canvas.drawRect(0f, 0f, w, h, bgPaint)
        canvas.drawRect(0f, 0f, w, h, glowPaint)

        val stageSize = min(w, h) * 0.56f
        val s = stageSize / 100f
        val stageLeft = (w - stageSize) * 0.5f
        val stageTop = h * 0.43f - stageSize * 0.5f

        canvas.save()
        canvas.translate(stageLeft, stageTop)
        canvas.scale(s, s)

        // 5) Calm Sanctuary Dome Aura
        val auraAlpha = easeEditorial((t - 1.94f) / 0.48f)
        if (auraAlpha > 0.01f) {
            val auraCenter = if (lightMode) Color.argb(42, 68, 100, 55) else Color.argb(58, 198, 213, 176)
            val auraMid = if (lightMode) Color.argb(15, 68, 100, 55) else Color.argb(18, 198, 213, 176)
            auraPaint.shader = RadialGradient(
                50f, 40f, 40f,
                intArrayOf(auraCenter, auraMid, Color.TRANSPARENT),
                floatArrayOf(0f, 0.65f, 1f),
                Shader.TileMode.CLAMP
            )
            auraPaint.alpha = (auraAlpha * 255f).toInt().coerceIn(0, 255)
            canvas.drawCircle(50f, 40f, 40f, auraPaint)
            auraPaint.shader = null
        }

        // 2 & 4) Distraction pings (3-Wave Fortress Volley)
        drawPing(canvas, colPingRed, 10f, 5f, -16f, 33f, 13f, -12f, 18f, -28f, 0.66f, 1.28f, t)
        drawPing(canvas, colPingAmber, 7.5f, 4.5f, -16f, 51f, 13f, -10f, 66f, 24f, 0.72f, 1.31f, t)
        drawPing(canvas, colPingRed, 10f, 5f, 106f, 35f, 77f, 102f, 20f, 28f, 0.98f, 1.56f, t)
        drawPing(canvas, colPingSlate, 7.5f, 4.5f, 106f, 53f, 77f, 100f, 68f, -24f, 1.04f, 1.59f, t)
        drawPing(canvas, colPingHeavy, 11f, 5.5f, -16f, 42f, 12f, -14f, 34f, -22f, 1.42f, 1.92f, t)
        drawPing(canvas, colPingHeavy, 11f, 5.5f, 106f, 43f, 78f, 104f, 35f, 22f, 1.44f, 1.92f, t)

        // 3) Sovereign Shield blades split from central spine + recoil/rim flash
        val shieldFade = easeEditorial((t - 0.86f) / 0.16f)
        if (shieldFade > 0.01f) {
            val shieldBack = easeOutBack(clamp01((t - 0.86f) / 0.38f))
            val shieldScale = easeEditorial((t - 0.86f) / 0.36f)
            val fromSpine = 17f * (1f - shieldBack)
            val sx = 0.42f + 0.58f * shieldScale

            val rL = recoil(t, 1.28f, 4.8f, 0.32f) + recoil(t, 1.92f, 6.2f, 0.44f)
            val rR = recoil(t, 1.56f, 4.8f, 0.32f) + recoil(t, 1.92f, 6.2f, 0.44f)
            val fL = maxOf(flashCurve(t, 1.28f, 0.26f), flashCurve(t, 1.92f, 0.34f))
            val fR = maxOf(flashCurve(t, 1.56f, 0.26f), flashCurve(t, 1.92f, 0.34f))

            shieldPaint.color = colMain
            shieldPaint.alpha = (shieldFade * 255f).toInt().coerceIn(0, 255)
            flashPaint.color = colFlash

            canvas.save()
            canvas.translate(fromSpine - rL, 0f)
            canvas.translate(42f, 46f)
            canvas.scale(sx, 1f)
            canvas.translate(-42f, -46f)
            canvas.drawPath(leftPath, shieldPaint)
            if (fL > 0.02f) {
                flashPaint.alpha = (fL * 0.95f * 255f).toInt().coerceIn(0, 255)
                canvas.drawPath(leftPath, flashPaint)
            }
            canvas.restore()

            canvas.save()
            canvas.translate(-fromSpine + rR, 0f)
            canvas.translate(58f, 46f)
            canvas.scale(sx, 1f)
            canvas.translate(-58f, -46f)
            canvas.drawPath(rightPath, shieldPaint)
            if (fR > 0.02f) {
                flashPaint.alpha = (fR * 0.95f * 255f).toInt().coerceIn(0, 255)
                canvas.drawPath(rightPath, flashPaint)
            }
            canvas.restore()
        }

        // 1) Calm figure appears alone (Pearl Drop + Body Bloom)
        val tp = easeEditorial((t - 0.14f) / 0.38f)
        if (tp > 0.01f) {
            corePaint.color = colMain
            corePaint.alpha = (tp * 255f).toInt().coerceIn(0, 255)
            canvas.save()
            canvas.translate(50f, 60f)
            canvas.scale(1f, tp)
            canvas.translate(-50f, -60f)
            canvas.drawPath(torsoPath, corePaint)
            canvas.restore()
        }

        val pf = easeEditorial(t / 0.32f)
        if (pf > 0.01f) {
            val pp = easeOutBack(clamp01(t / 0.48f))
            corePaint.color = colPearl
            corePaint.alpha = (pf * 255f).toInt().coerceIn(0, 255)
            canvas.save()
            canvas.translate(0f, (1f - pp) * -14f)
            canvas.drawCircle(50f, 32.0f, 7.0f, corePaint)
            canvas.restore()
        }

        // 5) 6 twinkling 4-point concave stars shimmer and dissolve cleanly by 2.65s
        starPaint.color = colStar
        for (st in stars) {
            val stStart = 1.94f + st.delay
            if (t < stStart) continue
            val mp = clamp01((t - stStart) / 0.50f)
            if (mp >= 1f) continue
            val shine = sin((PI * mp).toFloat())
            if (shine <= 0.01f) continue
            val sc = 0.25f + 0.95f * shine
            val c = st.r * 0.22f
            starPath.reset()
            starPath.moveTo(0f, -st.r)
            starPath.quadTo(c, -c, st.r, 0f)
            starPath.quadTo(c, c, 0f, st.r)
            starPath.quadTo(-c, c, -st.r, 0f)
            starPath.quadTo(-c, -c, 0f, -st.r)
            starPath.close()

            starPaint.alpha = (shine * 0.92f * 255f).toInt().coerceIn(0, 255)
            canvas.save()
            canvas.translate(st.x, st.y - mp * 3.5f)
            canvas.rotate(st.rot * mp)
            canvas.scale(sc, sc)
            canvas.drawPath(starPath, starPaint)
            canvas.restore()
        }

        canvas.restore()

        // AWARENESS wordmark glides in smoothly before 2.65s
        val wp = easeEditorial((t - 1.96f) / 0.46f)
        if (wp > 0.01f) {
            wordPaint.color = colWord
            wordPaint.alpha = (wp * 255f).toInt().coerceIn(0, 255)
            wordPaint.textSize = Ui.dpf(context, 22f)
            val wordY = stageTop + stageSize + Ui.dpf(context, 18f) + (1f - wp) * Ui.dpf(context, 7f)
            canvas.drawText("AWARENESS", w * 0.5f, wordY, wordPaint)

            val tp2 = easeEditorial((t - 2.12f) / 0.40f)
            if (tp2 > 0.01f) {
                tagPaint.color = colTag
                tagPaint.alpha = (tp2 * 0.85f * 255f).toInt().coerceIn(0, 255)
                tagPaint.textSize = Ui.dpf(context, 10.5f)
                canvas.drawText("GUARD YOUR FOCUS", w * 0.5f, wordY + Ui.dpf(context, 20f), tagPaint)
            }
        }
    }
}
