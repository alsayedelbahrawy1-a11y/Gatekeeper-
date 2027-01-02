package com.alsayed.gatekeeper

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.Shader
import android.os.SystemClock
import android.view.View
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin

enum class FlowSceneStyle(val key: String, val label: String) {
    RIPPLES("ripples", "Still Ripples"),
    RESONANCE("resonance", "Resonance");

    fun next(): FlowSceneStyle {
        val all = values()
        return all[(ordinal + 1) % all.size]
    }
}

object FlowScenePrefs {
    private const val PREF_NAME = "gatekeeper_ui_prefs"
    private const val KEY_STYLE = "flow_scene_style"

    fun fromKey(raw: String?): FlowSceneStyle = when (raw) {
        FlowSceneStyle.RESONANCE.key, "ember" -> FlowSceneStyle.RESONANCE
        else -> FlowSceneStyle.RIPPLES
    }

    fun get(context: Context): FlowSceneStyle {
        val raw = context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .getString(KEY_STYLE, FlowSceneStyle.RIPPLES.key)
        return fromKey(raw)
    }

    fun set(context: Context, style: FlowSceneStyle) {
        context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .edit().putString(KEY_STYLE, style.key).apply()
    }
}

class FlowSceneView(context: Context) : View(context) {

    private var style: FlowSceneStyle = FlowScenePrefs.get(context)
    private var prevStyle: FlowSceneStyle? = null
    private var styleFade = 1f
    private var darkMode = true
    private var elapsedMinutes = 0f
    private var isPaused = false
    private var speedFactor = 1f
    private var isRunning = false
    private var frameScheduled = false
    private var simTime = 0f
    private var lastFrameMs = 0L
    private var horizonPulseAt = -1f

    private var targetTopSafePx = 0f
    private var targetLeftSafePx = 0f
    private var targetBottomInsetPx = 0f
    private var curTopSafePx = 0f
    private var curLeftSafePx = 0f
    private var curBottomInsetPx = 0f
    private var hasSafeZoneInit = false

    private val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        this.style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND
    }
    private val trailPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        this.style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND
    }
    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { this.style = Paint.Style.FILL }
    private val ribbonPath = Path()

    private val rippleBgDark = RadialGradient(0f, 0f, 1f, intArrayOf(Color.argb(74, 44, 62, 42), Color.TRANSPARENT), null, Shader.TileMode.CLAMP)
    private val rippleBgLight = RadialGradient(0f, 0f, 1f, intArrayOf(Color.argb(36, 170, 194, 152), Color.TRANSPARENT), null, Shader.TileMode.CLAMP)
    private val rippleHaloDark = RadialGradient(0f, 0f, 1f, intArrayOf(Color.argb(104, 243, 239, 226), Color.argb(28, 198, 213, 176), Color.TRANSPARENT), floatArrayOf(0f, 0.44f, 1f), Shader.TileMode.CLAMP)
    private val rippleHaloLight = RadialGradient(0f, 0f, 1f, intArrayOf(Color.argb(42, 100, 135, 80), Color.argb(14, 100, 135, 80), Color.TRANSPARENT), floatArrayOf(0f, 0.44f, 1f), Shader.TileMode.CLAMP)
    private val resBgDark = RadialGradient(0f, 0f, 1f, intArrayOf(Color.argb(46, 168, 190, 146), Color.argb(26, 34, 48, 35), Color.TRANSPARENT), floatArrayOf(0f, 0.52f, 1f), Shader.TileMode.CLAMP)
    private val resBgLight = RadialGradient(0f, 0f, 1f, intArrayOf(Color.argb(28, 100, 138, 78), Color.TRANSPARENT), null, Shader.TileMode.CLAMP)
    private val resBeadDark = RadialGradient(0f, 0f, 1f, intArrayOf(Color.argb(184, 243, 239, 226), Color.argb(52, 198, 213, 176), Color.TRANSPARENT), floatArrayOf(0f, 0.38f, 1f), Shader.TileMode.CLAMP)
    private val resBeadLight = RadialGradient(0f, 0f, 1f, intArrayOf(Color.argb(108, 56, 86, 44), Color.argb(26, 100, 138, 78), Color.TRANSPARENT), floatArrayOf(0f, 0.40f, 1f), Shader.TileMode.CLAMP)
    private val resCenterDark = RadialGradient(0f, 0f, 1f, intArrayOf(Color.argb(72, 243, 239, 226), Color.argb(24, 198, 213, 176), Color.TRANSPARENT), floatArrayOf(0f, 0.46f, 1f), Shader.TileMode.CLAMP)
    private val resCenterLight = RadialGradient(0f, 0f, 1f, intArrayOf(Color.argb(42, 68, 100, 55), Color.TRANSPARENT), null, Shader.TileMode.CLAMP)

    private fun needsAnimationFrame(): Boolean {
        if (!isRunning) return false
        val targetSpeed = if (isPaused) 0f else 1f
        val zoneMoving = abs(curTopSafePx - targetTopSafePx) > 0.5f || abs(curLeftSafePx - targetLeftSafePx) > 0.5f || abs(curBottomInsetPx - targetBottomInsetPx) > 0.5f
        val pulseActive = horizonPulseAt >= 0f && (simTime - horizonPulseAt) < 2.6f
        return !isPaused || speedFactor > 0.01f || abs(speedFactor - targetSpeed) > 0.01f || styleFade < 1f || zoneMoving || pulseActive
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
            if (needsAnimationFrame()) { frameScheduled = true; postOnAnimation(this) }
        }
    }

    private fun ensureLoop() {
        if (!needsAnimationFrame()) { frameScheduled = false; removeCallbacks(frameRunnable); return }
        if (frameScheduled) return
        frameScheduled = true
        lastFrameMs = SystemClock.uptimeMillis()
        postOnAnimation(frameRunnable)
    }

    fun getStyle(): FlowSceneStyle = style
    fun setStyle(newStyle: FlowSceneStyle) {
        if (style == newStyle) return
        prevStyle = style; style = newStyle; styleFade = 0f
        FlowScenePrefs.set(context, newStyle); invalidate(); ensureLoop()
    }
    fun setDarkMode(dark: Boolean) { if (darkMode != dark) { darkMode = dark; invalidate() } }
    fun setElapsedMs(elapsedMs: Long) { elapsedMinutes = (elapsedMs.coerceAtLeast(0L) / 60_000f); if (isPaused || !isRunning) invalidate() }
    fun setPaused(paused: Boolean) { if (isPaused != paused) { isPaused = paused; ensureLoop() } }
    fun startAnimating() { isRunning = true; ensureLoop() }
    fun stopAnimating() { isRunning = false; frameScheduled = false; removeCallbacks(frameRunnable) }
    fun triggerHorizonPulse() { horizonPulseAt = simTime; ensureLoop() }

    fun setSafeZone(topPx: Float, leftPx: Float, bottomPx: Float) {
        val t = topPx.coerceAtLeast(0f); val l = leftPx.coerceAtLeast(0f); val b = bottomPx.coerceAtLeast(0f)
        if (!hasSafeZoneInit) {
            hasSafeZoneInit = true
            targetTopSafePx = t; targetLeftSafePx = l; targetBottomInsetPx = b
            curTopSafePx = t; curLeftSafePx = l; curBottomInsetPx = b
            invalidate(); return
        }
        if (t != targetTopSafePx || l != targetLeftSafePx || b != targetBottomInsetPx) {
            targetTopSafePx = t; targetLeftSafePx = l; targetBottomInsetPx = b; ensureLoop()
        }
    }

    override fun onAttachedToWindow() { super.onAttachedToWindow(); startAnimating() }
    override fun onDetachedFromWindow() { stopAnimating(); super.onDetachedFromWindow() }
    override fun onWindowVisibilityChanged(visibility: Int) { super.onWindowVisibilityChanged(visibility); if (visibility != VISIBLE) stopAnimating() }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat(); val h = height.toFloat()
        if (w <= 0f || h <= 0f) return
        val depth = (elapsedMinutes / 60f).coerceIn(0f, 1f)
        val old = prevStyle
        if (old != null && styleFade < 1f) {
            renderStyle(old, canvas, w, h, depth)
            val a = (Ui.SMOOTH_INTERPOLATOR.getInterpolation(styleFade) * 255f).roundToInt().coerceIn(0, 255)
            val layer = canvas.saveLayerAlpha(0f, 0f, w, h, a)
            renderStyle(style, canvas, w, h, depth)
            canvas.restoreToCount(layer)
        } else {
            renderStyle(style, canvas, w, h, depth)
        }
    }

    private fun renderStyle(target: FlowSceneStyle, canvas: Canvas, w: Float, h: Float, d: Float) {
        if (target == FlowSceneStyle.RIPPLES) drawRipples(canvas, w, h, d) else drawResonance(canvas, w, h, d)
    }

    private fun drawUnitRadial(canvas: Canvas, cx: Float, cy: Float, r: Float, shader: Shader, alphaInt: Int) {
        if (r <= 1f || alphaInt <= 0) return
        fillPaint.shader = shader; fillPaint.alpha = alphaInt.coerceIn(0, 255)
        canvas.save(); canvas.translate(cx, cy); canvas.scale(r, r); canvas.drawCircle(0f, 0f, 1f, fillPaint); canvas.restore()
        fillPaint.shader = null; fillPaint.alpha = 255
    }

    private fun drawHorizonPulse(canvas: Canvas, cx: Float, cy: Float, maxR: Float, s: Float) {
        if (horizonPulseAt < 0f) return
        val age = simTime - horizonPulseAt
        if (age !in 0f..2.6f) { if (age > 2.6f) horizonPulseAt = -1f; return }
        val p = (age / 2.6f).coerceIn(0f, 1f)
        val eased = Ui.SMOOTH_INTERPOLATOR.getInterpolation(p)
        strokePaint.color = if (darkMode) Color.argb(((1f - eased) * 140f).toInt(), 198, 213, 176)
        else Color.argb(((1f - eased) * 130f).toInt(), 68, 100, 55)
        strokePaint.strokeWidth = (1.6f * (1f - eased * 0.4f)) * s
        canvas.drawCircle(cx, cy, (14f * s) + eased * maxR, strokePaint)
    }

    private fun lerp(a: Float, b: Float, t: Float): Float = a + (b - a) * t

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

        canvas.save(); canvas.clipRect(artLeft, artTop, w, artBottom)
        drawUnitRadial(canvas, cx, cy, (rx * 1.25f).coerceAtLeast(1f), if (darkMode) rippleBgDark else rippleBgLight, lerp(185f, 255f, d).toInt())
        val rings = (5 + d * 4f).roundToInt()
        for (i in 0 until rings) {
            val p = (simTime * 0.11f + i.toFloat() / rings) % 1f
            val sc = 0.06f + p.pow(0.9f) * 0.94f
            val env = sin(p * PI.toFloat()).coerceIn(0f, 1f)
            val isHero = i % 3 == 0
            strokePaint.color = if (darkMode) {
                if (isHero) Color.argb((env * 0.36f * 255).toInt(), 243, 239, 226) else Color.argb((env * 0.21f * 255).toInt(), 198, 213, 176)
            } else {
                if (isHero) Color.argb((env * 0.32f * 255).toInt(), 68, 100, 55) else Color.argb((env * 0.18f * 255).toInt(), 100, 135, 80)
            }
            strokePaint.strokeWidth = (if (isHero) 1.50f else 0.92f) * s * (1f - p * 0.4f)
            canvas.drawOval(cx - rx * sc, cy - ry * sc, cx + rx * sc, cy + ry * sc, strokePaint)
        }
        drawHorizonPulse(canvas, cx, cy, min(rx, ry) * 0.95f, s)
        val br = 0.5f + 0.5f * sin(simTime * 1.05f)
        drawUnitRadial(canvas, cx, cy, min(((24f + br * 7f + d * 8f) * s), artH * 0.24f), if (darkMode) rippleHaloDark else rippleHaloLight, 255)
        fillPaint.color = if (darkMode) Color.parseColor("#F7F3E6") else Color.parseColor("#3C5B30")
        canvas.drawCircle(cx, cy, (3.8f + br * 0.8f) * s, fillPaint)
        canvas.restore()
    }

    private fun drawResonance(canvas: Canvas, w: Float, h: Float, d: Float) {
        val isLand = w > h
        val s = min(w, h) / (if (isLand) 340f else 360f)
        val artLeft = if (isLand) (if (curLeftSafePx > 0f) curLeftSafePx else w * 0.44f) else 0f
        val artTop = if (curTopSafePx > 0f) curTopSafePx else h * (if (isLand) 0.14f else 0.40f)
        val artBottom = (h - curBottomInsetPx).coerceAtLeast(artTop + 100f)
        val artW = (w - artLeft).coerceAtLeast(100f)
        val artH = (artBottom - artTop).coerceAtLeast(100f)
        val cx = artLeft + artW * 0.50f
        val cy = artTop + artH * 0.50f
        val rx = min(min(artW * 0.41f, 148f * s), artH * 0.54f)
        val ry = min(artH * 0.38f, rx * (if (isLand) 0.68f else 0.78f))
        val br = 0.5f - 0.5f * cos(simTime * (PI.toFloat() * 2f / 8f))

        bgPaint.color = if (darkMode) Color.parseColor("#0B0D0A") else Color.parseColor("#E9EEE2")
        canvas.drawRect(0f, 0f, w, h, bgPaint)

        canvas.save(); canvas.clipRect(artLeft, artTop, w, artBottom)
        drawUnitRadial(canvas, cx, cy, max(rx, ry) * 1.25f, if (darkMode) resBgDark else resBgLight, lerp(180f, 255f, d).toInt())

        strokePaint.color = if (darkMode) Color.argb(26, 198, 213, 176) else Color.argb(26, 68, 100, 55)
        strokePaint.strokeWidth = 0.75f * s
        canvas.drawOval(cx - rx * 1.04f, cy - ry * 1.04f, cx + rx * 1.04f, cy + ry * 1.04f, strokePaint)

        val layers = (2 + d * 3f).roundToInt().coerceIn(2, 5)
        val basePhase = simTime * 0.085f + 0.52f
        val steps = 160
        for (l in (layers - 1) downTo 0) {
            val isHero = l == 0
            val sc = 1f - l * 0.085f
            val delta = basePhase + l * 0.24f
            ribbonPath.reset()
            for (i in 0..steps) {
                val t = (i / steps.toFloat()) * PI.toFloat() * 2f
                val x = cx + sin(2f * t + delta) * rx * sc
                val y = cy + sin(3f * t) * ry * sc
                if (i == 0) ribbonPath.moveTo(x, y) else ribbonPath.lineTo(x, y)
            }
            val aInt = ((if (isHero) lerp(0.32f, 0.52f, d) else 0.12f + (1f - l.toFloat() / layers.toFloat()) * 0.14f) * 255f).toInt().coerceIn(0, 255)
            strokePaint.color = if (darkMode) {
                if (isHero) Color.argb(aInt, 243, 239, 226) else Color.argb(aInt, 198, 213, 176)
            } else {
                if (isHero) Color.argb(aInt, 48, 76, 38) else Color.argb(aInt, 92, 126, 72)
            }
            strokePaint.strokeWidth = (if (isHero) 1.35f else 0.85f) * s
            canvas.drawPath(ribbonPath, strokePaint)
        }

        val beadCount = if (d > 0.35f) 2 else 1
        for (b in 0 until beadCount) {
            val headT = simTime * 0.24f + b * PI.toFloat()
            for (sg in 0 until 16) {
                val u0 = sg / 16f; val u1 = (sg + 1) / 16f
                val t0 = headT - 0.55f * (1f - u0); val t1 = headT - 0.55f * (1f - u1)
                val ta = (u1 * u1 * (if (b == 0) 0.72f else 0.45f) * 255f).toInt().coerceIn(0, 255)
                trailPaint.color = if (darkMode) {
                    if (b == 0) Color.argb(ta, 243, 239, 226) else Color.argb(ta, 198, 213, 176)
                } else {
                    if (b == 0) Color.argb(ta, 48, 76, 38) else Color.argb(ta, 92, 126, 72)
                }
                trailPaint.strokeWidth = lerp(0.7f, if (b == 0) 2.1f else 1.5f, u1) * s
                canvas.drawLine(cx + sin(2f * t0 + basePhase) * rx, cy + sin(3f * t0) * ry, cx + sin(2f * t1 + basePhase) * rx, cy + sin(3f * t1) * ry, trailPaint)
            }
            val bx = cx + sin(2f * headT + basePhase) * rx
            val by = cy + sin(3f * headT) * ry
            drawUnitRadial(canvas, bx, by, (if (b == 0) 11f else 8f) * s, if (darkMode) resBeadDark else resBeadLight, 255)
            fillPaint.color = if (darkMode) (if (b == 0) Color.parseColor("#FFFDF4") else Color.parseColor("#C6D5B0")) else Color.parseColor("#2F4C26")
            canvas.drawCircle(bx, by, (if (b == 0) 2.5f else 2.0f) * s, fillPaint)
        }
        drawHorizonPulse(canvas, cx, cy, min(rx, ry) * 0.96f, s)
        drawUnitRadial(canvas, cx, cy, (18f + br * 6f) * s, if (darkMode) resCenterDark else resCenterLight, lerp(170f, 255f, br).toInt())
        fillPaint.color = if (darkMode) Color.argb(184, 243, 239, 226) else Color.argb(174, 48, 76, 38)
        canvas.drawCircle(cx, cy, (2.8f + br * 0.8f) * s, fillPaint)
        canvas.restore()
    }
}
