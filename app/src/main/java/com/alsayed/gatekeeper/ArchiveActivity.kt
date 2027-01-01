package com.alsayed.gatekeeper

import android.app.Activity
import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

class ArchiveActivity : Activity() {

    private var activeTab = 0 // 0=Stamps, 1=Relief Atlas, 2=Passport
    private var selectedMonthKey = ""
    private var sheetPick: String? = null
    private var lastSig = ""

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Ui.applyDarkWindow(this)
        activeTab = savedInstanceState?.getInt(STATE_TAB, 0) ?: intent?.getIntExtra(EXTRA_TAB, 0) ?: 0
        selectedMonthKey = SimpleDateFormat("yyyy-MM", Locale.US).format(Date())
        render()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putInt(STATE_TAB, activeTab)
    }

    override fun onResume() {
        super.onResume()
        val sig = ArchiveStore.signature(this)
        if (lastSig.isNotEmpty() && sig != lastSig) {
            render()
        }
    }

    private fun hairline(): Int = Ui.dpf(this, 0.75f).roundToInt().coerceAtLeast(1)

    private fun render() {
        lastSig = ArchiveStore.signature(this)
        val mountedThisMonth = ArchiveStore.mountedThisMonth(this)
        val pending = ArchiveStore.pendingCount(this)

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = View.LAYOUT_DIRECTION_LTR
            background = AmbientBackgroundDrawable(Ui.circadianGlowColor(), Ui.BG, 0.3f)
        }

        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(Ui.dp(this@ArchiveActivity, 20), Ui.dp(this@ArchiveActivity, 14), Ui.dp(this@ArchiveActivity, 20), Ui.dp(this@ArchiveActivity, 10))
            addView(Ui.circleIconButton(this@ArchiveActivity, IconKind.CLOSE, 38, 16) { finish() })
            addView(LinearLayout(this@ArchiveActivity).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(Ui.dp(this@ArchiveActivity, 12), 0, 0, 0)
                addView(Ui.singleLineEllipsize(TextView(this@ArchiveActivity).apply {
                    text = "The Obsidian Archive"
                    typeface = Ui.SERIF
                    textSize = 21f
                    setTextColor(Ui.TEXT)
                }))
                addView(Ui.noBreak(TextView(this@ArchiveActivity).apply {
                    text = "Philatelic Ledger \u00B7 100% Offline"
                    typeface = Ui.SANS
                    textSize = 11f
                    setTextColor(Ui.MUTED)
                }))
            }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
            addView(Ui.noBreak(TextView(this@ArchiveActivity).apply {
                text = "$mountedThisMonth mounted"
                typeface = Ui.MONO
                textSize = 11.5f
                setTextColor(Ui.GOLD)
                background = Ui.roundRect(Ui.GOLD_SOFT, Ui.dpf(this@ArchiveActivity, 99f), Ui.GOLD_BORDER, hairline())
                setPadding(Ui.dp(this@ArchiveActivity, 10), Ui.dp(this@ArchiveActivity, 5), Ui.dp(this@ArchiveActivity, 10), Ui.dp(this@ArchiveActivity, 5))
            }))
        }
        root.addView(header)

        // Top 3D Trophies Vitrine (Lifetime milestones only — untouched by stamps)
        val vitrine = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = Ui.cardBg(this@ArchiveActivity, Ui.SURFACE, 18)
            setPadding(Ui.dp(this@ArchiveActivity, 14), Ui.dp(this@ArchiveActivity, 11), Ui.dp(this@ArchiveActivity, 14), Ui.dp(this@ArchiveActivity, 11))
            addView(LinearLayout(this@ArchiveActivity).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                addView(Ui.capsLabel(this@ArchiveActivity, "Lifetime 3D Trophies", Ui.MUTED, 9.5f), LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
                addView(Ui.noBreak(TextView(this@ArchiveActivity).apply {
                    text = "MONUMENTS"
                    typeface = Ui.MONO
                    textSize = 8.5f
                    setTextColor(Ui.DIM)
                }))
            })
            val tRow = LinearLayout(this@ArchiveActivity).apply {
                orientation = LinearLayout.HORIZONTAL
                setPadding(0, Ui.dp(this@ArchiveActivity, 8), 0, 0)
            }
            val trophies = ArchiveCatalog.loadTrophies(this@ArchiveActivity)
            trophies.forEachIndexed { idx, tr ->
                val earned = ArchiveStore.isTrophyUnlocked(this@ArchiveActivity, tr.milestone)
                val tCell = LinearLayout(this@ArchiveActivity).apply {
                    orientation = LinearLayout.VERTICAL
                    gravity = Gravity.CENTER_HORIZONTAL
                    background = Ui.roundRect(if (earned) Ui.GOLD_SOFT else Ui.SURFACE_2, Ui.dpf(this@ArchiveActivity, 12f), if (earned) Ui.GOLD_BORDER else Ui.LINE, hairline())
                    setPadding(Ui.dp(this@ArchiveActivity, 6), Ui.dp(this@ArchiveActivity, 8), Ui.dp(this@ArchiveActivity, 6), Ui.dp(this@ArchiveActivity, 8))
                    isClickable = true
                    setOnClickListener {
                        startActivity(Intent(this@ArchiveActivity, ArchiveInspectActivity::class.java).apply {
                            putExtra(ArchiveInspectActivity.EXTRA_ITEM_ID, tr.id)
                        })
                    }
                    addView(TextView(this@ArchiveActivity).apply {
                        text = if (earned) "\u25C6" else "\u25C7"
                        typeface = Ui.MONO
                        textSize = 14f
                        setTextColor(if (earned) Ui.GOLD else Ui.DIM)
                    })
                    addView(Ui.noBreak(TextView(this@ArchiveActivity).apply {
                        text = tr.milestone
                        typeface = Ui.SANS_MEDIUM
                        textSize = 11.5f
                        setTextColor(if (earned) Ui.TEXT else Ui.DIM)
                    }))
                    addView(Ui.noBreak(TextView(this@ArchiveActivity).apply {
                        text = if (earned) "Earned \u00B7 3D" else "Locked"
                        typeface = Ui.MONO
                        textSize = 8.5f
                        setTextColor(if (earned) Ui.GOLD else Ui.MUTED)
                    }))
                }
                tRow.addView(tCell, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                    if (idx < trophies.lastIndex) marginEnd = Ui.dp(this@ArchiveActivity, 8)
                })
            }
            addView(tRow)
        }
        root.addView(vitrine, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
            marginStart = Ui.dp(this@ArchiveActivity, 20)
            marginEnd = Ui.dp(this@ArchiveActivity, 20)
            bottomMargin = Ui.dp(this@ArchiveActivity, 10)
        })

        if (pending > 0) {
            val banner = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                background = Ui.roundRect(Ui.GOLD_SOFT, Ui.dpf(this@ArchiveActivity, 16f), Ui.GOLD_BORDER, hairline())
                setPadding(Ui.dp(this@ArchiveActivity, 14), Ui.dp(this@ArchiveActivity, 10), Ui.dp(this@ArchiveActivity, 14), Ui.dp(this@ArchiveActivity, 10))
                isClickable = true
                setOnClickListener {
                    IconAnim.tapBounce(this)
                    startActivity(Intent(this@ArchiveActivity, DispatchActivity::class.java))
                }
                addView(MeridianMarkView(this@ArchiveActivity, MeridianState.COMPLETE, 1f), LinearLayout.LayoutParams(Ui.dp(this@ArchiveActivity, 26), Ui.dp(this@ArchiveActivity, 26)).apply {
                    marginEnd = Ui.dp(this@ArchiveActivity, 10)
                })
                addView(TextView(this@ArchiveActivity).apply {
                    text = "$pending Sealed Dispatch${if (pending == 1) "" else "es"} ready to tear"
                    typeface = Ui.SANS_MEDIUM
                    textSize = 13f
                    setTextColor(Ui.GOLD)
                }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
                addView(VectorIconView(this@ArchiveActivity, IconKind.CHEVRON_RIGHT, Ui.GOLD, strokeDp = 2.0f), LinearLayout.LayoutParams(Ui.dp(this@ArchiveActivity, 15), Ui.dp(this@ArchiveActivity, 15)))
            }
            root.addView(banner, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                marginStart = Ui.dp(this@ArchiveActivity, 20)
                marginEnd = Ui.dp(this@ArchiveActivity, 20)
                bottomMargin = Ui.dp(this@ArchiveActivity, 10)
            })
        }

        val segWrap = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            background = Ui.roundRect(Ui.SURFACE, Ui.dpf(this@ArchiveActivity, 99f), Ui.LINE, hairline())
            setPadding(Ui.dp(this@ArchiveActivity, 3), Ui.dp(this@ArchiveActivity, 3), Ui.dp(this@ArchiveActivity, 3), Ui.dp(this@ArchiveActivity, 3))
        }
        val tabs = listOf("Stamps", "Relief Atlas", "Passport")
        tabs.forEachIndexed { idx, label ->
            val active = activeTab == idx
            val tv = Ui.noBreak(TextView(this).apply {
                text = label
                typeface = Ui.SANS_MEDIUM
                textSize = 11.5f
                gravity = Gravity.CENTER
                setTextColor(if (active) Ui.TEXT else Ui.MUTED)
                background = if (active) Ui.roundRect(Ui.SURFACE_3, Ui.dpf(this@ArchiveActivity, 99f)) else null
                setPadding(Ui.dp(this@ArchiveActivity, 6), Ui.dp(this@ArchiveActivity, 7), Ui.dp(this@ArchiveActivity, 6), Ui.dp(this@ArchiveActivity, 7))
                isClickable = true
                setOnClickListener {
                    if (activeTab != idx) {
                        activeTab = idx
                        render()
                    }
                }
            })
            segWrap.addView(tv, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        }
        root.addView(segWrap, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
            marginStart = Ui.dp(this@ArchiveActivity, 20)
            marginEnd = Ui.dp(this@ArchiveActivity, 20)
            bottomMargin = Ui.dp(this@ArchiveActivity, 10)
        })

        val scroll = ScrollView(this).apply { isVerticalScrollBarEnabled = false }
        val body = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(Ui.dp(this@ArchiveActivity, 20), Ui.dp(this@ArchiveActivity, 4), Ui.dp(this@ArchiveActivity, 20), Ui.dp(this@ArchiveActivity, 32))
        }
        when (activeTab) {
            0 -> buildStampsTab(body)
            1 -> buildReliefAtlasTab(body)
            2 -> buildPassportTab(body)
            else -> buildPassportTab(body)
        }
        scroll.addView(body)
        root.addView(scroll, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f))
        setContentView(root)
        Ui.applyStatusBarInset(root)
    }

    private fun buildStampsTab(body: LinearLayout) {
        body.addView(LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = Ui.roundRect(Ui.SURFACE_2, Ui.dpf(this@ArchiveActivity, 12f), Ui.LINE, hairline())
            setPadding(Ui.dp(this@ArchiveActivity, 12), Ui.dp(this@ArchiveActivity, 9), Ui.dp(this@ArchiveActivity, 12), Ui.dp(this@ArchiveActivity, 9))
            isClickable = true
            setOnClickListener {
                startActivity(Intent(this@ArchiveActivity, StampSpecimenActivity::class.java))
            }
            addView(LinearLayout(this@ArchiveActivity).apply {
                orientation = LinearLayout.VERTICAL
                addView(Ui.singleLineEllipsize(TextView(this@ArchiveActivity).apply {
                    text = "Specimen Sheet"
                    typeface = Ui.SANS_MEDIUM
                    textSize = 12.5f
                    setTextColor(Ui.TEXT)
                }))
                addView(Ui.singleLineEllipsize(TextView(this@ArchiveActivity).apply {
                    text = "Your last twelve sessions, printed as stamps"
                    typeface = Ui.SANS
                    textSize = 10.5f
                    setTextColor(Ui.MUTED)
                }))
            }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
            addView(VectorIconView(this@ArchiveActivity, IconKind.CHEVRON_RIGHT, Ui.GOLD, strokeDp = 2.0f), LinearLayout.LayoutParams(Ui.dp(this@ArchiveActivity, 14), Ui.dp(this@ArchiveActivity, 14)))
        }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
            bottomMargin = Ui.dp(this@ArchiveActivity, 12)
        })

        val cal = Calendar.getInstance()
        val fmt = SimpleDateFormat("yyyy-MM", Locale.US)
        val monthKeys = (0..2).map { offset ->
            cal.time = Date()
            cal.add(Calendar.MONTH, -offset)
            fmt.format(cal.time)
        }

        val monthBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, 0, 0, Ui.dp(this@ArchiveActivity, 10))
        }
        monthKeys.forEachIndexed { idx, mKey ->
            val sel = selectedMonthKey == mKey
            val ledger = ArchiveStore.getMonthLedger(this, mKey)
            val stList = ArchiveStore.computeMonthlyStamps(ledger)
            val count = stList.count { it.tier != null }
            val chip = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER_HORIZONTAL
                background = Ui.roundRect(if (sel) Ui.GOLD_SOFT else Ui.SURFACE, Ui.dpf(this@ArchiveActivity, 12f), if (sel) Ui.GOLD_BORDER else Ui.LINE, hairline())
                setPadding(Ui.dp(this@ArchiveActivity, 6), Ui.dp(this@ArchiveActivity, 6), Ui.dp(this@ArchiveActivity, 6), Ui.dp(this@ArchiveActivity, 6))
                isClickable = true
                setOnClickListener {
                    selectedMonthKey = mKey
                    render()
                }
                addView(Ui.noBreak(TextView(this@ArchiveActivity).apply {
                    text = ledger.label.split(" ").first()
                    typeface = Ui.MONO
                    textSize = 10.5f
                    setTextColor(if (sel) Ui.GOLD else Ui.TEXT)
                }))
                addView(Ui.noBreak(TextView(this@ArchiveActivity).apply {
                    text = "$count/6"
                    typeface = Ui.MONO
                    textSize = 9f
                    setTextColor(Ui.MUTED)
                }))
            }
            monthBar.addView(chip, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                if (idx < monthKeys.lastIndex) marginEnd = Ui.dp(this@ArchiveActivity, 6)
            })
        }
        body.addView(monthBar)

        val activeLedger = ArchiveStore.getMonthLedger(this, selectedMonthKey)
        val stamps = ArchiveStore.computeMonthlyStamps(activeLedger)
        val earnedCount = stamps.count { it.tier != null }
        val allGold = earnedCount == 6 && stamps.all { it.tier == ArchiveRarity.GILDED }

        // قفل الشهر: كل جلسات الشهر على لوحة ٣١×٢٤ واحدة، مش أكوام طوابع مبعثرة.
        val monthSpecs = StampSpecs.monthSpecs(this, selectedMonthKey)
        val heldCount = monthSpecs.count { it.holds.size >= 2 }
        val passCount = monthSpecs.count { it.passes.isNotEmpty() }
        val closeCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = Ui.roundRect(Ui.SURFACE, Ui.dpf(this@ArchiveActivity, 20f), Ui.LINE, hairline())
            setPadding(Ui.dp(this@ArchiveActivity, 12), Ui.dp(this@ArchiveActivity, 11), Ui.dp(this@ArchiveActivity, 12), Ui.dp(this@ArchiveActivity, 11))
        }
        closeCard.addView(LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            addView(Ui.capsLabel(this@ArchiveActivity, "Month close", Ui.GOLD, 10f), LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
            addView(Ui.noBreak(TextView(this@ArchiveActivity).apply {
                text = "31 \u00D7 24"
                typeface = Ui.MONO
                textSize = 9.5f
                setTextColor(Ui.MUTED)
            }))
        })
        closeCard.addView(Ui.singleLineEllipsize(TextView(this@ArchiveActivity).apply {
            text = "${monthSpecs.size} sessions \u00B7 $heldCount held \u00B7 $passCount with a pass"
            typeface = Ui.SANS
            textSize = 10.5f
            setTextColor(Ui.MUTED)
        }))
        closeCard.addView(MonthSheetView(this@ArchiveActivity).apply {
            setMonth(this@ArchiveActivity, selectedMonthKey)
            onMark = { m ->
                sheetPick = m.sessionId
                render()
            }
        }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
            topMargin = Ui.dp(this@ArchiveActivity, 8)
        })
        closeCard.addView(LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, Ui.dp(this@ArchiveActivity, 7), 0, 0)
            addView(legendChip("quiet", Ui.SAGE), LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT))
            addView(legendChip("held", Ui.GOLD), LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { marginStart = Ui.dp(this@ArchiveActivity, 8) })
            addView(legendChip("with a pass", Ui.MUTED), LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { marginStart = Ui.dp(this@ArchiveActivity, 8) })
        })

        val picked = monthSpecs.firstOrNull { it.sessionId == sheetPick }
        if (picked != null) {
            closeCard.addView(LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                background = Ui.roundRect(Ui.SURFACE_2, Ui.dpf(this@ArchiveActivity, 12f), Ui.LINE, hairline())
                setPadding(Ui.dp(this@ArchiveActivity, 10), Ui.dp(this@ArchiveActivity, 8), Ui.dp(this@ArchiveActivity, 10), Ui.dp(this@ArchiveActivity, 8))
                addView(Ui.singleLineEllipsize(TextView(this@ArchiveActivity).apply {
                    text = picked.dateLabel
                    typeface = Ui.MONO
                    textSize = 10.5f
                    setTextColor(Ui.TEXT)
                }))
                addView(Ui.singleLineEllipsize(TextView(this@ArchiveActivity).apply {
                    text = "${picked.minutes}m \u00B7 ${picked.holds.size} holds \u00B7 ${picked.passes.size} passes \u00B7 ${StampSpecs.gradeLabel(picked.grade)}"
                    typeface = Ui.SANS
                    textSize = 10f
                    setTextColor(Ui.MUTED)
                }))
                if (picked.task.isNotBlank()) {
                    addView(Ui.singleLineEllipsize(TextView(this@ArchiveActivity).apply {
                        text = picked.task
                        typeface = Ui.SANS_MEDIUM
                        textSize = 11f
                        setTextColor(Ui.TEXT)
                    }))
                }
            }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                topMargin = Ui.dp(this@ArchiveActivity, 8)
            })
        }

        // المحفوظات: ٤ طوابع كاملة في الشهر كحد أقصى، والباقي بيفضل في اللوحة.
        val keptIds = ArchiveStore.keptForMonth(this, selectedMonthKey)
        val keptSpecs = keptIds.mapNotNull { id -> monthSpecs.firstOrNull { it.sessionId == id } }
        closeCard.addView(LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, Ui.dp(this@ArchiveActivity, 9), 0, 0)
            addView(Ui.capsLabel(this@ArchiveActivity, "Kept specimens ${keptSpecs.size}/${ArchiveStore.KEPT_SPECIMEN_CAP}", Ui.MUTED, 9.5f), LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
            if (picked != null) {
                val already = keptIds.contains(picked.sessionId)
                val atCap = keptSpecs.size >= ArchiveStore.KEPT_SPECIMEN_CAP
                addView(TextView(this@ArchiveActivity).apply {
                    text = when {
                        already -> "Remove"
                        atCap -> "Full"
                        else -> "Keep"
                    }
                    typeface = Ui.MONO
                    textSize = 10f
                    setTextColor(if (already || !atCap) Ui.GOLD else Ui.MUTED)
                    background = Ui.roundRect(if (already) Ui.GOLD_SOFT else Ui.SURFACE_2, Ui.dpf(this@ArchiveActivity, 10f), if (already) Ui.GOLD_BORDER else Ui.LINE, hairline())
                    setPadding(Ui.dp(this@ArchiveActivity, 10), Ui.dp(this@ArchiveActivity, 5), Ui.dp(this@ArchiveActivity, 10), Ui.dp(this@ArchiveActivity, 5))
                    isClickable = true
                    setOnClickListener {
                        if (already) {
                            ArchiveStore.toggleKept(this@ArchiveActivity, selectedMonthKey, picked.sessionId)
                            render()
                        } else if (!atCap) {
                            ArchiveStore.toggleKept(this@ArchiveActivity, selectedMonthKey, picked.sessionId)
                            render()
                        }
                    }
                })
            }
        })
        if (keptSpecs.isEmpty()) {
            closeCard.addView(Ui.singleLineEllipsize(TextView(this@ArchiveActivity).apply {
                text = "Tap a bar, then keep up to four stamps whole."
                typeface = Ui.SANS
                textSize = 10f
                setTextColor(Ui.MUTED)
            }))
        } else {
            for (ks in keptSpecs) {
                closeCard.addView(LinearLayout(this).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    setPadding(0, Ui.dp(this@ArchiveActivity, 5), 0, 0)
                    addView(Ui.noBreak(TextView(this@ArchiveActivity).apply {
                        text = ks.dateLabel
                        typeface = Ui.MONO
                        textSize = 9.5f
                        setTextColor(Ui.TEXT)
                    }), LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
                    addView(Ui.noBreak(TextView(this@ArchiveActivity).apply {
                        text = "${ks.minutes}m \u00B7 ${StampSpecs.gradeLabel(ks.grade)}"
                        typeface = Ui.MONO
                        textSize = 9f
                        setTextColor(Ui.MUTED)
                    }))
                })
            }
        }

        // سلّم الدرجات على طوابع الشهر: عدد الجلسات الحقيقية اللي وصلت كل درجة.
        val ladderRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, Ui.dp(this@ArchiveActivity, 9), 0, 0)
        }
        for (g in 1..5) {
            val n = monthSpecs.count { it.grade == g }
            ladderRow.addView(TextView(this@ArchiveActivity).apply {
                text = "${romanGrade(g)} $n"
                typeface = Ui.MONO
                textSize = 9.5f
                setTextColor(if (n > 0) Ui.GOLD else Ui.MUTED)
                background = Ui.roundRect(if (n > 0) Ui.GOLD_SOFT else Ui.SURFACE_2, Ui.dpf(this@ArchiveActivity, 9f), if (n > 0) Ui.GOLD_BORDER else Ui.LINE, hairline())
                setPadding(Ui.dp(this@ArchiveActivity, 7), Ui.dp(this@ArchiveActivity, 3), Ui.dp(this@ArchiveActivity, 7), Ui.dp(this@ArchiveActivity, 3))
            }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                if (g > 1) marginStart = Ui.dp(this@ArchiveActivity, 5)
            })
        }
        closeCard.addView(ladderRow)
        body.addView(closeCard, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
            bottomMargin = Ui.dp(this@ArchiveActivity, 12)
        })

        // خيوط المواد: من قوالب التركيز المحفوظة بس، مطابقة نصية بالظبط. مفيش تخمين لغوي.
        val templates = try {
            Prefs.getTemplates(this)
        } catch (_: Throwable) {
            emptyList()
        }
        if (templates.isNotEmpty()) {
            val rows = ArrayList<Pair<String, String>>()
            for (t in templates) {
                val key = t.task.trim()
                if (key.isBlank()) continue
                val mine = monthSpecs.filter { it.task.trim().equals(key, ignoreCase = true) }
                if (mine.isEmpty()) continue
                val totalMin = mine.sumOf { it.minutes }
                val heldN = mine.count { it.holds.size >= 2 }
                val label = if (t.name.isNotBlank()) t.name else key
                rows.add(label to "${mine.size} sessions \u00B7 ${Ui.formatDuration(totalMin)} \u00B7 $heldN held")
            }
            if (rows.isNotEmpty()) {
                val threadCard = LinearLayout(this).apply {
                    orientation = LinearLayout.VERTICAL
                    background = Ui.roundRect(Ui.SURFACE, Ui.dpf(this@ArchiveActivity, 20f), Ui.LINE, hairline())
                    setPadding(Ui.dp(this@ArchiveActivity, 12), Ui.dp(this@ArchiveActivity, 11), Ui.dp(this@ArchiveActivity, 12), Ui.dp(this@ArchiveActivity, 11))
                }
                threadCard.addView(Ui.capsLabel(this@ArchiveActivity, "Subject threads", Ui.GOLD, 10f))
                for ((label, sub) in rows) {
                    threadCard.addView(LinearLayout(this).apply {
                        orientation = LinearLayout.HORIZONTAL
                        gravity = Gravity.CENTER_VERTICAL
                        setPadding(0, Ui.dp(this@ArchiveActivity, 6), 0, 0)
                        addView(Ui.noBreak(TextView(this@ArchiveActivity).apply {
                            text = label
                            typeface = Ui.SANS_MEDIUM
                            textSize = 11.5f
                            setTextColor(Ui.TEXT)
                        }), LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
                        addView(Ui.noBreak(TextView(this@ArchiveActivity).apply {
                            text = sub
                            typeface = Ui.MONO
                            textSize = 9.5f
                            setTextColor(Ui.MUTED)
                        }))
                    })
                }
                body.addView(threadCard, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                    bottomMargin = Ui.dp(this@ArchiveActivity, 12)
                })
            }
        }

        val sheet = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = Ui.roundRect(Ui.SURFACE, Ui.dpf(this@ArchiveActivity, 20f), if (allGold) Ui.GOLD_BORDER else Ui.LINE_STRONG, hairline())
            setPadding(Ui.dp(this@ArchiveActivity, 12), Ui.dp(this@ArchiveActivity, 12), Ui.dp(this@ArchiveActivity, 12), Ui.dp(this@ArchiveActivity, 12))
        }

        val folioBanner = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = Ui.roundRect(
                if (allGold) Ui.GOLD_SOFT else if (earnedCount == 6) Ui.SAGE_SOFT else Ui.SURFACE_2,
                Ui.dpf(this@ArchiveActivity, 11f),
                if (allGold) Ui.GOLD_BORDER else if (earnedCount == 6) Ui.SAGE_BORDER else Ui.LINE,
                hairline()
            )
            setPadding(Ui.dp(this@ArchiveActivity, 10), Ui.dp(this@ArchiveActivity, 7), Ui.dp(this@ArchiveActivity, 10), Ui.dp(this@ArchiveActivity, 7))
            addView(TextView(this@ArchiveActivity).apply {
                text = when {
                    allGold -> "\u2605 GILDED FOLIO"
                    earnedCount == 6 -> "\u2713 CANCELLED FOLIO"
                    else -> "${activeLedger.roman} \u00B7 IN PROGRESS"
                }
                typeface = Ui.MONO
                textSize = 9.5f
                setTextColor(when {
                    allGold -> Ui.GOLD
                    earnedCount == 6 -> Ui.SAGE
                    else -> Ui.MUTED
                })
            }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
            addView(Ui.noBreak(TextView(this@ArchiveActivity).apply {
                text = "${activeLedger.totalHours} \u00B7 ${activeLedger.passesTotal}P"
                typeface = Ui.MONO
                textSize = 9.5f
                setTextColor(Ui.MUTED)
            }))
        }
        sheet.addView(folioBanner)

        for (rowStamps in stamps.chunked(2)) {
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                setPadding(0, Ui.dp(this@ArchiveActivity, 8), 0, 0)
            }
            rowStamps.forEachIndexed { colIdx, st ->
                val mount = LinearLayout(this).apply {
                    orientation = LinearLayout.VERTICAL
                    background = Ui.roundRect(Ui.SURFACE_2, Ui.dpf(this@ArchiveActivity, 14f), Ui.LINE, hairline())
                    setPadding(Ui.dp(this@ArchiveActivity, 8), Ui.dp(this@ArchiveActivity, 8), Ui.dp(this@ArchiveActivity, 8), Ui.dp(this@ArchiveActivity, 8))
                    alpha = if (st.tier != null) 1f else 0.7f
                    isClickable = st.tier != null
                    if (st.tier != null) {
                        setOnClickListener {
                            startActivity(Intent(this@ArchiveActivity, ArchiveInspectActivity::class.java).apply {
                                putExtra(ArchiveInspectActivity.EXTRA_STAMP_KEY, st.id)
                                putExtra(ArchiveInspectActivity.EXTRA_MONTH_KEY, activeLedger.monthKey)
                            })
                        }
                    }
                    val cv = MonthlyStampView(this@ArchiveActivity).apply {
                        setStamp(st, activeLedger)
                    }
                    addView(cv, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))
                    addView(LinearLayout(this@ArchiveActivity).apply {
                        orientation = LinearLayout.HORIZONTAL
                        setPadding(Ui.dp(this@ArchiveActivity, 2), Ui.dp(this@ArchiveActivity, 5), Ui.dp(this@ArchiveActivity, 2), 0)
                        addView(TextView(this@ArchiveActivity).apply {
                            text = st.name
                            typeface = Ui.SANS_MEDIUM
                            textSize = 10f
                            setTextColor(Ui.TEXT)
                        }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
                        addView(TextView(this@ArchiveActivity).apply {
                            text = st.tier?.key ?: "LOCKED"
                            typeface = Ui.MONO
                            textSize = 8.5f
                            setTextColor(st.tier?.accentColor() ?: Ui.DIM)
                        })
                    })
                }
                row.addView(mount, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                    if (colIdx == 0) marginEnd = Ui.dp(this@ArchiveActivity, 8)
                })
            }
            sheet.addView(row)
        }
        body.addView(sheet)
    }

    private fun legendChip(label: String, color: Int): TextView = TextView(this).apply {
        text = "\u25AA $label"
        typeface = Ui.MONO
        textSize = 9f
        setTextColor(color)
    }

    private fun romanGrade(g: Int): String = when (g) {
        1 -> "I"
        2 -> "II"
        3 -> "III"
        4 -> "IV"
        else -> "V"
    }

    private fun buildReliefAtlasTab(body: LinearLayout) {
        body.addView(LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, 0, 0, Ui.dp(this@ArchiveActivity, 8))
            addView(Ui.capsLabel(this@ArchiveActivity, "Weekly Relief Atlas", Ui.GOLD, 10f), LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
            addView(Ui.noBreak(TextView(this@ArchiveActivity).apply {
                text = "LIVE 24H CONTOUR"
                typeface = Ui.MONO
                textSize = 9.5f
                setTextColor(Ui.SAGE)
            }))
        })

        (0..3).forEach { offset ->
            val relief = ArchiveStore.getWeeklyRelief(this, offset)
            val card = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                background = Ui.cardBg(this@ArchiveActivity, Ui.SURFACE, 18, if (relief.allGoalClean) Ui.GOLD_BORDER else Ui.LINE_STRONG)
                setPadding(Ui.dp(this@ArchiveActivity, 11), Ui.dp(this@ArchiveActivity, 11), Ui.dp(this@ArchiveActivity, 11), Ui.dp(this@ArchiveActivity, 11))
                isClickable = true
                setOnClickListener {
                    startActivity(Intent(this@ArchiveActivity, ArchiveInspectActivity::class.java).apply {
                        putExtra(ArchiveInspectActivity.EXTRA_WEEK_ID, relief.weekId)
                        putExtra(ArchiveInspectActivity.EXTRA_WEEK_OFFSET, offset)
                    })
                }
                val box = FrameLayout(this@ArchiveActivity).apply {
                    background = Ui.roundRect(Ui.SURFACE_2, Ui.dpf(this@ArchiveActivity, 12f))
                    clipToOutline = true
                }
                box.addView(ReliefAtlasView(this@ArchiveActivity).apply {
                    setRelief(relief)
                }, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, Ui.dp(this@ArchiveActivity, 150)))
                addView(box)
                addView(LinearLayout(this@ArchiveActivity).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    setPadding(0, Ui.dp(this@ArchiveActivity, 8), 0, 0)
                    addView(LinearLayout(this@ArchiveActivity).apply {
                        orientation = LinearLayout.VERTICAL
                        addView(TextView(this@ArchiveActivity).apply {
                            text = if (offset == 0) "${relief.weekId} \u00B7 CURRENT WEEK LIVE" else "${relief.weekId} \u00B7 PAST WEEK"
                            typeface = Ui.SANS_MEDIUM
                            textSize = 12.5f
                            setTextColor(if (offset == 0) Ui.GOLD else Ui.TEXT)
                        })
                        addView(TextView(this@ArchiveActivity).apply {
                            text = "${relief.dateRange} \u00B7 ${relief.focusTotalDuration} focus"
                            typeface = Ui.SANS
                            textSize = 10.5f
                            setTextColor(Ui.MUTED)
                        })
                    }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
                    addView(Ui.noBreak(TextView(this@ArchiveActivity).apply {
                        text = if (relief.allGoalClean) "GILDED" else "${relief.passesTotal}P"
                        typeface = Ui.MONO
                        textSize = 10f
                        setTextColor(if (relief.allGoalClean) Ui.GOLD else Ui.SAGE)
                    }))
                })
            }
            body.addView(card, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                bottomMargin = Ui.dp(this@ArchiveActivity, 12)
            })
        }
    }

    private fun buildHadithTab(body: LinearLayout) {
        val entries = Hadith.entries(this)
        val unlocked = ArchiveStore.unlockedMap(this)
        val favs = Prefs.favoriteHadithIds(this)
        val owned = entries.count { unlocked.containsKey(ArchiveCatalog.hadithItemId(it.id)) }
        body.addView(LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, 0, 0, Ui.dp(this@ArchiveActivity, 8))
            addView(Ui.capsLabel(this@ArchiveActivity, "Hadith 100 Album", Ui.GOLD, 10f), LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
            addView(Ui.noBreak(TextView(this@ArchiveActivity).apply {
                text = "$owned / ${entries.size}"
                typeface = Ui.MONO
                textSize = 10f
                setTextColor(Ui.GOLD)
            }))
        })

        for (rowEntries in entries.chunked(2)) {
            val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
            for (c in 0 until 2) {
                val entry = rowEntries.getOrNull(c)
                val lp = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                    if (c == 0) marginEnd = Ui.dp(this@ArchiveActivity, 6)
                    bottomMargin = Ui.dp(this@ArchiveActivity, 8)
                }
                if (entry == null) {
                    row.addView(View(this), lp)
                    continue
                }
                val itemId = ArchiveCatalog.hadithItemId(entry.id)
                val u = unlocked[itemId]
                val isFav = entry.id in favs
                val tile = LinearLayout(this).apply {
                    orientation = LinearLayout.VERTICAL
                    background = Ui.roundRect(
                        if (u != null) u.rarity.softBgColor() else Ui.SURFACE,
                        Ui.dpf(this@ArchiveActivity, 14f),
                        if (u != null) u.rarity.accentColor() else Ui.LINE,
                        hairline()
                    )
                    setPadding(Ui.dp(this@ArchiveActivity, 10), Ui.dp(this@ArchiveActivity, 10), Ui.dp(this@ArchiveActivity, 10), Ui.dp(this@ArchiveActivity, 10))
                    alpha = if (u != null) 1f else 0.56f
                    isClickable = u != null
                    if (u != null) {
                        setOnClickListener {
                            startActivity(Intent(this@ArchiveActivity, ArchiveInspectActivity::class.java).apply {
                                putExtra(ArchiveInspectActivity.EXTRA_ITEM_ID, itemId)
                            })
                        }
                    }
                    addView(LinearLayout(this@ArchiveActivity).apply {
                        orientation = LinearLayout.HORIZONTAL
                        addView(TextView(this@ArchiveActivity).apply {
                            text = "#${entry.id.toString().padStart(3, '0')}${if (isFav) " \u2605" else ""}"
                            typeface = Ui.MONO
                            textSize = 9.5f
                            setTextColor(if (u != null) u.rarity.accentColor() else Ui.DIM)
                        }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
                        if (u != null) {
                            addView(TextView(this@ArchiveActivity).apply {
                                text = u.rarity.key
                                typeface = Ui.MONO
                                textSize = 8.5f
                                setTextColor(u.rarity.accentColor())
                            })
                        }
                    })
                    addView(TextView(this@ArchiveActivity).apply {
                        text = if (u != null) (entry.arabic.ifBlank { entry.display }) else "????"
                        typeface = if (u != null) Ui.ARABIC_SERIF else Ui.MONO
                        textSize = if (u != null) 13.5f else 12f
                        setTextColor(if (u != null) Ui.TEXT else Ui.DIM)
                        textDirection = if (u != null) View.TEXT_DIRECTION_RTL else View.TEXT_DIRECTION_LTR
                        maxLines = 2
                        ellipsize = TextUtils.TruncateAt.END
                        setPadding(0, Ui.dp(this@ArchiveActivity, 6), 0, 0)
                    })
                }
                row.addView(tile, lp)
            }
            body.addView(row)
        }
    }

    private fun buildPassportTab(body: LinearLayout) {
        val rank = ArchiveStore.trustRank(this)
        val (done, cutoff, drifted) = HistoryStore.followThrough30d(this)
        body.addView(LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = Ui.cardBg(this@ArchiveActivity, Ui.SURFACE, 20)
            setPadding(Ui.dp(this@ArchiveActivity, 16), Ui.dp(this@ArchiveActivity, 14), Ui.dp(this@ArchiveActivity, 16), Ui.dp(this@ArchiveActivity, 14))
            addView(Ui.capsLabel(this@ArchiveActivity, "Gatekeeper Trust Dossier", Ui.GOLD, 10f))
            addView(TextView(this@ArchiveActivity).apply {
                text = rank.label
                typeface = Ui.SERIF
                textSize = 24f
                setTextColor(Ui.TEXT)
                setPadding(0, Ui.dp(this@ArchiveActivity, 3), 0, 0)
            })
            addView(TextView(this@ArchiveActivity).apply {
                text = "30d follow-through: $done Done \u00B7 $cutoff Cutoff \u00B7 $drifted Drifted"
                typeface = Ui.SANS
                textSize = 11.5f
                setTextColor(Ui.MUTED)
            })
            addView(TextView(this@ArchiveActivity).apply {
                text = rank.perk
                typeface = Ui.SANS_MEDIUM
                textSize = 11.5f
                setTextColor(Ui.SAGE)
                setPadding(0, Ui.dp(this@ArchiveActivity, 8), 0, 0)
            })
        }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
            bottomMargin = Ui.dp(this@ArchiveActivity, 12)
        })

        val stamps = ArchiveStore.passportStamps(this)
        body.addView(LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, 0, 0, Ui.dp(this@ArchiveActivity, 6))
            addView(Ui.capsLabel(this@ArchiveActivity, "Focus Passport", Ui.MUTED, 10f), LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
            addView(TextView(this@ArchiveActivity).apply {
                text = "${stamps.count { it.unlockedAtMs > 0L }} / ${stamps.size}"
                typeface = Ui.MONO
                textSize = 10f
                setTextColor(Ui.GOLD)
            })
        })
        for (pair in stamps.chunked(2)) {
            val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
            for (i in 0 until 2) {
                val st = pair.getOrNull(i)
                val lp = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                    if (i == 0) marginEnd = Ui.dp(this@ArchiveActivity, 6)
                    bottomMargin = Ui.dp(this@ArchiveActivity, 8)
                }
                if (st == null) {
                    row.addView(View(this), lp)
                    continue
                }
                val ok = st.unlockedAtMs > 0L
                val cell = LinearLayout(this).apply {
                    orientation = LinearLayout.VERTICAL
                    gravity = Gravity.CENTER_HORIZONTAL
                    background = Ui.roundRect(Ui.SURFACE, Ui.dpf(this@ArchiveActivity, 16f), if (ok) Ui.GOLD_BORDER else Ui.LINE, hairline())
                    setPadding(Ui.dp(this@ArchiveActivity, 10), Ui.dp(this@ArchiveActivity, 12), Ui.dp(this@ArchiveActivity, 10), Ui.dp(this@ArchiveActivity, 12))
                    isClickable = true
                    setOnClickListener {
                        val msg = if (ok) "${st.title}: earned" else if (st.secret) "Hidden seal — keep exploring" else st.requirement
                        Toast.makeText(this@ArchiveActivity, msg, Toast.LENGTH_SHORT).show()
                    }
                    addView(TextView(this@ArchiveActivity).apply {
                        text = st.symbol
                        typeface = Ui.MONO
                        textSize = 11.5f
                        gravity = Gravity.CENTER
                        setTextColor(if (ok) Ui.GOLD else Ui.DIM)
                        background = Ui.roundRect(if (ok) Ui.GOLD_SOFT else Ui.SURFACE_2, Ui.dpf(this@ArchiveActivity, 24f), if (ok) Ui.GOLD_BORDER else Ui.LINE_STRONG, hairline())
                    }, LinearLayout.LayoutParams(Ui.dp(this@ArchiveActivity, 44), Ui.dp(this@ArchiveActivity, 44)))
                    addView(TextView(this@ArchiveActivity).apply {
                        text = if (!ok && st.secret) "????" else st.title
                        typeface = Ui.SANS_MEDIUM
                        textSize = 12f
                        setTextColor(if (ok) Ui.TEXT else Ui.DIM)
                        setPadding(0, Ui.dp(this@ArchiveActivity, 7), 0, 0)
                    })
                    addView(TextView(this@ArchiveActivity).apply {
                        text = if (ok) SimpleDateFormat("MMM d", Locale.US).format(Date(st.unlockedAtMs)) else "locked"
                        typeface = Ui.SANS
                        textSize = 10f
                        setTextColor(Ui.MUTED)
                    })
                }
                row.addView(cell, lp)
            }
            body.addView(row)
        }

        val unlockedPapers = ArchiveStore.unlockedPaperStyles(this)
        val curPaper = ArchiveStore.paperStyle(this)
        body.addView(Ui.capsLabel(this, "Receipt Paper Styles", Ui.MUTED, 10f).apply {
            setPadding(0, Ui.dp(this@ArchiveActivity, 6), 0, Ui.dp(this@ArchiveActivity, 6))
        })
        val paperSpecs = listOf(
            Triple("standard", "Classic", "Default"),
            Triple("indigo", "Celestial Indigo", "Steady rank or 6 Archive cards"),
            Triple("parchment", "Aged Parchment", "Trusted rank or 12 cards"),
            Triple("obsidian_gold", "Obsidian Gold", "Master rank or 24 cards")
        )
        for ((key, title, req) in paperSpecs) {
            val isUnlocked = key in unlockedPapers
            val isEquipped = key == curPaper
            body.addView(LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                background = Ui.roundRect(if (isEquipped) Ui.GOLD_SOFT else Ui.SURFACE, Ui.dpf(this@ArchiveActivity, 14f), if (isEquipped) Ui.GOLD_BORDER else Ui.LINE, hairline())
                setPadding(Ui.dp(this@ArchiveActivity, 12), Ui.dp(this@ArchiveActivity, 10), Ui.dp(this@ArchiveActivity, 12), Ui.dp(this@ArchiveActivity, 10))
                alpha = if (isUnlocked) 1f else 0.55f
                isClickable = true
                setOnClickListener {
                    if (!isUnlocked) {
                        Toast.makeText(this@ArchiveActivity, "Requires: $req", Toast.LENGTH_SHORT).show()
                        return@setOnClickListener
                    }
                    ArchiveStore.setPaperStyle(this@ArchiveActivity, key)
                    render()
                }
                addView(LinearLayout(this@ArchiveActivity).apply {
                    orientation = LinearLayout.VERTICAL
                    addView(TextView(this@ArchiveActivity).apply {
                        text = title
                        typeface = Ui.SANS_MEDIUM
                        textSize = 13f
                        setTextColor(Ui.TEXT)
                    })
                    addView(TextView(this@ArchiveActivity).apply {
                        text = req
                        typeface = Ui.SANS
                        textSize = 10.5f
                        setTextColor(Ui.MUTED)
                    })
                }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
                addView(Ui.noBreak(TextView(this@ArchiveActivity).apply {
                    text = when {
                        isEquipped -> "EQUIPPED"
                        isUnlocked -> "USE"
                        else -> "LOCKED"
                    }
                    typeface = Ui.MONO
                    textSize = 9.5f
                    setTextColor(if (isEquipped) Ui.GOLD else if (isUnlocked) Ui.SAGE else Ui.DIM)
                }))
            }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                bottomMargin = Ui.dp(this@ArchiveActivity, 6)
            })
        }

        val drafts = ArchiveStore.recentDrafts(this, 6)
        if (drafts.isNotEmpty()) {
            body.addView(Ui.capsLabel(this, "Recent Draft Sketches (Early Exits)", Ui.RED, 10f).apply {
                setPadding(0, Ui.dp(this@ArchiveActivity, 8), 0, Ui.dp(this@ArchiveActivity, 6))
            })
            for (d in drafts) {
                body.addView(LinearLayout(this).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    background = Ui.roundRect(Ui.SURFACE, Ui.dpf(this@ArchiveActivity, 14f), Ui.ERROR_LINE, hairline())
                    setPadding(Ui.dp(this@ArchiveActivity, 12), Ui.dp(this@ArchiveActivity, 10), Ui.dp(this@ArchiveActivity, 12), Ui.dp(this@ArchiveActivity, 10))
                    addView(TextView(this@ArchiveActivity).apply {
                        text = if (d.task.isNotBlank()) d.task else "Draft Sketch"
                        typeface = Ui.SANS_MEDIUM
                        textSize = 12.5f
                        setTextColor(Ui.TEXT)
                    }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
                    addView(Ui.noBreak(TextView(this@ArchiveActivity).apply {
                        text = "${d.elapsedMinutes}m / ${d.plannedMinutes}m"
                        typeface = Ui.MONO
                        textSize = 10f
                        setTextColor(Ui.RED)
                    }))
                }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                    bottomMargin = Ui.dp(this@ArchiveActivity, 6)
                })
            }
        }
    }

    companion object {
        const val EXTRA_TAB = "extra_archive_tab"
        private const val STATE_TAB = "archive_tab"
    }
}
