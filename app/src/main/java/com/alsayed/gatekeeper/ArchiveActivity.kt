package com.alsayed.gatekeeper

import android.app.Activity
import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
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

    private var activeTab = 0 // 0=Library, 1=Relief Atlas, 2=Passport (renamed Ledger in Batch 7)
    private var selectedMonthKey = ""
    private var selectedBookKey = ""
    private var openBookKey: String? = null
    private var openBookPage = 0
    private var sheetPick: String? = null
    private var lastSig = ""

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Ui.applyDarkWindow(this)
        activeTab = savedInstanceState?.getInt(STATE_TAB, 0) ?: intent?.getIntExtra(EXTRA_TAB, 0) ?: 0
        selectedMonthKey = SimpleDateFormat("yyyy-MM", Locale.US).format(Date())
        selectedBookKey = savedInstanceState?.getString(STATE_BOOK_KEY, "") ?: ""
        if (selectedBookKey.isBlank()) selectedBookKey = selectedMonthKey
        openBookKey = savedInstanceState?.getString(STATE_OPEN_BOOK_KEY)
        openBookPage = savedInstanceState?.getInt(STATE_OPEN_BOOK_PAGE, 0) ?: 0
        render()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putInt(STATE_TAB, activeTab)
        outState.putString(STATE_BOOK_KEY, selectedBookKey)
        outState.putString(STATE_OPEN_BOOK_KEY, openBookKey)
        outState.putInt(STATE_OPEN_BOOK_PAGE, openBookPage)
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        if (activeTab == 0 && openBookKey != null) {
            openBookKey = null
            openBookPage = 0
            render()
            return
        }
        @Suppress("DEPRECATION")
        super.onBackPressed()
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
        try {
            ArchiveStore.backfillStampedGrades(this)
        } catch (_: Throwable) {
        }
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
        val tabs = listOf("Library", "Relief Atlas", "Passport")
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

        val openedKey = if (activeTab == 0) openBookKey else null
        if (openedKey != null) {
            val summary = BookShelfStore.loadSummary(this, openedKey)
            val viewer = BookViewerView(
                context = this,
                summary = summary,
                initialPage = openBookPage,
                onPageChanged = { p -> openBookPage = p },
                onCloseBook = {
                    openBookKey = null
                    openBookPage = 0
                    render()
                }
            )
            root.addView(viewer, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f))
        } else {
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
        }
        setContentView(root)
        Ui.applyStatusBarInset(root)
    }

    private fun buildStampsTab(body: LinearLayout) {
        val shelfBooks = BookShelfStore.loadShelf(this)
        if (shelfBooks.none { it.monthKey == selectedBookKey }) {
            selectedBookKey = shelfBooks.lastOrNull()?.monthKey ?: selectedMonthKey
        }
        val selectedBook = shelfBooks.firstOrNull { it.monthKey == selectedBookKey }
            ?: BookShelfStore.loadSummary(this, selectedMonthKey)

        // Realistic standing hardcover bookcase (horizontally scrollable if > 4 volumes)
        val shelfView = BookShelfView(this).apply {
            setData(shelfBooks, selectedBook.monthKey)
            onSelectBook = { key ->
                if (selectedBookKey != key) {
                    selectedBookKey = key
                    selectedMonthKey = key
                    render()
                }
            }
        }
        val shelfScroll = HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false
            isFillViewport = true
            addView(shelfView)
            post { fullScroll(View.FOCUS_RIGHT) }
        }
        val shelfFrame = FrameLayout(this).apply {
            background = Ui.roundRect(0xFF0A0908.toInt(), Ui.dpf(this@ArchiveActivity, 14f), Ui.LINE, hairline())
            clipToOutline = true
            addView(shelfScroll, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT))
        }
        body.addView(shelfFrame, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
            bottomMargin = Ui.dp(this@ArchiveActivity, 12)
        })

        // 3/4 pulled-out hardcover preview
        val sealedCount = selectedBook.notebookSealed.count { it }
        val pulledCard = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = Ui.cardBg(this@ArchiveActivity, Ui.SURFACE, 18)
            setPadding(Ui.dp(this@ArchiveActivity, 13), Ui.dp(this@ArchiveActivity, 13), Ui.dp(this@ArchiveActivity, 13), Ui.dp(this@ArchiveActivity, 13))
            addView(PulledBookPreviewView(this@ArchiveActivity).apply {
                setBook(selectedBook)
                isClickable = true
                setOnClickListener {
                    openBookKey = selectedBook.monthKey
                    openBookPage = 0
                    render()
                }
            }, LinearLayout.LayoutParams(Ui.dp(this@ArchiveActivity, 108), Ui.dp(this@ArchiveActivity, 138)).apply {
                marginEnd = Ui.dp(this@ArchiveActivity, 14)
            })
            addView(LinearLayout(this@ArchiveActivity).apply {
                orientation = LinearLayout.VERTICAL
                addView(Ui.capsLabel(this@ArchiveActivity, "$sealedCount/4 Notebook Seal", if (sealedCount == 4) Ui.GOLD else Ui.MUTED, 9f))
                addView(Ui.singleLineEllipsize(TextView(this@ArchiveActivity).apply {
                    text = selectedBook.fullName
                    typeface = Ui.SERIF
                    textSize = 19f
                    setTextColor(Ui.TEXT)
                    setPadding(0, Ui.dp(this@ArchiveActivity, 3), 0, 0)
                }))
                addView(TextView(this@ArchiveActivity).apply {
                    text = "${selectedBook.stampCount} stamps \u00B7 ${Ui.formatDuration(selectedBook.totalMinutes)}\n${selectedBook.format.editionName()} \u00B7 4 notebooks (W1\u2013W4)"
                    typeface = Ui.MONO
                    textSize = 9.5f
                    setTextColor(Ui.MUTED)
                    setLineSpacing(Ui.dpf(this@ArchiveActivity, 2f), 1.25f)
                    setPadding(0, Ui.dp(this@ArchiveActivity, 4), 0, Ui.dp(this@ArchiveActivity, 10))
                })
                addView(Ui.noBreak(TextView(this@ArchiveActivity).apply {
                    text = "OPEN BOOK \u2192"
                    typeface = Ui.MONO
                    textSize = 10f
                    gravity = Gravity.CENTER
                    setTextColor(Ui.GOLD)
                    background = Ui.roundRect(Ui.GOLD_SOFT, Ui.dpf(this@ArchiveActivity, 10f), Ui.GOLD_BORDER, hairline())
                    setPadding(Ui.dp(this@ArchiveActivity, 12), Ui.dp(this@ArchiveActivity, 8), Ui.dp(this@ArchiveActivity, 12), Ui.dp(this@ArchiveActivity, 8))
                    isClickable = true
                    setOnClickListener {
                        openBookKey = selectedBook.monthKey
                        openBookPage = 0
                        render()
                    }
                }), LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))
            }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        }
        body.addView(pulledCard, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
            bottomMargin = Ui.dp(this@ArchiveActivity, 12)
        })

        // Annual slipcase (JAN..DEC for the selected book's calendar year)
        val yearSlots = BookShelfStore.loadYearSlots(this, selectedBook.year, shelfBooks)
        val boundCount = yearSlots.count { it != null && it.stampCount > 0 }
        val slipCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = Ui.cardBg(this@ArchiveActivity, Ui.SURFACE, 18)
            setPadding(Ui.dp(this@ArchiveActivity, 12), Ui.dp(this@ArchiveActivity, 11), Ui.dp(this@ArchiveActivity, 12), Ui.dp(this@ArchiveActivity, 11))
            addView(LinearLayout(this@ArchiveActivity).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(0, 0, 0, Ui.dp(this@ArchiveActivity, 8))
                addView(Ui.capsLabel(this@ArchiveActivity, "Annual Slipcase \u00B7 ${selectedBook.year}", Ui.MUTED, 9.5f), LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
                addView(Ui.noBreak(TextView(this@ArchiveActivity).apply {
                    text = "$boundCount / 12 bound"
                    typeface = Ui.MONO
                    textSize = 9f
                    setTextColor(Ui.SAGE)
                }))
            })
            addView(AnnualSlipcaseView(this@ArchiveActivity).apply {
                setData(yearSlots, selectedBook.monthKey)
                onSelectMonth = { key ->
                    selectedBookKey = key
                    selectedMonthKey = key
                    render()
                }
            }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, Ui.dp(this@ArchiveActivity, 108)))
        }
        body.addView(slipCard, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
            bottomMargin = Ui.dp(this@ArchiveActivity, 12)
        })

        // Temporary direct link to recent specimens until Batch 3 wires inside-book browsing
        body.addView(LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = Ui.roundRect(Ui.SURFACE_2, Ui.dpf(this@ArchiveActivity, 12f), Ui.LINE, hairline())
            setPadding(Ui.dp(this@ArchiveActivity, 12), Ui.dp(this@ArchiveActivity, 9), Ui.dp(this@ArchiveActivity, 12), Ui.dp(this@ArchiveActivity, 9))
            isClickable = true
            setOnClickListener {
                startActivity(Intent(this@ArchiveActivity, StampSpecimenActivity::class.java))
            }
            addView(Ui.singleLineEllipsize(TextView(this@ArchiveActivity).apply {
                text = "Recent Specimen Sheet (last 12 sessions)"
                typeface = Ui.SANS_MEDIUM
                textSize = 12f
                setTextColor(Ui.TEXT)
            }), LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
            addView(VectorIconView(this@ArchiveActivity, IconKind.CHEVRON_RIGHT, Ui.MUTED, strokeDp = 2.0f), LinearLayout.LayoutParams(Ui.dp(this@ArchiveActivity, 14), Ui.dp(this@ArchiveActivity, 14)))
        })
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
        private const val STATE_BOOK_KEY = "archive_book_key"
        private const val STATE_OPEN_BOOK_KEY = "archive_open_book_key"
        private const val STATE_OPEN_BOOK_PAGE = "archive_open_book_page"
    }
}
