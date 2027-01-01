package com.alsayed.gatekeeper

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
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
import kotlin.math.sin

enum class SessionSceneStyle(val key: String, val label: String) {
    MIST("mist", "Mist"),
    ORBITS("orbits", "Orbits"),
    CONTOUR("contour", "Contour");

    fun next(): SessionSceneStyle {
        val all = values()
        return all[(ordinal + 1) % all.size]
    }
}

object SessionScenePrefs {
    private const val PREF_NAME = "gatekeeper_ui_prefs"
    private const val KEY_STYLE = "session_scene_style"

    /**
     * المفاتيح القديمة بتتحوّل للستايل الجديد اللي حلّ مكانها:
     * botanical -> MIST و silk -> ORBITS. أي مفتاح قديم في الـprefs أو في قالب
     * محفوظ بيتحلّ هنا بدل ما يرجع للافتراضي.
     */
    fun fromKey(raw: String?): SessionSceneStyle = when (raw) {
        SessionSceneStyle.MIST.key, "botanical" -> SessionSceneStyle.MIST
        SessionSceneStyle.ORBITS.key, "silk" -> SessionSceneStyle.ORBITS
        SessionSceneStyle.CONTOUR.key -> SessionSceneStyle.CONTOUR
        else -> SessionSceneStyle.MIST
    }

    fun get(context: Context): SessionSceneStyle {
        val raw = context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .getString(KEY_STYLE, SessionSceneStyle.MIST.key)
        return fromKey(raw)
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
    private val colBgLight = Color.parseColor("#E9EEE2")
    private var darkMode = true
    private val colCream = Color.parseColor("#F3EFE2")

    private var style: SessionSceneStyle = SessionScenePrefs.get(context)
    private var targetProgress: Float = 0f
    private var displayProgress: Float = 0f
    private var hasInitialProgress: Boolean = false
    private var sessionDurationSec: Float = 25f * 60f
    private var bottomInsetPx: Float = 0f
    private var topSafePx: Float = 0f
    private var leftSafePx: Float = 0f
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
    private val trailPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }
    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }
    private val corePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }
    private val shellPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
    }

    private val orbGlowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        shader = RadialGradient(
            0f, 0f, 1f,
            intArrayOf(
                Color.argb(242, 243, 239, 226),
                Color.argb(97, 198, 213, 176),
                Color.argb(0, 198, 213, 176)
            ),
            floatArrayOf(0f, 0.38f, 1f),
            Shader.TileMode.CLAMP
        )
    }

    private val nucleusAuraPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        shader = RadialGradient(
            0f, 0f, 1f,
            intArrayOf(
                Color.argb(217, 243, 239, 226),
                Color.argb(140, 198, 213, 176),
                Color.argb(56, 143, 181, 106),
                Color.argb(0, 11, 13, 10)
            ),
            floatArrayOf(0f, 0.35f, 0.70f, 1f),
            Shader.TileMode.CLAMP
        )
    }

    private val nucleusCoronaPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        shader = RadialGradient(
            0f, 0f, 1f,
            intArrayOf(
                Color.argb(255, 255, 252, 242),
                Color.argb(140, 243, 239, 226),
                Color.argb(0, 198, 213, 176)
            ),
            floatArrayOf(0f, 0.45f, 1f),
            Shader.TileMode.CLAMP
        )
    }

    private val nibGlowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        shader = RadialGradient(
            0f, 0f, 1f,
            intArrayOf(
                Color.argb(245, 243, 239, 226),
                Color.argb(112, 198, 213, 176),
                Color.argb(0, 198, 213, 176)
            ),
            floatArrayOf(0f, 0.38f, 1f),
            Shader.TileMode.CLAMP
        )
    }

    private val peakAuraPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        shader = RadialGradient(
            0f, 0f, 1f,
            intArrayOf(
                Color.argb(220, 243, 239, 226),
                Color.argb(85, 198, 213, 176),
                Color.argb(0, 198, 213, 176)
            ),
            floatArrayOf(0f, 0.50f, 1f),
            Shader.TileMode.CLAMP
        )
    }

    private val path = Path()
    private val fillPath = Path()

    private var cachedW = 0f
    private var cachedH = 0f
    private var cachedGlowX = -1f
    private var cachedGlowY = -1f
    private var cachedGlowAlpha = -1f
    private var cachedGlowDark = true
    private var cachedMistW = 0f
    private var cachedMistH = 0f
    private var cachedMistDark = true
    private var cachedAccentDark = true
    private val mistShaders = arrayOfNulls<Shader>(12)

    private var ptX = 0f
    private var ptY = 0f

    private val orbitRatios = floatArrayOf(1.0f, 0.78f, 0.62f, 0.50f, 0.40f, 0.32f, 0.26f)

    companion object {
        private const val FLOOR_MIN = 0.35f
        private const val TWO_PI = (PI * 2.0).toFloat()
        private const val PI_F = PI.toFloat()
    }

    private fun needsContinuousAnimation(): Boolean = isRunning && !isPaused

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

                // حركة 60fps انسيابية للتقدّم (مخصوص عشان Contour والنواة تتحرك بنعومة من غير قفزات).
                if (hasInitialProgress && sessionDurationSec > 0f) {
                    val steadyStep = dt / sessionDurationSec
                    val candidate = (displayProgress + steadyStep).coerceIn(0f, 1f)
                    val diff = targetProgress - candidate
                    displayProgress = if (abs(diff) > 0.004f) {
                        (candidate + diff * (dt * 7f).coerceAtMost(1f)).coerceIn(0f, 1f)
                    } else {
                        candidate
                    }
                }
            }
            lastFrameMs = now
            invalidate()
            if (needsContinuousAnimation()) {
                frameScheduled = true
                postOnAnimation(this)
            }
        }
    }

    /** Switches between obsidian dark mode and warm paper light mode. */
    fun setDarkMode(dark: Boolean) {
        if (darkMode == dark) return
        darkMode = dark
        cachedGlowDark = !dark
        cachedMistDark = !dark
        cachedAccentDark = !dark
        mistShaders[0] = null
        ensureAccentShaders()
        invalidate()
    }

    private fun ensureAccentShaders() {
        if (cachedAccentDark == darkMode) return
        cachedAccentDark = darkMode
        if (darkMode) {
            orbGlowPaint.shader = RadialGradient(
                0f, 0f, 1f,
                intArrayOf(
                    Color.argb(242, 243, 239, 226),
                    Color.argb(97, 198, 213, 176),
                    Color.argb(0, 198, 213, 176)
                ),
                floatArrayOf(0f, 0.38f, 1f),
                Shader.TileMode.CLAMP
            )
            nucleusAuraPaint.shader = RadialGradient(
                0f, 0f, 1f,
                intArrayOf(
                    Color.argb(217, 243, 239, 226),
                    Color.argb(140, 198, 213, 176),
                    Color.argb(56, 143, 181, 106),
                    Color.argb(0, 11, 13, 10)
                ),
                floatArrayOf(0f, 0.35f, 0.70f, 1f),
                Shader.TileMode.CLAMP
            )
            nucleusCoronaPaint.shader = RadialGradient(
                0f, 0f, 1f,
                intArrayOf(
                    Color.argb(255, 255, 252, 242),
                    Color.argb(140, 243, 239, 226),
                    Color.argb(0, 198, 213, 176)
                ),
                floatArrayOf(0f, 0.45f, 1f),
                Shader.TileMode.CLAMP
            )
            nibGlowPaint.shader = RadialGradient(
                0f, 0f, 1f,
                intArrayOf(
                    Color.argb(245, 243, 239, 226),
                    Color.argb(112, 198, 213, 176),
                    Color.argb(0, 198, 213, 176)
                ),
                floatArrayOf(0f, 0.38f, 1f),
                Shader.TileMode.CLAMP
            )
            peakAuraPaint.shader = RadialGradient(
                0f, 0f, 1f,
                intArrayOf(
                    Color.argb(220, 243, 239, 226),
                    Color.argb(85, 198, 213, 176),
                    Color.argb(0, 198, 213, 176)
                ),
                floatArrayOf(0f, 0.50f, 1f),
                Shader.TileMode.CLAMP
            )
        } else {
            orbGlowPaint.shader = RadialGradient(
                0f, 0f, 1f,
                intArrayOf(
                    Color.argb(210, 56, 86, 44),
                    Color.argb(85, 100, 138, 78),
                    Color.argb(0, 100, 138, 78)
                ),
                floatArrayOf(0f, 0.40f, 1f),
                Shader.TileMode.CLAMP
            )
            nucleusAuraPaint.shader = RadialGradient(
                0f, 0f, 1f,
                intArrayOf(
                    Color.argb(165, 68, 100, 55),
                    Color.argb(95, 120, 154, 96),
                    Color.argb(38, 158, 184, 136),
                    Color.argb(0, 233, 238, 226)
                ),
                floatArrayOf(0f, 0.35f, 0.70f, 1f),
                Shader.TileMode.CLAMP
            )
            nucleusCoronaPaint.shader = RadialGradient(
                0f, 0f, 1f,
                intArrayOf(
                    Color.argb(215, 48, 76, 38),
                    Color.argb(105, 86, 122, 68),
                    Color.argb(0, 132, 165, 106)
                ),
                floatArrayOf(0f, 0.45f, 1f),
                Shader.TileMode.CLAMP
            )
            nibGlowPaint.shader = RadialGradient(
                0f, 0f, 1f,
                intArrayOf(
                    Color.argb(220, 48, 76, 38),
                    Color.argb(95, 96, 132, 74),
                    Color.argb(0, 96, 132, 74)
                ),
                floatArrayOf(0f, 0.40f, 1f),
                Shader.TileMode.CLAMP
            )
            peakAuraPaint.shader = RadialGradient(
                0f, 0f, 1f,
                intArrayOf(
                    Color.argb(185, 68, 100, 55),
                    Color.argb(72, 120, 154, 96),
                    Color.argb(0, 233, 238, 226)
                ),
                floatArrayOf(0f, 0.50f, 1f),
                Shader.TileMode.CLAMP
            )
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

    fun setSessionDurationMs(durationMs: Long) {
        sessionDurationSec = (durationMs.coerceAtLeast(1000L) / 1000f)
    }

    fun setProgress(value: Float) {
        val clamped = value.coerceIn(0f, 1f)
        targetProgress = clamped
        if (!hasInitialProgress) {
            displayProgress = clamped
            hasInitialProgress = true
            invalidate()
        } else if (isPaused || !isRunning) {
            displayProgress = clamped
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

    fun setBottomInset(px: Float) {
        val v = if (px < 0f) 0f else px
        if (v != bottomInsetPx) {
            bottomInsetPx = v
            invalidate()
        }
    }

    /** يحدّد منطقة الأمان للعداد عشان الأنيميشن يتحرك في منطقته المنفصلة من غير تداخل. */
    fun setSafeZone(topPx: Float, leftPx: Float, bottomPx: Float) {
        val t = if (topPx < 0f) 0f else topPx
        val l = if (leftPx < 0f) 0f else leftPx
        val b = if (bottomPx < 0f) 0f else bottomPx
        if (t != topSafePx || l != leftSafePx || b != bottomInsetPx) {
            topSafePx = t
            leftSafePx = l
            bottomInsetPx = b
            cachedMistW = 0f
            cachedGlowY = -1f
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

    private fun lerp(a: Float, b: Float, t: Float): Float = a + (b - a) * t

    private fun clamp01(t: Float): Float = t.coerceIn(0f, 1f)

    private fun growthWithFloor(p: Float): Float = FLOOR_MIN + (1f - FLOOR_MIN) * clamp01(p)

    private fun smooth(t: Float): Float {
        val c = clamp01(t)
        return c * c * (3f - 2f * c)
    }

    fun sceneBase(w: Float, h: Float): Float {
        if (w <= h) return min(w, h)
        return min(max(w, h) * 0.60f, min(w, h) * 1.35f)
    }

    private fun drawBaseBg(canvas: Canvas, w: Float, h: Float, glowXFrac: Float, glowYFrac: Float, glowAlpha: Float) {
        bgPaint.color = if (darkMode) colBg else colBgLight
        canvas.drawRect(0f, 0f, w, h, bgPaint)

        if (w != cachedW || h != cachedH ||
            darkMode != cachedGlowDark ||
            abs(glowXFrac - cachedGlowX) > 0.005f ||
            abs(glowYFrac - cachedGlowY) > 0.005f ||
            abs(glowAlpha - cachedGlowAlpha) > 0.006f
        ) {
            cachedW = w
            cachedH = h
            cachedGlowDark = darkMode
            cachedGlowX = glowXFrac
            cachedGlowY = glowYFrac
            cachedGlowAlpha = glowAlpha
            val a1 = (glowAlpha * 255f).toInt().coerceIn(0, 255)
            val a2 = (glowAlpha * 0.9f * 255f).toInt().coerceIn(0, 255)
            val r = max(w, h) * 0.65f
            glowPaint.shader = if (darkMode) {
                RadialGradient(
                    w * glowXFrac, h * glowYFrac, r.coerceAtLeast(1f),
                    intArrayOf(
                        Color.argb(a1, 198, 213, 176),
                        Color.argb(a2, 38, 52, 39),
                        Color.argb(0, 11, 13, 10)
                    ),
                    floatArrayOf(0f, 0.55f, 1f),
                    Shader.TileMode.CLAMP
                )
            } else {
                RadialGradient(
                    w * glowXFrac, h * glowYFrac, r.coerceAtLeast(1f),
                    intArrayOf(
                        Color.argb((a1 * 1.4f).toInt().coerceIn(0, 180), 178, 202, 160),
                        Color.argb((a2 * 1.0f).toInt().coerceIn(0, 95), 210, 224, 198),
                        Color.argb(0, 233, 238, 226)
                    ),
                    floatArrayOf(0f, 0.55f, 1f),
                    Shader.TileMode.CLAMP
                )
            }
        }
        canvas.drawRect(0f, 0f, w, h, glowPaint)
    }

    private fun ensureMistShaders(w: Float, h: Float) {
        if (w == cachedMistW && h == cachedMistH && darkMode == cachedMistDark && mistShaders[0] != null) return
        cachedMistW = w
        cachedMistH = h
        cachedMistDark = darkMode
        val isLand = w > h
        val scale = sceneBase(w, h) / 386f
        val artTop = if (topSafePx > 0f) topSafePx else h * (if (isLand) 0.14f else 0.42f)
        val artBottom = (h - bottomInsetPx).coerceAtLeast(artTop + 100f)
        val artH = (artBottom - artTop).coerceAtLeast(100f)
        for (i in 0 until 12) {
            val f = i / 11f
            val yStart = if (isLand) lerp(artTop + artH * 0.46f, h * 1.04f, f) else lerp(artTop + artH * 0.30f, h * 1.02f, f)
            val yEnd = if (isLand) lerp(artTop + artH * 0.12f, h * 0.90f, f) else lerp(artTop + artH * 0.16f, h * 0.90f, f)
            val amp = min(
                lerp(14f, 30f, sin(f * PI_F)) * (if (isLand) 0.72f else 1.0f) * scale,
                artH * 0.10f
            )
            val topY = min(yStart, yEnd) - amp
            mistShaders[i] = if (darkMode) {
                LinearGradient(
                    0f, topY, 0f, h,
                    intArrayOf(
                        Color.argb(14, 198, 213, 176),
                        Color.argb(7, 143, 181, 106),
                        Color.argb(0, 11, 13, 10)
                    ),
                    floatArrayOf(0f, 0.55f, 1f),
                    Shader.TileMode.CLAMP
                )
            } else {
                LinearGradient(
                    0f, topY, 0f, h,
                    intArrayOf(
                        Color.argb(22, 68, 100, 55),
                        Color.argb(10, 108, 142, 86),
                        Color.argb(0, 233, 238, 226)
                    ),
                    floatArrayOf(0f, 0.55f, 1f),
                    Shader.TileMode.CLAMP
                )
            }
        }
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return

        val pSmooth = smooth(displayProgress)
        when (style) {
            SessionSceneStyle.MIST -> renderMist(canvas, w, h, pSmooth)
            SessionSceneStyle.ORBITS -> renderOrbits(canvas, w, h, pSmooth)
            SessionSceneStyle.CONTOUR -> renderContour(canvas, w, h, pSmooth)
        }
    }

    /* ==================== 1. MIST ==================== */

    private fun renderMist(canvas: Canvas, w: Float, h: Float, ps: Float) {
        val isLand = w > h
        val artLeft = if (isLand) (if (leftSafePx > 0f) leftSafePx else w * 0.44f) else 0f
        val artTop = if (topSafePx > 0f) topSafePx else h * (if (isLand) 0.14f else 0.42f)
        val artBottom = (h - bottomInsetPx).coerceAtLeast(artTop + 100f)
        val artW = (w - artLeft).coerceAtLeast(100f)
        val artH = (artBottom - artTop).coerceAtLeast(100f)
        drawBaseBg(canvas, w, h, (artLeft + artW * 0.5f) / w, (artTop + artH * 0.55f) / h, lerp(0.08f, 0.17f, ps))
        ensureMistShaders(w, h)

        val scale = sceneBase(w, h) / 386f
        val bands = 12
        val steps = 64

        canvas.save()
        canvas.clipRect(artLeft, artTop, w, h)
        for (i in 0 until bands) {
            val f = i / (bands - 1f)
            val yStart = if (isLand) lerp(artTop + artH * 0.46f, h * 1.04f, f) else lerp(artTop + artH * 0.30f, h * 1.02f, f)
            val yEnd = if (isLand) lerp(artTop + artH * 0.12f, h * 0.90f, f) else lerp(artTop + artH * 0.16f, h * 0.90f, f)
            val amp = min(
                lerp(14f, 30f, sin(f * PI_F)) * (if (isLand) 0.72f else 1.0f) * scale,
                artH * 0.10f
            )
            val hero = i == 0 || i == 4 || i == 8

            path.reset()
            fillPath.reset()
            for (st in 0..steps) {
                val u = st.toFloat() / steps
                val x = artLeft + u * artW
                val y = lerp(yStart, yEnd, u) +
                    sin(u * PI_F * 1.8f - simTime * (0.28f + f * 0.16f) + i * 0.65f) * amp +
                    cos(u * PI_F * 0.9f + simTime * 0.18f + i) * (amp * 0.25f)
                if (st == 0) {
                    path.moveTo(x, y)
                    fillPath.moveTo(x, y)
                } else {
                    path.lineTo(x, y)
                    fillPath.lineTo(x, y)
                }
            }
            fillPath.lineTo(w, h)
            fillPath.lineTo(artLeft, h)
            fillPath.close()

            fillPaint.shader = mistShaders[i]
            fillPaint.alpha = (lerp(115f, 255f, ps)).toInt().coerceIn(0, 255)
            canvas.drawPath(fillPath, fillPaint)
            fillPaint.shader = null
            fillPaint.alpha = 255

            strokePaint.color = if (darkMode) {
                if (hero) Color.argb((lerp(0.26f, 0.48f, ps) * 255f).toInt(), 243, 239, 226)
                else Color.argb((lerp(0.12f, 0.28f, ps) * 255f).toInt(), 198, 213, 176)
            } else {
                if (hero) Color.argb((lerp(0.26f, 0.44f, ps) * 255f).toInt(), 56, 86, 44)
                else Color.argb((lerp(0.14f, 0.26f, ps) * 255f).toInt(), 92, 126, 72)
            }
            strokePaint.strokeWidth = (if (hero) 1.35f else 0.9f) * scale
            canvas.drawPath(path, strokePaint)
        }
        val featherBg = if (darkMode) colBg else colBgLight
        if (isLand && artLeft > 0f) {
            val fadeW = min(44f * scale, artW * 0.18f).coerceAtLeast(1f)
            fillPaint.shader = LinearGradient(
                artLeft, 0f, artLeft + fadeW, 0f,
                featherBg, Color.argb(0, Color.red(featherBg), Color.green(featherBg), Color.blue(featherBg)),
                Shader.TileMode.CLAMP
            )
            canvas.drawRect(artLeft, artTop, artLeft + fadeW, h, fillPaint)
            fillPaint.shader = null
        } else if (!isLand && artTop > 0f) {
            val fadeH = min(32f * scale, artH * 0.18f).coerceAtLeast(1f)
            fillPaint.shader = LinearGradient(
                0f, artTop, 0f, artTop + fadeH,
                featherBg, Color.argb(0, Color.red(featherBg), Color.green(featherBg), Color.blue(featherBg)),
                Shader.TileMode.CLAMP
            )
            canvas.drawRect(0f, artTop, w, artTop + fadeH, fillPaint)
            fillPaint.shader = null
        }
        canvas.restore()
    }

    /* ==================== 2. ORBITS (Solid full rings + glowing nucleus) ==================== */

    private fun renderOrbits(canvas: Canvas, w: Float, h: Float, ps: Float) {
        val isLand = w > h
        val base = sceneBase(w, h)
        val s = base / 386f
        val safeInset = if (bottomInsetPx > 0f) bottomInsetPx else h * (if (isLand) 0.23f else 0.13f)
        val artLeft = if (isLand) (if (leftSafePx > 0f) leftSafePx else w * 0.44f) else 0f
        val artTop = if (topSafePx > 0f) topSafePx else h * (if (isLand) 0.14f else 0.40f)
        val sceneBottom = (h - safeInset).coerceAtLeast(artTop + 100f)
        val artW = (w - artLeft).coerceAtLeast(100f)
        val artH = (sceneBottom - artTop).coerceAtLeast(100f)

        val cx = artLeft + artW * 0.50f
        val cy = artTop + artH * 0.50f
        val maxRx = if (isLand) min(min(166f * s, artW * 0.44f), artH * 0.56f)
        else min(min(w * 0.428f, 154f * s), artH * 0.56f)

        drawBaseBg(canvas, w, h, cx / w, cy / h, lerp(0.08f, 0.24f, ps))

        val rings = orbitRatios.size
        val maxBaseTilt = if (isLand) 0.38f else 0.68f

        for (i in 0 until rings) {
            val f = i / (rings - 1f)
            val dir = if (i % 2 == 0) 1f else -1f
            val rx = lerp(maxRx * 0.30f, maxRx, f)
            val ry = rx * lerp(0.32f, 0.40f, sin(f * PI_F * 0.8f + 0.3f))

            val baseTilt = ((i - (rings - 1) * 0.5f) / ((rings - 1) * 0.5f)) * maxBaseTilt
            val tiltRad = baseTilt + dir * sin(simTime * 0.16f + i * 0.6f) * 0.08f
            val tiltDeg = tiltRad * 180f / PI_F
            val isHero = i == rings - 1 || i == 3

            canvas.save()
            canvas.translate(cx, cy)
            canvas.rotate(tiltDeg)

            ensureAccentShaders()
            strokePaint.color = if (darkMode) {
                if (isHero) Color.argb((lerp(0.24f, 0.48f, ps) * 255f).toInt().coerceIn(0, 255), 243, 239, 226)
                else Color.argb((lerp(0.14f, 0.30f, ps) * 255f).toInt().coerceIn(0, 255), 198, 213, 176)
            } else {
                if (isHero) Color.argb((lerp(0.26f, 0.46f, ps) * 255f).toInt().coerceIn(0, 255), 52, 82, 42)
                else Color.argb((lerp(0.15f, 0.28f, ps) * 255f).toInt().coerceIn(0, 255), 96, 130, 76)
            }
            strokePaint.strokeWidth = (if (isHero) 1.25f else 0.9f) * s
            canvas.drawOval(-rx, -ry, rx, ry, strokePaint)

            val omega = dir * orbitRatios[i] * 0.48f
            val headAng = simTime * omega + i * 1.15f
            val tailSpan = 0.44f
            val trailSegs = 12

            for (seg in 0 until trailSegs) {
                val u0 = seg / trailSegs.toFloat()
                val u1 = (seg + 1) / trailSegs.toFloat()
                val a0 = headAng - dir * tailSpan * (1f - u0)
                val a1 = headAng - dir * tailSpan * (1f - u1)
                val tailAlpha = (u1 * u1 * (if (isHero) 0.76f else 0.50f) * 255f).toInt().coerceIn(0, 255)
                trailPaint.color = if (darkMode) {
                    if (isHero) Color.argb(tailAlpha, 243, 239, 226)
                    else Color.argb(tailAlpha, 198, 213, 176)
                } else {
                    if (isHero) Color.argb(tailAlpha, 48, 76, 38)
                    else Color.argb(tailAlpha, 92, 126, 72)
                }
                trailPaint.strokeWidth = lerp(0.7f, if (isHero) 2.1f else 1.6f, u1) * s
                canvas.drawLine(
                    cos(a0) * rx, sin(a0) * ry,
                    cos(a1) * rx, sin(a1) * ry,
                    trailPaint
                )
            }

            val bx = cos(headAng) * rx
            val by = sin(headAng) * ry
            val glowR = (if (isHero) 12f else 9.5f) * s
            orbGlowPaint.alpha = 240
            canvas.save()
            canvas.translate(bx, by)
            canvas.scale(glowR, glowR)
            canvas.drawCircle(0f, 0f, 1f, orbGlowPaint)
            canvas.restore()

            corePaint.color = if (darkMode) {
                if (isHero) colCream else Color.parseColor("#C6D5B0")
            } else {
                if (isHero) Color.parseColor("#2F4C26") else Color.parseColor("#5C804A")
            }
            canvas.drawCircle(bx, by, (if (isHero) 2.3f else 1.8f) * s, corePaint)

            canvas.restore()
        }

        val breath = 0.5f + 0.5f * sin(simTime * 1.35f)
        val outerGlowR = min((lerp(30f, 96f, ps) + breath * lerp(2f, 6f, ps)) * s, artH * 0.44f)
        val midGlowR = min((lerp(14f, 42f, ps) + breath * 2.5f) * s, artH * 0.30f)
        val coreRadius = lerp(3.8f, 8.5f, ps) * s
        val shellR = lerp(11f, 20f, ps) * s

        nucleusAuraPaint.alpha = (lerp(0.16f, 0.62f, ps) * 255f).toInt().coerceIn(0, 255)
        canvas.save()
        canvas.translate(cx, cy)
        canvas.scale(outerGlowR, outerGlowR)
        canvas.drawCircle(0f, 0f, 1f, nucleusAuraPaint)
        canvas.restore()

        nucleusCoronaPaint.alpha = (lerp(0.28f, 0.92f, ps) * 255f).toInt().coerceIn(0, 255)
        canvas.save()
        canvas.translate(cx, cy)
        canvas.scale(midGlowR, midGlowR)
        canvas.drawCircle(0f, 0f, 1f, nucleusCoronaPaint)
        canvas.restore()

        shellPaint.color = if (darkMode) {
            Color.argb((lerp(0.18f, 0.62f, ps) * 255f).toInt().coerceIn(0, 255), 243, 239, 226)
        } else {
            Color.argb((lerp(0.22f, 0.58f, ps) * 255f).toInt().coerceIn(0, 255), 56, 86, 44)
        }
        shellPaint.strokeWidth = lerp(0.8f, 1.35f, ps) * s
        canvas.drawCircle(cx, cy, shellR, shellPaint)

        corePaint.color = if (darkMode) {
            Color.argb((lerp(0.68f, 1.0f, ps) * 255f).toInt().coerceIn(0, 255), 255, 252, 244)
        } else {
            Color.argb((lerp(0.75f, 1.0f, ps) * 255f).toInt().coerceIn(0, 255), 48, 76, 38)
        }
        canvas.drawCircle(cx, cy, coreRadius, corePaint)
    }

    /* ==================== 3. CONTOUR (Asymmetric Ridge + Index Contours + 60fps smooth) ==================== */

    private fun computeContourPoint(
        cx: Float, cy: Float, maxR: Float, rxFactor: Float, ryFactor: Float,
        s: Float, ps: Float, isLand: Boolean, artH: Float, breath: Float, f: Float, a: Float
    ) {
        val rb = lerp(maxR, maxR * 0.08f, f.pow(0.92f))
        val org = 1.0f +
            sin(a * 2.0f + 0.55f + f * 0.8f) * 0.15f * (1f - f * 0.35f) +
            sin(a * 3.0f - 0.90f + f * 2.1f) * 0.11f * (1f - f * 0.40f) +
            cos(a * 5.0f + 0.30f - f * 1.6f) * 0.05f * (1f - f * 0.55f)

        val ridgeX = sin(f * 1.9f) * 14f * s * (if (isLand) 1.15f else 1.0f)
        val ridgeY = -f * min((if (isLand) 20f else 28f) * s, artH * 0.10f) * (0.45f + 0.55f * ps) + breath * f

        ptX = cx + ridgeX + cos(a) * rb * org * rxFactor
        ptY = cy + ridgeY + sin(a) * rb * org * ryFactor
    }

    private fun renderContour(canvas: Canvas, w: Float, h: Float, ps: Float) {
        val g = growthWithFloor(displayProgress)
        val isLand = w > h
        val base = sceneBase(w, h)
        val s = base / 386f
        val safeInset = if (bottomInsetPx > 0f) bottomInsetPx else h * (if (isLand) 0.23f else 0.13f)
        val artLeft = if (isLand) (if (leftSafePx > 0f) leftSafePx else w * 0.44f) else 0f
        val artTop = if (topSafePx > 0f) topSafePx else h * (if (isLand) 0.14f else 0.40f)
        val sceneBottom = (h - safeInset).coerceAtLeast(artTop + 100f)
        val artW = (w - artLeft).coerceAtLeast(100f)
        val artH = (sceneBottom - artTop).coerceAtLeast(100f)

        val cx = artLeft + artW * 0.50f
        val maxR = if (isLand) min(min(base * 0.317f, artW * 0.34f), artH * 0.50f)
        else min(min(w * 0.405f, 146f * s), artH * 0.44f)
        val rxFactor = if (isLand) 1.22f else 1.00f
        val ryFactor = if (isLand) 0.61f else 0.68f
        val cy = artTop + artH * 0.55f

        drawBaseBg(canvas, w, h, cx / w, cy / h, lerp(0.06f, 0.17f, ps))

        val rings = 12
        val stepsPerRing = 128
        val tot = g * rings
        val breath = sin(simTime * 0.45f) * 1.6f * s

        for (i in 0 until rings) {
            val f = i / (rings - 1f)
            val rp = clamp01(tot - i)
            val isIndex = i % 3 == 0
            val sa = -PI_F * 0.65f + i * 0.42f

            path.reset()
            for (k in 0..stepsPerRing) {
                val a = sa + (k / stepsPerRing.toFloat()) * TWO_PI
                computeContourPoint(cx, cy, maxR, rxFactor, ryFactor, s, ps, isLand, artH, breath, f, a)
                if (k == 0) path.moveTo(ptX, ptY) else path.lineTo(ptX, ptY)
            }
            ensureAccentShaders()
            val guideAlpha = ((if (isIndex) 46f else 24f) * lerp(1.0f, 0.55f, ps)).toInt().coerceIn(0, 255)
            strokePaint.color = if (darkMode) {
                Color.argb(guideAlpha, 198, 213, 176)
            } else {
                Color.argb((guideAlpha * 1.15f).toInt().coerceIn(0, 255), 88, 122, 68)
            }
            strokePaint.strokeWidth = (if (isIndex) 1.02f else 0.70f) * s
            canvas.drawPath(path, strokePaint)

            if (rp > 0.004f) {
                val mk = max(1, (rp * stepsPerRing).toInt())
                path.reset()
                for (k in 0..mk) {
                    val a = sa + (k / stepsPerRing.toFloat()) * TWO_PI
                    computeContourPoint(cx, cy, maxR, rxFactor, ryFactor, s, ps, isLand, artH, breath, f, a)
                    if (k == 0) path.moveTo(ptX, ptY) else path.lineTo(ptX, ptY)
                }
                val ea = sa + rp * TWO_PI
                computeContourPoint(cx, cy, maxR, rxFactor, ryFactor, s, ps, isLand, artH, breath, f, ea)
                val nx = ptX
                val ny = ptY
                path.lineTo(nx, ny)

                val act = rp < 0.999f
                if (!act) {
                    fillPaint.shader = null
                    fillPaint.color = if (darkMode) {
                        Color.argb(((0.016f + f * 0.018f) * 255f).toInt().coerceIn(0, 255), 198, 213, 176)
                    } else {
                        Color.argb(((0.022f + f * 0.024f) * 255f).toInt().coerceIn(0, 255), 68, 100, 55)
                    }
                    canvas.drawPath(path, fillPaint)
                }

                when {
                    act -> {
                        strokePaint.color = if (darkMode) Color.argb(230, 243, 239, 226) else Color.argb(230, 48, 76, 38)
                        strokePaint.strokeWidth = 1.65f * s
                    }
                    isIndex -> {
                        strokePaint.color = if (darkMode) {
                            Color.argb(((0.24f + f * 0.34f) * 255f).toInt().coerceIn(0, 255), 243, 239, 226)
                        } else {
                            Color.argb(((0.28f + f * 0.34f) * 255f).toInt().coerceIn(0, 255), 48, 76, 38)
                        }
                        strokePaint.strokeWidth = 1.25f * s
                    }
                    else -> {
                        strokePaint.color = if (darkMode) {
                            Color.argb(((0.20f + f * 0.28f) * 255f).toInt().coerceIn(0, 255), 198, 213, 176)
                        } else {
                            Color.argb(((0.22f + f * 0.26f) * 255f).toInt().coerceIn(0, 255), 88, 122, 68)
                        }
                        strokePaint.strokeWidth = 0.88f * s
                    }
                }
                canvas.drawPath(path, strokePaint)

                if (act) {
                    val nr = 13f * s
                    nibGlowPaint.alpha = 245
                    canvas.save()
                    canvas.translate(nx, ny)
                    canvas.scale(nr, nr)
                    canvas.drawCircle(0f, 0f, 1f, nibGlowPaint)
                    canvas.restore()

                    corePaint.color = if (darkMode) colCream else Color.parseColor("#2F4C26")
                    canvas.drawCircle(nx, ny, 2.2f * s, corePaint)
                }
            }
        }

        if (ps > 0.88f) {
            val peakG = clamp01((ps - 0.88f) / 0.12f)
            computeContourPoint(cx, cy, maxR, rxFactor, ryFactor, s, ps, isLand, artH, breath, 1.0f, 0f)
            val pr = (22f * peakG * s).coerceAtLeast(1f)
            peakAuraPaint.alpha = (225f * peakG).toInt().coerceIn(0, 255)
            canvas.save()
            canvas.translate(ptX, ptY)
            canvas.scale(pr, pr)
            canvas.drawCircle(0f, 0f, 1f, peakAuraPaint)
            canvas.restore()
        }
    }
}
