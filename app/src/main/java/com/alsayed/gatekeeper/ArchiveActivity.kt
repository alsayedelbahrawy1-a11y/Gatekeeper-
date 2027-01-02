package com.alsayed.gatekeeper

import android.app.Activity
import android.app.Dialog
import android.content.Intent
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.os.Bundle
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.Window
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

    private var activeTab = 0 // 0=Library, 1=Ledger
    private var selectedMonthKey = ""
    private var selectedBookKey = ""
    private var openBookKey: String? = null
    private var openBookPage = 0
    private var sheetPick: String? = null
    private var lastSig = ""
    private var savedShelfScrollX = -1
    private var contentHostRef: FrameLayout? = null
    private var shelfViewRef: BookShelfView? = null
    private var tabLabelViews: List<TextView> = emptyList()
    private var pulledHostRef: FrameLayout? = null
    private var slipHostRef: FrameLayout? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Ui.applyDarkWindow(this)
        activeTab = (savedInstanceState?.getInt(STATE_TAB, 0) ?: intent?.getIntExtra(EXTRA_TAB, 0) ?: 0).coerceIn(0, 1)
        selectedMonthKey = SimpleDateFormat("yyyy-MM", Locale.US).format(Date())
        selectedBookKey = savedInstanceState?.getString(STATE_BOOK_KEY, "") ?: ""
        if (selectedBookKey.isBlank()) selectedBookKey = selectedMonthKey
        openBookKey = savedInstanceState?.getString(STATE_OPEN_BOOK_KEY)
        openBookPage = savedInstanceState?.getInt(STATE_OPEN_BOOK_PAGE, 0) ?: 0
        savedShelfScrollX = savedInstanceState?.getInt(STATE_SHELF_SCROLL_X, -1) ?: -1
        Thread {
            try { ArchiveStore.backfillStampedGrades(applicationContext) } catch (_: Throwable) {}
        }.start()
        render()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putInt(STATE_TAB, activeTab)
        outState.putString(STATE_BOOK_KEY, selectedBookKey)
        outState.putString(STATE_OPEN_BOOK_KEY, openBookKey)
        outState.putInt(STATE_OPEN_BOOK_PAGE, openBookPage)
        outState.putInt(STATE_SHELF_SCROLL_X, savedShelfScrollX)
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
        lastSig = ArchiveStore.signature(this)
        val mountedThisMonth = ArchiveStore.mountedThisMonth(this)
        val pending = ArchiveStore.pendingCount(this)

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = View.LAYOUT_DIRECTION_LTR
            background = AmbientBackgroundDrawable(Ui.circadianGlowColor(), Ui.BG, 0.3f)
        }

        val padH = Ui.dimenPx(this@ArchiveActivity, R.dimen.archive_pad_h)
        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(padH, Ui.dp(this@ArchiveActivity, 12), padH, Ui.dp(this@ArchiveActivity, 8))
            addView(Ui.circleIconButton(this@ArchiveActivity, IconKind.CLOSE, 36, 15) { finish() })
            addView(LinearLayout(this@ArchiveActivity).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(Ui.dp(this@ArchiveActivity, 10), 0, 0, 0)
                addView(Ui.singleLineEllipsize(TextView(this@ArchiveActivity).apply {
                    text = "Archive"
                    typeface = Ui.SERIF
                    textSize = 20f
                    setTextColor(Ui.TEXT)
                }))
                addView(Ui.noBreak(TextView(this@ArchiveActivity).apply {
                    text = "Library \u00B7 100% Offline"
                    typeface = Ui.SANS
                    textSize = 10.5f
                    setTextColor(Ui.MUTED)
                }))
            }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))

            addView(Ui.noBreak(TextView(this@ArchiveActivity).apply {
                text = "?"
                typeface = Ui.MONO
                textSize = 12f
                gravity = Gravity.CENTER
                setTextColor(Ui.MUTED)
                background = Ui.roundRect(Ui.SURFACE, Ui.dpf(this@ArchiveActivity, 99f), Ui.LINE, hairline())
                isClickable = true
                setOnClickListener { showQuickKeyDialog() }
            }), LinearLayout.LayoutParams(Ui.dp(this@ArchiveActivity, 32), Ui.dp(this@ArchiveActivity, 32)).apply {
                marginEnd = Ui.dp(this@ArchiveActivity, 7)
            })

            addView(Ui.noBreak(TextView(this@ArchiveActivity).apply {
                text = if (pending > 0) "$pending waiting" else "$mountedThisMonth this mo"
                typeface = Ui.MONO
                textSize = 10f
                setTextColor(if (pending > 0) Ui.TEXT else Ui.MUTED)
                background = Ui.roundRect(
                    if (pending > 0) Color.argb(31, 201, 164, 123) else Ui.SURFACE,
                    Ui.dpf(this@ArchiveActivity, 99f),
                    if (pending > 0) Color.argb(140, 201, 164, 123) else Ui.LINE,
                    hairline()
                )
                setPadding(Ui.dp(this@ArchiveActivity, 10), Ui.dp(this@ArchiveActivity, 5), Ui.dp(this@ArchiveActivity, 10), Ui.dp(this@ArchiveActivity, 5))
                isClickable = pending > 0
                if (pending > 0) {
                    setOnClickListener {
                        IconAnim.tapBounce(this)
                        startActivity(Intent(this@ArchiveActivity, DispatchActivity::class.java))
                    }
                }
            }))
        }
        root.addView(header)

        val segWrap = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            background = Ui.roundRect(Ui.SURFACE, Ui.dpf(this@ArchiveActivity, 99f), Ui.LINE, hairline())
            setPadding(Ui.dp(this@ArchiveActivity, 3), Ui.dp(this@ArchiveActivity, 3), Ui.dp(this@ArchiveActivity, 3), Ui.dp(this@ArchiveActivity, 3))
        }
        val tabs = listOf("Library", "Ledger")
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
            marginStart = padH
            marginEnd = padH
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
            val bodyPadH = Ui.dimenPx(this@ArchiveActivity, R.dimen.screen_pad_h)
            val body = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(bodyPadH, Ui.dp(this@ArchiveActivity, 4), bodyPadH, Ui.dp(this@ArchiveActivity, 32))
            }
            when (activeTab) {
                0 -> buildStampsTab(body)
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
        lateinit var shelfScroll: HorizontalScrollView
        val shelfView = BookShelfView(this).apply {
            setData(shelfBooks, selectedBook.monthKey)
            onSelectBook = { key ->
                if (selectedBookKey != key) {
                    savedShelfScrollX = shelfScroll.scrollX
                    selectedBookKey = key
                    selectedMonthKey = key
                    render()
                }
            }
        }
        shelfViewRef = shelfView
        shelfScroll = HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false
            isFillViewport = true
            addView(shelfView)
            setOnScrollChangeListener { _, scrollX, _, _, _ -> savedShelfScrollX = scrollX }
            post {
                if (savedShelfScrollX >= 0) scrollTo(savedShelfScrollX, 0) else fullScroll(View.FOCUS_RIGHT)
            }
        }
        val shelfFrame = FrameLayout(this).apply {
            background = Ui.roundRect(if (Ui.isLight) 0xFFE2DAC9.toInt() else 0xFF0A0908.toInt(), Ui.dpf(this@ArchiveActivity, 14f), Ui.LINE_STRONG, hairline())
            clipToOutline = true
            addView(shelfScroll, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT))
        }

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
                addView(Ui.capsLabel(this@ArchiveActivity, "$sealedCount/4 Notebook Seal", if (sealedCount == 4) Ui.GOLD else Ui.MUTED, 9.5f))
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
        val isLand = resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
        if (isLand) {
            val topPair = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                addView(shelfFrame, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1.15f).apply {
                    marginEnd = Ui.dp(this@ArchiveActivity, 12)
                })
                addView(pulledCard, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
            }
            body.addView(topPair, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                bottomMargin = Ui.dp(this@ArchiveActivity, 12)
            })
        } else {
            body.addView(shelfFrame, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                bottomMargin = Ui.dp(this@ArchiveActivity, 12)
            })
            body.addView(pulledCard, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                bottomMargin = Ui.dp(this@ArchiveActivity, 12)
            })
        }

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
                    textSize = 9.5f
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
        if (selectedBook.stampCount == 0) {
            body.addView(LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
                background = Ui.cardBg(this@ArchiveActivity, Ui.SURFACE_2, 16, Ui.SAGE_BORDER)
                setPadding(Ui.dp(this@ArchiveActivity, 14), Ui.dp(this@ArchiveActivity, 12), Ui.dp(this@ArchiveActivity, 14), Ui.dp(this@ArchiveActivity, 12))
                addView(TextView(this@ArchiveActivity).apply {
                    text = "Complete a 20m+ session to print your first stamp in ${selectedBook.shortName}."
                    typeface = Ui.SANS; textSize = 11.5f; setTextColor(Ui.MUTED)
                }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply { marginEnd = Ui.dp(this@ArchiveActivity, 8) })
                addView(Ui.pillAction(this@ArchiveActivity, "Start", Ui.CTA_BG, Ui.CTA_FG, null) {
                    startActivity(Intent(this@ArchiveActivity, MainActivity::class.java).apply {
                        addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                        putExtra(MainActivity.EXTRA_SHOW_FOCUS, true)
                        putExtra(MainActivity.EXTRA_SKIP_SPLASH, true)
                    })
                    finish()
                })
            }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                bottomMargin = Ui.dp(this@ArchiveActivity, 12)
            })
        }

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
                text = "All Recent Specimens (filter G4\u2013G5 / Imperf / Kept)"
                typeface = Ui.SANS_MEDIUM
                textSize = 12f
                setTextColor(Ui.TEXT)
            }), LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
            addView(VectorIconView(this@ArchiveActivity, IconKind.CHEVRON_RIGHT, Ui.MUTED, strokeDp = 2.0f), LinearLayout.LayoutParams(Ui.dp(this@ArchiveActivity, 14), Ui.dp(this@ArchiveActivity, 14)))
        })
    }


    private fun buildPassportTab(body: LinearLayout) {
        val rank = ArchiveStore.trustRank(this)
        val (done, cutoff, drifted) = HistoryStore.followThrough30d(this)
        body.addView(LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = Ui.cardBg(this@ArchiveActivity, Ui.SURFACE, 20)
            setPadding(Ui.dp(this@ArchiveActivity, 16), Ui.dp(this@ArchiveActivity, 14), Ui.dp(this@ArchiveActivity, 16), Ui.dp(this@ArchiveActivity, 14))
            addView(Ui.capsLabel(this@ArchiveActivity, "Reliability Ledger", Ui.SAGE, 9.5f))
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
                textSize = 11f
                setTextColor(Ui.DIM)
                setPadding(0, Ui.dp(this@ArchiveActivity, 6), 0, 0)
            })
        }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
            bottomMargin = Ui.dp(this@ArchiveActivity, 12)
        })

        // Lifetime 3D Monuments moved out of fixed chrome with shaded procedural vector previews.
        val monumentsCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = Ui.cardBg(this@ArchiveActivity, Ui.SURFACE, 18)
            setPadding(Ui.dp(this@ArchiveActivity, 14), Ui.dp(this@ArchiveActivity, 12), Ui.dp(this@ArchiveActivity, 14), Ui.dp(this@ArchiveActivity, 12))
            addView(LinearLayout(this@ArchiveActivity).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                addView(Ui.capsLabel(this@ArchiveActivity, "Lifetime Monuments \u00B7 3D", Ui.MUTED, 9.5f), LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
                addView(Ui.noBreak(TextView(this@ArchiveActivity).apply {
                    text = "TAP TO ORBIT"
                    typeface = Ui.MONO
                    textSize = 9.5f
                    setTextColor(Ui.DIM)
                }))
            })
            val tRow = LinearLayout(this@ArchiveActivity).apply {
                orientation = LinearLayout.HORIZONTAL
                setPadding(0, Ui.dp(this@ArchiveActivity, 10), 0, 0)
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
                    addView(MonumentGlyphView(this@ArchiveActivity, tr.milestone, earned))
                    addView(Ui.noBreak(TextView(this@ArchiveActivity).apply {
                        text = tr.milestone
                        typeface = Ui.MONO
                        textSize = 10.5f
                        setTextColor(if (earned) Ui.TEXT else Ui.DIM)
                        setPadding(0, Ui.dp(this@ArchiveActivity, 4), 0, 0)
                    }))
                    addView(Ui.noBreak(TextView(this@ArchiveActivity).apply {
                        text = if (earned) "EARNED" else "LOCKED"
                        typeface = Ui.MONO
                        textSize = 9.5f
                        setTextColor(if (earned) Ui.GOLD else Ui.DIM)
                    }))
                }
                tRow.addView(tCell, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                    if (idx < trophies.lastIndex) marginEnd = Ui.dp(this@ArchiveActivity, 8)
                })
            }
            addView(tRow)
        }
        body.addView(monumentsCard, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
            bottomMargin = Ui.dp(this@ArchiveActivity, 12)
        })

        // Archival Marks (hide unearned secret late-night seal so it never nudges sleep deprivation).
        val visibleMarks = ArchiveStore.passportStamps(this).filter { !it.secret || it.unlockedAtMs > 0L }
        body.addView(LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, 0, 0, Ui.dp(this@ArchiveActivity, 6))
            addView(Ui.capsLabel(this@ArchiveActivity, "Archival Marks", Ui.MUTED, 9.5f), LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
            addView(TextView(this@ArchiveActivity).apply {
                text = "${visibleMarks.count { it.unlockedAtMs > 0L }} / ${visibleMarks.size}"
                typeface = Ui.MONO
                textSize = 9.5f
                setTextColor(Ui.SAGE)
            })
        })
        for (pair in visibleMarks.chunked(2)) {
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
                    background = Ui.roundRect(Ui.SURFACE, Ui.dpf(this@ArchiveActivity, 14f), if (ok) Ui.SAGE_BORDER else Ui.LINE, hairline())
                    setPadding(Ui.dp(this@ArchiveActivity, 10), Ui.dp(this@ArchiveActivity, 11), Ui.dp(this@ArchiveActivity, 10), Ui.dp(this@ArchiveActivity, 11))
                    isClickable = true
                    setOnClickListener {
                        Toast.makeText(this@ArchiveActivity, if (ok) "${st.title}: earned" else st.requirement, Toast.LENGTH_SHORT).show()
                    }
                    addView(TextView(this@ArchiveActivity).apply {
                        text = st.symbol
                        typeface = Ui.MONO
                        textSize = 11f
                        gravity = Gravity.CENTER
                        setTextColor(if (ok) Ui.SAGE else Ui.DIM)
                        background = Ui.roundRect(if (ok) Ui.SAGE_SOFT else Ui.SURFACE_2, Ui.dpf(this@ArchiveActivity, 20f), if (ok) Ui.SAGE_BORDER else Ui.LINE_STRONG, hairline())
                    }, LinearLayout.LayoutParams(Ui.dp(this@ArchiveActivity, 40), Ui.dp(this@ArchiveActivity, 40)))
                    addView(TextView(this@ArchiveActivity).apply {
                        text = st.title
                        typeface = Ui.SANS_MEDIUM
                        textSize = 11.5f
                        setTextColor(if (ok) Ui.TEXT else Ui.DIM)
                        setPadding(0, Ui.dp(this@ArchiveActivity, 6), 0, 0)
                    })
                    addView(TextView(this@ArchiveActivity).apply {
                        text = if (ok) {
                            val cal = Calendar.getInstance().apply { timeInMillis = st.unlockedAtMs }
                            "${cal.get(Calendar.DAY_OF_MONTH)} ${BookShelfStore.formatMonthName(cal.get(Calendar.MONTH) + 1)}"
                        } else "locked"
                        typeface = Ui.MONO
                        textSize = 9.5f
                        setTextColor(Ui.MUTED)
                    })
                }
                row.addView(cell, lp)
            }
            body.addView(row)
        }

        // Read-only key matching Batch 6's automatic DailyReceipt paper tiers (replaces dead card-count unlocks).
        val paperKeyCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = Ui.cardBg(this@ArchiveActivity, Ui.SURFACE, 18)
            setPadding(Ui.dp(this@ArchiveActivity, 14), Ui.dp(this@ArchiveActivity, 12), Ui.dp(this@ArchiveActivity, 14), Ui.dp(this@ArchiveActivity, 10))
            addView(Ui.capsLabel(this@ArchiveActivity, "Receipt Paper (Auto \u00B7 % of Goal)", Ui.MUTED, 9.5f).apply {
                setPadding(0, 0, 0, Ui.dp(this@ArchiveActivity, 6))
            })
            val autoTiers = listOf(
                Triple("0%", "Ash Vellum", 0xFFE2E0D8.toInt()),
                Triple("1\u201349%", "Ledger Cream", 0xFFF3EFE2.toInt()),
                Triple("50\u201399%", "Aged Parchment", 0xFFEBDDC0.toInt()),
                Triple("100\u2013149%", "Celestial Indigo", 0xFF101829.toInt()),
                Triple("150%+", "Obsidian Gilt", 0xFF14120D.toInt())
            )
            for ((pctRange, name, swatchCol) in autoTiers) {
                addView(LinearLayout(this@ArchiveActivity).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    setPadding(0, Ui.dp(this@ArchiveActivity, 5), 0, Ui.dp(this@ArchiveActivity, 5))
                    addView(View(this@ArchiveActivity).apply {
                        background = Ui.roundRect(swatchCol, Ui.dpf(this@ArchiveActivity, 5f), Color.argb(64, 242, 240, 230), hairline())
                    }, LinearLayout.LayoutParams(Ui.dp(this@ArchiveActivity, 20), Ui.dp(this@ArchiveActivity, 20)).apply {
                        marginEnd = Ui.dp(this@ArchiveActivity, 10)
                    })
                    addView(TextView(this@ArchiveActivity).apply {
                        text = name
                        typeface = Ui.SANS_MEDIUM
                        textSize = 12f
                        setTextColor(Ui.TEXT)
                    }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
                    addView(Ui.noBreak(TextView(this@ArchiveActivity).apply {
                        text = pctRange
                        typeface = Ui.MONO
                        textSize = 9.5f
                        setTextColor(Ui.MUTED)
                    }))
                })
            }
        }
        body.addView(paperKeyCard, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
            topMargin = Ui.dp(this@ArchiveActivity, 4)
            bottomMargin = Ui.dp(this@ArchiveActivity, 12)
        })

        // Grade Ladder reference key directly in Ledger (no progress bar, no counts, no locks).
        val gradeKeyCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = Ui.cardBg(this@ArchiveActivity, Ui.SURFACE, 18)
            setPadding(Ui.dp(this@ArchiveActivity, 14), Ui.dp(this@ArchiveActivity, 12), Ui.dp(this@ArchiveActivity, 14), Ui.dp(this@ArchiveActivity, 11))
            addView(Ui.capsLabel(this@ArchiveActivity, "Grade Ladder \u00B7 Session Print Tiers", Ui.MUTED, 9.5f).apply {
                setPadding(0, 0, 0, Ui.dp(this@ArchiveActivity, 5))
            })
            for (g in 1..5) {
                addView(Ui.noBreak(TextView(this@ArchiveActivity).apply {
                    text = StampSpecs.gradeLabel(g)
                    typeface = Ui.MONO
                    textSize = 10.5f
                    setTextColor(if (g == 5) Ui.GOLD else Ui.TEXT)
                    setPadding(0, Ui.dp(this@ArchiveActivity, 3), 0, 0)
                }))
            }
            addView(TextView(this@ArchiveActivity).apply {
                text = "Gold appears only at G5 and never shares a second ink. Grades freeze once earned."
                typeface = Ui.SANS
                textSize = 10.5f
                setTextColor(Ui.MUTED)
                setPadding(0, Ui.dp(this@ArchiveActivity, 6), 0, 0)
            })
        }
        body.addView(gradeKeyCard, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
            bottomMargin = Ui.dp(this@ArchiveActivity, 12)
        })

        val mountedTotal = ArchiveStore.mountedCount(this)
        val lastBackupMs = Prefs.lastBackupAtMs(this)
        val backupDaysAgo = if (lastBackupMs > 0L) ((System.currentTimeMillis() - lastBackupMs) / 86_400_000L).toInt() else Int.MAX_VALUE
        if (mountedTotal >= 10 && backupDaysAgo >= 30) {
            body.addView(LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                background = Ui.cardBg(this@ArchiveActivity, Ui.SURFACE_2, 16, Ui.SAGE_BORDER)
                setPadding(Ui.dp(this@ArchiveActivity, 14), Ui.dp(this@ArchiveActivity, 11), Ui.dp(this@ArchiveActivity, 14), Ui.dp(this@ArchiveActivity, 11))
                isClickable = true
                setOnClickListener {
                    Toast.makeText(this@ArchiveActivity, "Open Settings \u2192 Backup & Restore to export JSON.", Toast.LENGTH_SHORT).show()
                }
                addView(LinearLayout(this@ArchiveActivity).apply {
                    orientation = LinearLayout.VERTICAL
                    addView(Ui.noBreak(TextView(this@ArchiveActivity).apply {
                        text = if (lastBackupMs <= 0L) "No local backup saved yet" else "Last backup ${backupDaysAgo}d ago"
                        typeface = Ui.SANS_MEDIUM
                        textSize = 12f
                        setTextColor(Ui.TEXT)
                    }))
                    addView(TextView(this@ArchiveActivity).apply {
                        text = "$mountedTotal local stamps \u00B7 export JSON in Settings to protect history."
                        typeface = Ui.SANS
                        textSize = 11f
                        setTextColor(Ui.MUTED)
                    })
                }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
                addView(VectorIconView(this@ArchiveActivity, IconKind.CHEVRON_RIGHT, Ui.SAGE, strokeDp = 1.9f), LinearLayout.LayoutParams(Ui.dp(this@ArchiveActivity, 14), Ui.dp(this@ArchiveActivity, 14)))
            }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                bottomMargin = Ui.dp(this@ArchiveActivity, 12)
            })
        }

        // Kept neutrally per owner decision until finalized (no red, no Early Exits label).
        val drafts = ArchiveStore.recentDrafts(this, 6)
        if (drafts.isNotEmpty()) {
            body.addView(Ui.capsLabel(this, "Unfinished Studies", Ui.MUTED, 9.5f).apply {
                setPadding(0, Ui.dp(this@ArchiveActivity, 4), 0, Ui.dp(this@ArchiveActivity, 6))
            })
            for (d in drafts) {
                body.addView(LinearLayout(this).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    background = Ui.roundRect(Ui.SURFACE, Ui.dpf(this@ArchiveActivity, 12f), Ui.LINE, hairline())
                    setPadding(Ui.dp(this@ArchiveActivity, 12), Ui.dp(this@ArchiveActivity, 9), Ui.dp(this@ArchiveActivity, 12), Ui.dp(this@ArchiveActivity, 9))
                    addView(Ui.singleLineEllipsize(TextView(this@ArchiveActivity).apply {
                        text = if (d.task.isNotBlank()) d.task else "Study session"
                        typeface = Ui.SANS_MEDIUM
                        textSize = 12f
                        setTextColor(Ui.TEXT)
                    }), LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
                    addView(Ui.noBreak(TextView(this@ArchiveActivity).apply {
                        text = "${d.elapsedMinutes}m kept \u00B7 of ${d.plannedMinutes}m"
                        typeface = Ui.MONO
                        textSize = 9.5f
                        setTextColor(Ui.MUTED)
                    }))
                }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                    bottomMargin = Ui.dp(this@ArchiveActivity, 6)
                })
            }
        }
    }

    private fun showQuickKeyDialog() {
        val dlg = Dialog(this)
        dlg.requestWindowFeature(Window.FEATURE_NO_TITLE)
        dlg.window?.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))

        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = View.LAYOUT_DIRECTION_LTR
            background = Ui.cardBg(this@ArchiveActivity, Ui.BG, 22, Ui.LINE_STRONG)
            setPadding(Ui.dp(this@ArchiveActivity, 18), Ui.dp(this@ArchiveActivity, 15), Ui.dp(this@ArchiveActivity, 18), Ui.dp(this@ArchiveActivity, 16))
        }
        card.addView(LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, 0, 0, Ui.dp(this@ArchiveActivity, 10))
            addView(TextView(this@ArchiveActivity).apply {
                text = "Archive Key"
                typeface = Ui.SERIF
                textSize = 19f
                setTextColor(Ui.TEXT)
            }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
            addView(Ui.circleIconButton(this@ArchiveActivity, IconKind.CLOSE, 34, 15) { dlg.dismiss() })
        })

        val notes = listOf(
            "BOOKS & NOTEBOOKS" to "Format rotates by month (JAN/APR/JUL/OCT Portrait, FEB/MAY/AUG/NOV Landscape, MAR/JUN/SEP/DEC Wide). Four fixed notebooks per book: W1 (1\u20137), W2 (8\u201314), W3 (15\u201321), W4 (22\u2013end). Swipe day-by-day or tap W1\u2013W4 chips.",
            "POSTMARK & ARC" to "Swiss Bridge postmark shows exact time window above, upright day/month in the bar (e.g. 4 JAN), and year below. Seal arc: diamond = hold resisted, hollow ring = pass.",
            "RARE HONORS" to "Imperforate Proof (>= 150m clean), Sovereign Day Folio (10h clean in one day), Se-tenant Pair (two clean 90m+ same day), and Golden Ex Libris (all 5 monthly stamps gilt).",
            "DAILY RECEIPT PAPER" to "Automatic by daily goal %: 0% Ash Vellum \u00B7 1\u201349% Cream \u00B7 50\u201399% Parchment \u00B7 100\u2013149% Indigo \u00B7 150%+ Obsidian Gilt."
        )
        for ((heading, bodyText) in notes) {
            card.addView(LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                background = Ui.roundRect(Ui.SURFACE, Ui.dpf(this@ArchiveActivity, 12f), Ui.LINE, hairline())
                setPadding(Ui.dp(this@ArchiveActivity, 12), Ui.dp(this@ArchiveActivity, 9), Ui.dp(this@ArchiveActivity, 12), Ui.dp(this@ArchiveActivity, 9))
                addView(Ui.capsLabel(this@ArchiveActivity, heading, Ui.SAGE, 8.8f))
                addView(TextView(this@ArchiveActivity).apply {
                    text = bodyText
                    typeface = Ui.SANS
                    textSize = 11f
                    setTextColor(Ui.MUTED)
                    setLineSpacing(Ui.dpf(this@ArchiveActivity, 1.5f), 1.2f)
                    setPadding(0, Ui.dp(this@ArchiveActivity, 3), 0, 0)
                })
            }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                bottomMargin = Ui.dp(this@ArchiveActivity, 8)
            })
        }
        card.addView(Ui.creamButton(this@ArchiveActivity, "Done") { dlg.dismiss() }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, Ui.dp(this, 46)).apply {
            topMargin = Ui.dp(this@ArchiveActivity, 4)
        })

        val scroller = ScrollView(this).apply {
            isVerticalScrollBarEnabled = false
            addView(card)
        }
        val wrap = FrameLayout(this).apply {
            setPadding(Ui.dp(this@ArchiveActivity, 16), 0, Ui.dp(this@ArchiveActivity, 16), 0)
            addView(scroller, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT))
        }
        dlg.setContentView(wrap)
        dlg.show()
        Ui.applyDialogSafeArea(this, dlg, wrap, scroller, 16, 12)
        Ui.animateDialogIn(card)
    }

    companion object {
        const val EXTRA_TAB = "extra_archive_tab"
        private const val STATE_TAB = "archive_tab"
        private const val STATE_BOOK_KEY = "archive_book_key"
        private const val STATE_OPEN_BOOK_KEY = "archive_open_book_key"
        private const val STATE_OPEN_BOOK_PAGE = "archive_open_book_page"
        private const val STATE_SHELF_SCROLL_X = "archive_shelf_scroll_x"
    }
}
