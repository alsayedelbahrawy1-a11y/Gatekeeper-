package com.alsayed.gatekeeper

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.drawable.Drawable
import android.view.Gravity
import android.view.View
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

/**
 * خريطة حرارية لآخر 90 يوم بنفس لغة DayGridView الهادية.
 */
class ActivityHeatmapView(
    context: Context,
    private val days: List<DayStats>,
    private val goalMinutes: Int
) : View(context) {

    private val cols = 15
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val todayStroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = Ui.dpf(context, 1.2f)
        color = if (Ui.isLight) Ui.TEXT else Ui.CREAM
    }
    private val rect = RectF()

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val w = MeasureSpec.getSize(widthMeasureSpec)
        val count = days.size.coerceAtLeast(1)
        val rows = (count + cols - 1) / cols
        val gap = Ui.dpf(context, 4f)
        val cell = if (w > 0) ((w - gap * (cols - 1)) / cols).coerceAtLeast(6f) else Ui.dpf(context, 12f)
        val h = (rows * cell + (rows - 1) * gap).roundToInt()
        setMeasuredDimension(w, h)
    }

    override fun onDraw(canvas: Canvas) {
        val w = width.toFloat()
        if (w <= 0f || days.isEmpty()) return
        val gap = Ui.dpf(context, 4f)
        val cell = ((w - gap * (cols - 1)) / cols).coerceAtLeast(4f)
        val rad = cell * 0.24f
        val safeGoal = goalMinutes.coerceAtLeast(30).toFloat()

        for (i in days.indices) {
            val d = days[i]
            val r = i / cols
            val c = i % cols
            val left = c * (cell + gap)
            val top = r * (cell + gap)
            rect.set(left, top, left + cell, top + cell)

            val ratio = d.focusMinutes / safeGoal
            todayStroke.color = if (Ui.isLight) Ui.TEXT else Ui.CREAM
            paint.color = if (Ui.isLight) {
                when {
                    d.focusMinutes <= 0 -> Color.parseColor("#E3DEC9")
                    ratio < 0.25f -> Color.parseColor("#C7D8BC")
                    ratio < 0.55f -> Color.parseColor("#92B77E")
                    ratio < 0.90f -> Color.parseColor("#5E8A44")
                    else -> Color.parseColor("#3D632B")
                }
            } else {
                when {
                    d.focusMinutes <= 0 -> Color.parseColor("#242A21")
                    ratio < 0.25f -> Color.parseColor("#3E5035")
                    ratio < 0.55f -> Color.parseColor("#5F7C49")
                    ratio < 0.90f -> Ui.GREEN
                    else -> Ui.SAGE
                }
            }
            canvas.drawRoundRect(rect, rad, rad, paint)
            if (i == days.lastIndex) {
                canvas.drawRoundRect(rect, rad, rad, todayStroke)
            }
        }
    }
}

class DailyRhythmWaveView(
    context: Context,
    focusByHour: IntArray,
    driftByHour: IntArray
) : View(context) {

    private val focusSeries = smoothCircular(focusByHour)
    private val driftSeries = smoothCircular(driftByHour)
    private val hasFocus = focusByHour.any { it > 0 }
    private val hasDrift = driftByHour.any { it > 0 }

    private val gridPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        strokeWidth = Ui.dpf(context, 0.75f)
    }
    private val focusLinePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = Ui.dpf(context, 2.1f)
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val driftLinePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = Ui.dpf(context, 1.85f)
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val haloPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val axisPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply {
        typeface = Ui.MONO
        textSize = Ui.dpf(context, 9.5f)
    }
    private val legendPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply {
        typeface = Ui.SANS_MEDIUM
        textSize = Ui.dpf(context, 10.5f)
    }
    private val legendMonoPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply {
        typeface = Ui.MONO
        textSize = Ui.dpf(context, 9.0f)
        textAlign = Paint.Align.RIGHT
    }
    private val strokePath = Path()
    private val fillPath = Path()

    private fun smoothCircular(raw: IntArray): FloatArray {
        val cur = FloatArray(24) { if (it < raw.size) raw[it].toFloat() else 0f }
        val tmp = FloatArray(24)
        repeat(2) {
            for (h in 0 until 24) {
                val prev = cur[(h + 23) % 24]
                val next = cur[(h + 1) % 24]
                tmp[h] = prev * 0.22f + cur[h] * 0.56f + next * 0.22f
            }
            for (h in 0 until 24) cur[h] = tmp[h]
        }
        return cur
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val w = MeasureSpec.getSize(widthMeasureSpec)
        setMeasuredDimension(w, Ui.dp(context, 130))
    }

    private fun drawSmoothWave(
        canvas: Canvas,
        values: FloatArray,
        maxVal: Float,
        left: Float,
        right: Float,
        top: Float,
        bottom: Float,
        color: Int,
        linePaint: Paint,
        drawPeakDot: Boolean
    ) {
        val w = right - left
        val h = bottom - top
        val xs = FloatArray(24)
        val ys = FloatArray(24)
        var peakIdx = 0
        for (i in 0 until 24) {
            xs[i] = left + (i / 23f) * w
            val norm = (values[i] / maxVal).coerceIn(0f, 1f)
            ys[i] = bottom - norm * h
            if (values[i] > values[peakIdx]) peakIdx = i
        }

        strokePath.reset()
        strokePath.moveTo(xs[0], ys[0])
        for (i in 0 until 23) {
            val cx = (xs[i] + xs[i + 1]) * 0.5f
            strokePath.cubicTo(cx, ys[i], cx, ys[i + 1], xs[i + 1], ys[i + 1])
        }

        fillPath.reset()
        fillPath.addPath(strokePath)
        fillPath.lineTo(right, bottom)
        fillPath.lineTo(left, bottom)
        fillPath.close()

        fillPaint.shader = LinearGradient(
            0f, top, 0f, bottom,
            intArrayOf(
                Color.argb(66, Color.red(color), Color.green(color), Color.blue(color)),
                Color.argb(0, Color.red(color), Color.green(color), Color.blue(color))
            ),
            null,
            Shader.TileMode.CLAMP
        )
        canvas.drawPath(fillPath, fillPaint)
        fillPaint.shader = null

        linePaint.color = color
        canvas.drawPath(strokePath, linePaint)

        if (drawPeakDot && values[peakIdx] > 0.01f) {
            haloPaint.color = Color.argb(56, Color.red(color), Color.green(color), Color.blue(color))
            canvas.drawCircle(xs[peakIdx], ys[peakIdx], Ui.dpf(context, 7.5f), haloPaint)
            dotPaint.color = color
            canvas.drawCircle(xs[peakIdx], ys[peakIdx], Ui.dpf(context, 3.2f), dotPaint)
        }
    }

    override fun onDraw(canvas: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return

        val padL = Ui.dpf(context, 4f)
        val padR = Ui.dpf(context, 4f)
        val legendBaseline = Ui.dpf(context, 12f)
        val dotR = Ui.dpf(context, 3.2f)
        val dotCy = legendBaseline - Ui.dpf(context, 3.3f)

        legendPaint.color = Ui.MUTED
        legendPaint.textAlign = Paint.Align.LEFT
        dotPaint.color = Ui.SAGE
        canvas.drawCircle(padL + dotR, dotCy, dotR, dotPaint)
        val focusLabelX = padL + dotR * 2f + Ui.dpf(context, 5f)
        canvas.drawText("Focus", focusLabelX, legendBaseline, legendPaint)

        val driftDotX = focusLabelX + legendPaint.measureText("Focus") + Ui.dpf(context, 14f)
        dotPaint.color = Ui.RED
        canvas.drawCircle(driftDotX + dotR, dotCy, dotR, dotPaint)
        canvas.drawText("Drift", driftDotX + dotR * 2f + Ui.dpf(context, 5f), legendBaseline, legendPaint)

        legendMonoPaint.color = Ui.DIM
        canvas.drawText("24h rhythm", w - padR, legendBaseline, legendMonoPaint)

        val top = Ui.dpf(context, 26f)
        val bottom = h - Ui.dpf(context, 24f)

        gridPaint.color = Ui.LINE_STRONG
        canvas.drawLine(padL, bottom, w - padR, bottom, gridPaint)
        gridPaint.color = Ui.LINE
        val midY = top + (bottom - top) * 0.5f
        canvas.drawLine(padL, midY, w - padR, midY, gridPaint)

        val axisLabels = listOf(0 to "00", 6 to "06", 12 to "12", 18 to "18", 23 to "23")
        axisPaint.color = Ui.DIM
        for ((idx, label) in axisLabels) {
            val x = padL + (idx / 23f) * (w - padL - padR)
            if (idx in listOf(6, 12, 18)) {
                canvas.drawLine(x, top, x, bottom, gridPaint)
            }
            axisPaint.textAlign = when (idx) {
                0 -> Paint.Align.LEFT
                23 -> Paint.Align.RIGHT
                else -> Paint.Align.CENTER
            }
            canvas.drawText(label, x, h - Ui.dpf(context, 7f), axisPaint)
        }

        if (hasFocus) {
            val maxFocus = (focusSeries.maxOrNull() ?: 1f).coerceAtLeast(30f)
            drawSmoothWave(canvas, focusSeries, maxFocus, padL, w - padR, top, bottom, Ui.SAGE, focusLinePaint, true)
        }
        if (hasDrift) {
            val maxDrift = (driftSeries.maxOrNull() ?: 1f).coerceAtLeast(4f)
            drawSmoothWave(canvas, driftSeries, maxDrift, padL, w - padR, top, bottom, Ui.RED, driftLinePaint, true)
        }
        if (!hasFocus && !hasDrift) {
            val idleWave = FloatArray(24) { i ->
                (0.28f + 0.14f * kotlin.math.sin(i * 0.55)).toFloat()
            }
            drawSmoothWave(canvas, idleWave, 1f, padL, w - padR, top, bottom, Ui.LINE_STRONG, driftLinePaint, false)
        }
    }
}

object StatsSubViews {

    private fun newDetailScroll(ctx: Context): Pair<ScrollView, LinearLayout> {
        val scroll = ScrollView(ctx).apply {
            isVerticalScrollBarEnabled = false
        }
        val body = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = View.LAYOUT_DIRECTION_LTR
            setPadding(
                Ui.dp(ctx, 20),
                Ui.dp(ctx, 14),
                Ui.dp(ctx, 20),
                Ui.dp(ctx, 108)
            )
        }
        scroll.addView(body)
        return scroll to body
    }

    private fun cardLp(ctx: Context, bottomDp: Int = 14): LinearLayout.LayoutParams {
        return LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { bottomMargin = Ui.dp(ctx, bottomDp) }
    }

    /** هيدر موحّد بسهم رجوع واضح فوق على الشمال. */
    private fun backHeader(ctx: Context, title: String, subtitle: String? = null, onBack: () -> Unit): LinearLayout {
        val arrowIcon = VectorIconView(ctx, IconKind.ARROW_RIGHT, Ui.TEXT, strokeDp = 2.0f).apply {
            rotation = 180f
        }
        val backBtn = android.widget.FrameLayout(ctx).apply {
            background = Ui.roundRect(
                Ui.SURFACE_2,
                Ui.dpf(ctx, 20f),
                Ui.LINE,
                Ui.dp(ctx, 1).coerceAtLeast(1)
            )
            isClickable = true
            isFocusable = true
            addView(arrowIcon, android.widget.FrameLayout.LayoutParams(Ui.dp(ctx, 17), Ui.dp(ctx, 17), Gravity.CENTER))
            setOnClickListener {
                IconAnim.tapBounce(this)
                onBack()
            }
        }

        val titleCol = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(Ui.dp(ctx, 12), 0, 0, 0)
            addView(Ui.singleLineEllipsize(TextView(ctx).apply {
                text = title
                typeface = Ui.SERIF
                textSize = 25f
                setTextColor(Ui.TEXT)
            }))
            if (!subtitle.isNullOrBlank()) {
                addView(Ui.singleLineEllipsize(TextView(ctx).apply {
                    text = subtitle
                    typeface = Ui.SANS
                    textSize = 11.5f
                    setTextColor(Ui.MUTED)
                }))
            }
        }

        return LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, 0, 0, Ui.dp(ctx, 16))
            addView(backBtn, LinearLayout.LayoutParams(Ui.dp(ctx, 40), Ui.dp(ctx, 40)))
            addView(titleCol, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        }
    }

    private fun statTile(ctx: Context, value: String, label: String, color: Int): LinearLayout {
        return LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            background = Ui.cardBg(ctx, Ui.SURFACE, 18)
            setPadding(Ui.dp(ctx, 16), Ui.dp(ctx, 14), Ui.dp(ctx, 16), Ui.dp(ctx, 14))
            addView(Ui.noBreak(TextView(ctx).apply {
                text = value
                typeface = Ui.SERIF
                textSize = 26f
                setTextColor(color)
            }))
            addView(Ui.noBreak(TextView(ctx).apply {
                text = label
                typeface = Ui.SANS
                textSize = 11.5f
                setTextColor(Ui.MUTED)
                setPadding(0, Ui.dp(ctx, 4), 0, 0)
            }))
        }
    }

    private fun formatDateNice(dateStr: String): String {
        val todayStr = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
        if (dateStr == todayStr) return "Today"
        return try {
            val d = SimpleDateFormat("yyyy-MM-dd", Locale.US).parse(dateStr) ?: return dateStr
            SimpleDateFormat("EEE, MMM d", Locale.US).format(d)
        } catch (_: Throwable) {
            dateStr
        }
    }

    private fun formatTimeNice(ts: Long): String {
        return try {
            SimpleDateFormat("MMM d \u00B7 h:mm a", Locale.US).format(Date(ts))
        } catch (_: Throwable) {
            ""
        }
    }

    /** المستوى 2: شاشة Lifetime + خريطة 90 يوم + سجل المهام والجلسات اليومية + رابط Receipt لكل يوم. */
    fun buildLifetimeDetailView(
        ctx: Context,
        lifetime: LifetimeStats,
        gridDays: List<DayStats>,
        goalMinutes: Int,
        sessions: List<SessionEntry>,
        tasksByDate: List<Pair<String, List<TaskSummary>>>,
        onBack: () -> Unit,
        onOpenReceipt: (String) -> Unit = {}
    ): View {
        val (scroll, body) = newDetailScroll(ctx)
        body.addView(backHeader(ctx, "Activity & History", "All-time progress & daily log", onBack))

        body.addView(LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            addView(statTile(ctx, Ui.formatDuration(lifetime.totalFocusMinutes), "Total focus", Ui.SAGE),
                LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply { marginEnd = Ui.dp(ctx, 6) })
            addView(statTile(ctx, "${lifetime.bestStreak}d", "Best streak", Ui.AMBER),
                LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply { marginStart = Ui.dp(ctx, 6) })
        }, cardLp(ctx, 10))

        body.addView(LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            addView(statTile(ctx, lifetime.totalSessions.toString(), "Sessions logged", Ui.TEXT),
                LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply { marginEnd = Ui.dp(ctx, 6) })
            addView(statTile(ctx, lifetime.activeDays.toString(), "Active days", Ui.TEXT),
                LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply { marginStart = Ui.dp(ctx, 6) })
        }, cardLp(ctx, 14))

        // خريطة 90 يوم.
        body.addView(LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            background = Ui.cardBg(ctx, Ui.SURFACE, 22)
            setPadding(Ui.dp(ctx, 18), Ui.dp(ctx, 16), Ui.dp(ctx, 18), Ui.dp(ctx, 16))
            addView(LinearLayout(ctx).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(0, 0, 0, Ui.dp(ctx, 12))
                addView(Ui.capsLabel(ctx, "Last 90 Days", Ui.MUTED), LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
                addView(Ui.noBreak(TextView(ctx).apply {
                    text = "Goal ${Ui.formatDuration(goalMinutes)}"
                    typeface = Ui.SANS
                    textSize = 11f
                    setTextColor(Ui.DIM)
                }))
            })
            addView(ActivityHeatmapView(ctx, gridDays, goalMinutes),
                LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))
        }, cardLp(ctx, 14))

        // سجل المهام والجلسات مجمّع حسب اليوم.
        val sessionsByDate = sessions.groupBy { it.date }
        val allDates = (tasksByDate.map { it.first } + sessionsByDate.keys)
            .distinct()
            .sortedDescending()
            .take(60)

        val logCard = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            background = Ui.cardBg(ctx, Ui.SURFACE, 22)
            setPadding(Ui.dp(ctx, 18), Ui.dp(ctx, 16), Ui.dp(ctx, 18), Ui.dp(ctx, 16))
            addView(Ui.capsLabel(ctx, "Tasks & Sessions", Ui.MUTED).apply {
                setPadding(0, 0, 0, Ui.dp(ctx, 8))
            })
        }

        if (allDates.isEmpty()) {
            logCard.addView(TextView(ctx).apply {
                text = "No completed or partial sessions logged yet."
                typeface = Ui.SANS
                textSize = 13f
                setTextColor(Ui.DIM)
                setPadding(0, Ui.dp(ctx, 10), 0, Ui.dp(ctx, 8))
            })
        } else {
            val taskMap = tasksByDate.toMap()
            allDates.forEachIndexed { dateIdx, date ->
                if (dateIdx > 0) logCard.addView(Ui.divider(ctx, 12))
                logCard.addView(LinearLayout(ctx).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    setPadding(0, Ui.dp(ctx, 2), 0, Ui.dp(ctx, 6))
                    addView(Ui.noBreak(TextView(ctx).apply {
                        text = formatDateNice(date)
                        typeface = Ui.SANS_MEDIUM
                        textSize = 12.5f
                        setTextColor(Ui.SAGE)
                    }), LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
                    addView(Ui.noBreak(TextView(ctx).apply {
                        text = "Receipt"
                        typeface = Ui.SANS_MEDIUM
                        textSize = 11f
                        setTextColor(Ui.MUTED)
                        background = Ui.roundRect(Ui.SURFACE_2, Ui.dpf(ctx, 99f), Ui.LINE, Ui.dp(ctx, 1).coerceAtLeast(1))
                        setPadding(Ui.dp(ctx, 10), Ui.dp(ctx, 3), Ui.dp(ctx, 10), Ui.dp(ctx, 3))
                        isClickable = true
                        isFocusable = true
                        setOnClickListener {
                            IconAnim.tapBounce(this)
                            onOpenReceipt(date)
                        }
                    }))
                })

                val dayTasks = taskMap[date].orEmpty()
                for (t in dayTasks) {
                    val blocksLbl = if (t.sessionCount == 1) "1 block" else "${t.sessionCount} blocks"
                    val partialLbl = if (t.partialCount > 0) " \u00B7 Partial" else ""
                    logCard.addView(LinearLayout(ctx).apply {
                        orientation = LinearLayout.HORIZONTAL
                        gravity = Gravity.CENTER_VERTICAL
                        setPadding(0, Ui.dp(ctx, 5), 0, Ui.dp(ctx, 5))
                        addView(LinearLayout(ctx).apply {
                            orientation = LinearLayout.VERTICAL
                            addView(TextView(ctx).apply {
                                text = t.task
                                typeface = Ui.SANS_MEDIUM
                                textSize = 13.5f
                                setTextColor(Ui.TEXT)
                                Ui.applySmartDirection(this, t.task)
                            })
                            addView(Ui.noBreak(TextView(ctx).apply {
                                text = "${Ui.formatDuration(t.totalMinutes)} \u00B7 $blocksLbl$partialLbl"
                                typeface = Ui.SANS
                                textSize = 11.5f
                                setTextColor(Ui.MUTED)
                            }))
                        }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                            marginEnd = Ui.dp(ctx, 8)
                        })
                        addView(Ui.noBreak(TextView(ctx).apply {
                            text = if (t.done) "Done \u2713" else "In progress"
                            typeface = Ui.SANS_MEDIUM
                            textSize = 11f
                            setTextColor(if (t.done) Ui.GREEN else Ui.MUTED)
                            background = Ui.roundRect(
                                if (t.done) (if (Ui.isLight) Ui.SAGE_SOFT else Color.parseColor("#1A2719")) else Ui.SURFACE_2,
                                Ui.dpf(ctx, 99f),
                                if (t.done) (if (Ui.isLight) Ui.SAGE_BORDER else Color.parseColor("#2C3F28")) else Ui.LINE,
                                Ui.dp(ctx, 1).coerceAtLeast(1)
                            )
                            setPadding(Ui.dp(ctx, 9), Ui.dp(ctx, 4), Ui.dp(ctx, 9), Ui.dp(ctx, 4))
                        }))
                    })
                }

                // الجلسات اللي من غير تاسك مسمّى.
                val untitled = sessionsByDate[date].orEmpty().filter { it.task.isBlank() }
                for (s in untitled) {
                    val label = if (s.partial) "Focus session \u00B7 Partial" else "Focus session"
                    logCard.addView(LinearLayout(ctx).apply {
                        orientation = LinearLayout.HORIZONTAL
                        gravity = Gravity.CENTER_VERTICAL
                        setPadding(0, Ui.dp(ctx, 4), 0, Ui.dp(ctx, 4))
                        addView(Ui.noBreak(TextView(ctx).apply {
                            text = label
                            typeface = Ui.SANS
                            textSize = 13f
                            setTextColor(Ui.MUTED)
                        }), LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
                        addView(Ui.noBreak(TextView(ctx).apply {
                            text = Ui.formatDuration(s.minutes)
                            typeface = Ui.SANS_MEDIUM
                            textSize = 12f
                            setTextColor(Ui.TEXT)
                        }))
                    })
                }
            }
        }
        body.addView(logCard, cardLp(ctx, 12))
        return scroll
    }

    /** المستوى 2: قايمة كل التطبيقات بأرقامها المختصرة. */
    fun buildAllAppsDetailView(
        ctx: Context,
        apps: List<AppSummary>,
        iconProvider: (String) -> Drawable?,
        onBack: () -> Unit,
        onOpenApp: (AppSummary) -> Unit
    ): View {
        val (scroll, body) = newDetailScroll(ctx)
        body.addView(backHeader(ctx, "All Apps", "${apps.size} tracked apps", onBack))

        val card = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            background = Ui.cardBg(ctx, Ui.SURFACE, 22)
            setPadding(Ui.dp(ctx, 16), Ui.dp(ctx, 8), Ui.dp(ctx, 16), Ui.dp(ctx, 8))
        }

        if (apps.isEmpty()) {
            card.addView(TextView(ctx).apply {
                text = "No blocked opens or check-ins recorded yet."
                typeface = Ui.SANS
                textSize = 13f
                setTextColor(Ui.DIM)
                gravity = Gravity.CENTER
                setPadding(0, Ui.dp(ctx, 22), 0, Ui.dp(ctx, 22))
            })
        } else {
            apps.forEachIndexed { idx, app ->
                if (idx > 0) card.addView(Ui.divider(ctx, 2))
                card.addView(appSummaryRow(ctx, app, iconProvider(app.pkg)) { onOpenApp(app) })
            }
        }

        body.addView(card, cardLp(ctx, 12))
        return scroll
    }

    fun appSummaryRow(
        ctx: Context,
        app: AppSummary,
        icon: Drawable?,
        maxHeldRatio: Float = -1f,
        onClick: () -> Unit
    ): LinearLayout {
        // الحجب والرفض مش حاجتين منفصلتين نجمعهما؛ كل محاولة بتتحسب مرة واحدة.
        val heldCount = maxOf(app.blocks, app.denials)
        return LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            isClickable = true
            isFocusable = true
            setPadding(0, Ui.dp(ctx, 10), 0, Ui.dp(ctx, 10))
            setOnClickListener {
                IconAnim.tapBounce(this)
                onClick()
            }
            addView(ImageView(ctx).apply {
                setImageDrawable(icon)
                scaleType = ImageView.ScaleType.FIT_CENTER
            }, LinearLayout.LayoutParams(Ui.dp(ctx, 34), Ui.dp(ctx, 34)).apply {
                marginEnd = Ui.dp(ctx, 12)
            })
            addView(LinearLayout(ctx).apply {
                orientation = LinearLayout.VERTICAL
                addView(Ui.singleLineEllipsize(TextView(ctx).apply {
                    text = app.appLabel
                    typeface = Ui.SANS_MEDIUM
                    textSize = 14f
                    setTextColor(Ui.TEXT)
                }))
                addView(Ui.singleLineEllipsize(TextView(ctx).apply {
                    text = "$heldCount held \u00B7 ${app.passes} passes (${Ui.formatDuration(app.passMinutes)})"
                    typeface = Ui.SANS
                    textSize = 11.5f
                    setTextColor(Ui.MUTED)
                }))
                if (maxHeldRatio >= 0f) {
                    val ratio = maxHeldRatio.coerceIn(0f, 1f)
                    val track = LinearLayout(ctx).apply {
                        orientation = LinearLayout.HORIZONTAL
                        background = Ui.roundRect(Ui.SURFACE_2, Ui.dpf(ctx, 2f))
                        clipToOutline = true
                        if (ratio > 0f) {
                            addView(
                                View(ctx).apply {
                                    setBackgroundColor(Color.argb(185, Color.red(Ui.RED), Color.green(Ui.RED), Color.blue(Ui.RED)))
                                },
                                LinearLayout.LayoutParams(0, Ui.dp(ctx, 3), ratio)
                            )
                        }
                        if (ratio < 1f) {
                            addView(
                                View(ctx),
                                LinearLayout.LayoutParams(0, Ui.dp(ctx, 3), 1f - ratio)
                            )
                        }
                    }
                    addView(track, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, Ui.dp(ctx, 3)).apply {
                        topMargin = Ui.dp(ctx, 5)
                    })
                }
            }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginEnd = Ui.dp(ctx, 8)
            })
            addView(
                VectorIconView(ctx, IconKind.CHEVRON_RIGHT, Ui.DIM, strokeDp = 2.0f),
                LinearLayout.LayoutParams(Ui.dp(ctx, 15), Ui.dp(ctx, 15))
            )
        }
    }

    /** المستوى 3: شاشة التطبيق الواحد بكل أرقامه وملخّص الختم وسجل الأعذار والردود كاملًا. */
    fun buildSingleAppDetailView(
        ctx: Context,
        appLabel: String,
        icon: Drawable?,
        summary: AppSummary?,
        checkIns: List<CheckInEntry>,
        onBack: () -> Unit
    ): View {
        val (scroll, body) = newDetailScroll(ctx)
        body.addView(backHeader(ctx, appLabel, null, onBack))

        body.addView(LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = Ui.cardBg(ctx, Ui.SURFACE, 20)
            setPadding(Ui.dp(ctx, 16), Ui.dp(ctx, 14), Ui.dp(ctx, 16), Ui.dp(ctx, 14))
            addView(ImageView(ctx).apply {
                setImageDrawable(icon)
                scaleType = ImageView.ScaleType.FIT_CENTER
            }, LinearLayout.LayoutParams(Ui.dp(ctx, 42), Ui.dp(ctx, 42)).apply {
                marginEnd = Ui.dp(ctx, 14)
            })
            addView(LinearLayout(ctx).apply {
                orientation = LinearLayout.VERTICAL
                addView(Ui.singleLineEllipsize(TextView(ctx).apply {
                    text = appLabel
                    typeface = Ui.SANS_MEDIUM
                    textSize = 15.5f
                    setTextColor(Ui.TEXT)
                }))
                val em = summary?.emergencyCount ?: 0
                addView(TextView(ctx).apply {
                    text = if (em > 0) "Emergency unlocks used: $em" else "Tracked on-device"
                    typeface = Ui.SANS
                    textSize = 12f
                    setTextColor(if (em > 0) Ui.AMBER else Ui.MUTED)
                })
            }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        }, cardLp(ctx, 12))

        val blocks = summary?.blocks ?: 0
        val denials = summary?.denials ?: 0
        val passes = summary?.passes ?: 0
        val passMin = summary?.passMinutes ?: 0

        body.addView(LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            addView(statTile(ctx, blocks.toString(), "Blocked opens", Ui.TEXT),
                LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply { marginEnd = Ui.dp(ctx, 6) })
            addView(statTile(ctx, denials.toString(), "Refusals", Ui.RED),
                LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply { marginStart = Ui.dp(ctx, 6) })
        }, cardLp(ctx, 10))

        body.addView(LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            addView(statTile(ctx, passes.toString(), "Passes granted", Ui.SAGE),
                LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply { marginEnd = Ui.dp(ctx, 6) })
            addView(statTile(ctx, Ui.formatDuration(passMin), "Time allowed", Ui.ALLOW),
                LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply { marginStart = Ui.dp(ctx, 6) })
        }, cardLp(ctx, 12))

        // ملخص Follow-through هادي بأعداد فعلية (من غير رقم/سكور عشان ميبقاش جيم).
        val stamped = checkIns.filter { it.decision == "YES" && !it.emergency && it.outcome.isNotBlank() }
        if (stamped.isNotEmpty()) {
            val doneCnt = stamped.count { it.outcome == HistoryStore.OUTCOME_DONE }
            val cutoffCnt = stamped.count { it.outcome == HistoryStore.OUTCOME_CUTOFF }
            val driftedCnt = stamped.count { it.outcome == HistoryStore.OUTCOME_DRIFTED }
            body.addView(LinearLayout(ctx).apply {
                orientation = LinearLayout.VERTICAL
                background = Ui.cardBg(ctx, Ui.SURFACE, 20)
                setPadding(Ui.dp(ctx, 18), Ui.dp(ctx, 14), Ui.dp(ctx, 18), Ui.dp(ctx, 14))
                addView(Ui.capsLabel(ctx, "Follow-Through", Ui.MUTED))
                addView(TextView(ctx).apply {
                    text = "$doneCnt Done \u00B7 $cutoffCnt Cutoff \u00B7 $driftedCnt Drifted"
                    typeface = Ui.SANS_MEDIUM
                    textSize = 13f
                    setTextColor(Ui.TEXT)
                    setPadding(0, Ui.dp(ctx, 6), 0, Ui.dp(ctx, 10))
                })
                val bar = LinearLayout(ctx).apply {
                    orientation = LinearLayout.HORIZONTAL
                    background = Ui.roundRect(if (Ui.isLight) Ui.SURFACE_3 else Color.parseColor("#242A21"), Ui.dpf(ctx, 4f))
                    clipToOutline = true
                }
                if (doneCnt > 0) {
                    bar.addView(View(ctx).apply { setBackgroundColor(Ui.GREEN) }, LinearLayout.LayoutParams(0, Ui.dp(ctx, 7), doneCnt.toFloat()))
                }
                if (cutoffCnt > 0) {
                    bar.addView(View(ctx).apply { setBackgroundColor(Ui.AMBER) }, LinearLayout.LayoutParams(0, Ui.dp(ctx, 7), cutoffCnt.toFloat()))
                }
                if (driftedCnt > 0) {
                    bar.addView(View(ctx).apply { setBackgroundColor(Ui.RED) }, LinearLayout.LayoutParams(0, Ui.dp(ctx, 7), driftedCnt.toFloat()))
                }
                addView(bar, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, Ui.dp(ctx, 7)))
            }, cardLp(ctx, 14))
        }

        val logCard = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            background = Ui.cardBg(ctx, Ui.SURFACE, 22)
            setPadding(Ui.dp(ctx, 18), Ui.dp(ctx, 16), Ui.dp(ctx, 18), Ui.dp(ctx, 16))
            addView(Ui.capsLabel(ctx, "Check-In Log (${checkIns.size})", Ui.MUTED).apply {
                setPadding(0, 0, 0, Ui.dp(ctx, 8))
            })
        }

        if (checkIns.isEmpty()) {
            logCard.addView(TextView(ctx).apply {
                text = "No reasons submitted for this app yet."
                typeface = Ui.SANS
                textSize = 13f
                setTextColor(Ui.DIM)
                setPadding(0, Ui.dp(ctx, 10), 0, Ui.dp(ctx, 8))
            })
        } else {
            checkIns.forEachIndexed { idx, entry ->
                if (idx > 0) logCard.addView(Ui.divider(ctx, 12))
                val isYes = entry.decision == "YES"
                val badgeText = when {
                    entry.emergency -> "Emergency \u00B7 ${entry.minutes}m"
                    isYes -> "Allowed \u00B7 ${entry.minutes}m"
                    else -> "Held"
                }
                val badgeColor = when {
                    entry.emergency -> Ui.AMBER
                    isYes -> Ui.GREEN
                    else -> Ui.RED
                }
                val badgeBg = when {
                    entry.emergency -> if (Ui.isLight) Ui.WARN_BG else Color.parseColor("#251F14")
                    isYes -> if (Ui.isLight) Ui.SAGE_SOFT else Color.parseColor("#1A2719")
                    else -> Ui.ERROR_BG
                }

                logCard.addView(LinearLayout(ctx).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    addView(Ui.noBreak(TextView(ctx).apply {
                        text = formatTimeNice(entry.timestamp)
                        typeface = Ui.SANS
                        textSize = 11.5f
                        setTextColor(Ui.DIM)
                    }), LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
                    if (isYes && !entry.emergency && entry.outcome.isNotBlank()) {
                        val (oTxt, oColor, oBg) = when (entry.outcome) {
                            HistoryStore.OUTCOME_DONE -> Triple("Done \u2713", Ui.GREEN, if (Ui.isLight) Ui.SAGE_SOFT else Color.parseColor("#1A2719"))
                            HistoryStore.OUTCOME_CUTOFF -> Triple("Cutoff", Ui.AMBER, if (Ui.isLight) Ui.WARN_BG else Color.parseColor("#251F14"))
                            else -> Triple("Drifted", Ui.RED, Ui.ERROR_BG)
                        }
                        addView(Ui.noBreak(TextView(ctx).apply {
                            text = oTxt
                            typeface = Ui.SANS_MEDIUM
                            textSize = 10.5f
                            setTextColor(oColor)
                            background = Ui.roundRect(oBg, Ui.dpf(ctx, 99f))
                            setPadding(Ui.dp(ctx, 8), Ui.dp(ctx, 3), Ui.dp(ctx, 8), Ui.dp(ctx, 3))
                        }), LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                            marginEnd = Ui.dp(ctx, 6)
                        })
                    }
                    addView(Ui.noBreak(TextView(ctx).apply {
                        text = badgeText
                        typeface = Ui.SANS_MEDIUM
                        textSize = 11f
                        setTextColor(badgeColor)
                        background = Ui.roundRect(badgeBg, Ui.dpf(ctx, 99f))
                        setPadding(Ui.dp(ctx, 9), Ui.dp(ctx, 3), Ui.dp(ctx, 9), Ui.dp(ctx, 3))
                    }))
                })

                if (entry.reason.isNotBlank()) {
                    logCard.addView(TextView(ctx).apply {
                        text = entry.reason
                        typeface = Ui.SANS_MEDIUM
                        textSize = 13.5f
                        setTextColor(Ui.TEXT)
                        setPadding(0, Ui.dp(ctx, 7), 0, 0)
                        Ui.applySmartDirection(this, entry.reason)
                    })
                }
                if (entry.reply.isNotBlank()) {
                    logCard.addView(TextView(ctx).apply {
                        text = entry.reply
                        typeface = Ui.SANS
                        textSize = 12.5f
                        setTextColor(Ui.MUTED)
                        setLineSpacing(Ui.dpf(ctx, 2f), 1.15f)
                        setPadding(0, Ui.dp(ctx, 4), 0, 0)
                        Ui.applySmartDirection(this, entry.reply)
                    })
                }
            }
        }
        body.addView(logCard, cardLp(ctx, 12))
        return scroll
    }
}
