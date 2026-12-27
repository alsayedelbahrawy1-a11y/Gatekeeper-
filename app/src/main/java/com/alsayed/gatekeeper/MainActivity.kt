package com.alsayed.gatekeeper

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.provider.Settings
import android.text.Editable
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast

/**
 * الشاشة الرئيسية: الهوية الجديدة (Save Your Life) بنفس منطق 1.5 بالظبط.
 * كل الواجهة مبنية بكود Kotlin — مفيش أي مكتبة خارجية.
 */
class MainActivity : Activity() {

    // ---------- الألوان ----------
    private val cBg = "#090D16"
    private val cCard = "#121826"
    private val cBorder = "#1F293D"
    private val cField = "#0D1421"
    private val cText = "#E8EEF9"
    private val cMuted = "#8A97AD"
    private val cDim = "#5C6880"
    private val cSky = "#38BDF8"
    private val cGreen = "#34D399"
    private val cRed = "#F87171"
    private val cAmber = "#FBBF24"

    private lateinit var content: LinearLayout
    private lateinit var sessionCard: LinearLayout
    private lateinit var timersCard: LinearLayout
    private lateinit var timersRows: LinearLayout
    private lateinit var permsCard: LinearLayout
    private lateinit var apiCard: LinearLayout
    private lateinit var appsTitle: TextView
    private lateinit var appsContainer: LinearLayout
    private lateinit var searchInput: EditText

    private val selectedPackages = mutableSetOf<String>()
    private var allApps: List<Pair<String, String>> = emptyList()

    private var permsExpanded = false
    private var apiEditing = false

    private var timerPkgs: List<String> = emptyList()
    private val timerLabels = HashMap<String, TextView>()

    // حالة جلسة التركيز المعروضة
    private var sessionCountdown: TextView? = null
    private var sessionProgress: ProgressBar? = null
    private var lastSessionActive: Boolean? = null
    private var draftMinutes: Int = 25
    private var customText: String = ""

    private val handler = Handler(Looper.getMainLooper())
    private val ticker = object : Runnable {
        override fun run() {
            refreshTimers()
            refreshSession()
            if (activeTimerPackages().isNotEmpty() || Prefs.isSessionActive(this@MainActivity)) {
                handler.postDelayed(this, 1000L)
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        selectedPackages.addAll(Prefs.getBlockedPackages(this))
        allApps = loadLaunchableApps()
        buildUi()
    }

    override fun onResume() {
        super.onResume()
        refreshAll()
        handler.removeCallbacks(ticker)
        handler.post(ticker)
    }

    override fun onPause() {
        super.onPause()
        handler.removeCallbacks(ticker)
    }

    override fun onDestroy() {
        super.onDestroy()
        handler.removeCallbacksAndMessages(null)
    }

    // ---------- أدوات التنسيق ----------

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    private fun color(hex: String): Int = Color.parseColor(hex)

    private fun box(fill: String, radiusDp: Int, stroke: String? = null): GradientDrawable {
        return GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            setColor(color(fill))
            cornerRadius = dp(radiusDp).toFloat()
            if (stroke != null) setStroke(dp(1), color(stroke))
        }
    }

    private fun dot(fill: String): View {
        return View(this).apply {
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(color(fill))
            }
            layoutParams = LinearLayout.LayoutParams(dp(9), dp(9))
        }
    }

    private fun pill(text: String, fg: String, bgFill: String, border: String): TextView {
        return TextView(this).apply {
            this.text = text
            setTextColor(color(fg))
            textSize = 11f
            setTypeface(null, Typeface.BOLD)
            gravity = Gravity.CENTER
            background = box(bgFill, 999, border)
            setPadding(dp(10), dp(5), dp(10), dp(5))
        }
    }

    private fun divider(): View {
        return View(this).apply {
            setBackgroundColor(color(cBorder))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(1)
            ).apply { topMargin = dp(2); bottomMargin = dp(2) }
        }
    }

    private fun sectionTitle(text: String): TextView {
        return TextView(this).apply {
            this.text = text
            setTextColor(color(cText))
            textSize = 16f
            setTypeface(null, Typeface.BOLD)
            setPadding(0, dp(18), 0, dp(10))
        }
    }

    private fun card(): LinearLayout {
        return LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = View.LAYOUT_DIRECTION_RTL
            background = box(cCard, 18, cBorder)
            setPadding(dp(16), dp(16), dp(16), dp(16))
        }
    }

    private fun cardParams(topDp: Int = 10): LinearLayout.LayoutParams {
        return LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = dp(topDp) }
    }

    // ---------- حالة الأذونات ----------

    private fun isAccessibilityEnabled(): Boolean {
        if (GatekeeperService.instance != null) return true
        val enabled = Settings.Secure.getString(
            contentResolver,
            Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
        ) ?: return false
        return enabled.contains(packageName)
    }

    private fun hasOverlayPermission(): Boolean {
        return try {
            Settings.canDrawOverlays(this)
        } catch (_: Exception) {
            false
        }
    }

    private fun isBatteryUnrestricted(): Boolean {
        val pm = getSystemService(Context.POWER_SERVICE) as PowerManager
        return pm.isIgnoringBatteryOptimizations(packageName)
    }

    private fun grantedCount(): Int {
        var n = 0
        if (isAccessibilityEnabled()) n++
        if (hasOverlayPermission()) n++
        if (isBatteryUnrestricted()) n++
        return n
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
            startActivity(
                Intent(
                    Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                    Uri.parse("package:$packageName")
                )
            )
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
            startActivity(
                Intent(
                    Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
                    Uri.parse("package:$packageName")
                )
            )
        } catch (_: Exception) {
            try {
                startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
            } catch (_: Exception) {
                Toast.makeText(this, "مش قادر أفتح إعدادات البطارية", Toast.LENGTH_SHORT).show()
            }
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

    private fun appIcon(pkg: String): android.graphics.drawable.Drawable? {
        return try {
            packageManager.getApplicationIcon(pkg)
        } catch (_: Exception) {
            null
        }
    }

    private fun actionButton(
        text: String,
        fg: String,
        fill: String,
        border: String?,
        radiusDp: Int = 12,
        size: Float = 14f,
        onClick: () -> Unit
    ): TextView {
        return TextView(this).apply {
            this.text = text
            setTextColor(color(fg))
            textSize = size
            setTypeface(null, Typeface.BOLD)
            gravity = Gravity.CENTER
            background = box(fill, radiusDp, border)
            setPadding(dp(14), dp(9), dp(14), dp(9))
            isClickable = true
            setOnClickListener { onClick() }
        }
    }

    // ---------- بناء الواجهة ----------

    private fun buildUi() {
        val scroll = ScrollView(this).apply {
            isFillViewport = true
            setBackgroundColor(color(cBg))
        }

        content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = View.LAYOUT_DIRECTION_RTL
            setPadding(dp(18), dp(26), dp(18), dp(40))
        }

        content.addView(buildHeader())

        sessionCard = card()
        content.addView(sessionCard, cardParams(16))
        refreshSession(force = true)

        timersCard = card()
        val timersHead = TextView(this).apply {
            text = getString(R.string.timers_section_title)
            setTextColor(color(cText))
            textSize = 15f
            setTypeface(null, Typeface.BOLD)
            setPadding(0, 0, 0, dp(4))
        }
        timersRows = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = View.LAYOUT_DIRECTION_RTL
        }
        timersCard.addView(timersHead)
        timersCard.addView(timersRows)
        content.addView(timersCard, cardParams(16))

        permsCard = card()
        content.addView(permsCard, cardParams(12))

        apiCard = card()
        content.addView(apiCard, cardParams(12))

        appsTitle = sectionTitle(getString(R.string.apps_count, selectedPackages.size))
        content.addView(appsTitle)
        content.addView(buildSearch(), cardParams(0))

        appsContainer = card()
        content.addView(appsContainer, cardParams(10))

        scroll.addView(content)
        setContentView(scroll)

        refreshAll()
    }

    private fun buildHeader(): LinearLayout {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutDirection = View.LAYOUT_DIRECTION_RTL
        }

        val icon = ImageView(this).apply {
            background = box("#16203A", 14, cBorder)
            clipToOutline = true
            try {
                setImageDrawable(applicationInfo.loadIcon(packageManager))
            } catch (_: Exception) {
            }
            layoutParams = LinearLayout.LayoutParams(dp(48), dp(48))
        }

        val texts = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = View.LAYOUT_DIRECTION_RTL
            setPadding(dp(12), 0, 0, 0)
        }

        val name = TextView(this).apply {
            text = getString(R.string.app_name)
            setTextColor(color(cText))
            textSize = 23f
            setTypeface(null, Typeface.BOLD)
        }

        val tag = TextView(this).apply {
            text = getString(R.string.tagline)
            setTextColor(color(cMuted))
            textSize = 13f
            setPadding(0, dp(4), 0, 0)
        }

        texts.addView(name)
        texts.addView(tag)

        row.addView(icon)
        row.addView(
            texts,
            LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        )
        return row
    }

    private fun buildSearch(): LinearLayout {
        val wrap = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutDirection = View.LAYOUT_DIRECTION_RTL
            background = box(cField, 22, cBorder)
            setPadding(dp(14), dp(2), dp(14), dp(2))
        }

        val glass = TextView(this).apply {
            text = "🔍"
            textSize = 13f
            setPadding(0, 0, dp(8), 0)
        }

        searchInput = EditText(this).apply {
            hint = getString(R.string.apps_search_hint)
            setHintTextColor(color(cDim))
            setTextColor(color(cText))
            textSize = 14f
            isSingleLine = true
            setBackgroundColor(Color.TRANSPARENT)
            setPadding(0, dp(10), 0, dp(10))
            layoutDirection = View.LAYOUT_DIRECTION_RTL
            textDirection = View.TEXT_DIRECTION_RTL
        }

        searchInput.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                renderApps(s?.toString() ?: "")
            }
            override fun afterTextChanged(s: Editable?) {}
        })

        wrap.addView(glass)
        wrap.addView(
            searchInput,
            LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        )
        return wrap
    }

    // ---------- التحديث ----------

    private fun refreshAll() {
        refreshPerms()
        refreshApi()
        refreshSession()
        refreshTimers()
        refreshApps()
    }

    // ---------- جلسة التركيز (Pomodoro) ----------

    private fun clock(ms: Long): String {
        val total = if (ms < 0L) 0L else ms / 1000L
        val h = total / 3600L
        val m = (total % 3600L) / 60L
        val s = total % 60L
        return if (h > 0L) {
            String.format("%d:%02d:%02d", h, m, s)
        } else {
            String.format("%02d:%02d", m, s)
        }
    }

    private fun refreshSession(force: Boolean = false) {
        val active = Prefs.isSessionActive(this)
        val rebuild = force || active != lastSessionActive || (active && sessionCountdown == null)
        if (!rebuild) {
            updateSessionClock()
            return
        }
        if (lastSessionActive == true && !active && !force) {
            Prefs.endSession(this)
            Toast.makeText(
                this,
                getString(R.string.session_finished_toast),
                Toast.LENGTH_SHORT
            ).show()
        }
        lastSessionActive = active
        sessionCountdown = null
        sessionProgress = null
        sessionCard.removeAllViews()
        if (active) buildSessionRunning() else buildSessionIdle()
    }

    private fun updateSessionClock() {
        val view = sessionCountdown ?: return
        val left = Prefs.sessionLeftMs(this)
        view.text = clock(left)
        val total = Prefs.getSessionMinutes(this) * 60_000L
        if (total > 0L) {
            val elapsed = total - left
            sessionProgress?.progress = (elapsed * 100L / total).toInt().coerceIn(0, 100)
        }
    }

    private fun sessionHead(text: String, pillText: String? = null): LinearLayout {
        val head = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutDirection = View.LAYOUT_DIRECTION_RTL
        }
        val title = TextView(this).apply {
            this.text = text
            setTextColor(color(cText))
            textSize = 15f
            setTypeface(null, Typeface.BOLD)
        }
        head.addView(title, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        if (pillText != null) {
            head.addView(pill(pillText, cSky, "#0E2233", "#1B4A63"))
        }
        return head
    }

    private fun buildSessionIdle() {
        sessionCard.addView(sessionHead(getString(R.string.session_section_title), "Pomodoro"))

        val note = TextView(this).apply {
            text = getString(R.string.session_subtitle)
            setTextColor(color(cMuted))
            textSize = 11.5f
            setPadding(0, dp(6), 0, dp(12))
        }
        sessionCard.addView(note)

        // بريستات 25 / 50 / 90 + حقل الدقايق المخصصة
        val presets = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutDirection = View.LAYOUT_DIRECTION_RTL
        }
        for (minutes in intArrayOf(25, 50, 90)) {
            val selected = customText.isBlank() && draftMinutes == minutes
            val chip = actionButton(
                getString(R.string.session_minutes_short, minutes),
                if (selected) "#04121F" else cMuted,
                if (selected) cSky else "#161C2A",
                if (selected) null else cBorder,
                999,
                13f
            ) {
                draftMinutes = minutes
                customText = ""
                refreshSession(force = true)
            }
            presets.addView(
                chip,
                LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { marginEnd = dp(8) }
            )
        }
        sessionCard.addView(presets, cardParams(0))

        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutDirection = View.LAYOUT_DIRECTION_RTL
        }

        val input = EditText(this).apply {
            hint = getString(R.string.session_custom_hint)
            setHintTextColor(color(cDim))
            setTextColor(color(cText))
            textSize = 14f
            isSingleLine = true
            inputType = android.text.InputType.TYPE_CLASS_NUMBER
            background = box(cField, 14, cBorder)
            setPadding(dp(14), dp(11), dp(14), dp(11))
            layoutDirection = View.LAYOUT_DIRECTION_RTL
            textDirection = View.TEXT_DIRECTION_RTL
            setText(customText)
            addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
                override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                    customText = s?.toString() ?: ""
                    draftMinutes = customText.toIntOrNull() ?: 0
                }
                override fun afterTextChanged(s: Editable?) {}
            })
        }

        val start = actionButton(
            getString(R.string.session_start),
            "#04170F",
            cGreen,
            "#1E5C46",
            12,
            14f
        ) { startSessionNow() }

        row.addView(input, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        row.addView(
            start,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { marginStart = dp(8) }
        )
        sessionCard.addView(row, cardParams(12))
    }

    private fun buildSessionRunning() {
        sessionCard.addView(sessionHead(getString(R.string.session_running), "Pomodoro"))

        val panel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = View.LAYOUT_DIRECTION_RTL
            gravity = Gravity.CENTER_HORIZONTAL
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                orientation = GradientDrawable.Orientation.TL_BR
                colors = intArrayOf(color("#0B2B2A"), color("#0B1220"))
                cornerRadius = dp(16).toFloat()
                setStroke(dp(1), color("#1E5C46"))
            }
            setPadding(dp(14), dp(14), dp(14), dp(14))
        }

        val countdown = TextView(this).apply {
            text = clock(Prefs.sessionLeftMs(this@MainActivity))
            setTextColor(color(cText))
            textSize = 38f
            setTypeface(Typeface.MONOSPACE, Typeface.BOLD)
            gravity = Gravity.CENTER
        }
        sessionCountdown = countdown

        val progress = ProgressBar(
            this,
            null,
            android.R.attr.progressBarStyleHorizontal
        ).apply {
            max = 100
            progress = 0
            progressTintList = ColorStateList.valueOf(color(cGreen))
            progressBackgroundTintList = ColorStateList.valueOf(color("#1B2B3A"))
        }
        sessionProgress = progress

        val note = TextView(this).apply {
            text = getString(R.string.session_running_note)
            setTextColor(color(cMuted))
            textSize = 11.5f
            gravity = Gravity.CENTER
        }

        val end = actionButton(
            getString(R.string.session_end),
            cRed,
            "#2A1416",
            "#7F1D1D",
            999,
            12f
        ) { endSessionNow() }

        panel.addView(countdown)
        panel.addView(
            progress,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                dp(6)
            ).apply { topMargin = dp(4); bottomMargin = dp(10) }
        )
        panel.addView(note)

        sessionCard.addView(panel, cardParams(10))
        sessionCard.addView(end, cardParams(10))
        updateSessionClock()
    }

    private fun startSessionNow() {
        val minutes = draftMinutes
        if (minutes < 1 || minutes > 600) {
            Toast.makeText(
                this,
                getString(R.string.session_bad_minutes),
                Toast.LENGTH_SHORT
            ).show()
            return
        }
        Prefs.startSession(this, minutes)
        refreshSession(force = true)
        refreshTimers()
        Toast.makeText(
            this,
            getString(R.string.session_started_toast, minutes),
            Toast.LENGTH_SHORT
        ).show()
    }

    private fun endSessionNow() {
        Prefs.endSession(this)
        refreshSession(force = true)
        refreshTimers()
        Toast.makeText(
            this,
            getString(R.string.session_finished_toast),
            Toast.LENGTH_SHORT
        ).show()
    }

    private fun refreshPerms() {
        val granted = grantedCount()
        val all = granted == 3

        permsCard.removeAllViews()

        val head = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutDirection = View.LAYOUT_DIRECTION_RTL
        }

        val title = TextView(this).apply {
            text = getString(R.string.perm_section_title)
            setTextColor(color(cText))
            textSize = 15f
            setTypeface(null, Typeface.BOLD)
        }

        val counter = TextView(this).apply {
            text = if (all) {
                getString(R.string.perm_ready)
            } else {
                getString(R.string.perm_needed, 3 - granted)
            }
            setTextColor(color(if (all) cGreen else cAmber))
            textSize = 12f
            setTypeface(null, Typeface.BOLD)
        }

        head.addView(title, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        head.addView(counter)
        permsCard.addView(head)

        if (all && !permsExpanded) {
            permsCard.addView(buildCollapsedBar(), cardParams(12))
            return
        }

        permsCard.addView(
            permRow(
                getString(R.string.perm_acc_title),
                getString(R.string.perm_acc_desc),
                isAccessibilityEnabled()
            ) { openAccessibilitySettings() },
            cardParams(12)
        )
        permsCard.addView(divider())
        permsCard.addView(
            permRow(
                getString(R.string.perm_overlay_title),
                getString(R.string.perm_overlay_desc),
                hasOverlayPermission()
            ) { openOverlaySettings() },
            cardParams(0)
        )
        permsCard.addView(divider())
        permsCard.addView(
            permRow(
                getString(R.string.perm_batt_title),
                getString(R.string.perm_batt_desc),
                isBatteryUnrestricted()
            ) { openBatterySettings() },
            cardParams(0)
        )

        if (all) {
            val wrap = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.END
                layoutDirection = View.LAYOUT_DIRECTION_RTL
            }
            wrap.addView(
                actionButton(
                    getString(R.string.perm_hide), cMuted, "#161C2A", cBorder, 999, 11f
                ) {
                    permsExpanded = false
                    refreshPerms()
                }
            )
            permsCard.addView(wrap, cardParams(10))
        }
    }

    private fun buildCollapsedBar(): LinearLayout {
        val bar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutDirection = View.LAYOUT_DIRECTION_RTL
            background = box("#0E2A22", 14, "#1E5C46")
            setPadding(dp(12), dp(10), dp(12), dp(10))
            isClickable = true
            setOnClickListener {
                permsExpanded = true
                refreshPerms()
            }
        }

        val check = TextView(this).apply {
            text = "✓"
            setTextColor(color(cGreen))
            textSize = 15f
            setTypeface(null, Typeface.BOLD)
            setPadding(0, 0, dp(8), 0)
        }

        val label = TextView(this).apply {
            text = getString(R.string.perm_all_on)
            setTextColor(color(cGreen))
            textSize = 13f
            setTypeface(null, Typeface.BOLD)
        }

        val manage = actionButton(
            getString(R.string.perm_manage), cGreen, "#14392E", "#1E5C46", 999, 11f
        ) {
            permsExpanded = true
            refreshPerms()
        }

        bar.addView(check)
        bar.addView(label, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        bar.addView(manage)
        return bar
    }

    private fun permRow(
        title: String,
        desc: String,
        granted: Boolean,
        onClick: () -> Unit
    ): LinearLayout {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutDirection = View.LAYOUT_DIRECTION_RTL
            isClickable = true
            setOnClickListener { onClick() }
        }

        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = View.LAYOUT_DIRECTION_RTL
            setPadding(dp(10), 0, dp(10), 0)
        }

        val t = TextView(this).apply {
            text = title
            setTextColor(color(cText))
            textSize = 14f
            setTypeface(null, Typeface.BOLD)
        }

        val d = TextView(this).apply {
            text = desc
            setTextColor(color(cMuted))
            textSize = 11.5f
            setPadding(0, dp(3), 0, 0)
        }

        col.addView(t)
        col.addView(d)

        row.addView(dot(if (granted) cGreen else cAmber))
        row.addView(col, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        row.addView(
            pill(
                getString(if (granted) R.string.badge_on else R.string.badge_off),
                if (granted) cGreen else cAmber,
                if (granted) "#0E2A22" else "#2A2110",
                if (granted) "#1E5C46" else "#6B4E12"
            )
        )
        return row
    }

    private fun refreshApi() {
        apiCard.removeAllViews()
        val key = Prefs.getApiKey(this)
        val hasKey = key.isNotBlank()

        val head = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutDirection = View.LAYOUT_DIRECTION_RTL
        }

        val title = TextView(this).apply {
            text = getString(R.string.gemini_section_title)
            setTextColor(color(cText))
            textSize = 15f
            setTypeface(null, Typeface.BOLD)
            setPadding(dp(10), 0, dp(10), 0)
        }

        head.addView(dot(if (hasKey) cGreen else cDim))
        head.addView(title, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        apiCard.addView(head)

        if (hasKey && !apiEditing) {
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                layoutDirection = View.LAYOUT_DIRECTION_RTL
            }

            val connected = TextView(this).apply {
                text = getString(R.string.gemini_connected)
                setTextColor(color(cGreen))
                textSize = 13f
                setTypeface(null, Typeface.BOLD)
            }

            row.addView(
                connected,
                LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            )
            row.addView(
                actionButton(
                    getString(R.string.gemini_change), cSky, "#0E2233", "#1B4A63", 999, 12f
                ) {
                    apiEditing = true
                    refreshApi()
                }
            )
            apiCard.addView(row, cardParams(12))
            return
        }

        val input = EditText(this).apply {
            hint = getString(R.string.gemini_hint)
            setText(if (hasKey) key else "")
            setHintTextColor(color(cDim))
            setTextColor(color(cText))
            textSize = 13f
            isSingleLine = true
            background = box(cField, 12, cBorder)
            setPadding(dp(14), dp(12), dp(14), dp(12))
            layoutDirection = View.LAYOUT_DIRECTION_LTR
            textDirection = View.TEXT_DIRECTION_LTR
        }
        apiCard.addView(input, cardParams(12))
        apiCard.addView(
            actionButton(getString(R.string.gemini_save), "#04121F", cSky, null, 12) {
                Prefs.setApiKey(this@MainActivity, input.text.toString())
                apiEditing = false
                Toast.makeText(
                    this@MainActivity,
                    getString(R.string.gemini_saved_toast),
                    Toast.LENGTH_SHORT
                ).show()
                refreshApi()
            },
            cardParams(10)
        )
    }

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

    private fun refreshTimers() {
        val active = activeTimerPackages()
        timersCard.visibility = if (active.isEmpty()) View.GONE else View.VISIBLE

        if (active == timerPkgs && timerLabels.size == active.size) {
            for (pkg in active) {
                timerLabels[pkg]?.text = mmss(pkg)
            }
            return
        }

        timerPkgs = active
        timerLabels.clear()
        timersRows.removeAllViews()
        for (pkg in active) {
            timersRows.addView(timerRow(pkg))
        }
    }

    private fun timerRow(pkg: String): LinearLayout {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutDirection = View.LAYOUT_DIRECTION_RTL
            setPadding(0, dp(10), 0, dp(10))
        }

        val icon = ImageView(this).apply {
            appIcon(pkg)?.let { setImageDrawable(it) }
            layoutParams = LinearLayout.LayoutParams(dp(38), dp(38))
        }

        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = View.LAYOUT_DIRECTION_RTL
            setPadding(dp(10), 0, dp(10), 0)
        }

        val label = TextView(this).apply {
            text = try {
                packageManager.getApplicationLabel(packageManager.getApplicationInfo(pkg, 0)).toString()
            } catch (_: Exception) {
                pkg
            }
            setTextColor(color(cText))
            textSize = 14f
            setTypeface(null, Typeface.BOLD)
            maxLines = 1
        }

        val countdown = TextView(this).apply {
            text = mmss(pkg)
            setTextColor(color(cSky))
            textSize = 19f
            setTypeface(Typeface.MONOSPACE, Typeface.BOLD)
            setPadding(0, dp(2), 0, 0)
        }

        col.addView(label)
        col.addView(countdown)
        timerLabels[pkg] = countdown

        val lockNow = actionButton(
            getString(R.string.timers_lock_now), cRed, "#2A1416", "#7F1D1D", 999, 12f
        ) {
            Prefs.clearExpiry(this@MainActivity, pkg)
            refreshTimers()
            Toast.makeText(this@MainActivity, "تم قفل $pkg", Toast.LENGTH_SHORT).show()
        }

        row.addView(icon)
        row.addView(col, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        row.addView(lockNow)
        return row
    }

    private fun refreshApps() {
        appsTitle.text = getString(R.string.apps_count, selectedPackages.size)
        renderApps(searchInput.text?.toString() ?: "")
    }

    private fun renderApps(query: String) {
        appsContainer.removeAllViews()
        val q = query.trim().lowercase()
        val filtered = if (q.isEmpty()) allApps else allApps.filter {
            it.first.lowercase().contains(q) || it.second.lowercase().contains(q)
        }

        if (filtered.isEmpty()) {
            appsContainer.addView(
                TextView(this).apply {
                    text = getString(R.string.apps_empty)
                    setTextColor(color(cDim))
                    textSize = 13f
                    gravity = Gravity.CENTER
                    setPadding(0, dp(16), 0, dp(16))
                }
            )
            return
        }

        val thumbStates = arrayOf(
            intArrayOf(android.R.attr.state_checked),
            intArrayOf(-android.R.attr.state_checked)
        )
        val thumbColors = ColorStateList(
            thumbStates,
            intArrayOf(color(cSky), color("#64748B"))
        )
        val trackColors = ColorStateList(
            thumbStates,
            intArrayOf(color("#155E75"), color(cBorder))
        )

        for ((label, pkg) in filtered) {
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                layoutDirection = View.LAYOUT_DIRECTION_RTL
                setPadding(0, dp(7), 0, dp(7))
            }

            val icon = ImageView(this).apply {
                appIcon(pkg)?.let { setImageDrawable(it) }
                layoutParams = LinearLayout.LayoutParams(dp(38), dp(38))
            }

            val col = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                layoutDirection = View.LAYOUT_DIRECTION_RTL
                setPadding(dp(10), 0, dp(10), 0)
            }

            val nameView = TextView(this).apply {
                text = label
                setTextColor(color(cText))
                textSize = 14f
                maxLines = 1
                ellipsize = android.text.TextUtils.TruncateAt.END
            }

            val pkgView = TextView(this).apply {
                text = pkg
                setTextColor(color(cDim))
                textSize = 10.5f
                maxLines = 1
                ellipsize = android.text.TextUtils.TruncateAt.MIDDLE
                setPadding(0, dp(2), 0, 0)
            }

            col.addView(nameView)
            col.addView(pkgView)

            val toggle = Switch(this).apply {
                isChecked = selectedPackages.contains(pkg)
                thumbTintList = thumbColors
                trackTintList = trackColors
                setOnCheckedChangeListener { _, checked ->
                    if (checked) selectedPackages.add(pkg) else selectedPackages.remove(pkg)
                    Prefs.setBlockedPackages(this@MainActivity, selectedPackages)
                    appsTitle.text = getString(R.string.apps_count, selectedPackages.size)
                    refreshTimers()
                }
            }

            row.addView(icon)
            row.addView(col, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
            row.addView(toggle)
            appsContainer.addView(row)
        }
    }
}
