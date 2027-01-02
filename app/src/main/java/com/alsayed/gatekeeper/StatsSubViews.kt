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
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * خريطة حرارية لآخر 90 يوم بنفس لغة DayGridView الهادية.
 */
class ActivityHeatmapView(
    context: Context,
    private val days: List<DayStats>,
    private val goalMinutes: Int,
    private val onSelectDay: ((DayStats) -> Unit)? = null
) : View(context) {

    private val cols = 15
    private var selectedIndex = days.lastIndex.coerceAtLeast(0)
    private val touchSlop = ViewConfiguration.get(context).scaledTouchSlop
    private var downX = 0f
    private var downY = 0f
    private var moved = false
    private var lastCell = 0f
    private var lastGap = 0f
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
        lastCell = cell
        lastGap = gap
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
            if (i == selectedIndex) {
                todayStroke.strokeWidth = Ui.dpf(context, 1.6f)
                canvas.drawRoundRect(rect, rad, rad, todayStroke)
            } else if (i == days.lastIndex) {
                todayStroke.strokeWidth = Ui.dpf(context, 0.9f)
                canvas.drawRoundRect(rect, rad, rad, todayStroke)
            }
        }
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (onSelectDay == null || days.isEmpty() || lastCell <= 0f) return super.onTouchEvent(event)
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = event.x
                downY = event.y
                moved = false
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                if (!moved && (abs(event.x - downX) > touchSlop || abs(event.y - downY) > touchSlop)) {
                    moved = true
                }
                return true
            }
            MotionEvent.ACTION_UP -> {
                if (!moved) {
                    val step = lastCell + lastGap
                    val col = (event.x / step).toInt()
                    val row = (event.y / step).toInt()
                    val idx = row * cols + col
                    if (col in 0 until cols && row >= 0 && idx in days.indices) {
                        selectedIndex = idx
                        invalidate()
                        performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                        performClick()
                        onSelectDay.invoke(days[idx])
                    }
                }
                return true
            }
        }
        return super.onTouchEvent(event)
    }

    override fun performClick(): Boolean = super.performClick()
}

class DayTimelineStripView(
    context: Context,
    private val events: List<TimelineEvent>
) : View(context) {
    private val trackPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val tickPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { strokeWidth = Ui.dpf(context, 0.7f) }
    private val passStroke = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = Ui.dpf(context, 1f) }
    private val lblPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = Ui.MONO; textSize = Ui.dpf(context, 9.5f) }
    private val rect = RectF()

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        setMeasuredDimension(MeasureSpec.getSize(widthMeasureSpec), Ui.dp(context, 34))
    }

    override fun onDraw(canvas: Canvas) {
        val w = width.toFloat()
        if (w <= 0f) return
        val top = 0f; val barH = Ui.dpf(context, 16f); val bot = top + barH
        trackPaint.color = Ui.SURFACE_3
        rect.set(0f, top, w, bot)
        canvas.drawRoundRect(rect, Ui.dpf(context, 4f), Ui.dpf(context, 4f), trackPaint)
        tickPaint.color = Ui.LINE_STRONG
        for (h in listOf(6, 12, 18)) {
            val x = (h / 24f) * w
            canvas.drawLine(x, top, x, bot, tickPaint)
        }
        passStroke.color = Ui.TEXT
        for (ev in events) {
            val x0 = (ev.startMin.coerceIn(0, 1440) / 1440f) * w
            val x1 = (ev.endMin.coerceIn(0, 1440) / 1440f) * w
            when (ev.kind) {
                "FOCUS" -> {
                    trackPaint.color = Ui.SAGE
                    rect.set(x0, top + Ui.dpf(context, 2f), maxOf(x1, x0 + Ui.dpf(context, 3f)), bot - Ui.dpf(context, 2f))
                    canvas.drawRoundRect(rect, Ui.dpf(context, 2f), Ui.dpf(context, 2f), trackPaint)
                }
                "HELD" -> {
                    trackPaint.color = Ui.ALLOW
                    canvas.drawRect(x0 - Ui.dpf(context, 0.9f), top, x0 + Ui.dpf(context, 0.9f), bot, trackPaint)
                }
                "PASS" -> {
                    trackPaint.color = Ui.SURFACE
                    rect.set(x0, top + Ui.dpf(context, 3f), maxOf(x1, x0 + Ui.dpf(context, 3f)), bot - Ui.dpf(context, 3f))
                    canvas.drawRect(rect, trackPaint)
                    canvas.drawRect(rect, passStroke)
                }
            }
        }
        lblPaint.color = Ui.DIM
        val ly = bot + Ui.dpf(context, 13f)
        lblPaint.textAlign = Paint.Align.LEFT; canvas.drawText("00", 0f, ly, lblPaint)
        lblPaint.textAlign = Paint.Align.CENTER; canvas.drawText("06", w * 0.25f, ly, lblPaint); canvas.drawText("12", w * 0.5f, ly, lblPaint); canvas.drawText("18", w * 0.75f, ly, lblPaint)
        lblPaint.textAlign = Paint.Align.RIGHT; canvas.drawText("24", w, ly, lblPaint)
    }
}

object StatsSubViews {

    private fun newDetailScroll(ctx: Context): Pair<ScrollView, LinearLayout> {
        val scroll = ScrollView(ctx).apply {
            isVerticalScrollBarEnabled = false
        }
        val padH = Ui.dimenPx(ctx, R.dimen.screen_pad_h)
        val body = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = View.LAYOUT_DIRECTION_LTR
            setPadding(
                padH,
                Ui.dp(ctx, 14),
                padH,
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
            addView(Ui.fitSingleLine(TextView(ctx).apply {
                text = value
                typeface = Ui.SERIF
                textSize = 26f
                setTextColor(color)
            }, 18, 26))
            addView(Ui.fitSingleLine(TextView(ctx).apply {
                text = label
                typeface = Ui.SANS
                textSize = 11.5f
                setTextColor(Ui.MUTED)
                setPadding(0, Ui.dp(ctx, 4), 0, 0)
            }, 9, 12))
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
            val pattern = if (Ui.use24HourClock) "MMM d \u00B7 HH:mm" else "MMM d \u00B7 h:mm a"
            SimpleDateFormat(pattern, Locale.US).format(Date(ts))
        } catch (_: Throwable) {
            ""
        }
    }

    /** المستوى 2: شاشة Lifetime + خريطة 90 يوم مع تفاصيل التاسكات والجلسات لليوم المختار فقط. */
    fun buildLifetimeDetailView(
        ctx: Context,
        lifetime: LifetimeStats,
        gridDays: List<DayStats>,
        goalMinutes: Int,
        sessions: List<SessionEntry>,
        tasksByDate: List<Pair<String, List<TaskSummary>>>,
        onBack: () -> Unit,
        calibration: CalibrationStats? = null,
        timelinesByDate: Map<String, List<TimelineEvent>> = emptyMap()
    ): View {
        val (scroll, body) = newDetailScroll(ctx)
        body.addView(backHeader(ctx, "Activity & History", "All-time progress & daily log", onBack))

        body.addView(LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            addView(statTile(ctx, Ui.formatDuration(lifetime.totalFocusMinutes), "Total focus", Ui.SAGE),
                LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply { marginEnd = Ui.dp(ctx, 6) })
            addView(statTile(ctx, "${lifetime.activeDays}", "Active days", Ui.SAGE),
                LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply { marginStart = Ui.dp(ctx, 6) })
        }, cardLp(ctx, 10))

        body.addView(LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            addView(statTile(ctx, lifetime.totalSessions.toString(), "Sessions logged", Ui.TEXT),
                LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply { marginEnd = Ui.dp(ctx, 6) })
            addView(statTile(ctx, "${lifetime.bestStreak}d", "Best streak", Ui.TEXT),
                LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply { marginStart = Ui.dp(ctx, 6) })
        }, cardLp(ctx, 14))

        if (calibration != null && (calibration.completedCount + calibration.partialCount) > 0) {
            val total = calibration.completedCount + calibration.partialCount
            val compFrac = calibration.completedCount.toFloat() / total.toFloat()
            body.addView(LinearLayout(ctx).apply {
                orientation = LinearLayout.VERTICAL
                background = Ui.cardBg(ctx, Ui.SURFACE, 16)
                setPadding(Ui.dp(ctx, 16), Ui.dp(ctx, 13), Ui.dp(ctx, 16), Ui.dp(ctx, 13))
                addView(Ui.capsLabel(ctx, "Calibration \u00B7 30d", Ui.MUTED, 9.5f))
                addView(TextView(ctx).apply {
                    text = "${calibration.completedCount} completed \u00B7 ${calibration.partialCount} partial \u00B7 Avg planned ${calibration.avgPlannedMin}m vs actual ${calibration.avgActualMin}m"
                    typeface = Ui.SANS_MEDIUM
                    textSize = 12f
                    setTextColor(Ui.TEXT)
                    setPadding(0, Ui.dp(ctx, 6), 0, Ui.dp(ctx, 8))
                })
                val bar = LinearLayout(ctx).apply {
                    orientation = LinearLayout.HORIZONTAL
                    background = Ui.roundRect(Ui.SURFACE_2, Ui.dpf(ctx, 4f))
                    clipToOutline = true
                    if (compFrac > 0f) addView(View(ctx).apply { setBackgroundColor(Ui.SAGE) }, LinearLayout.LayoutParams(0, Ui.dp(ctx, 6), compFrac))
                    if (compFrac < 1f) addView(View(ctx).apply { setBackgroundColor(Ui.ALLOW) }, LinearLayout.LayoutParams(0, Ui.dp(ctx, 6), 1f - compFrac))
                }
                addView(bar, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, Ui.dp(ctx, 6)))
            }, cardLp(ctx, 12))
        }

        // خريطة 90 يوم.
        val taskMap = tasksByDate.toMap()
        val sessionsByDate = sessions.groupBy { it.date }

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
            val hmInfoTv = Ui.singleLineEllipsize(TextView(ctx).apply {
                typeface = Ui.SANS_MEDIUM
                textSize = 11.5f
                setTextColor(Ui.MUTED)
            })
            val dayTasksHost = LinearLayout(ctx).apply {
                orientation = LinearLayout.VERTICAL
            }
            fun bindSelectedDay(d: DayStats?) {
                dayTasksHost.removeAllViews()
                val hasData = d != null && (d.focusMinutes > 0 || d.passMinutes > 0 || d.blocks > 0 || d.passes > 0)
                if (d == null) {
                    hmInfoTv.text = "No days recorded yet."
                    return
                } else if (!hasData) {
                    hmInfoTv.text = "${formatDateNice(d.date)} \u00B7 no sessions"
                } else {
                    hmInfoTv.text = "${formatDateNice(d.date)} \u00B7 ${Ui.formatDuration(d.focusMinutes)} \u00B7 ${d.blocks} held \u00B7 ${Ui.formatDuration(d.passMinutes)} allowed"
                }
                val dayTimeline = timelinesByDate[d.date].orEmpty()
                if (dayTimeline.isNotEmpty()) {
                    dayTasksHost.addView(Ui.divider(ctx, 8))
                    dayTasksHost.addView(DayTimelineStripView(ctx, dayTimeline), LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))
                }
                val dayTasks = taskMap[d.date].orEmpty()
                val untitled = sessionsByDate[d.date].orEmpty().filter { it.task.isBlank() }
                if (dayTasks.isEmpty() && untitled.isEmpty()) return
                dayTasksHost.addView(Ui.divider(ctx, 8))
                for (t in dayTasks) {
                    val blocksLbl = if (t.sessionCount == 1) "1 block" else "${t.sessionCount} blocks"
                    val partialLbl = if (t.partialCount > 0) " \u00B7 Partial" else ""
                    dayTasksHost.addView(LinearLayout(ctx).apply {
                        orientation = LinearLayout.HORIZONTAL
                        gravity = Gravity.CENTER_VERTICAL
                        setPadding(0, Ui.dp(ctx, 4), 0, Ui.dp(ctx, 4))
                        addView(LinearLayout(ctx).apply {
                            orientation = LinearLayout.VERTICAL
                            addView(TextView(ctx).apply {
                                text = t.task
                                typeface = Ui.SANS_MEDIUM
                                textSize = 12.5f
                                setTextColor(Ui.TEXT)
                                Ui.applySmartDirection(this, t.task)
                            })
                            addView(Ui.noBreak(TextView(ctx).apply {
                                text = "${Ui.formatDuration(t.totalMinutes)} \u00B7 $blocksLbl$partialLbl"
                                typeface = Ui.SANS
                                textSize = 11f
                                setTextColor(Ui.MUTED)
                            }))
                        }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                            marginEnd = Ui.dp(ctx, 8)
                        })
                        addView(Ui.noBreak(TextView(ctx).apply {
                            text = if (t.done) "Done \u2713" else "In progress"
                            typeface = Ui.SANS_MEDIUM
                            textSize = 10.5f
                            setTextColor(if (t.done) Ui.GREEN else Ui.MUTED)
                            background = Ui.roundRect(
                                if (t.done) (if (Ui.isLight) Ui.SAGE_SOFT else Color.parseColor("#1A2719")) else Ui.SURFACE,
                                Ui.dpf(ctx, 99f),
                                if (t.done) (if (Ui.isLight) Ui.SAGE_BORDER else Color.parseColor("#2C3F28")) else Ui.LINE,
                                Ui.dp(ctx, 1).coerceAtLeast(1)
                            )
                            setPadding(Ui.dp(ctx, 8), Ui.dp(ctx, 3), Ui.dp(ctx, 8), Ui.dp(ctx, 3))
                        }))
                    })
                }
                for (s in untitled) {
                    val label = if (s.partial) "Focus session \u00B7 Partial" else "Focus session"
                    dayTasksHost.addView(LinearLayout(ctx).apply {
                        orientation = LinearLayout.HORIZONTAL
                        gravity = Gravity.CENTER_VERTICAL
                        setPadding(0, Ui.dp(ctx, 3), 0, Ui.dp(ctx, 3))
                        addView(Ui.noBreak(TextView(ctx).apply {
                            text = label
                            typeface = Ui.SANS
                            textSize = 12f
                            setTextColor(Ui.MUTED)
                        }), LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
                        addView(Ui.noBreak(TextView(ctx).apply {
                            text = Ui.formatDuration(s.minutes)
                            typeface = Ui.SANS_MEDIUM
                            textSize = 11.5f
                            setTextColor(Ui.TEXT)
                        }))
                    })
                }
            }
            bindSelectedDay(gridDays.lastOrNull())
            addView(ActivityHeatmapView(ctx, gridDays, goalMinutes) { day -> bindSelectedDay(day) },
                LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))
            addView(LinearLayout(ctx).apply {
                orientation = LinearLayout.VERTICAL
                background = Ui.roundRect(Ui.SURFACE_2, Ui.dpf(ctx, 12f))
                setPadding(Ui.dp(ctx, 12), Ui.dp(ctx, 9), Ui.dp(ctx, 12), Ui.dp(ctx, 9))
                addView(hmInfoTv, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))
                addView(dayTasksHost)
            }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                topMargin = Ui.dp(ctx, 10)
            })
        }, cardLp(ctx, 12))
        return scroll
    }

    /** المستوى 2: قايمة كل التطبيقات بأرقامها المختصرة. */
    fun buildAllAppsDetailView(
        ctx: Context,
        apps: List<AppSummary>,
        iconProvider: (String) -> Drawable?,
        onBack: () -> Unit,
        onOpenApp: (AppSummary) -> Unit,
        is30dWindow: Boolean = false,
        onToggleWindow: (() -> Unit)? = null
    ): View {
        val (scroll, body) = newDetailScroll(ctx)
        body.addView(backHeader(ctx, "All Apps", "${apps.size} tracked apps", onBack))
        if (onToggleWindow != null) {
            val segWrap = LinearLayout(ctx).apply {
                orientation = LinearLayout.HORIZONTAL
                background = Ui.roundRect(Ui.SURFACE, Ui.dpf(ctx, 99f), Ui.LINE, Ui.dp(ctx, 1).coerceAtLeast(1))
                setPadding(Ui.dp(ctx, 3), Ui.dp(ctx, 3), Ui.dp(ctx, 3), Ui.dp(ctx, 3))
            }
            fun winPill(lbl: String, active: Boolean): TextView = Ui.noBreak(TextView(ctx).apply {
                text = lbl
                typeface = Ui.SANS_MEDIUM
                textSize = 11.5f
                setTextColor(if (active) Ui.TEXT else Ui.MUTED)
                background = if (active) Ui.roundRect(Ui.SURFACE_3, Ui.dpf(ctx, 99f)) else null
                setPadding(Ui.dp(ctx, 13), Ui.dp(ctx, 5), Ui.dp(ctx, 13), Ui.dp(ctx, 5))
                isClickable = !active
                if (!active) setOnClickListener { onToggleWindow?.invoke() }
            })
            segWrap.addView(winPill("Last 30d", is30dWindow))
            segWrap.addView(winPill("All time", !is30dWindow))
            body.addView(
                LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL; addView(segWrap) },
                cardLp(ctx, 12)
            )
        }

        val card = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            background = Ui.cardBg(ctx, Ui.SURFACE, 22)
            setPadding(Ui.dp(ctx, 16), Ui.dp(ctx, 8), Ui.dp(ctx, 16), Ui.dp(ctx, 8))
        }

        if (apps.isEmpty()) {
            card.addView(TextView(ctx).apply {
                text = "No blocked opens yet. Turn on a distracting app in Apps to start tracking."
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
        trendPct7d: Int? = null,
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
                val trendSuffix = when {
                    trendPct7d == null -> ""
                    trendPct7d < 0 -> " \u00B7 \u2193${-trendPct7d}% vs prev 7d"
                    trendPct7d == 0 -> " \u00B7 Steady vs prev 7d"
                    else -> " \u00B7 \u2191${trendPct7d}% vs prev 7d"
                }
                addView(Ui.singleLineEllipsize(TextView(ctx).apply {
                    text = "$heldCount held \u00B7 ${app.passes} passes (${Ui.formatDuration(app.passMinutes)})$trendSuffix"
                    typeface = Ui.SANS
                    textSize = 11.5f
                    setTextColor(if (trendPct7d != null && trendPct7d < 0) Ui.SAGE else Ui.MUTED)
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
                                    setBackgroundColor(Color.argb(195, Color.red(Ui.SAGE), Color.green(Ui.SAGE), Color.blue(Ui.SAGE)))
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
        onBack: () -> Unit,
        onStampOutcome: ((CheckInEntry, String) -> Unit)? = null,
        currentFriction: AppFriction = AppFriction.STANDARD,
        onChangeFriction: ((AppFriction) -> Unit)? = null,
        trendPct7d: Int? = null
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
                val trendTxt = when {
                    trendPct7d == null -> ""
                    trendPct7d < 0 -> " \u00B7 \u2193${-trendPct7d}% vs prev 7d"
                    trendPct7d == 0 -> " \u00B7 Steady vs prev 7d"
                    else -> " \u00B7 \u2191${trendPct7d}% vs prev 7d"
                }
                addView(TextView(ctx).apply {
                    text = (if (em > 0) "Emergency unlocks used: $em" else "Tracked on-device") + trendTxt
                    typeface = Ui.SANS
                    textSize = 12f
                    setTextColor(if (em > 0) Ui.AMBER else if (trendPct7d != null && trendPct7d < 0) Ui.SAGE else Ui.MUTED)
                })
            }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        }, cardLp(ctx, 12))

        if (onChangeFriction != null) {
            var activeTier = currentFriction
            val chipViews = ArrayList<Pair<AppFriction, TextView>>()
            fun styleChips() {
                chipViews.forEach { (tier, tv) ->
                    val on = tier == activeTier
                    tv.background = Ui.roundRect(if (on) Ui.CTA_BG else Ui.SURFACE_2, Ui.dpf(ctx, 99f), if (on) Ui.CTA_BG else Ui.LINE_STRONG, Ui.dp(ctx, 1).coerceAtLeast(1))
                    tv.setTextColor(if (on) Ui.CTA_FG else Ui.MUTED)
                }
            }
            val row = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL }
            AppFriction.values().forEachIndexed { idx, tier ->
                val tv = Ui.fitSingleLine(TextView(ctx).apply {
                    text = tier.label
                    typeface = Ui.SANS_MEDIUM
                    textSize = 11f
                    gravity = Gravity.CENTER
                    setPadding(Ui.dp(ctx, 8), Ui.dp(ctx, 7), Ui.dp(ctx, 8), Ui.dp(ctx, 7))
                    isClickable = true
                    setOnClickListener {
                        IconAnim.tapBounce(this)
                        activeTier = tier
                        styleChips()
                        onChangeFriction(tier)
                    }
                }, 8, 11)
                chipViews.add(tier to tv)
                row.addView(tv, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                    if (idx < AppFriction.values().lastIndex) marginEnd = Ui.dp(ctx, 6)
                })
            }
            styleChips()
            body.addView(LinearLayout(ctx).apply {
                orientation = LinearLayout.VERTICAL
                background = Ui.cardBg(ctx, Ui.SURFACE, 16)
                setPadding(Ui.dp(ctx, 16), Ui.dp(ctx, 12), Ui.dp(ctx, 16), Ui.dp(ctx, 12))
                addView(Ui.capsLabel(ctx, "Friction Profile", Ui.MUTED, 9.5f).apply { setPadding(0, 0, 0, Ui.dp(ctx, 8)) })
                addView(row)
            }, cardLp(ctx, 12))
        }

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
                    bar.addView(View(ctx).apply { setBackgroundColor(Ui.ALLOW) }, LinearLayout.LayoutParams(0, Ui.dp(ctx, 7), driftedCnt.toFloat()))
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
        val logRowsHolder = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
        }
        val initialCap = 40
        var expandedAll = false
        val showAllBtn = Ui.noBreak(TextView(ctx).apply {
            typeface = Ui.SANS_MEDIUM
            textSize = 11.5f
            gravity = Gravity.CENTER
            setTextColor(Ui.SAGE)
            background = Ui.roundRect(Ui.SURFACE_2, Ui.dpf(ctx, 99f), Ui.LINE_STRONG, Ui.dp(ctx, 1).coerceAtLeast(1))
            setPadding(Ui.dp(ctx, 14), Ui.dp(ctx, 8), Ui.dp(ctx, 14), Ui.dp(ctx, 8))
            isClickable = true
            isFocusable = true
        })

        if (checkIns.isEmpty()) {
            logCard.addView(TextView(ctx).apply {
                text = "No check-ins yet. When you open this app, your reasons and Gatekeeper replies appear here."
                typeface = Ui.SANS
                textSize = 13f
                setTextColor(Ui.DIM)
                setPadding(0, Ui.dp(ctx, 10), 0, Ui.dp(ctx, 8))
            })
        } else {
            fun renderLogRows() {
                logRowsHolder.removeAllViews()
                val slice = if (expandedAll || checkIns.size <= initialCap) checkIns else checkIns.take(initialCap)
                slice.forEachIndexed { idx, entry ->
                if (idx > 0) logRowsHolder.addView(Ui.divider(ctx, 12))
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

                logRowsHolder.addView(LinearLayout(ctx).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    addView(Ui.singleLineEllipsize(TextView(ctx).apply {
                        text = formatTimeNice(entry.timestamp)
                        typeface = Ui.SANS
                        textSize = 11.5f
                        setTextColor(Ui.DIM)
                    }), LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply { marginEnd = Ui.dp(ctx, 6) })
                    if (isYes && !entry.emergency && entry.outcome.isNotBlank()) {
                        val (oTxt, oColor, oBg) = when (entry.outcome) {
                            HistoryStore.OUTCOME_DONE -> Triple("Done \u2713", Ui.GREEN, if (Ui.isLight) Ui.SAGE_SOFT else Color.parseColor("#1A2719"))
                            HistoryStore.OUTCOME_CUTOFF -> Triple("Cutoff", Ui.AMBER, if (Ui.isLight) Ui.WARN_BG else Color.parseColor("#251F14"))
                            else -> Triple("Drifted", Ui.ALLOW, if (Ui.isLight) Ui.WARN_BG else Color.parseColor("#251F14"))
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
                    logRowsHolder.addView(TextView(ctx).apply {
                        text = entry.reason
                        typeface = Ui.SANS_MEDIUM
                        textSize = 13.5f
                        setTextColor(Ui.TEXT)
                        setPadding(0, Ui.dp(ctx, 7), 0, 0)
                        Ui.applySmartDirection(this, entry.reason)
                    })
                }
                if (entry.reply.isNotBlank()) {
                    logRowsHolder.addView(TextView(ctx).apply {
                        text = entry.reply
                        typeface = Ui.SANS
                        textSize = 12.5f
                        setTextColor(Ui.MUTED)
                        setLineSpacing(Ui.dpf(ctx, 2f), 1.15f)
                        setPadding(0, Ui.dp(ctx, 4), 0, 0)
                        Ui.applySmartDirection(this, entry.reply)
                    })
                }
                val ageMs = System.currentTimeMillis() - entry.timestamp
                if (isYes && !entry.emergency && entry.outcome.isBlank() &&
                    ageMs in 0L..(48L * 60L * 60L * 1000L) && onStampOutcome != null
                ) {
                    val row = LinearLayout(ctx).apply {
                        orientation = LinearLayout.HORIZONTAL
                        setPadding(0, Ui.dp(ctx, 8), 0, 0)
                    }
                    val choices = listOf(
                        Triple("Done", HistoryStore.OUTCOME_DONE, Ui.GREEN),
                        Triple("Cutoff", HistoryStore.OUTCOME_CUTOFF, Ui.AMBER),
                        Triple("Drifted", HistoryStore.OUTCOME_DRIFTED, Ui.ALLOW)
                    )
                    choices.forEachIndexed { cIdx, (lbl, code, col) ->
                        val pill = Ui.noBreak(TextView(ctx).apply {
                            text = lbl
                            typeface = Ui.SANS_MEDIUM
                            textSize = 10.5f
                            setTextColor(col)
                            background = Ui.rippleRect(ctx, Ui.SURFACE_2, 99f, Ui.LINE_STRONG, Ui.dp(ctx, 1).coerceAtLeast(1))
                            setPadding(Ui.dp(ctx, 11), Ui.dp(ctx, 4), Ui.dp(ctx, 11), Ui.dp(ctx, 4))
                            isClickable = true
                            isFocusable = true
                            setOnClickListener {
                                IconAnim.tapBounce(this)
                                onStampOutcome?.invoke(entry, code)
                            }
                        })
                        row.addView(pill, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                            if (cIdx < choices.lastIndex) marginEnd = Ui.dp(ctx, 6)
                        })
                    }
                    logRowsHolder.addView(row)
                }
                }
                if (checkIns.size > initialCap) {
                    showAllBtn.visibility = View.VISIBLE
                    showAllBtn.text = if (expandedAll) "Show recent $initialCap" else "Show all ${checkIns.size} entries"
                } else {
                    showAllBtn.visibility = View.GONE
                }
            }
            showAllBtn.setOnClickListener {
                IconAnim.tapBounce(showAllBtn)
                expandedAll = !expandedAll
                renderLogRows()
            }
            logCard.addView(logRowsHolder)
            logCard.addView(showAllBtn, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                topMargin = Ui.dp(ctx, 12)
            })
            renderLogRows()
        }
        body.addView(logCard, cardLp(ctx, 12))
        return scroll
    }
}
