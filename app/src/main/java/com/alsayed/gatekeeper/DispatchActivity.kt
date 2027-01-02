package com.alsayed.gatekeeper

import android.app.Activity
import android.content.Intent
import android.content.res.Configuration
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import kotlin.math.roundToInt

class DispatchActivity : Activity() {

    private var activeDispatchId: String? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Ui.applyDarkWindow(this)
        activeDispatchId = intent?.getStringExtra(EXTRA_DISPATCH_ID)
        showNextOrEmpty()
    }

    private fun hairline(): Int = Ui.dpf(this, 0.75f).roundToInt().coerceAtLeast(1)

    private fun showNextOrEmpty() {
        val list = ArchiveStore.pendingDispatches(this)
        val dispatch = if (!activeDispatchId.isNullOrBlank()) {
            list.firstOrNull { it.id == activeDispatchId } ?: list.firstOrNull()
        } else {
            list.firstOrNull()
        }
        if (dispatch == null) {
            renderEmptyState()
            return
        }
        activeDispatchId = dispatch.id
        renderEnvelopeScreen(dispatch, list.size)
    }

    private fun buildHeader(title: String, badgeText: String): LinearLayout {
        return LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, 0, 0, Ui.dp(this@DispatchActivity, 14))
            addView(Ui.circleIconButton(this@DispatchActivity, IconKind.CLOSE, 38, 16) { finish() })
            addView(Ui.singleLineEllipsize(TextView(this@DispatchActivity).apply {
                text = title
                typeface = Ui.SERIF
                textSize = 22f
                setTextColor(Ui.TEXT)
                setPadding(Ui.dp(this@DispatchActivity, 12), 0, 0, 0)
            }), LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
            addView(Ui.noBreak(TextView(this@DispatchActivity).apply {
                text = badgeText
                typeface = Ui.MONO
                textSize = 10.5f
                setTextColor(Ui.GOLD)
                background = Ui.roundRect(Ui.GOLD_SOFT, Ui.dpf(this@DispatchActivity, 99f), Ui.GOLD_BORDER, hairline())
                setPadding(Ui.dp(this@DispatchActivity, 10), Ui.dp(this@DispatchActivity, 4), Ui.dp(this@DispatchActivity, 10), Ui.dp(this@DispatchActivity, 4))
            }))
        }
    }

    private fun renderEmptyState() {
        val isLand = resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = View.LAYOUT_DIRECTION_LTR
            background = AmbientBackgroundDrawable(Ui.circadianGlowColor(), Ui.BG, 0.3f)
            setPadding(
                Ui.dp(this@DispatchActivity, 20),
                Ui.dp(this@DispatchActivity, if (isLand) 8 else 14),
                Ui.dp(this@DispatchActivity, 20),
                Ui.dp(this@DispatchActivity, if (isLand) 12 else 22)
            )
        }
        root.addView(buildHeader("Sealed Dispatch", "0 waiting"))
        val midScroll = ScrollView(this).apply {
            isFillViewport = true
            isVerticalScrollBarEnabled = false
        }
        val midBox = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(0, Ui.dp(this@DispatchActivity, 10), 0, Ui.dp(this@DispatchActivity, 14))
        }
        midBox.addView(LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            background = Ui.cardBg(this@DispatchActivity, Ui.SURFACE, 22)
            setPadding(
                Ui.dp(this@DispatchActivity, 22),
                Ui.dp(this@DispatchActivity, if (isLand) 16 else 26),
                Ui.dp(this@DispatchActivity, 22),
                Ui.dp(this@DispatchActivity, if (isLand) 16 else 26)
            )
            addView(MeridianMarkView(this@DispatchActivity, MeridianState.IDLE, 0.6f), LinearLayout.LayoutParams(Ui.dp(this@DispatchActivity, 52), Ui.dp(this@DispatchActivity, 52)))
            addView(TextView(this@DispatchActivity).apply {
                text = "No sealed dispatches waiting"
                typeface = Ui.SERIF
                textSize = 20f
                setTextColor(Ui.TEXT)
                gravity = Gravity.CENTER
                setPadding(0, Ui.dp(this@DispatchActivity, 12), 0, 0)
            })
            addView(TextView(this@DispatchActivity).apply {
                text = "Complete a 20m+ focus session to earn a sealed stamp dispatch."
                typeface = Ui.SANS
                textSize = 12.5f
                setTextColor(Ui.MUTED)
                gravity = Gravity.CENTER
                setPadding(0, Ui.dp(this@DispatchActivity, 6), 0, 0)
            })
        })
        midScroll.addView(midBox)
        root.addView(midScroll, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f))
        root.addView(Ui.creamButton(this, "Open Archive") {
            startActivity(Intent(this, ArchiveActivity::class.java))
            finish()
        })
        setContentView(root)
        Ui.applyStatusBarInset(root)
    }

    private fun renderEnvelopeScreen(dispatch: PendingDispatch, queueCount: Int) {
        val isLand = resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = View.LAYOUT_DIRECTION_LTR
            background = AmbientBackgroundDrawable(Ui.circadianGlowColor(), Ui.BG, 0.3f)
            setPadding(
                Ui.dp(this@DispatchActivity, 20),
                Ui.dp(this@DispatchActivity, if (isLand) 8 else 14),
                Ui.dp(this@DispatchActivity, 20),
                Ui.dp(this@DispatchActivity, if (isLand) 12 else 24)
            )
        }
        root.addView(buildHeader("Sealed Dispatch", "$queueCount waiting"))
        val midScroll = ScrollView(this).apply {
            isFillViewport = true
            isVerticalScrollBarEnabled = false
        }
        val midBody = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_VERTICAL
        }
        midBody.addView(TextView(this).apply {
            text = "Earned through real focus — drag PULL right to break the wax seal."
            typeface = Ui.SANS
            textSize = 13f
            setTextColor(Ui.MUTED)
            setPadding(0, 0, 0, Ui.dp(this@DispatchActivity, if (isLand) 10 else 18))
        })

        var torn = false
        var tearStarted = false
        var mountNowBtn: View? = null
        val ticketH = if (isLand) 152 else 198
        val tearView = DispatchTearView(
            this,
            dispatch,
            ticketHeightDp = ticketH,
            onTearStarted = {
                tearStarted = true
                mountNowBtn?.isEnabled = false
                mountNowBtn?.alpha = 0.35f
            }
        ) {
            if (torn) return@DispatchTearView null
            torn = true
            val result = ArchiveStore.tearDispatch(this, dispatch.id)
            runOnUiThread {
                if (!isFinishing && !isDestroyed) {
                    if (result != null) renderRevealScreen(result) else showNextOrEmpty()
                }
            }
            result
        }
        midBody.addView(tearView, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, Ui.dp(this, if (isLand) 152 else 206)))

        midBody.addView(TextView(this).apply {
            text = "Drag right past 72% to print and mount your stamp"
            typeface = Ui.SANS
            textSize = 11.5f
            setTextColor(Ui.DIM)
            gravity = Gravity.CENTER
            setPadding(0, Ui.dp(this@DispatchActivity, if (isLand) 8 else 14), 0, 0)
        })
        val mountBtn = Ui.ghostButton(this, "Mount now", Ui.GOLD) {
            if (!tearStarted && !torn && !isFinishing && !isDestroyed) {
                tearStarted = true
                torn = true
                val res = ArchiveStore.tearDispatch(this, dispatch.id)
                if (res != null) {
                    if ((res.spec?.grade ?: 0) >= 5) {
                        ArchiveAudio.playBrassChime(this)
                    } else {
                        ArchiveAudio.playStampThud(this)
                    }
                    renderRevealScreen(res)
                } else {
                    showNextOrEmpty()
                }
            }
        }
        mountNowBtn = mountBtn
        midBody.addView(mountBtn, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
            gravity = Gravity.CENTER_HORIZONTAL
            topMargin = Ui.dp(this@DispatchActivity, 6)
        })
        midScroll.addView(midBody)
        root.addView(midScroll, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f))

        setContentView(root)
        Ui.applyStatusBarInset(root)
    }

    private fun renderRevealScreen(result: TearResult) {
        val spec = result.spec
        val isImperf = spec != null && (spec.isImperforate || (spec.minutes >= 150 && spec.passes.isEmpty()))
        val accent = if (isImperf) Ui.GOLD else result.rarity.accentColor()
        val remaining = ArchiveStore.pendingCount(this)

        val scroll = ScrollView(this).apply {
            isFillViewport = true
            isVerticalScrollBarEnabled = false
            background = AmbientBackgroundDrawable(Ui.circadianGlowColor(), Ui.BG, 0.3f)
        }
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = View.LAYOUT_DIRECTION_LTR
            setPadding(Ui.dp(this@DispatchActivity, 20), Ui.dp(this@DispatchActivity, 14), Ui.dp(this@DispatchActivity, 20), Ui.dp(this@DispatchActivity, 26))
        }

        val badgeText = if (isImperf) "IMPERFORATE" else if (spec != null) "G${spec.grade}" else "MOUNTED"
        root.addView(buildHeader("Stamp Mounted", badgeText))

        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            val specGrade = result.spec?.grade ?: 0
            val revealBg = if (!Ui.isLight && specGrade >= 4) 0xFF302920.toInt() else Ui.SURFACE
            background = Ui.roundRect(revealBg, Ui.dpf(this@DispatchActivity, 22f), accent, Ui.dp(this@DispatchActivity, 2).coerceAtLeast(2))
            setPadding(Ui.dp(this@DispatchActivity, 14), Ui.dp(this@DispatchActivity, 14), Ui.dp(this@DispatchActivity, 14), Ui.dp(this@DispatchActivity, 16))
            isClickable = true
            setOnClickListener {
                startActivity(Intent(this@DispatchActivity, StampSpecimenActivity::class.java))
            }
        }

        if (spec != null) {
            val stampW = (Ui.usableWidthPx(this) - Ui.dp(this, 68)).coerceAtLeast(Ui.dp(this, 180))
            val stampH = (stampW * SessionStamp.aspect(spec.format)).toInt().coerceAtLeast(1)
            val bmp = try {
                SessionStamp.bitmap(spec, stampW, stampH)
            } catch (_: Throwable) {
                null
            }
            card.addView(ImageView(this).apply {
                setImageBitmap(bmp)
                scaleType = ImageView.ScaleType.FIT_CENTER
                contentDescription = spec.task
            }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, stampH))
            card.addView(TextView(this).apply {
                text = if (isImperf) "IMPERFORATE PROOF \u00B7 ${StampSpecs.gradeLabel(spec.grade)}" else StampSpecs.gradeLabel(spec.grade)
                typeface = Ui.MONO
                textSize = 10f
                setTextColor(accent)
                setPadding(0, Ui.dp(this@DispatchActivity, 12), 0, 0)
            })
            card.addView(TextView(this).apply {
                text = StampSpecs.issueLabel(spec.issue)
                typeface = Ui.SERIF
                textSize = 17f
                setTextColor(Ui.TEXT)
                setPadding(0, Ui.dp(this@DispatchActivity, 2), 0, 0)
            })
        } else {
            card.addView(TextView(this).apply {
                text = "Stamp mounted to your Archive."
                typeface = Ui.SERIF
                textSize = 18f
                setTextColor(Ui.TEXT)
                gravity = Gravity.CENTER
                setPadding(0, Ui.dp(this@DispatchActivity, 24), 0, Ui.dp(this@DispatchActivity, 24))
            })
        }

        card.alpha = 0f
        card.scaleX = 0.88f
        card.scaleY = 0.88f
        root.addView(card)
        card.post {
            card.animate().alpha(1f).scaleX(1f).scaleY(1f).setDuration(420L).setInterpolator(Ui.SMOOTH_INTERPOLATOR).start()
        }

        // Live relief contour growth preview
        val relief = ArchiveStore.getWeeklyRelief(this, 0)
        val reliefCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = Ui.cardBg(this@DispatchActivity, Ui.SURFACE, 18)
            setPadding(Ui.dp(this@DispatchActivity, 14), Ui.dp(this@DispatchActivity, 12), Ui.dp(this@DispatchActivity, 14), Ui.dp(this@DispatchActivity, 12))
            addView(TextView(this@DispatchActivity).apply {
                text = "Live Weekly Relief Contour \u00B7 ${relief.weekId}"
                typeface = Ui.SANS_MEDIUM
                textSize = 12f
                setTextColor(Ui.GOLD)
            })
            addView(ReliefAtlasView(this@DispatchActivity).apply {
                setRelief(relief)
            }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, Ui.dp(this@DispatchActivity, 100)).apply {
                topMargin = Ui.dp(this@DispatchActivity, 6)
            })
        }
        root.addView(reliefCard, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
            topMargin = Ui.dp(this@DispatchActivity, 12)
        })

        root.addView(LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, Ui.dp(this@DispatchActivity, 16), 0, 0)
            addView(Ui.pillAction(this@DispatchActivity, "Specimen Sheet", Ui.GOLD_SOFT, Ui.GOLD, Ui.GOLD_BORDER) {
                startActivity(Intent(this@DispatchActivity, StampSpecimenActivity::class.java))
            }, LinearLayout.LayoutParams(0, Ui.dp(this@DispatchActivity, 46), 1f).apply { marginEnd = Ui.dp(this@DispatchActivity, 8) })
            addView(Ui.pillAction(this@DispatchActivity, "Open Archive", Ui.SURFACE_2, Ui.TEXT, Ui.LINE_STRONG) {
                startActivity(Intent(this@DispatchActivity, ArchiveActivity::class.java))
                finish()
            }, LinearLayout.LayoutParams(0, Ui.dp(this@DispatchActivity, 46), 1f))
        })

        if (remaining > 0) {
            root.addView(
                Ui.creamButton(this, "Tear Next Dispatch ($remaining left)") {
                    activeDispatchId = null
                    showNextOrEmpty()
                },
                LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, Ui.dp(this, 52)).apply {
                    topMargin = Ui.dp(this@DispatchActivity, 10)
                }
            )
        } else {
            root.addView(
                Ui.ghostButton(this, "Done", Ui.MUTED) { finish() },
                LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                    topMargin = Ui.dp(this@DispatchActivity, 6)
                }
            )
        }

        scroll.addView(root)
        setContentView(scroll)
        Ui.applyStatusBarInset(scroll)
    }

    companion object {
        const val EXTRA_DISPATCH_ID = "extra_dispatch_id"
    }
}
