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
    private var editingApiKey = false

    private val handler = Handler(Looper.getMainLooper())
    private var tickerActive = false

    private lateinit var contentHost: FrameLayout
    private lateinit var tabViews: List<LinearLayout>

    private val liveTick = object : Runnable {
        override fun run() {
            if (currentTab == 0) {
                updateLiveTimers()
            }
            if (hasAnyLiveTimer()) {
                handler.postDelayed(this, 1000L)
            } else {
                tickerActive = false
            }
        }
    }

    private var sessionBtnRef: TextView? = null
    private val openWindowTimerRefs = mutableMapOf<String, TextView>()
    private var appsCountLabelRef: TextView? = null
    private var appsListContainerRef: LinearLayout? = null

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
        if (Prefs.isSessionActive(this)) return true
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
        sessionBtnRef?.let { btn ->
            btn.text = when {
                sessionActive -> "كمّل الجلسة · ${Ui.formatClock(Prefs.sessionLeftMs(this))}"
                sessionPaused -> "الجلسة متوقفة · ${Ui.formatClock(Prefs.pausedLeftMs(this))}"
                else -> "ابدأ جلسة تركيز"
            }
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
            layoutDirection = View.LAYOUT_DIRECTION_RTL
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
            setPadding(Ui.dp(this@MainActivity, 18), 0, Ui.dp(this@MainActivity, 18), Ui.dp(this@MainActivity, 14))
        }

        val tabBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutDirection = View.LAYOUT_DIRECTION_RTL
            background = Ui.roundRect(
                Color.parseColor("#F0141713"),
                Ui.dpf(this@MainActivity, 33f),
                Ui.LINE,
                Ui.dp(this@MainActivity, 1).coerceAtLeast(1)
            )
            setPadding(Ui.dp(this@MainActivity, 8), Ui.dp(this@MainActivity, 6), Ui.dp(this@MainActivity, 8), Ui.dp(this@MainActivity, 6))
        }

        val items = listOf(
            "النهاردة" to "◐",
            "التطبيقات" to "⊞",
            "الإعدادات" to "⚙"
        )

        val builtTabs = mutableListOf<LinearLayout>()
        items.forEachIndexed { idx, (label, icon) ->
            val t = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER
                isClickable = true
                isFocusable = true
                setOnClickListener {
                    if (currentTab != idx) {
                        currentTab = idx
                        updateTabStyles()
                        renderCurrentTab()
                    }
                }
                addView(TextView(this@MainActivity).apply {
                    text = icon
                    textSize = 18f
                    gravity = Gravity.CENTER
                })
                addView(TextView(this@MainActivity).apply {
                    text = label
                    typeface = Ui.SANS_MEDIUM
                    textSize = 11f
                    gravity = Gravity.CENTER
                    setPadding(0, Ui.dp(this@MainActivity, 2), 0, 0)
                })
            }
            builtTabs.add(t)
            tabBar.addView(t, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f))
        }
        tabViews = builtTabs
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
    }

    private fun updateTabStyles() {
        tabViews.forEachIndexed { idx, view ->
            val active = idx == currentTab
            view.background = if (active) {
                Ui.roundRect(Color.parseColor("#21271F"), Ui.dpf(this, 26f))
            } else {
                null
            }
            val iconTv = view.getChildAt(0) as TextView
            val labelTv = view.getChildAt(1) as TextView
            iconTv.setTextColor(if (active) Ui.SAGE else Ui.DIM)
            labelTv.setTextColor(if (active) Ui.TEXT else Ui.DIM)
        }
    }

    private fun renderCurrentTab() {
        openWindowTimerRefs.clear()
        sessionBtnRef = null
        appsCountLabelRef = null
        appsListContainerRef = null
        when (currentTab) {
            0 -> renderTodayTab()
            1 -> renderAppsTab()
            2 -> renderSettingsTab()
        }
    }

    private fun newTabScroll(): Pair<ScrollView, LinearLayout> {
        val scroll = ScrollView(this).apply {
            isVerticalScrollBarEnabled = false
        }
        val body = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = View.LAYOUT_DIRECTION_RTL
            setPadding(
                Ui.dp(this@MainActivity, 20),
                Ui.dp(this@MainActivity, 22),
                Ui.dp(this@MainActivity, 20),
                Ui.dp(this@MainActivity, 104)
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
            setPadding(0, 0, 0, Ui.dp(this@MainActivity, 14))
        }

        val name = Prefs.getName(this).ifBlank { "صاحبي" }
        val headerTexts = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            addView(TextView(this@MainActivity).apply {
                text = Ui.formatArabicDate()
                typeface = Ui.SANS_MEDIUM
                textSize = 12.5f
                setTextColor(Ui.MUTED)
            })
            addView(TextView(this@MainActivity).apply {
                text = "أهلاً يا $name"
                typeface = Ui.SERIF
                textSize = 25f
                setTextColor(Ui.TEXT)
                setPadding(0, Ui.dp(this@MainActivity, 2), 0, 0)
            })
        }

        header.addView(headerTexts, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        header.addView(BrandMarkView(this), LinearLayout.LayoutParams(Ui.dp(this, 28), Ui.dp(this, 28)))
        body.addView(header)

        val focusMin = Prefs.focusMinutesToday(this)
        val goalMin = Prefs.dailyGoalMinutes(this).let { if (it <= 0) 120 else it }
        val ratio = (focusMin.toFloat() / goalMin.toFloat()).coerceIn(0f, 1f)
        val goalDone = focusMin >= goalMin

        val ringSize = Ui.dp(this, 236)
        val ringFrame = FrameLayout(this).apply {
            layoutParams = LinearLayout.LayoutParams(ringSize, ringSize).apply {
                gravity = Gravity.CENTER_HORIZONTAL
                topMargin = Ui.dp(this@MainActivity, 8)
                bottomMargin = Ui.dp(this@MainActivity, 18)
            }
        }

        val ring = RingMeterView(this)
        ring.setProgress(ratio, animate = true)
        ringFrame.addView(ring, FrameLayout.LayoutParams(ringSize, ringSize))

        val centerBox = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            background = Ui.roundRect(Color.argb(190, 11, 13, 10), Ui.dpf(this@MainActivity, 22f))
            setPadding(Ui.dp(this@MainActivity, 16), Ui.dp(this@MainActivity, 10), Ui.dp(this@MainActivity, 16), Ui.dp(this@MainActivity, 10))
            addView(TextView(this@MainActivity).apply {
                text = Ui.formatDuration(focusMin)
                typeface = Ui.SERIF
                textSize = 38f
                setTextColor(Ui.TEXT)
                gravity = Gravity.CENTER
                textDirection = View.TEXT_DIRECTION_LTR
            })
            addView(TextView(this@MainActivity).apply {
                text = if (goalDone) "هدف اليوم خلص ✓" else "من هدف $goalMin دقيقة"
                typeface = Ui.SANS_MEDIUM
                textSize = 12f
                setTextColor(if (goalDone) Ui.GREEN else Ui.MUTED)
                gravity = Gravity.CENTER
                setPadding(0, Ui.dp(this@MainActivity, 2), 0, 0)
            })
        }
        ringFrame.addView(
            centerBox,
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT,
                FrameLayout.LayoutParams.WRAP_CONTENT,
                Gravity.CENTER
            )
        )
        body.addView(ringFrame)

        val permsGranted = Ui.countPermissionsGranted(this)
        if (permsGranted < 3) {
            val warnCard = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                background = Ui.cardBg(this@MainActivity, Color.parseColor("#1E1A12"), 18, Color.parseColor("#473A21"))
                setPadding(Ui.dp(this@MainActivity, 16), Ui.dp(this@MainActivity, 12), Ui.dp(this@MainActivity, 16), Ui.dp(this@MainActivity, 12))
                isClickable = true
                setOnClickListener {
                    currentTab = 2
                    updateTabStyles()
                    renderCurrentTab()
                }
                addView(TextView(this@MainActivity).apply {
                    text = "الأذونات $permsGranted/3 — كمّل التفعيل"
                    typeface = Ui.SANS_MEDIUM
                    textSize = 13f
                    setTextColor(Ui.AMBER)
                }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
                addView(TextView(this@MainActivity).apply {
                    text = "فتح ←"
                    typeface = Ui.SANS_MEDIUM
                    textSize = 12.5f
                    setTextColor(Ui.CREAM)
                })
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
        val sessionBtnLabel = when {
            sessionActive -> "كمّل الجلسة · ${Ui.formatClock(Prefs.sessionLeftMs(this))}"
            sessionPaused -> "الجلسة متوقفة · ${Ui.formatClock(Prefs.pausedLeftMs(this))}"
            else -> "ابدأ جلسة تركيز"
        }
        val sessionBtn = if (sessionActive || sessionPaused) {
            Ui.sageButton(this, sessionBtnLabel) {
                startActivity(Intent(this, SessionActivity::class.java))
            }
        } else {
            Ui.creamButton(this, sessionBtnLabel) {
                startActivity(Intent(this, SessionActivity::class.java))
            }
        }
        sessionBtnRef = sessionBtn
        body.addView(
            sessionBtn,
            LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, Ui.dp(this, 56)).apply {
                bottomMargin = Ui.dp(this@MainActivity, 16)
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
                addView(Ui.capsLabel(this@MainActivity, "OPEN WINDOWS", Ui.SAGE))
            }

            activeUnlocks.forEachIndexed { idx, (pkg, leftMs) ->
                if (idx > 0) unlockCard.addView(Ui.divider(this, 10))
                val row = LinearLayout(this).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    setPadding(0, Ui.dp(this@MainActivity, 8), 0, Ui.dp(this@MainActivity, 2))
                }
                val icon = ImageView(this).apply {
                    setImageDrawable(Ui.safeAppIcon(this@MainActivity, pkg))
                    scaleType = ImageView.ScaleType.FIT_CENTER
                }
                val label = TextView(this).apply {
                    text = Ui.safeAppLabel(this@MainActivity, pkg)
                    typeface = Ui.SANS_MEDIUM
                    textSize = 14.5f
                    setTextColor(Ui.TEXT)
                    setPadding(Ui.dp(this@MainActivity, 10), 0, Ui.dp(this@MainActivity, 10), 0)
                    Ui.singleLineEllipsize(this)
                }
                val timerTv = TextView(this).apply {
                    text = Ui.formatClock(leftMs)
                    typeface = Ui.SERIF
                    textSize = 17f
                    setTextColor(Ui.SAGE)
                    textDirection = View.TEXT_DIRECTION_LTR
                    setPadding(Ui.dp(this@MainActivity, 8), 0, Ui.dp(this@MainActivity, 8), 0)
                }
                openWindowTimerRefs[pkg] = timerTv

                val lockBtn = Ui.pillAction(this, "قفل", Ui.ERROR_BG, Ui.RED, Ui.ERROR_LINE) {
                    Prefs.clearExpiry(this, pkg)
                    Toast.makeText(this, "تم قفل ${Ui.safeAppLabel(this, pkg)}", Toast.LENGTH_SHORT).show()
                    renderTodayTab()
                }

                row.addView(icon, LinearLayout.LayoutParams(Ui.dp(this, 30), Ui.dp(this, 30)))
                row.addView(label, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
                row.addView(timerTv)
                row.addView(lockBtn)
                unlockCard.addView(row)
            }

            body.addView(
                unlockCard,
                LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                    bottomMargin = Ui.dp(this@MainActivity, 14)
                }
            )
        }

        val streak = Prefs.streakCount(this)
        val streakCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = Ui.cardBg(this@MainActivity, Ui.SURFACE, 20)
            setPadding(Ui.dp(this@MainActivity, 18), Ui.dp(this@MainActivity, 16), Ui.dp(this@MainActivity, 18), Ui.dp(this@MainActivity, 16))
        }
        val streakHead = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, 0, 0, Ui.dp(this@MainActivity, 12))
            addView(TextView(this@MainActivity).apply {
                text = "السلسلة · $streak ${if (streak == 1) "يوم" else "أيام"}"
                typeface = Ui.SERIF
                textSize = 19f
                setTextColor(Ui.TEXT)
            }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
            addView(Ui.capsLabel(this@MainActivity, "7 DAYS", Ui.AMBER, 10f))
        }
        streakCard.addView(streakHead)
        streakCard.addView(
            StreakBarView(this, streak),
            LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, Ui.dp(this, 10))
        )
        body.addView(
            streakCard,
            LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                bottomMargin = Ui.dp(this@MainActivity, 14)
            }
        )

        val statsRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutDirection = View.LAYOUT_DIRECTION_RTL
        }

        fun statCard(label: String, value: Int, accent: Int): LinearLayout {
            return LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                background = Ui.cardBg(this@MainActivity, Ui.SURFACE, 20)
                setPadding(Ui.dp(this@MainActivity, 18), Ui.dp(this@MainActivity, 16), Ui.dp(this@MainActivity, 18), Ui.dp(this@MainActivity, 16))
                addView(TextView(this@MainActivity).apply {
                    text = value.toString()
                    typeface = Ui.SERIF
                    textSize = 32f
                    setTextColor(Ui.TEXT)
                    textDirection = View.TEXT_DIRECTION_LTR
                })
                addView(LinearLayout(this@MainActivity).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    setPadding(0, Ui.dp(this@MainActivity, 4), 0, 0)
                    addView(View(this@MainActivity).apply {
                        background = Ui.roundRect(accent, Ui.dpf(this@MainActivity, 4f))
                    }, LinearLayout.LayoutParams(Ui.dp(this@MainActivity, 7), Ui.dp(this@MainActivity, 7)).apply {
                        marginEnd = Ui.dp(this@MainActivity, 6)
                    })
                    addView(TextView(this@MainActivity).apply {
                        text = label
                        typeface = Ui.SANS_MEDIUM
                        textSize = 12.5f
                        setTextColor(Ui.MUTED)
                    })
                })
            }
        }

        statsRow.addView(
            statCard("محاولات مقفولة", Prefs.blocksToday(this), Ui.RED),
            LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginEnd = Ui.dp(this@MainActivity, 6)
            }
        )
        statsRow.addView(
            statCard("نوافذ مسموحة", Prefs.passesToday(this), Ui.SAGE),
            LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginStart = Ui.dp(this@MainActivity, 6)
            }
        )
        body.addView(
            statsRow,
            LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                bottomMargin = Ui.dp(this@MainActivity, 14)
            }
        )

        val quoteCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = Ui.cardBg(this@MainActivity, Ui.SURFACE_2, 20)
            setPadding(Ui.dp(this@MainActivity, 18), Ui.dp(this@MainActivity, 18), Ui.dp(this@MainActivity, 18), Ui.dp(this@MainActivity, 18))
            addView(TextView(this@MainActivity).apply {
                text = "«تجربتي الحقيقية هي ما أوافق على أن أمنحه انتباهي.»"
                typeface = Ui.SERIF_ITALIC
                textSize = 16.5f
                setTextColor(Ui.TEXT)
                setLineSpacing(Ui.dpf(this@MainActivity, 4f), 1.15f)
            })
            addView(TextView(this@MainActivity).apply {
                text = "ويليام جيمس · مبادئ علم النفس"
                typeface = Ui.SANS
                textSize = 11.5f
                setTextColor(Ui.DIM)
                setPadding(0, Ui.dp(this@MainActivity, 8), 0, 0)
            })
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
            setPadding(0, 0, 0, Ui.dp(this@MainActivity, 14))
        }
        headRow.addView(TextView(this).apply {
            text = "التطبيقات"
            typeface = Ui.SERIF
            textSize = 27f
            setTextColor(Ui.TEXT)
        }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))

        val countBadge = TextView(this).apply {
            text = "${selectedPackages.size} مقيد"
            typeface = Ui.SANS_MEDIUM
            textSize = 12f
            setTextColor(Ui.SAGE)
            background = Ui.roundRect(Color.parseColor("#21291E"), Ui.dpf(this@MainActivity, 16f), Ui.LINE, Ui.dp(this@MainActivity, 1).coerceAtLeast(1))
            setPadding(Ui.dp(this@MainActivity, 12), Ui.dp(this@MainActivity, 6), Ui.dp(this@MainActivity, 12), Ui.dp(this@MainActivity, 6))
        }
        appsCountLabelRef = countBadge
        headRow.addView(countBadge)
        body.addView(headRow)

        val searchBox = EditText(this).apply {
            hint = "ابحث عن تطبيق..."
            setText(searchQuery)
            setHintTextColor(Ui.DIM)
            setTextColor(Ui.TEXT)
            typeface = Ui.SANS
            textSize = 14.5f
            isSingleLine = true
            background = Ui.roundRect(Ui.SURFACE, Ui.dpf(this@MainActivity, 26f), Ui.LINE, Ui.dp(this@MainActivity, 1).coerceAtLeast(1))
            setPadding(Ui.dp(this@MainActivity, 18), Ui.dp(this@MainActivity, 12), Ui.dp(this@MainActivity, 18), Ui.dp(this@MainActivity, 12))
        }
        body.addView(
            searchBox,
            LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, Ui.dp(this, 50)).apply {
                bottomMargin = Ui.dp(this@MainActivity, 14)
            }
        )

        val listCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = Ui.cardBg(this@MainActivity, Ui.SURFACE, 20)
            setPadding(Ui.dp(this@MainActivity, 14), Ui.dp(this@MainActivity, 6), Ui.dp(this@MainActivity, 14), Ui.dp(this@MainActivity, 6))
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
        val filtered = if (q.isEmpty()) allApps else allApps.filter {
            it.first.lowercase().contains(q) || it.second.lowercase().contains(q)
        }

        if (filtered.isEmpty()) {
            container.addView(TextView(this).apply {
                text = "مفيش تطبيق بالاسم ده."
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
                    textSize = 14.5f
                    setTextColor(Ui.TEXT)
                    Ui.singleLineEllipsize(this)
                })
                addView(TextView(this@MainActivity).apply {
                    text = pkg
                    typeface = Ui.SANS
                    textSize = 10.5f
                    setTextColor(Ui.DIM)
                    textDirection = View.TEXT_DIRECTION_LTR
                    Ui.singleLineEllipsize(this)
                })
            }

            val toggle = Ui.toggleSwitch(this, selectedPackages.contains(pkg)) { checked ->
                if (checked) {
                    selectedPackages.add(pkg)
                } else {
                    selectedPackages.remove(pkg)
                }
                Prefs.setBlockedPackages(this, selectedPackages)
                appsCountLabelRef?.text = "${selectedPackages.size} مقيد"
            }

            row.addView(icon, LinearLayout.LayoutParams(Ui.dp(this, 36), Ui.dp(this, 36)))
            row.addView(info, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
            row.addView(toggle)
            container.addView(row)
        }
    }

    @Suppress("DEPRECATION")
    private fun renderSettingsTab() {
        val (scroll, body) = newTabScroll()

        body.addView(TextView(this).apply {
            text = "الإعدادات"
            typeface = Ui.SERIF
            textSize = 27f
            setTextColor(Ui.TEXT)
            setPadding(0, 0, 0, Ui.dp(this@MainActivity, 16))
        })

        val permsGranted = Ui.countPermissionsGranted(this)
        val permsCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = Ui.cardBg(this@MainActivity, Ui.SURFACE, 20)
            setPadding(Ui.dp(this@MainActivity, 18), Ui.dp(this@MainActivity, 16), Ui.dp(this@MainActivity, 18), Ui.dp(this@MainActivity, 16))
        }

        val permsHead = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, 0, 0, Ui.dp(this@MainActivity, 8))
            addView(Ui.capsLabel(this@MainActivity, "PERMISSIONS", Ui.MUTED), LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
            addView(TextView(this@MainActivity).apply {
                text = "$permsGranted/3 جاهز"
                typeface = Ui.SANS_MEDIUM
                textSize = 12f
                setTextColor(if (permsGranted == 3) Ui.GREEN else Ui.AMBER)
            })
        }
        permsCard.addView(permsHead)

        fun permRow(title: String, desc: String, ok: Boolean, onTap: () -> Unit) {
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                isClickable = true
                isFocusable = true
                setPadding(0, Ui.dp(this@MainActivity, 10), 0, Ui.dp(this@MainActivity, 10))
                setOnClickListener {
                    try {
                        onTap()
                    } catch (_: Exception) {
                    }
                }
            }
            val texts = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(0, 0, Ui.dp(this@MainActivity, 10), 0)
                addView(TextView(this@MainActivity).apply {
                    text = title
                    typeface = Ui.SANS_MEDIUM
                    textSize = 14.5f
                    setTextColor(Ui.TEXT)
                })
                addView(TextView(this@MainActivity).apply {
                    text = desc
                    typeface = Ui.SANS
                    textSize = 12f
                    setTextColor(Ui.MUTED)
                    setPadding(0, Ui.dp(this@MainActivity, 2), 0, 0)
                })
            }
            val badge = TextView(this).apply {
                text = if (ok) "مفعّل ✓" else "تفعيل"
                typeface = Ui.SANS_MEDIUM
                textSize = 12f
                setTextColor(if (ok) Ui.GREEN else Ui.INK)
                background = Ui.roundRect(
                    if (ok) Color.parseColor("#1D2A1B") else Ui.AMBER,
                    Ui.dpf(this@MainActivity, 14f)
                )
                setPadding(Ui.dp(this@MainActivity, 12), Ui.dp(this@MainActivity, 6), Ui.dp(this@MainActivity, 12), Ui.dp(this@MainActivity, 6))
            }
            row.addView(texts, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
            row.addView(badge)
            permsCard.addView(row)
        }

        permRow(
            "خدمة المراقبة (Accessibility)",
            "تراقب فتح التطبيقات وتقفلها لما الوقت يخلص.",
            Ui.isAccessibilityEnabled(this)
        ) {
            startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
        }
        permsCard.addView(Ui.divider(this, 2))
        permRow(
            "الظهور فوق التطبيقات",
            "عشان شاشة الاستئذان تطلع فوق الشاشة فوراً.",
            Ui.canDrawOverlays(this)
        ) {
            startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")))
        }
        permsCard.addView(Ui.divider(this, 2))
        permRow(
            "البطارية غير مقيدة",
            "تمنع النظام من إيقاف المؤقت في الخلفية.",
            Ui.isBatteryUnrestricted(this)
        ) {
            startActivity(Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:$packageName")))
        }

        body.addView(
            permsCard,
            LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                bottomMargin = Ui.dp(this@MainActivity, 14)
            }
        )

        val apiCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = Ui.cardBg(this@MainActivity, Ui.SURFACE, 20)
            setPadding(Ui.dp(this@MainActivity, 18), Ui.dp(this@MainActivity, 16), Ui.dp(this@MainActivity, 18), Ui.dp(this@MainActivity, 16))
        }

        val currentKey = Prefs.getApiKey(this)
        val hasKey = currentKey.length >= 10
        val apiHead = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            addView(Ui.capsLabel(this@MainActivity, "GEMINI API", Ui.MUTED), LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
            addView(TextView(this@MainActivity).apply {
                text = if (hasKey) "متصل ✓" else "غير مضاف"
                typeface = Ui.SANS_MEDIUM
                textSize = 12f
                setTextColor(if (hasKey) Ui.GREEN else Ui.RED)
            })
        }
        apiCard.addView(apiHead)

        if (!editingApiKey && hasKey) {
            val masked = "••••••••${currentKey.takeLast(4)}"
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(0, Ui.dp(this@MainActivity, 12), 0, 0)
                addView(TextView(this@MainActivity).apply {
                    text = masked
                    typeface = Ui.SANS_MEDIUM
                    textSize = 14f
                    setTextColor(Ui.TEXT)
                    textDirection = View.TEXT_DIRECTION_LTR
                }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
                addView(Ui.pillAction(this@MainActivity, "تغيير المفتاح") {
                    editingApiKey = true
                    renderSettingsTab()
                })
            }
            apiCard.addView(row)
        } else {
            val keyInput = EditText(this).apply {
                hint = "الصق مفتاح Gemini API..."
                setText(currentKey)
                setHintTextColor(Ui.DIM)
                setTextColor(Ui.TEXT)
                typeface = Ui.SANS
                textSize = 13f
                textDirection = View.TEXT_DIRECTION_LTR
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
            val saveRow = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.END
                if (hasKey) {
                    addView(Ui.ghostButton(this@MainActivity, "إلغاء") {
                        editingApiKey = false
                        renderSettingsTab()
                    })
                }
                addView(Ui.pillAction(this@MainActivity, "حفظ المفتاح", Ui.SAGE, Ui.INK, null) {
                    val v = keyInput.text.toString().trim()
                    if (v.length < 10) {
                        Toast.makeText(this@MainActivity, "المفتاح قصير جداً", Toast.LENGTH_SHORT).show()
                        return@pillAction
                    }
                    Prefs.setApiKey(this@MainActivity, v)
                    editingApiKey = false
                    Toast.makeText(this@MainActivity, "تم حفظ المفتاح", Toast.LENGTH_SHORT).show()
                    renderSettingsTab()
                })
            }
            apiCard.addView(saveRow)
        }

        body.addView(
            apiCard,
            LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                bottomMargin = Ui.dp(this@MainActivity, 14)
            }
        )

        val versionName = try {
            packageManager.getPackageInfo(packageName, 0).versionName ?: "1.0"
        } catch (_: Exception) {
            "1.0"
        }

        val aboutCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = Ui.cardBg(this@MainActivity, Ui.SURFACE, 20)
            setPadding(Ui.dp(this@MainActivity, 18), Ui.dp(this@MainActivity, 16), Ui.dp(this@MainActivity, 18), Ui.dp(this@MainActivity, 16))
            addView(Ui.capsLabel(this@MainActivity, "SAVE YOUR LIFE", Ui.MUTED))
            addView(TextView(this@MainActivity).apply {
                text = "الإصدار $versionName · مفتاحك وبياناتك محفوظين محلياً على جهازك فقط."
                typeface = Ui.SANS
                textSize = 12.5f
                setTextColor(Ui.DIM)
                setPadding(0, Ui.dp(this@MainActivity, 8), 0, Ui.dp(this@MainActivity, 14))
            })
            addView(Ui.pillAction(this@MainActivity, "إعادة الإعداد الأول", Ui.SURFACE_2, Ui.TEXT, Ui.LINE) {
                startActivity(Intent(this@MainActivity, OnboardingActivity::class.java))
            })
        }
        body.addView(aboutCard)

        contentHost.removeAllViews()
        contentHost.addView(scroll)
    }
}
