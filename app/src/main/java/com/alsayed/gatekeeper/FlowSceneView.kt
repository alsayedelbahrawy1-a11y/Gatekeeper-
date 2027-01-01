package com.alsayed.gatekeeper

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.Shader
import android.os.SystemClock
import android.view.View
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin

enum class FlowSceneStyle(val key: String, val label: String) {
    RIPPLES("ripples", "Still Ripples"),
    EMBER("ember", "Ember");

    fun next(): FlowSceneStyle {
        val all = values()
        return all[(ordinal + 1) % all.size]
    }
}

object FlowScenePrefs {
    private const val PREF_NAME = "gatekeeper_ui_prefs"
    private const val KEY_STYLE = "flow_scene_style"

    fun get(context: Context): FlowSceneStyle {
        val raw = context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .getString(KEY_STYLE, FlowSceneStyle.RIPPLES.key)
        return FlowSceneStyle.values().firstOrNull { it.key == raw } ?: FlowSceneStyle.RIPPLES
    }

    fun set(context: Context, style: FlowSceneStyle) {
        context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_STYLE, style.key)
            .apply()
    }
}

class FlowSceneView(context: Context) : View(context) {

    private var style: FlowSceneStyle = FlowScenePrefs.get(context)
    private var darkMode: Boolean = true
    private var elapsedMinutes: Float = 0f
    private var isPaused: Boolean = false
    private var isRunning: Boolean = false
    private var frameScheduled: Boolean = false
    private var simTime: Float = 0f
    private var lastFrameMs: Long = 0L
    private var topSafePx: Float = 0f
    private var leftSafePx: Float = 0f
    private var bottomInsetPx: Float = 0f

    private val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        this.style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }
    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        this.style = Paint.Style.FILL
    }
    private val rippleHaloDark = RadialGradient(
        0f, 0f, 1f,
        intArrayOf(Color.argb(165, 243, 239, 226), Color.argb(52, 198, 213, 176), Color.TRANSPARENT),
        floatArrayOf(0f, 0.42f, 1f),
        Shader.TileMode.CLAMP
    )
    private val rippleHaloLight = RadialGradient(
        0f, 0f, 1f,
        intArrayOf(Color.argb(115, 100, 135, 80), Color.argb(38, 100, 135, 80), Color.TRANSPARENT),
        floatArrayOf(0f, 0.42f, 1f),
        Shader.TileMode.CLAMP
    )
    private val emberCoreDark = RadialGradient(
        0f, 0f, 1f,
        intArrayOf(Color.argb(242, 255, 250, 234), Color.argb(115, 242, 224, 184), Color.TRANSPARENT),
        floatArrayOf(0f, 0.36f, 1f),
        Shader.TileMode.CLAMP
    )
    private val emberCoreLight = RadialGradient(
        0f, 0f, 1f,
        intArrayOf(Color.argb(175, 218, 174, 102), Color.argb(55, 190, 160, 100), Color.TRANSPARENT),
        floatArrayOf(0f, 0.36f, 1f),
        Shader.TileMode.CLAMP
    )

    private val emberX = FloatArray(24) { sin(it * 11.3).toFloat() * 0.44f }
    private val emberT = FloatArray(24) { it / 24f }
    private val emberSp = FloatArray(24) { 0.036f + (it % 5) * 0.011f }
    private val emberR = FloatArray(24) { 1.3f + (it % 3) * 0.85f }
    private val emberSway = FloatArray(24) { 10f + (it % 4) * 6f }

    private val frameRunnable = object : Runnable {
        override fun run() {
            frameScheduled = false
            if (!isRunning || isPaused) return
            val now = SystemClock.uptimeMillis()
            if (lastFrameMs > 0L) {
                simTime += ((now - lastFrameMs) / 1000f).coerceIn(0f, 0.05f)
            }
            lastFrameMs = now
            invalidate()
            frameScheduled = true
            postOnAnimation(this)
        }
    }

    private fun ensureLoop() {
        if (!isRunning || isPaused) {
            frameScheduled = false
            removeCallbacks(frameRunnable)
            return
        }
        if (frameScheduled) return
        frameScheduled = true
        lastFrameMs = SystemClock.uptimeMillis()
        postOnAnimation(frameRunnable)
    }

    fun getStyle(): FlowSceneStyle = style

    fun setStyle(newStyle: FlowSceneStyle) {
        if (style == newStyle) return
        style = newStyle
        FlowScenePrefs.set(context, newStyle)
        invalidate()
    }

    fun setDarkMode(dark: Boolean) {
        if (darkMode == dark) return
        darkMode = dark
        invalidate()
    }

    fun setElapsedMs(elapsedMs: Long) {
        elapsedMinutes = (elapsedMs.coerceAtLeast(0L) / 60_000f)
        if (isPaused || !isRunning) invalidate()
    }

    fun setPaused(paused: Boolean) {
        if (isPaused == paused) return
        isPaused = paused
        ensureLoop()
    }

    fun startAnimating() {
        isRunning = true
        ensureLoop()
    }

    fun stopAnimating() {
        isRunning = false
        frameScheduled = false
        removeCallbacks(frameRunnable)
    }

    /** يحدّد منطقة الأمان للعداد عشان أنيميشن الفلو يعيش في منطقته المنفصلة من غير تداخل. */
    fun setSafeZone(topPx: Float, leftPx: Float, bottomPx: Float) {
        val t = if (topPx < 0f) 0f else topPx
        val l = if (leftPx < 0f) 0f else leftPx
        val b = if (bottomPx < 0f) 0f else bottomPx
        if (t != topSafePx || l != leftSafePx || b != bottomInsetPx) {
            topSafePx = t
            leftSafePx = l
            bottomInsetPx = b
            invalidate()
        }
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        startAnimating()
    }

    override fun onDetachedFromWindow() {
        stopAnimating()
        super.onDetachedFromWindow()
    }

    override fun onWindowVisibilityChanged(visibility: Int) {
        super.onWindowVisibilityChanged(visibility)
        // بنوقف لما الشاشة تختفي بس؛ إعادة التشغيل مسؤولية صاحب الشاشة عشان الإيقاف اليدوي ميتلغيش.
        if (visibility != VISIBLE) stopAnimating()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return
        val depth = (elapsedMinutes / 60f).coerceIn(0f, 1f)
        when (style) {
            FlowSceneStyle.RIPPLES -> drawRipples(canvas, w, h, depth)
            FlowSceneStyle.EMBER -> drawEmber(canvas, w, h, depth)
        }
    }

    /**
     * كاش للتدرّجات: بدل ما نعمل RadialGradient جديد كل فريم (٦٠ في الثانية)،
     * بنعمل واحد لكل مجموعة معاملات مقرّبة ونعيد استخدامه.
     */
    private val gradCache = HashMap<String, RadialGradient>()

    private fun cachedRadial(
        key: String,
        cx: Float,
        cy: Float,
        r: Float,
        colors: IntArray,
        stops: FloatArray?
    ): RadialGradient {
        gradCache[key]?.let { return it }
        if (gradCache.size > 32) gradCache.clear()
        val g = RadialGradient(cx, cy, r.coerceAtLeast(1f), colors, stops, Shader.TileMode.CLAMP)
        gradCache[key] = g
        return g
    }

    private fun q(v: Float): Int = (v * 24f).roundToInt()


    private fun drawRipples(canvas: Canvas, w: Float, h: Float, d: Float) {
        val isLand = w > h
        val s = min(w, h) / (if (isLand) 340f else 360f)
        val artLeft = if (isLand) (if (leftSafePx > 0f) leftSafePx else w * 0.44f) else 0f
        val artTop = if (topSafePx > 0f) topSafePx else h * (if (isLand) 0.14f else 0.40f)
        val artBottom = (h - bottomInsetPx).coerceAtLeast(artTop + 100f)
        val artW = (w - artLeft).coerceAtLeast(100f)
        val artH = (artBottom - artTop).coerceAtLeast(100f)
        val cx = artLeft + artW * 0.50f
        val cy = artTop + artH * 0.50f
        val maxR = min(artW * 0.44f, artH * 0.44f) * (0.94f + d * 0.06f)

        bgPaint.color = if (darkMode) Color.parseColor("#0B0D0A") else Color.parseColor("#E9EEE2")
        canvas.drawRect(0f, 0f, w, h, bgPaint)

        fillPaint.shader = cachedRadial(
            "rip:${w.toInt()}:${h.toInt()}:$darkMode:${q(d)}",
            cx, cy, (maxR * 1.85f).coerceAtLeast(1f),
            intArrayOf(
                if (darkMode) Color.argb(((0.45f + d * 0.24f) * 255).toInt(), 44, 62, 42)
                else Color.argb(((0.50f + d * 0.16f) * 255).toInt(), 170, 194, 152),
                Color.TRANSPARENT
            ),
            null,
        )
        canvas.drawRect(0f, 0f, w, h, fillPaint)
        fillPaint.shader = null

        val rings = (5 + d * 4f).roundToInt()
        for (i in 0 until rings) {
            val p = (simTime * 0.11f + i.toFloat() / rings) % 1f
            val r = 12f * s + p.pow(0.9f) * maxR
            val env = sin(p * PI.toFloat()).coerceIn(0f, 1f)
            val isHero = i % 3 == 0
            strokePaint.color = if (darkMode) {
                if (isHero) Color.argb((env * 0.36f * 255).toInt(), 243, 239, 226)
                else Color.argb((env * 0.22f * 255).toInt(), 198, 213, 176)
            } else {
                if (isHero) Color.argb((env * 0.34f * 255).toInt(), 68, 100, 55)
                else Color.argb((env * 0.20f * 255).toInt(), 100, 135, 80)
            }
            strokePaint.strokeWidth = (if (isHero) 1.55f else 0.95f) * s * (1f - p * 0.4f)
            canvas.drawCircle(cx, cy, r, strokePaint)
        }

        val br = 0.5f + 0.5f * sin(simTime * 1.05f)
        val haloR = ((30f + br * 10f + d * 14f) * s).coerceAtLeast(1f)
        fillPaint.shader = if (darkMode) rippleHaloDark else rippleHaloLight
        canvas.save()
        canvas.translate(cx, cy)
        canvas.scale(haloR, haloR)
        canvas.drawCircle(0f, 0f, 1f, fillPaint)
        canvas.restore()
        fillPaint.shader = null

        fillPaint.color = if (darkMode) Color.parseColor("#F7F3E6") else Color.parseColor("#3C5B30")
        canvas.drawCircle(cx, cy, (4.0f + br * 0.9f) * s, fillPaint)
    }

    private fun drawEmber(canvas: Canvas, w: Float, h: Float, d: Float) {
        val isLand = w > h
        val s = min(w, h) / (if (isLand) 340f else 360f)
        val artLeft = if (isLand) (if (leftSafePx > 0f) leftSafePx else w * 0.44f) else 0f
        val artTop = if (topSafePx > 0f) topSafePx else h * (if (isLand) 0.14f else 0.40f)
        val artBottom = (h - bottomInsetPx).coerceAtLeast(artTop + 100f)
        val artW = (w - artLeft).coerceAtLeast(100f)
        val artH = (artBottom - artTop).coerceAtLeast(100f)
        val cx = artLeft + artW * 0.50f
        val cy = artTop + artH * 0.72f

        bgPaint.color = if (darkMode) Color.parseColor("#0B0D0A") else Color.parseColor("#EEEBE1")
        canvas.drawRect(0f, 0f, w, h, bgPaint)

        val br = 0.5f + 0.5f * (sin(simTime * 0.78f) * 0.72f + sin(simTime * 0.31f) * 0.28f)
        val spread = 1f + d * 0.55f
        val wideR = min((150f + br * 18f) * spread * s, min(artW * 0.44f, artH * 0.48f))

        fillPaint.shader = cachedRadial(
            "emb:${w.toInt()}:${h.toInt()}:$darkMode:${q(d)}:${q(br)}",
            cx, cy, wideR.coerceAtLeast(1f),
            intArrayOf(
                if (darkMode) Color.argb(((0.34f + d * 0.16f) * 255).toInt(), 248, 234, 200)
                else Color.argb(((0.40f + d * 0.14f) * 255).toInt(), 218, 176, 102),
                if (darkMode) Color.argb(((0.16f + d * 0.08f) * 255).toInt(), 208, 202, 152)
                else Color.argb(60, 190, 198, 158),
                Color.TRANSPARENT
            ),
            floatArrayOf(0f, 0.38f, 1f),
        )
        canvas.drawRect(0f, 0f, w, h, fillPaint)
        fillPaint.shader = null

        val ringSpan = min((88f + d * 42f) * s, min(artW * 0.40f, artH * 0.40f))
        for (k in 0 until 2) {
            val hp = (simTime * 0.15f + k * 0.5f) % 1f
            val env = sin(hp * PI.toFloat()).coerceIn(0f, 1f)
            strokePaint.color = if (darkMode) {
                Color.argb((env * 0.11f * 255).toInt(), 243, 233, 206)
            } else {
                Color.argb((env * 0.16f * 255).toInt(), 148, 102, 38)
            }
            strokePaint.strokeWidth = 0.9f * s
            canvas.drawCircle(cx, cy - hp * min(8f * s, artH * 0.04f), min(12f * s, ringSpan * 0.25f) + hp * ringSpan, strokePaint)
        }

        val maxRise = artH * 0.62f
        val emberSpanX = artW * (if (isLand) 0.42f else 0.52f)
        val count = (10 + d * 12f).roundToInt().coerceAtMost(emberX.size)
        for (i in 0 until count) {
            val p = (emberT[i] + simTime * emberSp[i]) % 1f
            val mx = cx + emberX[i] * emberSpanX + sin(simTime * 0.85f + i) * emberSway[i] * 0.65f * s
            val my = cy - p * maxRise
            val env = sin(p * PI.toFloat()).coerceIn(0f, 1f)
            fillPaint.color = if (darkMode) {
                Color.argb((env * (0.48f + d * 0.22f) * 255).toInt(), 250, 238, 206)
            } else {
                Color.argb((env * (0.42f + d * 0.18f) * 255).toInt(), 148, 102, 38)
            }
            canvas.drawCircle(mx, my, emberR[i] * 0.8f * s * (1f - p * 0.35f), fillPaint)
        }

        val coreHaloR = min(((38f + br * 9f) * s * (1f + d * 0.22f)), artH * 0.34f).coerceAtLeast(1f)
        fillPaint.shader = if (darkMode) emberCoreDark else emberCoreLight
        canvas.save()
        canvas.translate(cx, cy)
        canvas.scale(coreHaloR, coreHaloR)
        canvas.drawCircle(0f, 0f, 1f, fillPaint)
        canvas.restore()
        fillPaint.shader = null

        fillPaint.color = if (darkMode) Color.parseColor("#FFF9EC") else Color.parseColor("#94661B")
        canvas.drawCircle(cx, cy, (4.8f + br * 1.2f + d * 1.8f) * s, fillPaint)
    }
}
