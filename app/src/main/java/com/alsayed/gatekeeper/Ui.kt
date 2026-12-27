package com.alsayed.gatekeeper

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView

/**
 * نظام الشكل الجديد (1.8): أسطح داكنة قريبة من الأسود، كروت كريمي، خط سيريف
 * للعناوين والأرقام الكبيرة، وسانس للنص العادي. كله كود Kotlin، مفيش أي مكتبة.
 */
object Ui {

    const val BG = "#0B0D0A"
    const val SURFACE = "#141713"
    const val SURFACE_2 = "#1B1F19"
    const val LINE = "#272C24"
    const val TEXT = "#F2F1E8"
    const val MUTED = "#9BA194"
    const val DIM = "#6C7268"
    const val CREAM = "#F3EFE2"
    const val CREAM_2 = "#E7E1CF"
    const val INK = "#16180F"
    const val SAGE = "#C6D5B0"
    const val GREEN = "#8FB56A"
    const val AMBER = "#DDB06A"
    const val RED = "#D9756B"

    fun dp(c: Context, v: Int): Int = (v * c.resources.displayMetrics.density).toInt()

    fun col(hex: String): Int = Color.parseColor(hex)

    fun serif(bold: Boolean = false): Typeface =
        Typeface.create("serif", if (bold) Typeface.BOLD else Typeface.NORMAL)

    fun sans(medium: Boolean = false, bold: Boolean = false): Typeface =
        Typeface.create(
            if (medium) "sans-serif-medium" else "sans-serif",
            if (bold) Typeface.BOLD else Typeface.NORMAL
        )

    fun round(
        c: Context,
        fill: String,
        radiusDp: Int,
        stroke: String? = null,
        strokeDp: Int = 1
    ): GradientDrawable = GradientDrawable().apply {
        shape = GradientDrawable.RECTANGLE
        setColor(col(fill))
        cornerRadius = dp(c, radiusDp).toFloat()
        if (stroke != null) setStroke(dp(c, strokeDp), col(stroke))
    }

    fun verticalGradient(
        c: Context,
        top: String,
        bottom: String,
        radiusDp: Int,
        stroke: String? = null,
        strokeDp: Int = 1
    ): GradientDrawable = GradientDrawable().apply {
        shape = GradientDrawable.RECTANGLE
        orientation = GradientDrawable.Orientation.TOP_BOTTOM
        colors = intArrayOf(col(top), col(bottom))
        cornerRadius = dp(c, radiusDp).toFloat()
        if (stroke != null) setStroke(dp(c, strokeDp), col(stroke))
    }

    fun text(
        c: Context,
        value: CharSequence,
        sizeSp: Float,
        colorHex: String,
        serif: Boolean = false,
        medium: Boolean = false,
        bold: Boolean = false,
        gravity: Int = Gravity.START
    ): TextView = TextView(c).apply {
        text = value
        setTextColor(col(colorHex))
        setTextSize(TypedValue.COMPLEX_UNIT_SP, sizeSp)
        typeface = if (serif) Ui.serif(bold) else Ui.sans(medium, bold)
        this.gravity = gravity
    }

    /** حرف كبير متباعد (PASS / HOLD) زي الكروت في الريفيرنس. */
    fun caps(c: Context, value: String, colorHex: String, sizeSp: Float = 11f): TextView =
        text(c, value, sizeSp, colorHex, medium = true).apply {
            letterSpacing = 0.22f
        }

    fun button(
        c: Context,
        label: String,
        fg: String,
        fill: String,
        radiusDp: Int = 999,
        sizeSp: Float = 15f,
        stroke: String? = null,
        onClick: () -> Unit
    ): TextView = text(c, label, sizeSp, fg, medium = true, gravity = Gravity.CENTER).apply {
        background = round(c, fill, radiusDp, stroke)
        setPadding(dp(c, 18), dp(c, 15), dp(c, 18), dp(c, 15))
        isClickable = true
        isFocusable = true
        setOnClickListener { onClick() }
    }

    fun chip(
        c: Context,
        label: String,
        fg: String,
        fill: String,
        stroke: String? = null,
        sizeSp: Float = 14f,
        onClick: () -> Unit
    ): TextView = text(c, label, sizeSp, fg, medium = true, gravity = Gravity.CENTER).apply {
        background = round(c, fill, 999, stroke)
        setPadding(dp(c, 16), dp(c, 11), dp(c, 16), dp(c, 11))
        isClickable = true
        setOnClickListener { onClick() }
    }

    fun lp(
        width: Int,
        height: Int = LinearLayout.LayoutParams.WRAP_CONTENT,
        weight: Float = 0f,
        top: Int = 0,
        start: Int = 0,
        end: Int = 0,
        bottom: Int = 0
    ): LinearLayout.LayoutParams = LinearLayout.LayoutParams(width, height, weight).apply {
        topMargin = top
        marginStart = start
        marginEnd = end
        bottomMargin = bottom
    }

    fun fullTop(c: Context, topDp: Int = 0): LinearLayout.LayoutParams =
        LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = dp(c, topDp) }

    fun column(c: Context): LinearLayout = LinearLayout(c).apply {
        orientation = LinearLayout.VERTICAL
        layoutDirection = View.LAYOUT_DIRECTION_RTL
    }

    fun row(c: Context): LinearLayout = LinearLayout(c).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        layoutDirection = View.LAYOUT_DIRECTION_RTL
    }

    fun card(c: Context, fill: String = SURFACE, radiusDp: Int = 22, stroke: String? = LINE): LinearLayout =
        column(c).apply {
            background = round(c, fill, radiusDp, stroke)
            setPadding(dp(c, 18), dp(c, 18), dp(c, 18), dp(c, 18))
        }

    /** شريط تقدم رفيع زي أول شاشات الريفيرنس. */
    fun progressTrack(c: Context, fillHex: String): LinearLayout = LinearLayout(c).apply {
        orientation = LinearLayout.HORIZONTAL
        background = round(c, fillHex, 999)
    }

    fun setProgress(track: LinearLayout, fraction: Float) {
        val f = fraction.coerceIn(0f, 1f)
        track.removeAllViews()
        val filled = View(track.context).apply {
            background = round(track.context, Ui.TEXT, 999)
            alpha = 0.9f
        }
        val rest = View(track.context)
        track.addView(filled, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, f))
        track.addView(rest, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f - f))
    }
}

/**
 * العدّاد الدائري في شاشة «النهاردة»: دايرة رفيعة، نصف دايرة بيتعبّى من تحت لفوق
 * بقيمة التقدم، وخط رأسي في النص زي الريفيرنس.
 */
class RingMeterView(context: Context) : View(context) {

    var fraction: Float = 0f
        set(value) {
            field = value.coerceIn(0f, 1f)
            invalidate()
        }

    private val trackPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }
    private val arcPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }
    private val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val density = resources.displayMetrics.density
        val inset = 10f * density
        val radius = (minOf(width, height) / 2f) - inset
        if (radius <= 0f) return
        val cx = width / 2f
        val cy = height / 2f
        val rect = RectF(cx - radius, cy - radius, cx + radius, cy + radius)

        trackPaint.color = Ui.col(Ui.LINE)
        trackPaint.strokeWidth = 3f * density
        canvas.drawCircle(cx, cy, radius, trackPaint)

        arcPaint.color = Ui.col(Ui.SAGE)
        arcPaint.strokeWidth = 14f * density
        canvas.drawArc(rect, 90f, 180f * fraction, false, arcPaint)

        linePaint.color = Ui.col(Ui.LINE)
        linePaint.strokeWidth = 2f * density
        canvas.drawLine(cx, cy - radius, cx, cy + radius, linePaint)
    }
}
