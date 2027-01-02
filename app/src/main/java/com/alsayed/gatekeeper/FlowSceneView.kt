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
import kotlin.math.roundToInt
import kotlin.math.sin

enum class FlowSceneStyle(val key: String, val label: String) {
    GUILLOCHE("guilloche", "Guilloch\u00E9"),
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
        else -> FlowSceneStyle.GUILLOCHE // migrates legacy "ripples" cleanly
    }

    fun get(context: Context): FlowSceneStyle {
        val raw = context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .getString(KEY_STYLE, FlowSceneStyle.GUILLOCHE.key)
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
    private val curvePath = Path()

    private val bgGlowDark = RadialGradient(0f, 0f, 1f, intArrayOf(Color.argb(46, 168, 190, 146), Color.argb(24, 34, 48, 35), Color.TRANSPARENT), floatArrayOf(0f, 0.52f, 1f), Shader.TileMode.CLAMP)
    private val bgGlowLight = RadialGradient(0f, 0f, 1f, intArrayOf(Color.argb(30, 100, 138, 78), Color.TRANSPARENT), null, Shader.TileMode.CLAMP)
    private val beadDark = RadialGradient(0f, 0f, 1f, intArrayOf(Color.argb(184, 243, 239, 226), Color.argb(52, 198, 213, 176), Color.TRANSPARENT), floatArrayOf(0f, 0.38f, 1f), Shader.TileMode.CLAMP)
    private val beadLight = RadialGradient(0f, 0f, 1f, intArrayOf(Color.argb(108, 56, 86, 44), Color.argb(26, 100, 138, 78), Color.TRANSPARENT), floatArrayOf(0f, 0.40f, 1f), Shader.TileMode.CLAMP)
    private val centerDark = RadialGradient(0f, 0f, 1f, intArrayOf(Color.argb(72, 243, 239, 226), Color.argb(24, 198, 213, 176), Color.TRANSPARENT), floatArrayOf(0f, 0.46f, 1f), Shader.TileMode.CLAMP)
    private val centerLight = RadialGradient(0f, 0f, 1f, intArrayOf(Color.argb(42, 68, 100, 55), Color.TRANSPARENT), null, Shader.TileMode.CLAMP)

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
            simTime += dt * speedFactor * SCENE_SPEED_MULT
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
        if (target == FlowSceneStyle.GUILLOCHE) drawGuilloche(canvas, w, h, d) else drawResonance(canvas, w, h, d)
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
        val eased = Ui.SMOOTH_INTERPOLATOR.getInterpolation((age / 2.6f).coerceIn(0f, 1f))
        strokePaint.color = if (darkMode) Color.argb(((1f - eased) * 140f).toInt(), 198, 213, 176)
        else Color.argb(((1f - eased) * 130f).toInt(), 68, 100, 55)
        strokePaint.strokeWidth = (1.6f * (1f - eased * 0.4f)) * s
        canvas.drawCircle(cx, cy, (14f * s) + eased * maxR, strokePaint)
    }

    private fun lerp(a: Float, b: Float, t: Float): Float = a + (b - a) * t

    /** 1A · Guilloché Rosette — 4 counter-rotating watchmaker rosette layers (speed 0.8x, zero gold). */
    private fun drawGuilloche(canvas: Canvas, w: Float, h: Float, d: Float) {
        val isLand = w > h
        val s = min(w, h) / (if (isLand) 340f else 360f)
        val pad = Ui.dpf(context, 6f)
        val artLeft = if (isLand) (if (curLeftSafePx > 0f) curLeftSafePx else w * 0.44f) else 0f
        val artTop = if (curTopSafePx > 0f) curTopSafePx else h * (if (isLand) 0.14f else 0.40f)
        val artBottom = (h - curBottomInsetPx).coerceAtLeast(artTop + 100f)
        val artW = (w - artLeft - pad * 2f).coerceAtLeast(80f)
        val artH = (artBottom - artTop - pad * 2f).coerceAtLeast(80f)
        val cx = artLeft + pad + artW * 0.50f
        val cy = artTop + pad + artH * 0.50f
        val R = min(min(artW * 0.40f, artH * 0.43f), 142f * s)
        val br = 0.5f - 0.5f * cos(simTime * (PI.toFloat() * 2f / 8f))

        bgPaint.color = if (darkMode) Color.parseColor("#0B0D0A") else Color.parseColor("#E9EEE2")
        canvas.drawRect(0f, 0f, w, h, bgPaint)

        canvas.save()
        canvas.clipRect(artLeft, artTop, w, artBottom)
        drawUnitRadial(canvas, cx, cy, R * 1.35f, if (darkMode) bgGlowDark else bgGlowLight, lerp(180f, 255f, d).toInt())

        val layers = GUILLOCHE_DENSITY // 4 approved layers
        val steps = 220
        val twoPi = PI.toFloat() * 2f
        for (l in 0 until layers) {
            val isHero = l == 0
            val lobes = if (l % 2 == 0) 7f else 5f
            val sc = 0.72f + (l.toFloat() / layers.toFloat()) * 0.30f
            val rot = simTime * (if (l % 2 == 0) 0.08f else -0.06f) + l * 0.42f
            val amp = (0.14f + d * 0.09f) * sc
            curvePath.reset()
            for (i in 0..steps) {
                val a = (i / steps.toFloat()) * twoPi
                val r = R * sc * (0.86f + amp * cos(lobes * a + rot * 2.2f))
                val x = cx + cos(a + rot) * r
                val y = cy + sin(a + rot) * r * 0.90f
                if (i == 0) curvePath.moveTo(x, y) else curvePath.lineTo(x, y)
            }
            val aInt = ((if (isHero) 0.46f else 0.16f + (layers - l) * 0.045f) * 255f).toInt().coerceIn(0, 255)
            strokePaint.color = if (darkMode) {
                if (isHero) Color.argb(aInt, 243, 239, 226) else Color.argb(aInt, 198, 213, 176)
            } else {
                if (isHero) Color.argb(aInt, 48, 76, 38) else Color.argb(aInt, 92, 126, 72)
            }
            strokePaint.strokeWidth = (if (isHero) 1.35f else 0.85f) * s
            canvas.drawPath(curvePath, strokePaint)
        }

        // Inner engraved guide ellipse
        strokePaint.color = if (darkMode) Color.argb(42, 198, 213, 176) else Color.argb(44, 68, 100, 55)
        strokePaint.strokeWidth = 0.75f * s
        canvas.drawOval(cx - R * 0.44f, cy - R * 0.40f, cx + R * 0.44f, cy + R * 0.40f, strokePaint)

        // Two counter-orbiting luminous beads
        for (b in 0 until 2) {
            val a = simTime * (if (b == 0) 0.35f else -0.26f) + b * PI.toFloat()
            val r = if (b == 0) R * (0.86f + (0.14f + d * 0.09f) * cos(7f * a)) else R * 0.44f
            val bx = cx + cos(a) * r
            val by = cy + sin(a) * r * 0.90f
            drawUnitRadial(canvas, bx, by, (if (b == 0) 11f else 8f) * s, if (darkMode) beadDark else beadLight, 255)
            fillPaint.color = if (darkMode) {
                if (b == 0) Color.parseColor("#FFFDF4") else Color.parseColor("#C6D5B0")
            } else Color.parseColor("#2F4C26")
            canvas.drawCircle(bx, by, (if (b == 0) 2.6f else 2.0f) * s, fillPaint)
        }

        drawHorizonPulse(canvas, cx, cy, R * 0.96f, s)
        drawUnitRadial(canvas, cx, cy, (16f + br * 6f) * s, if (darkMode) centerDark else centerLight, lerp(165f, 255f, br).toInt())
        fillPaint.color = if (darkMode) Color.argb(180, 243, 239, 226) else Color.argb(170, 48, 76, 38)
        canvas.drawCircle(cx, cy, (2.6f + br * 0.7f) * s, fillPaint)
        canvas.restore()
    }

    /** A · Resonance — Centered 2:3 Lissajous phase ribbon (zero gold). */
    private fun drawResonance(canvas: Canvas, w: Float, h: Float, d: Float) {
        val isLand = w > h
        val s = min(w, h) / (if (isLand) 340f else 360f)
        val pad = Ui.dpf(context, 6f)
        val artLeft = if (isLand) (if (curLeftSafePx > 0f) curLeftSafePx else w * 0.44f) else 0f
        val artTop = if (curTopSafePx > 0f) curTopSafePx else h * (if (isLand) 0.14f else 0.40f)
        val artBottom = (h - curBottomInsetPx).coerceAtLeast(artTop + 100f)
        val artW = (w - artLeft - pad * 2f).coerceAtLeast(80f)
        val artH = (artBottom - artTop - pad * 2f).coerceAtLeast(80f)
        val cx = artLeft + pad + artW * 0.50f
        val cy = artTop + pad + artH * 0.50f
        val rx = min(min(artW * 0.41f, 148f * s), artH * 0.54f)
        val ry = min(artH * 0.38f, rx * (if (isLand) 0.68f else 0.78f))
        val br = 0.5f - 0.5f * cos(simTime * (PI.toFloat() * 2f / 8f))

        bgPaint.color = if (darkMode) Color.parseColor("#0B0D0A") else Color.parseColor("#E9EEE2")
        canvas.drawRect(0f, 0f, w, h, bgPaint)

        canvas.save()
        canvas.clipRect(artLeft, artTop, w, artBottom)
        drawUnitRadial(canvas, cx, cy, max(rx, ry) * 1.25f, if (darkMode) bgGlowDark else bgGlowLight, lerp(180f, 255f, d).toInt())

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
            curvePath.reset()
            for (i in 0..steps) {
                val t = (i / steps.toFloat()) * PI.toFloat() * 2f
                val x = cx + sin(2f * t + delta) * rx * sc
                val y = cy + sin(3f * t) * ry * sc
                if (i == 0) curvePath.moveTo(x, y) else curvePath.lineTo(x, y)
            }
            val aInt = ((if (isHero) lerp(0.32f, 0.52f, d) else 0.12f + (1f - l.toFloat() / layers.toFloat()) * 0.14f) * 255f).toInt().coerceIn(0, 255)
            strokePaint.color = if (darkMode) {
                if (isHero) Color.argb(aInt, 243, 239, 226) else Color.argb(aInt, 198, 213, 176)
            } else {
                if (isHero) Color.argb(aInt, 48, 76, 38) else Color.argb(aInt, 92, 126, 72)
            }
            strokePaint.strokeWidth = (if (isHero) 1.35f else 0.85f) * s
            canvas.drawPath(curvePath, strokePaint)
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
            drawUnitRadial(canvas, bx, by, (if (b == 0) 11f else 8f) * s, if (darkMode) beadDark else beadLight, 255)
            fillPaint.color = if (darkMode) (if (b == 0) Color.parseColor("#FFFDF4") else Color.parseColor("#C6D5B0")) else Color.parseColor("#2F4C26")
            canvas.drawCircle(bx, by, (if (b == 0) 2.5f else 2.0f) * s, fillPaint)
        }
        drawHorizonPulse(canvas, cx, cy, min(rx, ry) * 0.96f, s)
        drawUnitRadial(canvas, cx, cy, (18f + br * 6f) * s, if (darkMode) centerDark else centerLight, lerp(170f, 255f, br).toInt())
        fillPaint.color = if (darkMode) Color.argb(184, 243, 239, 226) else Color.argb(174, 48, 76, 38)
        canvas.drawCircle(cx, cy, (2.8f + br * 0.8f) * s, fillPaint)
        canvas.restore()
    }

    companion object {
        private const val SCENE_SPEED_MULT = 0.8f
        private const val GUILLOCHE_DENSITY = 4
    }
}
