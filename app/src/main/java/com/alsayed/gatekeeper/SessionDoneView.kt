package com.alsayed.gatekeeper

import android.app.Activity
import android.content.res.Configuration
import android.graphics.Color
import android.text.Editable
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import kotlin.math.roundToInt

/**
 * Session Complete prompt ("Time for a break") with Start break, +5m focus, and Skip break.
 * Adapts cleanly to Dark, Light paper-light, and Light + Keep Focus sessions dark.
 */
class SessionDoneView(
    activity: Activity,
    breakMinutes: Int,
    isLongBreak: Boolean,
    onStartBreak: () -> Unit,
    onSkip: () -> Unit,
    sessionTask: String = "",
    initialTaskDone: Boolean = false,
    onTaskDoneChange: ((Boolean) -> Unit)? = null,
    onNextTaskChange: ((String) -> Unit)? = null,
    onBreakMinutesChange: ((Int) -> Unit)? = null,
    private val darkMode: Boolean = true,
    onExtendFocus: (() -> Unit)? = null,
    parkedThoughts: List<String> = emptyList(),
    onRemoveThought: ((Int) -> Unit)? = null,
    onClearThoughts: (() -> Unit)? = null
) : FrameLayout(activity) {

    private val backdrop: BreakCalmCanvasView
    private val markView: MeridianMarkView
    private val dispatchBannerHost: LinearLayout

    private val isLandscape: Boolean =
        activity.resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE

    private fun fgText(): Int = if (darkMode) Color.parseColor("#F2F1E8") else Color.parseColor("#16180F")
    private fun fgMuted(): Int = if (darkMode) Color.parseColor("#C2CABA") else Color.parseColor("#52584B")
    private fun fgSage(): Int = if (darkMode) Color.parseColor("#C6D5B0") else Color.parseColor("#446437")
    private fun fgGreen(): Int = if (darkMode) Color.parseColor("#8FB56A") else Color.parseColor("#4C7534")
    private fun ctaBg(): Int = if (darkMode) Ui.CREAM else Ui.INK
    private fun ctaFg(): Int = if (darkMode) Ui.INK else Ui.CREAM

    private fun pillChip(activity: Activity, label: String, sageTint: Boolean = false): TextView {
        val textColor = if (sageTint) fgSage() else if (darkMode) Color.parseColor("#D6DCCD") else fgText()
        val bgColor = if (darkMode) Color.parseColor("#C416180F") else Color.parseColor("#F2F7F4EA")
        val borderColor = if (darkMode) {
            if (sageTint) Color.parseColor("#44C6D5B0") else Color.parseColor("#26F2F1E8")
        } else {
            if (sageTint) Color.parseColor("#BCC9AB") else Color.parseColor("#2416180F")
        }
        val strokePx = Ui.dpf(activity, 0.75f).roundToInt().coerceAtLeast(1)
        return Ui.noBreak(TextView(activity).apply {
            text = label
            typeface = Ui.SANS_MEDIUM
            textSize = 11.5f
            letterSpacing = 0.04f
            setTextColor(textColor)
            gravity = Gravity.CENTER
            background = Ui.roundRect(bgColor, Ui.dpf(activity, 18f), borderColor, strokePx)
            setPadding(Ui.dp(activity, 12), 0, Ui.dp(activity, 12), 0)
        })
    }

    private fun buildPrimaryButton(activity: Activity, label: String, icon: IconKind?, onClick: () -> Unit): LinearLayout {
        return LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            background = Ui.roundRect(ctaBg(), Ui.dpf(activity, 28f))
            isClickable = true
            isFocusable = true
            if (icon != null) {
                addView(
                    VectorIconView(activity, icon, ctaFg(), filled = false, strokeDp = 2.0f),
                    LinearLayout.LayoutParams(Ui.dp(activity, 17), Ui.dp(activity, 17)).apply {
                        marginEnd = Ui.dp(activity, 8)
                    }
                )
            }
            addView(Ui.singleLineEllipsize(TextView(activity).apply {
                text = label
                typeface = Ui.SANS_MEDIUM
                textSize = 15f
                setTextColor(ctaFg())
            }))
            setOnClickListener {
                IconAnim.tapBounce(this)
                onClick()
            }
        }
    }

    private fun buildSecondaryButton(activity: Activity, label: String, sageTint: Boolean, onClick: () -> Unit): LinearLayout {
        val strokePx = Ui.dpf(activity, 0.75f).roundToInt().coerceAtLeast(1)
        val bgColor = if (darkMode) {
            if (sageTint) Color.parseColor("#DA1A241A") else Color.parseColor("#A816180F")
        } else {
            if (sageTint) Color.parseColor("#DFE7D4") else Color.parseColor("#EBFAF8F1")
        }
        val borderColor = if (darkMode) {
            if (sageTint) Color.parseColor("#4FC6D5B0") else Color.parseColor("#28F2F1E8")
        } else {
            if (sageTint) Color.parseColor("#BCC9AB") else Color.parseColor("#2416180F")
        }
        val textColor = if (sageTint) fgSage() else fgMuted()

        return LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            background = Ui.roundRect(bgColor, Ui.dpf(activity, 24f), borderColor, strokePx)
            isClickable = true
            isFocusable = true
            setPadding(Ui.dp(activity, 14), Ui.dp(activity, 12), Ui.dp(activity, 14), Ui.dp(activity, 12))
            addView(Ui.fitSingleLine(TextView(activity).apply {
                text = label
                typeface = Ui.SANS_MEDIUM
                textSize = 13.5f
                setTextColor(textColor)
            }, 10, 14))
            setOnClickListener {
                IconAnim.tapBounce(this)
                onClick()
            }
        }
    }

    init {
        isClickable = true
        isFocusable = true
        layoutDirection = View.LAYOUT_DIRECTION_LTR

        backdrop = BreakCalmCanvasView(activity, showBreathRings = false).apply {
            setDarkMode(darkMode)
            post { triggerCompleteRipple() }
        }
        addView(backdrop, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))

        val safeMinutes = breakMinutes.coerceAtLeast(1)
        val strokePx = Ui.dpf(activity, 0.75f).roundToInt().coerceAtLeast(1)

        val titleView = Ui.singleLineEllipsize(TextView(activity).apply {
            text = "Session complete"
            typeface = Ui.SERIF
            textSize = if (isLandscape) 24f else 29f
            setTextColor(fgText())
        })

        val metadataView = Ui.singleLineEllipsize(TextView(activity).apply {
            text = "Focus logged \u00B7 Ready when you tap"
            typeface = Ui.SANS_MEDIUM
            textSize = if (isLandscape) 11.5f else 12f
            setTextColor(fgMuted())
            setPadding(0, Ui.dp(activity, 1), 0, 0)
        })

        var chosenBreakMin = safeMinutes
        val minBreakMin = 5
        val maxBreakMin = maxOf(safeMinutes, 30)
        val breakLabelTv = Ui.noBreak(TextView(activity).apply {
            typeface = Ui.SANS_MEDIUM
            textSize = 11.5f
            letterSpacing = 0.04f
            setTextColor(fgSage())
            gravity = Gravity.CENTER
        })
        fun stepBtn(symbol: String): TextView = Ui.noBreak(TextView(activity).apply {
            text = symbol
            typeface = Ui.SANS_MEDIUM
            textSize = 14f
            gravity = Gravity.CENTER
            setTextColor(fgSage())
            setPadding(Ui.dp(activity, 7), 0, Ui.dp(activity, 7), 0)
            isClickable = true
            isFocusable = true
        })
        val decBreakBtn = stepBtn("\u2212")
        val incBreakBtn = stepBtn("+")
        fun refreshBreakChip() {
            val showLong = isLongBreak && chosenBreakMin >= 15
            breakLabelTv.text = if (showLong) "Long break \u00B7 $chosenBreakMin min" else "Break \u00B7 $chosenBreakMin min"
            decBreakBtn.isEnabled = chosenBreakMin > minBreakMin
            decBreakBtn.alpha = if (chosenBreakMin > minBreakMin) 1f else 0.30f
            incBreakBtn.isEnabled = chosenBreakMin < maxBreakMin
            incBreakBtn.alpha = if (chosenBreakMin < maxBreakMin) 1f else 0.30f
        }
        decBreakBtn.setOnClickListener {
            if (chosenBreakMin <= minBreakMin) return@setOnClickListener
            IconAnim.tapBounce(decBreakBtn)
            chosenBreakMin = (chosenBreakMin - 5).coerceAtLeast(minBreakMin)
            refreshBreakChip()
            onBreakMinutesChange?.invoke(chosenBreakMin)
        }
        incBreakBtn.setOnClickListener {
            if (chosenBreakMin >= maxBreakMin) return@setOnClickListener
            IconAnim.tapBounce(incBreakBtn)
            chosenBreakMin = (chosenBreakMin + 5).coerceAtMost(maxBreakMin)
            refreshBreakChip()
            onBreakMinutesChange?.invoke(chosenBreakMin)
        }
        refreshBreakChip()
        val breakChip = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = Ui.roundRect(
                if (darkMode) Color.parseColor("#C416180F") else Color.parseColor("#F2F7F4EA"),
                Ui.dpf(activity, 18f),
                if (darkMode) Color.parseColor("#44C6D5B0") else Color.parseColor("#BCC9AB"),
                strokePx
            )
            setPadding(Ui.dp(activity, 5), 0, Ui.dp(activity, 5), 0)
            if (onBreakMinutesChange != null) addView(decBreakBtn, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.MATCH_PARENT))
            addView(breakLabelTv, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                val pad = if (onBreakMinutesChange != null) Ui.dp(activity, 4) else Ui.dp(activity, 10)
                marginStart = pad
                marginEnd = pad
            })
            if (onBreakMinutesChange != null) addView(incBreakBtn, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.MATCH_PARENT))
        }
        val appsChip = pillChip(activity, "Apps locked")

        val chipsRow: View = if (isLandscape) {
            LinearLayout(activity).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                Ui.fitSingleLine(breakLabelTv, 9, 12)
                Ui.fitSingleLine(appsChip, 9, 12)
                addView(breakChip, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, Ui.dp(activity, 30)).apply {
                    marginEnd = Ui.dp(activity, 8)
                })
                addView(appsChip, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, Ui.dp(activity, 30)))
            }
        } else {
            WrapLayout(activity, Ui.dp(activity, 8), Ui.dp(activity, 8)).apply {
                breakChip.layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, Ui.dp(activity, 30))
                appsChip.layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, Ui.dp(activity, 30))
                addView(breakChip)
                addView(appsChip)
            }
        }

        val markColorMode = if (darkMode) MeridianColorMode.DARK else MeridianColorMode.LIGHT
        markView = MeridianMarkView(activity, MeridianState.COMPLETE, 1f, colorMode = markColorMode)

        val heroTitle = TextView(activity).apply {
            text = "Time for a break"
            typeface = Ui.SERIF
            textSize = if (isLandscape) 26f else 36f
            setTextColor(fgText())
            gravity = if (isLandscape) Gravity.START else Gravity.CENTER
            Ui.noBreak(this)
        }

        val heroSub = TextView(activity).apply {
            text = "Nothing starts automatically. Take a breath or keep going."
            typeface = Ui.SANS
            textSize = 13f
            setTextColor(fgMuted())
            gravity = if (isLandscape) Gravity.START else Gravity.CENTER
            setLineSpacing(Ui.dpf(activity, 2f), 1.15f)
            setPadding(0, Ui.dp(activity, 8), 0, 0)
        }

        val heroBlock = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            gravity = if (isLandscape) Gravity.START else Gravity.CENTER_HORIZONTAL
            val markSizeDp = if (isLandscape) 54 else 88
            addView(
                markView,
                LinearLayout.LayoutParams(Ui.dp(activity, markSizeDp), Ui.dp(activity, markSizeDp)).apply {
                    gravity = if (isLandscape) Gravity.START else Gravity.CENTER_HORIZONTAL
                    bottomMargin = Ui.dp(activity, if (isLandscape) 8 else 14)
                }
            )
            addView(heroTitle)
            addView(heroSub)
        }

        if (sessionTask.isNotBlank()) {
            var taskDone = initialTaskDone
            val panelBg = if (darkMode) Color.parseColor("#B816180F") else Color.parseColor("#EBFAF8F1")
            val panelBorder = if (darkMode) Color.parseColor("#24F2F1E8") else Color.parseColor("#2416180F")
            val taskPanel = LinearLayout(activity).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER_HORIZONTAL
                background = Ui.roundRect(panelBg, Ui.dpf(activity, 20f), panelBorder, strokePx)
                setPadding(
                    Ui.dp(activity, if (isLandscape) 14 else 16),
                    Ui.dp(activity, if (isLandscape) 10 else 13),
                    Ui.dp(activity, if (isLandscape) 14 else 16),
                    Ui.dp(activity, if (isLandscape) 10 else 13)
                )
            }
            val taskTopRow = LinearLayout(activity).apply {
                orientation = if (isLandscape) LinearLayout.HORIZONTAL else LinearLayout.VERTICAL
                gravity = if (isLandscape) Gravity.CENTER_VERTICAL else Gravity.CENTER_HORIZONTAL
            }

            val taskNameTv = Ui.singleLineEllipsize(TextView(activity).apply {
                text = sessionTask
                typeface = Ui.SANS_MEDIUM
                textSize = 13.5f
                setTextColor(fgText())
                gravity = if (isLandscape) Gravity.START else Gravity.CENTER
            })

            val inProgBtn = Ui.noBreak(TextView(activity).apply {
                text = "In progress"
                typeface = Ui.SANS_MEDIUM
                textSize = 12f
                gravity = Gravity.CENTER
                setPadding(Ui.dp(activity, 14), Ui.dp(activity, 6), Ui.dp(activity, 14), Ui.dp(activity, 6))
                isClickable = true
                isFocusable = true
            })
            val doneBtn = Ui.noBreak(TextView(activity).apply {
                text = "Done \u2713"
                typeface = Ui.SANS_MEDIUM
                textSize = 12f
                gravity = Gravity.CENTER
                setPadding(Ui.dp(activity, 14), Ui.dp(activity, 6), Ui.dp(activity, 14), Ui.dp(activity, 6))
                isClickable = true
                isFocusable = true
            })
            var lastNextIsArabic = false
            val nextTaskInput = EditText(activity).apply {
                hint = "Next task (optional)..."
                setHintTextColor(if (darkMode) Color.parseColor("#82897D") else Color.parseColor("#5B6154"))
                setTextColor(fgText())
                typeface = Ui.SANS
                textSize = 13f
                isSingleLine = true
                background = Ui.roundRect(
                    if (darkMode) Color.parseColor("#A60B0D0A") else Color.parseColor("#E8E3D4"),
                    Ui.dpf(activity, 12f),
                    if (darkMode) Color.parseColor("#24F2F1E8") else Color.parseColor("#2416180F"),
                    strokePx
                )
                setPadding(Ui.dp(activity, 12), Ui.dp(activity, 9), Ui.dp(activity, 12), Ui.dp(activity, 9))
                visibility = if (taskDone && onNextTaskChange != null) View.VISIBLE else View.GONE
                addTextChangedListener(object : TextWatcher {
                    override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
                    override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                        val v = s?.toString() ?: ""
                        val isAr = Ui.containsArabic(v)
                        if (isAr != lastNextIsArabic) {
                            lastNextIsArabic = isAr
                            Ui.applySmartDirection(this@apply, v)
                        }
                        onNextTaskChange?.invoke(v)
                    }
                    override fun afterTextChanged(s: Editable?) {}
                })
            }

            fun refreshTaskToggle() {
                inProgBtn.background = if (!taskDone) {
                    Ui.roundRect(if (darkMode) Color.parseColor("#1FF2F1E8") else Color.parseColor("#DBD5C3"), Ui.dpf(activity, 99f))
                } else null
                inProgBtn.setTextColor(if (!taskDone) fgText() else fgMuted())

                doneBtn.background = if (taskDone) {
                    Ui.roundRect(
                        if (darkMode) Color.parseColor("#1D2C1B") else Color.parseColor("#DFE7D4"),
                        Ui.dpf(activity, 99f),
                        fgGreen(),
                        strokePx
                    )
                } else null
                doneBtn.setTextColor(if (taskDone) fgGreen() else fgMuted())
                nextTaskInput.visibility = if (taskDone && onNextTaskChange != null) View.VISIBLE else View.GONE
            }

            inProgBtn.setOnClickListener {
                IconAnim.tapBounce(it)
                if (taskDone) {
                    taskDone = false
                    refreshTaskToggle()
                    onTaskDoneChange?.invoke(false)
                }
            }
            doneBtn.setOnClickListener {
                IconAnim.tapBounce(it)
                if (!taskDone) {
                    taskDone = true
                    refreshTaskToggle()
                    onTaskDoneChange?.invoke(true)
                    val queued = nextTaskInput.text?.toString()?.trim() ?: ""
                    if (queued.isNotEmpty()) {
                        onNextTaskChange?.invoke(queued)
                    }
                }
            }
            refreshTaskToggle()

            val pillRow = LinearLayout(activity).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER
                background = Ui.roundRect(
                    if (darkMode) Color.parseColor("#A60B0D0A") else Color.parseColor("#E8E3D4"),
                    Ui.dpf(activity, 99f),
                    if (darkMode) Color.parseColor("#1FF2F1E8") else Color.parseColor("#1416180F"),
                    strokePx
                )
                setPadding(Ui.dp(activity, 3), Ui.dp(activity, 3), Ui.dp(activity, 3), Ui.dp(activity, 3))
                addView(inProgBtn)
                addView(doneBtn)
            }

            if (isLandscape) {
                taskTopRow.addView(taskNameTv, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                    marginEnd = Ui.dp(activity, 12)
                })
                taskTopRow.addView(pillRow)
                taskPanel.addView(taskTopRow, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))
                taskPanel.addView(nextTaskInput, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                    topMargin = Ui.dp(activity, 9)
                })
                val landPanelW = minOf(Ui.dp(activity, 440), (Ui.usableWidthPx(activity) * 0.68f).roundToInt().coerceAtLeast(Ui.dp(activity, 240)))
                heroBlock.addView(
                    taskPanel,
                    LinearLayout.LayoutParams(landPanelW, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                        topMargin = Ui.dp(activity, 10)
                    }
                )
            } else {
                taskTopRow.addView(taskNameTv)
                taskTopRow.addView(
                    pillRow,
                    LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                        topMargin = Ui.dp(activity, 10)
                    }
                )
                taskPanel.addView(taskTopRow, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))
                taskPanel.addView(nextTaskInput, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                    topMargin = Ui.dp(activity, 10)
                })
                heroBlock.addView(
                    taskPanel,
                    LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                        topMargin = Ui.dp(activity, 20)
                    }
                )
            }
        }

        val startBtn = buildPrimaryButton(activity, "Start break", IconKind.PLAY) { onStartBreak() }
        val extendBtn = if (onExtendFocus != null) {
            buildSecondaryButton(activity, "+5m focus", sageTint = true) { onExtendFocus() }
        } else null
        val skipBtn = buildSecondaryButton(activity, "Skip break", sageTint = false) { onSkip() }
        if (parkedThoughts.isNotEmpty()) {
            val items = parkedThoughts.toMutableList()
            val padCard = LinearLayout(activity).apply {
                orientation = LinearLayout.VERTICAL
                background = Ui.roundRect(
                    if (darkMode) Color.parseColor("#B816180F") else Color.parseColor("#EBFAF8F1"),
                    Ui.dpf(activity, 16f),
                    if (darkMode) Color.parseColor("#24F2F1E8") else Color.parseColor("#2416180F"),
                    strokePx
                )
                setPadding(Ui.dp(activity, 14), Ui.dp(activity, 10), Ui.dp(activity, 14), Ui.dp(activity, 10))
            }
            val listHost = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL }
            lateinit var rebuildPad: () -> Unit
            rebuildPad = {
                listHost.removeAllViews()
                if (items.isEmpty()) {
                    padCard.visibility = View.GONE
                } else {
                    items.forEachIndexed { idx, txt ->
                        listHost.addView(LinearLayout(activity).apply {
                            orientation = LinearLayout.HORIZONTAL
                            gravity = Gravity.CENTER_VERTICAL
                            setPadding(0, Ui.dp(activity, 4), 0, Ui.dp(activity, 4))
                            addView(TextView(activity).apply {
                                text = txt
                                typeface = Ui.SANS
                                textSize = 12f
                                setTextColor(fgText())
                                Ui.applySmartDirection(this, txt)
                            }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply { marginEnd = Ui.dp(activity, 8) })
                            addView(Ui.noBreak(TextView(activity).apply {
                                text = "Done"
                                typeface = Ui.MONO
                                textSize = 9.5f
                                setTextColor(fgSage())
                                isClickable = true
                                setOnClickListener {
                                    onRemoveThought?.invoke(idx)
                                    items.removeAt(idx)
                                    rebuildPad()
                                }
                            }))
                        })
                    }
                }
            }
            padCard.addView(LinearLayout(activity).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(0, 0, 0, Ui.dp(activity, 4))
                addView(Ui.capsLabel(activity, "Parked Thoughts (${items.size})", fgSage(), 9.5f), LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
                addView(Ui.noBreak(TextView(activity).apply {
                    text = "Clear"
                    typeface = Ui.MONO
                    textSize = 9.5f
                    setTextColor(fgMuted())
                    isClickable = true
                    setOnClickListener {
                        onClearThoughts?.invoke()
                        items.clear()
                        padCard.visibility = View.GONE
                    }
                }))
            })
            padCard.addView(listHost)
            rebuildPad()
            heroBlock.addView(padCard, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                topMargin = Ui.dp(activity, 12)
            })
        }

        dispatchBannerHost = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            visibility = View.GONE
            setPadding(0, 0, 0, Ui.dp(activity, 10))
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
                setPadding(0, Ui.dp(activity, 8), 0, Ui.dp(activity, 10))
                addView(heroBlock, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))
            }
            midScroll.addView(midBody)
            root.addView(midScroll, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f))
            root.addView(dispatchBannerHost, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))

            val bottomRow = LinearLayout(activity).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(0, Ui.dp(activity, 8), 0, 0)
                addView(startBtn, LinearLayout.LayoutParams(0, Ui.dp(activity, 50), 1f))
                if (extendBtn != null) {
                    addView(extendBtn, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, Ui.dp(activity, 50)).apply {
                        marginStart = Ui.dp(activity, 10)
                    })
                }
                addView(skipBtn, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, Ui.dp(activity, 50)).apply {
                    marginStart = Ui.dp(activity, 10)
                })
            }
            root.addView(bottomRow)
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
                setPadding(0, Ui.dp(activity, 12), 0, Ui.dp(activity, 12))
                addView(heroBlock, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))
            }
            midScroll.addView(midBody)
            root.addView(midScroll, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f))
            root.addView(dispatchBannerHost, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))
            root.addView(
                startBtn,
                LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, Ui.dp(activity, 54)).apply {
                    topMargin = Ui.dp(activity, 8)
                }
            )
            val secondaryRow = LinearLayout(activity).apply {
                orientation = LinearLayout.HORIZONTAL
                if (extendBtn != null) {
                    addView(extendBtn, LinearLayout.LayoutParams(0, Ui.dp(activity, 46), 1f).apply {
                        marginEnd = Ui.dp(activity, 5)
                    })
                    addView(skipBtn, LinearLayout.LayoutParams(0, Ui.dp(activity, 46), 1f).apply {
                        marginStart = Ui.dp(activity, 5)
                    })
                } else {
                    addView(skipBtn, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, Ui.dp(activity, 46)))
                }
            }
            root.addView(
                secondaryRow,
                LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                    topMargin = Ui.dp(activity, 10)
                }
            )
        }

        addView(root, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        Ui.applyStatusBarInset(root)
        Ui.applyImeBottomPadding(root)
    }

    fun setDispatchBanner(banner: View?) {
        dispatchBannerHost.removeAllViews()
        if (banner == null) {
            dispatchBannerHost.visibility = View.GONE
            return
        }
        dispatchBannerHost.visibility = View.VISIBLE
        dispatchBannerHost.addView(
            banner,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                gravity = Gravity.CENTER_HORIZONTAL
            }
        )
    }
}
