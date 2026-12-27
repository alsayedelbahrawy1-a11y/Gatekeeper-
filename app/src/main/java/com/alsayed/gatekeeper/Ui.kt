package com.alsayed.gatekeeper

import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.app.Activity
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import android.text.TextUtils
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowInsets
import android.view.animation.DecelerateInterpolator
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import java.util.Calendar
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

object Ui {
    val BG = Color.parseColor("#0B0D0A")
    val SURFACE = Color.parseColor("#141713")
    val SURFACE_2 = Color.parseColor("#1B1F19")
    val SURFACE_3 = Color.parseColor("#22271F")
    val LINE = Color.parseColor("#272C24")
    val HIGHLIGHT = Color.parseColor("#10F2F1E8")
    val TEXT = Color.parseColor("#F2F1E8")
    val MUTED = Color.parseColor("#9BA194")
    val DIM = Color.parseColor("#6C7268")
    val CREAM = Color.parseColor("#F3EFE2")
    val CREAM_2 = Color.parseColor("#E7E1CF")
    val INK = Color.parseColor("#16180F")
    val SAGE = Color.parseColor("#C6D5B0")
    val GREEN = Color.parseColor("#8FB56A")
    val AMBER = Color.parseColor("#DDB06A")
    val RED = Color.parseColor("#D9756B")
    val ERROR_BG = Color.parseColor("#251715")
    val ERROR_LINE = Color.parseColor("#4D2B27")

    val SERIF: Typeface = Typeface.create("serif", Typeface.NORMAL)
    val SERIF_ITALIC: Typeface = Typeface.create("serif", Typeface.ITALIC)
    val SANS: Typeface = Typeface.create("sans-serif", Typeface.NORMAL)
    val SANS_MEDIUM: Typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)

    fun dp(ctx: Context, value: Int): Int = (value * ctx.resources.displayMetrics.density).roundToInt()

    fun dpf(ctx: Context, value: Float): Float = value * ctx.resources.displayMetrics.density

    @Suppress("DEPRECATION")
    fun applyDarkWindow(activity: Activity, navColor: Int = BG, statusColor: Int = BG) {
        val w = activity.window
        w.statusBarColor = statusColor
        w.navigationBarColor = navColor
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            w.isNavigationBarContrastEnforced = false
        }
        w.setBackgroundDrawable(ColorDrawable(BG))
    }

    /**
     * بيدي جذر الشاشة padding من فوق بمقدار شريط الحالة (وزيادة لو الجهاز فيه نوتش).
     * من أندرويد 15 والتطبيقات اللي بتستهدف 35 بتترسم edge-to-edge غصب عنها،
     * فمن غير الـinset ده أول سطر في الهيدر بيقعد تحت الساعة وأيقونات الحالة.
     * الـpadding الأصلي بتاع الجذر بيتحفظ وبيتضاف عليه، مش بيتلغي.
     */
    @Suppress("DEPRECATION")
    fun applyStatusBarInset(view: View) {
        val baseTop = view.paddingTop
        view.setOnApplyWindowInsetsListener { v, insets ->
            val top = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                insets.getInsets(WindowInsets.Type.statusBars() or WindowInsets.Type.displayCutout()).top
            } else {
                insets.systemWindowInsetTop
            }
            val target = baseTop + top
            if (v.paddingTop != target) {
                v.setPadding(v.paddingLeft, target, v.paddingRight, v.paddingBottom)
            }
            insets
        }
        view.requestApplyInsets()
    }

    fun roundRect(
        fillColor: Int,
        radiusPx: Float,
        strokeColor: Int? = null,
        strokeWidthPx: Int = 0
    ): GradientDrawable {
        return GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = radiusPx
            setColor(fillColor)
            if (strokeColor != null && strokeWidthPx > 0) {
                setStroke(strokeWidthPx, strokeColor)
            }
        }
    }

    fun cardBg(ctx: Context, color: Int = SURFACE, radiusDp: Int = 20, border: Int = LINE): GradientDrawable {
        return roundRect(color, dpf(ctx, radiusDp.toFloat()), border, dp(ctx, 1).coerceAtLeast(1))
    }

    fun iconChip(
        ctx: Context,
        kind: IconKind,
        sizeDp: Int = 36,
        iconDp: Int = 17,
        tint: Int = SAGE,
        bg: Int = SURFACE_2,
        border: Int = LINE,
        radiusDp: Int = 12
    ): FrameLayout {
        return FrameLayout(ctx).apply {
            background = roundRect(bg, dpf(ctx, radiusDp.toFloat()), border, dp(ctx, 1).coerceAtLeast(1))
            layoutParams = LinearLayout.LayoutParams(dp(ctx, sizeDp), dp(ctx, sizeDp))
            addView(
                VectorIconView(ctx, kind, tint),
                FrameLayout.LayoutParams(dp(ctx, iconDp), dp(ctx, iconDp), Gravity.CENTER)
            )
        }
    }

    fun creamButton(
        ctx: Context,
        label: String,
        leadingIcon: IconKind? = null,
        enabled: Boolean = true,
        onClick: () -> Unit
    ): LinearLayout {
        return LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            background = roundRect(if (enabled) CREAM else Color.parseColor("#474E41"), dpf(ctx, 28f))
            isClickable = enabled
            isFocusable = enabled
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(ctx, 54))
            val fg = if (enabled) INK else Color.parseColor("#3B4036")
            if (leadingIcon != null) {
                addView(
                    VectorIconView(ctx, leadingIcon, fg, filled = false, strokeDp = 2.0f),
                    LinearLayout.LayoutParams(dp(ctx, 17), dp(ctx, 17)).apply { marginEnd = dp(ctx, 8) }
                )
            }
            addView(TextView(ctx).apply {
                text = label
                typeface = SANS_MEDIUM
                textSize = 15f
                setTextColor(fg)
            })
            if (enabled) {
                setOnClickListener {
                    IconAnim.tapBounce(this)
                    onClick()
                }
            }
        }
    }

    fun sageButton(ctx: Context, label: String, leadingIcon: IconKind? = null, onClick: () -> Unit): LinearLayout {
        return LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            background = roundRect(SAGE, dpf(ctx, 28f))
            isClickable = true
            isFocusable = true
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(ctx, 54))
            if (leadingIcon != null) {
                addView(
                    VectorIconView(ctx, leadingIcon, INK, filled = false, strokeDp = 2.0f),
                    LinearLayout.LayoutParams(dp(ctx, 17), dp(ctx, 17)).apply { marginEnd = dp(ctx, 8) }
                )
            }
            addView(TextView(ctx).apply {
                text = label
                typeface = SANS_MEDIUM
                textSize = 15f
                setTextColor(INK)
            })
            setOnClickListener {
                IconAnim.tapBounce(this)
                onClick()
            }
        }
    }

    fun ghostButton(ctx: Context, label: String, textColor: Int = MUTED, onClick: () -> Unit): TextView {
        return TextView(ctx).apply {
            text = label
            typeface = SANS_MEDIUM
            textSize = 13.5f
            gravity = Gravity.CENTER
            setTextColor(textColor)
            setPadding(dp(ctx, 16), dp(ctx, 12), dp(ctx, 16), dp(ctx, 12))
            isClickable = true
            isFocusable = true
            setOnClickListener {
                IconAnim.tapBounce(this)
                onClick()
            }
        }
    }

    fun pillAction(
        ctx: Context,
        label: String,
        bgColor: Int = SURFACE_2,
        textColor: Int = TEXT,
        borderColor: Int? = LINE,
        leadingIcon: IconKind? = null,
        onClick: () -> Unit
    ): LinearLayout {
        return LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            background = roundRect(
                bgColor,
                dpf(ctx, 20f),
                borderColor,
                if (borderColor != null) dp(ctx, 1).coerceAtLeast(1) else 0
            )
            setPadding(dp(ctx, 13), dp(ctx, 7), dp(ctx, 13), dp(ctx, 7))
            isClickable = true
            isFocusable = true
            if (leadingIcon != null) {
                addView(
                    VectorIconView(ctx, leadingIcon, textColor, filled = false, strokeDp = 2.0f),
                    LinearLayout.LayoutParams(dp(ctx, 13), dp(ctx, 13)).apply { marginEnd = dp(ctx, 5) }
                )
            }
            addView(TextView(ctx).apply {
                text = label
                typeface = SANS_MEDIUM
                textSize = 12f
                setTextColor(textColor)
            })
            setOnClickListener {
                IconAnim.tapBounce(this)
                onClick()
            }
        }
    }

    fun statusBadge(ctx: Context, label: String, ok: Boolean): LinearLayout {
        return LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            background = roundRect(
                if (ok) Color.parseColor("#1B2819") else AMBER,
                dpf(ctx, 99f),
                if (ok) Color.parseColor("#2C3F28") else null,
                if (ok) dp(ctx, 1).coerceAtLeast(1) else 0
            )
            setPadding(dp(ctx, 11), dp(ctx, 5), dp(ctx, 11), dp(ctx, 5))
            if (ok) {
                addView(
                    VectorIconView(ctx, IconKind.CHECK, GREEN, strokeDp = 2.4f),
                    LinearLayout.LayoutParams(dp(ctx, 12), dp(ctx, 12)).apply { marginEnd = dp(ctx, 4) }
                )
            }
            addView(TextView(ctx).apply {
                text = label
                typeface = SANS_MEDIUM
                textSize = 11.5f
                setTextColor(if (ok) GREEN else INK)
            })
        }
    }

    fun circleIconButton(
        ctx: Context,
        kind: IconKind,
        sizeDp: Int = 38,
        iconDp: Int = 17,
        bgColor: Int = SURFACE_2,
        borderColor: Int? = LINE,
        tintColor: Int = TEXT,
        onClick: () -> Unit
    ): FrameLayout {
        return FrameLayout(ctx).apply {
            background = roundRect(
                bgColor,
                dpf(ctx, sizeDp / 2f),
                borderColor,
                if (borderColor != null) dp(ctx, 1).coerceAtLeast(1) else 0
            )
            isClickable = true
            isFocusable = true
            layoutParams = LinearLayout.LayoutParams(dp(ctx, sizeDp), dp(ctx, sizeDp))
            addView(
                VectorIconView(ctx, kind, tintColor, strokeDp = 2.0f),
                FrameLayout.LayoutParams(dp(ctx, iconDp), dp(ctx, iconDp), Gravity.CENTER)
            )
            setOnClickListener {
                IconAnim.tapBounce(this)
                onClick()
            }
        }
    }

    fun capsLabel(ctx: Context, label: String, color: Int = DIM, sizeSp: Float = 10f): TextView {
        return TextView(ctx).apply {
            text = label.uppercase(Locale.US)
            typeface = SANS_MEDIUM
            textSize = sizeSp
            letterSpacing = 0.22f
            setTextColor(color)
        }
    }

    fun divider(ctx: Context, marginVerticalDp: Int = 12): View {
        return View(ctx).apply {
            setBackgroundColor(LINE)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                dp(ctx, 1).coerceAtLeast(1)
            ).apply {
                topMargin = dp(ctx, marginVerticalDp)
                bottomMargin = dp(ctx, marginVerticalDp)
            }
        }
    }

    fun brandRow(ctx: Context, name: String = "Awareness", markSizeDp: Int = 18): LinearLayout {
        return LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            addView(HourglassMarkView(ctx), LinearLayout.LayoutParams(dp(ctx, markSizeDp), dp(ctx, markSizeDp)))
            addView(TextView(ctx).apply {
                text = name
                typeface = SANS_MEDIUM
                textSize = 12.5f
                setTextColor(MUTED)
                setPadding(dp(ctx, 8), 0, 0, 0)
            })
        }
    }

    fun stepProgressBar(ctx: Context, progress: Float, heightDp: Int = 3): View {
        return StepProgressView(ctx, progress, heightDp)
    }

    fun toggleSwitch(ctx: Context, checked: Boolean, onToggle: (Boolean) -> Unit): PillToggleView {
        return PillToggleView(ctx, checked, onToggle)
    }

    fun containsArabic(text: String): Boolean {
        for (ch in text) {
            if (ch in '\u0600'..'\u06FF' || ch in '\u0750'..'\u077F' || ch in '\u08A0'..'\u08FF') {
                return true
            }
        }
        return false
    }

    fun applySmartDirection(tv: TextView, content: String) {
        if (containsArabic(content)) {
            tv.textDirection = View.TEXT_DIRECTION_RTL
            tv.gravity = Gravity.END
        } else {
            tv.textDirection = View.TEXT_DIRECTION_LTR
            tv.gravity = Gravity.START
        }
    }

    fun formatDuration(totalMinutes: Int): String {
        val safe = totalMinutes.coerceAtLeast(0)
        val h = safe / 60
        val m = safe % 60
        return when {
            h > 0 && m > 0 -> "${h}h ${m}m"
            h > 0 -> "${h}h"
            else -> "${m}m"
        }
    }

    fun formatClock(ms: Long): String {
        val totalSeconds = (ms.coerceAtLeast(0L)) / 1000L
        val m = totalSeconds / 60L
        val s = totalSeconds % 60L
        return String.format(Locale.US, "%02d:%02d", m, s)
    }

    fun formatClockShort(ms: Long): String {
        val totalSeconds = (ms.coerceAtLeast(0L)) / 1000L
        val m = totalSeconds / 60L
        val s = totalSeconds % 60L
        return String.format(Locale.US, "%d:%02d", m, s)
    }

    fun formatEndTime(remainingMs: Long): String {
        val cal = Calendar.getInstance()
        cal.timeInMillis = System.currentTimeMillis() + remainingMs.coerceAtLeast(0L)
        var hour = cal.get(Calendar.HOUR)
        if (hour == 0) hour = 12
        val minute = cal.get(Calendar.MINUTE)
        val suffix = if (cal.get(Calendar.AM_PM) == Calendar.AM) "AM" else "PM"
        return String.format(Locale.US, "%d:%02d %s", hour, minute, suffix)
    }

    fun formatEnglishDate(): String {
        val cal = Calendar.getInstance()
        val days = arrayOf("Sunday", "Monday", "Tuesday", "Wednesday", "Thursday", "Friday", "Saturday")
        val months = arrayOf(
            "January", "February", "March", "April", "May", "June",
            "July", "August", "September", "October", "November", "December"
        )
        val d = days[(cal.get(Calendar.DAY_OF_WEEK) - 1).coerceIn(0, 6)]
        val m = months[cal.get(Calendar.MONTH).coerceIn(0, 11)]
        val n = cal.get(Calendar.DAY_OF_MONTH)
        return "$d, $m $n"
    }

    fun timeGreeting(name: String): String {
        val hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
        val prefix = when {
            hour < 12 -> "Morning"
            hour < 18 -> "Afternoon"
            else -> "Evening"
        }
        return "$prefix, $name"
    }

    fun safeAppLabel(ctx: Context, pkg: String): String {
        return try {
            val info = ctx.packageManager.getApplicationInfo(pkg, 0)
            ctx.packageManager.getApplicationLabel(info).toString()
        } catch (_: Exception) {
            pkg.ifBlank { "App" }
        }
    }

    fun safeAppIcon(ctx: Context, pkg: String): Drawable? {
        return try {
            ctx.packageManager.getApplicationIcon(pkg)
        } catch (_: Exception) {
            null
        }
    }

    fun isAccessibilityEnabled(ctx: Context): Boolean {
        if (GatekeeperService.instance != null) return true
        val enabled = Settings.Secure.getString(
            ctx.contentResolver,
            Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
        ) ?: return false
        return enabled.contains(ctx.packageName)
    }

    fun canDrawOverlays(ctx: Context): Boolean = Settings.canDrawOverlays(ctx)

    fun isBatteryUnrestricted(ctx: Context): Boolean {
        val pm = ctx.getSystemService(Context.POWER_SERVICE) as PowerManager
        return pm.isIgnoringBatteryOptimizations(ctx.packageName)
    }

    fun countPermissionsGranted(ctx: Context): Int {
        var count = 0
        if (isAccessibilityEnabled(ctx)) count++
        if (canDrawOverlays(ctx)) count++
        if (isBatteryUnrestricted(ctx)) count++
        return count
    }

    fun singleLineEllipsize(tv: TextView) {
        tv.maxLines = 1
        tv.ellipsize = TextUtils.TruncateAt.END
    }
}

class AmbientBackgroundDrawable(
    private val topGlowColor: Int = Color.parseColor("#1C271B"),
    private val baseColor: Int = Ui.BG,
    private val centerYRatio: Float = 0.40f
) : Drawable() {

    private val basePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = baseColor }
    private val glowPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private var lastW = 0
    private var lastH = 0

    override fun draw(canvas: Canvas) {
        val b = bounds
        val w = b.width()
        val h = b.height()
        if (w <= 0 || h <= 0) return

        canvas.drawRect(b, basePaint)
        if (w != lastW || h != lastH) {
            lastW = w
            lastH = h
            glowPaint.shader = RadialGradient(
                b.exactCenterX(),
                b.top + h * centerYRatio,
                w.coerceAtLeast(h) * 0.62f,
                intArrayOf(
                    topGlowColor,
                    Color.argb(54, Color.red(topGlowColor), Color.green(topGlowColor), Color.blue(topGlowColor)),
                    Color.TRANSPARENT
                ),
                floatArrayOf(0f, 0.56f, 1f),
                Shader.TileMode.CLAMP
            )
        }
        canvas.drawRect(b, glowPaint)
    }

    override fun setAlpha(alpha: Int) {
        basePaint.alpha = alpha
        glowPaint.alpha = alpha
    }

    override fun setColorFilter(colorFilter: android.graphics.ColorFilter?) {
        basePaint.colorFilter = colorFilter
        glowPaint.colorFilter = colorFilter
    }

    @Deprecated("Deprecated in Java")
    override fun getOpacity(): Int = android.graphics.PixelFormat.OPAQUE
}

class SessionBackdropDrawable : Drawable() {
    private val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val mistPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val ridge1 = Path()
    private val ridge2 = Path()
    private val ridgePaint1 = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#2A3A2E") }
    private val ridgePaint2 = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#18221B") }
    private val sunPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#38F3EFE2") }
    private var lastW = 0
    private var lastH = 0

    override fun draw(canvas: Canvas) {
        val b = bounds
        val w = b.width().toFloat()
        val h = b.height().toFloat()
        if (w <= 0f || h <= 0f) return

        if (b.width() != lastW || b.height() != lastH) {
            lastW = b.width()
            lastH = b.height()
            bgPaint.shader = LinearGradient(
                0f, 0f, 0f, h,
                intArrayOf(
                    Color.parseColor("#0F1714"),
                    Color.parseColor("#1B2820"),
                    Color.parseColor("#243127"),
                    Color.parseColor("#131C16")
                ),
                floatArrayOf(0f, 0.42f, 0.72f, 1f),
                Shader.TileMode.CLAMP
            )
            mistPaint.shader = RadialGradient(
                w * 0.5f, h * 0.46f, w * 0.85f,
                intArrayOf(Color.parseColor("#33C6D5B0"), Color.TRANSPARENT),
                floatArrayOf(0f, 1f),
                Shader.TileMode.CLAMP
            )

            ridge1.reset()
            ridge1.moveTo(0f, h * 0.74f)
            ridge1.cubicTo(w * 0.25f, h * 0.65f, w * 0.46f, h * 0.77f, w * 0.68f, h * 0.68f)
            ridge1.cubicTo(w * 0.82f, h * 0.63f, w * 0.92f, h * 0.69f, w, h * 0.66f)
            ridge1.lineTo(w, h)
            ridge1.lineTo(0f, h)
            ridge1.close()

            ridge2.reset()
            ridge2.moveTo(0f, h * 0.81f)
            ridge2.cubicTo(w * 0.28f, h * 0.75f, w * 0.56f, h * 0.85f, w, h * 0.77f)
            ridge2.lineTo(w, h)
            ridge2.lineTo(0f, h)
            ridge2.close()
        }

        canvas.drawRect(b, bgPaint)
        canvas.drawRect(b, mistPaint)
        canvas.drawCircle(w * 0.26f, h * 0.56f, w * 0.14f, sunPaint)
        canvas.drawPath(ridge1, ridgePaint1)
        canvas.drawPath(ridge2, ridgePaint2)
    }

    override fun setAlpha(alpha: Int) {
        bgPaint.alpha = alpha
    }

    override fun setColorFilter(colorFilter: android.graphics.ColorFilter?) {
        bgPaint.colorFilter = colorFilter
    }

    @Deprecated("Deprecated in Java")
    override fun getOpacity(): Int = android.graphics.PixelFormat.OPAQUE
}

class TicketBackgroundDrawable(
    ctx: Context,
    private val fillColor: Int = Ui.CREAM,
    private val showPerforation: Boolean = true,
    private val splitFraction: Float = 0.72f
) : Drawable() {

    private val radius = Ui.dpf(ctx, 20f)
    private val notchRadius = Ui.dpf(ctx, 8f)
    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = fillColor }
    private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = Ui.dpf(ctx, 1f)
        color = Color.parseColor("#D9D2BE")
    }
    private val dashPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = Ui.dpf(ctx, 1.3f)
        color = Color.parseColor("#C2BAA4")
        pathEffect = DashPathEffect(floatArrayOf(Ui.dpf(ctx, 4f), Ui.dpf(ctx, 4f)), 0f)
    }
    private val path = Path()
    private val rect = RectF()

    override fun draw(canvas: Canvas) {
        val b = bounds
        val w = b.width().toFloat()
        val h = b.height().toFloat()
        if (w <= 0f || h <= 0f) return

        rect.set(b.left.toFloat(), b.top.toFloat(), b.right.toFloat(), b.bottom.toFloat())
        path.reset()
        path.fillType = Path.FillType.EVEN_ODD
        path.addRoundRect(rect, radius, radius, Path.Direction.CW)

        if (showPerforation) {
            val splitX = b.left + w * splitFraction
            path.addCircle(splitX, b.top.toFloat(), notchRadius, Path.Direction.CW)
            path.addCircle(splitX, b.bottom.toFloat(), notchRadius, Path.Direction.CW)
            path.addCircle(b.left.toFloat(), b.top + h * 0.5f, notchRadius * 0.72f, Path.Direction.CW)
            canvas.drawPath(path, fillPaint)
            canvas.drawLine(splitX, b.top + notchRadius + 6f, splitX, b.bottom - notchRadius - 6f, dashPaint)
        } else {
            canvas.drawPath(path, fillPaint)
            canvas.drawRoundRect(rect, radius, radius, strokePaint)
        }
    }

    override fun setAlpha(alpha: Int) {
        fillPaint.alpha = alpha
    }

    override fun setColorFilter(colorFilter: android.graphics.ColorFilter?) {
        fillPaint.colorFilter = colorFilter
    }

    @Deprecated("Deprecated in Java")
    override fun getOpacity(): Int = android.graphics.PixelFormat.TRANSLUCENT
}

class RingMeterView(context: Context) : View(context) {
    private var displayProgress = 0f
    private var animator: ValueAnimator? = null

    private val trackPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        color = Color.parseColor("#2B3228")
    }
    private val arcPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        color = Ui.SAGE
    }
    private val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        color = Color.parseColor("#222820")
    }
    private val oval = RectF()

    fun setProgress(progress: Float, animate: Boolean = true) {
        val clamped = progress.coerceIn(0f, 1f)
        if (!animate || abs(clamped - displayProgress) < 0.005f) {
            displayProgress = clamped
            invalidate()
            return
        }
        animator?.cancel()
        animator = ValueAnimator.ofFloat(displayProgress, clamped).apply {
            duration = 650L
            interpolator = DecelerateInterpolator()
            addUpdateListener {
                displayProgress = it.animatedValue as Float
                invalidate()
            }
            start()
        }
    }

    override fun onDetachedFromWindow() {
        animator?.cancel()
        super.onDetachedFromWindow()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        val h = height.toFloat()
        val size = w.coerceAtMost(h)
        if (size <= 0f) return

        val arcWidth = Ui.dpf(context, 14f)
        val trackWidth = Ui.dpf(context, 2.5f)
        val pad = arcWidth * 0.6f + Ui.dpf(context, 2f)
        val cx = w * 0.5f
        val cy = h * 0.5f
        val r = size * 0.5f - pad

        oval.set(cx - r, cy - r, cx + r, cy + r)

        linePaint.strokeWidth = Ui.dpf(context, 1.3f)
        canvas.drawLine(cx, cy - r + arcWidth * 0.65f, cx, cy + r - arcWidth * 0.65f, linePaint)

        trackPaint.strokeWidth = trackWidth
        canvas.drawOval(oval, trackPaint)

        if (displayProgress > 0.001f) {
            arcPaint.strokeWidth = arcWidth
            canvas.drawArc(oval, 90f, 360f * displayProgress, false, arcPaint)
        }
    }
}

class StepProgressView(context: Context, progress: Float, private val barHeightDp: Int = 3) : View(context) {
    private val clamped = progress.coerceIn(0f, 1f)
    private val trackPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#242A21") }
    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Ui.SAGE }
    private val rect = RectF()

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val h = Ui.dp(context, barHeightDp).coerceAtLeast(2)
        setMeasuredDimension(MeasureSpec.getSize(widthMeasureSpec), h)
    }

    override fun onDraw(canvas: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        val r = h * 0.5f
        rect.set(0f, 0f, w, h)
        canvas.drawRoundRect(rect, r, r, trackPaint)
        if (clamped > 0f) {
            rect.set(0f, 0f, w * clamped, h)
            canvas.drawRoundRect(rect, r, r, fillPaint)
        }
    }
}

class PillToggleView(
    context: Context,
    initialChecked: Boolean,
    private val onToggle: (Boolean) -> Unit
) : View(context) {

    private var checked = initialChecked
    private var frac = if (initialChecked) 1f else 0f
    private var animator: ValueAnimator? = null

    private val trackPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = Ui.dpf(context, 1f)
    }
    private val thumbPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val rect = RectF()

    init {
        isClickable = true
        isFocusable = true
        setOnClickListener {
            checked = !checked
            IconAnim.tapBounce(this)
            animateTo(if (checked) 1f else 0f)
            onToggle(checked)
        }
    }

    private fun animateTo(target: Float) {
        animator?.cancel()
        animator = ValueAnimator.ofFloat(frac, target).apply {
            duration = 200L
            interpolator = DecelerateInterpolator()
            addUpdateListener {
                frac = it.animatedValue as Float
                invalidate()
            }
            start()
        }
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        setMeasuredDimension(Ui.dp(context, 46), Ui.dp(context, 26))
    }

    override fun onDraw(canvas: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        val r = h * 0.5f
        val pad = Ui.dpf(context, 3f)
        val thumbR = r - pad

        trackPaint.color = blendColor(Ui.SURFACE_2, Ui.SAGE, frac)
        borderPaint.color = blendColor(Ui.LINE, Ui.SAGE, frac)
        thumbPaint.color = blendColor(Ui.MUTED, Ui.INK, frac)

        rect.set(0.5f, 0.5f, w - 0.5f, h - 0.5f)
        canvas.drawRoundRect(rect, r, r, trackPaint)
        canvas.drawRoundRect(rect, r, r, borderPaint)

        val startX = pad + thumbR
        val endX = w - pad - thumbR
        val cx = startX + (endX - startX) * frac
        canvas.drawCircle(cx, h * 0.5f, thumbR, thumbPaint)
    }

    private fun blendColor(a: Int, b: Int, t: Float): Int {
        val inv = 1f - t
        return Color.argb(
            (Color.alpha(a) * inv + Color.alpha(b) * t).roundToInt(),
            (Color.red(a) * inv + Color.red(b) * t).roundToInt(),
            (Color.green(a) * inv + Color.green(b) * t).roundToInt(),
            (Color.blue(a) * inv + Color.blue(b) * t).roundToInt()
        )
    }
}

class RulerSliderView(
    context: Context,
    initialHours: Float = 5f,
    private val minHours: Float = 1f,
    private val maxHours: Float = 10f,
    private val onChange: (Float) -> Unit
) : View(context) {

    var hours: Float = initialHours.coerceIn(minHours, maxHours)
        private set

    private var lastTouchX = 0f
    private val minorPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#3B4237")
        strokeWidth = Ui.dpf(context, 1.5f)
        strokeCap = Paint.Cap.ROUND
    }
    private val majorPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Ui.MUTED
        strokeWidth = Ui.dpf(context, 2f)
        strokeCap = Paint.Cap.ROUND
    }
    private val activePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Ui.AMBER
        strokeWidth = Ui.dpf(context, 3.5f)
        strokeCap = Paint.Cap.ROUND
    }
    private val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Ui.DIM
        textSize = Ui.dpf(context, 11f)
        typeface = Ui.SANS_MEDIUM
        textAlign = Paint.Align.CENTER
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        setMeasuredDimension(MeasureSpec.getSize(widthMeasureSpec), Ui.dp(context, 78))
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean {
        val pxPerHour = Ui.dpf(context, 62f)
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                parent?.requestDisallowInterceptTouchEvent(true)
                lastTouchX = event.x
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                val dx = event.x - lastTouchX
                lastTouchX = event.x
                val updated = (hours - dx / pxPerHour).coerceIn(minHours, maxHours)
                hours = updated
                onChange((updated * 4f).roundToInt() / 4f)
                invalidate()
                return true
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                hours = (hours * 4f).roundToInt() / 4f
                onChange(hours)
                invalidate()
                parent?.requestDisallowInterceptTouchEvent(false)
                return true
            }
        }
        return super.onTouchEvent(event)
    }

    override fun onDraw(canvas: Canvas) {
        val w = width.toFloat()
        val cx = w * 0.5f
        val baseY = Ui.dpf(context, 48f)
        val pxPerStep = Ui.dpf(context, 15.5f)

        val totalSteps = ((maxHours - minHours) * 4f).roundToInt()
        val currentStep = (hours - minHours) * 4f

        for (i in 0..totalSteps) {
            val x = cx + (i - currentStep) * pxPerStep
            if (x < -20f || x > w + 20f) continue

            val distRatio = (1f - (abs(x - cx) / (w * 0.52f))).coerceIn(0f, 1f)
            val alpha = (distRatio * 255f).roundToInt()
            val isHour = i % 4 == 0
            val isHalf = i % 2 == 0

            val topY = when {
                isHour -> baseY - Ui.dpf(context, 32f)
                isHalf -> baseY - Ui.dpf(context, 20f)
                else -> baseY - Ui.dpf(context, 12f)
            }

            if (isHour) {
                majorPaint.alpha = alpha
                canvas.drawLine(x, topY, x, baseY, majorPaint)
                labelPaint.alpha = (distRatio * 220f).roundToInt()
                val hr = (minHours + i / 4f).roundToInt()
                canvas.drawText("${hr}h", x, baseY + Ui.dpf(context, 18f), labelPaint)
            } else {
                minorPaint.alpha = alpha
                canvas.drawLine(x, topY, x, baseY, minorPaint)
            }
        }

        canvas.drawLine(cx, baseY - Ui.dpf(context, 38f), cx, baseY + Ui.dpf(context, 2f), activePaint)
    }
}

class DayGridView(context: Context, private var litDays: Int = 76) : View(context) {
    private val cols = 28
    private val totalDays = 365
    private val litPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Ui.SAGE }
    private val dimPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#2A3027") }
    private val rect = RectF()

    fun setLitDays(days: Int) {
        litDays = days.coerceIn(0, totalDays)
        invalidate()
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val w = MeasureSpec.getSize(widthMeasureSpec)
        val rows = (totalDays + cols - 1) / cols
        val gap = Ui.dpf(context, 2.5f)
        val cell = if (w > 0) ((w - gap * (cols - 1)) / cols).coerceAtLeast(3f) else Ui.dpf(context, 6f)
        val h = (rows * cell + (rows - 1) * gap).roundToInt()
        setMeasuredDimension(w, h)
    }

    override fun onDraw(canvas: Canvas) {
        val w = width.toFloat()
        if (w <= 0f) return
        val gap = Ui.dpf(context, 2.5f)
        val cell = ((w - gap * (cols - 1)) / cols).coerceAtLeast(2f)
        val rad = cell * 0.24f

        for (i in 0 until totalDays) {
            val r = i / cols
            val c = i % cols
            val left = c * (cell + gap)
            val top = r * (cell + gap)
            rect.set(left, top, left + cell, top + cell)
            canvas.drawRoundRect(rect, rad, rad, if (i < litDays) litPaint else dimPaint)
        }
    }
}

class StreakBarView(context: Context, private val filled: Int) : View(context) {
    private val days = 7
    private val onPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Ui.SAGE }
    private val offPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#262B23") }
    private val rect = RectF()

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        setMeasuredDimension(MeasureSpec.getSize(widthMeasureSpec), Ui.dp(context, 10))
    }

    override fun onDraw(canvas: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f) return
        val gap = Ui.dpf(context, 6f)
        val cellW = (w - gap * (days - 1)) / days
        val rad = h * 0.45f
        val clamped = filled.coerceIn(0, days)

        for (i in 0 until days) {
            val left = i * (cellW + gap)
            rect.set(left, 0f, left + cellW, h)
            canvas.drawRoundRect(rect, rad, rad, if (i < clamped) onPaint else offPaint)
        }
    }
}

class WrapLayout(
    context: Context,
    private val hGapPx: Int,
    private val vGapPx: Int
) : ViewGroup(context) {

    private val rowViews = mutableListOf<MutableList<View>>()
    private val rowWidths = mutableListOf<Int>()
    private val rowHeights = mutableListOf<Int>()

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val maxWidth = MeasureSpec.getSize(widthMeasureSpec) - paddingLeft - paddingRight
        var currentRowWidth = 0
        var currentRowHeight = 0
        var totalHeight = paddingTop + paddingBottom

        for (i in 0 until childCount) {
            val child = getChildAt(i)
            if (child.visibility == GONE) continue
            measureChild(child, widthMeasureSpec, heightMeasureSpec)
            val cw = child.measuredWidth
            val ch = child.measuredHeight

            val needed = if (currentRowWidth == 0) cw else currentRowWidth + hGapPx + cw
            if (currentRowWidth > 0 && needed > maxWidth) {
                totalHeight += currentRowHeight + vGapPx
                currentRowWidth = cw
                currentRowHeight = ch
            } else {
                currentRowWidth = needed
                currentRowHeight = maxOf(currentRowHeight, ch)
            }
        }
        totalHeight += currentRowHeight
        setMeasuredDimension(MeasureSpec.getSize(widthMeasureSpec), totalHeight)
    }

    override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
        rowViews.clear()
        rowWidths.clear()
        rowHeights.clear()

        val availWidth = (r - l) - paddingLeft - paddingRight
        var row = mutableListOf<View>()
        var rw = 0
        var rh = 0

        for (i in 0 until childCount) {
            val child = getChildAt(i)
            if (child.visibility == GONE) continue
            val cw = child.measuredWidth
            val ch = child.measuredHeight
            val needed = if (row.isEmpty()) cw else rw + hGapPx + cw
            if (row.isNotEmpty() && needed > availWidth) {
                rowViews.add(row)
                rowWidths.add(rw)
                rowHeights.add(rh)
                row = mutableListOf(child)
                rw = cw
                rh = ch
            } else {
                row.add(child)
                rw = needed
                rh = maxOf(rh, ch)
            }
        }
        if (row.isNotEmpty()) {
            rowViews.add(row)
            rowWidths.add(rw)
            rowHeights.add(rh)
        }

        var y = paddingTop
        for (ri in rowViews.indices) {
            val rv = rowViews[ri]
            var x = paddingLeft + ((availWidth - rowWidths[ri]) / 2).coerceAtLeast(0)
            for (child in rv) {
                val cw = child.measuredWidth
                val ch = child.measuredHeight
                child.layout(x, y, x + cw, y + ch)
                x += cw + hGapPx
            }
            y += rowHeights[ri] + vGapPx
        }
    }
}
