package com.alsayed.gatekeeper

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.provider.Settings
import android.text.Editable
import android.text.TextUtils
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast
import java.util.Calendar

/**
 * الشاشة الرئيسية 1.8: «النهاردة» بعدّاد دايرة كبير وسلسلة أيام، وتاب التطبيقات
 * (نفس منطق الحجب من 1.3)، وتاب إعدادات للأذونات ومفتاح Gemini.
 * كل الواجهة كود Kotlin — مفيش أي مكتبة خارجية.
 */
class MainActivity : Activity() {

    private var tab = 0

    private lateinit var body: LinearLayout
    private lateinit var tabsRow: LinearLayout

    private val selectedPackages = mutableSetOf<String>()
    private var allApps: List<Pair<String, String>> = emptyList()

    private var searchQuery = ""
    private var apiEditing = false
    private var apiField: EditText? = null

    private var todayTick: (() -> Unit)? = null
    private var unlockLabels = HashMap<String, TextView>()
    private var unlockPkgs: List<String> = emptyList()

    private val handler = Handler(Looper.getMainLooper())
    private val ticker = object : Runnable {
        override fun run() {
            if (tab == 0) {
                todayTick?.invoke()
                val active = activeTimerPackages()
                if (active != unlockPkgs) {
                    renderToday()
                } else {
                    for (pkg in active) unlockLabels[pkg]?.text = mmss(pkg)
                }
            }
            if (Prefs.isSessionActive(this@MainActivity) || Prefs.isSessionPaused(this@MainActivity) || activeTimerPackages().isNotEmpty()) {
                handler.postDelayed(this, 1000L)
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
        window.statusBarColor = Color.parseColor(Ui.BG)
        window.navigationBarColor = Color.parseColor(Ui.BG)
        selectedPackages.addAll(Prefs.getBlockedPackages(this))
        allApps = loadLaunchableApps()
        buildUi()
    }

    override fun onResume() {
        super.onResume()
        if (!Prefs.isOnboarded(this)) return
        if (!Prefs.isSessionActive(this) && !Prefs.isSessionPaused(this)) Prefs.settleSession(this)
        handler.removeCallbacks(ticker)
        handler.post(ticker)
        if (tab == 0) renderToday() else renderTab()
    }

    override fun onPause() {
        super.onPause()
        handler.removeCallbacks(ticker)
    }

    override fun onDestroy() {
        super.onDestroy()
        handler.removeCallbacksAndMessages(null)
    }

    // ---------- الهيكل ----------

    private fun buildUi() {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.parseColor(Ui.BG))
        }

        body = Ui.column(this).apply {
            setPadding(Ui.dp(this@MainActivity, 20), Ui.dp(this@MainActivity, 26), Ui.dp(this@MainActivity, 20), Ui.dp(this@MainActivity, 28))
        }
        val scroll = ScrollView(this).apply {
            isFillViewport = true
            addView(body)
        }
        root.addView(scroll, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f))

        tabsRow = Ui.row(this).apply {
            gravity = Gravity.CENTER
            background = Ui.round(this@MainActivity, Ui.SURFACE, 0)
            setPadding(0, Ui.dp(this@MainActivity, 10), 0, Ui.dp(this@MainActivity, 10))
        }
        root.addView(tabsRow, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, Ui.dp(this, 66)))

        setContentView(root)
        renderTab()
    }

    private fun renderTab() {
        todayTick = null
        unlockLabels.clear()
        body.removeAllViews()
        when (tab) {
            0 -> renderToday()
            1 -> renderApps()
            else -> renderSettings()
        }
        buildTabs()
    }

    private fun buildTabs() {
        tabsRow.removeAllViews()
        val labels = arrayOf(
            getString(R.string.tab_today),
            getString(R.string.tab_apps),
            getString(R.string.tab_settings)
        )
        for (index in labels.indices) {
            val item = Ui.column(this).apply {
                gravity = Gravity.CENTER
                isClickable = true
                setOnClickListener {
                    if (tab != index) {
                        tab = index
                        renderTab()
                    }
                }
            }
            item.addView(
                Ui.text(
                    this,
                    labels[index],
                    12.5f,
                    if (tab == index) Ui.TEXT else Ui.DIM,
                    medium = tab == index
                )
            )
            val dot = View(this).apply {
                background = Ui.round(this@MainActivity, if (tab == index) Ui.SAGE else Ui.BG, 999)
            }
            item.addView(dot, LinearLayout.LayoutParams(Ui.dp(this, 5), Ui.dp(this, 5)).apply {
                gravity = Gravity.CENTER_HORIZONTAL
                topMargin = Ui.dp(this@MainActivity, 6)
            })
            tabsRow.addView(item, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f))
        }
    }

    // ---------- النهاردة ----------

    private fun todayLabel(): String {
        val cal = Calendar.getInstance()
        val days = arrayOf("الأحد", "الاتنين", "التلات", "الأربع", "الخميس", "الجمعة", "السبت")
        val months = arrayOf(
            "يناير", "فبراير", "مارس", "أبريل", "مايو", "يونيو",
            "يوليو", "أغسطس", "سبتمبر", "أكتوبر", "نوفمبر", "ديسمبر"
        )
        return days[cal.get(Calendar.DAY_OF_WEEK) - 1] + " " +
            cal.get(Calendar.DAY_OF_MONTH) + " " + months[cal.get(Calendar.MONTH)]
    }

    private fun humanMinutes(minutes: Int): String {
        if (minutes <= 0) return "0m"
        val h = minutes / 60
        val m = minutes % 60
        return when {
            h > 0 && m > 0 -> h.toString() + "h " + m + "m"
            h > 0 -> h.toString() + "h"
            else -> m.toString() + "m"
        }
    }

    private fun renderToday() {
        unlockLabels.clear()
        unlockPkgs = activeTimerPackages()

        val head = Ui.row(this)
        head.addView(
            Ui.text(this, getString(R.string.today_title), 24f, Ui.TEXT, serif = true),
            Ui.lp(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        )
        head.addView(Ui.text(this, todayLabel(), 11.5f, Ui.DIM))
        body.addView(head, Ui.lp(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT, top = Ui.dp(this, 6)))

        val meter = FrameLayout(this)
        val ring = RingMeterView(this)
        meter.addView(ring, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))

        val center = Ui.column(this).apply { gravity = Gravity.CENTER }
        val bigNumber = Ui.text(this, "0m", 38f, Ui.TEXT, serif = true, gravity = Gravity.CENTER)
        val caption = Ui.text(this, getString(R.string.today_caption), 11.5f, Ui.MUTED, gravity = Gravity.CENTER)
        center.addView(bigNumber)
        center.addView(caption, Ui.lp(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT, top = Ui.dp(this, 2)))
        meter.addView(
            center,
            FrameLayout.LayoutParams(FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.CENTER)
        )
        body.addView(meter, LinearLayout.LayoutParams(Ui.dp(this, 236), Ui.dp(this, 236)).apply {
            gravity = Gravity.CENTER_HORIZONTAL
            topMargin = Ui.dp(this@MainActivity, 18)
        })

        val goalLine = Ui.text(this, "", 12f, Ui.MUTED, gravity = Gravity.CENTER)
        body.addView(goalLine, Ui.lp(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT, top = Ui.dp(this, 10)))

        // إحصائيات اليوم
        val stats = Ui.row(this).apply { setPadding(0, Ui.dp(this@MainActivity, 18), 0, 0) }
        val blocksValue = Ui.text(this, "0", 20f, Ui.CREAM, serif = true, gravity = Gravity.CENTER)
        val passesValue = Ui.text(this, "0", 20f, Ui.CREAM, serif = true, gravity = Gravity.CENTER)
        stats.addView(statCell(getString(R.string.today_blocks, 0), blocksValue), Ui.lp(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f, end = Ui.dp(this, 6)))
        stats.addView(statCell(getString(R.string.today_passes, 0), passesValue), Ui.lp(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f, start = Ui.dp(this, 6)))
        body.addView(stats, Ui.lp(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))

        // نوافذ الفتح الشغالة
        if (unlockPkgs.isNotEmpty()) {
            val unlockCard = Ui.card(this, Ui.SURFACE, 20, Ui.LINE)
            unlockCard.addView(
                Ui.text(this, getString(R.string.today_unlocks), 12f, Ui.MUTED, medium = true),
                Ui.lp(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
            )
            for (pkg in unlockPkgs) {
                val row = Ui.row(this).apply { setPadding(0, Ui.dp(this@MainActivity, 10), 0, 0) }
                val icon = ImageView(this).apply {
                    appIcon(pkg)?.let { setImageDrawable(it) }
                }
                row.addView(icon, LinearLayout.LayoutParams(Ui.dp(this, 30), Ui.dp(this, 30)))
                row.addView(
                    Ui.text(this, labelFor(pkg), 13f, Ui.TEXT, medium = true),
                    Ui.lp(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f, start = Ui.dp(this, 10))
                )
                val countdown = Ui.text(this, mmss(pkg), 16f, Ui.SAGE, serif = true)
                unlockLabels[pkg] = countdown
                row.addView(countdown, Ui.lp(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT, end = Ui.dp(this, 10)))
                row.addView(
                    Ui.chip(this, getString(R.string.today_lock), Ui.TEXT, Ui.SURFACE_2, Ui.LINE, 11.5f) {
                        Prefs.clearExpiry(this, pkg)
                        renderToday()
                    }
                )
                unlockCard.addView(row, Ui.lp(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))
            }
            body.addView(unlockCard, Ui.lp(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT, top = Ui.dp(this, 14)))
        }

        // السلسلة
        val streakCard = Ui.card(this, Ui.SURFACE, 20, Ui.LINE)
        val streakRow = Ui.row(this)
        val streak = Prefs.streakCount(this)
        streakRow.addView(Ui.text(this, "🔥", 16f, Ui.AMBER))
        streakRow.addView(
            Ui.text(
                this,
                if (streak > 0) getString(R.string.streak_title, streak) else getString(R.string.streak_none),
                13.5f,
                Ui.TEXT,
                medium = true
            ),
            Ui.lp(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f, start = Ui.dp(this, 8))
        )
        streakCard.addView(streakRow, Ui.lp(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))

        val week = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, Ui.dp(this@MainActivity, 12), 0, 0)
        }
        for (i in 0 until 7) {
            val filled = streak > 0 && i >= 7 - streak.coerceAtMost(7)
            val cell = View(this).apply {
                background = Ui.round(this@MainActivity, if (filled) Ui.SAGE else Ui.SURFACE_2, 4)
            }
            week.addView(cell, LinearLayout.LayoutParams(0, Ui.dp(this, 18), 1f).apply {
                marginStart = Ui.dp(this@MainActivity, 3)
                marginEnd = Ui.dp(this@MainActivity, 3)
            })
        }
        streakCard.addView(week, Ui.lp(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))
        streakCard.addView(
            Ui.text(this, getString(R.string.streak_week), 10.5f, Ui.DIM),
            Ui.lp(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT, top = Ui.dp(this, 8))
        )
        body.addView(streakCard, Ui.lp(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT, top = Ui.dp(this, 12)))

        // زرار الجلسة
        val sessionRunning = Prefs.isSessionActive(this)
        val sessionPaused = Prefs.isSessionPaused(this)
        val ctaLabel = when {
            sessionRunning -> getString(R.string.session_open_cta)
            sessionPaused -> getString(R.string.session_resume_cta)
            else -> getString(R.string.session_start_cta)
        }
        body.addView(
            Ui.button(this, ctaLabel, Ui.INK, Ui.CREAM, 999, 15.5f) {
                startActivity(Intent(this@MainActivity, SessionActivity::class.java))
            },
            Ui.lp(LinearLayout.LayoutParams.MATCH_PARENT, Ui.dp(this, 54), top = Ui.dp(this, 16))
        )

        // اقتباس
        val quote = Ui.card(this, "#12160F", 20, Ui.LINE)
        quote.addView(
            Ui.text(this, getString(R.string.quote_text), 14f, Ui.TEXT, serif = true),
            Ui.lp(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
        )
        quote.addView(
            Ui.text(this, getString(R.string.quote_author), 10.5f, Ui.DIM),
            Ui.lp(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT, top = Ui.dp(this, 8))
        )
        body.addView(quote, Ui.lp(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT, top = Ui.dp(this, 14)))

        val refresh = {
            val focus = Prefs.focusMinutesToday(this)
            val goal = Prefs.dailyGoalMinutes(this)
            ring.fraction = if (goal > 0) focus.toFloat() / goal.toFloat() else 0f
            bigNumber.text = humanMinutes(focus)
            goalLine.text = if (focus >= goal) {
                getString(R.string.today_goal_done)
            } else {
                getString(R.string.today_goal, goal)
            }
            blocksValue.text = Prefs.blocksToday(this).toString()
            passesValue.text = Prefs.passesToday(this).toString()
            blocksValue.contentDescription = getString(R.string.today_blocks, Prefs.blocksToday(this))
        }
        todayTick = refresh
        refresh()
    }

    private fun statCell(label: String, value: TextView): LinearLayout {
        val cell = Ui.column(this).apply {
            gravity = Gravity.CENTER
            background = Ui.round(this@MainActivity, Ui.SURFACE, 18, Ui.LINE)
            setPadding(Ui.dp(this@MainActivity, 10), Ui.dp(this@MainActivity, 14), Ui.dp(this@MainActivity, 10), Ui.dp(this@MainActivity, 14))
        }
        cell.addView(value)
        cell.addView(
            Ui.text(this, label, 10.5f, Ui.MUTED, gravity = Gravity.CENTER),
            Ui.lp(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT, top = Ui.dp(this, 4))
        )
        return cell
    }

    // ---------- التطبيقات ----------

    private fun renderApps() {
        val head = Ui.row(this)
        head.addView(
            Ui.text(this, getString(R.string.tab_apps), 24f, Ui.TEXT, serif = true),
            Ui.lp(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        )
        head.addView(
            Ui.text(this, getString(R.string.apps_count, selectedPackages.size), 11.5f, Ui.DIM)
        )
        body.addView(head, Ui.lp(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT, top = Ui.dp(this, 6)))

        val search = EditText(this).apply {
            hint = getString(R.string.apps_search_hint)
            setHintTextColor(Color.parseColor(Ui.DIM))
            setTextColor(Color.parseColor(Ui.TEXT))
            textSize = 14f
            isSingleLine = true
            setText(searchQuery)
            background = Ui.round(this@MainActivity, Ui.SURFACE, 999, Ui.LINE)
            setPadding(Ui.dp(this@MainActivity, 18), Ui.dp(this@MainActivity, 13), Ui.dp(this@MainActivity, 18), Ui.dp(this@MainActivity, 13))
            layoutDirection = View.LAYOUT_DIRECTION_RTL
            textDirection = View.TEXT_DIRECTION_RTL
        }
        body.addView(search, Ui.lp(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT, top = Ui.dp(this, 16)))

        val listHolder = Ui.column(this).apply {
            background = Ui.round(this@MainActivity, Ui.SURFACE, 20, Ui.LINE)
            setPadding(Ui.dp(this@MainActivity, 14), Ui.dp(this@MainActivity, 6), Ui.dp(this@MainActivity, 14), Ui.dp(this@MainActivity, 6))
        }
        body.addView(listHolder, Ui.lp(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT, top = Ui.dp(this, 14)))

        val render = { query: String -> renderAppRows(listHolder, query) }
        search.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                searchQuery = s?.toString() ?: ""
                render(searchQuery)
            }
            override fun afterTextChanged(s: Editable?) {}
        })
        render(searchQuery)
    }

    private fun renderAppRows(holder: LinearLayout, query: String) {
        holder.removeAllViews()
        val q = query.trim().lowercase()
        val filtered = if (q.isEmpty()) allApps else allApps.filter {
            it.first.lowercase().contains(q) || it.second.lowercase().contains(q)
        }

        if (filtered.isEmpty()) {
            holder.addView(
                Ui.text(this, getString(R.string.apps_empty), 13f, Ui.DIM, gravity = Gravity.CENTER).apply {
                    setPadding(0, Ui.dp(this@MainActivity, 18), 0, Ui.dp(this@MainActivity, 18))
                },
                Ui.lp(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
            )
            return
        }

        val thumbStates = arrayOf(
            intArrayOf(android.R.attr.state_checked),
            intArrayOf(-android.R.attr.state_checked)
        )
        val thumbColors = android.content.res.ColorStateList(
            thumbStates,
            intArrayOf(Color.parseColor(Ui.SAGE), Color.parseColor(Ui.DIM))
        )
        val trackColors = android.content.res.ColorStateList(
            thumbStates,
            intArrayOf(Color.parseColor("#4E5C3F"), Color.parseColor(Ui.LINE))
        )

        for ((label, pkg) in filtered) {
            val row = Ui.row(this).apply {
                setPadding(0, Ui.dp(this@MainActivity, 9), 0, Ui.dp(this@MainActivity, 9))
            }
            val icon = ImageView(this).apply {
                appIcon(pkg)?.let { setImageDrawable(it) }
            }
            row.addView(icon, LinearLayout.LayoutParams(Ui.dp(this, 36), Ui.dp(this, 36)))

            val col = Ui.column(this).apply { setPadding(Ui.dp(this@MainActivity, 12), 0, Ui.dp(this@MainActivity, 12), 0) }
            col.addView(
                Ui.text(this, label, 14f, Ui.TEXT, medium = true).apply {
                    maxLines = 1
                    ellipsize = TextUtils.TruncateAt.END
                }
            )
            col.addView(
                Ui.text(this, pkg, 10f, Ui.DIM).apply {
                    maxLines = 1
                    ellipsize = TextUtils.TruncateAt.MIDDLE
                },
                Ui.lp(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT, top = Ui.dp(this, 2))
            )
            row.addView(col, Ui.lp(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))

            val toggle = Switch(this).apply {
                isChecked = selectedPackages.contains(pkg)
                thumbTintList = thumbColors
                trackTintList = trackColors
                setOnCheckedChangeListener { _, checked ->
                    if (checked) selectedPackages.add(pkg) else selectedPackages.remove(pkg)
                    Prefs.setBlockedPackages(this@MainActivity, selectedPackages)
                }
            }
            row.addView(toggle)
            holder.addView(row, Ui.lp(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))
        }
    }

    // ---------- الإعدادات ----------

    private fun renderSettings() {
        body.addView(
            Ui.text(this, getString(R.string.tab_settings), 24f, Ui.TEXT, serif = true),
            Ui.lp(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT, top = Ui.dp(this, 6))
        )

        body.addView(
            Ui.text(this, getString(R.string.set_perms), 12f, Ui.MUTED, medium = true),
            Ui.lp(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT, top = Ui.dp(this, 20))
        )
        val permsCard = Ui.card(this, Ui.SURFACE, 20, Ui.LINE)
        permsCard.addView(permRow(getString(R.string.perm_acc_title), isAccessibilityEnabled()) { openAccessibilitySettings() })
        permsCard.addView(divider())
        permsCard.addView(permRow(getString(R.string.perm_overlay_title), hasOverlayPermission()) { openOverlaySettings() })
        permsCard.addView(divider())
        permsCard.addView(permRow(getString(R.string.perm_batt_title), isBatteryUnrestricted()) { openBatterySettings() })
        body.addView(permsCard, Ui.lp(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT, top = Ui.dp(this, 8)))

        body.addView(
            Ui.text(this, getString(R.string.set_api), 12f, Ui.MUTED, medium = true),
            Ui.lp(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT, top = Ui.dp(this, 20))
        )
        val apiCard = Ui.card(this, Ui.SURFACE, 20, Ui.LINE)
        val key = Prefs.getApiKey(this)
        if (key.isNotBlank() && !apiEditing) {
            val row = Ui.row(this)
            row.addView(
                Ui.text(this, getString(R.string.set_api_ok), 13f, Ui.GREEN, medium = true),
                Ui.lp(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            )
            row.addView(
                Ui.chip(this, getString(R.string.gemini_change), Ui.TEXT, Ui.SURFACE_2, Ui.LINE, 12f) {
                    apiEditing = true
                    renderSettings()
                }
            )
            apiCard.addView(row, Ui.lp(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))
        } else {
            val field = EditText(this).apply {
                hint = getString(R.string.set_api_hint)
                setText(key)
                setHintTextColor(Color.parseColor(Ui.DIM))
                setTextColor(Color.parseColor(Ui.TEXT))
                textSize = 13f
                isSingleLine = true
                background = Ui.round(this@MainActivity, Ui.BG, 14, Ui.LINE)
                setPadding(Ui.dp(this@MainActivity, 14), Ui.dp(this@MainActivity, 13), Ui.dp(this@MainActivity, 14), Ui.dp(this@MainActivity, 13))
                layoutDirection = View.LAYOUT_DIRECTION_LTR
                textDirection = View.TEXT_DIRECTION_LTR
            }
            apiField = field
            apiCard.addView(field, Ui.lp(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))
            apiCard.addView(
                Ui.button(this, getString(R.string.set_api_save), Ui.INK, Ui.CREAM, 999, 14f) {
                    val typed = apiField?.text?.toString()?.trim() ?: ""
                    if (typed.length < 10) {
                        Toast.makeText(this@MainActivity, getString(R.string.onb_key_missing), Toast.LENGTH_SHORT).show()
                    } else {
                        Prefs.setApiKey(this@MainActivity, typed)
                        apiEditing = false
                        Toast.makeText(this@MainActivity, getString(R.string.gemini_saved_toast), Toast.LENGTH_SHORT).show()
                        renderSettings()
                    }
                },
                Ui.lp(LinearLayout.LayoutParams.MATCH_PARENT, Ui.dp(this, 48), top = Ui.dp(this, 10))
            )
        }
        body.addView(apiCard, Ui.lp(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT, top = Ui.dp(this, 8)))

        body.addView(
            Ui.text(this, getString(R.string.set_about), 12f, Ui.MUTED, medium = true),
            Ui.lp(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT, top = Ui.dp(this, 20))
        )
        val about = Ui.card(this, Ui.SURFACE, 20, Ui.LINE)
        about.addView(
            Ui.text(this, getString(R.string.set_version, versionName()), 13f, Ui.TEXT, medium = true),
            Ui.lp(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
        )
        about.addView(
            Ui.text(this, getString(R.string.set_privacy), 11.5f, Ui.MUTED),
            Ui.lp(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT, top = Ui.dp(this, 6))
        )
        about.addView(
            Ui.chip(this, getString(R.string.set_rerun), Ui.TEXT, Ui.SURFACE_2, Ui.LINE, 12.5f) {
                startActivity(Intent(this@MainActivity, OnboardingActivity::class.java))
            },
            Ui.lp(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT, top = Ui.dp(this, 12))
        )
        body.addView(about, Ui.lp(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT, top = Ui.dp(this, 8)))
    }

    private fun permRow(title: String, granted: Boolean, onClick: () -> Unit): LinearLayout {
        val row = Ui.row(this).apply {
            setPadding(0, Ui.dp(this@MainActivity, 12), 0, Ui.dp(this@MainActivity, 12))
            isClickable = true
            setOnClickListener { onClick() }
        }
        row.addView(
            Ui.text(this, title, 13.5f, Ui.TEXT, medium = true),
            Ui.lp(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        )
        row.addView(
            Ui.text(
                this,
                if (granted) getString(R.string.set_perm_ok) else getString(R.string.set_perm_off),
                11.5f,
                if (granted) Ui.GREEN else Ui.AMBER,
                medium = true
            )
        )
        return row
    }

    private fun divider(): View = View(this).apply {
        setBackgroundColor(Color.parseColor(Ui.LINE))
        layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, Ui.dp(this@MainActivity, 1))
    }

    private fun versionName(): String = try {
        packageManager.getPackageInfo(packageName, 0).versionName ?: "1.8"
    } catch (_: Exception) {
        "1.8"
    }

    // ---------- أدوات ----------

    private fun activeTimerPackages(): List<String> {
        val now = System.currentTimeMillis()
        return selectedPackages
            .filter { Prefs.getExpiry(this, it) > now }
            .sortedBy { Prefs.getExpiry(this, it) }
    }

    private fun mmss(pkg: String): String {
        val left = Prefs.getExpiry(this, pkg) - System.currentTimeMillis()
        val total = if (left < 0L) 0L else left / 1000L
        return String.format("%02d:%02d", total / 60L, total % 60L)
    }

    private fun labelFor(pkg: String): String = try {
        packageManager.getApplicationLabel(packageManager.getApplicationInfo(pkg, 0)).toString()
    } catch (_: Exception) {
        pkg
    }

    private fun appIcon(pkg: String): android.graphics.drawable.Drawable? = try {
        packageManager.getApplicationIcon(pkg)
    } catch (_: Exception) {
        null
    }

    private fun loadLaunchableApps(): List<Pair<String, String>> {
        val intent = Intent(Intent.ACTION_MAIN).apply { addCategory(Intent.CATEGORY_LAUNCHER) }
        return packageManager.queryIntentActivities(intent, 0)
            .map { it.loadLabel(packageManager).toString() to it.activityInfo.packageName }
            .filter { it.second != packageName }
            .distinctBy { it.second }
            .sortedWith(
                compareByDescending<Pair<String, String>> { selectedPackages.contains(it.second) }
                    .thenBy { it.first.lowercase() }
            )
    }

    private fun isAccessibilityEnabled(): Boolean {
        if (GatekeeperService.instance != null) return true
        val enabled = Settings.Secure.getString(
            contentResolver,
            Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
        ) ?: return false
        return enabled.contains(packageName)
    }

    private fun hasOverlayPermission(): Boolean = try {
        Settings.canDrawOverlays(this)
    } catch (_: Exception) {
        false
    }

    private fun isBatteryUnrestricted(): Boolean {
        val pm = getSystemService(Context.POWER_SERVICE) as PowerManager
        return pm.isIgnoringBatteryOptimizations(packageName)
    }

    private fun openAccessibilitySettings() {
        try {
            startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
        } catch (_: Exception) {
            Toast.makeText(this, "مش قادر أفتح إعدادات إمكانية الوصول", Toast.LENGTH_SHORT).show()
        }
    }

    private fun openOverlaySettings() {
        try {
            startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")))
        } catch (_: Exception) {
            try {
                startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION))
            } catch (_: Exception) {
                Toast.makeText(this, "مش قادر أفتح إعدادات العرض فوق التطبيقات", Toast.LENGTH_SHORT).show()
            }
        }
    }

    private fun openBatterySettings() {
        try {
            startActivity(Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:$packageName")))
        } catch (_: Exception) {
            try {
                startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
            } catch (_: Exception) {
                Toast.makeText(this, "مش قادر أفتح إعدادات البطارية", Toast.LENGTH_SHORT).show()
            }
        }
    }
}
