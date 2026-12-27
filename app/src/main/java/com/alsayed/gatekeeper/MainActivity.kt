package com.alsayed.gatekeeper

import android.app.Activity
import android.content.Intent
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.text.Editable
import android.text.InputType
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast

class MainActivity : Activity() {

    private var currentTab = 0
    private val selectedPackages = mutableSetOf<String>()
    private var allApps: List<Pair<String, String>> = emptyList()
    private var searchQuery = ""
    private var appFilterProtectedOnly = false
    private var editingApiKey = false
    private var focusDurationMin = 25

    private val handler = Handler(Looper.getMainLooper())
    private var tickerActive = false

    private lateinit var contentHost: FrameLayout
    private lateinit var tabContainers: List<LinearLayout>

    private var sessionCtaTextRef: TextView? = null
    private val openWindowTimerRefs = mutableMapOf<String, TextView>()
    private var appsCountLabelRef: TextView? = null
    private var appsListContainerRef: LinearLayout? = null
    private var focusEndsRef: TextView? = null

    private val liveTick = object : Runnable {
        override fun run() {
            if (currentTab == 0) {
                updateLiveTimers()
            } else if (currentTab == 2) {
                focusEndsRef?.text = "Ends around ${Ui.formatEndTime(focusDurationMin * 60_000L)}"
            }
            if (hasAnyLiveTimer()) {
                handler.postDelayed(this, 1000L)
            } else {
                tickerActive = false
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (!Prefs.isOnboarded(this)) {
            startActivity(Intent(this, OnboardingActivity::class.java))
            finish()
            return
        }
        Ui.applyDarkWindow(this)
        selectedPackages.clear()
        selectedPackages.addAll(Prefs.getBlockedPackages(this))
        allApps = loadLaunchableApps()
        buildShell()
        renderCurrentTab()
    }

    override fun onResume() {
        super.onResume()
        if (!Prefs.isSessionActive(this) && !Prefs.isSessionPaused(this)) {
            Prefs.settleSession(this)
        }
        selectedPackages.clear()
        selectedPackages.addAll(Prefs.getBlockedPackages(this))
        renderCurrentTab()
        startTickerIfNeeded()
    }

    override fun onPause() {
        handler.removeCallbacks(liveTick)
        tickerActive = false
        super.onPause()
    }

    private fun hasAnyLiveTimer(): Boolean {
        if (Prefs.isSessionActive(this) || currentTab == 2) return true
        val now = System.currentTimeMillis()
        return selectedPackages.any { Prefs.getExpiry(this, it) > now }
    }

    private fun startTickerIfNeeded() {
        if (tickerActive) return
        if (hasAnyLiveTimer()) {
            tickerActive = true
            handler.postDelayed(liveTick, 1000L)
        }
    }

    private fun updateLiveTimers() {
        val now = System.currentTimeMillis()
        val sessionActive = Prefs.isSessionActive(this)
        val sessionPaused = Prefs.isSessionPaused(this)
        sessionCtaTextRef?.text = when {
            sessionActive -> "Resume Session \u00B7 ${Ui.formatClock(Prefs.sessionLeftMs(this))}"
            sessionPaused -> "Session Paused \u00B7 ${Ui.formatClock(Prefs.pausedLeftMs(this))}"
            else -> "Start Focus Session"
        }

        var needRefresh = false
        for ((pkg, tv) in openWindowTimerRefs) {
            val left = Prefs.getExpiry(this, pkg) - now
            if (left <= 0L) {
                needRefresh = true
            } else {
                tv.text = Ui.formatClock(left)
            }
        }
        if (needRefresh) {
            renderTodayTab()
        }
    }

    private fun loadLaunchableApps(): List<Pair<String, String>> {
        val intent = Intent(Intent.ACTION_MAIN).apply {
            addCategory(Intent.CATEGORY_LAUNCHER)
        }
        val list = packageManager.queryIntentActivities(intent, 0)
            .map { it.loadLabel(packageManager).toString() to it.activityInfo.packageName }
            .filter { it.second != packageName }
            .distinctBy { it.second }
        return list.sortedWith(
            compareByDescending<Pair<String, String>> { selectedPackages.contains(it.second) }
                .thenBy { it.first.lowercase() }
        )
    }

    private fun buildShell() {
        val root = FrameLayout(this).apply {
            layoutDirection = View.LAYOUT_DIRECTION_LTR
            background = AmbientBackgroundDrawable()
        }

        contentHost = FrameLayout(this)
        root.addView(
            contentHost,
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
            )
        )

        val tabBarWrap = FrameLayout(this).apply {
            setPadding(Ui.dp(this@MainActivity, 14), 0, Ui.dp(this@MainActivity, 14), Ui.dp(this@MainActivity, 14))
        }

        val tabBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = Ui.roundRect(
                Color.parseColor("#E6131612"),
                Ui.dpf(this@MainActivity, 33f),
                Color.parseColor("#18F2F1E8"),
                Ui.dp(this@MainActivity, 1).coerceAtLeast(1)
            )
            setPadding(Ui.dp(this@MainActivity, 6), Ui.dp(this@MainActivity, 6), Ui.dp(this@MainActivity, 6), Ui.dp(this@MainActivity, 6))
        }

        val defs = listOf(
            "Today" to IconKind.TODAY,
            "Apps" to IconKind.APPS,
            "Focus" to IconKind.FOCUS,
            "Settings" to IconKind.SETTINGS
        )

        val built = mutableListOf<LinearLayout>()
        defs.forEachIndexed { idx, (label, kind) ->
            val iconView = VectorIconView(this, kind, Ui.DIM, filled = false, strokeDp = 1.75f)
            val labelTv = TextView(this).apply {
                text = label
                typeface = Ui.SANS_MEDIUM
                textSize = 10.5f
                gravity = Gravity.CENTER
                setPadding(0, Ui.dp(this@MainActivity, 3), 0, 0)
            }
            val item = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER
                isClickable = true
                isFocusable = true
                addView(iconView, LinearLayout.LayoutParams(Ui.dp(this@MainActivity, 20), Ui.dp(this@MainActivity, 20)))
                addView(labelTv)
                setOnClickListener {
                    IconAnim.tapBounce(this)
                    if (kind == IconKind.SETTINGS) {
                        IconAnim.spinOnce(iconView)
                    }
                    if (currentTab != idx) {
                        currentTab = idx
                        updateTabStyles()
                        renderCurrentTab()
                        startTickerIfNeeded()
                    }
                }
            }
            built.add(item)
            tabBar.addView(item, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f))
        }
        tabContainers = built
        updateTabStyles()

        tabBarWrap.addView(
            tabBar,
            FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, Ui.dp(this, 66))
        )

        root.addView(
            tabBarWrap,
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.WRAP_CONTENT,
                Gravity.BOTTOM
            )
        )

        setContentView(root)
        Ui.applyStatusBarInset(root)
    }

    private fun updateTabStyles() {
        val kinds = listOf(IconKind.TODAY, IconKind.APPS, IconKind.FOCUS, IconKind.SETTINGS)
        tabContainers.forEachIndexed { idx, view ->
            val active = idx == currentTab
            view.background = if (active) {
                Ui.roundRect(
                    Color.parseColor("#232A20"),
                    Ui.dpf(this, 26f),
                    Color.parseColor("#20C6D5B0"),
                    Ui.dp(this, 1).coerceAtLeast(1)
                )
            } else {
                null
            }
            val iconView = view.getChildAt(0) as VectorIconView
            val labelTv = view.getChildAt(1) as TextView
            iconView.setState(
                kind = kinds[idx],
                tintColor = if (active) Ui.SAGE else Ui.DIM,
                filled = active,
                strokeDp = if (active) 2.0f else 1.7f
            )
            labelTv.setTextColor(if (active) Ui.TEXT else Ui.DIM)
        }
    }

    private fun renderCurrentTab() {
        openWindowTimerRefs.clear()
        sessionCtaTextRef = null
        appsCountLabelRef = null
        appsListContainerRef = null
        focusEndsRef = null
        when (currentTab) {
            0 -> renderTodayTab()
            1 -> renderAppsTab()
            2 -> renderFocusTab()
            3 -> renderSettingsTab()
        }
    }

    private fun newTabScroll(): Pair<ScrollView, LinearLayout> {
        val scroll = ScrollView(this).apply {
            isVerticalScrollBarEnabled = false
        }
        val body = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = View.LAYOUT_DIRECTION_LTR
            setPadding(
                Ui.dp(this@MainActivity, 20),
                Ui.dp(this@MainActivity, 20),
                Ui.dp(this@MainActivity, 20),
                Ui.dp(this@MainActivity, 106)
            )
        }
        scroll.addView(body)
        return scroll to body
    }

    private fun renderTodayTab() {
        val (scroll, body) = newTabScroll()

        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, 0, 0, Ui.dp(this@MainActivity, 12))
        }

        val name = Prefs.getName(this).ifBlank { "friend" }
        val headerTexts = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            addView(TextView(this@MainActivity).apply {
                text = Ui.formatEnglishDate()
                typeface = Ui.SANS_MEDIUM
                textSize = 12f
                setTextColor(Ui.MUTED)
            })
            addView(TextView(this@MainActivity).apply {
                text = Ui.timeGreeting(name)
                typeface = Ui.SERIF
                textSize = 27f
                setTextColor(Ui.TEXT)
                setPadding(0, Ui.dp(this@MainActivity, 1), 0, 0)
            })
        }

        val markChip = FrameLayout(this).apply {
            background = Ui.roundRect(Ui.SURFACE, Ui.dpf(this@MainActivity, 12f), Ui.LINE, Ui.dp(this@MainActivity, 1).coerceAtLeast(1))
            addView(
                HourglassMarkView(this@MainActivity),
                FrameLayout.LayoutParams(Ui.dp(this@MainActivity, 22), Ui.dp(this@MainActivity, 22), Gravity.CENTER)
            )
        }

        header.addView(headerTexts, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        header.addView(markChip, LinearLayout.LayoutParams(Ui.dp(this, 38), Ui.dp(this, 38)))
        body.addView(header)

        val focusMin = Prefs.focusMinutesToday(this)
        val goalMin = Prefs.dailyGoalMinutes(this).let { if (it <= 0) 120 else it }
        val ratio = (focusMin.toFloat() / goalMin.toFloat()).coerceIn(0f, 1f)
        val goalDone = focusMin >= goalMin

        val ringSize = Ui.dp(this, 228)
        val ringFrame = FrameLayout(this).apply {
            layoutParams = LinearLayout.LayoutParams(ringSize, ringSize).apply {
                gravity = Gravity.CENTER_HORIZONTAL
                topMargin = Ui.dp(this@MainActivity, 4)
                bottomMargin = Ui.dp(this@MainActivity, 18)
            }
        }

        val ring = RingMeterView(this)
        ring.setProgress(ratio, animate = true)
        ringFrame.addView(ring, FrameLayout.LayoutParams(ringSize, ringSize))

        val centerBox = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            background = Ui.roundRect(Color.argb(215, 11, 13, 10), Ui.dpf(this@MainActivity, 28f))
            setPadding(Ui.dp(this@MainActivity, 18), Ui.dp(this@MainActivity, 10), Ui.dp(this@MainActivity, 18), Ui.dp(this@MainActivity, 10))
            addView(TextView(this@MainActivity).apply {
                text = Ui.formatDuration(focusMin)
                typeface = Ui.SERIF
                textSize = 39f
                setTextColor(Ui.TEXT)
                gravity = Gravity.CENTER
            })
            addView(TextView(this@MainActivity).apply {
                text = if (goalDone) "Daily goal reached" else "of ${Ui.formatDuration(goalMin)} daily goal"
                typeface = Ui.SANS_MEDIUM
                textSize = 11.5f
                setTextColor(if (goalDone) Ui.GREEN else Ui.MUTED)
                gravity = Gravity.CENTER
                setPadding(0, Ui.dp(this@MainActivity, 2), 0, 0)
            })
        }
        ringFrame.addView(
            centerBox,
            FrameLayout.LayoutParams(FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.CENTER)
        )
        body.addView(ringFrame)

        val permsGranted = Ui.countPermissionsGranted(this)
        if (permsGranted < 3) {
            val warnCard = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                background = Ui.cardBg(this@MainActivity, Color.parseColor("#1E1A12"), 18, Color.parseColor("#473A21"))
                setPadding(Ui.dp(this@MainActivity, 14), Ui.dp(this@MainActivity, 12), Ui.dp(this@MainActivity, 14), Ui.dp(this@MainActivity, 12))
                isClickable = true
                setOnClickListener {
                    IconAnim.tapBounce(this)
                    currentTab = 3
                    updateTabStyles()
                    renderCurrentTab()
                }
                addView(
                    Ui.iconChip(
                        this@MainActivity,
                        IconKind.SHIELD,
                        sizeDp = 30,
                        iconDp = 15,
                        tint = Ui.AMBER,
                        bg = Color.parseColor("#2A2215"),
                        border = Color.parseColor("#4A3B22"),
                        radiusDp = 9
                    ),
                    LinearLayout.LayoutParams(Ui.dp(this@MainActivity, 30), Ui.dp(this@MainActivity, 30)).apply {
                        marginEnd = Ui.dp(this@MainActivity, 10)
                    }
                )
                addView(TextView(this@MainActivity).apply {
                    text = "Permissions $permsGranted/3 — finish setup"
                    typeface = Ui.SANS_MEDIUM
                    textSize = 13f
                    setTextColor(Ui.AMBER)
                }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
                addView(
                    VectorIconView(this@MainActivity, IconKind.CHEVRON_RIGHT, Ui.CREAM, strokeDp = 2.0f),
                    LinearLayout.LayoutParams(Ui.dp(this@MainActivity, 16), Ui.dp(this@MainActivity, 16))
                )
            }
            body.addView(
                warnCard,
                LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                    bottomMargin = Ui.dp(this@MainActivity, 12)
                }
            )
        }

        val sessionActive = Prefs.isSessionActive(this)
        val sessionPaused = Prefs.isSessionPaused(this)
        val ctaLabel = when {
            sessionActive -> "Resume Session \u00B7 ${Ui.formatClock(Prefs.sessionLeftMs(this))}"
            sessionPaused -> "Session Paused \u00B7 ${Ui.formatClock(Prefs.pausedLeftMs(this))}"
            else -> "Start Focus Session"
        }
        val sessionBtn = if (sessionActive || sessionPaused) {
            Ui.sageButton(this, ctaLabel, IconKind.STOPWATCH) {
                startActivity(Intent(this, SessionActivity::class.java))
            }
        } else {
            Ui.creamButton(this, ctaLabel, IconKind.STOPWATCH) {
                startActivity(Intent(this, SessionActivity::class.java))
            }
        }
        sessionCtaTextRef = sessionBtn.getChildAt(1) as? TextView
        body.addView(
            sessionBtn,
            LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, Ui.dp(this, 54)).apply {
                bottomMargin = Ui.dp(this@MainActivity, 14)
            }
        )

        val now = System.currentTimeMillis()
        val activeUnlocks = selectedPackages
            .map { it to (Prefs.getExpiry(this, it) - now) }
            .filter { it.second > 0L }
            .sortedBy { it.second }

        if (activeUnlocks.isNotEmpty()) {
            val unlockCard = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                background = Ui.cardBg(this@MainActivity, Ui.SURFACE, 20)
                setPadding(Ui.dp(this@MainActivity, 16), Ui.dp(this@MainActivity, 14), Ui.dp(this@MainActivity, 16), Ui.dp(this@MainActivity, 14))
                addView(LinearLayout(this@MainActivity).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    setPadding(0, 0, 0, Ui.dp(this@MainActivity, 8))
                    addView(Ui.capsLabel(this@MainActivity, "Open Windows", Ui.SAGE), LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
                    addView(TextView(this@MainActivity).apply {
                        text = "Auto-locks at 00:00"
                        typeface = Ui.SANS
                        textSize = 11f
                        setTextColor(Ui.DIM)
                    })
                })
            }

            activeUnlocks.forEachIndexed { idx, (pkg, leftMs) ->
                if (idx > 0) unlockCard.addView(Ui.divider(this, 10))
                val row = LinearLayout(this).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    setPadding(0, Ui.dp(this@MainActivity, 4), 0, Ui.dp(this@MainActivity, 4))
                }
                val icon = ImageView(this).apply {
                    setImageDrawable(Ui.safeAppIcon(this@MainActivity, pkg))
                    scaleType = ImageView.ScaleType.FIT_CENTER
                }
                val label = TextView(this).apply {
                    text = Ui.safeAppLabel(this@MainActivity, pkg)
                    typeface = Ui.SANS_MEDIUM
                    textSize = 14f
                    setTextColor(Ui.TEXT)
                    setPadding(Ui.dp(this@MainActivity, 11), 0, Ui.dp(this@MainActivity, 8), 0)
                    Ui.singleLineEllipsize(this)
                }
                val timerTv = TextView(this).apply {
                    text = Ui.formatClock(leftMs)
                    typeface = Ui.SERIF
                    textSize = 18f
                    setTextColor(Ui.SAGE)
                    setPadding(0, 0, Ui.dp(this@MainActivity, 10), 0)
                }
                openWindowTimerRefs[pkg] = timerTv

                val lockBtn = Ui.pillAction(this, "Lock", Ui.ERROR_BG, Ui.RED, Ui.ERROR_LINE, IconKind.LOCK) {
                    Prefs.clearExpiry(this, pkg)
                    Toast.makeText(this, "${Ui.safeAppLabel(this, pkg)} locked", Toast.LENGTH_SHORT).show()
                    renderTodayTab()
                }

                row.addView(icon, LinearLayout.LayoutParams(Ui.dp(this, 32), Ui.dp(this, 32)))
                row.addView(label, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
                row.addView(timerTv)
                row.addView(lockBtn)
                unlockCard.addView(row)
            }

            body.addView(
                unlockCard,
                LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                    bottomMargin = Ui.dp(this@MainActivity, 12)
                }
            )
        }

        val streak = Prefs.streakCount(this)
        val streakCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = Ui.cardBg(this@MainActivity, Ui.SURFACE, 20)
            setPadding(Ui.dp(this@MainActivity, 18), Ui.dp(this@MainActivity, 16), Ui.dp(this@MainActivity, 18), Ui.dp(this@MainActivity, 14))
        }
        val streakHead = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, 0, 0, Ui.dp(this@MainActivity, 12))
            addView(
                VectorIconView(this@MainActivity, IconKind.FLAME, Ui.AMBER, strokeDp = 1.9f),
                LinearLayout.LayoutParams(Ui.dp(this@MainActivity, 18), Ui.dp(this@MainActivity, 18)).apply {
                    marginEnd = Ui.dp(this@MainActivity, 8)
                }
            )
            addView(TextView(this@MainActivity).apply {
                text = "$streak-day streak"
                typeface = Ui.SERIF
                textSize = 19f
                setTextColor(Ui.TEXT)
            }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
            addView(Ui.capsLabel(this@MainActivity, "This Week", Ui.AMBER, 9.5f))
        }
        streakCard.addView(streakHead)
        streakCard.addView(
            StreakBarView(this, streak),
            LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, Ui.dp(this, 10))
        )
        val daysRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, Ui.dp(this@MainActivity, 6), 0, 0)
            listOf("M", "T", "W", "T", "F", "S", "S").forEachIndexed { idx, d ->
                addView(TextView(this@MainActivity).apply {
                    text = d
                    typeface = Ui.SANS_MEDIUM
                    textSize = 10f
                    gravity = Gravity.CENTER
                    setTextColor(if (idx < streak.coerceIn(0, 7)) Ui.MUTED else Ui.DIM)
                }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
            }
        }
        streakCard.addView(daysRow)
        body.addView(
            streakCard,
            LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                bottomMargin = Ui.dp(this@MainActivity, 12)
            }
        )

        val statsRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
        }

        fun statCard(label: String, value: Int, accent: Int): LinearLayout {
            return LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                background = Ui.cardBg(this@MainActivity, Ui.SURFACE, 20)
                setPadding(Ui.dp(this@MainActivity, 18), Ui.dp(this@MainActivity, 16), Ui.dp(this@MainActivity, 18), Ui.dp(this@MainActivity, 16))
                addView(TextView(this@MainActivity).apply {
                    text = value.toString()
                    typeface = Ui.SERIF
                    textSize = 34f
                    setTextColor(Ui.TEXT)
                })
                addView(LinearLayout(this@MainActivity).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    setPadding(0, Ui.dp(this@MainActivity, 6), 0, 0)
                    addView(View(this@MainActivity).apply {
                        background = Ui.roundRect(accent, Ui.dpf(this@MainActivity, 4f))
                    }, LinearLayout.LayoutParams(Ui.dp(this@MainActivity, 7), Ui.dp(this@MainActivity, 7)).apply {
                        marginEnd = Ui.dp(this@MainActivity, 6)
                    })
                    addView(TextView(this@MainActivity).apply {
                        text = label
                        typeface = Ui.SANS_MEDIUM
                        textSize = 12f
                        setTextColor(Ui.MUTED)
                    })
                })
            }
        }

        statsRow.addView(
            statCard("Held today", Prefs.blocksToday(this), Ui.RED),
            LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginEnd = Ui.dp(this@MainActivity, 6)
            }
        )
        statsRow.addView(
            statCard("Passes granted", Prefs.passesToday(this), Ui.SAGE),
            LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginStart = Ui.dp(this@MainActivity, 6)
            }
        )
        body.addView(
            statsRow,
            LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                bottomMargin = Ui.dp(this@MainActivity, 12)
            }
        )

        val quoteCard = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            background = Ui.cardBg(this@MainActivity, Ui.SURFACE_2, 20)
            setPadding(0, Ui.dp(this@MainActivity, 16), Ui.dp(this@MainActivity, 18), Ui.dp(this@MainActivity, 16))
            addView(View(this@MainActivity).apply {
                setBackgroundColor(Ui.SAGE)
            }, LinearLayout.LayoutParams(Ui.dp(this@MainActivity, 2).coerceAtLeast(2), LinearLayout.LayoutParams.MATCH_PARENT).apply {
                marginEnd = Ui.dp(this@MainActivity, 16)
            })
            addView(LinearLayout(this@MainActivity).apply {
                orientation = LinearLayout.VERTICAL
                addView(TextView(this@MainActivity).apply {
                    text = "\u201CMy experience is what I agree to attend to.\u201D"
                    typeface = Ui.SERIF_ITALIC
                    textSize = 15.5f
                    setTextColor(Ui.TEXT)
                    setLineSpacing(Ui.dpf(this@MainActivity, 3f), 1.15f)
                })
                addView(TextView(this@MainActivity).apply {
                    text = "William James \u00B7 The Principles of Psychology"
                    typeface = Ui.SANS
                    textSize = 11f
                    setTextColor(Ui.DIM)
                    setPadding(0, Ui.dp(this@MainActivity, 7), 0, 0)
                })
            }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        }
        body.addView(quoteCard)

        contentHost.removeAllViews()
        contentHost.addView(scroll)
    }

    private fun renderAppsTab() {
        val (scroll, body) = newTabScroll()

        val headRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, 0, 0, Ui.dp(this@MainActivity, 12))
        }
        headRow.addView(TextView(this).apply {
            text = "Apps"
            typeface = Ui.SERIF
            textSize = 29f
            setTextColor(Ui.TEXT)
        }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))

        val countBadge = TextView(this).apply {
            text = "${selectedPackages.size} protected"
            typeface = Ui.SANS_MEDIUM
            textSize = 11.5f
            setTextColor(Ui.SAGE)
            background = Ui.roundRect(Color.parseColor("#1F281C"), Ui.dpf(this@MainActivity, 99f), Color.parseColor("#303D2B"), Ui.dp(this@MainActivity, 1).coerceAtLeast(1))
            setPadding(Ui.dp(this@MainActivity, 12), Ui.dp(this@MainActivity, 5), Ui.dp(this@MainActivity, 12), Ui.dp(this@MainActivity, 5))
        }
        appsCountLabelRef = countBadge
        headRow.addView(countBadge)
        body.addView(headRow)

        val searchFrame = FrameLayout(this).apply {
            background = Ui.roundRect(Ui.SURFACE, Ui.dpf(this@MainActivity, 24f), Ui.LINE, Ui.dp(this@MainActivity, 1).coerceAtLeast(1))
        }
        searchFrame.addView(
            VectorIconView(this, IconKind.SEARCH, Ui.DIM, strokeDp = 2.0f),
            FrameLayout.LayoutParams(Ui.dp(this, 16), Ui.dp(this, 16), Gravity.START or Gravity.CENTER_VERTICAL).apply {
                marginStart = Ui.dp(this@MainActivity, 16)
            }
        )
        val searchBox = EditText(this).apply {
            hint = "Search apps..."
            setText(searchQuery)
            setHintTextColor(Ui.DIM)
            setTextColor(Ui.TEXT)
            typeface = Ui.SANS
            textSize = 14f
            isSingleLine = true
            background = null
            setPadding(Ui.dp(this@MainActivity, 42), 0, Ui.dp(this@MainActivity, 16), 0)
        }
        searchFrame.addView(searchBox, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, Ui.dp(this, 46)))
        body.addView(
            searchFrame,
            LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, Ui.dp(this, 46)).apply {
                bottomMargin = Ui.dp(this@MainActivity, 12)
            }
        )

        val segWrap = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            background = Ui.roundRect(Ui.SURFACE, Ui.dpf(this@MainActivity, 99f), Ui.LINE, Ui.dp(this@MainActivity, 1).coerceAtLeast(1))
            setPadding(Ui.dp(this@MainActivity, 3), Ui.dp(this@MainActivity, 3), Ui.dp(this@MainActivity, 3), Ui.dp(this@MainActivity, 3))
        }
        val allSeg = TextView(this).apply {
            text = "All Apps"
            typeface = Ui.SANS_MEDIUM
            textSize = 12f
            setPadding(Ui.dp(this@MainActivity, 14), Ui.dp(this@MainActivity, 6), Ui.dp(this@MainActivity, 14), Ui.dp(this@MainActivity, 6))
            isClickable = true
        }
        val protSeg = TextView(this).apply {
            text = "Protected"
            typeface = Ui.SANS_MEDIUM
            textSize = 12f
            setPadding(Ui.dp(this@MainActivity, 14), Ui.dp(this@MainActivity, 6), Ui.dp(this@MainActivity, 14), Ui.dp(this@MainActivity, 6))
            isClickable = true
        }
        fun refreshSeg() {
            allSeg.background = if (!appFilterProtectedOnly) Ui.roundRect(Ui.SURFACE_3, Ui.dpf(this, 99f)) else null
            allSeg.setTextColor(if (!appFilterProtectedOnly) Ui.TEXT else Ui.MUTED)
            protSeg.background = if (appFilterProtectedOnly) Ui.roundRect(Ui.SURFACE_3, Ui.dpf(this, 99f)) else null
            protSeg.setTextColor(if (appFilterProtectedOnly) Ui.TEXT else Ui.MUTED)
        }
        allSeg.setOnClickListener {
            appFilterProtectedOnly = false
            refreshSeg()
            populateAppsList()
        }
        protSeg.setOnClickListener {
            appFilterProtectedOnly = true
            refreshSeg()
            populateAppsList()
        }
        refreshSeg()
        segWrap.addView(allSeg)
        segWrap.addView(protSeg)
        body.addView(
            LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                addView(segWrap)
            },
            LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                bottomMargin = Ui.dp(this@MainActivity, 12)
            }
        )

        val listCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = Ui.cardBg(this@MainActivity, Ui.SURFACE, 20)
            setPadding(Ui.dp(this@MainActivity, 14), Ui.dp(this@MainActivity, 4), Ui.dp(this@MainActivity, 14), Ui.dp(this@MainActivity, 4))
        }
        appsListContainerRef = listCard
        body.addView(listCard)

        populateAppsList()

        searchBox.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                searchQuery = s?.toString() ?: ""
                populateAppsList()
            }
            override fun afterTextChanged(s: Editable?) {}
        })

        contentHost.removeAllViews()
        contentHost.addView(scroll)
    }

    private fun populateAppsList() {
        val container = appsListContainerRef ?: return
        container.removeAllViews()

        val q = searchQuery.trim().lowercase()
        val filtered = allApps
            .filter { !appFilterProtectedOnly || selectedPackages.contains(it.second) }
            .filter { q.isEmpty() || it.first.lowercase().contains(q) || it.second.lowercase().contains(q) }

        if (filtered.isEmpty()) {
            container.addView(TextView(this).apply {
                text = "No apps match."
                typeface = Ui.SANS
                textSize = 14f
                setTextColor(Ui.DIM)
                gravity = Gravity.CENTER
                setPadding(0, Ui.dp(this@MainActivity, 24), 0, Ui.dp(this@MainActivity, 24))
            })
            return
        }

        filtered.forEachIndexed { idx, (label, pkg) ->
            if (idx > 0) container.addView(Ui.divider(this, 0))
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(Ui.dp(this@MainActivity, 2), Ui.dp(this@MainActivity, 12), Ui.dp(this@MainActivity, 2), Ui.dp(this@MainActivity, 12))
            }

            val icon = ImageView(this).apply {
                setImageDrawable(Ui.safeAppIcon(this@MainActivity, pkg))
                scaleType = ImageView.ScaleType.FIT_CENTER
            }

            val info = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(Ui.dp(this@MainActivity, 12), 0, Ui.dp(this@MainActivity, 12), 0)
                addView(TextView(this@MainActivity).apply {
                    text = label
                    typeface = Ui.SANS_MEDIUM
                    textSize = 14f
                    setTextColor(Ui.TEXT)
                    Ui.singleLineEllipsize(this)
                })
                addView(TextView(this@MainActivity).apply {
                    text = pkg
                    typeface = Ui.SANS
                    textSize = 10.5f
                    setTextColor(Ui.DIM)
                    Ui.singleLineEllipsize(this)
                })
            }

            val toggle = Ui.toggleSwitch(this, selectedPackages.contains(pkg)) { checked ->
                if (checked) {
                    selectedPackages.add(pkg)
                    persistBlockedApps()
                } else {
                    UnblockChallenge.request(this, label, onPassed = { selectedPackages.remove(pkg); persistBlockedApps() }, onClosed = { populateAppsList() })
                }
            }

            row.addView(icon, LinearLayout.LayoutParams(Ui.dp(this, 36), Ui.dp(this, 36)))
            row.addView(info, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
            row.addView(toggle)
            container.addView(row)
        }
    }

    /** بيثبّت القايمة المقيدة بعد أي تغيير، ويحدّث عدّادها في تاب التطبيقات. */
    private fun persistBlockedApps() {
        Prefs.setBlockedPackages(this, selectedPackages)
        appsCountLabelRef?.text = "${selectedPackages.size} protected"
    }

    private fun renderFocusTab() {
        val (scroll, body) = newTabScroll()
        val sessionLive = Prefs.isSessionActive(this) || Prefs.isSessionPaused(this)

        body.addView(TextView(this).apply {
            text = "Focus"
            typeface = Ui.SERIF
            textSize = 29f
            setTextColor(Ui.TEXT)
        })
        body.addView(TextView(this).apply {
            text = "Keep distracting apps strictly closed until your session ends."
            typeface = Ui.SANS
            textSize = 13.5f
            setTextColor(Ui.MUTED)
            setPadding(0, Ui.dp(this@MainActivity, 4), 0, 0)
        })

        val centerBlock = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(0, Ui.dp(this@MainActivity, 38), 0, Ui.dp(this@MainActivity, 8))
        }
        centerBlock.addView(Ui.capsLabel(this, "Session Length", Ui.SAGE))

        val heroTv = TextView(this).apply {
            text = if (focusDurationMin % 60 == 0 && focusDurationMin >= 60) "${focusDurationMin / 60}h" else "${focusDurationMin}m"
            typeface = Ui.SERIF
            textSize = 66f
            setTextColor(Ui.TEXT)
            gravity = Gravity.CENTER
            setPadding(0, Ui.dp(this@MainActivity, 8), 0, Ui.dp(this@MainActivity, 4))
        }
        val endsTv = TextView(this).apply {
            text = "Ends around ${Ui.formatEndTime(focusDurationMin * 60_000L)}"
            typeface = Ui.SANS
            textSize = 13f
            setTextColor(Ui.MUTED)
            gravity = Gravity.CENTER
        }
        focusEndsRef = endsTv
        centerBlock.addView(heroTv)
        centerBlock.addView(endsTv)
        body.addView(centerBlock)

        val customInput = EditText(this).apply {
            hint = "1 to 600 min"
            setHintTextColor(Ui.DIM)
            setTextColor(Ui.TEXT)
            typeface = Ui.SANS_MEDIUM
            textSize = 15f
            gravity = Gravity.CENTER
            inputType = InputType.TYPE_CLASS_NUMBER
            isSingleLine = true
            visibility = View.GONE
            background = Ui.roundRect(Ui.SURFACE, Ui.dpf(this@MainActivity, 18f), Ui.SAGE, Ui.dp(this@MainActivity, 1).coerceAtLeast(1))
            setPadding(Ui.dp(this@MainActivity, 16), Ui.dp(this@MainActivity, 10), Ui.dp(this@MainActivity, 16), Ui.dp(this@MainActivity, 10))
        }

        val chipsRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            setPadding(0, Ui.dp(this@MainActivity, 18), 0, 0)
        }
        val presets = listOf(25, 50, 90, -1)
        val chipTvs = mutableListOf<Pair<Int, TextView>>()
        var customOpen = false

        fun refreshChips() {
            chipTvs.forEach { (m, tv) ->
                val active = if (m == -1) customOpen else (!customOpen && focusDurationMin == m)
                tv.background = Ui.roundRect(
                    if (active) Ui.CREAM else Ui.SURFACE,
                    Ui.dpf(this, 99f),
                    if (active) Ui.CREAM else Ui.LINE,
                    Ui.dp(this, 1).coerceAtLeast(1)
                )
                tv.setTextColor(if (active) Ui.INK else Ui.TEXT)
            }
            customInput.visibility = if (customOpen) View.VISIBLE else View.GONE
        }

        presets.forEach { m ->
            val tv = TextView(this).apply {
                text = if (m == -1) "Custom" else "${m}m"
                typeface = Ui.SANS_MEDIUM
                textSize = 13.5f
                setPadding(Ui.dp(this@MainActivity, 17), Ui.dp(this@MainActivity, 10), Ui.dp(this@MainActivity, 17), Ui.dp(this@MainActivity, 10))
                isClickable = true
                setOnClickListener {
                    IconAnim.tapBounce(this)
                    if (m == -1) {
                        customOpen = true
                    } else {
                        customOpen = false
                        focusDurationMin = m
                        heroTv.text = "${m}m"
                        endsTv.text = "Ends around ${Ui.formatEndTime(m * 60_000L)}"
                    }
                    refreshChips()
                }
            }
            chipTvs.add(m to tv)
            chipsRow.addView(tv, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                marginStart = Ui.dp(this@MainActivity, 4)
                marginEnd = Ui.dp(this@MainActivity, 4)
            })
        }
        refreshChips()
        body.addView(chipsRow)
        body.addView(
            customInput,
            LinearLayout.LayoutParams(Ui.dp(this, 180), Ui.dp(this, 46)).apply {
                gravity = Gravity.CENTER_HORIZONTAL
                topMargin = Ui.dp(this@MainActivity, 12)
            }
        )

        val blocked = selectedPackages.toList()
        val appsCard = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = Ui.cardBg(this@MainActivity, Ui.SURFACE, 20)
            setPadding(Ui.dp(this@MainActivity, 16), Ui.dp(this@MainActivity, 14), Ui.dp(this@MainActivity, 16), Ui.dp(this@MainActivity, 14))
        }
        val stack = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            blocked.take(3).forEachIndexed { idx, pkg ->
                val iv = ImageView(this@MainActivity).apply {
                    setImageDrawable(Ui.safeAppIcon(this@MainActivity, pkg))
                    scaleType = ImageView.ScaleType.FIT_CENTER
                }
                addView(iv, LinearLayout.LayoutParams(Ui.dp(this@MainActivity, 24), Ui.dp(this@MainActivity, 24)).apply {
                    if (idx > 0) marginStart = Ui.dp(this@MainActivity, -6)
                })
            }
        }
        appsCard.addView(stack, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
            marginEnd = Ui.dp(this@MainActivity, 10)
        })
        appsCard.addView(LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            addView(TextView(this@MainActivity).apply {
                text = if (blocked.isEmpty()) "No apps blocked" else "${blocked.size} apps blocked"
                typeface = Ui.SANS_MEDIUM
                textSize = 13.5f
                setTextColor(Ui.TEXT)
            })
            addView(TextView(this@MainActivity).apply {
                text = "No Gatekeeper passes allowed"
                typeface = Ui.SANS
                textSize = 11.5f
                setTextColor(Ui.DIM)
            })
        }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        appsCard.addView(Ui.pillAction(this, "Edit") {
            currentTab = 1
            updateTabStyles()
            renderCurrentTab()
        })
        body.addView(
            appsCard,
            LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                topMargin = Ui.dp(this@MainActivity, 28)
                bottomMargin = Ui.dp(this@MainActivity, 16)
            }
        )

        val btnLabel = if (sessionLive) "Open Active Session" else "Start Focus Session"
        body.addView(Ui.creamButton(this, btnLabel, IconKind.PLAY) {
            if (!sessionLive) {
                val minutes = if (customOpen) {
                    val p = customInput.text.toString().trim().toIntOrNull()
                    if (p == null || p !in 1..600) {
                        Toast.makeText(this, "Enter a number from 1 to 600", Toast.LENGTH_SHORT).show()
                        return@creamButton
                    }
                    p
                } else {
                    focusDurationMin
                }
                Prefs.startSession(this, minutes)
            }
            startActivity(Intent(this, SessionActivity::class.java))
        })

        contentHost.removeAllViews()
        contentHost.addView(scroll)
    }

    @Suppress("DEPRECATION")
    private fun renderSettingsTab() {
        val (scroll, body) = newTabScroll()

        val permsGranted = Ui.countPermissionsGranted(this)
        val headRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, 0, 0, Ui.dp(this@MainActivity, 14))
            addView(TextView(this@MainActivity).apply {
                text = "Settings"
                typeface = Ui.SERIF
                textSize = 29f
                setTextColor(Ui.TEXT)
            }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
            addView(Ui.statusBadge(this@MainActivity, "$permsGranted/3 Ready", permsGranted == 3))
        }
        body.addView(headRow)

        val permsCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = Ui.cardBg(this@MainActivity, Ui.SURFACE, 20)
            setPadding(Ui.dp(this@MainActivity, 16), Ui.dp(this@MainActivity, 14), Ui.dp(this@MainActivity, 16), Ui.dp(this@MainActivity, 14))
            addView(Ui.capsLabel(this@MainActivity, "Permissions", Ui.MUTED).apply {
                setPadding(0, 0, 0, Ui.dp(this@MainActivity, 8))
            })
        }

        fun permRow(icon: IconKind, title: String, desc: String, ok: Boolean, onTap: () -> Unit) {
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                isClickable = true
                isFocusable = true
                setPadding(0, Ui.dp(this@MainActivity, 9), 0, Ui.dp(this@MainActivity, 9))
                setOnClickListener {
                    IconAnim.tapBounce(this)
                    try {
                        onTap()
                    } catch (_: Exception) {
                    }
                }
            }
            row.addView(
                Ui.iconChip(
                    this,
                    icon,
                    tint = if (ok) Ui.GREEN else Ui.AMBER,
                    bg = if (ok) Color.parseColor("#182317") else Color.parseColor("#231E14"),
                    border = if (ok) Color.parseColor("#2B3E28") else Color.parseColor("#3E331F")
                ),
                LinearLayout.LayoutParams(Ui.dp(this, 36), Ui.dp(this, 36)).apply {
                    marginEnd = Ui.dp(this@MainActivity, 12)
                }
            )
            row.addView(LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(0, 0, Ui.dp(this@MainActivity, 8), 0)
                addView(TextView(this@MainActivity).apply {
                    text = title
                    typeface = Ui.SANS_MEDIUM
                    textSize = 13.5f
                    setTextColor(Ui.TEXT)
                })
                addView(TextView(this@MainActivity).apply {
                    text = desc
                    typeface = Ui.SANS
                    textSize = 11.5f
                    setTextColor(Ui.MUTED)
                    setPadding(0, Ui.dp(this@MainActivity, 1), 0, 0)
                })
            }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
            row.addView(Ui.statusBadge(this, if (ok) "On" else "Enable", ok))
            permsCard.addView(row)
        }

        permRow(
            IconKind.SHIELD,
            "Accessibility Service",
            "Detects blocked apps & locks them",
            Ui.isAccessibilityEnabled(this)
        ) {
            startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
        }
        permsCard.addView(Ui.divider(this, 2))
        permRow(
            IconKind.LAYERS,
            "Display over other apps",
            "Opens Check In reliably above apps",
            Ui.canDrawOverlays(this)
        ) {
            startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")))
        }
        permsCard.addView(Ui.divider(this, 2))
        permRow(
            IconKind.BATTERY,
            "Unrestricted Battery",
            "Prevents timer delays \u00B7 <1% / day",
            Ui.isBatteryUnrestricted(this)
        ) {
            startActivity(Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:$packageName")))
        }

        body.addView(
            permsCard,
            LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                bottomMargin = Ui.dp(this@MainActivity, 12)
            }
        )

        val apiCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = Ui.cardBg(this@MainActivity, Ui.SURFACE, 20)
            setPadding(Ui.dp(this@MainActivity, 16), Ui.dp(this@MainActivity, 16), Ui.dp(this@MainActivity, 16), Ui.dp(this@MainActivity, 16))
        }

        val currentKey = Prefs.getApiKey(this)
        val hasKey = currentKey.length >= 10
        apiCard.addView(LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            addView(Ui.capsLabel(this@MainActivity, "Gemini API", Ui.MUTED), LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
            addView(TextView(this@MainActivity).apply {
                text = if (hasKey) "Connected" else "Missing"
                typeface = Ui.SANS_MEDIUM
                textSize = 11.5f
                setTextColor(if (hasKey) Ui.GREEN else Ui.RED)
            })
        })

        if (!editingApiKey && hasKey) {
            val masked = "\u2022\u2022\u2022\u2022\u2022\u2022\u2022\u2022${currentKey.takeLast(4)}"
            apiCard.addView(LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(0, Ui.dp(this@MainActivity, 12), 0, 0)
                addView(Ui.iconChip(this@MainActivity, IconKind.KEY), LinearLayout.LayoutParams(Ui.dp(this@MainActivity, 36), Ui.dp(this@MainActivity, 36)).apply {
                    marginEnd = Ui.dp(this@MainActivity, 12)
                })
                addView(TextView(this@MainActivity).apply {
                    text = masked
                    typeface = Ui.SANS_MEDIUM
                    textSize = 13.5f
                    letterSpacing = 0.08f
                    setTextColor(Ui.TEXT)
                }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
                addView(Ui.pillAction(this@MainActivity, "Change") {
                    editingApiKey = true
                    renderSettingsTab()
                })
            })
        } else {
            val keyInput = EditText(this).apply {
                hint = "Paste Gemini API key..."
                setText(currentKey)
                setHintTextColor(Ui.DIM)
                setTextColor(Ui.TEXT)
                typeface = Ui.SANS
                textSize = 13f
                isSingleLine = true
                inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD
                background = Ui.roundRect(Ui.SURFACE_2, Ui.dpf(this@MainActivity, 14f), Ui.LINE, Ui.dp(this@MainActivity, 1).coerceAtLeast(1))
                setPadding(Ui.dp(this@MainActivity, 14), Ui.dp(this@MainActivity, 12), Ui.dp(this@MainActivity, 14), Ui.dp(this@MainActivity, 12))
            }
            apiCard.addView(
                keyInput,
                LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                    topMargin = Ui.dp(this@MainActivity, 12)
                    bottomMargin = Ui.dp(this@MainActivity, 10)
                }
            )
            apiCard.addView(LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.END
                if (hasKey) {
                    addView(Ui.ghostButton(this@MainActivity, "Cancel") {
                        editingApiKey = false
                        renderSettingsTab()
                    })
                }
                addView(Ui.pillAction(this@MainActivity, "Save Key", Ui.SAGE, Ui.INK, null) {
                    val v = keyInput.text.toString().trim()
                    if (v.length < 10) {
                        Toast.makeText(this@MainActivity, "Key must be at least 10 characters", Toast.LENGTH_SHORT).show()
                        return@pillAction
                    }
                    Prefs.setApiKey(this@MainActivity, v)
                    editingApiKey = false
                    Toast.makeText(this@MainActivity, "API key saved", Toast.LENGTH_SHORT).show()
                    renderSettingsTab()
                })
            })
        }

        val langChip = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = Ui.roundRect(Ui.SURFACE_2, Ui.dpf(this@MainActivity, 99f), Ui.LINE, Ui.dp(this@MainActivity, 1).coerceAtLeast(1))
            setPadding(Ui.dp(this@MainActivity, 10), Ui.dp(this@MainActivity, 5), Ui.dp(this@MainActivity, 10), Ui.dp(this@MainActivity, 5))
            addView(
                VectorIconView(this@MainActivity, IconKind.GLOBE, Ui.MUTED, strokeDp = 1.8f),
                LinearLayout.LayoutParams(Ui.dp(this@MainActivity, 12), Ui.dp(this@MainActivity, 12)).apply {
                    marginEnd = Ui.dp(this@MainActivity, 6)
                }
            )
            addView(TextView(this@MainActivity).apply {
                text = "UI: English \u00B7 Gatekeeper: Egyptian Arabic"
                typeface = Ui.SANS_MEDIUM
                textSize = 11f
                setTextColor(Ui.MUTED)
            })
        }
        apiCard.addView(
            LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                addView(langChip)
            },
            LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                topMargin = Ui.dp(this@MainActivity, 12)
            }
        )

        body.addView(
            apiCard,
            LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                bottomMargin = Ui.dp(this@MainActivity, 12)
            }
        )

        val versionName = try {
            packageManager.getPackageInfo(packageName, 0).versionName ?: "1.0"
        } catch (_: Exception) {
            "1.0"
        }

        val aboutCard = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = Ui.cardBg(this@MainActivity, Ui.SURFACE, 20)
            setPadding(Ui.dp(this@MainActivity, 16), Ui.dp(this@MainActivity, 16), Ui.dp(this@MainActivity, 16), Ui.dp(this@MainActivity, 16))
            addView(LinearLayout(this@MainActivity).apply {
                orientation = LinearLayout.VERTICAL
                addView(Ui.capsLabel(this@MainActivity, "Awareness", Ui.MUTED))
                addView(TextView(this@MainActivity).apply {
                    text = "Version $versionName \u00B7 Local-only storage"
                    typeface = Ui.SANS
                    textSize = 12f
                    setTextColor(Ui.DIM)
                    setPadding(0, Ui.dp(this@MainActivity, 4), 0, 0)
                })
            }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
            addView(Ui.pillAction(this@MainActivity, "Setup", Ui.SURFACE_2, Ui.TEXT, Ui.LINE, IconKind.ROTATE) {
                startActivity(Intent(this@MainActivity, OnboardingActivity::class.java))
            })
        }
        body.addView(aboutCard)

        contentHost.removeAllViews()
        contentHost.addView(scroll)
    }
}
