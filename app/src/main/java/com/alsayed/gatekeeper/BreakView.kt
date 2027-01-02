package com.alsayed.gatekeeper

import android.animation.ValueAnimator
import android.app.Activity
import android.content.Context
import android.content.res.Configuration
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.Shader
import android.os.SystemClock
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.View.OnLayoutChangeListener
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.random.Random

internal class BreakCalmCanvasView(
    context: Context,
    private val showBreathRings: Boolean = true
) : View(context) {

    private var finished = false
    private var simTime = 0f
    private var lastFrameMs = 0L
    private var finishWaveScale = 1f
    private var finishTargetScale = 1f
    private var completeRippleAt = -1f
    private var frameScheduled = false
    private var isWindowVisible = true
    private var bottomInsetPx = 0f

    private var darkMode = true
    private val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#131C16")
    }
    private val bgGlowPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val haloPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val ringPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }

    private val path = Path()
    private val fillPath = Path()

    private var cachedBgW = -1f
    private var cachedBgH = -1f
    private var cachedBgFinished = false
    private var cachedBgDark = true
    private var cachedHaloDark = !darkMode
    private var cachedWaveW = -1f
    private var cachedWaveH = -1f
    private var cachedWaveInset = -1f
    private var cachedWaveDark = true
    private val waveShaders = arrayOfNulls<Shader>(6)

    private val frameRunnable = object : Runnable {
        override fun run() {
            frameScheduled = false
            if (!isAttachedToWindow || !isWindowVisible) return
            val now = SystemClock.uptimeMillis()
            if (lastFrameMs > 0L) {
                val dt = ((now - lastFrameMs) / 1000f).coerceIn(0f, 0.05f)
                simTime += dt
                if (finishWaveScale != finishTargetScale) {
                    finishWaveScale += (finishTargetScale - finishWaveScale) * (dt * 3.0f).coerceAtMost(1f)
                    if (kotlin.math.abs(finishWaveScale - finishTargetScale) < 0.01f) finishWaveScale = finishTargetScale
                }
            }
            lastFrameMs = now
            invalidate()
            scheduleNextFrame()
        }
    }

    private fun scheduleNextFrame() {
        if (frameScheduled || !isAttachedToWindow || !isWindowVisible) return
        val rippleActive = completeRippleAt >= 0f && (simTime - completeRippleAt) < 1.55f
        if (finished && finishWaveScale == finishTargetScale && !rippleActive) return
        frameScheduled = true
        if (lastFrameMs == 0L) lastFrameMs = SystemClock.uptimeMillis()
        postOnAnimation(frameRunnable)
    }

    private fun stopFrameLoop() {
        frameScheduled = false
        removeCallbacks(frameRunnable)
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        lastFrameMs = SystemClock.uptimeMillis()
        scheduleNextFrame()
    }

    override fun onWindowVisibilityChanged(visibility: Int) {
        super.onWindowVisibilityChanged(visibility)
        isWindowVisible = visibility == VISIBLE
        if (isWindowVisible) {
            lastFrameMs = SystemClock.uptimeMillis()
            scheduleNextFrame()
        } else {
            stopFrameLoop()
        }
    }

    override fun onDetachedFromWindow() {
        stopFrameLoop()
        super.onDetachedFromWindow()
    }

    fun setBottomInset(px: Float) {
        val v = if (px < 0f) 0f else px
        if (v != bottomInsetPx) {
            bottomInsetPx = v
            invalidate()
        }
    }

    fun setDarkMode(dark: Boolean) {
        if (darkMode == dark) return
        darkMode = dark
        bgPaint.color = if (dark) Color.parseColor("#131C16") else Color.parseColor("#E9EEE2")
        cachedBgW = -1f
        cachedWaveW = -1f
        waveShaders[0] = null
        invalidate()
    }

    fun setFinished(done: Boolean) {
        if (finished != done) {
            finished = done
            finishTargetScale = if (done) 0.16f else 1f
            cachedBgW = -1f
            invalidate()
            scheduleNextFrame()
        }
    }

    fun triggerCompleteRipple() {
        completeRippleAt = simTime
        scheduleNextFrame()
    }

    private fun lerp(a: Float, b: Float, t: Float): Float = a + (b - a) * t

    private fun ensureHaloShader() {
        if (cachedHaloDark == darkMode && haloPaint.shader != null) return
        cachedHaloDark = darkMode
        haloPaint.shader = if (darkMode) {
            RadialGradient(
                0f, 0f, 1f,
                intArrayOf(
                    Color.argb(255, 198, 213, 176),
                    Color.argb(115, 143, 181, 106),
                    Color.argb(0, 19, 28, 22)
                ),
                floatArrayOf(0f, 0.50f, 1f),
                Shader.TileMode.CLAMP
            )
        } else {
            RadialGradient(
                0f, 0f, 1f,
                intArrayOf(
                    Color.argb(52, 105, 142, 82),
                    Color.argb(18, 132, 165, 106),
                    Color.argb(0, 233, 238, 226)
                ),
                floatArrayOf(0f, 0.52f, 1f),
                Shader.TileMode.CLAMP
            )
        }
    }

    private fun ensureBgGlow(w: Float, h: Float) {
        if (w == cachedBgW && h == cachedBgH && finished == cachedBgFinished && darkMode == cachedBgDark) return
        cachedBgW = w
        cachedBgH = h
        cachedBgFinished = finished
        cachedBgDark = darkMode
        val isLand = w > h
        val gx = w * (if (isLand) 0.66f else 0.50f)
        val gy = h * (if (isLand) 0.44f else 0.42f)
        val gr = max(w, h) * 0.70f
        bgGlowPaint.shader = if (darkMode) {
            RadialGradient(
                gx, gy, gr.coerceAtLeast(1f),
                intArrayOf(
                    if (finished) Color.argb(122, 54, 78, 56) else Color.argb(158, 34, 50, 38),
                    Color.argb(64, 22, 34, 25),
                    Color.argb(0, 19, 28, 22)
                ),
                floatArrayOf(0f, 0.58f, 1f),
                Shader.TileMode.CLAMP
            )
        } else {
            RadialGradient(
                gx, gy, gr.coerceAtLeast(1f),
                intArrayOf(
                    if (finished) Color.argb(54, 206, 221, 193) else Color.argb(58, 214, 227, 202),
                    Color.argb(22, 224, 233, 215),
                    Color.argb(0, 233, 238, 226)
                ),
                floatArrayOf(0f, 0.58f, 1f),
                Shader.TileMode.CLAMP
            )
        }
    }

    private fun ensureWaveShaders(w: Float, h: Float, usableH: Float) {
        if (w == cachedWaveW && h == cachedWaveH && usableH == cachedWaveInset && darkMode == cachedWaveDark && waveShaders[0] != null) return
        cachedWaveW = w
        cachedWaveH = h
        cachedWaveInset = usableH
        cachedWaveDark = darkMode
        val isLand = w > h
        val s = min(w, h) / 360f
        val c0r = if (darkMode) 198 else 96
        val c0g = if (darkMode) 213 else 132
        val c0b = if (darkMode) 176 else 74
        val c1r = if (darkMode) 143 else 132
        val c1g = if (darkMode) 181 else 166
        val c1b = if (darkMode) 106 else 108
        val bgR = if (darkMode) 19 else 233
        val bgG = if (darkMode) 28 else 238
        val bgB = if (darkMode) 22 else 226

        if (isLand) {
            val fadeBot = usableH
            for (i in 0 until 6) {
                val f = i / 5f
                val yLeft = lerp(usableH * 0.61f, usableH * 0.69f, f)
                val yRight = lerp(usableH * 0.34f, usableH * 0.60f, f)
                val amp = lerp(12f, 22f, sin(f * PI.toFloat())) * s
                val topY = min(yLeft, yRight) - amp
                val a0 = (((if (darkMode) 0.036f else 0.065f) - f * 0.005f) * 255f).toInt().coerceIn(0, 255)
                waveShaders[i] = LinearGradient(
                    0f, topY, 0f, fadeBot,
                    intArrayOf(
                        Color.argb(a0, c0r, c0g, c0b),
                        Color.argb(8, c1r, c1g, c1b),
                        Color.argb(0, bgR, bgG, bgB)
                    ),
                    floatArrayOf(0f, 0.65f, 1f),
                    Shader.TileMode.CLAMP
                )
            }
        } else {
            val fadeBot = usableH
            for (i in 0 until 5) {
                val f = i / 4f
                val yc = usableH * lerp(0.69f, 0.82f, f)
                val amp = lerp(16f, 24f, sin(f * PI.toFloat())) * s
                val a0 = (((if (darkMode) 0.032f else 0.06f) - f * 0.005f) * 255f).toInt().coerceIn(0, 255)
                waveShaders[i] = LinearGradient(
                    0f, yc - amp, 0f, fadeBot,
                    intArrayOf(
                        Color.argb(a0, c0r, c0g, c0b),
                        Color.argb(8, c1r, c1g, c1b),
                        Color.argb(0, bgR, bgG, bgB)
                    ),
                    floatArrayOf(0f, 0.65f, 1f),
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

        val isLand = w > h
        val s = min(w, h) / 360f
        val piF = PI.toFloat()
        val usableH = (h - bottomInsetPx).coerceAtLeast(h * 0.55f)

        canvas.drawRect(0f, 0f, w, h, bgPaint)
        ensureBgGlow(w, h)
        canvas.drawRect(0f, 0f, w, h, bgGlowPaint)

        val breath = 0.5f - 0.5f * cos((simTime / 8.0f) * piF * 2f)
        val bx = w * (if (isLand) 0.66f else 0.50f)
        val by = usableH * (if (isLand) 0.44f else 0.43f)
        val haloR = (if (isLand) lerp(110f, 150f, breath) else lerp(108f, 152f, breath)) * s
        val haloA = if (finished) 0.14f else lerp(0.06f, 0.14f, breath)

        ensureHaloShader()
        haloPaint.alpha = (haloA * 255f).toInt().coerceIn(0, 255)
        canvas.save()
        canvas.translate(bx, by)
        canvas.scale(haloR, haloR)
        canvas.drawCircle(0f, 0f, 1f, haloPaint)
        canvas.restore()

        ensureWaveShaders(w, h, usableH)

        if (!isLand) {
            if (showBreathRings) {
                val ringCount = 3
                for (i in 0 until ringCount) {
                    val f = i / (ringCount - 1f)
                    val r = (lerp(74f, 148f, f) + breath * lerp(10f, 18f, f)) * s
                    val alpha = (if (finished) 0.08f else lerp(0.07f, 0.15f, breath)) * (1f - f * 0.35f)
                    ringPaint.color = if (darkMode) {
                        if (i == 0) Color.argb((alpha * 1.15f * 255f).toInt().coerceIn(0, 255), 243, 239, 226)
                        else Color.argb((alpha * 255f).toInt().coerceIn(0, 255), 198, 213, 176)
                    } else {
                        if (i == 0) Color.argb((alpha * 1.45f * 255f).toInt().coerceIn(0, 255), 68, 100, 55)
                        else Color.argb((alpha * 1.25f * 255f).toInt().coerceIn(0, 255), 96, 132, 74)
                    }
                    ringPaint.strokeWidth = (if (i == 0) 1.0f else 0.75f) * s
                    canvas.drawCircle(bx, by, r, ringPaint)
                }
            }

            val bands = 5
            val steps = 68
            for (i in 0 until bands) {
                val f = i / (bands - 1f)
                // نفس الارتفاع الصافي المستخدم في تدرّج الموجات، مش الارتفاع الكلي.
                val yc = usableH * lerp(0.69f, 0.82f, f)
                val amp = lerp(16f, 24f, sin(f * piF)) * s * finishWaveScale
                val spd = (if (i % 2 == 0) 0.22f else -0.17f) + i * 0.02f
                val isHero = i == 0 || i == 2

                path.reset()
                fillPath.reset()
                for (st in 0..steps) {
                    val u = st.toFloat() / steps
                    val x = u * w
                    val env = 0.25f + 0.75f * sin(u * piF)
                    val y = yc + sin(u * piF * 1.7f + simTime * spd + i * 1.1f) * amp * env
                    if (st == 0) {
                        path.moveTo(x, y)
                        fillPath.moveTo(x, y)
                    } else {
                        path.lineTo(x, y)
                        fillPath.lineTo(x, y)
                    }
                }
                fillPath.lineTo(w, usableH)
                fillPath.lineTo(0f, usableH)
                fillPath.close()

                fillPaint.shader = waveShaders[i]
                canvas.drawPath(fillPath, fillPaint)
                fillPaint.shader = null

                strokePaint.color = if (darkMode) {
                    if (isHero) Color.argb(((0.18f - f * 0.03f) * 255f).toInt().coerceIn(0, 255), 243, 239, 226)
                    else Color.argb(((0.14f - f * 0.02f) * 255f).toInt().coerceIn(0, 255), 198, 213, 176)
                } else {
                    if (isHero) Color.argb(((0.22f - f * 0.03f) * 255f).toInt().coerceIn(0, 255), 68, 100, 55)
                    else Color.argb(((0.15f - f * 0.02f) * 255f).toInt().coerceIn(0, 255), 96, 132, 74)
                }
                strokePaint.strokeWidth = (if (isHero) 1.15f else 0.85f) * s
                canvas.drawPath(path, strokePaint)
            }
        } else {
            val bands = 6
            val steps = 80
            val fadeBot = usableH
            for (i in 0 until bands) {
                val f = i / (bands - 1f)
                val yLeft = lerp(usableH * 0.61f, usableH * 0.69f, f)
                val yRight = lerp(usableH * 0.34f, usableH * 0.60f, f)
                val amp = lerp(12f, 22f, sin(f * piF)) * s * finishWaveScale
                val spd = (if (i % 2 == 0) 0.22f else -0.17f) + i * 0.02f
                val isHero = i == 0 || i == 3

                path.reset()
                fillPath.reset()
                for (st in 0..steps) {
                    val u = st.toFloat() / steps
                    val x = u * w
                    val env = 0.20f + 0.80f * sin(u * piF)
                    val yBase = lerp(yLeft, yRight, u)
                    val y = yBase + sin(u * piF * 1.85f - simTime * spd + i * 0.9f) * amp * env
                    if (st == 0) {
                        path.moveTo(x, y)
                        fillPath.moveTo(x, y)
                    } else {
                        path.lineTo(x, y)
                        fillPath.lineTo(x, y)
                    }
                }
                fillPath.lineTo(w, fadeBot)
                fillPath.lineTo(0f, fadeBot)
                fillPath.close()

                fillPaint.shader = waveShaders[i]
                canvas.drawPath(fillPath, fillPaint)
                fillPaint.shader = null

                strokePaint.color = if (darkMode) {
                    if (isHero) Color.argb(((0.24f - f * 0.03f) * 255f).toInt().coerceIn(0, 255), 243, 239, 226)
                    else Color.argb(((0.17f - f * 0.02f) * 255f).toInt().coerceIn(0, 255), 198, 213, 176)
                } else {
                    if (isHero) Color.argb(((0.24f - f * 0.03f) * 255f).toInt().coerceIn(0, 255), 68, 100, 55)
                    else Color.argb(((0.16f - f * 0.02f) * 255f).toInt().coerceIn(0, 255), 96, 132, 74)
                }
                strokePaint.strokeWidth = (if (isHero) 1.20f else 0.85f) * s
                canvas.drawPath(path, strokePaint)
            }
        }

        if (completeRippleAt >= 0f) {
            val age = simTime - completeRippleAt
            if (age in 0f..1.55f) {
                val p = (age / 1.55f).coerceIn(0f, 1f)
                val eased = Ui.SMOOTH_INTERPOLATOR.getInterpolation(p)
                val r = (24f + eased * 138f) * s
                ringPaint.strokeWidth = (1.6f * (1f - eased * 0.5f)) * s
                ringPaint.color = if (darkMode) {
                    Color.argb(((1f - eased) * 0.48f * 255f).toInt().coerceIn(0, 255), 226, 190, 120)
                } else {
                    Color.argb(((1f - eased) * 0.42f * 255f).toInt().coerceIn(0, 255), 76, 117, 52)
                }
                canvas.drawCircle(bx, by, r, ringPaint)
            } else if (age > 1.55f) {
                completeRippleAt = -1f
            }
        }

    }
}

class BreakView(
    activity: Activity,
    breakMinutes: Int,
    private val isLongBreak: Boolean,
    onSkip: () -> Unit,
    private val nextSessionMinutes: Int = 25,
    private val onStartNext: (() -> Unit)? = null,
    private val darkMode: Boolean = true,
    private val onStopAlarm: (() -> Unit)? = null
) : FrameLayout(activity) {

    private val safeMinutes: Int = breakMinutes.coerceAtLeast(1)
    private val totalMs: Long = safeMinutes * 60_000L
    private val backdropView: BreakCalmCanvasView
    private val markView: MeridianMarkView
    private val countdownView: TextView
    private val eyebrowView: TextView
    private val metadataView: TextView
    private val kindChip: TextView
    private val nextChip: TextView
    private val restMessage: TextView
    private val trackFill: Ui.DrainBarView
    private val trackTotalWidthPx: Int = Ui.dp(activity, 168)
    private val stopAlarmButton: LinearLayout
    private val actionButton: LinearLayout
    private val actionLabel: TextView
    private val secondaryButton: TextView
    private var alarmPulseAnim: ValueAnimator? = null
    private var insetRootRef: View? = null
    private var insetBottomRef: View? = null
    private var lastFormatted: String = ""
    private var lastClockSize: Float = 0f
    private var finished: Boolean = false
    private var finishedUiShown: Boolean = false
    private var alarmRinging: Boolean = false

    private val isLandscape: Boolean =
        activity.resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE

    private fun fgText(): Int = if (darkMode) Color.parseColor("#F2F1E8") else Color.parseColor("#16180F")
    private fun fgMuted(): Int = if (darkMode) Color.parseColor("#C2CABA") else Color.parseColor("#52584B")
    private fun fgBody(): Int = if (darkMode) Color.parseColor("#D1D8CA") else Color.parseColor("#52584B")
    private fun fgSage(): Int = if (darkMode) Color.parseColor("#C6D5B0") else Color.parseColor("#446437")
    private fun ctaBg(): Int = if (darkMode) Ui.CREAM else Ui.INK
    private fun ctaFg(): Int = if (darkMode) Ui.INK else Ui.CREAM

    private fun clockTextSizePx(clock: String): Float = if (clock.length > 5) {
        context.resources.getDimension(R.dimen.break_clock_hour_sp)
    } else {
        context.resources.getDimension(R.dimen.break_clock_sp)
    }

    private fun chipBgColor(): Int =
        if (darkMode) Color.parseColor("#C416180F") else Color.parseColor("#F2F7F4EA")

    private fun chipBorderColor(sageTint: Boolean): Int = if (darkMode) {
        if (sageTint) Color.parseColor("#44C6D5B0") else Color.parseColor("#26F2F1E8")
    } else {
        if (sageTint) Color.parseColor("#BCC9AB") else Color.parseColor("#2416180F")
    }

    private fun pillChip(activity: Activity, label: String, sageTint: Boolean = false): TextView {
        val textColor = if (sageTint) fgSage() else if (darkMode) Color.parseColor("#D6DCCD") else fgText()
        val strokePx = Ui.dpf(activity, 0.75f).roundToInt().coerceAtLeast(1)
        return Ui.noBreak(TextView(activity).apply {
            text = label
            typeface = Ui.SANS_MEDIUM
            textSize = 11.5f
            letterSpacing = 0.04f
            setTextColor(textColor)
            gravity = Gravity.CENTER
            background = Ui.roundRect(chipBgColor(), Ui.dpf(activity, 18f), chipBorderColor(sageTint), strokePx)
            setPadding(Ui.dp(activity, 12), 0, Ui.dp(activity, 12), 0)
        })
    }

    private fun buildPrimaryButton(activity: Activity, label: String, onClick: () -> Unit): LinearLayout {
        return LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            background = Ui.roundRect(ctaBg(), Ui.dpf(activity, 28f))
            isClickable = true
            isFocusable = true
            addView(Ui.fitSingleLine(TextView(activity).apply {
                text = label
                typeface = Ui.SANS_MEDIUM
                textSize = 15f
                setTextColor(ctaFg())
            }, 10, 15))
            setOnClickListener {
                IconAnim.tapBounce(this)
                onClick()
            }
        }
    }

    private fun nextHumanPrompt(): String {
        val prompts = BREAK_PROMPTS
        var idx = Random.nextInt(prompts.size)
        if (prompts.size > 1 && idx == lastPromptIndex) {
            idx = (idx + 1) % prompts.size
        }
        lastPromptIndex = idx
        return prompts[idx]
    }

    init {
        isClickable = true
        isFocusable = true
        layoutDirection = View.LAYOUT_DIRECTION_LTR

        backdropView = BreakCalmCanvasView(activity, showBreathRings = true).apply {
            setDarkMode(darkMode)
        }
        addView(backdropView, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))

        val titleView = Ui.singleLineEllipsize(TextView(activity).apply {
            text = "Break"
            typeface = Ui.SERIF
            textSize = if (isLandscape) 24f else 29f
            setTextColor(fgText())
        })

        metadataView = Ui.singleLineEllipsize(TextView(activity).apply {
            text = "$safeMinutes minute break \u00B7 Apps locked"
            typeface = Ui.SANS_MEDIUM
            textSize = if (isLandscape) 11.5f else 12f
            setTextColor(fgMuted())
            setPadding(0, Ui.dp(activity, 1), 0, 0)
        })

        kindChip = pillChip(
            activity,
            if (isLongBreak) "Long break" else "Short break",
            sageTint = isLongBreak
        )

        nextChip = pillChip(
            activity,
            if (onStartNext != null) "Next \u00B7 ${Ui.formatDuration(nextSessionMinutes)}" else "Rest & reset"
        )

        val chipsRow = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            addView(kindChip, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, Ui.dp(activity, 30)).apply {
                marginEnd = Ui.dp(activity, 8)
            })
            addView(nextChip, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, Ui.dp(activity, 30)))
        }

        val markColorMode = if (darkMode) MeridianColorMode.DARK else MeridianColorMode.LIGHT
        markView = MeridianMarkView(activity, MeridianState.BREAK, 0.72f, colorMode = markColorMode)

        eyebrowView = Ui.capsLabel(
            activity,
            if (isLongBreak) "Step away & reset" else "Breathe & rest",
            fgSage(),
            11f
        ).apply {
            alpha = 0.9f
            gravity = if (isLandscape) Gravity.START else Gravity.CENTER
            setPadding(0, 0, 0, Ui.dp(activity, 6))
        }

        val initialClock = Ui.formatClock(totalMs)
        lastFormatted = initialClock
        lastClockSize = clockTextSizePx(initialClock)

        countdownView = Ui.noBreak(TextView(activity).apply {
            text = initialClock
            typeface = Ui.SERIF
            setTextSize(TypedValue.COMPLEX_UNIT_PX, lastClockSize)
            setTextColor(fgText())
            gravity = if (isLandscape) Gravity.START else Gravity.CENTER
            includeFontPadding = false
            fontFeatureSettings = "tnum"
        })

        restMessage = TextView(activity).apply {
            text = nextHumanPrompt()
            typeface = Ui.SANS_MEDIUM
            textSize = if (isLandscape) 12.5f else 13.5f
            setTextColor(fgBody())
            gravity = if (isLandscape) Gravity.START else Gravity.CENTER
            minLines = 2
            setLineSpacing(Ui.dpf(activity, 2f), 1.18f)
            setPadding(
                0,
                Ui.dp(activity, if (isLandscape) 6 else 10),
                0,
                Ui.dp(activity, if (isLandscape) 10 else 14)
            )
        }

        val trackBgCol = if (darkMode) Color.parseColor("#44F2F1E8") else Color.parseColor("#2616180F")
        val track = FrameLayout(activity).apply {
            background = Ui.roundRect(trackBgCol, Ui.dpf(activity, 2f))
        }
        trackFill = Ui.DrainBarView(activity).apply {
            setColors(fgSage(), fgSage(), Ui.dpf(activity, 2f))
            fraction = 1f
        }
        track.addView(trackFill, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, Ui.dp(activity, 3)))

        val heroCluster = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            gravity = if (isLandscape) Gravity.START else Gravity.CENTER_HORIZONTAL
            val markSizeDp = if (isLandscape) 52 else 88
            addView(
                markView,
                LinearLayout.LayoutParams(Ui.dp(activity, markSizeDp), Ui.dp(activity, markSizeDp)).apply {
                    gravity = if (isLandscape) Gravity.START else Gravity.CENTER_HORIZONTAL
                    bottomMargin = Ui.dp(activity, if (isLandscape) 6 else 10)
                }
            )
            addView(eyebrowView)
            addView(countdownView)
            val msgWidthPx = if (isLandscape) {
                minOf(Ui.dp(activity, 360), (Ui.usableWidthPx(activity) * 0.54f).roundToInt().coerceAtLeast(Ui.dp(activity, 200)))
            } else {
                LayoutParams.MATCH_PARENT
            }
            addView(
                restMessage,
                LinearLayout.LayoutParams(msgWidthPx, LinearLayout.LayoutParams.WRAP_CONTENT)
            )
            addView(track, LinearLayout.LayoutParams(trackTotalWidthPx, Ui.dp(activity, 3)))
        }

        val alarmFill = if (darkMode) Color.parseColor("#3A1F1C") else Color.parseColor("#F4E4E1")
        val alarmStroke = if (darkMode) Color.parseColor("#E0877D") else Color.parseColor("#DFBDB6")
        val alarmText = if (darkMode) Color.parseColor("#F3CBC6") else Color.parseColor("#B5544A")
        stopAlarmButton = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            background = Ui.roundRect(
                alarmFill,
                Ui.dpf(activity, 28f),
                alarmStroke,
                Ui.dpf(activity, 1f).roundToInt().coerceAtLeast(1)
            )
            visibility = View.GONE
            isClickable = true
            isFocusable = true
            setPadding(Ui.dp(activity, 18), 0, Ui.dp(activity, 18), 0)
            addView(Ui.singleLineEllipsize(TextView(activity).apply {
                text = "Stop alarm"
                typeface = Ui.SANS_MEDIUM
                textSize = 15f
                setTextColor(alarmText)
            }))
            setOnClickListener {
                IconAnim.tapBounce(this)
                onStopAlarm?.invoke()
            }
        }

        actionButton = buildPrimaryButton(activity, "Skip break") {
            if (finishedUiShown && onStartNext != null) {
                onStartNext.invoke()
            } else {
                onSkip()
            }
        }
        actionLabel = actionButton.getChildAt(0) as TextView

        secondaryButton = Ui.ghostButton(activity, "Back to setup", fgMuted()) {
            onSkip()
        }.apply {
            visibility = View.GONE
            if (isLandscape) {
                setPadding(Ui.dp(activity, 16), 0, Ui.dp(activity, 16), 0)
            } else {
                setPadding(Ui.dp(activity, 16), Ui.dp(activity, 8), Ui.dp(activity, 16), Ui.dp(activity, 4))
            }
        }

        val root = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(
                Ui.dp(activity, if (isLandscape) 28 else 22),
                Ui.dp(activity, if (isLandscape) 12 else 16),
                Ui.dp(activity, if (isLandscape) 28 else 22),
                Ui.dp(activity, if (isLandscape) 16 else 30)
            )
        }

        if (isLandscape) {
            val titleBlock = LinearLayout(activity).apply {
                orientation = LinearLayout.VERTICAL
                addView(titleView)
                addView(metadataView)
            }
            val header = LinearLayout(activity).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                addView(titleBlock, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                    marginEnd = Ui.dp(activity, 10)
                })
                addView(chipsRow)
            }
            root.addView(header)
            val midScroll = ScrollView(activity).apply {
                isFillViewport = true
                isVerticalScrollBarEnabled = false
            }
            val midBody = LinearLayout(activity).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(0, Ui.dp(activity, 6), 0, Ui.dp(activity, 14))
                addView(heroCluster, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT))
            }
            midScroll.addView(midBody)
            root.addView(midScroll, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f))
            insetBottomRef = null

            val bottomRow = LinearLayout(activity).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(0, Ui.dp(activity, 8), 0, 0)
                addView(stopAlarmButton, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, Ui.dp(activity, 50)).apply {
                    marginEnd = Ui.dp(activity, 10)
                })
                addView(actionButton, LinearLayout.LayoutParams(0, Ui.dp(activity, 50), 1f))
                addView(secondaryButton, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, Ui.dp(activity, 50)).apply {
                    marginStart = Ui.dp(activity, 10)
                })
            }
            root.addView(bottomRow)
            insetBottomRef = bottomRow
        } else {
            root.addView(titleView)
            root.addView(metadataView)
            root.addView(
                chipsRow,
                LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                    topMargin = Ui.dp(activity, 10)
                }
            )
            val midScroll = ScrollView(activity).apply {
                isFillViewport = true
                isVerticalScrollBarEnabled = false
            }
            val midBody = LinearLayout(activity).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(0, Ui.dp(activity, 10), 0, Ui.dp(activity, 16))
                addView(heroCluster, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))
            }
            midScroll.addView(midBody)
            root.addView(midScroll, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f))
            root.addView(
                stopAlarmButton,
                LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, Ui.dp(activity, 52)).apply {
                    topMargin = Ui.dp(activity, 14)
                    bottomMargin = Ui.dp(activity, 10)
                }
            )
            root.addView(
                actionButton,
                LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, Ui.dp(activity, 54))
            )
            root.addView(
                secondaryButton,
                LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                    topMargin = Ui.dp(activity, 4)
                }
            )
        }

        addView(root, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        Ui.applyStatusBarInset(root)
        insetRootRef = root
        val listener = OnLayoutChangeListener { _, _, _, _, _, _, _, _, _ ->
            root.post { updateBackdropInset() }
        }
        root.addOnLayoutChangeListener(listener)
        stopAlarmButton.addOnLayoutChangeListener(listener)
        actionButton.addOnLayoutChangeListener(listener)
        insetBottomRef?.addOnLayoutChangeListener(listener)
        root.post { updateBackdropInset() }
    }

    private fun updateBackdropInset() {
        val root = insetRootRef ?: return
        if (root.height <= 0) return
        val topAnchor: View = when {
            isLandscape && insetBottomRef != null -> insetBottomRef!!
            stopAlarmButton.visibility == View.VISIBLE -> stopAlarmButton
            else -> actionButton
        }
        val anchorLoc = IntArray(2)
        val rootLoc = IntArray(2)
        topAnchor.getLocationInWindow(anchorLoc)
        root.getLocationInWindow(rootLoc)
        val topInRoot = anchorLoc[1] - rootLoc[1]
        val safetyGap = Ui.dp(context, 12)
        backdropView.setBottomInset((root.height - topInRoot + safetyGap).toFloat().coerceAtLeast(0f))
    }

    private fun updateAlarmPulse(active: Boolean) {
        if (!active || !ValueAnimator.areAnimatorsEnabled()) {
            alarmPulseAnim?.cancel()
            alarmPulseAnim = null
            stopAlarmButton.alpha = 1f
            return
        }
        if (alarmPulseAnim != null) return
        alarmPulseAnim = ValueAnimator.ofFloat(1f, 0.78f, 1f).apply {
            duration = 1600L
            repeatCount = ValueAnimator.INFINITE
            addUpdateListener { stopAlarmButton.alpha = it.animatedValue as Float }
            start()
        }
    }

    fun setLeft(leftMs: Long) {
        if (finished) return
        val clamped = leftMs.coerceAtLeast(0L)
        val formatted = Ui.formatClock(clamped)
        if (formatted != lastFormatted) {
            lastFormatted = formatted
            val size = clockTextSizePx(formatted)
            if (size != lastClockSize) {
                lastClockSize = size
                countdownView.setTextSize(TypedValue.COMPLEX_UNIT_PX, size)
            }
            countdownView.text = formatted
        }
        val frac = (clamped.toFloat() / totalMs.toFloat()).coerceIn(0f, 1f)
        trackFill.fraction = frac
        if (clamped == 0L) {
            finished = true
        }
    }

    fun showFinished() {
        if (finishedUiShown) return
        finished = true
        finishedUiShown = true
        backdropView.setFinished(true)
        markView.setState(MeridianState.COMPLETE)
        metadataView.text = "Ready for the next focus block"
        kindChip.text = "Break complete"
        kindChip.setTextColor(fgSage())
        kindChip.background = Ui.roundRect(
            chipBgColor(),
            Ui.dpf(context, 18f),
            chipBorderColor(sageTint = true),
            Ui.dpf(context, 0.75f).roundToInt().coerceAtLeast(1)
        )
        eyebrowView.text = "BREAK COMPLETE"
        countdownView.text = "00:00"
        countdownView.setTextSize(TypedValue.COMPLEX_UNIT_PX, clockTextSizePx("00:00"))
        restMessage.text = "Nice rest. Jump back into focus whenever you\u2019re ready."
        val doneCol = if (darkMode) Ui.CREAM else fgSage()
        trackFill.setColors(doneCol, doneCol, Ui.dpf(context, 2f))
        trackFill.fraction = 1f

        if (alarmRinging) {
            metadataView.text = "Alarm ringing \u2014 tap Stop when ready"
            stopAlarmButton.visibility = if (onStopAlarm != null) View.VISIBLE else View.GONE
        }
        if (onStartNext != null) {
            actionLabel.text = "Start next session (${Ui.formatDuration(nextSessionMinutes)})"
            secondaryButton.visibility = View.VISIBLE
        } else {
            actionLabel.text = "Back to setup"
        }
        updateAlarmPulse(alarmRinging && onStopAlarm != null)
        insetRootRef?.post { updateBackdropInset() }
    }

    fun setAlarmRinging(ringing: Boolean) {
        alarmRinging = ringing
        stopAlarmButton.visibility = if (ringing && onStopAlarm != null) View.VISIBLE else View.GONE
        updateAlarmPulse(ringing && onStopAlarm != null)
        insetRootRef?.post { updateBackdropInset() }
        if (finishedUiShown) {
            metadataView.text = if (ringing) {
                "Alarm ringing \u2014 tap Stop when ready"
            } else {
                "Ready for the next focus block"
            }
        }
    }

    override fun onDetachedFromWindow() {
        alarmPulseAnim?.cancel()
        alarmPulseAnim = null
        super.onDetachedFromWindow()
    }

    companion object {
        private var lastPromptIndex = -1
        private val BREAK_PROMPTS = arrayOf(
            "Your shoulders are carrying a lot \u2014 drop them and roll your neck slowly.",
            "Stiff back? Stand up for 30 seconds and stretch toward the ceiling.",
            "Screen fatigue is real. Look out a window at something far away.",
            "You did solid work just now. Grab some water and shake out your hands.",
            "Hard part is done \u2014 let your mind breathe without any guilt."
        )
    }
}
