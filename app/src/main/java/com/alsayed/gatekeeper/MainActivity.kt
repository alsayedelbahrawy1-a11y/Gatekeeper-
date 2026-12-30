package com.alsayed.gatekeeper

import android.app.Activity
import android.app.AlertDialog
import android.app.Dialog
import android.content.Intent
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.OpenableColumns
import android.provider.Settings
import android.util.TypedValue
import android.text.Editable
import android.text.Layout
import android.text.StaticLayout
import android.text.TextDirectionHeuristics
import android.text.TextPaint
import android.text.InputType
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.view.Window
import android.widget.CheckBox
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.TextView
import android.widget.Toast
import androidx.core.view.doOnLayout
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.roundToInt

class MainActivity : Activity() {

    private sealed class StatsScreen {
        object Overview : StatsScreen()
        object Lifetime : StatsScreen()
        object AllApps : StatsScreen()
        data class AppDetail(val pkg: String, val appLabel: String) : StatsScreen()
    }

    private var currentTab = 0
    private var selectedDayIdx = 6
    private val selectedPackages = mutableSetOf<String>()
    private var allApps: List<Pair<String, String>> = emptyList()
    private var searchQuery = ""
    private var appFilterProtectedOnly = false
    private var editingApiKey = false
    private var focusDurationMin = 25
    private var skipNextAppRefresh = false
    private var exportIncludeApiKey = false
    private var pendingReceiptModel: ReceiptModel? = null
    private var pendingReceiptIncludeExcuses = false
    private var pendingReceiptShowStamps = true
    private var pendingReceiptDarkTicket = false
    private var appsTodayMap: Map<String, AppTodayStats> = emptyMap()
    private var appsFilter = 0 // 0 = All, 1 = Protected, 2 = Most tempted
    private var focusModeFlow = false

    private val statsStack = ArrayList<StatsScreen>().apply { add(StatsScreen.Overview) }
    private var statsLoadToken = 0

    private val handler = Handler(Looper.getMainLooper())
    private var tickerActive = false

    private val appIconCache = ConcurrentHashMap<String, Drawable>()
    private val missingIconPkgs = ConcurrentHashMap.newKeySet<String>()
    private val appIconViews = HashMap<String, ImageView>()
    private var iconLoaderToken = 0
    private val searchDebounceRunnable = Runnable { populateAppsList() }

    private lateinit var contentHost: FrameLayout
    private lateinit var tabContainers: List<LinearLayout>
    private var tabBarWrapRef: FrameLayout? = null

    private var sessionCtaTextRef: TextView? = null
    private var settingsScrollRef: ScrollView? = null
    private var permissionsCardRef: View? = null
    private var pendingPermissionsScroll = false
    private val openWindowTimerRefs = mutableMapOf<String, TextView>()
    private val openWindowDrainRefs = mutableMapOf<String, View>()
    private var appsCountLabelRef: TextView? = null
    private var appsListContainerRef: LinearLayout? = null
    private var focusEndsRef: TextView? = null

    private val liveTick = object : Runnable {
        override fun run() {
            tickerActive = false
            when (currentTab) {
                0 -> {
                    updateLiveTimers()
                    if (hasTodayLiveTimer()) {
                        tickerActive = true
                        handler.postDelayed(this, 1000L)
                    }
                }
                3 -> {
                    val now = System.currentTimeMillis()
                    focusEndsRef?.text = "Ends around ${Ui.formatEndTime(focusDurationMin * 60_000L)}"
                    val delay = (60_000L - (now % 60_000L) + 250L).coerceIn(1000L, 60_250L)
                    tickerActive = true
                    handler.postDelayed(this, delay)
                }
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
        if (savedInstanceState != null) {
            currentTab = savedInstanceState.getInt(STATE_TAB, currentTab).coerceIn(0, 4)
            selectedDayIdx = savedInstanceState.getInt(STATE_DAY_IDX, selectedDayIdx).coerceIn(0, 6)
            searchQuery = savedInstanceState.getString(STATE_SEARCH, searchQuery) ?: ""
            appFilterProtectedOnly = savedInstanceState.getBoolean(STATE_PROTECTED_ONLY, appFilterProtectedOnly)
            focusDurationMin = savedInstanceState.getInt(STATE_FOCUS_MIN, focusDurationMin).coerceIn(1, 600)
            exportIncludeApiKey = savedInstanceState.getBoolean(STATE_EXPORT_KEY, false)
            focusModeFlow = savedInstanceState.getBoolean(STATE_FOCUS_FLOW, focusModeFlow)
            appsFilter = savedInstanceState.getInt(STATE_APPS_FILTER, appsFilter).coerceIn(0, 2)
            appFilterProtectedOnly = appsFilter == 1
        } else if (intent?.getBooleanExtra(EXTRA_OPEN_PERMISSIONS, false) == true) {
            currentTab = SETTINGS_TAB
            pendingPermissionsScroll = true
        } else if (intent?.getBooleanExtra(EXTRA_SHOW_FOCUS, false) == true) {
            currentTab = FOCUS_TAB
        }
        Ui.applyDarkWindow(this)
        selectedPackages.clear()
        selectedPackages.addAll(Prefs.getBlockedPackages(this))
        refreshInstalledApps()
        skipNextAppRefresh = true
        buildShell()
        renderCurrentTab()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putInt(STATE_TAB, currentTab)
        outState.putInt(STATE_DAY_IDX, selectedDayIdx)
        outState.putString(STATE_SEARCH, searchQuery)
        outState.putBoolean(STATE_PROTECTED_ONLY, appFilterProtectedOnly)
        outState.putInt(STATE_FOCUS_MIN, focusDurationMin)
        outState.putBoolean(STATE_EXPORT_KEY, exportIncludeApiKey)
        outState.putBoolean(STATE_FOCUS_FLOW, focusModeFlow)
        outState.putInt(STATE_APPS_FILTER, appsFilter)
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        if (currentTab == 1 && statsStack.size > 1) {
            popStatsScreen()
            return
        }
        @Suppress("DEPRECATION")
        super.onBackPressed()
    }

    override fun onResume() {
        super.onResume()
        if (Prefs.getSessionEnd(this) in 1L..System.currentTimeMillis()) {
            SessionEndDispatch.alertIfDue(this)
        }
        if (Prefs.getBreakEnd(this) in 1L..System.currentTimeMillis()) {
            SessionEndDispatch.alertBreakIfDue(this)
        }
        if (!Prefs.isSessionActive(this) &&
            !Prefs.isSessionPaused(this) &&
            Prefs.getSessionEnd(this) <= 0L
        ) {
            Prefs.settleSession(this)
        }
        selectedPackages.clear()
        selectedPackages.addAll(Prefs.getBlockedPackages(this))
        if (skipNextAppRefresh) {
            skipNextAppRefresh = false
        } else {
            refreshInstalledApps()
        }
        renderCurrentTab()
        if (pendingPermissionsScroll) {
            pendingPermissionsScroll = false
            scrollToPermissions()
        }
        restartTicker()
    }

    override fun onNewIntent(intent: Intent?) {
        super.onNewIntent(intent)
        if (intent == null) return
        setIntent(intent)
        if (intent.getBooleanExtra(EXTRA_SHOW_FOCUS, false)) {
            currentTab = FOCUS_TAB
            updateTabStyles()
            renderCurrentTab()
            restartTicker()
            return
        }
        if (intent.getBooleanExtra(EXTRA_OPEN_PERMISSIONS, false)) {
            currentTab = SETTINGS_TAB
            pendingPermissionsScroll = true
            updateTabStyles()
            renderCurrentTab()
            restartTicker()
            pendingPermissionsScroll = false
            scrollToPermissions()
        }
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        @Suppress("DEPRECATION")
        super.onActivityResult(requestCode, resultCode, data)
        if (resultCode != RESULT_OK) return
        val uri = data?.data ?: return
        when (requestCode) {
            REQ_PICK_AUDIO -> handleCustomAudioPicked(uri)
            REQ_EXPORT_BACKUP -> handleBackupExport(uri)
            REQ_IMPORT_BACKUP -> handleBackupImport(uri)
            REQ_SAVE_RECEIPT -> handleReceiptSave(uri)
        }
    }

    private fun handleCustomAudioPicked(uri: Uri) {
        try {
            val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION
            contentResolver.takePersistableUriPermission(uri, flags)
        } catch (_: Throwable) {
        }
        val name = queryDisplayName(uri) ?: "Custom audio"
        Prefs.setSoundCustom(this, uri.toString(), name)
        Toast.makeText(this, "Custom audio saved: $name", Toast.LENGTH_SHORT).show()
        if (currentTab == SETTINGS_TAB) renderSettingsTab()
    }

    private fun queryDisplayName(uri: Uri): String? {
        return try {
            contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) cursor.getString(0) else null
            }
        } catch (_: Throwable) {
            null
        }
    }

    private fun handleBackupExport(uri: Uri) {
        val includeKey = exportIncludeApiKey
        val appCtx = applicationContext
        Thread {
            val res = BackupManager.exportToUri(appCtx, uri, includeKey)
            runOnUiThread {
                if (isFinishing || isDestroyed) return@runOnUiThread
                res.onSuccess {
                    Toast.makeText(this, "Backup exported successfully", Toast.LENGTH_SHORT).show()
                }.onFailure { err ->
                    AlertDialog.Builder(this)
                        .setTitle("Export failed")
                        .setMessage(err.message ?: "Unknown error.")
                        .setPositiveButton("OK", null)
                        .show()
                }
            }
        }.start()
    }

    private fun openReceiptPreview(date: String) {
        DailyReceipt.showPreviewDialog(this, date) { model, includeExcuses, showStamps, darkTicket ->
            pendingReceiptModel = model
            pendingReceiptIncludeExcuses = includeExcuses
            pendingReceiptShowStamps = showStamps
            pendingReceiptDarkTicket = darkTicket
            val intent = Intent(Intent.ACTION_CREATE_DOCUMENT).apply {
                addCategory(Intent.CATEGORY_OPENABLE)
                type = "image/png"
                putExtra(Intent.EXTRA_TITLE, "awareness-receipt-${model.date}.png")
            }
            try {
                startActivityForResult(intent, REQ_SAVE_RECEIPT)
            } catch (_: Throwable) {
                Toast.makeText(this, "No file picker available", Toast.LENGTH_SHORT).show()
            }
        }
    }

    private fun handleReceiptSave(uri: Uri) {
        val model = pendingReceiptModel ?: return
        val incEx = pendingReceiptIncludeExcuses
        val shSt = pendingReceiptShowStamps
        val dkTicket = pendingReceiptDarkTicket
        val appCtx = applicationContext
        Thread {
            val res = DailyReceipt.savePngToUri(appCtx, uri, model, incEx, shSt, dkTicket)
            runOnUiThread {
                if (isFinishing || isDestroyed) return@runOnUiThread
                res.onSuccess {
                    Toast.makeText(this, "Receipt saved", Toast.LENGTH_SHORT).show()
                }.onFailure { err ->
                    AlertDialog.Builder(this)
                        .setTitle("Save failed")
                        .setMessage(err.message ?: "Could not save receipt.")
                        .setPositiveButton("OK", null)
                        .show()
                }
            }
        }.start()
    }

    private fun handleBackupImport(uri: Uri) {
        val appCtx = applicationContext
        Thread {
            val res = BackupManager.importFromUri(appCtx, uri)
            runOnUiThread {
                if (isFinishing || isDestroyed) return@runOnUiThread
                res.onSuccess { report ->
                    selectedPackages.clear()
                    selectedPackages.addAll(Prefs.getBlockedPackages(this))
                    refreshInstalledApps()
                    val msg = buildString {
                        append("Restored ").append(report.blockedAppsCount).append(" blocked apps, ")
                        append(report.daysCount).append(" days, ")
                        append(report.sessionsCount).append(" sessions, and ")
                        append(report.checkInsCount).append(" check-ins.")
                        if (report.apiKeyImported) append("\nGemini API key updated.")
                        if (report.skippedLiveTimers) append("\nActive timer/pass state was kept running untouched.")
                    }
                    AlertDialog.Builder(this)
                        .setTitle("Backup restored")
                        .setMessage(msg)
                        .setPositiveButton("OK", null)
                        .show()
                    renderCurrentTab()
                }.onFailure { err ->
                    AlertDialog.Builder(this)
                        .setTitle("Import failed")
                        .setMessage(err.message ?: "Could not read backup file.")
                        .setPositiveButton("OK", null)
                        .show()
                }
            }
        }.start()
    }

    private fun scrollToPermissions() {
        val scroll = settingsScrollRef ?: return
        val card = permissionsCardRef ?: return
        scroll.post {
            scroll.smoothScrollTo(0, (card.top - Ui.dp(this, 8)).coerceAtLeast(0))
        }
    }

    override fun onPause() {
        handler.removeCallbacks(liveTick)
        handler.removeCallbacks(searchDebounceRunnable)
        tickerActive = false
        super.onPause()
    }

    override fun onDestroy() {
        iconLoaderToken++
        statsLoadToken++
        handler.removeCallbacks(liveTick)
        handler.removeCallbacks(searchDebounceRunnable)
        appIconViews.clear()
        super.onDestroy()
    }

    private fun permissionsProgress(): Pair<Int, Int> {
        val coreOn = Ui.countPermissionsGranted(this)
        val notifState = AppPermissions.notificationsState(this)
        val alarmState = AppPermissions.exactAlarmsState(this)
        val extraTotal = listOf(notifState, alarmState).count { it != AppPermissions.State.NOT_NEEDED }
        val extraOn = listOf(notifState, alarmState).count { it == AppPermissions.State.ON }
        return (coreOn + extraOn) to (3 + extraTotal)
    }

    private fun hasTodayLiveTimer(): Boolean {
        if (Prefs.isSessionActive(this) || Prefs.isBreakActive(this)) return true
        val now = System.currentTimeMillis()
        return selectedPackages.any { Prefs.getExpiry(this, it) > now }
    }

    private fun restartTicker() {
        handler.removeCallbacks(liveTick)
        tickerActive = false
        startTickerIfNeeded()
    }

    private fun startTickerIfNeeded() {
        if (tickerActive) return
        when (currentTab) {
            0 -> if (hasTodayLiveTimer()) {
                tickerActive = true
                handler.postDelayed(liveTick, 1000L)
            }
            3 -> {
                val now = System.currentTimeMillis()
                val delay = (60_000L - (now % 60_000L) + 250L).coerceIn(1000L, 60_250L)
                tickerActive = true
                handler.postDelayed(liveTick, delay)
            }
        }
    }

    private fun updateLiveTimers() {
        val now = System.currentTimeMillis()
        val sessionExpiredNow = Prefs.getSessionEnd(this) in 1L..now
        if (sessionExpiredNow) {
            SessionEndDispatch.alertIfDue(this)
        }
        val breakExpiredNow = Prefs.getBreakEnd(this) in 1L..now
        if (breakExpiredNow) {
            SessionEndDispatch.alertBreakIfDue(this)
        }
        val pendingBreak = Prefs.pendingBreakPlan(this) != null
        val sessionActive = Prefs.isSessionActive(this)
        val sessionPaused = Prefs.isSessionPaused(this)
        val breakActive = Prefs.isBreakActive(this)
        sessionCtaTextRef?.text = when {
            pendingBreak -> "Session complete \u00B7 Break"
            breakActive -> "Break \u00B7 ${Ui.formatClock(Prefs.breakLeftMs(this))}"
            sessionActive -> "Resume Session \u00B7 ${Ui.formatClock(Prefs.sessionLeftMs(this))}"
            sessionPaused -> "Session Paused \u00B7 ${Ui.formatClock(Prefs.pausedLeftMs(this))}"
            else -> "Start Focus Session"
        }

        var needRefresh = sessionExpiredNow || breakExpiredNow
        for ((pkg, tv) in openWindowTimerRefs) {
            val left = Prefs.getExpiry(this, pkg) - now
            if (left <= 0L) {
                needRefresh = true
            } else {
                tv.text = Ui.formatClock(left)
                val windowMin = Prefs.grantedMinutes(this, pkg).let { if (it <= 0) 15 else it }
                openWindowDrainRefs[pkg]?.let { bar ->
                    val frac = (left.toFloat() / (windowMin * 60_000f)).coerceIn(0.03f, 1f)
                    val lp = bar.layoutParams as? FrameLayout.LayoutParams
                    val parentW = (bar.parent as? View)?.width ?: 0
                    if (lp != null && parentW > 0) {
                        lp.width = (parentW * frac).roundToInt()
                        bar.layoutParams = lp
                    }
                }
            }
        }
        if (needRefresh) {
            renderTodayTab()
        }
    }

    private fun cachedAppIcon(pkg: String): Drawable? {
        appIconCache[pkg]?.let { return it }
        if (missingIconPkgs.contains(pkg)) return null
        val icon = Ui.safeAppIcon(this, pkg)
        if (icon != null) {
            appIconCache[pkg] = icon
        } else {
            missingIconPkgs.add(pkg)
        }
        return icon
    }

    private fun preloadAppIcons(pkgs: List<String>) {
        val toLoad = pkgs.filter { !appIconCache.containsKey(it) && !missingIconPkgs.contains(it) }
        if (toLoad.isEmpty()) return
        val token = ++iconLoaderToken
        Thread {
            val loaded = HashMap<String, Drawable>()
            val missing = ArrayList<String>()
            for (pkg in toLoad) {
                if (token != iconLoaderToken) return@Thread
                val icon = Ui.safeAppIcon(applicationContext, pkg)
                if (icon != null) {
                    loaded[pkg] = icon
                } else {
                    missing.add(pkg)
                }
            }
            runOnUiThread {
                if (isFinishing || isDestroyed || token != iconLoaderToken) return@runOnUiThread
                appIconCache.putAll(loaded)
                missingIconPkgs.addAll(missing)
                if (currentTab == 2 && loaded.isNotEmpty()) {
                    loaded.forEach { (pkg, drawable) ->
                        appIconViews[pkg]?.setImageDrawable(drawable)
                    }
                }
            }
        }.start()
    }

    private fun isPackageInstalled(pkg: String): Boolean = try {
        packageManager.getApplicationInfo(pkg, 0)
        true
    } catch (_: Exception) {
        false
    }

    private fun refreshInstalledApps() {
        val apps = loadLaunchableApps()
        allApps = apps
        if (apps.isNotEmpty()) {
            val installed = apps.mapTo(HashSet(apps.size)) { it.second }
            val stale = selectedPackages.filterNot { pkg ->
                installed.contains(pkg) || isPackageInstalled(pkg)
            }
            if (stale.isNotEmpty()) {
                selectedPackages.removeAll(stale.toSet())
                Prefs.setBlockedPackages(this, selectedPackages)
            }
            val keep = HashSet<String>(installed.size + selectedPackages.size)
            keep.addAll(installed)
            keep.addAll(selectedPackages)
            appIconCache.keys.retainAll(keep)
            missingIconPkgs.retainAll(keep)
            preloadAppIcons(apps.map { it.second })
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
            background = AmbientBackgroundDrawable(Ui.circadianGlowColor(), Ui.BG, 0.34f)
        }

        contentHost = FrameLayout(this)
        root.addView(
            contentHost,
            FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT)
        )

        val tabBarWrap = FrameLayout(this).apply {
            setPadding(Ui.dp(this@MainActivity, 12), 0, Ui.dp(this@MainActivity, 12), Ui.dp(this@MainActivity, 14))
        }

        val tabBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = Ui.roundRect(
                Ui.TAB_BG,
                Ui.dpf(this@MainActivity, 32f),
                Ui.LINE,
                Ui.dp(this@MainActivity, 1).coerceAtLeast(1)
            )
            setPadding(Ui.dp(this@MainActivity, 5), Ui.dp(this@MainActivity, 5), Ui.dp(this@MainActivity, 5), Ui.dp(this@MainActivity, 5))
        }

        val defs = listOf(
            "Today" to IconKind.TODAY,
            "Stats" to IconKind.STATS,
            "Apps" to IconKind.APPS,
            "Focus" to IconKind.FOCUS,
            "Settings" to IconKind.SETTINGS
        )

        val built = mutableListOf<LinearLayout>()
        defs.forEachIndexed { idx, (label, kind) ->
            val iconView = VectorIconView(this, kind, Ui.DIM, filled = false, strokeDp = 1.75f)
            val labelTv = Ui.singleLineEllipsize(TextView(this).apply {
                text = label
                typeface = Ui.SANS_MEDIUM
                textSize = 10.5f
                gravity = Gravity.CENTER
                setPadding(0, Ui.dp(this@MainActivity, 3), 0, 0)
            })
            val item = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER
                isClickable = true
                isFocusable = true
                addView(iconView, LinearLayout.LayoutParams(Ui.dp(this@MainActivity, 20), Ui.dp(this@MainActivity, 20)))
                addView(labelTv)
                setOnClickListener {
                    IconAnim.tapBounce(this)
                    iconView.playTabAnimation()
                    if (currentTab != idx) {
                        currentTab = idx
                        if (idx == 1) resetStatsStack()
                        updateTabStyles()
                        renderCurrentTab()
                        restartTicker()
                    } else if (idx == 1 && statsStack.size > 1) {
                        resetStatsStack()
                        renderStatsCurrent()
                    }
                }
            }
            built.add(item)
            tabBar.addView(item, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f))
        }
        tabContainers = built
        updateTabStyles()

        tabBarWrap.addView(tabBar, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, Ui.dp(this, 64)))
        root.addView(
            tabBarWrap,
            FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM)
        )
        tabBarWrapRef = tabBarWrap

        setContentView(root)
        Ui.applyStatusBarInset(root)
    }

    private fun updateTabStyles() {
        val kinds = listOf(IconKind.TODAY, IconKind.STATS, IconKind.APPS, IconKind.FOCUS, IconKind.SETTINGS)
        tabContainers.forEachIndexed { idx, view ->
            val active = idx == currentTab
            view.background = if (active) {
                Ui.roundRect(
                    Ui.TAB_ACTIVE,
                    Ui.dpf(this, 26f),
                    if (Ui.isLight) Ui.SAGE_BORDER else Color.parseColor("#26C6D5B0"),
                    Ui.dp(this, 1).coerceAtLeast(1)
                )
            } else null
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

    private fun resetStatsStack() {
        statsStack.clear()
        statsStack.add(StatsScreen.Overview)
    }

    private fun pushStatsScreen(screen: StatsScreen) {
        statsStack.add(screen)
        renderStatsCurrent()
    }

    private fun popStatsScreen() {
        if (statsStack.size > 1) {
            statsStack.removeAt(statsStack.lastIndex)
        }
        renderStatsCurrent()
    }

    private fun renderCurrentTab() {
        handler.removeCallbacks(searchDebounceRunnable)
        statsLoadToken++
        openWindowTimerRefs.clear()
        openWindowDrainRefs.clear()
        appIconViews.clear()
        sessionCtaTextRef = null
        appsCountLabelRef = null
        appsListContainerRef = null
        focusEndsRef = null
        settingsScrollRef = null
        permissionsCardRef = null
        when (currentTab) {
            0 -> renderTodayTab()
            1 -> renderStatsCurrent()
            2 -> renderAppsTab()
            3 -> renderFocusTab()
            4 -> renderSettingsTab()
        }
        // حركة ناعمة عند تبديل التاب: ظهور + انزلاق بسيط لفوق.
        contentHost.getChildAt(0)?.let { child ->
            child.animate().cancel()
            child.alpha = 0f
            child.translationY = Ui.dpf(this, 8f)
            child.animate().alpha(1f).translationY(0f).setDuration(200L).start()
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
                Ui.dp(this@MainActivity, 14),
                Ui.dp(this@MainActivity, 20),
                Ui.dp(this@MainActivity, 108)
            )
        }
        scroll.addView(body)
        Ui.applyImeBottomPadding(scroll) { imeVisible ->
            tabBarWrapRef?.visibility = if (imeVisible) View.GONE else View.VISIBLE
        }
        return scroll to body
    }

    private fun cardLp(bottomDp: Int = 14): LinearLayout.LayoutParams {
        return LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { bottomMargin = Ui.dp(this@MainActivity, bottomDp) }
    }

    private fun renderTodayTab() {
        val (scroll, body) = newTabScroll()
        val week = Prefs.last7Days(this)
        val todayStats = week.lastOrNull()
        val focusMin = Prefs.focusMinutesToday(this)
        val goalMin = Prefs.dailyGoalMinutes(this).let { if (it <= 0) 120 else it }
        val pct = ((focusMin.toFloat() / goalMin.toFloat()) * 100f).roundToInt()
        val ratio = (focusMin.toFloat() / goalMin.toFloat()).coerceIn(0f, 1f)
        val todayFocusFromWeek = todayStats?.focusMinutes ?: focusMin
        val todayPassMinutes = todayStats?.passMinutes ?: 0

        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, 0, 0, Ui.dp(this@MainActivity, 6))
        }
        val name = Prefs.getName(this).ifBlank { "friend" }
        header.addView(LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            addView(Ui.noBreak(TextView(this@MainActivity).apply {
                text = Ui.formatEnglishDate()
                typeface = Ui.SANS_MEDIUM
                textSize = 12f
                setTextColor(Ui.MUTED)
            }))
            addView(Ui.singleLineEllipsize(TextView(this@MainActivity).apply {
                text = Ui.timeGreeting(name)
                typeface = Ui.SERIF
                textSize = 27f
                setTextColor(Ui.TEXT)
                setPadding(0, Ui.dp(this@MainActivity, 1), 0, 0)
            }))
        }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))

        header.addView(FrameLayout(this).apply {
            background = Ui.roundRect(Ui.SURFACE, Ui.dpf(this@MainActivity, 12f), Ui.LINE, Ui.dp(this@MainActivity, 1).coerceAtLeast(1))
            addView(
                MeridianMarkView(this@MainActivity, MeridianState.IDLE, ratio),
                FrameLayout.LayoutParams(Ui.dp(this@MainActivity, 22), Ui.dp(this@MainActivity, 22), Gravity.CENTER)
            )
        }, LinearLayout.LayoutParams(Ui.dp(this, 38), Ui.dp(this, 38)))
        body.addView(header)

        val ringSize = Ui.dp(this, 224)
        val ringFrame = FrameLayout(this).apply {
            layoutParams = LinearLayout.LayoutParams(ringSize, ringSize).apply {
                gravity = Gravity.CENTER_HORIZONTAL
                topMargin = Ui.dp(this@MainActivity, 8)
                bottomMargin = Ui.dp(this@MainActivity, 12)
            }
        }
        val ring = RingMeterView(this)
        ring.setProgress(ratio, animate = true)
        ringFrame.addView(ring, FrameLayout.LayoutParams(ringSize, ringSize))

        val pctRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
            val pctNumberTv = Ui.noBreak(TextView(this@MainActivity).apply {
                text = pct.toString()
                typeface = Ui.SERIF
                textSize = 52f
                setTextColor(Ui.TEXT)
                includeFontPadding = false
            })
            addView(pctNumberTv)
            if (pct > 0) Ui.animateIntText(pctNumberTv, pct) { "$it" }
            addView(Ui.noBreak(TextView(this@MainActivity).apply {
                text = "%"
                typeface = Ui.SERIF
                textSize = 24f
                setTextColor(Ui.SAGE)
                setPadding(Ui.dp(this@MainActivity, 2), Ui.dp(this@MainActivity, 6), 0, 0)
            }))
        }

        val centerBox = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            addView(pctRow)
            addView(Ui.noBreak(TextView(this@MainActivity).apply {
                text = if (pct >= 100) "Goal reached" else "${Ui.formatDuration(focusMin)} of ${Ui.formatDuration(goalMin)}"
                typeface = Ui.SANS_MEDIUM
                textSize = 12.5f
                setTextColor(if (pct >= 100) Ui.GREEN else Ui.MUTED)
                gravity = Gravity.CENTER
                setPadding(0, Ui.dp(this@MainActivity, 6), 0, 0)
            }))
        }
        ringFrame.addView(
            centerBox,
            FrameLayout.LayoutParams(FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.CENTER)
        )
        body.addView(ringFrame)

        val splitRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            addView(Ui.dotLabel(this@MainActivity, Ui.SAGE, "${Ui.formatDuration(todayFocusFromWeek)} focused", Ui.TEXT, 12.5f))
            addView(TextView(this@MainActivity).apply {
                text = "\u00B7"
                setTextColor(Ui.DIM)
                setPadding(Ui.dp(this@MainActivity, 12), 0, Ui.dp(this@MainActivity, 12), 0)
            })
            addView(Ui.dotLabel(this@MainActivity, Ui.ALLOW, "${Ui.formatDuration(todayPassMinutes)} allowed", Ui.TEXT, 12.5f))
        }
        body.addView(splitRow, cardLp(16))

        // احتفال 100% الهادي: بيل مرة واحدة في اليوم.
        if (pct >= 100) {
            val celebrate = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER
                background = Ui.roundRect(
                    if (Ui.isLight) Ui.SAGE_SOFT else Ui.SURFACE_2,
                    Ui.dpf(this@MainActivity, 99f),
                    if (Ui.isLight) Ui.SAGE_BORDER else Ui.LINE,
                    Ui.dp(this@MainActivity, 1).coerceAtLeast(1)
                )
                setPadding(Ui.dp(this@MainActivity, 16), Ui.dp(this@MainActivity, 9), Ui.dp(this@MainActivity, 16), Ui.dp(this@MainActivity, 9))
                addView(Ui.dotLabel(this@MainActivity, Ui.GREEN, "Day protected \u00B7 Full goal complete", Ui.TEXT, 12.5f))
            }
            body.addView(celebrate, cardLp(16))
            if (!Prefs.hasCelebratedGoalToday(this)) {
                Prefs.markGoalCelebratedToday(this)
                celebrate.post {
                    celebrate.performHapticFeedback(android.view.HapticFeedbackConstants.CONFIRM)
                    celebrate.animate().alpha(0.55f).setDuration(220L).withEndAction {
                        celebrate.animate().alpha(1f).setDuration(420L).start()
                    }.start()
                }
            }
        }

        val (permsReady, permsTotal) = permissionsProgress()
        if (permsReady < permsTotal) {
            val warnCard = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                background = Ui.cardBg(this@MainActivity, Ui.WARN_BG, 18, Ui.WARN_BORDER)
                setPadding(Ui.dp(this@MainActivity, 14), Ui.dp(this@MainActivity, 12), Ui.dp(this@MainActivity, 14), Ui.dp(this@MainActivity, 12))
                isClickable = true
                setOnClickListener {
                    IconAnim.tapBounce(this)
                    currentTab = SETTINGS_TAB
                    updateTabStyles()
                    renderCurrentTab()
                    restartTicker()
                    scrollToPermissions()
                }
                addView(
                    Ui.iconChip(
                        this@MainActivity,
                        IconKind.SHIELD,
                        sizeDp = 30,
                        iconDp = 15,
                        tint = Ui.AMBER,
                        bg = if (Ui.isLight) Color.parseColor("#F3E6C9") else Color.parseColor("#2A2215"),
                        border = if (Ui.isLight) Color.parseColor("#E0C48A") else Color.parseColor("#4A3B22"),
                        radiusDp = 9
                    ),
                    LinearLayout.LayoutParams(Ui.dp(this@MainActivity, 30), Ui.dp(this@MainActivity, 30)).apply {
                        marginEnd = Ui.dp(this@MainActivity, 10)
                    }
                )
                addView(TextView(this@MainActivity).apply {
                    text = "Permissions $permsReady/$permsTotal \u2014 finish setup"
                    typeface = Ui.SANS_MEDIUM
                    textSize = 13f
                    setTextColor(Ui.AMBER)
                }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
                addView(
                    VectorIconView(this@MainActivity, IconKind.CHEVRON_RIGHT, Ui.CREAM, strokeDp = 2.0f),
                    LinearLayout.LayoutParams(Ui.dp(this@MainActivity, 16), Ui.dp(this@MainActivity, 16))
                )
            }
            body.addView(warnCard, cardLp(14))
        }

        val pendingBreak = Prefs.pendingBreakPlan(this) != null
        val sessionActive = Prefs.isSessionActive(this)
        val sessionPaused = Prefs.isSessionPaused(this)
        val breakActive = Prefs.isBreakActive(this)
        val ctaLabel = when {
            pendingBreak -> "Session complete \u00B7 Break"
            breakActive -> "Break \u00B7 ${Ui.formatClock(Prefs.breakLeftMs(this))}"
            sessionActive -> "Resume Session \u00B7 ${Ui.formatClock(Prefs.sessionLeftMs(this))}"
            sessionPaused -> "Session Paused \u00B7 ${Ui.formatClock(Prefs.pausedLeftMs(this))}"
            else -> "Start Focus Session"
        }
        val sessionBtn = if (pendingBreak || breakActive || sessionActive || sessionPaused) {
            Ui.sageButton(this, ctaLabel, IconKind.STOPWATCH) {
                startActivity(Intent(this, SessionActivity::class.java))
            }
        } else {
            Ui.creamButton(this, ctaLabel, IconKind.STOPWATCH) {
                startActivity(Intent(this, SessionActivity::class.java))
            }
        }
        sessionCtaTextRef = sessionBtn.getChildAt(1) as? TextView
        body.addView(sessionBtn, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, Ui.dp(this, 54)).apply {
            bottomMargin = Ui.dp(this@MainActivity, 14)
        })

        val now = System.currentTimeMillis()
        val activeUnlocks = selectedPackages
            .map { it to (Prefs.getExpiry(this, it) - now) }
            .filter { it.second > 0L }
            .sortedBy { it.second }

        if (activeUnlocks.isNotEmpty()) {
            val unlockCard = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                background = Ui.cardBg(this@MainActivity, Ui.SURFACE, 22)
                setPadding(Ui.dp(this@MainActivity, 18), Ui.dp(this@MainActivity, 14), Ui.dp(this@MainActivity, 18), Ui.dp(this@MainActivity, 14))
                addView(LinearLayout(this@MainActivity).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    setPadding(0, 0, 0, Ui.dp(this@MainActivity, 10))
                    addView(Ui.capsLabel(this@MainActivity, "Open Windows", Ui.SAGE), LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
                    addView(Ui.noBreak(TextView(this@MainActivity).apply {
                        text = "Auto-locks at 00:00"
                        typeface = Ui.SANS
                        textSize = 11f
                        setTextColor(Ui.DIM)
                    }))
                })
            }

            activeUnlocks.forEachIndexed { idx, (pkg, leftMs) ->
                if (idx > 0) unlockCard.addView(Ui.divider(this, 10))
                val row = LinearLayout(this).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                }
                row.addView(ImageView(this).apply {
                    setImageDrawable(cachedAppIcon(pkg))
                    scaleType = ImageView.ScaleType.FIT_CENTER
                }, LinearLayout.LayoutParams(Ui.dp(this, 34), Ui.dp(this, 34)))

                row.addView(LinearLayout(this).apply {
                    orientation = LinearLayout.VERTICAL
                    setPadding(Ui.dp(this@MainActivity, 11), 0, Ui.dp(this@MainActivity, 8), 0)
                    addView(TextView(this@MainActivity).apply {
                        text = Ui.safeAppLabel(this@MainActivity, pkg)
                        typeface = Ui.SANS_MEDIUM
                        textSize = 14f
                        setTextColor(Ui.TEXT)
                        Ui.singleLineEllipsize(this)
                    })
                    addView(Ui.noBreak(TextView(this@MainActivity).apply {
                        text = "Temporary pass"
                        typeface = Ui.SANS
                        textSize = 11f
                        setTextColor(Ui.DIM)
                    }))
                }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))

                val timerTv = Ui.noBreak(TextView(this).apply {
                    text = Ui.formatClock(leftMs)
                    typeface = Ui.SERIF
                    textSize = 18f
                    setTextColor(Ui.SAGE)
                    setPadding(0, 0, Ui.dp(this@MainActivity, 10), 0)
                })
                openWindowTimerRefs[pkg] = timerTv
                row.addView(timerTv)

                row.addView(Ui.pillAction(this, "Lock", Ui.ERROR_BG, Ui.RED, Ui.ERROR_LINE, IconKind.LOCK) {
                    Prefs.clearExpiry(this, pkg)
                    Toast.makeText(this, "${Ui.safeAppLabel(this, pkg)} locked", Toast.LENGTH_SHORT).show()
                    renderTodayTab()
                    restartTicker()
                })
                unlockCard.addView(row)

                val track = FrameLayout(this).apply {
                    background = Ui.roundRect(if (Ui.isLight) Ui.SURFACE_3 else Color.parseColor("#242A21"), Ui.dpf(this@MainActivity, 2f))
                }
                val drain = View(this).apply {
                    background = Ui.gradientRect(
                        intArrayOf(Ui.GREEN, Ui.CREAM),
                        Ui.dpf(this@MainActivity, 2f),
                        GradientDrawable.Orientation.LEFT_RIGHT
                    )
                }
                val windowMin = Prefs.grantedMinutes(this, pkg).let { if (it <= 0) 15 else it }
                val initialFrac = (leftMs.toFloat() / (windowMin * 60_000f)).coerceIn(0.03f, 1f)
                openWindowDrainRefs[pkg] = drain
                track.addView(drain, FrameLayout.LayoutParams(0, Ui.dp(this, 4)))
                track.post {
                    val lp = drain.layoutParams as? FrameLayout.LayoutParams
                    val parentW = track.width
                    if (lp != null && parentW > 0) {
                        lp.width = (parentW * initialFrac).roundToInt()
                        drain.layoutParams = lp
                    }
                }
                unlockCard.addView(track, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, Ui.dp(this, 4)).apply {
                    topMargin = Ui.dp(this@MainActivity, 10)
                })
            }
            body.addView(unlockCard, cardLp(14))
        }

        val safeSel = selectedDayIdx.coerceIn(0, (week.size - 1).coerceAtLeast(0))
        val hasAnyFocus = week.any { it.focusMinutes > 0 }
        val selDay = week.getOrNull(safeSel)

        val weekCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = Ui.cardBg(this@MainActivity, Ui.SURFACE, 22)
            setPadding(Ui.dp(this@MainActivity, 18), Ui.dp(this@MainActivity, 16), Ui.dp(this@MainActivity, 18), Ui.dp(this@MainActivity, 14))
            addView(LinearLayout(this@MainActivity).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(0, 0, 0, Ui.dp(this@MainActivity, 12))
                addView(Ui.capsLabel(this@MainActivity, "This Week", Ui.MUTED), LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
                addView(Ui.noBreak(TextView(this@MainActivity).apply {
                    text = if (hasAnyFocus && selDay != null) {
                        "${Ui.dayNameLabel(selDay.date)}: ${Ui.formatDuration(selDay.focusMinutes)}"
                    } else {
                        "Just getting started"
                    }
                    typeface = Ui.SANS_MEDIUM
                    textSize = 11.5f
                    setTextColor(if (hasAnyFocus) Ui.SAGE else Ui.DIM)
                }))
            })
            if (week.isNotEmpty()) {
                addView(MiniWeekBarsView(this@MainActivity, week, goalMin, safeSel) { idx ->
                    selectedDayIdx = idx
                    renderTodayTab()
                })
            }
        }
        body.addView(weekCard, cardLp(14))

        val streak = Prefs.streakCount(this)
        val attemptsCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = Ui.cardBg(this@MainActivity, Ui.SURFACE, 22)
            setPadding(Ui.dp(this@MainActivity, 18), Ui.dp(this@MainActivity, 16), Ui.dp(this@MainActivity, 18), Ui.dp(this@MainActivity, 16))
            addView(LinearLayout(this@MainActivity).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(0, 0, 0, Ui.dp(this@MainActivity, 12))
                addView(Ui.capsLabel(this@MainActivity, "Check-Ins Today", Ui.MUTED), LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
                addView(Ui.noBreak(TextView(this@MainActivity).apply {
                    text = "${Ui.formatDuration(todayPassMinutes)} allowed"
                    typeface = Ui.SANS_MEDIUM
                    textSize = 11.5f
                    setTextColor(Ui.ALLOW)
                }))
            })
            addView(LinearLayout(this@MainActivity).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                addView(LinearLayout(this@MainActivity).apply {
                    orientation = LinearLayout.VERTICAL
                    addView(TextView(this@MainActivity).apply {
                        text = Prefs.blocksToday(this@MainActivity).toString()
                        typeface = Ui.SERIF
                        textSize = 34f
                        setTextColor(Ui.TEXT)
                    })
                    addView(Ui.dotLabel(this@MainActivity, Ui.RED, "Held back", Ui.MUTED, 12f))
                }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))

                addView(View(this@MainActivity).apply {
                    setBackgroundColor(Ui.LINE_STRONG)
                }, LinearLayout.LayoutParams(Ui.dp(this@MainActivity, 1).coerceAtLeast(1), Ui.dp(this@MainActivity, 44)))

                addView(LinearLayout(this@MainActivity).apply {
                    orientation = LinearLayout.VERTICAL
                    setPadding(Ui.dp(this@MainActivity, 18), 0, 0, 0)
                    addView(TextView(this@MainActivity).apply {
                        text = Prefs.passesToday(this@MainActivity).toString()
                        typeface = Ui.SERIF
                        textSize = 34f
                        setTextColor(Ui.TEXT)
                    })
                    addView(Ui.dotLabel(this@MainActivity, Ui.SAGE, "Passes granted", Ui.MUTED, 12f))
                }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
            })
            addView(Ui.divider(this@MainActivity, 12))
            addView(LinearLayout(this@MainActivity).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                addView(
                    VectorIconView(this@MainActivity, IconKind.FLAME, Ui.AMBER, strokeDp = 1.9f),
                    LinearLayout.LayoutParams(Ui.dp(this@MainActivity, 16), Ui.dp(this@MainActivity, 16)).apply {
                        marginEnd = Ui.dp(this@MainActivity, 7)
                    }
                )
                addView(Ui.singleLineEllipsize(TextView(this@MainActivity).apply {
                    text = "$streak-day streak"
                    typeface = Ui.SANS_MEDIUM
                    textSize = 13f
                    setTextColor(Ui.TEXT)
                }), LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
                addView(Ui.noBreak(TextView(this@MainActivity).apply {
                    text = "See stats \u2192"
                    typeface = Ui.SANS_MEDIUM
                    textSize = 12f
                    setTextColor(Ui.SAGE)
                    isClickable = true
                    setOnClickListener {
                        currentTab = 1
                        resetStatsStack()
                        updateTabStyles()
                        renderCurrentTab()
                        restartTicker()
                    }
                }))
            })
        }
        body.addView(attemptsCard, cardLp(12))

        // الاقتباس اللي تحت الشاشة بقى حديث اليوم. نفس الـTextView ونفس المكان والحجم
        // واللون، اللي اتغيّر هو مصدر النص بس: assets/hadith.json.
        val hadithLine = Hadith.today(this)
        if (hadithLine.isNotEmpty()) body.addView(TextView(this).apply {
            text = hadithLine
            typeface = Ui.SERIF
            textSize = QUOTE_TEXT_SIZE_SP
            setTextColor(Ui.DIM)
            gravity = Gravity.CENTER
            textDirection = View.TEXT_DIRECTION_RTL
            textAlignment = View.TEXT_ALIGNMENT_CENTER
            maxLines = 2
            setPadding(Ui.dp(this@MainActivity, 12), Ui.dp(this@MainActivity, 4), Ui.dp(this@MainActivity, 12), 0)
            fitQuoteTwoLines(this, hadithLine)
        })

        contentHost.removeAllViews()
        contentHost.addView(scroll)
    }

    /**
     * الحديث لازم يبان كامل في سطرين بالكتير على نفس عرض وحجم خط الاقتباس القديم.
     * بنقيس النص بنفس الخط والعرض قبل الرسم، ولو محتاج أكتر من سطرين بنصغّر الخط
     * نص نقطة لحد ما يدخل — من غير ما يتقص منه أي حرف.
     */
    private fun fitQuoteTwoLines(tv: TextView, line: CharSequence) {
        tv.doOnLayout {
            val width = tv.width - tv.paddingLeft - tv.paddingRight
            if (width <= 0) return@doOnLayout
            var size = QUOTE_TEXT_SIZE_SP
            while (size > MIN_QUOTE_TEXT_SIZE_SP) {
                val paint = TextPaint(tv.paint)
                paint.textSize = TypedValue.applyDimension(
                    TypedValue.COMPLEX_UNIT_SP, size, tv.resources.displayMetrics
                )
                val measured = StaticLayout.Builder
                    .obtain(line, 0, line.length, paint, width)
                    .setAlignment(Layout.Alignment.ALIGN_CENTER)
                    .setTextDirection(TextDirectionHeuristics.RTL)
                    .setIncludePad(false)
                    .build()
                if (measured.lineCount <= 2) break
                size -= 0.5f
            }
            tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, size)
        }
    }

    private fun renderStatsCurrent() {
        val screen = statsStack.lastOrNull() ?: StatsScreen.Overview
        val token = ++statsLoadToken
        val appCtx = applicationContext

        when (screen) {
            is StatsScreen.Overview -> renderStatsOverview(token)
            is StatsScreen.Lifetime -> {
                val goalMin = Prefs.dailyGoalMinutes(this).let { if (it <= 0) 120 else it }
                Thread {
                    val lifetime = HistoryStore.lifetimeStats(appCtx)
                    val gridDays = HistoryStore.recentDaysGrid(appCtx, 90)
                    val sessions = HistoryStore.allSessions(appCtx)
                    val dates = sessions.map { it.date }.distinct().sortedDescending().take(60)
                    val tasksByDate = dates.map { it to HistoryStore.groupedTasksForDate(appCtx, it) }
                    runOnUiThread {
                        if (isFinishing || isDestroyed || token != statsLoadToken || currentTab != 1) return@runOnUiThread
                        val view = StatsSubViews.buildLifetimeDetailView(
                            this,
                            lifetime,
                            gridDays,
                            goalMin,
                            sessions,
                            tasksByDate,
                            onBack = { popStatsScreen() },
                            onOpenReceipt = { date -> openReceiptPreview(date) }
                        )
                        contentHost.removeAllViews()
                        contentHost.addView(view)
                    }
                }.start()
            }
            is StatsScreen.AllApps -> {
                Thread {
                    val apps = HistoryStore.appSummaries(appCtx)
                    runOnUiThread {
                        if (isFinishing || isDestroyed || token != statsLoadToken || currentTab != 1) return@runOnUiThread
                        val view = StatsSubViews.buildAllAppsDetailView(
                            this,
                            apps,
                            iconProvider = { pkg -> cachedAppIcon(pkg) },
                            onBack = { popStatsScreen() },
                            onOpenApp = { app -> pushStatsScreen(StatsScreen.AppDetail(app.pkg, app.appLabel)) }
                        )
                        contentHost.removeAllViews()
                        contentHost.addView(view)
                    }
                }.start()
            }
            is StatsScreen.AppDetail -> {
                Thread {
                    val summary = HistoryStore.appSummaries(appCtx).firstOrNull { it.pkg == screen.pkg }
                    val checkIns = HistoryStore.checkInsForApp(appCtx, screen.pkg)
                    runOnUiThread {
                        if (isFinishing || isDestroyed || token != statsLoadToken || currentTab != 1) return@runOnUiThread
                        val view = StatsSubViews.buildSingleAppDetailView(
                            this,
                            screen.pkg,
                            summary?.appLabel ?: screen.appLabel,
                            cachedAppIcon(screen.pkg),
                            summary,
                            checkIns,
                            onBack = { popStatsScreen() }
                        )
                        contentHost.removeAllViews()
                        contentHost.addView(view)
                    }
                }.start()
            }
        }
    }

    private fun renderStatsOverview(token: Int) {
        val (scroll, body) = newTabScroll()
        val week = Prefs.last7Days(this)
        val goalMin = Prefs.dailyGoalMinutes(this).let { if (it <= 0) 120 else it }
        val totalFocus = week.sumOf { it.focusMinutes }
        val totalPassMin = week.sumOf { it.passMinutes }
        val totalBlocks = week.sumOf { it.blocks }
        val totalPasses = week.sumOf { it.passes }
        val avgFocus = if (week.isNotEmpty()) (totalFocus.toFloat() / week.size.toFloat()).roundToInt() else 0
        val bestDay = week.maxByOrNull { it.focusMinutes }
        val hasAnyData = totalFocus > 0 || totalPassMin > 0 || totalBlocks > 0
        val safeSel = selectedDayIdx.coerceIn(0, (week.size - 1).coerceAtLeast(0))
        val selDay = week.getOrNull(safeSel)

        body.addView(LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, 0, 0, Ui.dp(this@MainActivity, 14))
            addView(Ui.singleLineEllipsize(TextView(this@MainActivity).apply {
                text = "Stats"
                typeface = Ui.SERIF
                textSize = 29f
                setTextColor(Ui.TEXT)
            }), LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
            addView(Ui.pillAction(this@MainActivity, "Receipt", Ui.SURFACE_2, Ui.SAGE, Ui.LINE_STRONG) {
                val todayStr = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
                openReceiptPreview(todayStr)
            }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                marginEnd = Ui.dp(this@MainActivity, 8)
            })
            addView(Ui.capsLabel(this@MainActivity, "Last 7 Days", Ui.MUTED, 10.5f))
        })

        if (!hasAnyData) {
            body.addView(LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                background = Ui.cardBg(
                    this@MainActivity,
                    if (Ui.isLight) Ui.SAGE_SOFT else Color.parseColor("#182017"),
                    20,
                    if (Ui.isLight) Ui.SAGE_BORDER else Color.parseColor("#33C6D5B0")
                )
                setPadding(Ui.dp(this@MainActivity, 16), Ui.dp(this@MainActivity, 16), Ui.dp(this@MainActivity, 16), Ui.dp(this@MainActivity, 16))
                addView(FrameLayout(this@MainActivity).apply {
                    background = Ui.roundRect(Ui.SURFACE_2, Ui.dpf(this@MainActivity, 12f), Ui.LINE, Ui.dp(this@MainActivity, 1).coerceAtLeast(1))
                    addView(MeridianMarkView(this@MainActivity), FrameLayout.LayoutParams(Ui.dp(this@MainActivity, 22), Ui.dp(this@MainActivity, 22), Gravity.CENTER))
                }, LinearLayout.LayoutParams(Ui.dp(this@MainActivity, 40), Ui.dp(this@MainActivity, 40)).apply {
                    marginEnd = Ui.dp(this@MainActivity, 12)
                })
                addView(LinearLayout(this@MainActivity).apply {
                    orientation = LinearLayout.VERTICAL
                    addView(Ui.noBreak(TextView(this@MainActivity).apply {
                        text = "Just getting started"
                        typeface = Ui.SANS_MEDIUM
                        textSize = 14f
                        setTextColor(Ui.TEXT)
                    }))
                    addView(TextView(this@MainActivity).apply {
                        text = "Complete your first focus session \u2014 your weekly rhythm will appear right here."
                        typeface = Ui.SANS
                        textSize = 12f
                        setTextColor(Ui.MUTED)
                        setPadding(0, Ui.dp(this@MainActivity, 2), 0, 0)
                    })
                }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
            }, cardLp(14))
        }

        val chartCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = Ui.cardBg(this@MainActivity, Ui.SURFACE, 22)
            setPadding(Ui.dp(this@MainActivity, 18), Ui.dp(this@MainActivity, 16), Ui.dp(this@MainActivity, 18), Ui.dp(this@MainActivity, 16))
            addView(LinearLayout(this@MainActivity).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(0, 0, 0, Ui.dp(this@MainActivity, 14))
                addView(Ui.capsLabel(this@MainActivity, "Focus vs Allowed", Ui.MUTED), LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
                addView(Ui.dotLabel(this@MainActivity, Ui.SAGE, "Focus", Ui.MUTED, 11.5f))
                addView(View(this@MainActivity), LinearLayout.LayoutParams(Ui.dp(this@MainActivity, 12), 1))
                addView(Ui.dotLabel(this@MainActivity, Ui.ALLOW, "Allowed", Ui.MUTED, 11.5f))
            })
            if (week.isNotEmpty()) {
                addView(GroupedWeekChartView(this@MainActivity, week, goalMin, safeSel) { idx ->
                    selectedDayIdx = idx
                    renderStatsCurrent()
                })
            }
            if (selDay != null) {
                addView(LinearLayout(this@MainActivity).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    background = Ui.roundRect(Ui.SURFACE_2, Ui.dpf(this@MainActivity, 14f))
                    setPadding(Ui.dp(this@MainActivity, 14), Ui.dp(this@MainActivity, 10), Ui.dp(this@MainActivity, 14), Ui.dp(this@MainActivity, 10))
                    val dayTitle = Ui.dayNameLabel(selDay.date) + if (safeSel == week.lastIndex) " (Today)" else ""
                    addView(Ui.singleLineEllipsize(TextView(this@MainActivity).apply {
                        text = dayTitle
                        typeface = Ui.SANS_MEDIUM
                        textSize = 12f
                        setTextColor(Ui.TEXT)
                    }), LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
                    addView(Ui.noBreak(TextView(this@MainActivity).apply {
                        text = "${Ui.formatDuration(selDay.focusMinutes)} focused"
                        typeface = Ui.SANS_MEDIUM
                        textSize = 11.5f
                        setTextColor(Ui.SAGE)
                        setPadding(0, 0, Ui.dp(this@MainActivity, 12), 0)
                    }))
                    addView(Ui.noBreak(TextView(this@MainActivity).apply {
                        text = "${Ui.formatDuration(selDay.passMinutes)} allowed"
                        typeface = Ui.SANS_MEDIUM
                        textSize = 11.5f
                        setTextColor(Ui.ALLOW)
                    }))
                }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                    topMargin = Ui.dp(this@MainActivity, 10)
                })
            }
        }
        body.addView(chartCard, cardLp(14))

        fun totalTile(value: String, label: String, valueColor: Int): LinearLayout {
            return LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                background = Ui.cardBg(this@MainActivity, Ui.SURFACE, 20)
                setPadding(Ui.dp(this@MainActivity, 18), Ui.dp(this@MainActivity, 16), Ui.dp(this@MainActivity, 18), Ui.dp(this@MainActivity, 16))
                addView(Ui.noBreak(TextView(this@MainActivity).apply {
                    text = value
                    typeface = Ui.SERIF
                    textSize = 30f
                    setTextColor(valueColor)
                }))
                addView(Ui.noBreak(TextView(this@MainActivity).apply {
                    text = label
                    typeface = Ui.SANS
                    textSize = 12f
                    setTextColor(Ui.MUTED)
                    setPadding(0, Ui.dp(this@MainActivity, 5), 0, 0)
                }))
            }
        }

        body.addView(LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            addView(totalTile(Ui.formatDuration(totalFocus), "Total focus", Ui.SAGE), LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply { marginEnd = Ui.dp(this@MainActivity, 6) })
            addView(totalTile(Ui.formatDuration(totalPassMin), "Total allowed", Ui.ALLOW), LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply { marginStart = Ui.dp(this@MainActivity, 6) })
        }, cardLp(12))

        body.addView(LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            addView(totalTile(totalBlocks.toString(), "Total held", Ui.TEXT), LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply { marginEnd = Ui.dp(this@MainActivity, 6) })
            addView(totalTile(totalPasses.toString(), "Total passes", Ui.TEXT), LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply { marginStart = Ui.dp(this@MainActivity, 6) })
        }, cardLp(14))

        // صف Lifetime الهادئ — يفتح شاشة السجل الكامل وخريطة الـ 90 يوم ومهام اليوم.
        val lifetimeSubTv = Ui.singleLineEllipsize(TextView(this).apply {
            text = "Loading history..."
            typeface = Ui.SANS
            textSize = 12f
            setTextColor(Ui.MUTED)
        })
        body.addView(LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = Ui.cardBg(this@MainActivity, Ui.SURFACE, 20)
            setPadding(Ui.dp(this@MainActivity, 18), Ui.dp(this@MainActivity, 15), Ui.dp(this@MainActivity, 16), Ui.dp(this@MainActivity, 15))
            isClickable = true
            isFocusable = true
            setOnClickListener {
                IconAnim.tapBounce(this)
                pushStatsScreen(StatsScreen.Lifetime)
            }
            addView(
                Ui.iconChip(this@MainActivity, IconKind.FLAME, sizeDp = 36, iconDp = 16, tint = Ui.SAGE, bg = Ui.SURFACE_2, border = Ui.LINE),
                LinearLayout.LayoutParams(Ui.dp(this@MainActivity, 36), Ui.dp(this@MainActivity, 36)).apply { marginEnd = Ui.dp(this@MainActivity, 12) }
            )
            addView(LinearLayout(this@MainActivity).apply {
                orientation = LinearLayout.VERTICAL
                addView(Ui.noBreak(TextView(this@MainActivity).apply {
                    text = "Lifetime & Daily Log"
                    typeface = Ui.SANS_MEDIUM
                    textSize = 14f
                    setTextColor(Ui.TEXT)
                }))
                addView(lifetimeSubTv)
            }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply { marginEnd = Ui.dp(this@MainActivity, 8) })
            addView(
                VectorIconView(this@MainActivity, IconKind.CHEVRON_RIGHT, Ui.DIM, strokeDp = 2.0f),
                LinearLayout.LayoutParams(Ui.dp(this@MainActivity, 16), Ui.dp(this@MainActivity, 16))
            )
        }, cardLp(14))

        // كارت Top Apps المختصر (أعلى 3 تطبيقات فقط).
        val topAppsCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = Ui.cardBg(this@MainActivity, Ui.SURFACE, 22)
            setPadding(Ui.dp(this@MainActivity, 18), Ui.dp(this@MainActivity, 16), Ui.dp(this@MainActivity, 18), Ui.dp(this@MainActivity, 10))
        }
        val topAppsHeader = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, 0, 0, Ui.dp(this@MainActivity, 6))
            addView(Ui.capsLabel(this@MainActivity, "Top Apps", Ui.MUTED), LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        }
        val viewAllTv = Ui.noBreak(TextView(this).apply {
            text = "View all \u2192"
            typeface = Ui.SANS_MEDIUM
            textSize = 11.5f
            setTextColor(Ui.SAGE)
            visibility = View.GONE
            isClickable = true
            setOnClickListener {
                IconAnim.tapBounce(this)
                pushStatsScreen(StatsScreen.AllApps)
            }
        })
        topAppsHeader.addView(viewAllTv)
        topAppsCard.addView(topAppsHeader)
        val topAppsRows = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }
        topAppsCard.addView(topAppsRows)
        body.addView(topAppsCard, cardLp(14))

        body.addView(LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = Ui.cardBg(this@MainActivity, Ui.SURFACE, 22)
            setPadding(Ui.dp(this@MainActivity, 18), Ui.dp(this@MainActivity, 16), Ui.dp(this@MainActivity, 18), Ui.dp(this@MainActivity, 16))
            addView(
                Ui.iconChip(
                    this@MainActivity,
                    IconKind.STAR,
                    tint = Ui.AMBER,
                    bg = if (Ui.isLight) Color.parseColor("#F5EBD6") else Color.parseColor("#231E14"),
                    border = if (Ui.isLight) Color.parseColor("#E2C58E") else Color.parseColor("#3E331F")
                ),
                LinearLayout.LayoutParams(Ui.dp(this@MainActivity, 38), Ui.dp(this@MainActivity, 38)).apply { marginEnd = Ui.dp(this@MainActivity, 14) }
            )
            addView(LinearLayout(this@MainActivity).apply {
                orientation = LinearLayout.VERTICAL
                addView(Ui.capsLabel(this@MainActivity, "Best Day", Ui.DIM, 10f))
                addView(Ui.singleLineEllipsize(TextView(this@MainActivity).apply {
                    text = if (bestDay != null && bestDay.focusMinutes > 0) {
                        "${Ui.dayNameLabel(bestDay.date)} \u00B7 ${Ui.formatDuration(bestDay.focusMinutes)}"
                    } else {
                        "No peak day yet"
                    }
                    typeface = Ui.SERIF
                    textSize = 21f
                    setTextColor(Ui.TEXT)
                    setPadding(0, Ui.dp(this@MainActivity, 2), 0, 0)
                }))
            }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        }, cardLp(14))

        val avgRatio = (avgFocus.toFloat() / goalMin.toFloat()).coerceIn(0f, 1f)
        val goalTrack = FrameLayout(this).apply {
            background = Ui.roundRect(if (Ui.isLight) Ui.SURFACE_3 else Color.parseColor("#242A21"), Ui.dpf(this@MainActivity, 3f))
        }
        val goalFill = View(this).apply {
            background = Ui.gradientRect(
                intArrayOf(Ui.GREEN, Ui.CREAM),
                Ui.dpf(this@MainActivity, 3f),
                GradientDrawable.Orientation.LEFT_RIGHT
            )
        }
        goalTrack.post {
            val lp = goalFill.layoutParams
            lp.width = (goalTrack.width * avgRatio).roundToInt()
            goalFill.layoutParams = lp
        }
        goalTrack.addView(goalFill, FrameLayout.LayoutParams(0, Ui.dp(this, 6)))

        body.addView(LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = Ui.cardBg(this@MainActivity, Ui.SURFACE, 22)
            setPadding(Ui.dp(this@MainActivity, 18), Ui.dp(this@MainActivity, 16), Ui.dp(this@MainActivity, 18), Ui.dp(this@MainActivity, 16))
            addView(LinearLayout(this@MainActivity).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                addView(Ui.capsLabel(this@MainActivity, "Goal & Average", Ui.MUTED), LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
                addView(Ui.pillAction(this@MainActivity, "Edit Goal") {
                    Ui.showGoalEditorDialog(this@MainActivity) { renderStatsCurrent() }
                })
            })
            addView(LinearLayout(this@MainActivity).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.BOTTOM
                setPadding(0, Ui.dp(this@MainActivity, 12), 0, Ui.dp(this@MainActivity, 10))
                addView(Ui.noBreak(TextView(this@MainActivity).apply {
                    text = Ui.formatDuration(avgFocus)
                    typeface = Ui.SERIF
                    textSize = 30f
                    setTextColor(Ui.TEXT)
                }))
                addView(Ui.noBreak(TextView(this@MainActivity).apply {
                    text = " / day avg"
                    typeface = Ui.SANS
                    textSize = 12f
                    setTextColor(Ui.MUTED)
                    setPadding(Ui.dp(this@MainActivity, 2), 0, 0, Ui.dp(this@MainActivity, 4))
                }), LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
                addView(Ui.noBreak(TextView(this@MainActivity).apply {
                    text = "Goal: ${Ui.formatDuration(goalMin)}"
                    typeface = Ui.SANS_MEDIUM
                    textSize = 12.5f
                    setTextColor(Ui.SAGE)
                    setPadding(0, 0, 0, Ui.dp(this@MainActivity, 4))
                }))
            })
            addView(goalTrack, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, Ui.dp(this@MainActivity, 6)))
        }, cardLp(12))

        contentHost.removeAllViews()
        contentHost.addView(scroll)

        // تحميل ملخّص Lifetime وTop 3 Apps في الخلفية من HistoryStore.
        val appCtx = applicationContext
        Thread {
            val lifetime = HistoryStore.lifetimeStats(appCtx)
            val summaries = HistoryStore.appSummaries(appCtx)
            runOnUiThread {
                if (isFinishing || isDestroyed || token != statsLoadToken || currentTab != 1) return@runOnUiThread
                lifetimeSubTv.text = "${Ui.formatDuration(lifetime.totalFocusMinutes)} total \u00B7 Best streak ${lifetime.bestStreak}d"
                topAppsRows.removeAllViews()
                if (summaries.isEmpty()) {
                    viewAllTv.visibility = View.GONE
                    topAppsRows.addView(TextView(this).apply {
                        text = "No blocked opens recorded yet."
                        typeface = Ui.SANS
                        textSize = 12.5f
                        setTextColor(Ui.DIM)
                        setPadding(0, Ui.dp(this@MainActivity, 6), 0, Ui.dp(this@MainActivity, 10))
                    })
                } else {
                    viewAllTv.visibility = if (summaries.size > 3) View.VISIBLE else View.GONE
                    summaries.take(3).forEachIndexed { idx, app ->
                        if (idx > 0) topAppsRows.addView(Ui.divider(this, 2))
                        topAppsRows.addView(
                            StatsSubViews.appSummaryRow(this, app, cachedAppIcon(app.pkg)) {
                                pushStatsScreen(StatsScreen.AppDetail(app.pkg, app.appLabel))
                            }
                        )
                    }
                }
            }
        }.start()
    }

    private fun renderAppsTab() {
        val (scroll, body) = newTabScroll()

        body.addView(LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, 0, 0, Ui.dp(this@MainActivity, 12))
            addView(Ui.singleLineEllipsize(TextView(this@MainActivity).apply {
                text = "Apps"
                typeface = Ui.SERIF
                textSize = 29f
                setTextColor(Ui.TEXT)
            }), LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))

            val countBadge = Ui.noBreak(TextView(this@MainActivity).apply {
                text = "${selectedPackages.size} protected"
                typeface = Ui.SANS_MEDIUM
                textSize = 11.5f
                setTextColor(Ui.SAGE)
                background = Ui.roundRect(Ui.SAGE_SOFT, Ui.dpf(this@MainActivity, 99f), Ui.SAGE_BORDER, Ui.dp(this@MainActivity, 1).coerceAtLeast(1))
                setPadding(Ui.dp(this@MainActivity, 12), Ui.dp(this@MainActivity, 5), Ui.dp(this@MainActivity, 12), Ui.dp(this@MainActivity, 5))
            })
            appsCountLabelRef = countBadge
            addView(countBadge)
        })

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
        body.addView(searchFrame, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, Ui.dp(this, 46)).apply {
            bottomMargin = Ui.dp(this@MainActivity, 12)
        })

        val segWrap = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            background = Ui.roundRect(Ui.SURFACE, Ui.dpf(this@MainActivity, 99f), Ui.LINE, Ui.dp(this@MainActivity, 1).coerceAtLeast(1))
            setPadding(Ui.dp(this@MainActivity, 3), Ui.dp(this@MainActivity, 3), Ui.dp(this@MainActivity, 3), Ui.dp(this@MainActivity, 3))
        }
        val segLabels = listOf("All", "Protected", "Most tempted")
        val segViews = segLabels.map { label ->
            Ui.noBreak(TextView(this).apply {
                text = label
                typeface = Ui.SANS_MEDIUM
                textSize = 12f
                setPadding(
                    Ui.dp(this@MainActivity, 13),
                    Ui.dp(this@MainActivity, 6),
                    Ui.dp(this@MainActivity, 13),
                    Ui.dp(this@MainActivity, 6)
                )
                isClickable = true
            })
        }
        fun refreshSeg() {
            segViews.forEachIndexed { idx, tv ->
                val active = appsFilter == idx
                tv.background = if (active) Ui.roundRect(Ui.SURFACE_3, Ui.dpf(this, 99f)) else null
                tv.setTextColor(if (active) Ui.TEXT else Ui.MUTED)
            }
        }
        segViews.forEachIndexed { idx, tv ->
            tv.setOnClickListener {
                handler.removeCallbacks(searchDebounceRunnable)
                appsFilter = idx
                appFilterProtectedOnly = idx == 1
                refreshSeg()
                populateAppsList()
            }
        }
        refreshSeg()
        segViews.forEach { segWrap.addView(it) }
        body.addView(LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; addView(segWrap) }, cardLp(12))

        val listCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = Ui.cardBg(this@MainActivity, Ui.SURFACE, 22)
            setPadding(Ui.dp(this@MainActivity, 14), Ui.dp(this@MainActivity, 4), Ui.dp(this@MainActivity, 14), Ui.dp(this@MainActivity, 4))
        }
        appsListContainerRef = listCard
        body.addView(listCard)
        populateAppsList()
        preloadAppIcons(allApps.map { it.second })

        // مسحة واحدة لإحصائيات اليوم لكل التطبيقات، في الخلفية.
        val appCtx = applicationContext
        Thread {
            val map = try {
                HistoryStore.appTodayStatsMap(appCtx)
            } catch (_: Throwable) {
                emptyMap<String, AppTodayStats>()
            }
            runOnUiThread {
                if (isFinishing || isDestroyed || currentTab != 2) return@runOnUiThread
                appsTodayMap = map
                populateAppsList()
            }
        }.start()

        searchBox.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                searchQuery = s?.toString() ?: ""
                handler.removeCallbacks(searchDebounceRunnable)
                handler.postDelayed(searchDebounceRunnable, 120L)
            }
            override fun afterTextChanged(s: Editable?) {}
        })

        contentHost.removeAllViews()
        contentHost.addView(scroll)
    }

    private fun populateAppsList() {
        val container = appsListContainerRef ?: return
        appIconViews.clear()
        container.removeAllViews()

        val q = searchQuery.trim().lowercase()
        val filtered = allApps
            .filter { !appFilterProtectedOnly || selectedPackages.contains(it.second) }
            .filter { q.isEmpty() || it.first.lowercase().contains(q) || it.second.lowercase().contains(q) }
            .let { list ->
                if (appsFilter == 2) {
                    list.sortedByDescending { (_, pkg) ->
                        val st = appsTodayMap[pkg] ?: return@sortedByDescending 0
                        (st.blocks + st.denials) * 10 + st.passMinutes
                    }
                } else list
            }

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
            val iconView = ImageView(this).apply {
                appIconCache[pkg]?.let { setImageDrawable(it) }
                scaleType = ImageView.ScaleType.FIT_CENTER
            }
            appIconViews[pkg] = iconView
            row.addView(iconView, LinearLayout.LayoutParams(Ui.dp(this, 36), Ui.dp(this, 36)))
            row.addView(LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(Ui.dp(this@MainActivity, 12), 0, Ui.dp(this@MainActivity, 12), 0)
                addView(TextView(this@MainActivity).apply {
                    text = label
                    typeface = Ui.SANS_MEDIUM
                    textSize = 14f
                    setTextColor(Ui.TEXT)
                    Ui.singleLineEllipsize(this)
                })
                val todayStats = appsTodayMap[pkg]
                val isProtected = selectedPackages.contains(pkg)
                addView(TextView(this@MainActivity).apply {
                    text = if (isProtected && todayStats != null) {
                        val held = todayStats.blocks + todayStats.denials
                        if (held == 0 && todayStats.passMinutes == 0) "Quiet today"
                        else "Today: $held held \u00B7 ${todayStats.passMinutes}m allowed"
                    } else pkg
                    typeface = Ui.SANS
                    textSize = 11f
                    setTextColor(if (isProtected && todayStats != null) Ui.GREEN else Ui.DIM)
                    Ui.singleLineEllipsize(this)
                })
            }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
            if (selectedPackages.contains(pkg)) {
                val openDetail = VectorIconView(this, IconKind.CHEVRON_RIGHT, Ui.DIM, strokeDp = 1.9f).apply {
                    isClickable = true
                    setOnClickListener {
                        currentTab = 1
                        statsStack.clear()
                        statsStack.add(StatsScreen.Overview)
                        statsStack.add(StatsScreen.AppDetail(pkg, label))
                        updateTabStyles()
                        renderCurrentTab()
                        restartTicker()
                    }
                }
                row.addView(openDetail, LinearLayout.LayoutParams(Ui.dp(this, 16), Ui.dp(this, 16)).apply {
                    marginEnd = Ui.dp(this@MainActivity, 8)
                })
            }
            row.addView(Ui.toggleSwitch(this, selectedPackages.contains(pkg)) { checked ->
                if (checked) {
                    selectedPackages.add(pkg)
                    persistBlockedApps()
                } else {
                    UnblockChallenge.request(
                        this,
                        label,
                        onPassed = { selectedPackages.remove(pkg); persistBlockedApps() },
                        onClosed = { populateAppsList() }
                    )
                }
            })
            container.addView(row)
        }
    }

    private fun persistBlockedApps() {
        Prefs.setBlockedPackages(this, selectedPackages)
        appsCountLabelRef?.text = "${selectedPackages.size} protected"
    }

    /** القوالب: ضغطة طويلة بتحذف القالب بعد تأكيد، زي شاشة الجلسة. */
    private fun confirmDeleteFocusTemplate(tpl: SessionTemplate) {
        AlertDialog.Builder(this)
            .setTitle("Remove preset?")
            .setMessage("Remove \"${tpl.name}\" (${Ui.formatDuration(tpl.minutes)})?")
            .setPositiveButton("Remove") { _, _ ->
                Prefs.saveTemplates(this, Prefs.getTemplates(this).filterNot { it.id == tpl.id })
                renderCurrentTab()
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    /** الدقايق الحالية في تاب Focus: الرقم المكتوب في Custom لو مفتوح، وإلا الشريحة المختارة. */
    private fun focusEffectiveMinutes(): Int {
        val custom = focusCustomInput
        if (custom != null && custom.visibility == View.VISIBLE) {
            val typed = custom.text.toString().trim().toIntOrNull()
            if (typed != null && typed in 1..600) return typed
        }
        return focusDurationMin
    }

    /** حفظ قالب من تاب Focus: الدقايق الحالية + ستايل المشهد + الصوت + التاسك لو مكتوب. */
    private fun showFocusSaveTemplateDialog() {
        val minutes = focusEffectiveMinutes()
        val style = SessionScenePrefs.get(this)
        val soundKey = Prefs.sessionSound(this)
        val task = Prefs.continueTask(this).trim()

        val dialog = Dialog(this)
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE)
        dialog.window?.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))

        val nameInput = EditText(this).apply {
            hint = "Preset name (e.g. Deep work)"
            setText(task.take(20))
            setHintTextColor(Ui.DIM)
            setTextColor(Ui.TEXT)
            typeface = Ui.SANS
            textSize = 14f
            isSingleLine = true
            background = Ui.roundRect(Ui.SURFACE_2, Ui.dpf(this@MainActivity, 14f), Ui.LINE_STRONG, Ui.dp(this@MainActivity, 1).coerceAtLeast(1))
            setPadding(Ui.dp(this@MainActivity, 14), Ui.dp(this@MainActivity, 12), Ui.dp(this@MainActivity, 14), Ui.dp(this@MainActivity, 12))
        }

        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = View.LAYOUT_DIRECTION_LTR
            background = Ui.cardBg(this@MainActivity, Ui.BG, 24, Ui.LINE_STRONG)
            setPadding(Ui.dp(this@MainActivity, 20), Ui.dp(this@MainActivity, 20), Ui.dp(this@MainActivity, 20), Ui.dp(this@MainActivity, 18))
            addView(Ui.capsLabel(this@MainActivity, "Save preset", Ui.SAGE))
            addView(TextView(this@MainActivity).apply {
                text = "${Ui.formatDuration(minutes)} \u00B7 ${style.label} \u00B7 ${SessionSound.label(this@MainActivity, soundKey)}" +
                    if (task.isNotBlank()) " \u00B7 $task" else ""
                typeface = Ui.SANS
                textSize = 12.5f
                setTextColor(Ui.MUTED)
                setPadding(0, Ui.dp(this@MainActivity, 6), 0, Ui.dp(this@MainActivity, 12))
            })
            addView(nameInput, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))
            addView(
                Ui.creamButton(this@MainActivity, "Save") {
                    val label = nameInput.text.toString().trim()
                    if (label.isEmpty()) {
                        Toast.makeText(this@MainActivity, "Enter a preset name", Toast.LENGTH_SHORT).show()
                        return@creamButton
                    }
                    val current = Prefs.getTemplates(this@MainActivity).toMutableList()
                    if (current.size >= 6) {
                        Toast.makeText(this@MainActivity, "Up to 6 presets saved. Long-press one to remove it.", Toast.LENGTH_SHORT).show()
                        return@creamButton
                    }
                    current.add(
                        SessionTemplate(
                            id = "tpl_${System.currentTimeMillis()}",
                            name = label,
                            minutes = minutes,
                            sceneStyle = style.key,
                            soundKey = soundKey,
                            task = task
                        )
                    )
                    Prefs.saveTemplates(this@MainActivity, current)
                    dialog.dismiss()
                    renderCurrentTab()
                },
                LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, Ui.dp(this@MainActivity, 50)).apply {
                    topMargin = Ui.dp(this@MainActivity, 16)
                }
            )
        }
        dialog.setContentView(card)
        dialog.show()
    }

    private var focusTaskInput: EditText? = null
    private var focusCustomInput: EditText? = null

    private fun renderFocusTab() {
        val (scroll, body) = newTabScroll()
        val pendingBreak = Prefs.pendingBreakPlan(this) != null
        val breakLive = Prefs.isBreakActive(this)
        val sessionLive = Prefs.isSessionActive(this) || Prefs.isSessionPaused(this) || breakLive || pendingBreak

        body.addView(Ui.singleLineEllipsize(TextView(this).apply {
            text = "Focus"
            typeface = Ui.SERIF
            textSize = 29f
            setTextColor(Ui.TEXT)
        }))
        body.addView(TextView(this).apply {
            text = "Keep distracting apps strictly closed until your timer ends."
            typeface = Ui.SANS
            textSize = 13.5f
            setTextColor(Ui.MUTED)
            setPadding(0, Ui.dp(this@MainActivity, 4), 0, 0)
        })

        var applyFocusMode: () -> Unit = {}

        val modeWrap = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            background = Ui.roundRect(Ui.SURFACE, Ui.dpf(this@MainActivity, 99f), Ui.LINE, Ui.dp(this@MainActivity, 1).coerceAtLeast(1))
            setPadding(Ui.dp(this@MainActivity, 3), Ui.dp(this@MainActivity, 3), Ui.dp(this@MainActivity, 3), Ui.dp(this@MainActivity, 3))
        }
        val countSeg = Ui.noBreak(TextView(this).apply {
            text = "Countdown"
            typeface = Ui.SANS_MEDIUM
            textSize = 12.5f
            setPadding(Ui.dp(this@MainActivity, 16), Ui.dp(this@MainActivity, 7), Ui.dp(this@MainActivity, 16), Ui.dp(this@MainActivity, 7))
            isClickable = true
        })
        val flowSeg = Ui.noBreak(TextView(this).apply {
            text = "Flow \u221E"
            typeface = Ui.SANS_MEDIUM
            textSize = 12.5f
            setPadding(Ui.dp(this@MainActivity, 16), Ui.dp(this@MainActivity, 7), Ui.dp(this@MainActivity, 16), Ui.dp(this@MainActivity, 7))
            isClickable = true
        })
        modeWrap.addView(countSeg)
        modeWrap.addView(flowSeg)
        body.addView(LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            addView(modeWrap)
        }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
            topMargin = Ui.dp(this@MainActivity, 18)
        })

        val centerBlock = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(0, Ui.dp(this@MainActivity, 22), 0, Ui.dp(this@MainActivity, 8))
        }
        val sessionCaps = Ui.capsLabel(this, "Session Length", Ui.SAGE)
        centerBlock.addView(sessionCaps)
        val heroTv = Ui.noBreak(TextView(this).apply {
            text = Ui.formatDuration(focusDurationMin)
            typeface = Ui.SERIF
            textSize = 66f
            setTextColor(Ui.TEXT)
            gravity = Gravity.CENTER
            setPadding(0, Ui.dp(this@MainActivity, 8), 0, Ui.dp(this@MainActivity, 4))
        })
        val endsTv = Ui.noBreak(TextView(this).apply {
            text = "Ends around ${Ui.formatEndTime(focusDurationMin * 60_000L)}"
            typeface = Ui.SANS
            textSize = 13f
            setTextColor(Ui.MUTED)
            gravity = Gravity.CENTER
        })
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

        focusCustomInput = customInput

        val chipsRow = WrapLayout(this, Ui.dp(this, 8), Ui.dp(this, 8)).apply {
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
                text = if (m == -1) "Custom" else Ui.formatDuration(m)
                typeface = Ui.SANS_MEDIUM
                textSize = 13.5f
                setPadding(Ui.dp(this@MainActivity, 16), Ui.dp(this@MainActivity, 10), Ui.dp(this@MainActivity, 16), Ui.dp(this@MainActivity, 10))
                isClickable = true
                Ui.noBreak(this)
                setOnClickListener {
                    IconAnim.tapBounce(this)
                    if (m == -1) {
                        customOpen = true
                    } else {
                        customOpen = false
                        focusDurationMin = m
                        heroTv.text = Ui.formatDuration(m)
                        endsTv.text = "Ends around ${Ui.formatEndTime(m * 60_000L)}"
                    }
                    refreshChips()
                }
            }
            chipTvs.add(m to tv)
            chipsRow.addView(tv)
        }
        refreshChips()
        body.addView(chipsRow)
        body.addView(customInput, LinearLayout.LayoutParams(Ui.dp(this, 180), Ui.dp(this, 46)).apply {
            gravity = Gravity.CENTER_HORIZONTAL
            topMargin = Ui.dp(this@MainActivity, 12)
        })

        // القوالب المفضلة المحفوظة (تشغيل مباشر بضغطة واحدة بدون مجموعات تطبيقات).
        val templates = Prefs.getTemplates(this)
        if (!sessionLive) {
            val tplWrap = WrapLayout(this, Ui.dp(this, 7), Ui.dp(this, 7)).apply {
                setPadding(0, Ui.dp(this@MainActivity, 14), 0, 0)
            }
            for (tpl in templates) {
                tplWrap.addView(Ui.noBreak(TextView(this).apply {
                    text = "${tpl.name} \u00B7 ${Ui.formatDuration(tpl.minutes)}"
                    typeface = Ui.SANS_MEDIUM
                    textSize = 12f
                    setTextColor(Ui.SAGE)
                    background = Ui.roundRect(
                        Ui.SAGE_SOFT,
                        Ui.dpf(this@MainActivity, 99f),
                        Ui.SAGE_BORDER,
                        Ui.dp(this@MainActivity, 1).coerceAtLeast(1)
                    )
                    setPadding(Ui.dp(this@MainActivity, 13), Ui.dp(this@MainActivity, 7), Ui.dp(this@MainActivity, 13), Ui.dp(this@MainActivity, 7))
                    isClickable = true
                    isLongClickable = true
                    setOnLongClickListener {
                        confirmDeleteFocusTemplate(tpl)
                        true
                    }
                    setOnClickListener {
                        IconAnim.tapBounce(this)
                        // القوالب القديمة ممكن تكون شايلة "botanical"/"silk"، وfromKey بتحوّلهم.
                        SessionScenePrefs.set(this@MainActivity, SessionScenePrefs.fromKey(tpl.sceneStyle))
                        val safeSound = if (tpl.soundKey == SessionSound.CUSTOM && Prefs.soundCustomUri(this@MainActivity).isBlank()) {
                            SessionSound.OFF
                        } else tpl.soundKey
                        Prefs.setSessionSound(this@MainActivity, safeSound)
                        val startIntent = Intent(this@MainActivity, SessionActivity::class.java).apply {
                            putExtra(SessionActivity.EXTRA_START_MINUTES, tpl.minutes)
                            putExtra(SessionActivity.EXTRA_START_TASK, tpl.task)
                        }
                        startActivity(startIntent)
                    }
                }))
            }
            tplWrap.addView(Ui.noBreak(TextView(this).apply {
                text = "+ Save preset"
                typeface = Ui.SANS_MEDIUM
                textSize = 12f
                setTextColor(if (Ui.isLight) Ui.MUTED else Color.parseColor("#CBD3C4"))
                background = Ui.roundRect(
                    if (Ui.isLight) Ui.SURFACE_2 else Color.parseColor("#33141713"),
                    Ui.dpf(this@MainActivity, 99f),
                    if (Ui.isLight) Ui.LINE_STRONG else Color.parseColor("#33F2F1E8"),
                    Ui.dp(this@MainActivity, 1).coerceAtLeast(1)
                )
                setPadding(Ui.dp(this@MainActivity, 13), Ui.dp(this@MainActivity, 7), Ui.dp(this@MainActivity, 13), Ui.dp(this@MainActivity, 7))
                isClickable = true
                setOnClickListener {
                    IconAnim.tapBounce(this)
                    showFocusSaveTemplateDialog()
                }
            }))
            body.addView(tplWrap)
        }

        val blocked = selectedPackages.toList()
        body.addView(LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = Ui.cardBg(this@MainActivity, Ui.SURFACE, 22)
            setPadding(Ui.dp(this@MainActivity, 16), Ui.dp(this@MainActivity, 14), Ui.dp(this@MainActivity, 16), Ui.dp(this@MainActivity, 14))
            val stack = LinearLayout(this@MainActivity).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                blocked.take(3).forEachIndexed { idx, pkg ->
                    val iv = ImageView(this@MainActivity).apply {
                        setImageDrawable(cachedAppIcon(pkg))
                        scaleType = ImageView.ScaleType.FIT_CENTER
                    }
                    addView(iv, LinearLayout.LayoutParams(Ui.dp(this@MainActivity, 24), Ui.dp(this@MainActivity, 24)).apply {
                        if (idx > 0) marginStart = Ui.dp(this@MainActivity, -6)
                    })
                }
            }
            addView(stack, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                marginEnd = Ui.dp(this@MainActivity, 10)
            })
            addView(LinearLayout(this@MainActivity).apply {
                orientation = LinearLayout.VERTICAL
                addView(Ui.noBreak(TextView(this@MainActivity).apply {
                    text = when {
                        blocked.isEmpty() -> "No apps blocked"
                        blocked.size == 1 -> "1 app blocked"
                        else -> "${blocked.size} apps blocked"
                    }
                    typeface = Ui.SANS_MEDIUM
                    textSize = 13.5f
                    setTextColor(Ui.TEXT)
                }))
                addView(TextView(this@MainActivity).apply {
                    text = "No Gatekeeper passes allowed"
                    typeface = Ui.SANS
                    textSize = 11.5f
                    setTextColor(Ui.DIM)
                })
            }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
            addView(Ui.pillAction(this@MainActivity, "Edit") {
                currentTab = 2
                updateTabStyles()
                renderCurrentTab()
                restartTicker()
            })
        }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
            topMargin = Ui.dp(this@MainActivity, 22)
            bottomMargin = Ui.dp(this@MainActivity, 16)
        })

        // التاسك الاختياري: تحت كارت التطبيقات المحجوبة وفوق زرار البدء، ومخفي وقت أي
        // جلسة أو استراحة شغالة. مش بيظهر تحت العدّاد ولا في أي إشعار.
        if (!sessionLive) {
            val taskField = EditText(this).apply {
                hint = "Working on (optional)..."
                setHintTextColor(Ui.DIM)
                setTextColor(Ui.TEXT)
                typeface = Ui.SANS
                textSize = 13.5f
                isSingleLine = true
                setText(Prefs.continueTask(this@MainActivity))
                setSelection(text.length)
                background = Ui.roundRect(
                    if (Ui.isLight) Ui.SURFACE_2 else Color.parseColor("#33141713"),
                    Ui.dpf(this@MainActivity, 18f),
                    if (Ui.isLight) Ui.LINE_STRONG else Color.parseColor("#38F2F1E8"),
                    Ui.dp(this@MainActivity, 1).coerceAtLeast(1)
                )
                setPadding(
                    Ui.dp(this@MainActivity, 14),
                    Ui.dp(this@MainActivity, 10),
                    Ui.dp(this@MainActivity, 14),
                    Ui.dp(this@MainActivity, 10)
                )
                addTextChangedListener(object : TextWatcher {
                    override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
                    override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                        Prefs.setContinueTask(this@MainActivity, s?.toString() ?: "")
                    }
                    override fun afterTextChanged(s: Editable?) {}
                })
            }
            focusTaskInput = taskField
            body.addView(taskField, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                bottomMargin = Ui.dp(this@MainActivity, 14)
            })
        } else {
            focusTaskInput = null
        }

        val focusCta = when {
            pendingBreak -> "Session complete \u00B7 Break"
            breakLive -> "Open Break"
            sessionLive -> "Open Active Session"
            else -> "Start Focus Session"
        }
        val ctaCountdown = Ui.creamButton(this, focusCta, IconKind.PLAY) {
            val openIntent = Intent(this, SessionActivity::class.java)
            if (!sessionLive) {
                val mins = if (customOpen) {
                    val p = customInput.text.toString().trim().toIntOrNull()
                    if (p == null || p !in 1..600) {
                        Toast.makeText(this, "Enter a number from 1 to 600", Toast.LENGTH_SHORT).show()
                        return@creamButton
                    }
                    p
                } else focusDurationMin
                openIntent.putExtra(SessionActivity.EXTRA_START_MINUTES, mins)
                openIntent.putExtra(SessionActivity.EXTRA_START_TASK, Prefs.continueTask(this))
            }
            startActivity(openIntent)
        }
        val ctaFlow = Ui.creamButton(this, "Start Flow Session", IconKind.PLAY) {
            val openIntent = Intent(this, SessionActivity::class.java)
            openIntent.putExtra(SessionActivity.EXTRA_START_FLOW, true)
            openIntent.putExtra(SessionActivity.EXTRA_START_TASK, Prefs.continueTask(this))
            startActivity(openIntent)
        }
        body.addView(ctaCountdown)
        body.addView(ctaFlow)

        applyFocusMode = {
            val flow = focusModeFlow
            val activeBg = Ui.roundRect(Ui.SURFACE_3, Ui.dpf(this, 99f))
            countSeg.background = if (!flow) activeBg else null
            countSeg.setTextColor(if (!flow) Ui.TEXT else Ui.MUTED)
            flowSeg.background = if (flow) activeBg else null
            flowSeg.setTextColor(if (flow) Ui.TEXT else Ui.MUTED)
            sessionCaps.text = if (flow) "FLOW \u00B7 FREE SESSION" else "Session Length"
            if (flow) {
                heroTv.text = "\u221E"
                endsTv.text = "Counts up from 00:00 \u2014 finish whenever you're ready"
                focusEndsRef = null
            } else {
                heroTv.text = Ui.formatDuration(focusDurationMin)
                endsTv.text = "Ends around ${Ui.formatEndTime(focusDurationMin * 60_000L)}"
                focusEndsRef = endsTv
            }
            chipsRow.visibility = if (flow) View.GONE else View.VISIBLE
            customInput.visibility = if (flow || !customOpen) View.GONE else View.VISIBLE
            ctaCountdown.visibility = if (flow) View.GONE else View.VISIBLE
            ctaFlow.visibility = if (flow) View.VISIBLE else View.GONE
        }
        countSeg.setOnClickListener {
            IconAnim.tapBounce(it)
            focusModeFlow = false
            applyFocusMode()
        }
        flowSeg.setOnClickListener {
            IconAnim.tapBounce(it)
            focusModeFlow = true
            applyFocusMode()
        }
        applyFocusMode()

        contentHost.removeAllViews()
        contentHost.addView(scroll)
    }

    @Suppress("DEPRECATION")
    private fun renderSettingsTab() {
        val (scroll, body) = newTabScroll()
        settingsScrollRef = scroll
        val (permsReady, permsTotal) = permissionsProgress()

        body.addView(LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, 0, 0, Ui.dp(this@MainActivity, 14))
            addView(Ui.singleLineEllipsize(TextView(this@MainActivity).apply {
                text = "Settings"
                typeface = Ui.SERIF
                textSize = 29f
                setTextColor(Ui.TEXT)
            }), LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
            addView(Ui.statusBadge(this@MainActivity, "$permsReady/$permsTotal Ready", permsReady == permsTotal))
        })

        val permsCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = Ui.cardBg(this@MainActivity, Ui.SURFACE, 22)
            setPadding(Ui.dp(this@MainActivity, 16), Ui.dp(this@MainActivity, 14), Ui.dp(this@MainActivity, 16), Ui.dp(this@MainActivity, 14))
            addView(Ui.capsLabel(this@MainActivity, "Permissions", Ui.MUTED).apply {
                setPadding(0, 0, 0, Ui.dp(this@MainActivity, 8))
            })
        }
        permissionsCardRef = permsCard

        fun permRow(icon: IconKind, title: String, desc: String, ok: Boolean, onTap: () -> Unit) {
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                isClickable = true
                isFocusable = true
                setPadding(0, Ui.dp(this@MainActivity, 9), 0, Ui.dp(this@MainActivity, 9))
                setOnClickListener {
                    IconAnim.tapBounce(this)
                    try { onTap() } catch (_: Exception) {}
                }
            }
            row.addView(
                Ui.iconChip(
                    this, icon,
                    tint = if (ok) Ui.GREEN else Ui.AMBER,
                    bg = if (ok) {
                        if (Ui.isLight) Ui.SAGE_SOFT else Color.parseColor("#182317")
                    } else {
                        if (Ui.isLight) Color.parseColor("#F5EBD6") else Color.parseColor("#231E14")
                    },
                    border = if (ok) {
                        if (Ui.isLight) Ui.SAGE_BORDER else Color.parseColor("#2B3E28")
                    } else {
                        if (Ui.isLight) Color.parseColor("#E2C58E") else Color.parseColor("#3E331F")
                    }
                ),
                LinearLayout.LayoutParams(Ui.dp(this, 36), Ui.dp(this, 36)).apply { marginEnd = Ui.dp(this@MainActivity, 12) }
            )
            row.addView(LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(0, 0, Ui.dp(this@MainActivity, 8), 0)
                addView(Ui.singleLineEllipsize(TextView(this@MainActivity).apply {
                    text = title
                    typeface = Ui.SANS_MEDIUM
                    textSize = 13.5f
                    setTextColor(Ui.TEXT)
                }))
                addView(TextView(this@MainActivity).apply {
                    text = desc
                    typeface = Ui.SANS
                    textSize = 11.5f
                    setTextColor(Ui.MUTED)
                })
            }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
            row.addView(Ui.statusBadge(this, if (ok) "On" else "Enable", ok))
            permsCard.addView(row)
        }

        fun stateBadge(state: AppPermissions.State): View = when (state) {
            AppPermissions.State.ON -> Ui.statusBadge(this, state.label, true)
            AppPermissions.State.OFF -> Ui.statusBadge(this, state.label, false)
            else -> Ui.noBreak(TextView(this).apply {
                text = state.label
                typeface = Ui.SANS_MEDIUM
                textSize = 11f
                setTextColor(Ui.DIM)
                background = Ui.roundRect(
                    Ui.SURFACE_3,
                    Ui.dpf(this@MainActivity, 99f),
                    Ui.LINE,
                    Ui.dp(this@MainActivity, 1).coerceAtLeast(1)
                )
                setPadding(Ui.dp(this@MainActivity, 11), Ui.dp(this@MainActivity, 5), Ui.dp(this@MainActivity, 11), Ui.dp(this@MainActivity, 5))
            })
        }

        fun permStateRow(icon: IconKind, title: String, desc: String, state: AppPermissions.State, onTap: () -> Unit) {
            val off = state == AppPermissions.State.OFF
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                isClickable = off
                isFocusable = off
                setPadding(0, Ui.dp(this@MainActivity, 9), 0, Ui.dp(this@MainActivity, 9))
                if (off) {
                    setOnClickListener {
                        IconAnim.tapBounce(this)
                        try { onTap() } catch (_: Exception) {}
                    }
                }
            }
            row.addView(
                Ui.iconChip(
                    this, icon,
                    tint = if (off) Ui.AMBER else Ui.GREEN,
                    bg = if (off) {
                        if (Ui.isLight) Color.parseColor("#F5EBD6") else Color.parseColor("#231E14")
                    } else {
                        if (Ui.isLight) Ui.SAGE_SOFT else Color.parseColor("#182317")
                    },
                    border = if (off) {
                        if (Ui.isLight) Color.parseColor("#E2C58E") else Color.parseColor("#3E331F")
                    } else {
                        if (Ui.isLight) Ui.SAGE_BORDER else Color.parseColor("#2B3E28")
                    }
                ),
                LinearLayout.LayoutParams(Ui.dp(this, 36), Ui.dp(this, 36)).apply { marginEnd = Ui.dp(this@MainActivity, 12) }
            )
            row.addView(LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(0, 0, Ui.dp(this@MainActivity, 8), 0)
                addView(Ui.singleLineEllipsize(TextView(this@MainActivity).apply {
                    text = title
                    typeface = Ui.SANS_MEDIUM
                    textSize = 13.5f
                    setTextColor(Ui.TEXT)
                }))
                addView(TextView(this@MainActivity).apply {
                    text = desc
                    typeface = Ui.SANS
                    textSize = 11.5f
                    setTextColor(Ui.MUTED)
                })
            }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
            row.addView(stateBadge(state))
            permsCard.addView(row)
        }

        permRow(IconKind.SHIELD, "Accessibility Service", "Detects & closes blocked apps", Ui.isAccessibilityEnabled(this)) {
            startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
        }
        permsCard.addView(Ui.divider(this, 2))
        permRow(IconKind.LAYERS, "Display over other apps", "Opens Check In reliably", Ui.canDrawOverlays(this)) {
            startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")))
        }
        permsCard.addView(Ui.divider(this, 2))
        permRow(IconKind.BATTERY, "Unrestricted Battery", "Stops timer delays \u00B7 <1%/day", Ui.isBatteryUnrestricted(this)) {
            startActivity(Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:$packageName")))
        }
        permsCard.addView(Ui.divider(this, 2))
        permStateRow(
            IconKind.BELL,
            "Notifications",
            "Needed on Android 13+ \u00B7 session alerts and reminders",
            AppPermissions.notificationsState(this)
        ) { AppPermissions.openNotificationSettings(this) }
        permsCard.addView(Ui.divider(this, 2))
        permStateRow(
            IconKind.STOPWATCH,
            "Exact alarms",
            "Needed on Android 12+ \u00B7 wakes a sleeping phone at session end",
            AppPermissions.exactAlarmsState(this)
        ) { AppPermissions.openExactAlarmSettings(this) }
        permsCard.addView(Ui.divider(this, 2))
        permStateRow(
            IconKind.BELL,
            "Do Not Disturb (optional)",
            "Only needed if you turn on Auto DND during sessions",
            AppPermissions.dndPolicyState(this)
        ) { AppPermissions.openDndSettings(this) }

        // كارت المظهر: Light / Dark / System + تثبيت جلسات التركيز غامقة.
        val appearanceCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = Ui.cardBg(this@MainActivity, Ui.SURFACE, 22)
            setPadding(Ui.dp(this@MainActivity, 16), Ui.dp(this@MainActivity, 14), Ui.dp(this@MainActivity, 16), Ui.dp(this@MainActivity, 14))
            addView(Ui.capsLabel(this@MainActivity, "Appearance", Ui.MUTED).apply {
                setPadding(0, 0, 0, Ui.dp(this@MainActivity, 10))
            })
        }
        val appearanceWrap = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            background = Ui.roundRect(Ui.SURFACE_2, Ui.dpf(this@MainActivity, 99f), Ui.LINE, Ui.dp(this@MainActivity, 1).coerceAtLeast(1))
            setPadding(Ui.dp(this@MainActivity, 3), Ui.dp(this@MainActivity, 3), Ui.dp(this@MainActivity, 3), Ui.dp(this@MainActivity, 3))
        }
        val modeChoices = listOf("light" to "Light", "dark" to "Dark", "system" to "System")
        val modeViews = modeChoices.map { (key, label) ->
            Ui.noBreak(TextView(this).apply {
                text = label
                typeface = Ui.SANS_MEDIUM
                textSize = 12.5f
                gravity = Gravity.CENTER
                setPadding(Ui.dp(this@MainActivity, 6), Ui.dp(this@MainActivity, 8), Ui.dp(this@MainActivity, 6), Ui.dp(this@MainActivity, 8))
                isClickable = true
                val active = Prefs.themeMode(this@MainActivity) == key
                background = if (active) Ui.roundRect(Ui.SURFACE_3, Ui.dpf(this@MainActivity, 99f)) else null
                setTextColor(if (active) Ui.TEXT else Ui.MUTED)
                setOnClickListener {
                    IconAnim.tapBounce(this)
                    Prefs.setThemeMode(this@MainActivity, key)
                    Ui.applyTheme(this@MainActivity)
                    recreate()
                }
            })
        }
        modeViews.forEach { tv -> appearanceWrap.addView(tv, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)) }
        appearanceCard.addView(appearanceWrap, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))

        appearanceCard.addView(LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, Ui.dp(this@MainActivity, 12), 0, 0)
            addView(LinearLayout(this@MainActivity).apply {
                orientation = LinearLayout.VERTICAL
                addView(Ui.noBreak(TextView(this@MainActivity).apply {
                    text = "Keep Focus sessions dark"
                    typeface = Ui.SANS_MEDIUM
                    textSize = 13.5f
                    setTextColor(Ui.TEXT)
                }))
                addView(TextView(this@MainActivity).apply {
                    text = "In light mode, sessions stay paper-light by default."
                    typeface = Ui.SANS
                    textSize = 11.5f
                    setTextColor(Ui.MUTED)
                })
            }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
            addView(Ui.toggleSwitch(this@MainActivity, Prefs.isKeepFocusDarkEnabled(this@MainActivity)) { on ->
                Prefs.setKeepFocusDarkEnabled(this@MainActivity, on)
            })
        })
        body.addView(appearanceCard, cardLp(14))

        // كارت مذكرة الموسم: جملة قصيرة يقرأها Gemini مع كل قرار.
        val seasonCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = Ui.cardBg(this@MainActivity, Ui.SURFACE, 22)
            setPadding(Ui.dp(this@MainActivity, 16), Ui.dp(this@MainActivity, 14), Ui.dp(this@MainActivity, 16), Ui.dp(this@MainActivity, 14))
            addView(Ui.capsLabel(this@MainActivity, "Season Note (for Gemini)", Ui.MUTED).apply {
                setPadding(0, 0, 0, Ui.dp(this@MainActivity, 8))
            })
            addView(TextView(this@MainActivity).apply {
                text = "One line about this season of your life. The gatekeeper weighs it with every verdict."
                typeface = Ui.SANS
                textSize = 11.5f
                setTextColor(Ui.MUTED)
                setPadding(0, 0, 0, Ui.dp(this@MainActivity, 10))
            })
        }
        val seasonSaveRunnable = Runnable { }
        val seasonInput = EditText(this).apply {
            hint = "e.g. Finals in 3 weeks \u2014 protect my mornings"
            setHintTextColor(Ui.DIM)
            setTextColor(Ui.TEXT)
            typeface = Ui.SANS
            textSize = 13.5f
            isSingleLine = false
            maxLines = 2
            setText(Prefs.seasonNote(this@MainActivity))
            setSelection(text.length)
            background = Ui.roundRect(
                if (Ui.isLight) Ui.SURFACE_2 else Color.parseColor("#33141713"),
                Ui.dpf(this@MainActivity, 16f),
                if (Ui.isLight) Ui.LINE_STRONG else Color.parseColor("#33F2F1E8"),
                Ui.dp(this@MainActivity, 1).coerceAtLeast(1)
            )
            setPadding(
                Ui.dp(this@MainActivity, 13),
                Ui.dp(this@MainActivity, 10),
                Ui.dp(this@MainActivity, 13),
                Ui.dp(this@MainActivity, 10)
            )
            addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
                override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                    handler.removeCallbacks(seasonSaveRunnable)
                    val value = s?.toString() ?: ""
                    handler.postDelayed({ Prefs.setSeasonNote(this@MainActivity, value) }, 400L)
                }
                override fun afterTextChanged(s: Editable?) {}
            })
        }
        seasonCard.addView(seasonInput, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))
        body.addView(seasonCard, cardLp(14))

        body.addView(permsCard, cardLp(14))

        // كارت Focus & Guard: عدم الإزعاج التلقائي، وقفة التنفس، ومدة الحجز الأساسية.
        val guardCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = Ui.cardBg(this@MainActivity, Ui.SURFACE, 22)
            setPadding(Ui.dp(this@MainActivity, 16), Ui.dp(this@MainActivity, 16), Ui.dp(this@MainActivity, 16), Ui.dp(this@MainActivity, 16))
            addView(Ui.capsLabel(this@MainActivity, "Focus & Guard", Ui.MUTED).apply {
                setPadding(0, 0, 0, Ui.dp(this@MainActivity, 10))
            })
        }

        // سويتش عدم الإزعاج التلقائي.
        guardCard.addView(LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            addView(LinearLayout(this@MainActivity).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(0, 0, Ui.dp(this@MainActivity, 10), 0)
                addView(Ui.noBreak(TextView(this@MainActivity).apply {
                    text = "Auto Do Not Disturb"
                    typeface = Ui.SANS_MEDIUM
                    textSize = 13.5f
                    setTextColor(Ui.TEXT)
                }))
                addView(TextView(this@MainActivity).apply {
                    text = "Silences notifications while a session runs and restores after"
                    typeface = Ui.SANS
                    textSize = 11.5f
                    setTextColor(Ui.MUTED)
                })
            }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
            addView(Ui.toggleSwitch(this@MainActivity, Prefs.isDndSyncEnabled(this@MainActivity)) { checked ->
                Prefs.setDndSyncEnabled(this@MainActivity, checked)
                if (checked && AppPermissions.dndPolicyState(this@MainActivity) == AppPermissions.State.OFF) {
                    Toast.makeText(this@MainActivity, "Allow Do Not Disturb access to enable auto-sync", Toast.LENGTH_SHORT).show()
                    AppPermissions.openDndSettings(this@MainActivity)
                }
            })
        })
        guardCard.addView(Ui.divider(this, 12))

        // سويتش وقفة التنفس 5 ثوانٍ.
        guardCard.addView(LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            addView(LinearLayout(this@MainActivity).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(0, 0, Ui.dp(this@MainActivity, 10), 0)
                addView(Ui.noBreak(TextView(this@MainActivity).apply {
                    text = "5s breathing pause"
                    typeface = Ui.SANS_MEDIUM
                    textSize = 13.5f
                    setTextColor(Ui.TEXT)
                }))
                addView(TextView(this@MainActivity).apply {
                    text = "Brief pause before asking Gatekeeper on a blocked app"
                    typeface = Ui.SANS
                    textSize = 11.5f
                    setTextColor(Ui.MUTED)
                })
            }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
            addView(Ui.toggleSwitch(this@MainActivity, Prefs.isBreathPauseEnabled(this@MainActivity)) { checked ->
                Prefs.setBreathPauseEnabled(this@MainActivity, checked)
            })
        })
        guardCard.addView(Ui.divider(this, 12))

        // اختيار مدة الحجز الأساسية (تتضاعف فقط بعد 3 رفضات في ساعة بسقف 15 دقيقة).
        var curBaseHold = Prefs.baseHoldMinutes(this)
        val holdChips = ArrayList<Pair<Int, TextView>>()
        fun refreshHoldChips() {
            holdChips.forEach { (m, tv) ->
                val active = m == curBaseHold
                tv.background = Ui.roundRect(
                    if (active) Ui.CREAM else Ui.SURFACE_2,
                    Ui.dpf(this, 99f),
                    if (active) Ui.CREAM else Ui.LINE,
                    Ui.dp(this, 1).coerceAtLeast(1)
                )
                tv.setTextColor(if (active) Ui.INK else Ui.TEXT)
            }
        }
        val holdRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            addView(LinearLayout(this@MainActivity).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(0, 0, Ui.dp(this@MainActivity, 8), 0)
                addView(Ui.noBreak(TextView(this@MainActivity).apply {
                    text = "Base hold duration"
                    typeface = Ui.SANS_MEDIUM
                    textSize = 13.5f
                    setTextColor(Ui.TEXT)
                }))
                addView(TextView(this@MainActivity).apply {
                    text = "Doubles on 3rd refusal/hr (max 15m)"
                    typeface = Ui.SANS
                    textSize = 11f
                    setTextColor(Ui.MUTED)
                })
            }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
            val chipHolder = LinearLayout(this@MainActivity).apply {
                orientation = LinearLayout.HORIZONTAL
            }
            listOf(3, 5, 10).forEach { m ->
                val tv = Ui.noBreak(TextView(this@MainActivity).apply {
                    text = "${m}m"
                    typeface = Ui.SANS_MEDIUM
                    textSize = 12f
                    setPadding(Ui.dp(this@MainActivity, 12), Ui.dp(this@MainActivity, 6), Ui.dp(this@MainActivity, 12), Ui.dp(this@MainActivity, 6))
                    isClickable = true
                    setOnClickListener {
                        IconAnim.tapBounce(this)
                        curBaseHold = m
                        Prefs.setBaseHoldMinutes(this@MainActivity, m)
                        refreshHoldChips()
                    }
                })
                holdChips.add(m to tv)
                chipHolder.addView(tv, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                    marginStart = Ui.dp(this@MainActivity, 6)
                })
            }
            refreshHoldChips()
            addView(chipHolder)
        }
        guardCard.addView(holdRow)
        body.addView(guardCard, cardLp(14))

        // كارت الصوت المحيطي: مستوى الصوت + ملف صوتي محلي مخصص.
        val volPctTv = Ui.noBreak(TextView(this).apply {
            text = "${(Prefs.soundVolume(this@MainActivity) * 100f).roundToInt()}%"
            typeface = Ui.SANS_MEDIUM
            textSize = 12.5f
            setTextColor(Ui.SAGE)
        })
        val volBar = SeekBar(this).apply {
            max = 95 // 5% to 100%
            progress = ((Prefs.soundVolume(this@MainActivity) * 100f).roundToInt() - 5).coerceIn(0, 95)
            progressDrawable = Ui.roundRect(if (Ui.isLight) Ui.RING_TRACK else Color.parseColor("#232A20"), Ui.dpf(this@MainActivity, 4f))
            thumb = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setSize(Ui.dp(this@MainActivity, 20), Ui.dp(this@MainActivity, 20))
                setColor(Ui.CREAM)
                setStroke(Ui.dp(this@MainActivity, 2), Ui.SAGE)
            }
            splitTrack = false
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(sb: SeekBar?, p: Int, fromUser: Boolean) {
                    if (!fromUser) return
                    val pct = (p + 5).coerceIn(5, 100)
                    volPctTv.text = "$pct%"
                    Prefs.setSoundVolume(this@MainActivity, pct / 100f)
                }
                override fun onStartTrackingTouch(sb: SeekBar?) {}
                override fun onStopTrackingTouch(sb: SeekBar?) {}
            })
        }
        val customName = Prefs.soundCustomName(this)
        val hasCustomAudio = Prefs.soundCustomUri(this).isNotBlank()
        body.addView(LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = Ui.cardBg(this@MainActivity, Ui.SURFACE, 22)
            setPadding(Ui.dp(this@MainActivity, 16), Ui.dp(this@MainActivity, 16), Ui.dp(this@MainActivity, 16), Ui.dp(this@MainActivity, 16))
            addView(LinearLayout(this@MainActivity).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                addView(Ui.capsLabel(this@MainActivity, "Ambient Audio", Ui.MUTED), LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
                addView(volPctTv)
            })
            addView(volBar, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, Ui.dp(this@MainActivity, 32)).apply {
                topMargin = Ui.dp(this@MainActivity, 8)
            })
            addView(Ui.divider(this@MainActivity, 10))
            addView(LinearLayout(this@MainActivity).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                addView(LinearLayout(this@MainActivity).apply {
                    orientation = LinearLayout.VERTICAL
                    setPadding(0, 0, Ui.dp(this@MainActivity, 8), 0)
                    addView(Ui.noBreak(TextView(this@MainActivity).apply {
                        text = "Custom loop"
                        typeface = Ui.SANS_MEDIUM
                        textSize = 13.5f
                        setTextColor(Ui.TEXT)
                    }))
                    addView(Ui.singleLineEllipsize(TextView(this@MainActivity).apply {
                        text = if (hasCustomAudio) customName.ifBlank { "Selected audio" } else "None selected (.ogg / .mp3)"
                        typeface = Ui.SANS
                        textSize = 11.5f
                        setTextColor(Ui.MUTED)
                    }))
                }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
                if (hasCustomAudio) {
                    addView(Ui.pillAction(this@MainActivity, "Clear", Ui.ERROR_BG, Ui.RED, Ui.ERROR_LINE) {
                        Prefs.clearSoundCustom(this@MainActivity)
                        renderSettingsTab()
                    }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                        marginEnd = Ui.dp(this@MainActivity, 6)
                    })
                }
                addView(Ui.pillAction(this@MainActivity, "Pick file") {
                    val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
                        addCategory(Intent.CATEGORY_OPENABLE)
                        type = "audio/*"
                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION)
                    }
                    try {
                        startActivityForResult(intent, REQ_PICK_AUDIO)
                    } catch (_: Throwable) {
                        Toast.makeText(this@MainActivity, "No file picker available", Toast.LENGTH_SHORT).show()
                    }
                })
            })
        }, cardLp(14))

        val goalMin = Prefs.dailyGoalMinutes(this).let { if (it <= 0) 120 else it }
        body.addView(LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = Ui.cardBg(this@MainActivity, Ui.SURFACE, 22)
            setPadding(Ui.dp(this@MainActivity, 16), Ui.dp(this@MainActivity, 16), Ui.dp(this@MainActivity, 16), Ui.dp(this@MainActivity, 16))
            addView(LinearLayout(this@MainActivity).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                addView(Ui.capsLabel(this@MainActivity, "Daily Goal", Ui.MUTED), LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
                addView(Ui.noBreak(TextView(this@MainActivity).apply {
                    text = Ui.formatDuration(goalMin)
                    typeface = Ui.SANS_MEDIUM
                    textSize = 13f
                    setTextColor(Ui.SAGE)
                }))
            })
            addView(LinearLayout(this@MainActivity).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(0, Ui.dp(this@MainActivity, 12), 0, 0)
                addView(TextView(this@MainActivity).apply {
                    text = "Synced with Today ring & Stats chart"
                    typeface = Ui.SANS
                    textSize = 12.5f
                    setTextColor(Ui.MUTED)
                }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
                addView(Ui.pillAction(this@MainActivity, "Customize") {
                    Ui.showGoalEditorDialog(this@MainActivity) { renderSettingsTab() }
                })
            })
        }, cardLp(14))

        val apiCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = Ui.cardBg(this@MainActivity, Ui.SURFACE, 22)
            setPadding(Ui.dp(this@MainActivity, 16), Ui.dp(this@MainActivity, 16), Ui.dp(this@MainActivity, 16), Ui.dp(this@MainActivity, 16))
        }
        val currentKey = Prefs.getApiKey(this)
        val hasKey = currentKey.length >= 10
        apiCard.addView(LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            addView(Ui.capsLabel(this@MainActivity, "Gemini API", Ui.MUTED), LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
            addView(Ui.noBreak(TextView(this@MainActivity).apply {
                text = if (hasKey) "Connected" else "Missing"
                typeface = Ui.SANS_MEDIUM
                textSize = 11.5f
                setTextColor(if (hasKey) Ui.GREEN else Ui.RED)
            }))
        })

        if (!editingApiKey && hasKey) {
            apiCard.addView(LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(0, Ui.dp(this@MainActivity, 12), 0, 0)
                addView(Ui.iconChip(this@MainActivity, IconKind.KEY), LinearLayout.LayoutParams(Ui.dp(this@MainActivity, 36), Ui.dp(this@MainActivity, 36)).apply { marginEnd = Ui.dp(this@MainActivity, 12) })
                addView(TextView(this@MainActivity).apply {
                    text = "\u2022\u2022\u2022\u2022\u2022\u2022\u2022\u2022${currentKey.takeLast(4)}"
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
                background = Ui.roundRect(Ui.SURFACE_2, Ui.dpf(this@MainActivity, 14f), Ui.LINE_STRONG, Ui.dp(this@MainActivity, 1).coerceAtLeast(1))
                setPadding(Ui.dp(this@MainActivity, 14), Ui.dp(this@MainActivity, 12), Ui.dp(this@MainActivity, 14), Ui.dp(this@MainActivity, 12))
            }
            apiCard.addView(keyInput, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                topMargin = Ui.dp(this@MainActivity, 12)
                bottomMargin = Ui.dp(this@MainActivity, 10)
            })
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

        apiCard.addView(LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = Ui.roundRect(Ui.SURFACE_2, Ui.dpf(this@MainActivity, 99f), Ui.LINE, Ui.dp(this@MainActivity, 1).coerceAtLeast(1))
            setPadding(Ui.dp(this@MainActivity, 10), Ui.dp(this@MainActivity, 5), Ui.dp(this@MainActivity, 10), Ui.dp(this@MainActivity, 5))
            addView(VectorIconView(this@MainActivity, IconKind.GLOBE, Ui.MUTED, strokeDp = 1.8f), LinearLayout.LayoutParams(Ui.dp(this@MainActivity, 12), Ui.dp(this@MainActivity, 12)).apply { marginEnd = Ui.dp(this@MainActivity, 6) })
            addView(TextView(this@MainActivity).apply {
                text = "UI: English \u00B7 Gatekeeper: Egyptian Arabic"
                typeface = Ui.SANS_MEDIUM
                textSize = 11f
                setTextColor(Ui.MUTED)
            })
        }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
            topMargin = Ui.dp(this@MainActivity, 12)
        })
        body.addView(apiCard, cardLp(14))

        // كارت النسخ الاحتياطي المحلي (Export / Import JSON).
        val includeKeyCb = CheckBox(this).apply {
            text = "Include Gemini API key when exporting"
            isChecked = exportIncludeApiKey
            setTextColor(Ui.MUTED)
            textSize = 12f
            typeface = Ui.SANS
            setOnCheckedChangeListener { _, checked ->
                exportIncludeApiKey = checked
            }
        }
        body.addView(LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = Ui.cardBg(this@MainActivity, Ui.SURFACE, 22)
            setPadding(Ui.dp(this@MainActivity, 16), Ui.dp(this@MainActivity, 16), Ui.dp(this@MainActivity, 16), Ui.dp(this@MainActivity, 16))
            addView(Ui.capsLabel(this@MainActivity, "Backup & Restore", Ui.MUTED))
            addView(TextView(this@MainActivity).apply {
                text = "Save or restore settings, blocked apps, presets, and full history as a local JSON file."
                typeface = Ui.SANS
                textSize = 12f
                setTextColor(Ui.MUTED)
                setPadding(0, Ui.dp(this@MainActivity, 6), 0, Ui.dp(this@MainActivity, 6))
            })
            addView(includeKeyCb)
            addView(LinearLayout(this@MainActivity).apply {
                orientation = LinearLayout.HORIZONTAL
                setPadding(0, Ui.dp(this@MainActivity, 10), 0, 0)
                addView(Ui.pillAction(this@MainActivity, "Export JSON", Ui.CREAM, Ui.INK, null) {
                    val dateStamp = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
                    val intent = Intent(Intent.ACTION_CREATE_DOCUMENT).apply {
                        addCategory(Intent.CATEGORY_OPENABLE)
                        type = "application/json"
                        putExtra(Intent.EXTRA_TITLE, "awareness-backup-$dateStamp.json")
                    }
                    try {
                        startActivityForResult(intent, REQ_EXPORT_BACKUP)
                    } catch (_: Throwable) {
                        Toast.makeText(this@MainActivity, "No file picker available", Toast.LENGTH_SHORT).show()
                    }
                }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply { marginEnd = Ui.dp(this@MainActivity, 8) })
                addView(Ui.pillAction(this@MainActivity, "Import JSON", Ui.SURFACE_2, Ui.TEXT, Ui.LINE_STRONG) {
                    val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
                        addCategory(Intent.CATEGORY_OPENABLE)
                        type = "*/*"
                    }
                    try {
                        startActivityForResult(intent, REQ_IMPORT_BACKUP)
                    } catch (_: Throwable) {
                        Toast.makeText(this@MainActivity, "No file picker available", Toast.LENGTH_SHORT).show()
                    }
                }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
            })
        }, cardLp(14))

        val versionName = try {
            packageManager.getPackageInfo(packageName, 0).versionName ?: "3.6"
        } catch (_: Exception) {
            "3.6"
        }
        body.addView(LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = Ui.cardBg(this@MainActivity, Ui.SURFACE, 22)
            setPadding(Ui.dp(this@MainActivity, 16), Ui.dp(this@MainActivity, 16), Ui.dp(this@MainActivity, 16), Ui.dp(this@MainActivity, 16))
            addView(LinearLayout(this@MainActivity).apply {
                orientation = LinearLayout.VERTICAL
                addView(Ui.capsLabel(this@MainActivity, "Awareness", Ui.MUTED))
                addView(TextView(this@MainActivity).apply {
                    text = "Version $versionName \u00B7 Local-only data"
                    typeface = Ui.SANS
                    textSize = 12f
                    setTextColor(Ui.DIM)
                    setPadding(0, Ui.dp(this@MainActivity, 4), 0, 0)
                })
            }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
            addView(Ui.pillAction(this@MainActivity, "Setup", Ui.SURFACE_2, Ui.TEXT, Ui.LINE, IconKind.ROTATE) {
                startActivity(Intent(this@MainActivity, OnboardingActivity::class.java))
            })
        }, cardLp(12))

        contentHost.removeAllViews()
        contentHost.addView(scroll)
    }

    companion object {
        const val EXTRA_OPEN_PERMISSIONS = "open_permissions_section"
        const val EXTRA_SHOW_FOCUS = "show_focus_tab"
        private const val SETTINGS_TAB = 4
        private const val FOCUS_TAB = 3

        private const val REQ_PICK_AUDIO = 5101
        private const val REQ_EXPORT_BACKUP = 5102
        private const val REQ_IMPORT_BACKUP = 5103
        private const val REQ_SAVE_RECEIPT = 5104

        private const val STATE_TAB = "main_tab"
        private const val STATE_DAY_IDX = "main_day_idx"
        private const val STATE_SEARCH = "main_search"
        private const val STATE_PROTECTED_ONLY = "main_protected_only"
        private const val STATE_FOCUS_MIN = "main_focus_min"
        private const val STATE_FOCUS_FLOW = "state_focus_flow"
        private const val STATE_APPS_FILTER = "state_apps_filter"
        private const val STATE_EXPORT_KEY = "main_export_include_key"

        /** حجم خط الاقتباس تحت شاشة النهاردة، وأقل حجم بنسمح بيه لو النص طويل. */
        private const val QUOTE_TEXT_SIZE_SP = 13.5f
        private const val MIN_QUOTE_TEXT_SIZE_SP = 10f
    }
}