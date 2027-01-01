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
import kotlin.math.abs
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
    private var prevStyle: FlowSceneStyle? = null
    private var styleFade: Float = 1f

    private var darkMode: Boolean = true
    private var elapsedMinutes: Float = 0f
    private var isPaused: Boolean = false
    private var speedFactor: Float = 1f
    private var isRunning: Boolean = false
    private var frameScheduled: Boolean = false
    private var simTime: Float = 0f
    private var lastFrameMs: Long = 0L

    private var targetTopSafePx: Float = 0f
    private var targetLeftSafePx: Float = 0f
    private var targetBottomInsetPx: Float = 0f
    private var curTopSafePx: Float = 0f
    private var curLeftSafePx: Float = 0f
    private var curBottomInsetPx: Float = 0f
    private var hasSafeZoneInit: Boolean = false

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
        intArrayOf(Color.argb(104, 243, 239, 226), Color.argb(28, 198, 213, 176), Color.TRANSPARENT),
        floatArrayOf(0f, 0.44f, 1f),
        Shader.TileMode.CLAMP
    )
    private val rippleHaloLight = RadialGradient(
        0f, 0f, 1f,
        intArrayOf(Color.argb(42, 100, 135, 80), Color.argb(14, 100, 135, 80), Color.TRANSPARENT),
        floatArrayOf(0f, 0.44f, 1f),
        Shader.TileMode.CLAMP
    )
    private val emberCoreDark = RadialGradient(
        0f, 0f, 1f,
        intArrayOf(Color.argb(175, 255, 250, 234), Color.argb(62, 242, 224, 184), Color.TRANSPARENT),
        floatArrayOf(0f, 0.36f, 1f),
        Shader.TileMode.CLAMP
    )
    private val emberCoreLight = RadialGradient(
        0f, 0f, 1f,
        intArrayOf(Color.argb(76, 176, 132, 62), Color.argb(22, 176, 148, 86), Color.TRANSPARENT),
        floatArrayOf(0f, 0.38f, 1f),
        Shader.TileMode.CLAMP
    )

    private val emberX = FloatArray(24) { sin(it * 11.3).toFloat() * 0.44f }
    private val emberT = FloatArray(24) { it / 24f }
    private val emberSp = FloatArray(24) { 0.036f + (it % 5) * 0.011f }
    private val emberR = FloatArray(24) { 1.3f + (it % 3) * 0.85f }
    private val emberSway = FloatArray(24) { 10f + (it % 4) * 6f }

    private fun needsAnimationFrame(): Boolean {
        if (!isRunning) return false
        val targetSpeed = if (isPaused) 0f else 1f
        val zoneMoving = abs(curTopSafePx - targetTopSafePx) > 0.5f ||
            abs(curLeftSafePx - targetLeftSafePx) > 0.5f ||
            abs(curBottomInsetPx - targetBottomInsetPx) > 0.5f
        return !isPaused || speedFactor > 0.01f || abs(speedFactor - targetSpeed) > 0.01f || styleFade < 1f || zoneMoving
    }

    private val frameRunnable = object : Runnable {
        override fun run() {
            frameScheduled = false
            if (!isRunning) return
            val now = SystemClock.uptimeMillis()
            val dt = if (lastFrameMs > 0L) ((now - lastFrameMs) / 1000f).coerceIn(0f, 0.05f) else 0.016f
            lastFrameMs = now

            val targetSpeed = if (isPaused) 0f else 1f
            speedFactor += (targetSpeed - speedFactor) * (dt * 6.5f).coerceAtMost(1f)
            if (isPaused && speedFactor < 0.01f) speedFactor = 0f
            if (!isPaused && speedFactor > 0.99f) speedFactor = 1f
            simTime += dt * speedFactor

            if (styleFade < 1f) {
                styleFade = (styleFade + dt / 0.42f).coerceIn(0f, 1f)
                if (styleFade >= 1f) prevStyle = null
            }

            val zLerp = (dt * 6.8f).coerceAtMost(1f)
            curTopSafePx += (targetTopSafePx - curTopSafePx) * zLerp
            curLeftSafePx += (targetLeftSafePx - curLeftSafePx) * zLerp
            curBottomInsetPx += (targetBottomInsetPx - curBottomInsetPx) * zLerp
            if (abs(curTopSafePx - targetTopSafePx) <= 0.5f) curTopSafePx = targetTopSafePx
            if (abs(curLeftSafePx - targetLeftSafePx) <= 0.5f) curLeftSafePx = targetLeftSafePx
            if (abs(curBottomInsetPx - targetBottomInsetPx) <= 0.5f) curBottomInsetPx = targetBottomInsetPx

            invalidate()
            if (needsAnimationFrame()) {
                frameScheduled = true
                postOnAnimation(this)
            }
        }
    }

    private fun ensureLoop() {
        if (!needsAnimationFrame()) {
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
        prevStyle = style
        style = newStyle
        styleFade = 0f
        FlowScenePrefs.set(context, newStyle)
        invalidate()
        ensureLoop()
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

    fun setSafeZone(topPx: Float, leftPx: Float, bottomPx: Float) {
        val t = if (topPx < 0f) 0f else topPx
        val l = if (leftPx < 0f) 0f else leftPx
        val b = if (bottomPx < 0f) 0f else bottomPx
        if (!hasSafeZoneInit) {
            hasSafeZoneInit = true
            targetTopSafePx = t
            targetLeftSafePx = l
            targetBottomInsetPx = b
            curTopSafePx = t
            curLeftSafePx = l
            curBottomInsetPx = b
            invalidate()
            return
        }
        if (t != targetTopSafePx || l != targetLeftSafePx || b != targetBottomInsetPx) {
            targetTopSafePx = t
            targetLeftSafePx = l
            targetBottomInsetPx = b
            ensureLoop()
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
        if (visibility != VISIBLE) stopAnimating()
    }

    private fun renderStyle(target: FlowSceneStyle, canvas: Canvas, w: Float, h: Float, d: Float) {
        when (target) {
            FlowSceneStyle.RIPPLES -> drawRipples(canvas, w, h, d)
            FlowSceneStyle.EMBER -> drawEmber(canvas, w, h, d)
        }
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return
        val depth = (elapsedMinutes / 60f).coerceIn(0f, 1f)
        val old = prevStyle
        if (old != null && styleFade < 1f) {
            renderStyle(old, canvas, w, h, depth)
            val eased = Ui.SMOOTH_INTERPOLATOR.getInterpolation(styleFade)
            val alphaInt = (eased * 255f).roundToInt().coerceIn(0, 255)
            val layer = canvas.saveLayerAlpha(0f, 0f, w, h, alphaInt)
            renderStyle(style, canvas, w, h, depth)
            canvas.restoreToCount(layer)
        } else {
            renderStyle(style, canvas, w, h, depth)
        }
    }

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
        val artLeft = if (isLand) (if (curLeftSafePx > 0f) curLeftSafePx else w * 0.44f) else 0f
        val artTop = if (curTopSafePx > 0f) curTopSafePx else h * (if (isLand) 0.14f else 0.40f)
        val artBottom = (h - curBottomInsetPx).coerceAtLeast(artTop + 100f)
        val artW = (w - artLeft).coerceAtLeast(100f)
        val artH = (artBottom - artTop).coerceAtLeast(100f)
        val cx = artLeft + artW * 0.50f
        val cy = artTop + artH * 0.50f
        val rx = artW * 0.46f * (0.94f + d * 0.06f)
        val ry = min(artH * 0.44f, rx * (if (isLand) 0.85f else 0.72f)) * (0.94f + d * 0.06f)

        bgPaint.color = if (darkMode) Color.parseColor("#0B0D0A") else Color.parseColor("#E9EEE2")
        canvas.drawRect(0f, 0f, w, h, bgPaint)

        canvas.save()
        canvas.clipRect(artLeft, artTop, w, artBottom)
        fillPaint.shader = cachedRadial(
            "rip:${w.toInt()}:${h.toInt()}:${cx.toInt()}:${cy.toInt()}:$darkMode:${q(d)}",
            cx, cy, (rx * 1.25f).coerceAtLeast(1f),
            intArrayOf(
                if (darkMode) Color.argb(((0.24f + d * 0.10f) * 255).toInt(), 44, 62, 42)
                else Color.argb(((0.12f + d * 0.04f) * 255).toInt(), 170, 194, 152),
                Color.TRANSPARENT
            ),
            null
        )
        canvas.drawRect(0f, 0f, w, h, fillPaint)
        fillPaint.shader = null

        val rings = (5 + d * 4f).roundToInt()
        for (i in 0 until rings) {
            val p = (simTime * 0.11f + i.toFloat() / rings) % 1f
            val sc = 0.06f + p.pow(0.9f) * 0.94f
            val rX = rx * sc
            val rY = ry * sc
            val env = sin(p * PI.toFloat()).coerceIn(0f, 1f)
            val isHero = i % 3 == 0
            strokePaint.color = if (darkMode) {
                if (isHero) Color.argb((env * 0.36f * 255).toInt(), 243, 239, 226)
                else Color.argb((env * 0.21f * 255).toInt(), 198, 213, 176)
            } else {
                if (isHero) Color.argb((env * 0.32f * 255).toInt(), 68, 100, 55)
                else Color.argb((env * 0.18f * 255).toInt(), 100, 135, 80)
            }
            strokePaint.strokeWidth = (if (isHero) 1.50f else 0.92f) * s * (1f - p * 0.4f)
            canvas.drawOval(cx - rX, cy - rY, cx + rX, cy + rY, strokePaint)
        }

        val br = 0.5f + 0.5f * sin(simTime * 1.05f)
        val haloR = min(((24f + br * 7f + d * 8f) * s), artH * 0.24f).coerceAtLeast(1f)
        fillPaint.shader = if (darkMode) rippleHaloDark else rippleHaloLight
        canvas.save()
        canvas.translate(cx, cy)
        canvas.scale(haloR, haloR)
        canvas.drawCircle(0f, 0f, 1f, fillPaint)
        canvas.restore()
        fillPaint.shader = null

        fillPaint.color = if (darkMode) Color.parseColor("#F7F3E6") else Color.parseColor("#3C5B30")
        canvas.drawCircle(cx, cy, (3.8f + br * 0.8f) * s, fillPaint)
        canvas.restore()
    }

    private fun drawEmber(canvas: Canvas, w: Float, h: Float, d: Float) {
        val isLand = w > h
        val s = min(w, h) / (if (isLand) 340f else 360f)
        val artLeft = if (isLand) (if (curLeftSafePx > 0f) curLeftSafePx else w * 0.44f) else 0f
        val artTop = if (curTopSafePx > 0f) curTopSafePx else h * (if (isLand) 0.14f else 0.40f)
        val artBottom = (h - curBottomInsetPx).coerceAtLeast(artTop + 100f)
        val artW = (w - artLeft).coerceAtLeast(100f)
        val artH = (artBottom - artTop).coerceAtLeast(100f)
        val cx = artLeft + artW * 0.50f
        val cy = artTop + artH * 0.75f

        bgPaint.color = if (darkMode) Color.parseColor("#0B0D0A") else Color.parseColor("#EEEBE1")
        canvas.drawRect(0f, 0f, w, h, bgPaint)

        canvas.save()
        canvas.clipRect(artLeft, artTop, w, artBottom)
        val br = 0.5f + 0.5f * (sin(simTime * 0.78f) * 0.72f + sin(simTime * 0.31f) * 0.28f)
        val spread = 1f + d * 0.42f
        val wideR = min((136f + br * 14f) * spread * s, min(artW * 0.46f, artH * 0.54f))

        fillPaint.shader = cachedRadial(
            "emb:${w.toInt()}:${h.toInt()}:${cx.toInt()}:${cy.toInt()}:$darkMode:${q(d)}:${q(br)}",
            cx, cy, wideR.coerceAtLeast(1f),
            intArrayOf(
                if (darkMode) Color.argb(((0.20f + d * 0.08f) * 255).toInt(), 248, 234, 200)
                else Color.argb(((0.12f + d * 0.04f) * 255).toInt(), 196, 158, 92),
                if (darkMode) Color.argb(((0.08f + d * 0.04f) * 255).toInt(), 208, 202, 152)
                else Color.argb(16, 190, 198, 158),
                Color.TRANSPARENT
            ),
            floatArrayOf(0f, 0.38f, 1f)
        )
        canvas.drawRect(0f, 0f, w, h, fillPaint)
        fillPaint.shader = null

        val ringSpan = min((92f + d * 38f) * s, min(artW * 0.44f, artH * 0.46f))
        for (k in 0 until 2) {
            val hp = (simTime * 0.15f + k * 0.5f) % 1f
            val env = sin(hp * PI.toFloat()).coerceIn(0f, 1f)
            strokePaint.color = if (darkMode) {
                Color.argb((env * 0.11f * 255).toInt(), 243, 233, 206)
            } else {
                Color.argb((env * 0.14f * 255).toInt(), 148, 102, 38)
            }
            strokePaint.strokeWidth = 0.9f * s
            canvas.drawCircle(cx, cy - hp * min(8f * s, artH * 0.04f), min(12f * s, ringSpan * 0.25f) + hp * ringSpan, strokePaint)
        }

        val maxRise = artH * 0.72f
        val emberSpanX = artW * (if (isLand) 0.50f else 0.60f)
        val count = (10 + d * 12f).roundToInt().coerceAtMost(emberX.size)
        for (i in 0 until count) {
            val p = (emberT[i] + simTime * emberSp[i]) % 1f
            val mx = cx + emberX[i] * emberSpanX + sin(simTime * 0.85f + i) * emberSway[i] * 0.65f * s
            val my = cy - p * maxRise
            val env = sin(p * PI.toFloat()).coerceIn(0f, 1f)
            fillPaint.color = if (darkMode) {
                Color.argb((env * (0.48f + d * 0.22f) * 255).toInt(), 250, 238, 206)
            } else {
                Color.argb((env * (0.40f + d * 0.16f) * 255).toInt(), 148, 102, 38)
            }
            canvas.drawCircle(mx, my, emberR[i] * 1.05f * s * (1f - p * 0.35f), fillPaint)
        }

        val coreHaloR = min(((26f + br * 6f) * s * (1f + d * 0.16f)), artH * 0.24f).coerceAtLeast(1f)
        fillPaint.shader = if (darkMode) emberCoreDark else emberCoreLight
        canvas.save()
        canvas.translate(cx, cy)
        canvas.scale(coreHaloR, coreHaloR)
        canvas.drawCircle(0f, 0f, 1f, fillPaint)
        canvas.restore()
        fillPaint.shader = null

        fillPaint.color = if (darkMode) Color.parseColor("#FFF9EC") else Color.parseColor("#94661B")
        canvas.drawCircle(cx, cy, (4.4f + br * 1.0f + d * 1.4f) * s, fillPaint)
        canvas.restore()
    }
}
