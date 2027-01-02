package com.alsayed.gatekeeper

import android.app.Activity
import android.app.AlertDialog
import android.app.Dialog
import android.app.TimePickerDialog
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.util.LruCache
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.OpenableColumns
import android.provider.Settings
import android.text.Editable
import android.text.InputType
import android.text.TextUtils
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.Window
import android.widget.CheckBox
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.TextView
import android.widget.Toast
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.lang.ref.WeakReference
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.roundToInt

class MainActivity : Activity() {

    private sealed class StatsScreen {
        object Overview : StatsScreen()
        object Lifetime : StatsScreen()
        object AllApps : StatsScreen()
        data class AppDetail(val pkg: String, val appLabel: String) : StatsScreen()
    }

    private var currentTab = TODAY_TAB
    private var selectedDayIdx = 6
    private val selectedPackages = mutableSetOf<String>()
    private var allApps: List<Pair<String, String>> = emptyList()
    private var searchQuery = ""
    private var editingApiKey = false
    private var skipNextAppRefresh = false
    private var exportIncludeApiKey = false
    private var pendingReceiptModel: ReceiptModel? = null
    private var pendingReceiptDate: String? = null
    private var pendingReceiptShowStamps = true
    private var pendingReceiptDarkTicket = false
    private var pendingReceiptHideTask = true
    private var pendingHadithEntry: Hadith.HadithEntry? = null
    private var pendingHadithId: Int = 0
    private var pendingHadithDarkTicket = false
    private var pendingWeeklyModel: WeeklyDigestModel? = null
    private var pendingWeeklyAnchor: String? = null
    private var pendingWeeklyDarkTicket = false
    private var pendingWeeklyHideTask = true
    private var appsTodayMap: Map<String, AppTodayStats> = emptyMap()
    private var appsFilter = 0 // 0 = All, 1 = Protected, 2 = Most tempted
    private var focusModeFlow = false
    private var selectedCountdownPresetId: String? = null
    private var selectedFlowPresetId: String? = null

    private var accPermissionsOpen = false
    private var accSeasonOpen = false
    private var accGeminiOpen = false
    private var accBackupOpen = false
    private var grpAppearanceOpen = false
    private var grpGatekeeperOpen = false
    private var grpProtectionOpen = false
    private var grpSessionsOpen = false
    private var grpSystemOpen = false
    private var landSettingsGroup = 0 // 0=Appearance, 1=Gatekeeper, 2=Protection, 3=Sessions, 4=System

    private val statsStack = ArrayList<StatsScreen>().apply { add(StatsScreen.Overview) }
    private var statsNavDir = 0 // +1 push, -1 pop
    private var statsLoadToken = 0
    private var todayGhostToken = 0
    private var reliefOffsetWeeks = 0
    private var focusLoadToken = 0
    private var allAppsWindow30d = true

    private val handler = Handler(Looper.getMainLooper())
    private var tickerActive = false
    private var seasonSaveRunnable: Runnable? = null
    private var activeResolvedIsLight: Boolean = false

    private val appIconCache = LruCache<String, Drawable>(180)
    private var appsRefreshToken = 0
    private val missingIconPkgs = ConcurrentHashMap.newKeySet<String>()
    private var appsAdapterRef: AppsAdapter? = null
    private var iconLoaderToken = 0
    private val searchDebounceRunnable = Runnable { populateAppsList() }
    private val openDialogs = ArrayList<WeakReference<Dialog>>()

    private fun trackDialog(dialog: Dialog?): Dialog? {
        if (dialog != null) {
            openDialogs.removeAll {
                val cur = it.get()
                cur == null || (cur !== dialog && !cur.isShowing)
            }
            openDialogs.add(WeakReference(dialog))
        }
        return dialog
    }

    private fun dismissOpenDialogs() {
        for (ref in openDialogs) {
            val d = ref.get() ?: continue
            if (d.isShowing) {
                try {
                    d.dismiss()
                } catch (_: Throwable) {
                }
            }
        }
        openDialogs.clear()
    }

    private lateinit var tabPager: TabPagerView
    private val pageHosts = ArrayList<FrameLayout>(5)
    private val pageBuiltSigs = Array(5) { "" }
    private lateinit var tabContainers: List<LinearLayout>
    private var tabBarWrapRef: FrameLayout? = null
    private var tabBarScrimRef: View? = null
    private var tabIndicatorRef: View? = null
    private var tabCellWidthPx: Int = 0

    private var sessionCtaTextRef: TextView? = null
    private var settingsScrollRef: ScrollView? = null
    private var permissionsCardRef: View? = null
    private var pendingPermissionsScroll = false
    private var pendingReceiptOpenDate: String? = null
    private val openWindowTimerRefs = mutableMapOf<String, TextView>()
    private val openWindowDrainRefs = mutableMapOf<String, View>()
    private var appsCountLabelRef: TextView? = null
    private var appsEmptyViewRef: TextView? = null
    private var appsRecyclerRef: RecyclerView? = null
    private var focusEndsRef: TextView? = null
    private var focusLiveClockRef: TextView? = null

    private val liveTick = object : Runnable {
        override fun run() {
            tickerActive = false
            when (currentTab) {
                TODAY_TAB -> {
                    updateLiveTimers()
                    if (hasTodayLiveTimer()) {
                        tickerActive = true
                        handler.postDelayed(this, 1000L)
                    }
                }
                FOCUS_TAB -> {
                    val now = System.currentTimeMillis()
                    val expired = Prefs.getSessionEnd(this@MainActivity) in 1L..now ||
                        Prefs.getBreakEnd(this@MainActivity) in 1L..now
                    if (expired) {
                        if (Prefs.getSessionEnd(this@MainActivity) in 1L..now) SessionEndDispatch.alertIfDue(this@MainActivity)
                        if (Prefs.getBreakEnd(this@MainActivity) in 1L..now) SessionEndDispatch.alertBreakIfDue(this@MainActivity)
                        rebuildPage(FOCUS_TAB)
                        return
                    }
                    val clockRef = focusLiveClockRef
                    if (clockRef != null) {
                        clockRef.text = when {
                            Prefs.isBreakActive(this@MainActivity) -> Ui.formatClock(Prefs.breakLeftMs(this@MainActivity))
                            Prefs.isFlowActive(this@MainActivity) || Prefs.isFlowPaused(this@MainActivity) ->
                                Ui.formatClock(Prefs.flowElapsedMs(this@MainActivity), countUp = true)
                            Prefs.isSessionActive(this@MainActivity) -> Ui.formatClock(Prefs.sessionLeftMs(this@MainActivity))
                            Prefs.isSessionPaused(this@MainActivity) -> Ui.formatClock(Prefs.pausedLeftMs(this@MainActivity))
                            else -> clockRef.text
                        }
                        tickerActive = true
                        handler.postDelayed(this, 1000L)
                    } else {
                        if (!focusModeFlow) {
                            val selMin = Prefs.getTemplates(this@MainActivity)
                                .firstOrNull { !it.isFlow && it.id == selectedCountdownPresetId }?.minutes
                            if (selMin != null) focusEndsRef?.text = focusEndLabel(selMin)
                        }
                        val delay = (60_000L - (now % 60_000L) + 250L).coerceIn(1000L, 60_250L)
                        tickerActive = true
                        handler.postDelayed(this, delay)
                    }
                }
                APPS_TAB -> {
                    updateAppsLiveTimers()
                    if (hasAppsLiveTimer()) {
                        tickerActive = true
                        handler.postDelayed(this, 1000L)
                    }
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
        // مرة واحدة بعد التحديث: تثبيت درجات الطوابع اللي اتركّبت قبل ما الدرجات تتخزن.
        Thread {
            try {
                ArchiveStore.backfillStampedGrades(this)
            } catch (_: Throwable) {
            }
        }.start()
        if (savedInstanceState != null) {
            currentTab = savedInstanceState.getInt(STATE_TAB, currentTab).coerceIn(0, 4)
            selectedDayIdx = savedInstanceState.getInt(STATE_DAY_IDX, selectedDayIdx).coerceIn(0, 6)
            searchQuery = savedInstanceState.getString(STATE_SEARCH, searchQuery) ?: ""
            exportIncludeApiKey = savedInstanceState.getBoolean(STATE_EXPORT_KEY, false)
            focusModeFlow = savedInstanceState.getBoolean(STATE_FOCUS_FLOW, false)
            appsFilter = savedInstanceState.getInt(STATE_APPS_FILTER, appsFilter).coerceIn(0, 2)
            selectedCountdownPresetId = savedInstanceState.getString(STATE_SEL_CD_PRESET)
            selectedFlowPresetId = savedInstanceState.getString(STATE_SEL_FLOW_PRESET)
            accPermissionsOpen = savedInstanceState.getBoolean(STATE_ACC_PERMS, false)
            accSeasonOpen = savedInstanceState.getBoolean(STATE_ACC_SEASON, false)
            accGeminiOpen = savedInstanceState.getBoolean(STATE_ACC_GEMINI, false)
            accBackupOpen = savedInstanceState.getBoolean(STATE_ACC_BACKUP, false)
            grpAppearanceOpen = savedInstanceState.getBoolean(STATE_GRP_APPEARANCE, false)
            grpGatekeeperOpen = savedInstanceState.getBoolean(STATE_GRP_GATEKEEPER, false)
            grpProtectionOpen = savedInstanceState.getBoolean(STATE_GRP_PROTECTION, false)
            grpSessionsOpen = savedInstanceState.getBoolean(STATE_GRP_SESSIONS, false)
            grpSystemOpen = savedInstanceState.getBoolean(STATE_GRP_SYSTEM, false)
            landSettingsGroup = savedInstanceState.getInt(STATE_LAND_SETTINGS_GRP, 0).coerceIn(0, 4)
            editingApiKey = savedInstanceState.getBoolean(STATE_EDITING_API, false)
            reliefOffsetWeeks = savedInstanceState.getInt(STATE_RELIEF_OFFSET, 0).coerceAtLeast(0)
            allAppsWindow30d = savedInstanceState.getBoolean(STATE_ALL_APPS_30D, true)
            pendingReceiptDate = savedInstanceState.getString(STATE_PENDING_RECEIPT_DATE)
            pendingReceiptShowStamps = savedInstanceState.getBoolean(STATE_PENDING_RECEIPT_STAMPS, true)
            pendingWeeklyAnchor = savedInstanceState.getString(STATE_PENDING_WEEKLY_ANCHOR)
            pendingHadithId = savedInstanceState.getInt(STATE_PENDING_HADITH_ID, 0)
            pendingReceiptDarkTicket = savedInstanceState.getBoolean(STATE_PENDING_TICKET_DARK, false)
            pendingWeeklyDarkTicket = pendingReceiptDarkTicket
            pendingHadithDarkTicket = pendingReceiptDarkTicket
            pendingReceiptHideTask = savedInstanceState.getBoolean(STATE_PENDING_TICKET_HIDE_TASK, true)
            pendingWeeklyHideTask = pendingReceiptHideTask
            savedInstanceState.getStringArrayList(STATE_STATS_STACK)?.let { saved ->
                if (saved.isNotEmpty()) {
                    statsStack.clear()
                    for (raw in saved) {
                        when {
                            raw == "l" -> statsStack.add(StatsScreen.Lifetime)
                            raw == "a" -> statsStack.add(StatsScreen.AllApps)
                            raw.startsWith("d|") -> {
                                val rest = raw.removePrefix("d|")
                                val pkg = rest.substringBefore('|')
                                val lbl = rest.substringAfter('|', pkg)
                                if (pkg.isNotBlank()) statsStack.add(StatsScreen.AppDetail(pkg, lbl))
                            }
                            else -> statsStack.add(StatsScreen.Overview)
                        }
                    }
                    if (statsStack.isEmpty()) statsStack.add(StatsScreen.Overview)
                }
            }
        } else {
            selectedCountdownPresetId = Prefs.lastPresetId(this, isFlow = false)
            selectedFlowPresetId = Prefs.lastPresetId(this, isFlow = true)
            val receiptDate = Ui.safeDateKey(intent?.getStringExtra(EXTRA_OPEN_RECEIPT_DATE))
            if (receiptDate != null) {
                currentTab = STATS_TAB
                pendingReceiptOpenDate = receiptDate
            } else if (intent?.getBooleanExtra(EXTRA_OPEN_PERMISSIONS, false) == true) {
                currentTab = SETTINGS_TAB
                grpSystemOpen = true
                landSettingsGroup = 4
                accPermissionsOpen = true
                pendingPermissionsScroll = true
            } else if (intent?.getBooleanExtra(EXTRA_SHOW_FOCUS, false) == true) {
                currentTab = FOCUS_TAB
            }
        }
        Ui.applyDarkWindow(this)
        activeResolvedIsLight = Ui.isLight
        ReceiptAlarm.scheduleNext(this)
        selectedPackages.clear()
        selectedPackages.addAll(Prefs.getBlockedPackages(this))
        refreshInstalledApps()
        skipNextAppRefresh = true
        buildShell(isColdStart = savedInstanceState == null)
        ensurePageBuilt(currentTab)
        tabPager.setCurrentItem(currentTab, smooth = false)
        if (savedInstanceState == null) handleShortcutAction(intent)
        pendingReceiptOpenDate?.let { date ->
            pendingReceiptOpenDate = null
            handler.post { openReceiptPreview(date) }
        }
        AwarenessWidgetProvider.refreshAll(this)
    }

    private fun handleShortcutAction(intent: Intent?): Boolean {
        val action = intent?.action ?: return false
        intent.action = null
        return when (action) {
            ACTION_SHORTCUT_LOCK_ALL -> {
                val now = System.currentTimeMillis()
                val open = Prefs.getBlockedPackages(this).filter { Prefs.getExpiry(this, it) > now }
                for (pkg in open) Prefs.clearExpiry(this, pkg)
                GatekeeperService.instance?.ensureTickerRunning()
                AwarenessWidgetProvider.refreshAll(this)
                Toast.makeText(this, if (open.isEmpty()) "All apps already locked" else "Locked ${open.size} app(s)", Toast.LENGTH_SHORT).show()
                true
            }
            ACTION_SHORTCUT_START_FLOW -> {
                if (Prefs.isAnySessionLive(this) || Prefs.isBreakActive(this) || Prefs.pendingBreakPlan(this) != null) {
                    Ui.openSmooth(this, Intent(this, SessionActivity::class.java))
                    return true
                }
                val lastId = Prefs.lastPresetId(this, isFlow = true)
                val tpl = Prefs.getTemplates(this).firstOrNull { it.isFlow && it.id == lastId }
                if (tpl != null) {
                    FlowScenePrefs.set(this, FlowScenePrefs.fromKey(tpl.sceneStyle))
                    Prefs.setSessionStrict(this, tpl.strictMode)
                    Prefs.setFlowHorizonMin(this, tpl.softHorizonMin)
                    Prefs.setSessionSound(this, if (tpl.soundKey == SessionSound.CUSTOM && Prefs.soundCustomUri(this).isBlank()) SessionSound.OFF else tpl.soundKey)
                }
                startActivity(Intent(this, SessionActivity::class.java).apply {
                    putExtra(SessionActivity.EXTRA_START_FLOW, true)
                    putExtra(SessionActivity.EXTRA_START_TASK, Prefs.continueTask(this@MainActivity))
                })
                true
            }
            ACTION_SHORTCUT_START_25 -> {
                if (Prefs.isAnySessionLive(this) || Prefs.isBreakActive(this) || Prefs.pendingBreakPlan(this) != null) {
                    Ui.openSmooth(this, Intent(this, SessionActivity::class.java))
                    return true
                }
                startActivity(Intent(this, SessionActivity::class.java).apply {
                    putExtra(SessionActivity.EXTRA_START_MINUTES, 25)
                    putExtra(SessionActivity.EXTRA_START_TASK, Prefs.continueTask(this@MainActivity))
                })
                true
            }
            ACTION_SHORTCUT_START_LAST -> {
                if (Prefs.isAnySessionLive(this) || Prefs.isBreakActive(this) || Prefs.pendingBreakPlan(this) != null) {
                    Ui.openSmooth(this, Intent(this, SessionActivity::class.java))
                    return true
                }
                val lastId = Prefs.lastPresetId(this, isFlow = false)
                val tpl = Prefs.getTemplates(this).firstOrNull { !it.isFlow && it.id == lastId }
                if (tpl != null) {
                    SessionScenePrefs.set(this, SessionScenePrefs.fromKey(tpl.sceneStyle))
                    Prefs.setSessionStrict(this, tpl.strictMode)
                    Prefs.setSessionSound(this, if (tpl.soundKey == SessionSound.CUSTOM && Prefs.soundCustomUri(this).isBlank()) SessionSound.OFF else tpl.soundKey)
                    startActivity(Intent(this, SessionActivity::class.java).apply {
                        putExtra(SessionActivity.EXTRA_START_MINUTES, tpl.minutes)
                        putExtra(SessionActivity.EXTRA_START_TASK, Prefs.continueTask(this@MainActivity))
                    })
                } else {
                    selectTab(FOCUS_TAB, smooth = true)
                }
                true
            }
            else -> false
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putInt(STATE_TAB, currentTab)
        outState.putInt(STATE_DAY_IDX, selectedDayIdx)
        outState.putString(STATE_SEARCH, searchQuery)
        outState.putBoolean(STATE_EXPORT_KEY, exportIncludeApiKey)
        outState.putBoolean(STATE_FOCUS_FLOW, focusModeFlow)
        outState.putInt(STATE_APPS_FILTER, appsFilter)
        outState.putString(STATE_SEL_CD_PRESET, selectedCountdownPresetId)
        outState.putString(STATE_SEL_FLOW_PRESET, selectedFlowPresetId)
        outState.putBoolean(STATE_ACC_PERMS, accPermissionsOpen)
        outState.putBoolean(STATE_ACC_SEASON, accSeasonOpen)
        outState.putBoolean(STATE_ACC_GEMINI, accGeminiOpen)
        outState.putBoolean(STATE_ACC_BACKUP, accBackupOpen)
        outState.putBoolean(STATE_GRP_APPEARANCE, grpAppearanceOpen)
        outState.putBoolean(STATE_GRP_GATEKEEPER, grpGatekeeperOpen)
        outState.putBoolean(STATE_GRP_PROTECTION, grpProtectionOpen)
        outState.putBoolean(STATE_GRP_SESSIONS, grpSessionsOpen)
        outState.putBoolean(STATE_GRP_SYSTEM, grpSystemOpen)
        outState.putInt(STATE_LAND_SETTINGS_GRP, landSettingsGroup)
        outState.putBoolean(STATE_EDITING_API, editingApiKey)
        outState.putInt(STATE_RELIEF_OFFSET, reliefOffsetWeeks)
        outState.putBoolean(STATE_ALL_APPS_30D, allAppsWindow30d)
        outState.putString(STATE_PENDING_RECEIPT_DATE, pendingReceiptDate)
        outState.putBoolean(STATE_PENDING_RECEIPT_STAMPS, pendingReceiptShowStamps)
        outState.putString(STATE_PENDING_WEEKLY_ANCHOR, pendingWeeklyAnchor)
        outState.putInt(STATE_PENDING_HADITH_ID, pendingHadithId)
        outState.putBoolean(STATE_PENDING_TICKET_DARK, pendingReceiptDarkTicket || pendingWeeklyDarkTicket || pendingHadithDarkTicket)
        outState.putBoolean(STATE_PENDING_TICKET_HIDE_TASK, pendingReceiptHideTask && pendingWeeklyHideTask)
        outState.putStringArrayList(STATE_STATS_STACK, ArrayList(statsStack.map { s ->
            when (s) {
                is StatsScreen.Overview -> "o"
                is StatsScreen.Lifetime -> "l"
                is StatsScreen.AllApps -> "a"
                is StatsScreen.AppDetail -> "d|${s.pkg}|${s.appLabel}"
            }
        }))
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        if (currentTab == STATS_TAB && statsStack.size > 1) {
            popStatsScreen()
            return
        }
        @Suppress("DEPRECATION")
        super.onBackPressed()
    }

    override fun onResume() {
        super.onResume()
        if (Ui.resolveIsLight(this) != activeResolvedIsLight) {
            recreate()
            return
        }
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
        Prefs.consumeTomorrowPriorityIfDue(this)
        selectedPackages.clear()
        selectedPackages.addAll(Prefs.getBlockedPackages(this))
        if (skipNextAppRefresh) {
            skipNextAppRefresh = false
        } else {
            refreshInstalledApps()
        }
        if (::tabPager.isInitialized) {
            if (pendingPermissionsScroll ||
                pageHosts[currentTab].childCount == 0 ||
                pageBuiltSigs[currentTab] != computeTabSig(currentTab)
            ) {
                rebuildPage(currentTab)
            } else if (currentTab == TODAY_TAB) {
                updateLiveTimers()
            } else if (currentTab == APPS_TAB) {
                populateAppsList()
            }
        }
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
        if (handleShortcutAction(intent)) return
        val receiptDate = Ui.safeDateKey(intent.getStringExtra(EXTRA_OPEN_RECEIPT_DATE))
        if (receiptDate != null) {
            resetStatsStack()
            selectTab(STATS_TAB, smooth = true)
            openReceiptPreview(receiptDate)
            return
        }
        if (intent.getBooleanExtra(EXTRA_SHOW_FOCUS, false)) {
            selectTab(FOCUS_TAB, smooth = true)
            return
        }
        if (intent.getBooleanExtra(EXTRA_OPEN_PERMISSIONS, false)) {
            grpSystemOpen = true
            landSettingsGroup = 4
            accPermissionsOpen = true
            pendingPermissionsScroll = true
            selectTab(SETTINGS_TAB, smooth = false)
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
            REQ_SAVE_WEEKLY_RECEIPT -> handleWeeklyReceiptSave(uri)
            REQ_SAVE_HADITH -> handleHadithSave(uri)
            REQ_EXPORT_CSV -> handleExportText(uri, isMarkdown = false)
            REQ_EXPORT_MD -> handleExportText(uri, isMarkdown = true)
        }
    }

    private fun handleExportText(uri: Uri, isMarkdown: Boolean) {
        val appCtx = applicationContext
        Thread {
            val res = if (isMarkdown) BackupManager.exportSessionsMarkdownToUri(appCtx, uri)
            else BackupManager.exportSessionsCsvToUri(appCtx, uri)
            runOnUiThread {
                if (isFinishing || isDestroyed) return@runOnUiThread
                res.onSuccess {
                    Toast.makeText(this, if (isMarkdown) "Markdown log exported" else "CSV log exported", Toast.LENGTH_SHORT).show()
                }.onFailure { err ->
                    Toast.makeText(this, err.message ?: "Export failed", Toast.LENGTH_SHORT).show()
                }
            }
        }.start()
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
        refreshTab(SETTINGS_TAB)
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
                    Prefs.markBackupExportedNow(this)
                    Toast.makeText(this, "Backup exported successfully", Toast.LENGTH_SHORT).show()
                    if (currentTab == SETTINGS_TAB) refreshTab(SETTINGS_TAB)
                }.onFailure { err ->
                    trackDialog(
                        AlertDialog.Builder(this)
                            .setTitle("Export failed")
                            .setMessage(err.message ?: "Unknown error.")
                            .setPositiveButton("OK", null)
                            .show()
                    )
                }
            }
        }.start()
    }

    private fun openReceiptPreview(date: String) {
        val safeTarget = if (Ui.isValidDateKey(date)) date else SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
        var priorityDirty = false
        trackDialog(
            DailyReceipt.showPreviewDialog(
                this,
                safeTarget,
                onRequestSaveWeekly = { weeklyModel, darkTicket, hideTask ->
                    pendingWeeklyModel = weeklyModel
                    pendingWeeklyAnchor = weeklyModel.endDate
                    pendingWeeklyDarkTicket = darkTicket
                    pendingReceiptDarkTicket = darkTicket
                    pendingWeeklyHideTask = hideTask
                    pendingReceiptHideTask = hideTask
                    val safeEnd = Ui.safeFileToken(weeklyModel.endDate, "digest")
                    val intent = Intent(Intent.ACTION_CREATE_DOCUMENT).apply {
                        addCategory(Intent.CATEGORY_OPENABLE)
                        type = "image/png"
                        putExtra(Intent.EXTRA_TITLE, "awareness-weekly-$safeEnd.png")
                    }
                    try {
                        startActivityForResult(intent, REQ_SAVE_WEEKLY_RECEIPT)
                    } catch (_: Throwable) {
                        Toast.makeText(this, "No file picker available", Toast.LENGTH_SHORT).show()
                    }
                },
                onPriorityChanged = {
                    priorityDirty = true
                    invalidatePage(TODAY_TAB)
                    invalidatePage(FOCUS_TAB)
                },
                onDismissed = {
                    if (priorityDirty && currentTab == TODAY_TAB && !isFinishing && !isDestroyed) {
                        rebuildPage(TODAY_TAB)
                    }
                }
            ) { model, showStamps, darkTicket, hideTask ->
                pendingReceiptModel = model
                pendingReceiptDate = model.date
                pendingReceiptShowStamps = showStamps
                pendingReceiptDarkTicket = darkTicket
                pendingReceiptHideTask = hideTask
                pendingWeeklyHideTask = hideTask
                val safeDate = Ui.safeFileToken(model.date, "receipt")
                val intent = Intent(Intent.ACTION_CREATE_DOCUMENT).apply {
                    addCategory(Intent.CATEGORY_OPENABLE)
                    type = "image/png"
                    putExtra(Intent.EXTRA_TITLE, "awareness-receipt-$safeDate.png")
                }
                try {
                    startActivityForResult(intent, REQ_SAVE_RECEIPT)
                } catch (_: Throwable) {
                    Toast.makeText(this, "No file picker available", Toast.LENGTH_SHORT).show()
                }
            }
        )
    }

    private fun openHadithCard(entry: Hadith.HadithEntry) {
        trackDialog(
            HadithTicket.showReadingDialog(this, entry) { item, darkTicket ->
                pendingHadithEntry = item
                pendingHadithId = item.id
                pendingHadithDarkTicket = darkTicket
                pendingReceiptDarkTicket = darkTicket
                val intent = Intent(Intent.ACTION_CREATE_DOCUMENT).apply {
                    addCategory(Intent.CATEGORY_OPENABLE)
                    type = "image/png"
                    putExtra(Intent.EXTRA_TITLE, "awareness-hadith-${item.id}.png")
                }
                try {
                    startActivityForResult(intent, REQ_SAVE_HADITH)
                } catch (_: Throwable) {
                    Toast.makeText(this, "No file picker available", Toast.LENGTH_SHORT).show()
                }
            }
        )
    }

    private fun handleHadithSave(uri: Uri) {
        val entrySnap = pendingHadithEntry
        val savedId = pendingHadithId
        val darkTicket = pendingHadithDarkTicket
        val appCtx = applicationContext
        Thread {
            val entry = entrySnap ?: if (savedId > 0) Hadith.entries(appCtx).firstOrNull { it.id == savedId } else null
            val res = if (entry != null) {
                HadithTicket.savePngToUri(appCtx, uri, entry, darkTicket)
            } else {
                Result.failure(IllegalStateException("Hadith data unavailable."))
            }
            runOnUiThread {
                if (isFinishing || isDestroyed) return@runOnUiThread
                res.onSuccess {
                    Toast.makeText(this, "Hadith card saved", Toast.LENGTH_SHORT).show()
                }.onFailure { err ->
                    trackDialog(
                        AlertDialog.Builder(this)
                            .setTitle("Save failed")
                            .setMessage(err.message ?: "Could not save hadith card.")
                            .setPositiveButton("OK", null)
                            .show()
                    )
                }
            }
        }.start()
    }

    private fun handleReceiptSave(uri: Uri) {
        val modelSnap = pendingReceiptModel
        val savedDate = pendingReceiptDate
        val shSt = pendingReceiptShowStamps
        val dkTicket = pendingReceiptDarkTicket
        val hideTask = pendingReceiptHideTask
        val appCtx = applicationContext
        Thread {
            val model = modelSnap ?: savedDate?.let { try { DailyReceipt.buildModel(appCtx, it) } catch (_: Throwable) { null } }
            val res = if (model != null) {
                DailyReceipt.savePngToUri(appCtx, uri, model, shSt, dkTicket, hideTask)
            } else {
                Result.failure(IllegalStateException("Receipt data unavailable."))
            }
            runOnUiThread {
                if (isFinishing || isDestroyed) return@runOnUiThread
                res.onSuccess {
                    Toast.makeText(this, "Receipt saved", Toast.LENGTH_SHORT).show()
                }.onFailure { err ->
                    trackDialog(
                        AlertDialog.Builder(this)
                            .setTitle("Save failed")
                            .setMessage(err.message ?: "Could not save receipt.")
                            .setPositiveButton("OK", null)
                            .show()
                    )
                }
            }
        }.start()
    }

    private fun handleWeeklyReceiptSave(uri: Uri) {
        val modelSnap = pendingWeeklyModel
        val savedAnchor = pendingWeeklyAnchor
        val dkTicket = pendingWeeklyDarkTicket
        val hideTask = pendingWeeklyHideTask
        val appCtx = applicationContext
        Thread {
            val model = modelSnap ?: savedAnchor?.let { try { WeeklyDigest.buildModel(appCtx, it) } catch (_: Throwable) { null } }
            val res = if (model != null) {
                WeeklyDigest.savePngToUri(appCtx, uri, model, dkTicket, hideTask)
            } else {
                Result.failure(IllegalStateException("Weekly digest data unavailable."))
            }
            runOnUiThread {
                if (isFinishing || isDestroyed) return@runOnUiThread
                res.onSuccess {
                    Toast.makeText(this, "Weekly digest saved", Toast.LENGTH_SHORT).show()
                }.onFailure { err ->
                    trackDialog(
                        AlertDialog.Builder(this)
                            .setTitle("Save failed")
                            .setMessage(err.message ?: "Could not save weekly digest.")
                            .setPositiveButton("OK", null)
                            .show()
                    )
                }
            }
        }.start()
    }

    private fun handleBackupImport(uri: Uri) {
        val prevTheme = Prefs.themeMode(this)
        val appCtx = applicationContext
        Thread {
            val check = BackupManager.inspectGuardDowngrade(appCtx, uri)
            runOnUiThread {
                if (isFinishing || isDestroyed) return@runOnUiThread
                check.onFailure { err ->
                    trackDialog(
                        AlertDialog.Builder(this)
                            .setTitle("Import failed")
                            .setMessage(err.message ?: "Could not read backup file.")
                            .setPositiveButton("OK", null)
                            .show()
                    )
                }.onSuccess { downgrade ->
                    if (downgrade.hasAny) {
                        val reason = when {
                            downgrade.removedPackages.size == 1 -> Ui.safeAppLabel(this, downgrade.removedPackages.first())
                            downgrade.removedPackages.size > 1 -> "${downgrade.removedPackages.size} blocked apps via backup"
                            downgrade.disablesBreathPause -> "Breathing pause via backup"
                            else -> "guard settings via backup"
                        }
                        UnblockChallenge.request(
                            this,
                            reason,
                            onPassed = { performBackupImport(uri, prevTheme) },
                            eyebrow = "Guard check",
                            title = "Confirm backup import",
                            description = "This backup weakens guard settings ($reason), so it has to be confirmed by hand.",
                            confirmLabel = "Import"
                        )
                    } else {
                        performBackupImport(uri, prevTheme)
                    }
                }
            }
        }.start()
    }

    private fun performBackupImport(uri: Uri, prevTheme: String) {
        val appCtx = applicationContext
        Thread {
            val res = BackupManager.importFromUri(appCtx, uri)
            runOnUiThread {
                if (isFinishing || isDestroyed) return@runOnUiThread
                res.onSuccess { report ->
                    val themeChanged = Prefs.themeMode(this) != prevTheme
                    selectedPackages.clear()
                    selectedPackages.addAll(Prefs.getBlockedPackages(this))
                    ReceiptAlarm.scheduleNext(this)
                    refreshInstalledApps()
                    val msg = buildString {
                        append("Restored ").append(report.blockedAppsCount).append(" blocked apps, ")
                        append(report.daysCount).append(" days, ")
                        append(report.sessionsCount).append(" sessions, and ")
                        append(report.checkInsCount).append(" check-ins.")
                        if (report.apiKeyImported) append("\nGemini API key updated.")
                        if (report.skippedLiveTimers) append("\nActive timer/pass state was kept running untouched.")
                    }
                    val restoredDialog = AlertDialog.Builder(this)
                        .setTitle("Backup restored")
                        .setMessage(msg)
                        .setPositiveButton("OK", null)
                        .create()
                    if (themeChanged) {
                        restoredDialog.setOnDismissListener {
                            if (!isFinishing && !isDestroyed) recreate()
                        }
                    }
                    restoredDialog.show()
                    trackDialog(restoredDialog)
                    AwarenessWidgets.refreshAll(this)
                    invalidateAllPages()
                    refreshTab()
                }.onFailure { err ->
                    trackDialog(
                        AlertDialog.Builder(this)
                            .setTitle("Import failed")
                            .setMessage(err.message ?: "Could not read backup file.")
                            .setPositiveButton("OK", null)
                            .show()
                    )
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

    /** Season Note بيتحفظ بعد ٤٠٠ مللي؛ لو خرجنا أسرع من كده بنحفظه دلوقتي بدل ما يضيع. */
    private fun flushSeasonNote() {
        seasonSaveRunnable?.let { task ->
            handler.removeCallbacks(task)
            seasonSaveRunnable = null
            task.run()
        }
    }

    override fun onPause() {
        flushSeasonNote()
        handler.removeCallbacks(liveTick)
        handler.removeCallbacks(searchDebounceRunnable)
        tickerActive = false
        super.onPause()
    }

    override fun onDestroy() {
        flushSeasonNote()
        dismissOpenDialogs()
        UnblockChallenge.dismissIfFor(this)
        iconLoaderToken++
        statsLoadToken++
        todayGhostToken++
        focusLoadToken++
        handler.removeCallbacks(liveTick)
        handler.removeCallbacks(searchDebounceRunnable)
        appsAdapterRef = null
        appsRecyclerRef = null
        appsEmptyViewRef = null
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
        // جلسة Flow متوقفة لا تحتاج تحديث كل ثانية لتوفير البطارية.
        if (Prefs.isFlowActive(this)) return true
        val now = System.currentTimeMillis()
        return selectedPackages.any { Prefs.getExpiry(this, it) > now }
    }

    private fun hasAppsLiveTimer(): Boolean {
        val now = System.currentTimeMillis()
        return selectedPackages.any { Prefs.getExpiry(this, it) > now }
    }

    private fun updateAppsLiveTimers() {
        val recycler = appsRecyclerRef ?: return
        val now = System.currentTimeMillis()
        var needRefresh = false
        for (i in 0 until recycler.childCount) {
            val child = recycler.getChildAt(i)
            val holder = recycler.getChildViewHolder(child) as? AppsAdapter.Holder ?: continue
            val item = holder.boundItem ?: continue
            if (!item.isOpen) continue
            val left = Prefs.getExpiry(this, item.pkg) - now
            if (left <= 0L) {
                needRefresh = true
            } else {
                holder.subTv.text = "Open \u00B7 ${Ui.formatClock(left)} left"
            }
        }
        if (needRefresh) {
            invalidatePage(TODAY_TAB)
            populateAppsList()
        }
    }

    private fun restartTicker() {
        handler.removeCallbacks(liveTick)
        tickerActive = false
        startTickerIfNeeded()
    }

    private fun startTickerIfNeeded() {
        if (tickerActive) return
        when (currentTab) {
            TODAY_TAB -> if (hasTodayLiveTimer()) {
                tickerActive = true
                handler.postDelayed(liveTick, 1000L)
            }
            FOCUS_TAB -> {
                val delay = if (focusLiveClockRef != null && (Prefs.isSessionActive(this) || Prefs.isBreakActive(this) || Prefs.isFlowActive(this))) {
                    1000L
                } else {
                    val now = System.currentTimeMillis()
                    (60_000L - (now % 60_000L) + 250L).coerceIn(1000L, 60_250L)
                }
                tickerActive = true
                handler.postDelayed(liveTick, delay)
            }
            APPS_TAB -> if (hasAppsLiveTimer()) {
                tickerActive = true
                handler.postDelayed(liveTick, 1000L)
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
        val flowActive = Prefs.isFlowActive(this)
        val flowPaused = Prefs.isFlowPaused(this)
        sessionCtaTextRef?.text = when {
            pendingBreak -> "Session complete \u00B7 Break"
            breakActive -> "Break \u00B7 ${Ui.formatClock(Prefs.breakLeftMs(this))}"
            flowActive -> "Flow Session \u00B7 ${Ui.formatClock(Prefs.flowElapsedMs(this), countUp = true)}"
            flowPaused -> "Flow Paused \u00B7 ${Ui.formatClock(Prefs.flowElapsedMs(this), countUp = true)}"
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
                // النسبة بتتغيّر على الفيو نفسه (invalidate بس)، فمفيش إعادة تخطيط كل ثانية.
                (openWindowDrainRefs[pkg] as? Ui.DrainBarView)?.fraction =
                    (left.toFloat() / (windowMin * 60_000f)).coerceIn(0f, 1f)
            }
        }
        if (needRefresh) {
            renderTodayTab()
        }
    }

    private fun downscaleAppIcon(raw: Drawable): Drawable {
        val targetPx = Ui.dp(this, 36).coerceAtLeast(36)
        if (raw.intrinsicWidth in 1..targetPx && raw.intrinsicHeight in 1..targetPx) {
            return raw
        }
        return try {
            val bmp = Bitmap.createBitmap(targetPx, targetPx, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bmp)
            raw.setBounds(0, 0, targetPx, targetPx)
            raw.draw(canvas)
            BitmapDrawable(resources, bmp)
        } catch (_: Throwable) {
            raw
        }
    }

    private fun cachedAppIcon(pkg: String): Drawable? {
        appIconCache.get(pkg)?.let { return it }
        if (missingIconPkgs.contains(pkg)) return null
        val raw = Ui.safeAppIcon(this, pkg)
        if (raw != null) {
            val scaled = downscaleAppIcon(raw)
            appIconCache.put(pkg, scaled)
            return scaled
        }
        missingIconPkgs.add(pkg)
        return null
    }

    private fun preloadAppIcons(pkgs: List<String>) {
        val toLoad = pkgs.filter { appIconCache.get(it) == null && !missingIconPkgs.contains(it) }
        if (toLoad.isEmpty()) return
        val token = ++iconLoaderToken
        val appCtx = applicationContext
        Thread {
            val loaded = HashMap<String, Drawable>()
            val missing = ArrayList<String>()
            for (pkg in toLoad) {
                if (token != iconLoaderToken) return@Thread
                val raw = Ui.safeAppIcon(appCtx, pkg)
                if (raw != null) {
                    loaded[pkg] = downscaleAppIcon(raw)
                } else {
                    missing.add(pkg)
                }
            }
            runOnUiThread {
                if (isFinishing || isDestroyed || token != iconLoaderToken) return@runOnUiThread
                loaded.forEach { (pkg, drawable) -> appIconCache.put(pkg, drawable) }
                missingIconPkgs.addAll(missing)
                if (loaded.isNotEmpty()) {
                    appsAdapterRef?.notifyIconsLoaded(loaded.keys)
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
        val blockedSnapshot = selectedPackages.toSet()
        // أول تحميل بيتم متزامن عشان الشاشة متفضلش فاضية، وبعد كده بنحدّث في الخلفية
        // والقائمة القديمة بتفضل معروضة لحد ما الجديدة توصل.
        if (allApps.isEmpty()) {
            applyInstalledApps(loadLaunchableApps(blockedSnapshot))
            return
        }
        val token = ++appsRefreshToken
        Thread {
            val apps = loadLaunchableApps(blockedSnapshot)
            runOnUiThread {
                if (token != appsRefreshToken || isFinishing || isDestroyed) return@runOnUiThread
                applyInstalledApps(apps)
            }
        }.start()
    }

    private fun applyInstalledApps(apps: List<Pair<String, String>>) {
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
            appIconCache.snapshot().keys.forEach { key ->
                if (key !in keep) appIconCache.remove(key)
            }
            missingIconPkgs.retainAll(keep)
            preloadAppIcons(apps.map { it.second })
            if (::tabPager.isInitialized && appsAdapterRef != null) {
                populateAppsList()
                pageBuiltSigs[APPS_TAB] = computeTabSig(APPS_TAB)
            }
        }
    }

    private fun loadLaunchableApps(blockedSnapshot: Set<String>): List<Pair<String, String>> {
        val intent = Intent(Intent.ACTION_MAIN).apply {
            addCategory(Intent.CATEGORY_LAUNCHER)
        }
        val list = packageManager.queryIntentActivities(intent, 0)
            .map { it.loadLabel(packageManager).toString() to it.activityInfo.packageName }
            .filter { it.second != packageName }
            .distinctBy { it.second }
        return list.sortedWith(
            compareByDescending<Pair<String, String>> { blockedSnapshot.contains(it.second) }
                .thenBy { it.first.lowercase() }
        )
    }

    private fun buildShell(isColdStart: Boolean) {
        val root = FrameLayout(this).apply {
            layoutDirection = View.LAYOUT_DIRECTION_LTR
            background = AmbientBackgroundDrawable(Ui.circadianGlowColor(), Ui.BG, 0.34f)
        }

        pageHosts.clear()
        for (i in 0 until 5) {
            pageHosts.add(FrameLayout(this))
            pageBuiltSigs[i] = ""
        }

        tabPager = TabPagerView(this).apply {
            setPages(pageHosts)
            onPageWillShow = { idx -> ensurePageBuilt(idx) }
            onPageScrolled = { pos ->
                val indicator = tabIndicatorRef
                if (indicator != null && tabCellWidthPx > 0) {
                    indicator.animate().cancel()
                    indicator.translationX = pos * tabCellWidthPx.toFloat()
                }
            }
            onPageSelected = { idx ->
                val changed = currentTab != idx
                currentTab = idx
                ensurePageBuilt(idx)
                updateTabStyles(animateIndicator = false)
                if (changed) {
                    tabContainers.getOrNull(idx)?.let { item ->
                        (item.getChildAt(0) as? VectorIconView)?.playTabAnimation()
                    }
                    swipeEnabled = (idx != STATS_TAB || statsStack.size <= 1)
                    restartTicker()
                }
            }
        }
        val pagerAlphaWrap = FadeEdgeFrameLayout(this).apply {
            topFadePx = 0f
            bottomFadePx = Ui.dpf(this@MainActivity, 54f)
            bottomClearPx = Ui.dpf(this@MainActivity, 14f)
            addView(
                tabPager,
                FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT)
            )
        }
        root.addView(
            pagerAlphaWrap,
            FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT)
        )
        // Kept null/hidden: real DST_IN alpha mask replaces solid Ui.BG band over radial circadian glow.

        val tabBarWrap = FrameLayout(this).apply {
            setPadding(Ui.dp(this@MainActivity, 12), 0, Ui.dp(this@MainActivity, 12), Ui.dp(this@MainActivity, 14))
        }

        val tabBarFrame = FrameLayout(this).apply {
            background = Ui.roundRect(
                Ui.TAB_BG,
                Ui.dpf(this@MainActivity, 32f),
                Ui.LINE,
                Ui.dp(this@MainActivity, 1).coerceAtLeast(1)
            )
            setPadding(Ui.dp(this@MainActivity, 5), Ui.dp(this@MainActivity, 5), Ui.dp(this@MainActivity, 5), Ui.dp(this@MainActivity, 5))
        }

        val tabIndicator = View(this).apply {
            background = Ui.roundRect(
                Ui.TAB_ACTIVE,
                Ui.dpf(this@MainActivity, 26f),
                if (Ui.isLight) Ui.SAGE_BORDER else Color.parseColor("#26C6D5B0"),
                Ui.dp(this@MainActivity, 1).coerceAtLeast(1)
            )
        }
        tabIndicatorRef = tabIndicator
        tabBarFrame.addView(
            tabIndicator,
            FrameLayout.LayoutParams(0, FrameLayout.LayoutParams.MATCH_PARENT, Gravity.START)
        )

        val tabBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }

        val built = arrayOfNulls<LinearLayout>(5)
        TAB_ORDER.forEach { (tabIdx, label, kind) ->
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
                background = Ui.rippleGhost(this@MainActivity, 26f)
                isClickable = true
                isFocusable = true
                addView(iconView, LinearLayout.LayoutParams(Ui.dp(this@MainActivity, 20), Ui.dp(this@MainActivity, 20)))
                addView(labelTv)
                setOnClickListener {
                    IconAnim.tapBounce(this)
                    iconView.playTabAnimation()
                    if (currentTab != tabIdx || tabPager.currentItem() != tabIdx) {
                        selectTab(tabIdx, smooth = true)
                    } else if (tabIdx == STATS_TAB && statsStack.size > 1) {
                        resetStatsStack()
                        rebuildPage(STATS_TAB)
                    }
                }
            }
            built[tabIdx] = item
            tabBar.addView(item, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f))
        }
        tabContainers = built.map { requireNotNull(it) }
        tabBarFrame.addView(tabBar, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))
        fun syncTabIndicatorWidth() {
            val innerW = tabBarFrame.width - tabBarFrame.paddingLeft - tabBarFrame.paddingRight
            if (innerW > 0) {
                val cellW = innerW / TAB_ORDER.size
                if (cellW != tabCellWidthPx) {
                    tabCellWidthPx = cellW
                    val lp = tabIndicator.layoutParams
                    lp.width = tabCellWidthPx
                    tabIndicator.layoutParams = lp
                }
                tabIndicator.translationX = (currentTab * tabCellWidthPx).toFloat()
            }
        }
        tabBarFrame.addOnLayoutChangeListener { _, left, _, right, _, oldLeft, _, oldRight, _ ->
            if (right - left != oldRight - oldLeft || tabCellWidthPx == 0) {
                tabBarFrame.post { syncTabIndicatorWidth() }
            }
        }
        tabBarFrame.post { syncTabIndicatorWidth() }
        updateTabStyles(animateIndicator = false)

        tabBarWrap.addView(tabBarFrame, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, Ui.dp(this, 64)))
        root.addView(
            tabBarWrap,
            FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM)
        )
        tabBarWrapRef = tabBarWrap

        val outerRoot = FrameLayout(this).apply {
            layoutDirection = View.LAYOUT_DIRECTION_LTR
        }
        outerRoot.addView(
            root,
            FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT)
        )

        val deepLinkLaunch = pendingReceiptOpenDate != null ||
            pendingPermissionsScroll ||
            intent?.getBooleanExtra(EXTRA_SHOW_FOCUS, false) == true ||
            intent?.getBooleanExtra(EXTRA_SKIP_SPLASH, false) == true
        if (isColdStart && !deepLinkLaunch) {
            val overlay = SplashOverlayView(this, Ui.isLight) { v ->
                outerRoot.removeView(v)
            }
            outerRoot.addView(
                overlay,
                FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT)
            )
        }

        setContentView(outerRoot)
        Ui.applyStatusBarInset(root)
    }

    private fun updateTabStyles(animateIndicator: Boolean = true) {
        tabContainers.forEachIndexed { idx, view ->
            val active = idx == currentTab
            val iconView = view.getChildAt(0) as VectorIconView
            val labelTv = view.getChildAt(1) as TextView
            iconView.setState(
                kind = TAB_KINDS[idx] ?: IconKind.TODAY,
                tintColor = if (active) Ui.SAGE else Ui.DIM,
                filled = active,
                strokeDp = if (active) 2.0f else 1.7f
            )
            labelTv.setTextColor(if (active) Ui.TEXT else Ui.DIM)
        }
        val indicator = tabIndicatorRef ?: return
        if (tabCellWidthPx > 0) {
            val targetX = (currentTab * tabCellWidthPx).toFloat()
            indicator.animate().cancel()
            if (animateIndicator) {
                indicator.animate()
                    .translationX(targetX)
                    .setDuration(320L)
                    .setInterpolator(Ui.SMOOTH_INTERPOLATOR)
                    .start()
            } else {
                indicator.translationX = targetX
            }
        }
    }

    private fun resetStatsStack() {
        statsStack.clear()
        statsStack.add(StatsScreen.Overview)
        reliefOffsetWeeks = 0
        if (::tabPager.isInitialized && currentTab == STATS_TAB) {
            tabPager.swipeEnabled = true
        }
    }

    private fun pushStatsScreen(screen: StatsScreen) {
        statsNavDir = 1
        statsStack.add(screen)
        if (::tabPager.isInitialized) tabPager.swipeEnabled = false
        renderStatsCurrent()
    }

    private fun popStatsScreen() {
        statsNavDir = -1
        if (statsStack.size > 1) {
            statsStack.removeAt(statsStack.lastIndex)
        }
        if (::tabPager.isInitialized) tabPager.swipeEnabled = statsStack.size <= 1
        renderStatsCurrent()
    }

    /** Per-tab signature with no stale cache so changes in one tab never rebuild unrelated tabs. */
    private fun computeTabSig(tabIdx: Int): String {
        val now = System.currentTimeMillis()
        val themeKey = "${Prefs.themeMode(this)}|${Ui.resolveIsLight(this)}"
        val today = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date(now))
        return when (tabIdx) {
            TODAY_TAB -> {
                val (permsReady, permsTotal) = permissionsProgress()
                val activeUnlocks = selectedPackages.count { Prefs.getExpiry(this, it) > now }
                val cal = Calendar.getInstance()
                val quarterBucket = cal.get(Calendar.HOUR_OF_DAY) * 4 + cal.get(Calendar.MINUTE) / 15
                listOf(
                    TAB_LAYOUT_REV,
                    today,
                    quarterBucket,
                    themeKey,
                    Prefs.focusMinutesToday(this),
                    Prefs.blocksToday(this),
                    Prefs.passesToday(this),
                    Prefs.passMinutesToday(this),
                    Prefs.dailyGoalMinutes(this),
                    Prefs.streakCount(this),
                    Prefs.isRestShieldReady(this),
                    selectedPackages.sorted().joinToString(","),
                    activeUnlocks,
                    Prefs.isSessionActive(this),
                    Prefs.isSessionPaused(this),
                    Prefs.isFlowActive(this),
                    Prefs.isFlowPaused(this),
                    Prefs.isBreakActive(this),
                    Prefs.pendingBreakPlan(this) != null,
                    permsReady,
                    permsTotal
                ).joinToString("|")
            }
            FOCUS_TAB -> {
                val tplSig = Prefs.getTemplates(this).joinToString(",") {
                    "${it.id}:${it.name}:${it.minutes}:${it.sceneStyle}:${it.soundKey}:${it.isFlow}"
                }
                listOf(
                    TAB_LAYOUT_REV,
                    themeKey,
                    Prefs.isSessionActive(this),
                    Prefs.isSessionPaused(this),
                    Prefs.isFlowActive(this),
                    Prefs.isFlowPaused(this),
                    Prefs.isBreakActive(this),
                    Prefs.pendingBreakPlan(this) != null,
                    Prefs.dailyGoalMinutes(this),
                    Prefs.focusMinutesToday(this),
                    Prefs.sessionSound(this),
                    Prefs.soundCustomName(this),
                    Prefs.continueTask(this),
                    Prefs.tomorrowPriority(this),
                    tplSig,
                    Prefs.lastPresetId(this, false) ?: "",
                    Prefs.lastPresetId(this, true) ?: ""
                ).joinToString("|")
            }
            STATS_TAB -> {
                val statsKey = statsStack.joinToString(",") { s ->
                    when (s) {
                        is StatsScreen.AppDetail -> "d:" + s.pkg
                        is StatsScreen.AllApps -> "a"
                        is StatsScreen.Lifetime -> "l"
                        else -> "o"
                    }
                }
                listOf(
                    TAB_LAYOUT_REV,
                    today,
                    themeKey,
                    Prefs.focusMinutesToday(this),
                    Prefs.blocksToday(this),
                    Prefs.passesToday(this),
                    Prefs.passMinutesToday(this),
                    Prefs.dailyGoalMinutes(this),
                    Prefs.streakCount(this),
                    selectedDayIdx,
                    statsKey,
                    ArchiveStore.signature(this)
                ).joinToString("|")
            }
            APPS_TAB -> listOf(
                TAB_LAYOUT_REV,
                today,
                themeKey,
                selectedPackages.sorted().joinToString(","),
                Prefs.blocksToday(this),
                Prefs.passesToday(this),
                Prefs.passMinutesToday(this),
                appsFilter
            ).joinToString("|")
            else -> {
                val (permsReady, permsTotal) = permissionsProgress()
                listOf(
                    TAB_LAYOUT_REV,
                    themeKey,
                    Prefs.getApiKey(this).length >= 10,
                    Prefs.getName(this),
                    Prefs.dailyGoalMinutes(this),
                    IconThemeSwitcher.current(this).key,
                    permsReady,
                    permsTotal,
                    AppPermissions.dndPolicyState(this).name,
                    Prefs.isKeepFocusDarkEnabled(this),
                    Prefs.lastBackupAtMs(this)
                ).joinToString("|")
            }
        }
    }

    private fun invalidateAllPages() {
        for (i in pageBuiltSigs.indices) pageBuiltSigs[i] = ""
    }

    private fun invalidatePage(tabIdx: Int) {
        if (tabIdx in pageBuiltSigs.indices) pageBuiltSigs[tabIdx] = ""
    }

    private fun setPageView(tabIdx: Int, view: View) {
        val host = pageHosts.getOrNull(tabIdx) ?: return
        host.removeAllViews()
        host.addView(
            view,
            FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT)
        )
        if (tabIdx == STATS_TAB && statsNavDir != 0) {
            val dir = statsNavDir
            statsNavDir = 0
            view.alpha = 0f
            view.translationX = dir * Ui.dpf(this, 20f)
            view.animate()
                .alpha(1f)
                .translationX(0f)
                .setDuration(240L)
                .setInterpolator(Ui.SMOOTH_INTERPOLATOR)
                .start()
        }
    }

    private fun ensurePageBuilt(tabIdx: Int) {
        if (tabIdx !in 0..4 || tabIdx >= pageHosts.size) return
        if (pageHosts[tabIdx].childCount == 0 || pageBuiltSigs[tabIdx] != computeTabSig(tabIdx)) {
            rebuildPage(tabIdx)
        }
    }

    private fun rebuildPage(tabIdx: Int) {
        if (tabIdx !in 0..4 || tabIdx >= pageHosts.size) return
        when (tabIdx) {
            TODAY_TAB -> {
                openWindowTimerRefs.clear()
                openWindowDrainRefs.clear()
                sessionCtaTextRef = null
                renderTodayTab()
            }
            STATS_TAB -> {
                statsLoadToken++
                renderStatsCurrent()
            }
            APPS_TAB -> {
                handler.removeCallbacks(searchDebounceRunnable)
                appsAdapterRef = null
                appsRecyclerRef = null
                appsEmptyViewRef = null
                appsCountLabelRef = null
                renderAppsTab()
            }
            FOCUS_TAB -> {
                focusLoadToken++
                focusEndsRef = null
                focusLiveClockRef = null
                renderFocusTab()
            }
            SETTINGS_TAB -> {
                settingsScrollRef = null
                permissionsCardRef = null
                renderSettingsTab()
            }
        }
        pageBuiltSigs[tabIdx] = computeTabSig(tabIdx)
    }

    /** يعيد بناء تاب واحد لو محتاجه، من غير ما يلمس باقي الصفحات المحفوظة. */
    private fun refreshTab(tabIdx: Int = currentTab) {
        if (tabIdx !in 0..4 || tabIdx >= pageHosts.size) return
        invalidatePage(tabIdx)
        if (tabIdx == currentTab) rebuildPage(tabIdx)
    }

    private fun selectTab(
        idx: Int,
        smooth: Boolean = true,
        animateIndicator: Boolean = false,
        preserveStatsStack: Boolean = false
    ) {
        if (idx !in 0..4) return
        if (idx == STATS_TAB && currentTab != STATS_TAB && !preserveStatsStack) resetStatsStack()
        currentTab = idx
        ensurePageBuilt(idx)
        tabPager.swipeEnabled = (idx != STATS_TAB || statsStack.size <= 1)
        tabPager.setCurrentItem(idx, smooth = smooth)
        updateTabStyles(animateIndicator = animateIndicator)
        restartTicker()
    }

    private fun newTabScroll(): Pair<ScrollView, LinearLayout> {
        val scroll = ScrollView(this).apply {
            isVerticalScrollBarEnabled = false
        }
        val padH = Ui.dimenPx(this@MainActivity, R.dimen.screen_pad_h)
        val body = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = View.LAYOUT_DIRECTION_LTR
            setPadding(
                padH,
                Ui.dp(this@MainActivity, 14),
                padH,
                Ui.dp(this@MainActivity, 108)
            )
        }
        scroll.addView(body)
        Ui.applyImeBottomPadding(scroll) { imeVisible ->
            val vis = if (imeVisible) View.GONE else View.VISIBLE
            tabBarWrapRef?.visibility = vis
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
        val act = this
        val outer = LinearLayout(act).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = View.LAYOUT_DIRECTION_LTR
        }

        val week = Prefs.last7Days(act)
        val todayStats = week.lastOrNull()
        val focusMin = Prefs.focusMinutesToday(act)
        val goalMin = Prefs.dailyGoalMinutes(act).let { if (it <= 0) 120 else it }
        val pct = ((focusMin.toFloat() / goalMin.toFloat()) * 100f).roundToInt()
        val ratio = (focusMin.toFloat() / goalMin.toFloat()).coerceIn(0f, 1f)
        val todayFocusFromWeek = todayStats?.focusMinutes ?: focusMin
        val todayPassMinutes = todayStats?.passMinutes ?: 0

        // الجزء العلوي الثابت: الهيدر + الدائرة + سطر الإحصاء + زرار Start Focus Session.
        val cfg = resources.configuration
        val isLandToday = cfg.orientation == android.content.res.Configuration.ORIENTATION_LANDSCAPE
        val compactHeight = !isLandToday && cfg.screenHeightDp < 600
        val padH = Ui.dimenPx(act, R.dimen.screen_pad_h)

        val pinnedTop = LinearLayout(act).apply {
            orientation = LinearLayout.VERTICAL
            when {
                isLandToday -> setPadding(0, Ui.dp(act, 4), 0, Ui.dp(act, 84))
                compactHeight -> setPadding(0, Ui.dp(act, 4), 0, Ui.dp(act, 14))
                else -> setPadding(padH, Ui.dp(act, 12), padH, Ui.dp(act, 10))
            }
        }

        val header = LinearLayout(act).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, 0, 0, Ui.dp(act, 4))
        }
        val name = Prefs.getName(act).ifBlank { "friend" }
        header.addView(LinearLayout(act).apply {
            orientation = LinearLayout.VERTICAL
            addView(Ui.noBreak(TextView(act).apply {
                text = Ui.formatEnglishDate()
                typeface = Ui.SANS_MEDIUM
                textSize = 11.5f
                setTextColor(Ui.MUTED)
            }))
            addView(Ui.singleLineEllipsize(TextView(act).apply {
                text = Ui.timeGreeting(name)
                typeface = Ui.SERIF
                textSize = if (isLandToday) 20f else 25f
                setTextColor(Ui.TEXT)
                setPadding(0, Ui.dp(act, 1), 0, 0)
            }))
        }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))

        header.addView(FrameLayout(act).apply {
            background = Ui.roundRect(Ui.SURFACE, Ui.dpf(act, 13f), Ui.LINE, Ui.dpf(act, 0.75f).roundToInt().coerceAtLeast(1))
            addView(
                MeridianMarkView(act, MeridianState.IDLE, ratio),
                FrameLayout.LayoutParams(Ui.dp(act, 34), Ui.dp(act, 34), Gravity.CENTER)
            )
        }, LinearLayout.LayoutParams(Ui.dp(act, 44), Ui.dp(act, 44)))
        pinnedTop.addView(header)
        if (isLandToday) pinnedTop.addView(View(act), LinearLayout.LayoutParams(1, 0, 1f))

        val ringSize = when {
            isLandToday -> (Ui.usableHeightPx(act) - Ui.dp(act, 232)).coerceIn(Ui.dp(act, 72), Ui.dp(act, 128))
            compactHeight -> Ui.dp(act, 136)
            else -> Ui.dp(act, 180)
        }
        val ringFrame = FrameLayout(act).apply {
            layoutParams = LinearLayout.LayoutParams(ringSize, ringSize).apply {
                gravity = Gravity.CENTER_HORIZONTAL
                topMargin = Ui.dp(act, if (isLandToday) 2 else 4)
                bottomMargin = Ui.dp(act, if (isLandToday) 4 else 8)
            }
        }
        val ring = RingMeterView(act)
        ring.setProgress(ratio, animate = true)
        ringFrame.addView(ring, FrameLayout.LayoutParams(ringSize, ringSize))
        val isZeroFocus = focusMin == 0

        val pctRow = LinearLayout(act).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
            val pctSp = when {
                isLandToday && ringSize < Ui.dp(act, 92) -> 22f
                isLandToday -> 28f
                compactHeight -> 34f
                else -> 44f
            }
            val pctNumberTv = Ui.noBreak(TextView(act).apply {
                text = pct.toString()
                typeface = Ui.SERIF
                textSize = pctSp
                setTextColor(if (isZeroFocus) Ui.MUTED else Ui.TEXT)
                alpha = if (isZeroFocus) 0.62f else 1f
                includeFontPadding = false
            })
            addView(pctNumberTv)
            if (pct > 0) Ui.animateIntText(pctNumberTv, pct) { "$it" }
            addView(Ui.noBreak(TextView(act).apply {
                text = "%"
                typeface = Ui.SERIF
                textSize = if (isLandToday) 13f else if (compactHeight) 16f else 20f
                setTextColor(if (isZeroFocus) Ui.DIM else Ui.SAGE)
                alpha = if (isZeroFocus) 0.62f else 1f
                setPadding(Ui.dp(act, 2), Ui.dp(act, if (isLandToday) 3 else 5), 0, 0)
            }))
        }

        val centerBox = LinearLayout(act).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            addView(pctRow)
            addView(Ui.fitSingleLine(TextView(act).apply {
                text = when {
                    pct >= 100 -> "Goal reached"
                    isZeroFocus -> "${Ui.formatDuration(goalMin)} goal"
                    else -> "${Ui.formatDuration(focusMin)} of ${Ui.formatDuration(goalMin)}"
                }
                typeface = Ui.SANS_MEDIUM
                textSize = 11.5f
                setTextColor(if (pct >= 100) Ui.GREEN else Ui.MUTED)
                gravity = Gravity.CENTER
                setPadding(Ui.dp(act, 4), Ui.dp(act, if (isLandToday) 2 else 5), Ui.dp(act, 4), 0)
            }, 8, 11))
        }
        ringFrame.addView(
            centerBox,
            FrameLayout.LayoutParams(FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.CENTER)
        )
        pinnedTop.addView(ringFrame)

        if (todayFocusFromWeek > 0 || todayPassMinutes > 0) {
            val splitRow = LinearLayout(act).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER
                if (todayFocusFromWeek > 0) {
                    addView(Ui.dotLabel(act, Ui.SAGE, "${Ui.formatDuration(todayFocusFromWeek)} focused", Ui.TEXT, 12f))
                    addView(TextView(act).apply {
                        text = "\u00B7"
                        setTextColor(Ui.DIM)
                        setPadding(Ui.dp(act, 10), 0, Ui.dp(act, 10), 0)
                    })
                }
                addView(Ui.dotLabel(act, Ui.ALLOW, "${Ui.formatDuration(todayPassMinutes)} allowed", Ui.TEXT, 12f))
            }
            pinnedTop.addView(splitRow, cardLp(6))
        }

        val ghostTv = Ui.noBreak(TextView(act).apply {
            typeface = Ui.SANS_MEDIUM
            textSize = 11f
            gravity = Gravity.CENTER
            visibility = View.GONE
        })
        pinnedTop.addView(ghostTv, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
            bottomMargin = Ui.dp(act, 8)
        })
        val gTok = ++todayGhostToken
        val ghostCtx = applicationContext
        Thread {
            val ghost = ArchiveStore.ghostPaceToday(ghostCtx)
            val (ghostTxt, ghostCol) = when {
                ghost.hasSameTimeBaseline && ghost.lastWeekMinutes > 0 && ghost.todayMinutes > 0 -> when {
                    ghost.deltaMinutes > 0 -> "\u25B2 +${Ui.formatDuration(ghost.deltaMinutes)} ahead of last ${ghost.lastWeekLabel} by now" to Ui.SAGE
                    ghost.deltaMinutes == 0 -> "On pace with last ${ghost.lastWeekLabel} by now" to Ui.SAGE
                    else -> "${Ui.formatDuration(-ghost.deltaMinutes)} behind last ${ghost.lastWeekLabel} by now" to Ui.MUTED
                }
                ghost.lastWeekFullDayMinutes > 0 -> "Last ${ghost.lastWeekLabel} \u00B7 ${Ui.formatDuration(ghost.lastWeekFullDayMinutes)} total" to Ui.MUTED
                ghost.todayMinutes > 0 -> "Setting pace vs last ${ghost.lastWeekLabel}" to Ui.MUTED
                else -> "" to Ui.MUTED
            }
            runOnUiThread {
                if (isFinishing || isDestroyed || gTok != todayGhostToken) return@runOnUiThread
                if (ghostTxt.isEmpty()) {
                    ghostTv.visibility = View.GONE
                } else {
                    ghostTv.text = ghostTxt
                    ghostTv.setTextColor(ghostCol)
                    ghostTv.visibility = View.VISIBLE
                }
            }
        }.start()

        val pendingBreak = Prefs.pendingBreakPlan(act) != null
        val sessionActive = Prefs.isSessionActive(act)
        val sessionPaused = Prefs.isSessionPaused(act)
        val breakActive = Prefs.isBreakActive(act)
        val flowActive = Prefs.isFlowActive(act)
        val flowPaused = Prefs.isFlowPaused(act)
        val ctaLabel = when {
            pendingBreak -> "Session complete \u00B7 Break"
            breakActive -> "Break \u00B7 ${Ui.formatClock(Prefs.breakLeftMs(act))}"
            flowActive -> "Flow Session \u00B7 ${Ui.formatClock(Prefs.flowElapsedMs(act), countUp = true)}"
            flowPaused -> "Flow Paused \u00B7 ${Ui.formatClock(Prefs.flowElapsedMs(act), countUp = true)}"
            sessionActive -> "Resume Session \u00B7 ${Ui.formatClock(Prefs.sessionLeftMs(act))}"
            sessionPaused -> "Session Paused \u00B7 ${Ui.formatClock(Prefs.pausedLeftMs(act))}"
            else -> "Start Focus Session"
        }
        val sessionBtn = if (pendingBreak || breakActive || sessionActive || sessionPaused || flowActive || flowPaused) {
            Ui.sageButton(act, ctaLabel, IconKind.STOPWATCH) {
                startActivity(Intent(act, SessionActivity::class.java))
            }
        } else {
            Ui.creamButton(act, ctaLabel, IconKind.STOPWATCH) {
                selectTab(FOCUS_TAB, smooth = true)
            }
        }
        sessionCtaTextRef = sessionBtn.getChildAt(1) as? TextView
        if (isLandToday) pinnedTop.addView(View(act), LinearLayout.LayoutParams(1, 0, 1f))
        pinnedTop.addView(sessionBtn, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, Ui.dp(act, if (isLandToday) 44 else 52)))

        if (!isLandToday && !compactHeight) {
            outer.addView(pinnedTop, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))
        }

        // المنطقة القابلة للسكرول تحت الجزء الثابت مع تدرج تلاشٍ ناعم عند الحافة العلوية.
        val scrollFrame = FrameLayout(act)
        val scroll = ScrollView(act).apply {
            isVerticalScrollBarEnabled = false
        }
        val body = LinearLayout(act).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = View.LAYOUT_DIRECTION_LTR
            setPadding(padH, Ui.dp(act, 14), padH, Ui.dp(act, 108))
        }
        if (compactHeight) {
            body.addView(pinnedTop, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))
        }

        if (pct >= 100) {
            val celebrate = LinearLayout(act).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER
                background = Ui.roundRect(
                    if (Ui.isLight) Ui.SAGE_SOFT else Ui.SURFACE_2,
                    Ui.dpf(act, 99f),
                    if (Ui.isLight) Ui.SAGE_BORDER else Ui.LINE,
                    Ui.dp(act, 1).coerceAtLeast(1)
                )
                setPadding(Ui.dp(act, 16), Ui.dp(act, 9), Ui.dp(act, 16), Ui.dp(act, 9))
                addView(Ui.dotLabel(act, Ui.GREEN, "Day protected \u00B7 Full goal complete", Ui.TEXT, 12.5f))
            }
            body.addView(celebrate, cardLp(14))
            if (!Prefs.hasCelebratedGoalToday(act)) {
                Prefs.markGoalCelebratedToday(act)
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
            val warnCard = LinearLayout(act).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                background = Ui.cardBg(act, Ui.WARN_BG, 18, Ui.WARN_BORDER)
                setPadding(Ui.dp(act, 14), Ui.dp(act, 12), Ui.dp(act, 14), Ui.dp(act, 12))
                isClickable = true
                setOnClickListener {
                    IconAnim.tapBounce(this)
                    grpSystemOpen = true
                    landSettingsGroup = 4
                    accPermissionsOpen = true
                    selectTab(SETTINGS_TAB, smooth = false)
                    scrollToPermissions()
                }
                addView(
                    Ui.iconChip(
                        act,
                        IconKind.SHIELD,
                        sizeDp = 30,
                        iconDp = 15,
                        tint = Ui.AMBER,
                        bg = if (Ui.isLight) Color.parseColor("#F3E6C9") else Color.parseColor("#2A2215"),
                        border = if (Ui.isLight) Color.parseColor("#E0C48A") else Color.parseColor("#4A3B22"),
                        radiusDp = 9
                    ),
                    LinearLayout.LayoutParams(Ui.dp(act, 30), Ui.dp(act, 30)).apply {
                        marginEnd = Ui.dp(act, 10)
                    }
                )
                addView(TextView(act).apply {
                    text = when {
                        !Ui.isAccessibilityEnabled(act) -> "Blocked apps aren\u2019t detected yet \u2014 enable Accessibility"
                        !Ui.canDrawOverlays(act) -> "Check In may not appear \u2014 allow Display over apps"
                        !Ui.isBatteryUnrestricted(act) -> "Timers may pause asleep \u2014 allow Unrestricted battery"
                        else -> "Permissions $permsReady/$permsTotal \u2014 finish setup"
                    }
                    typeface = Ui.SANS_MEDIUM
                    textSize = 13f
                    setTextColor(Ui.AMBER)
                }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
                addView(
                    VectorIconView(act, IconKind.CHEVRON_RIGHT, Ui.AMBER, strokeDp = 2.0f),
                    LinearLayout.LayoutParams(Ui.dp(act, 16), Ui.dp(act, 16))
                )
            }
            body.addView(warnCard, cardLp(14))
        }

        val now = System.currentTimeMillis()
        val activeUnlocks = selectedPackages
            .map { it to (Prefs.getExpiry(act, it) - now) }
            .filter { it.second > 0L }
            .sortedBy { it.second }

        if (activeUnlocks.isNotEmpty()) {
            val unlockCard = LinearLayout(act).apply {
                orientation = LinearLayout.VERTICAL
                background = Ui.cardBg(act, Ui.SURFACE, 22)
                setPadding(Ui.dp(act, 18), Ui.dp(act, 14), Ui.dp(act, 18), Ui.dp(act, 14))
                addView(LinearLayout(act).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    setPadding(0, 0, 0, Ui.dp(act, 10))
                    addView(Ui.capsLabel(act, "Open Windows", Ui.SAGE), LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
                    if (activeUnlocks.size >= 2) {
                        addView(Ui.noBreak(TextView(act).apply {
                            text = "Lock all"
                            typeface = Ui.SANS_MEDIUM
                            textSize = 11f
                            setTextColor(Ui.SAGE)
                            isClickable = true
                            setPadding(Ui.dp(act, 8), Ui.dp(act, 2), Ui.dp(act, 8), Ui.dp(act, 2))
                            setOnClickListener {
                                activeUnlocks.forEach { (p, _) -> Prefs.clearExpiry(act, p) }
                                AwarenessWidgetProvider.refreshAll(act)
                                renderTodayTab(); restartTicker()
                            }
                        }), LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { marginEnd = Ui.dp(act, 8) })
                    }
                    addView(Ui.noBreak(TextView(act).apply {
                        text = "Auto-locks when timer ends"
                        typeface = Ui.SANS
                        textSize = 11f
                        setTextColor(Ui.DIM)
                    }))
                })
            }

            activeUnlocks.forEachIndexed { idx, (pkg, leftMs) ->
                if (idx > 0) unlockCard.addView(Ui.divider(act, 10))
                val row = LinearLayout(act).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                }
                row.addView(ImageView(act).apply {
                    setImageDrawable(cachedAppIcon(pkg))
                    scaleType = ImageView.ScaleType.FIT_CENTER
                }, LinearLayout.LayoutParams(Ui.dp(act, 34), Ui.dp(act, 34)))

                row.addView(LinearLayout(act).apply {
                    orientation = LinearLayout.VERTICAL
                    setPadding(Ui.dp(act, 11), 0, Ui.dp(act, 8), 0)
                    addView(TextView(act).apply {
                        text = Ui.safeAppLabel(act, pkg)
                        typeface = Ui.SANS_MEDIUM
                        textSize = 14f
                        setTextColor(Ui.TEXT)
                        Ui.singleLineEllipsize(this)
                    })
                    addView(Ui.noBreak(TextView(act).apply {
                        text = "Temporary pass"
                        typeface = Ui.SANS
                        textSize = 11f
                        setTextColor(Ui.DIM)
                    }))
                }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))

                val timerTv = Ui.noBreak(TextView(act).apply {
                    text = Ui.formatClock(leftMs)
                    typeface = Ui.SERIF
                    textSize = 18f
                    fontFeatureSettings = "tnum"
                    setTextColor(Ui.SAGE)
                    setPadding(0, 0, Ui.dp(act, 10), 0)
                })
                openWindowTimerRefs[pkg] = timerTv
                row.addView(timerTv)

                row.addView(Ui.pillAction(act, "Lock", Ui.ERROR_BG, Ui.RED, Ui.ERROR_LINE, IconKind.LOCK) {
                    Prefs.clearExpiry(act, pkg)
                    Toast.makeText(act, "${Ui.safeAppLabel(act, pkg)} locked", Toast.LENGTH_SHORT).show()
                    renderTodayTab()
                    restartTicker()
                })
                unlockCard.addView(row)

                val track = FrameLayout(act).apply {
                    background = Ui.roundRect(if (Ui.isLight) Ui.SURFACE_3 else Color.parseColor("#242A21"), Ui.dpf(act, 2f))
                }
                val drain = Ui.DrainBarView(act).apply {
                    setColors(
                        Ui.GREEN,
                        if (Ui.isLight) Ui.SAGE else Ui.CREAM,
                        Ui.dpf(act, 2f)
                    )
                }
                val windowMin = Prefs.grantedMinutes(act, pkg).let { if (it <= 0) 15 else it }
                val initialFrac = (leftMs.toFloat() / (windowMin * 60_000f)).coerceIn(0.03f, 1f)
                openWindowDrainRefs[pkg] = drain
                drain.fraction = initialFrac
                track.addView(drain, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, Ui.dp(act, 4)))
                unlockCard.addView(track, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, Ui.dp(act, 4)).apply {
                    topMargin = Ui.dp(act, 10)
                })
            }
            body.addView(unlockCard, cardLp(14))
        }

        val safeSel = selectedDayIdx.coerceIn(0, (week.size - 1).coerceAtLeast(0))
        val hasAnyFocus = week.any { it.focusMinutes > 0 }
        val selDay = week.getOrNull(safeSel)

        val weekCard = LinearLayout(act).apply {
            orientation = LinearLayout.VERTICAL
            background = Ui.cardBg(act, Ui.SURFACE, 22)
            setPadding(Ui.dp(act, 18), Ui.dp(act, 16), Ui.dp(act, 18), Ui.dp(act, 14))
            addView(LinearLayout(act).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(0, 0, 0, Ui.dp(act, 12))
                addView(Ui.capsLabel(act, "This Week", Ui.MUTED), LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
                val weekCapTv = Ui.noBreak(TextView(act).apply {
                    text = when {
                        !hasAnyFocus || selDay == null -> "Just getting started"
                        safeSel == week.lastIndex && selDay.focusMinutes == 0 ->
                            "${Ui.formatDuration(week.sumOf { it.focusMinutes })} \u00B7 7d"
                        else -> "${Ui.dayNameLabel(selDay.date)}: ${Ui.formatDuration(selDay.focusMinutes)}"
                    }
                    typeface = Ui.SANS_MEDIUM
                    textSize = 11.5f
                    setTextColor(if (hasAnyFocus) Ui.SAGE else Ui.DIM)
                })
                addView(weekCapTv)
                tag = weekCapTv
            })
            if (week.isNotEmpty()) {
                val capTvRef = (getChildAt(0).tag as? TextView)
                addView(MiniWeekBarsView(act, week, goalMin, safeSel) { idx ->
                    selectedDayIdx = idx
                    val picked = week.getOrNull(idx)
                    if (capTvRef != null && picked != null) {
                        capTvRef.animate().alpha(0.35f).setDuration(80L).withEndAction {
                            capTvRef.text = if (!hasAnyFocus) "Just getting started"
                            else "${Ui.dayNameLabel(picked.date)}: ${Ui.formatDuration(picked.focusMinutes)}"
                            capTvRef.animate().alpha(1f).setDuration(140L).start()
                        }.start()
                    }
                })
            }
        }

        body.addView(weekCard, cardLp(14))

        val streak = Prefs.streakCount(act)
        val blocksToday = Prefs.blocksToday(act)
        val passesToday = Prefs.passesToday(act)
        val streakSecured = focusMin >= Prefs.STREAK_MIN_MINUTES
        val todayKeyForShield = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
        val shieldProtectedToday = streak > 0 && Prefs.restShieldUsedDate(act) == todayKeyForShield
        val shieldLbl = if (Prefs.isRestShieldReady(act)) "Rest shield 1/1" else "Rest shield used"
        val streakTitle = if (streak > 0) "$streak-day streak" else shieldLbl
        val streakSub = when {
            shieldProtectedToday && streakSecured -> "Rest shield protected your run \u00B7 ${Ui.formatDuration(focusMin)} today"
            shieldProtectedToday -> "Rest shield protected your run"
            streakSecured -> "Active today (${Ui.formatDuration(focusMin)}) \u00B7 $shieldLbl"
            streak > 0 && focusMin == 0 -> "${Prefs.STREAK_MIN_MINUTES}m active day \u00B7 $shieldLbl"
            streak > 0 -> "$focusMin/${Prefs.STREAK_MIN_MINUTES}m today \u00B7 $shieldLbl"
            focusMin == 0 -> "${Prefs.STREAK_MIN_MINUTES}m starts a run"
            else -> "$focusMin/${Prefs.STREAK_MIN_MINUTES}m today"
        }
        val streakFooter = LinearLayout(act).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            addView(
                VectorIconView(act, IconKind.FLAME, if (streak > 0) Ui.AMBER else Ui.DIM, strokeDp = 1.9f),
                LinearLayout.LayoutParams(Ui.dp(act, 16), Ui.dp(act, 16)).apply {
                    marginEnd = Ui.dp(act, 7)
                }
            )
            val streakCol = LinearLayout(act).apply {
                orientation = LinearLayout.VERTICAL
            }
            streakCol.addView(Ui.singleLineEllipsize(TextView(act).apply {
                text = streakTitle
                typeface = Ui.SANS_MEDIUM
                textSize = 13f
                setTextColor(Ui.TEXT)
            }))
            streakCol.addView(Ui.singleLineEllipsize(TextView(act).apply {
                text = streakSub
                typeface = Ui.SANS
                textSize = 11f
                setTextColor(when {
                    shieldProtectedToday -> Ui.SAGE
                    streakSecured -> Ui.GREEN
                    else -> Ui.MUTED
                })
            }))
            addView(streakCol, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginEnd = Ui.dp(act, 4)
            })
        }

        val attemptsCard = if (blocksToday > 0 || passesToday > 0) {
            LinearLayout(act).apply {
                orientation = LinearLayout.VERTICAL
                background = Ui.cardBg(act, Ui.SURFACE, 22)
                setPadding(Ui.dp(act, 18), Ui.dp(act, 16), Ui.dp(act, 18), Ui.dp(act, 16))
                addView(LinearLayout(act).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    setPadding(0, 0, 0, Ui.dp(act, 12))
                    addView(Ui.capsLabel(act, "Check-Ins Today", Ui.MUTED), LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
                    addView(Ui.noBreak(TextView(act).apply {
                        text = "${Ui.formatDuration(todayPassMinutes)} allowed"
                        typeface = Ui.SANS_MEDIUM
                        textSize = 11.5f
                        setTextColor(Ui.ALLOW)
                    }))
                })
                addView(LinearLayout(act).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    val heldCountTv = TextView(act).apply {
                        text = (blocksToday - passesToday).coerceAtLeast(0).toString()
                        typeface = Ui.SERIF
                        textSize = 34f
                        setTextColor(Ui.TEXT)
                    }
                    Thread {
                        val todayStr = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
                        val realDenials = try {
                            HistoryStore.checkInsForDate(applicationContext, todayStr).count { it.decision == "NO" }
                        } catch (_: Throwable) {
                            (blocksToday - passesToday).coerceAtLeast(0)
                        }
                        runOnUiThread {
                            if (!isFinishing && !isDestroyed) heldCountTv.text = realDenials.toString()
                        }
                    }.start()
                    addView(LinearLayout(act).apply {
                        orientation = LinearLayout.VERTICAL
                        addView(heldCountTv)
                        addView(Ui.dotLabel(act, Ui.SAGE, "Held back", Ui.MUTED, 12f))
                    }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))

                    addView(View(act).apply {
                        setBackgroundColor(Ui.LINE_STRONG)
                    }, LinearLayout.LayoutParams(Ui.dp(act, 1).coerceAtLeast(1), Ui.dp(act, 44)))

                    addView(LinearLayout(act).apply {
                        orientation = LinearLayout.VERTICAL
                        setPadding(Ui.dp(act, 18), 0, 0, 0)
                        addView(TextView(act).apply {
                            text = passesToday.toString()
                            typeface = Ui.SERIF
                            textSize = 34f
                            setTextColor(Ui.TEXT)
                        })
                        addView(Ui.dotLabel(act, Ui.SAGE, "Passes granted", Ui.MUTED, 12f))
                    }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
                })
                addView(Ui.divider(act, 12))
                addView(streakFooter)
            }
        } else {
            LinearLayout(act).apply {
                orientation = LinearLayout.VERTICAL
                background = Ui.cardBg(act, Ui.SURFACE, 18)
                setPadding(Ui.dp(act, 16), Ui.dp(act, 13), Ui.dp(act, 16), Ui.dp(act, 13))
                addView(streakFooter)
            }
        }
        body.addView(attemptsCard, cardLp(12))

        val isEveningClose = Calendar.getInstance().get(Calendar.HOUR_OF_DAY) >= 20
        if (isEveningClose) {
            Ui.applyImeBottomPadding(outer) { imeVisible ->
                val vis = if (imeVisible) View.GONE else View.VISIBLE
                tabBarWrapRef?.visibility = vis
                tabBarScrimRef?.visibility = vis
            }
            var tTask = Prefs.tomorrowPriority(act)
            var tCue = Prefs.tomorrowCue(act)
            var tStep = Prefs.tomorrowFirstStep(act)
            fun mkEvField(hintTxt: String, initial: String, onChange: (String) -> Unit): EditText = EditText(act).apply {
                hint = hintTxt; setHintTextColor(Ui.DIM); setTextColor(Ui.TEXT)
                typeface = Ui.SANS; textSize = 12.5f; isSingleLine = true
                imeOptions = android.view.inputmethod.EditorInfo.IME_ACTION_DONE
                setOnFocusChangeListener { _, hasFocus ->
                    if (hasFocus) scroll.postDelayed({ scroll.fullScroll(View.FOCUS_DOWN) }, 180L)
                }
                setText(initial); setSelection(text.length); Ui.applySmartDirection(this, initial)
                background = Ui.roundRect(Ui.SURFACE_2, Ui.dpf(act, 10f), Ui.LINE, Ui.dp(act, 1).coerceAtLeast(1))
                setPadding(Ui.dp(act, 12), Ui.dp(act, 8), Ui.dp(act, 12), Ui.dp(act, 8))
                addTextChangedListener(object : TextWatcher {
                    override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
                    override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                        val v = s?.toString() ?: ""
                        onChange(v)
                        Prefs.setTomorrowPlan(act, tTask, tCue, tStep)
                        Ui.applySmartDirection(this@apply, v)
                    }
                    override fun afterTextChanged(s: Editable?) {}
                })
            }
            val eveningCard = LinearLayout(act).apply {
                orientation = LinearLayout.VERTICAL
                background = Ui.cardBg(act, Ui.SURFACE, 16, Ui.LINE_STRONG)
                setPadding(Ui.dp(act, 16), Ui.dp(act, 13), Ui.dp(act, 16), Ui.dp(act, 13))
                addView(Ui.capsLabel(act, "Close the day \u00B7 Tomorrow plan", Ui.SAGE, 10f))
                addView(mkEvField("1. Tomorrow\u2019s first task", tTask) { tTask = it }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { topMargin = Ui.dp(act, 9) })
                addView(mkEvField("2. When? (e.g. After Fajr)", tCue) { tCue = it }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { topMargin = Ui.dp(act, 6) })
                addView(mkEvField("3. First small step (e.g. 10 questions)", tStep) { tStep = it }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { topMargin = Ui.dp(act, 6) })
            }
            body.addView(eveningCard, cardLp(12))
        }

        val hadithEntry = Hadith.todayEntry(act)
        if (hadithEntry != null && (hadithEntry.arabic.isNotBlank() || hadithEntry.display.isNotEmpty())) {
            val hadithCard = LinearLayout(act).apply {
                orientation = LinearLayout.VERTICAL
                background = Ui.cardBg(act, Ui.SURFACE, 18, Ui.LINE)
                clipToOutline = true
                isClickable = true
                isFocusable = true
                setOnClickListener {
                    IconAnim.tapBounce(this)
                    openHadithCard(hadithEntry)
                }
            }
            hadithCard.addView(
                View(act).apply { setBackgroundColor(Ui.SAGE) },
                LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, Ui.dp(act, 2).coerceAtLeast(2))
            )
            val inner = LinearLayout(act).apply {
                orientation = LinearLayout.VERTICAL
                background = Ui.rippleGhost(act, 18f)
                setPadding(Ui.dp(act, 16), Ui.dp(act, 13), Ui.dp(act, 16), Ui.dp(act, 12))
            }
            val bodyQuote = if (hadithEntry.arabic.isNotBlank()) {
                "قال النبي \uFDFA: \u00AB${hadithEntry.arabic.trim()}\u00BB"
            } else {
                hadithEntry.display
            }
            inner.addView(TextView(act).apply {
                text = bodyQuote
                typeface = Ui.ARABIC_SERIF
                textSize = 15.5f
                setTextColor(Ui.TEXT)
                includeFontPadding = false
                setLineSpacing(0f, 1.04f)
                textDirection = View.TEXT_DIRECTION_RTL
                gravity = Gravity.END
                maxLines = 5
                ellipsize = TextUtils.TruncateAt.END
            })
            inner.addView(Ui.divider(act, 9))
            inner.addView(LinearLayout(act).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                addView(Ui.noBreak(TextView(act).apply {
                    text = "Daily Hadith \u00B7 Tap to open"
                    typeface = Ui.SANS
                    textSize = 11f
                    setTextColor(Ui.DIM)
                }), LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
                val srcLabel = hadithEntry.attribution.trim()
                if (srcLabel.isNotBlank()) {
                    addView(Ui.noBreak(TextView(act).apply {
                        text = srcLabel
                        typeface = Ui.ARABIC_SERIF
                        textSize = 12f
                        setTextColor(Ui.SAGE)
                        textDirection = View.TEXT_DIRECTION_RTL
                    }))
                }
            })
            hadithCard.addView(inner)
            body.addView(hadithCard, cardLp(12))
        }

        scroll.addView(body)
        val todayAlphaMask = FadeEdgeFrameLayout(act).apply {
            val maxTop = Ui.dpf(act, 21f)
            val rampPx = Ui.dpf(act, 24f)
            topFadePx = 0f
            bottomFadePx = 0f
            addView(scroll, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))
            scroll.setOnScrollChangeListener { _, _, scrollY, _, _ ->
                topFadePx = ((scrollY / rampPx).coerceIn(0f, 1f)) * maxTop
            }
        }
        scrollFrame.addView(todayAlphaMask, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))

        if (isLandToday) {
            val split = LinearLayout(act).apply {
                orientation = LinearLayout.HORIZONTAL
                layoutDirection = View.LAYOUT_DIRECTION_LTR
                setPadding(padH, 0, padH, 0)
                addView(pinnedTop, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 0.42f).apply {
                    marginEnd = Ui.dp(act, 14)
                })
                addView(scrollFrame, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 0.58f))
            }
            // Remove inner horizontal duplicate padding from scroll body when inside 2-pane split
            body.setPadding(0, Ui.dp(act, 10), 0, Ui.dp(act, 104))
            outer.addView(split, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f))
        } else {
            outer.addView(scrollFrame, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f))
        }
        setPageView(TODAY_TAB, outer)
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
                    val dates = sessions.map { it.date }.distinct().sortedDescending().take(90)
                    val tasksByDate = dates.map { it to HistoryStore.groupedTasksForDate(appCtx, it) }
                    val calibration = HistoryStore.calibrationStats(appCtx, 30)
                    val timelines = dates.associateWith { DailyReceipt.buildTimelineForDate(appCtx, it) }
                    runOnUiThread {
                        if (isFinishing || isDestroyed || token != statsLoadToken) return@runOnUiThread
                        val view = StatsSubViews.buildLifetimeDetailView(
                            this,
                            lifetime,
                            gridDays,
                            goalMin,
                            sessions,
                            tasksByDate,
                            onBack = { popStatsScreen() },
                            calibration = calibration,
                            timelinesByDate = timelines
                        )
                        setPageView(STATS_TAB, view)
                    }
                }.start()
            }
            is StatsScreen.AllApps -> {
                Thread {
                    val sinceMs = if (allAppsWindow30d) System.currentTimeMillis() - 30L * 24L * 60L * 60L * 1000L else 0L
                    val apps = HistoryStore.appSummaries(appCtx, sinceMs)
                    runOnUiThread {
                        if (isFinishing || isDestroyed || token != statsLoadToken) return@runOnUiThread
                        val view = StatsSubViews.buildAllAppsDetailView(
                            this,
                            apps,
                            iconProvider = { pkg -> cachedAppIcon(pkg) },
                            onBack = { popStatsScreen() },
                            onOpenApp = { app -> pushStatsScreen(StatsScreen.AppDetail(app.pkg, app.appLabel)) },
                            is30dWindow = allAppsWindow30d,
                            onToggleWindow = { allAppsWindow30d = !allAppsWindow30d; renderStatsCurrent() }
                        )
                        setPageView(STATS_TAB, view)
                    }
                }.start()
            }
            is StatsScreen.AppDetail -> {
                Thread {
                    val summary = HistoryStore.appSummaries(appCtx).firstOrNull { it.pkg == screen.pkg }
                    val checkIns = HistoryStore.checkInsForApp(appCtx, screen.pkg)
                    val trend7d = HistoryStore.appPassTrend7d(appCtx, screen.pkg)
                    val curFriction = Prefs.appFriction(appCtx, screen.pkg)
                    runOnUiThread {
                        if (isFinishing || isDestroyed || token != statsLoadToken) return@runOnUiThread
                        val view = StatsSubViews.buildSingleAppDetailView(
                            this,
                            summary?.appLabel ?: screen.appLabel,
                            cachedAppIcon(screen.pkg),
                            summary,
                            checkIns,
                            onBack = { popStatsScreen() },
                            onStampOutcome = { entry, outcome ->
                                Thread {
                                    HistoryStore.updateCheckInOutcome(appCtx, entry.id, outcome)
                                    if (Prefs.getPendingVerdict(appCtx, entry.pkg)?.checkInId == entry.id) {
                                        Prefs.clearPendingVerdict(appCtx, entry.pkg)
                                    }
                                    runOnUiThread {
                                        if (isFinishing || isDestroyed) return@runOnUiThread
                                        invalidatePage(STATS_TAB)
                                        renderStatsCurrent()
                                    }
                                }.start()
                            },
                            currentFriction = curFriction,
                            onChangeFriction = { tier -> Prefs.setAppFriction(this, screen.pkg, tier) },
                            trendPct7d = trend7d
                        )
                        setPageView(STATS_TAB, view)
                    }
                }.start()
            }
        }
    }

    private fun renderStatsOverview(token: Int) {
        val act = this
        val (scroll, body) = newTabScroll()
        val week = Prefs.last7Days(act)
        val goalMin = Prefs.dailyGoalMinutes(act).let { if (it <= 0) 120 else it }
        val totalFocus = week.sumOf { it.focusMinutes }
        val totalPassMin = week.sumOf { it.passMinutes }
        val totalBlocks = week.sumOf { it.blocks }
        val totalPasses = week.sumOf { it.passes }
        val bestFocusVal = week.maxOfOrNull { it.focusMinutes } ?: 0
        val bestIdx = if (bestFocusVal > 0) week.indexOfFirst { it.focusMinutes == bestFocusVal } else -1
        val hasAnyData = totalFocus > 0 || totalPassMin > 0 || totalBlocks > 0
        val safeSel = selectedDayIdx.coerceIn(0, (week.size - 1).coerceAtLeast(0))
        val selDay = week.getOrNull(safeSel)

        // Header: Stats + compact Goal pill button
        body.addView(LinearLayout(act).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, 0, 0, Ui.dp(act, 14))
            addView(Ui.singleLineEllipsize(TextView(act).apply {
                text = "Stats"
                typeface = Ui.SERIF
                textSize = 29f
                setTextColor(Ui.TEXT)
            }), LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
            addView(Ui.pillAction(
                act,
                "Goal \u00B7 ${Ui.formatDuration(goalMin)}",
                Ui.SAGE_SOFT,
                Ui.SAGE,
                Ui.SAGE_BORDER
            ) {
                trackDialog(Ui.showGoalEditorDialog(act) {
                    AwarenessWidgets.refreshAll(act)
                    invalidatePage(TODAY_TAB)
                    invalidatePage(STATS_TAB)
                    rebuildPage(STATS_TAB)
                })
            })
        })

        if (!hasAnyData) {
            body.addView(LinearLayout(act).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                background = Ui.cardBg(
                    act,
                    if (Ui.isLight) Ui.SAGE_SOFT else Color.parseColor("#182017"),
                    20,
                    if (Ui.isLight) Ui.SAGE_BORDER else Color.parseColor("#33C6D5B0")
                )
                setPadding(Ui.dp(act, 16), Ui.dp(act, 14), Ui.dp(act, 16), Ui.dp(act, 14))
                addView(FrameLayout(act).apply {
                    background = Ui.roundRect(Ui.SURFACE_2, Ui.dpf(act, 12f), Ui.LINE, Ui.dp(act, 1).coerceAtLeast(1))
                    addView(MeridianMarkView(act), FrameLayout.LayoutParams(Ui.dp(act, 22), Ui.dp(act, 22), Gravity.CENTER))
                }, LinearLayout.LayoutParams(Ui.dp(act, 38), Ui.dp(act, 38)).apply {
                    marginEnd = Ui.dp(act, 12)
                })
                addView(LinearLayout(act).apply {
                    orientation = LinearLayout.VERTICAL
                    addView(Ui.noBreak(TextView(act).apply {
                        text = "Just getting started"
                        typeface = Ui.SANS_MEDIUM
                        textSize = 13.5f
                        setTextColor(Ui.TEXT)
                    }))
                    addView(TextView(act).apply {
                        text = "Complete your first session to light up your week."
                        typeface = Ui.SANS
                        textSize = 11.5f
                        setTextColor(Ui.MUTED)
                        setPadding(0, Ui.dp(act, 2), 0, 0)
                    })
                }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
            }, cardLp(12))
        }

        // Zone 1: Hero Week Card (chart + gold best day + selected day pill + compact 4-column totals row)
        val chartCard = LinearLayout(act).apply {
            orientation = LinearLayout.VERTICAL
            background = Ui.cardBg(act, Ui.SURFACE, 22)
            setPadding(Ui.dp(act, 16), Ui.dp(act, 15), Ui.dp(act, 16), Ui.dp(act, 14))
            addView(LinearLayout(act).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(0, 0, 0, Ui.dp(act, 12))
                addView(Ui.capsLabel(act, "Last 7 Days", Ui.MUTED), LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
                addView(Ui.dotLabel(act, Ui.SAGE, "Focus", Ui.MUTED, 11f))
                addView(View(act), LinearLayout.LayoutParams(Ui.dp(act, 10), 1))
                addView(Ui.dotLabel(act, Ui.ALLOW, "Allowed", Ui.MUTED, 11f))
                if (bestIdx >= 0) {
                    addView(View(act), LinearLayout.LayoutParams(Ui.dp(act, 10), 1))
                    addView(Ui.dotLabel(act, Ui.GOLD, "Best", Ui.MUTED, 11f))
                }
            })
            if (week.isNotEmpty()) {
                addView(GroupedWeekChartView(act, week, goalMin, safeSel, highlightBestDayGold = true) { idx ->
                    selectedDayIdx = idx
                    renderStatsCurrent()
                })
            }
            if (selDay != null) {
                val isSelBest = safeSel == bestIdx && selDay.focusMinutes > 0
                addView(LinearLayout(act).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    background = Ui.roundRect(Ui.SURFACE_2, Ui.dpf(act, 12f))
                    setPadding(Ui.dp(act, 12), Ui.dp(act, 9), Ui.dp(act, 12), Ui.dp(act, 9))
                    val dayTitle = Ui.dayNameLabel(selDay.date) + if (safeSel == week.lastIndex) " (Today)" else ""
                    val titleHolder = LinearLayout(act).apply {
                        orientation = LinearLayout.HORIZONTAL
                        gravity = Gravity.CENTER_VERTICAL
                        addView(Ui.singleLineEllipsize(TextView(act).apply {
                            text = dayTitle
                            typeface = Ui.SANS_MEDIUM
                            textSize = 11.5f
                            setTextColor(Ui.TEXT)
                        }))
                        if (isSelBest) {
                            addView(Ui.noBreak(TextView(act).apply {
                                text = "Best"
                                typeface = Ui.SANS_MEDIUM
                                textSize = 9.5f
                                setTextColor(Ui.GOLD)
                                background = Ui.roundRect(Ui.GOLD_SOFT, Ui.dpf(act, 99f), Ui.GOLD_BORDER, Ui.dp(act, 1).coerceAtLeast(1))
                                setPadding(Ui.dp(act, 7), Ui.dp(act, 2), Ui.dp(act, 7), Ui.dp(act, 2))
                            }), LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                                marginStart = Ui.dp(act, 7)
                            })
                        }
                    }
                    val leftCol = LinearLayout(act).apply {
                        orientation = LinearLayout.VERTICAL
                        addView(titleHolder)
                        addView(Ui.singleLineEllipsize(TextView(act).apply {
                            text = "${Ui.formatDuration(selDay.focusMinutes)} focused \u00B7 ${Ui.formatDuration(selDay.passMinutes)} allowed"
                            typeface = Ui.SANS_MEDIUM
                            textSize = 11f
                            setTextColor(if (isSelBest) Ui.GOLD else Ui.MUTED)
                            setPadding(0, Ui.dp(act, 2), 0, 0)
                        }))
                    }
                    addView(leftCol, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
                }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                    topMargin = Ui.dp(act, 9)
                })
            }

            addView(Ui.divider(act, 11))

            fun compactStat(value: String, label: String, color: Int): LinearLayout {
                return LinearLayout(act).apply {
                    orientation = LinearLayout.VERTICAL
                    gravity = Gravity.CENTER_HORIZONTAL
                    setPadding(Ui.dp(act, 2), 0, Ui.dp(act, 2), 0)
                    addView(Ui.noBreak(TextView(act).apply {
                        text = value
                        typeface = Ui.SERIF
                        textSize = 17.5f
                        setTextColor(color)
                    }))
                    addView(Ui.noBreak(TextView(act).apply {
                        text = label
                        typeface = Ui.SANS
                        textSize = 10f
                        setTextColor(Ui.MUTED)
                        setPadding(0, Ui.dp(act, 2), 0, 0)
                    }))
                }
            }

            addView(LinearLayout(act).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                addView(compactStat(Ui.formatDuration(totalFocus), "Focus", Ui.SAGE), LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
                addView(View(act).apply { setBackgroundColor(Ui.LINE) }, LinearLayout.LayoutParams(Ui.dp(act, 1).coerceAtLeast(1), Ui.dp(act, 28)))
                addView(compactStat(Ui.formatDuration(totalPassMin), "Allowed", Ui.ALLOW), LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
                addView(View(act).apply { setBackgroundColor(Ui.LINE) }, LinearLayout.LayoutParams(Ui.dp(act, 1).coerceAtLeast(1), Ui.dp(act, 28)))
                addView(compactStat(totalBlocks.toString(), "Held", Ui.TEXT), LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
                addView(View(act).apply { setBackgroundColor(Ui.LINE) }, LinearLayout.LayoutParams(Ui.dp(act, 1).coerceAtLeast(1), Ui.dp(act, 28)))
                addView(compactStat(totalPasses.toString(), "Passes", Ui.TEXT), LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
            })
        }
        body.addView(chartCard, cardLp(12))

        // Zone 2: Side-by-side Receipts & Activity Log cards
        val lifetimeSubTv = Ui.singleLineEllipsize(TextView(act).apply {
            text = "Loading..."
            typeface = Ui.SANS
            textSize = 11f
            setTextColor(Ui.MUTED)
            setPadding(0, Ui.dp(act, 1), 0, 0)
        })
        val receiptsTile = LinearLayout(act).apply {
            orientation = LinearLayout.VERTICAL
            background = Ui.cardBg(
                act,
                if (Ui.isLight) Ui.SAGE_SOFT else Color.parseColor("#182017"),
                18,
                if (Ui.isLight) Ui.SAGE_BORDER else Color.parseColor("#33C6D5B0")
            )
            setPadding(Ui.dp(act, 14), Ui.dp(act, 13), Ui.dp(act, 14), Ui.dp(act, 13))
            isClickable = true
            isFocusable = true
            setOnClickListener {
                IconAnim.tapBounce(this)
                val todayStr = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
                openReceiptPreview(todayStr)
            }
            addView(LinearLayout(act).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(0, 0, 0, Ui.dp(act, 9))
                addView(
                    Ui.iconChip(act, IconKind.RECEIPT, sizeDp = 30, iconDp = 16, tint = Ui.SAGE, bg = Ui.SURFACE_2, border = Ui.SAGE_BORDER, radiusDp = 10),
                    LinearLayout.LayoutParams(Ui.dp(act, 30), Ui.dp(act, 30))
                )
                addView(View(act), LinearLayout.LayoutParams(0, 1, 1f))
                addView(VectorIconView(act, IconKind.CHEVRON_RIGHT, Ui.SAGE, strokeDp = 2.0f), LinearLayout.LayoutParams(Ui.dp(act, 14), Ui.dp(act, 14)))
            })
            addView(Ui.singleLineEllipsize(TextView(act).apply {
                text = "Receipts"
                typeface = Ui.SANS_MEDIUM
                textSize = 13.5f
                setTextColor(Ui.TEXT)
            }))
            addView(Ui.singleLineEllipsize(TextView(act).apply {
                text = "Day & Week PNG"
                typeface = Ui.SANS
                textSize = 11f
                setTextColor(Ui.MUTED)
                setPadding(0, Ui.dp(act, 1), 0, 0)
            }))
        }

        val activityLogTile = LinearLayout(act).apply {
            orientation = LinearLayout.VERTICAL
            background = Ui.cardBg(act, Ui.SURFACE, 18)
            setPadding(Ui.dp(act, 14), Ui.dp(act, 13), Ui.dp(act, 14), Ui.dp(act, 13))
            isClickable = true
            isFocusable = true
            setOnClickListener {
                IconAnim.tapBounce(this)
                pushStatsScreen(StatsScreen.Lifetime)
            }
            addView(LinearLayout(act).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(0, 0, 0, Ui.dp(act, 9))
                addView(
                    Ui.iconChip(act, IconKind.FLAME, sizeDp = 30, iconDp = 15, tint = Ui.SAGE, bg = Ui.SURFACE_2, border = Ui.LINE, radiusDp = 10),
                    LinearLayout.LayoutParams(Ui.dp(act, 30), Ui.dp(act, 30))
                )
                addView(View(act), LinearLayout.LayoutParams(0, 1, 1f))
                addView(VectorIconView(act, IconKind.CHEVRON_RIGHT, Ui.DIM, strokeDp = 2.0f), LinearLayout.LayoutParams(Ui.dp(act, 14), Ui.dp(act, 14)))
            })
            addView(Ui.singleLineEllipsize(TextView(act).apply {
                text = "Activity Log"
                typeface = Ui.SANS_MEDIUM
                textSize = 13.5f
                setTextColor(Ui.TEXT)
            }))
            addView(lifetimeSubTv)
        }

        val mountedMonth = ArchiveStore.mountedThisMonth(act)
        val pendingDispatches = ArchiveStore.pendingCount(act)
        val libraryCard = LinearLayout(act).apply {
            orientation = LinearLayout.VERTICAL
            background = Ui.cardBg(
                act,
                if (pendingDispatches > 0) Ui.GOLD_SOFT else Ui.SURFACE,
                22,
                if (pendingDispatches > 0) Ui.GOLD_BORDER else Ui.LINE
            )
            setPadding(Ui.dp(act, 16), Ui.dp(act, 14), Ui.dp(act, 16), Ui.dp(act, 14))
            isClickable = true
            isFocusable = true
            setOnClickListener {
                IconAnim.tapBounce(this)
                if (pendingDispatches > 0) {
                    startActivity(Intent(this@MainActivity, DispatchActivity::class.java))
                } else {
                    startActivity(Intent(this@MainActivity, ArchiveActivity::class.java))
                }
            }
        }
        libraryCard.addView(LinearLayout(act).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            addView(
                Ui.iconChip(
                    act,
                    IconKind.ARCHIVE_BOOK,
                    sizeDp = 32,
                    iconDp = 16,
                    tint = if (pendingDispatches > 0) Ui.GOLD else Ui.SAGE,
                    bg = if (pendingDispatches > 0) Ui.GOLD_SOFT else Ui.SAGE_SOFT,
                    border = if (pendingDispatches > 0) Ui.GOLD_BORDER else Ui.SAGE_BORDER,
                    radiusDp = 10
                ),
                LinearLayout.LayoutParams(Ui.dp(act, 32), Ui.dp(act, 32)).apply {
                    marginEnd = Ui.dp(act, 10)
                }
            )
            addView(LinearLayout(act).apply {
                orientation = LinearLayout.VERTICAL
                addView(Ui.noBreak(TextView(act).apply {
                    text = if (pendingDispatches > 0) "$pendingDispatches Sealed Dispatch${if (pendingDispatches == 1) "" else "es"}" else "Archive"
                    typeface = Ui.SANS_MEDIUM
                    textSize = 13.5f
                    setTextColor(if (pendingDispatches > 0) Ui.GOLD else Ui.TEXT)
                }))
                addView(Ui.noBreak(TextView(act).apply {
                    text = if (pendingDispatches > 0) {
                        "Tap to mount \u00B7 $mountedMonth stamped this month"
                    } else {
                        "$mountedMonth stamped this month"
                    }
                    typeface = Ui.SANS
                    textSize = 11f
                    setTextColor(Ui.MUTED)
                }))
            }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
            addView(VectorIconView(act, IconKind.CHEVRON_RIGHT, if (pendingDispatches > 0) Ui.GOLD else Ui.DIM, strokeDp = 1.9f), LinearLayout.LayoutParams(Ui.dp(act, 16), Ui.dp(act, 16)))
        })
        body.addView(libraryCard, cardLp(12))

        body.addView(LinearLayout(act).apply {
            orientation = LinearLayout.HORIZONTAL
            addView(receiptsTile, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply { marginEnd = Ui.dp(act, 5) })
            addView(activityLogTile, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply { marginStart = Ui.dp(act, 5) })
        }, cardLp(12))

        // Zone 3: Relief Atlas (moved from Archive; Patterns removed)
        val reliefCard = LinearLayout(act).apply {
            orientation = LinearLayout.VERTICAL
            background = Ui.cardBg(act, Ui.SURFACE, 22)
            setPadding(Ui.dp(act, 16), Ui.dp(act, 14), Ui.dp(act, 16), Ui.dp(act, 14))
        }
        val reliefWeekLbl = Ui.noBreak(TextView(act).apply {
            text = if (reliefOffsetWeeks == 0) "This week" else "\u2014"
            typeface = Ui.MONO
            textSize = 10.5f
            setTextColor(Ui.MUTED)
            setPadding(Ui.dp(act, 8), 0, Ui.dp(act, 8), 0)
        })
        val prevWeekBtn = Ui.noBreak(TextView(act).apply {
            text = "\u2039"
            typeface = Ui.SANS_MEDIUM
            textSize = 16f
            setTextColor(Ui.TEXT)
            setPadding(Ui.dp(act, 10), Ui.dp(act, 2), Ui.dp(act, 10), Ui.dp(act, 2))
            background = Ui.rippleGhost(act, 99f)
            isClickable = true
            isFocusable = true
        })
        val nextWeekBtn = Ui.noBreak(TextView(act).apply {
            text = "\u203A"
            typeface = Ui.SANS_MEDIUM
            textSize = 16f
            setTextColor(Ui.TEXT)
            setPadding(Ui.dp(act, 10), Ui.dp(act, 2), Ui.dp(act, 10), Ui.dp(act, 2))
            background = Ui.rippleGhost(act, 99f)
            isClickable = true
            isFocusable = true
        })
        reliefCard.addView(LinearLayout(act).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, 0, 0, Ui.dp(act, 10))
            addView(Ui.capsLabel(act, "Relief Atlas", Ui.MUTED), LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
            addView(prevWeekBtn)
            addView(reliefWeekLbl)
            addView(nextWeekBtn)
        })
        val reliefView = ReliefAtlasView(act)
        val reliefBox = FrameLayout(act).apply {
            background = Ui.roundRect(Ui.SURFACE_2, Ui.dpf(act, 14f), Ui.LINE, Ui.dp(act, 1).coerceAtLeast(1))
            clipToOutline = true
            addView(reliefView, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, Ui.dp(act, 170)))
        }
        reliefCard.addView(reliefBox, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, Ui.dp(act, 170)))
        body.addView(reliefCard, cardLp(12))

        var reliefLoadToken = 0
        val appCtx = applicationContext
        fun refreshReliefWeek() {
            val rTok = ++reliefLoadToken
            val off = reliefOffsetWeeks.coerceAtLeast(0)
            nextWeekBtn.isEnabled = off > 0
            nextWeekBtn.alpha = if (off > 0) 1f else 0.3f
            reliefWeekLbl.text = if (off == 0) "This week" else "Loading\u2026"
            Thread {
                val relief = ArchiveStore.getWeeklyRelief(appCtx, off)
                runOnUiThread {
                    if (isFinishing || isDestroyed || token != statsLoadToken || rTok != reliefLoadToken) return@runOnUiThread
                    reliefWeekLbl.text = if (off == 0) "This week" else relief.weekId
                    reliefView.setRelief(relief)
                }
            }.start()
        }
        prevWeekBtn.setOnClickListener {
            IconAnim.tapBounce(prevWeekBtn)
            reliefOffsetWeeks++
            refreshReliefWeek()
        }
        nextWeekBtn.setOnClickListener {
            if (reliefOffsetWeeks <= 0) return@setOnClickListener
            IconAnim.tapBounce(nextWeekBtn)
            reliefOffsetWeeks--
            refreshReliefWeek()
        }
        refreshReliefWeek()

        // Zone 4: Top Apps
        val topAppsCard = LinearLayout(act).apply {
            orientation = LinearLayout.VERTICAL
            background = Ui.cardBg(act, Ui.SURFACE, 22)
            setPadding(Ui.dp(act, 16), Ui.dp(act, 15), Ui.dp(act, 16), Ui.dp(act, 8))
        }
        val topAppsHeader = LinearLayout(act).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, 0, 0, Ui.dp(act, 4))
            addView(Ui.capsLabel(act, "Top Apps \u00B7 30d", Ui.MUTED), LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        }
        val viewAllTv = Ui.noBreak(TextView(act).apply {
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
        val topAppsRows = LinearLayout(act).apply {
            orientation = LinearLayout.VERTICAL
        }
        topAppsCard.addView(topAppsRows)
        val isLandStats = resources.configuration.orientation == android.content.res.Configuration.ORIENTATION_LANDSCAPE
        if (isLandStats) {
            body.removeView(chartCard)
            body.removeView(libraryCard)
            val tilesPairRow = body.getChildAt(body.indexOfChild(reliefCard) - 1)
            body.removeView(tilesPairRow)
            body.removeView(reliefCard)
            body.addView(LinearLayout(act).apply {
                orientation = LinearLayout.HORIZONTAL
                addView(LinearLayout(act).apply {
                    orientation = LinearLayout.VERTICAL
                    addView(chartCard, cardLp(12))
                    addView(reliefCard, cardLp(12))
                }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1.25f).apply { marginEnd = Ui.dp(act, 12) })
                addView(LinearLayout(act).apply {
                    orientation = LinearLayout.VERTICAL
                    addView(libraryCard, cardLp(10))
                    addView(tilesPairRow, cardLp(10))
                    addView(topAppsCard, cardLp(10))
                }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
            })
        } else {
            body.addView(topAppsCard, cardLp(12))
        }

        setPageView(STATS_TAB, scroll)

        Thread {
            val lifetime = HistoryStore.lifetimeStats(appCtx)
            val cut30d = System.currentTimeMillis() - 30L * 24L * 60L * 60L * 1000L
            val summaries = HistoryStore.appSummaries(appCtx, cut30d)
            val trends = HistoryStore.appPassTrendMap7d(appCtx)
            val allTimeCount = if (summaries.size <= 3) HistoryStore.appSummaries(appCtx).size else summaries.size
            runOnUiThread {
                if (isFinishing || isDestroyed || token != statsLoadToken) return@runOnUiThread
                lifetimeSubTv.text = "${Ui.formatDuration(lifetime.totalFocusMinutes)} \u00B7 ${lifetime.totalSessions} sessions"

                topAppsRows.removeAllViews()
                if (summaries.isEmpty()) {
                    viewAllTv.visibility = if (allTimeCount > 0) View.VISIBLE else View.GONE
                    topAppsRows.addView(TextView(act).apply {
                        text = if (allTimeCount > 0) "No blocked opens in the last 30 days." else "No blocked opens yet \u2014 pick an app in Apps to protect it."
                        typeface = Ui.SANS
                        textSize = 12.5f
                        setTextColor(Ui.DIM)
                        setPadding(0, Ui.dp(act, 6), 0, Ui.dp(act, 10))
                    })
                } else {
                    viewAllTv.visibility = if (summaries.size > 3 || allTimeCount > summaries.size) View.VISIBLE else View.GONE
                    val topThree = summaries.take(3)
                    val maxHeld = topThree.maxOfOrNull { maxOf(it.blocks, it.denials) }?.coerceAtLeast(1) ?: 1
                    topThree.forEachIndexed { idx, app ->
                        if (idx > 0) topAppsRows.addView(Ui.divider(act, 2))
                        val heldRatio = maxOf(app.blocks, app.denials).toFloat() / maxHeld.toFloat()
                        topAppsRows.addView(
                            StatsSubViews.appSummaryRow(act, app, cachedAppIcon(app.pkg), maxHeldRatio = heldRatio, trendPct7d = trends[app.pkg]) {
                                pushStatsScreen(StatsScreen.AppDetail(app.pkg, app.appLabel))
                            }
                        )
                    }
                }
            }
        }.start()
    }

    private data class AppRowItem(
        val pkg: String,
        val label: String,
        val isProtected: Boolean,
        val subText: String,
        val subColor: Int,
        val positionKind: Int, // 0=middle, 1=first, 2=last, 3=single
        val isOpen: Boolean = false
    )

    private inner class AppsAdapter : RecyclerView.Adapter<AppsAdapter.Holder>() {
        private val items = ArrayList<AppRowItem>()

        inner class Holder(
            val cardRow: LinearLayout,
            val innerRow: LinearLayout,
            val iconView: ImageView,
            val nameTv: TextView,
            val subTv: TextView,
            val lockBtn: TextView,
            val chevron: VectorIconView,
            val toggleHost: FrameLayout,
            val divider: View
        ) : RecyclerView.ViewHolder(cardRow) {
            var boundItem: AppRowItem? = null
        }

        fun submitList(next: List<AppRowItem>) {
            val old = items.toList()
            val diff = DiffUtil.calculateDiff(object : DiffUtil.Callback() {
                override fun getOldListSize(): Int = old.size
                override fun getNewListSize(): Int = next.size
                override fun areItemsTheSame(oldItemPosition: Int, newItemPosition: Int): Boolean =
                    old[oldItemPosition].pkg == next[newItemPosition].pkg
                override fun areContentsTheSame(oldItemPosition: Int, newItemPosition: Int): Boolean =
                    old[oldItemPosition] == next[newItemPosition]
            })
            items.clear()
            items.addAll(next)
            diff.dispatchUpdatesTo(this)
        }

        fun notifyIconsLoaded(pkgs: Set<String>) {
            if (pkgs.isEmpty() || items.isEmpty()) return
            for (i in items.indices) {
                if (items[i].pkg in pkgs) {
                    notifyItemChanged(i, PAYLOAD_ICON)
                }
            }
        }

        override fun getItemCount(): Int = items.size

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): Holder {
            val act = this@MainActivity
            val cardRow = LinearLayout(act).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = RecyclerView.LayoutParams(
                    RecyclerView.LayoutParams.MATCH_PARENT,
                    RecyclerView.LayoutParams.WRAP_CONTENT
                )
            }
            val innerRow = LinearLayout(act).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                background = Ui.rippleGhost(act, 14f)
                setPadding(Ui.dp(act, 16), Ui.dp(act, 12), Ui.dp(act, 16), Ui.dp(act, 12))
            }
            val iconView = ImageView(act).apply {
                scaleType = ImageView.ScaleType.FIT_CENTER
            }
            val nameTv = Ui.singleLineEllipsize(TextView(act).apply {
                typeface = Ui.SANS_MEDIUM
                textSize = 14.5f
                setTextColor(Ui.TEXT)
            })
            val subTv = Ui.singleLineEllipsize(TextView(act).apply {
                typeface = Ui.SANS
                textSize = 11f
                fontFeatureSettings = "tnum"
                setPadding(0, Ui.dp(act, 1), 0, 0)
            })
            val labelCol = LinearLayout(act).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(Ui.dp(act, 12), 0, Ui.dp(act, 10), 0)
                addView(nameTv)
                addView(subTv)
            }
            val lockBtn = Ui.noBreak(TextView(act).apply {
                text = "Lock"
                typeface = Ui.SANS_MEDIUM
                textSize = 11f
                setTextColor(Ui.RED)
                background = Ui.rippleRect(act, Ui.ERROR_BG, 99f, Ui.ERROR_LINE, Ui.dp(act, 1).coerceAtLeast(1))
                setPadding(Ui.dp(act, 10), Ui.dp(act, 5), Ui.dp(act, 10), Ui.dp(act, 5))
                isClickable = true
                isFocusable = true
            })
            val chevron = VectorIconView(act, IconKind.CHEVRON_RIGHT, Ui.DIM, strokeDp = 1.9f).apply {
                isClickable = true
                isFocusable = true
            }
            val toggleHost = FrameLayout(act)
            innerRow.addView(iconView, LinearLayout.LayoutParams(Ui.dp(act, 36), Ui.dp(act, 36)))
            innerRow.addView(labelCol, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
            innerRow.addView(lockBtn, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                marginEnd = Ui.dp(act, 6)
            })
            innerRow.addView(chevron, LinearLayout.LayoutParams(Ui.dp(act, 24), Ui.dp(act, 24)).apply {
                marginEnd = Ui.dp(act, 4)
            })
            chevron.setPadding(Ui.dp(act, 4), Ui.dp(act, 4), Ui.dp(act, 4), Ui.dp(act, 4))
            innerRow.addView(toggleHost, LinearLayout.LayoutParams(Ui.dp(act, 48), Ui.dp(act, 28)))

            val divider = View(act).apply {
                setBackgroundColor(Ui.LINE)
            }
            cardRow.addView(innerRow, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))
            cardRow.addView(divider, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, Ui.dp(act, 1).coerceAtLeast(1)).apply {
                marginStart = Ui.dp(act, 14)
                marginEnd = Ui.dp(act, 14)
            })
            return Holder(cardRow, innerRow, iconView, nameTv, subTv, lockBtn, chevron, toggleHost, divider)
        }

        private fun rowCardBg(kind: Int): GradientDrawable {
            val act = this@MainActivity
            val r = Ui.dpf(act, 22f)
            val topR = if (kind == 1 || kind == 3) r else 0f
            val botR = if (kind == 2 || kind == 3) r else 0f
            return GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                setColor(Ui.SURFACE)
                cornerRadii = floatArrayOf(topR, topR, topR, topR, botR, botR, botR, botR)
                setStroke(Ui.dpf(act, 0.75f).roundToInt().coerceAtLeast(1), Ui.LINE)
            }
        }

        override fun onBindViewHolder(holder: Holder, position: Int, payloads: MutableList<Any>) {
            if (payloads.size == 1 && payloads[0] == PAYLOAD_ICON) {
                val pkg = items.getOrNull(position)?.pkg ?: return
                holder.iconView.setImageDrawable(appIconCache.get(pkg))
                return
            }
            onBindViewHolder(holder, position)
        }

        override fun onBindViewHolder(holder: Holder, position: Int) {
            val act = this@MainActivity
            val item = items[position]
            holder.boundItem = item
            holder.cardRow.background = rowCardBg(item.positionKind)
            holder.divider.visibility = if (item.positionKind == 2 || item.positionKind == 3) View.GONE else View.VISIBLE
            holder.iconView.setImageDrawable(cachedAppIcon(item.pkg))
            holder.nameTv.text = item.label
            if (item.isProtected && item.subText.isNotEmpty()) {
                holder.subTv.visibility = View.VISIBLE
                holder.subTv.text = item.subText
                holder.subTv.setTextColor(item.subColor)
            } else {
                holder.subTv.visibility = View.GONE
            }
            holder.lockBtn.visibility = if (item.isOpen) View.VISIBLE else View.GONE
            holder.lockBtn.setOnClickListener {
                val bound = holder.boundItem ?: return@setOnClickListener
                IconAnim.tapBounce(holder.lockBtn)
                Prefs.clearExpiry(act, bound.pkg)
                Toast.makeText(act, "${bound.label} locked", Toast.LENGTH_SHORT).show()
                invalidatePage(TODAY_TAB)
                populateAppsList()
                restartTicker()
            }
            holder.chevron.visibility = if (item.isProtected) View.VISIBLE else View.GONE
            holder.chevron.setOnClickListener {
                val bound = holder.boundItem ?: return@setOnClickListener
                if (!bound.isProtected) return@setOnClickListener
                statsStack.clear()
                statsStack.add(StatsScreen.Overview)
                statsStack.add(StatsScreen.AppDetail(bound.pkg, bound.label))
                selectTab(STATS_TAB, smooth = true, preserveStatsStack = true)
            }
            val toggleCb: (Boolean) -> Unit = { checked ->
                val bound = holder.boundItem
                if (bound != null) {
                    if (checked) {
                        selectedPackages.add(bound.pkg)
                        persistBlockedApps()
                        populateAppsList()
                    } else {
                        UnblockChallenge.request(
                            act,
                            bound.label,
                            onPassed = {
                                selectedPackages.remove(bound.pkg)
                                persistBlockedApps()
                                populateAppsList()
                            },
                            onClosed = {
                                val idx = holder.bindingAdapterPosition
                                if (idx != RecyclerView.NO_POSITION) notifyItemChanged(idx) else populateAppsList()
                            }
                        )
                    }
                }
            }
            val existingToggle = holder.toggleHost.getChildAt(0) as? PillToggleView
            if (existingToggle != null) {
                existingToggle.bind(item.isProtected, toggleCb)
            } else {
                holder.toggleHost.addView(Ui.toggleSwitch(act, item.isProtected, toggleCb))
            }
        }
    }

    private fun renderAppsTab() {
        val act = this
        val padH = Ui.dimenPx(act, R.dimen.screen_pad_h)
        val root = LinearLayout(act).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = View.LAYOUT_DIRECTION_LTR
            setPadding(padH, Ui.dp(act, 14), padH, 0)
        }
        Ui.applyImeBottomPadding(root) { imeVisible ->
            val vis = if (imeVisible) View.GONE else View.VISIBLE
            tabBarWrapRef?.visibility = vis
            tabBarScrimRef?.visibility = vis
        }

        root.addView(LinearLayout(act).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, 0, 0, Ui.dp(act, 12))
            addView(Ui.singleLineEllipsize(TextView(act).apply {
                text = "Apps"
                typeface = Ui.SERIF
                textSize = 29f
                setTextColor(Ui.TEXT)
            }), LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))

            val countBadge = Ui.noBreak(TextView(act).apply {
                text = "${selectedPackages.size} protected"
                typeface = Ui.SANS_MEDIUM
                textSize = 11.5f
                setTextColor(Ui.SAGE)
                background = Ui.roundRect(Ui.SAGE_SOFT, Ui.dpf(act, 99f), Ui.SAGE_BORDER, Ui.dp(act, 1).coerceAtLeast(1))
                setPadding(Ui.dp(act, 12), Ui.dp(act, 5), Ui.dp(act, 12), Ui.dp(act, 5))
            })
            appsCountLabelRef = countBadge
            addView(countBadge)
        })

        val searchFrame = FrameLayout(act).apply {
            background = Ui.roundRect(Ui.SURFACE, Ui.dpf(act, 24f), Ui.LINE, Ui.dp(act, 1).coerceAtLeast(1))
        }
        searchFrame.addView(
            VectorIconView(act, IconKind.SEARCH, Ui.DIM, strokeDp = 2.0f),
            FrameLayout.LayoutParams(Ui.dp(act, 16), Ui.dp(act, 16), Gravity.START or Gravity.CENTER_VERTICAL).apply {
                marginStart = Ui.dp(act, 16)
            }
        )
        val searchBox = EditText(act).apply {
            hint = "Search apps..."
            setText(searchQuery)
            setHintTextColor(Ui.DIM)
            setTextColor(Ui.TEXT)
            typeface = Ui.SANS
            textSize = 14f
            isSingleLine = true
            background = null
            setPadding(Ui.dp(act, 42), 0, Ui.dp(act, 16), 0)
        }
        searchFrame.addView(searchBox, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, Ui.dp(act, 46)))
        root.addView(searchFrame, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, Ui.dp(act, 46)).apply {
            bottomMargin = Ui.dp(act, 12)
        })

        val segWrap = LinearLayout(act).apply {
            orientation = LinearLayout.HORIZONTAL
            background = Ui.roundRect(Ui.SURFACE, Ui.dpf(act, 99f), Ui.LINE, Ui.dp(act, 1).coerceAtLeast(1))
            setPadding(Ui.dp(act, 3), Ui.dp(act, 3), Ui.dp(act, 3), Ui.dp(act, 3))
        }
        val segLabels = listOf("All", "Protected", "Most tempted")
        val segViews = segLabels.map { label ->
            Ui.noBreak(TextView(act).apply {
                text = label
                typeface = Ui.SANS_MEDIUM
                textSize = 12f
                setPadding(Ui.dp(act, 13), Ui.dp(act, 6), Ui.dp(act, 13), Ui.dp(act, 6))
                isClickable = true
            })
        }
        fun refreshSeg() {
            segViews.forEachIndexed { idx, tv ->
                val active = appsFilter == idx
                tv.background = if (active) Ui.roundRect(Ui.SURFACE_3, Ui.dpf(act, 99f)) else null
                tv.setTextColor(if (active) Ui.TEXT else Ui.MUTED)
            }
        }
        segViews.forEachIndexed { idx, tv ->
            tv.setOnClickListener {
                handler.removeCallbacks(searchDebounceRunnable)
                appsFilter = idx
                refreshSeg()
                populateAppsList()
                pageBuiltSigs[APPS_TAB] = computeTabSig(APPS_TAB)
            }
        }
        refreshSeg()
        segViews.forEach { segWrap.addView(it) }
        val segScroll = android.widget.HorizontalScrollView(act).apply {
            isHorizontalScrollBarEnabled = false
            addView(segWrap)
        }
        root.addView(segScroll, cardLp(12))

        val emptyTv = TextView(act).apply {
            text = "No apps match."
            typeface = Ui.SANS
            textSize = 14f
            setTextColor(Ui.DIM)
            gravity = Gravity.CENTER
            background = Ui.cardBg(act, Ui.SURFACE, 22)
            setPadding(0, Ui.dp(act, 24), 0, Ui.dp(act, 24))
            visibility = View.GONE
        }
        appsEmptyViewRef = emptyTv
        root.addView(emptyTv, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))

        val adapter = AppsAdapter()
        val isLandApps = resources.configuration.orientation == android.content.res.Configuration.ORIENTATION_LANDSCAPE
        val recycler = RecyclerView(act).apply {
            layoutManager = if (isLandApps) androidx.recyclerview.widget.GridLayoutManager(act, 2) else LinearLayoutManager(act)
            this.adapter = adapter
            itemAnimator = null
            setHasFixedSize(false)
            if (isLandApps) {
                addItemDecoration(object : RecyclerView.ItemDecoration() {
                    override fun getItemOffsets(outRect: android.graphics.Rect, view: View, parent: RecyclerView, state: RecyclerView.State) {
                        val spanIdx = (view.layoutParams as? androidx.recyclerview.widget.GridLayoutManager.LayoutParams)?.spanIndex ?: 0
                        val halfGap = Ui.dp(act, 5)
                        outRect.set(if (spanIdx == 0) 0 else halfGap, 0, if (spanIdx == 1) 0 else halfGap, Ui.dp(act, 8))
                    }
                })
            }
            isVerticalScrollBarEnabled = false
            clipToPadding = false
            setPadding(0, 0, 0, Ui.dp(act, 108))
        }
        appsAdapterRef = adapter
        appsRecyclerRef = recycler
        val appsAlphaMask = FadeEdgeFrameLayout(act).apply {
            val maxTop = Ui.dpf(act, 21f)
            val rampPx = Ui.dpf(act, 24f)
            topFadePx = 0f
            bottomFadePx = 0f
            addView(recycler, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))
            recycler.addOnScrollListener(object : RecyclerView.OnScrollListener() {
                override fun onScrolled(rv: RecyclerView, dx: Int, dy: Int) {
                    val off = rv.computeVerticalScrollOffset()
                    topFadePx = ((off / rampPx).coerceIn(0f, 1f)) * maxTop
                }
            })
        }
        root.addView(appsAlphaMask, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f))

        populateAppsList()
        preloadAppIcons(allApps.map { it.second })

        val appCtx = applicationContext
        Thread {
            val map = try {
                HistoryStore.appTodayStatsMap(appCtx)
            } catch (_: Throwable) {
                emptyMap<String, AppTodayStats>()
            }
            runOnUiThread {
                if (isFinishing || isDestroyed) return@runOnUiThread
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

        setPageView(APPS_TAB, root)
    }

    private fun populateAppsList() {
        val act = this
        val adapter = appsAdapterRef ?: return
        val emptyTv = appsEmptyViewRef
        val recycler = appsRecyclerRef

        val q = searchQuery.trim().lowercase()
        val filtered = allApps
            .filter { appsFilter != 1 || selectedPackages.contains(it.second) }
            .filter { q.isEmpty() || it.first.lowercase().contains(q) || it.second.lowercase().contains(q) }
            .let { list ->
                if (appsFilter == 2) {
                    list.filter { (_, pkg) ->
                        val st = appsTodayMap[pkg]
                        st != null && (maxOf(st.blocks, st.denials) > 0 || st.passMinutes > 0)
                    }.sortedWith(
                        compareByDescending<Pair<String, String>> { (_, pkg) ->
                            val st = appsTodayMap[pkg] ?: return@compareByDescending 0
                            maxOf(st.blocks, st.denials) * 10 + st.passMinutes
                        }.thenBy { it.first.lowercase() }
                    )
                } else {
                    val sortNowMs = System.currentTimeMillis()
                    list.sortedWith(
                        compareByDescending<Pair<String, String>> { (_, pkg) ->
                            selectedPackages.contains(pkg) && Prefs.getExpiry(act, pkg) > sortNowMs
                        }.thenByDescending { (_, pkg) ->
                            if (!selectedPackages.contains(pkg)) 0
                            else {
                                val st = appsTodayMap[pkg]
                                if (st != null && (maxOf(st.blocks, st.denials) > 0 || st.passMinutes > 0)) 1 else 0
                            }
                        }.thenByDescending { selectedPackages.contains(it.second) }
                            .thenBy { it.first.lowercase() }
                    )
                }
            }

        if (filtered.isEmpty()) {
            adapter.submitList(emptyList())
            emptyTv?.text = if (appsFilter == 2 && q.isEmpty()) "No tempted apps recorded today." else "No apps match."
            emptyTv?.visibility = View.VISIBLE
            recycler?.visibility = View.GONE
            return
        }

        emptyTv?.visibility = View.GONE
        recycler?.visibility = View.VISIBLE
        val nowMs = System.currentTimeMillis()
        val isLandApps = resources.configuration.orientation == android.content.res.Configuration.ORIENTATION_LANDSCAPE
        val lastIdx = filtered.lastIndex
        val rows = filtered.mapIndexed { idx, (label, pkg) ->
            val isProtected = selectedPackages.contains(pkg)
            val expMs = if (isProtected) Prefs.getExpiry(act, pkg) else 0L
            val todaySt = if (isProtected) appsTodayMap[pkg] else null
            val (subText, subColor) = if (isProtected) {
                val heldToday = if (todaySt != null) maxOf(todaySt.blocks, todaySt.denials) else 0
                val allowedToday = todaySt?.passMinutes ?: 0
                when {
                    expMs > nowMs -> "Open \u00B7 ${Ui.formatClock(expMs - nowMs)} left" to Ui.SAGE
                    heldToday > 0 && allowedToday == 0 -> "$heldToday held today" to Ui.SAGE
                    heldToday > 0 || allowedToday > 0 -> "$heldToday held \u00B7 ${Ui.formatDuration(allowedToday)} allowed" to Ui.MUTED
                    else -> "Protected" to Ui.DIM
                }
            } else {
                "" to Ui.DIM
            }
            val posKind = when {
                isLandApps || filtered.size == 1 -> 3
                idx == 0 -> 1
                idx == lastIdx -> 2
                else -> 0
            }
            AppRowItem(pkg, label, isProtected, subText, subColor, posKind, isOpen = isProtected && expMs > nowMs)
        }
        adapter.submitList(rows)
    }

    private fun persistBlockedApps() {
        Prefs.setBlockedPackages(this, selectedPackages)
        appsCountLabelRef?.text = "${selectedPackages.size} protected"
        pageBuiltSigs[APPS_TAB] = computeTabSig(APPS_TAB)
    }

    private fun sceneLabelFor(isFlow: Boolean, sceneKey: String): String {
        return if (isFlow) {
            FlowSceneStyle.values().firstOrNull { it.key == sceneKey }?.label ?: FlowSceneStyle.GUILLOCHE.label
        } else {
            SessionScenePrefs.fromKey(sceneKey).label
        }
    }

    private fun sceneTintFor(isFlow: Boolean, sceneKey: String): Int {
        return if (isFlow) {
            if (Ui.isLight) Color.parseColor("#DFE7D4") else Color.parseColor("#182319")
        } else {
            when (SessionScenePrefs.fromKey(sceneKey)) {
                SessionSceneStyle.ORBITS -> if (Ui.isLight) Color.parseColor("#E2E6DA") else Color.parseColor("#1A211B")
                SessionSceneStyle.CONTOUR -> if (Ui.isLight) Color.parseColor("#DCE6D3") else Color.parseColor("#152217")
                else -> if (Ui.isLight) Color.parseColor("#E5E9DF") else Color.parseColor("#161D17")
            }
        }
    }

    private fun showPresetEditorDialog(existing: SessionTemplate?, isFlow: Boolean, onSaved: () -> Unit) {
        val act = this
        val hasCustom = Prefs.soundCustomUri(act).isNotBlank()
        var draftScene = existing?.sceneStyle ?: if (isFlow) FlowSceneStyle.GUILLOCHE.key else SessionSceneStyle.MIST.key
        var draftSound = existing?.soundKey ?: SessionSound.OFF
        var draftStrict = existing?.strictMode ?: false
        var draftHorizon = existing?.softHorizonMin ?: 0
        if (draftSound == SessionSound.CUSTOM && !hasCustom) draftSound = SessionSound.OFF

        val dialog = Dialog(act)
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE)
        dialog.window?.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))

        val card = LinearLayout(act).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = View.LAYOUT_DIRECTION_LTR
            background = Ui.cardBg(act, Ui.BG, 24, Ui.LINE_STRONG)
            setPadding(Ui.dp(act, 20), Ui.dp(act, 18), Ui.dp(act, 20), Ui.dp(act, 18))
        }

        card.addView(LinearLayout(act).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            addView(
                Ui.capsLabel(
                    act,
                    "${if (existing != null) "Edit" else "New"} ${if (isFlow) "Flow" else "Countdown"} Preset",
                    Ui.SAGE
                ),
                LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            )
            addView(Ui.circleIconButton(act, IconKind.CLOSE, 34, 15) { dialog.dismiss() })
        })

        card.addView(TextView(act).apply {
            text = "Preset name"
            typeface = Ui.SANS_MEDIUM
            textSize = 11.5f
            setTextColor(Ui.MUTED)
            setPadding(0, Ui.dp(act, 12), 0, Ui.dp(act, 5))
        })

        val nameInput = EditText(act).apply {
            hint = if (isFlow) "e.g. Writing Flow" else "e.g. Deep Study"
            setText(existing?.name ?: "")
            setSelection(text.length)
            setHintTextColor(Ui.DIM)
            setTextColor(Ui.TEXT)
            typeface = Ui.SANS
            textSize = 14f
            isSingleLine = true
            background = Ui.roundRect(Ui.SURFACE_2, Ui.dpf(act, 14f), Ui.LINE_STRONG, Ui.dp(act, 1).coerceAtLeast(1))
            setPadding(Ui.dp(act, 14), Ui.dp(act, 11), Ui.dp(act, 14), Ui.dp(act, 11))
        }
        card.addView(nameInput, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))

        var draftMinutes = existing?.minutes?.coerceIn(1, 600) ?: 45
        val minutesInput = EditText(act).apply {
            inputType = InputType.TYPE_CLASS_NUMBER
            setText(draftMinutes.toString())
            setTextColor(Ui.TEXT)
            typeface = Ui.SANS_MEDIUM
            textSize = 14f
            gravity = Gravity.CENTER
            isSingleLine = true
            background = Ui.roundRect(Ui.SURFACE_2, Ui.dpf(act, 14f), Ui.LINE_STRONG, Ui.dp(act, 1).coerceAtLeast(1))
            setPadding(Ui.dp(act, 10), Ui.dp(act, 9), Ui.dp(act, 10), Ui.dp(act, 9))
        }

        if (isFlow) {
            card.addView(TextView(act).apply {
                text = "Flow mode has no time limit \u2014 it counts up from 00:00."
                typeface = Ui.SANS
                textSize = 11.5f
                setTextColor(Ui.MUTED)
                background = Ui.roundRect(Ui.SURFACE_2, Ui.dpf(act, 14f), Ui.LINE, Ui.dp(act, 1).coerceAtLeast(1))
                setPadding(Ui.dp(act, 12), Ui.dp(act, 10), Ui.dp(act, 12), Ui.dp(act, 10))
                layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                    topMargin = Ui.dp(act, 14)
                }
            })
        } else {
            val durPreview = Ui.noBreak(TextView(act).apply {
                text = Ui.formatDuration(draftMinutes)
                typeface = Ui.SERIF
                textSize = 19f
                setTextColor(Ui.SAGE)
            })
            var syncing = false
            val slider = SeekBar(act).apply {
                max = 35 // 5..180 in steps of 5
                progress = ((draftMinutes.coerceIn(5, 180) - 5) / 5)
                progressDrawable = Ui.roundRect(if (Ui.isLight) Ui.RING_TRACK else Color.parseColor("#232A20"), Ui.dpf(act, 4f))
                thumb = GradientDrawable().apply {
                    shape = GradientDrawable.OVAL
                    setSize(Ui.dp(act, 20), Ui.dp(act, 20))
                    setColor(Ui.CREAM)
                    setStroke(Ui.dp(act, 2), Ui.SAGE)
                }
                splitTrack = false
                setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                    override fun onProgressChanged(sb: SeekBar?, p: Int, fromUser: Boolean) {
                        if (!fromUser || syncing) return
                        syncing = true
                        draftMinutes = (5 + p * 5).coerceIn(1, 600)
                        minutesInput.setText(draftMinutes.toString())
                        minutesInput.setSelection(minutesInput.text.length)
                        durPreview.text = Ui.formatDuration(draftMinutes)
                        syncing = false
                    }
                    override fun onStartTrackingTouch(sb: SeekBar?) {}
                    override fun onStopTrackingTouch(sb: SeekBar?) {}
                })
            }
            minutesInput.addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
                override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                    if (syncing) return
                    val typed = s?.toString()?.trim()?.toIntOrNull() ?: return
                    if (typed in 1..600) {
                        syncing = true
                        draftMinutes = typed
                        slider.progress = ((typed.coerceIn(5, 180) - 5) / 5)
                        durPreview.text = Ui.formatDuration(typed)
                        syncing = false
                    }
                }
                override fun afterTextChanged(s: Editable?) {}
            })

            card.addView(LinearLayout(act).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(0, Ui.dp(act, 14), 0, Ui.dp(act, 6))
                addView(TextView(act).apply {
                    text = "Duration (1\u2013600 min)"
                    typeface = Ui.SANS_MEDIUM
                    textSize = 11.5f
                    setTextColor(Ui.MUTED)
                }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
                addView(durPreview)
            })
            card.addView(LinearLayout(act).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                addView(minutesInput, LinearLayout.LayoutParams(Ui.dp(act, 82), LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                    marginEnd = Ui.dp(act, 10)
                })
                addView(slider, LinearLayout.LayoutParams(0, Ui.dp(act, 30), 1f))
            })
        }

        // اختيار الخلفية المناسبة للوضع.
        card.addView(TextView(act).apply {
            text = "Background scene"
            typeface = Ui.SANS_MEDIUM
            textSize = 11.5f
            setTextColor(Ui.MUTED)
            setPadding(0, Ui.dp(act, 14), 0, Ui.dp(act, 6))
        })
        val sceneOptions = if (isFlow) {
            listOf(FlowSceneStyle.GUILLOCHE.key to FlowSceneStyle.GUILLOCHE.label, FlowSceneStyle.RESONANCE.key to FlowSceneStyle.RESONANCE.label)
        } else {
            listOf(
                SessionSceneStyle.MIST.key to SessionSceneStyle.MIST.label,
                SessionSceneStyle.ORBITS.key to SessionSceneStyle.ORBITS.label,
                SessionSceneStyle.CONTOUR.key to SessionSceneStyle.CONTOUR.label
            )
        }
        if (sceneOptions.none { it.first == draftScene }) {
            draftScene = if (!isFlow) SessionScenePrefs.fromKey(draftScene).key else sceneOptions.first().first
        }
        val sceneWrap = WrapLayout(act, Ui.dp(act, 7), Ui.dp(act, 7))
        val sceneChips = ArrayList<Pair<String, TextView>>()
        fun styleSceneChips() {
            sceneChips.forEach { (key, tv) ->
                val active = key == draftScene
                tv.background = Ui.roundRect(
                    if (active) Ui.CTA_BG else Ui.SURFACE_2,
                    Ui.dpf(act, 99f),
                    if (active) Ui.CTA_BG else Ui.LINE_STRONG,
                    Ui.dp(act, 1).coerceAtLeast(1)
                )
                tv.setTextColor(if (active) Ui.CTA_FG else Ui.TEXT)
            }
        }
        sceneOptions.forEach { (key, label) ->
            val tv = Ui.noBreak(TextView(act).apply {
                text = label
                typeface = Ui.SANS_MEDIUM
                textSize = 12.5f
                setPadding(Ui.dp(act, 14), Ui.dp(act, 8), Ui.dp(act, 14), Ui.dp(act, 8))
                isClickable = true
                setOnClickListener {
                    IconAnim.tapBounce(this)
                    draftScene = key
                    styleSceneChips()
                }
            })
            sceneChips.add(key to tv)
            sceneWrap.addView(tv)
        }
        styleSceneChips()
        card.addView(sceneWrap)

        // اختيار الصوت المحيطي.
        card.addView(TextView(act).apply {
            text = "Ambient sound"
            typeface = Ui.SANS_MEDIUM
            textSize = 11.5f
            setTextColor(Ui.MUTED)
            setPadding(0, Ui.dp(act, 14), 0, Ui.dp(act, 6))
        })
        val soundOptions = ArrayList<Pair<String, String>>().apply {
            add(SessionSound.OFF to "Off")
            add(SessionSound.RAIN to "Rain")
            add(SessionSound.MORNING to "Morning")
            if (hasCustom) add(SessionSound.CUSTOM to SessionSound.label(act, SessionSound.CUSTOM))
        }
        val soundWrap = WrapLayout(act, Ui.dp(act, 7), Ui.dp(act, 7))
        val soundChips = ArrayList<Pair<String, TextView>>()
        fun styleSoundChips() {
            soundChips.forEach { (key, tv) ->
                val active = key == draftSound
                tv.background = Ui.roundRect(
                    if (active) Ui.CTA_BG else Ui.SURFACE_2,
                    Ui.dpf(act, 99f),
                    if (active) Ui.CTA_BG else Ui.LINE_STRONG,
                    Ui.dp(act, 1).coerceAtLeast(1)
                )
                tv.setTextColor(if (active) Ui.CTA_FG else Ui.TEXT)
            }
        }
        soundOptions.forEach { (key, label) ->
            val tv = Ui.noBreak(TextView(act).apply {
                text = label
                typeface = Ui.SANS_MEDIUM
                textSize = 12.5f
                setPadding(Ui.dp(act, 14), Ui.dp(act, 8), Ui.dp(act, 14), Ui.dp(act, 8))
                isClickable = true
                setOnClickListener {
                    IconAnim.tapBounce(this)
                    draftSound = key
                    styleSoundChips()
                }
            })
            soundChips.add(key to tv)
            soundWrap.addView(tv)
        }
        styleSoundChips()
        card.addView(soundWrap)

        card.addView(LinearLayout(act).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
            setPadding(0, Ui.dp(act, 14), 0, 0)
            addView(LinearLayout(act).apply {
                orientation = LinearLayout.VERTICAL
                addView(Ui.noBreak(TextView(act).apply { text = "Strict block"; typeface = Ui.SANS_MEDIUM; textSize = 12.5f; setTextColor(Ui.TEXT) }))
                addView(TextView(act).apply { text = "Max 1 pause · code required to exit early"; typeface = Ui.SANS; textSize = 11f; setTextColor(Ui.MUTED) })
            }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
            addView(Ui.toggleSwitch(act, draftStrict) { draftStrict = it })
        })

        if (isFlow) {
            card.addView(TextView(act).apply {
                text = "Soft horizon (gentle pulse, never stops Flow)"
                typeface = Ui.SANS_MEDIUM; textSize = 11.5f; setTextColor(Ui.MUTED)
                setPadding(0, Ui.dp(act, 12), 0, Ui.dp(act, 6))
            })
            val hWrap = LinearLayout(act).apply { orientation = LinearLayout.HORIZONTAL }
            val hChips = ArrayList<Pair<Int, TextView>>()
            fun styleH() {
                hChips.forEach { (m, tv) ->
                    val on = draftHorizon == m
                    tv.background = Ui.roundRect(if (on) Ui.CTA_BG else Ui.SURFACE_2, Ui.dpf(act, 99f), if (on) Ui.CTA_BG else Ui.LINE_STRONG, Ui.dp(act, 1).coerceAtLeast(1))
                    tv.setTextColor(if (on) Ui.CTA_FG else Ui.TEXT)
                }
            }
            listOf(0 to "Off", 45 to "45m", 90 to "90m").forEach { (m, lbl) ->
                val tv = Ui.noBreak(TextView(act).apply {
                    text = lbl; typeface = Ui.SANS_MEDIUM; textSize = 12f
                    setPadding(Ui.dp(act, 13), Ui.dp(act, 7), Ui.dp(act, 13), Ui.dp(act, 7))
                    isClickable = true
                    setOnClickListener { draftHorizon = m; styleH() }
                })
                hChips.add(m to tv)
                hWrap.addView(tv, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { marginEnd = Ui.dp(act, 7) })
            }
            styleH()
            card.addView(hWrap)
        }

        card.addView(
            Ui.creamButton(act, "Save Preset") {
                val label = nameInput.text.toString().trim()
                if (label.isEmpty()) {
                    Toast.makeText(act, "Enter a preset name", Toast.LENGTH_SHORT).show()
                    return@creamButton
                }
                val finalMin = if (isFlow) {
                    25
                } else {
                    val typed = minutesInput.text.toString().trim().toIntOrNull()
                    if (typed == null || typed !in 1..600) {
                        Toast.makeText(act, "Enter minutes from 1 to 600", Toast.LENGTH_SHORT).show()
                        return@creamButton
                    }
                    typed
                }
                val current = Prefs.getTemplates(act).toMutableList()
                val savedId = if (existing != null) {
                    val idx = current.indexOfFirst { it.id == existing.id }
                    val updated = SessionTemplate(
                        id = existing.id,
                        name = label,
                        minutes = finalMin,
                        sceneStyle = draftScene,
                        soundKey = draftSound,
                        task = "",
                        isFlow = isFlow,
                        strictMode = draftStrict,
                        softHorizonMin = if (isFlow) draftHorizon else 0
                    )
                    if (idx >= 0) current[idx] = updated else current.add(updated)
                    existing.id
                } else {
                    val sameModeCount = current.count { it.isFlow == isFlow }
                    if (sameModeCount >= 8) {
                        Toast.makeText(act, "Up to 8 presets per mode. Edit or delete one first.", Toast.LENGTH_SHORT).show()
                        return@creamButton
                    }
                    val newId = "tpl_${System.currentTimeMillis()}"
                    current.add(
                        SessionTemplate(
                            id = newId,
                            name = label,
                            minutes = finalMin,
                            sceneStyle = draftScene,
                            soundKey = draftSound,
                            task = "",
                            isFlow = isFlow,
                            strictMode = draftStrict,
                            softHorizonMin = if (isFlow) draftHorizon else 0
                        )
                    )
                    newId
                }
                Prefs.saveTemplates(act, current)
                if (isFlow) {
                    selectedFlowPresetId = savedId
                } else {
                    selectedCountdownPresetId = savedId
                }
                Prefs.setLastPresetId(act, isFlow, savedId)
                dialog.dismiss()
                onSaved()
            },
            LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, Ui.dp(act, 52)).apply {
                topMargin = Ui.dp(act, 18)
            }
        )

        if (existing != null) {
            card.addView(
                Ui.pillAction(act, "Delete Preset", Ui.ERROR_BG, Ui.RED, Ui.ERROR_LINE) {
                    val remaining = Prefs.getTemplates(act).filterNot { it.id == existing.id }
                    Prefs.saveTemplates(act, remaining)
                    if (isFlow && selectedFlowPresetId == existing.id) {
                        selectedFlowPresetId = null
                        Prefs.setLastPresetId(act, true, null)
                    }
                    if (!isFlow && selectedCountdownPresetId == existing.id) {
                        selectedCountdownPresetId = null
                        Prefs.setLastPresetId(act, false, null)
                    }
                    dialog.dismiss()
                    onSaved()
                },
                LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, Ui.dp(act, 44)).apply {
                    topMargin = Ui.dp(act, 10)
                }
            )
        }

        val scroller = ScrollView(act).apply {
            isVerticalScrollBarEnabled = false
            addView(card)
        }
        val frame = FrameLayout(act).apply {
            setPadding(Ui.dp(act, 14), 0, Ui.dp(act, 14), 0)
            addView(scroller, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT))
        }
        dialog.setContentView(frame)
        dialog.show()
        trackDialog(dialog)
        Ui.applyDialogSafeArea(act, dialog, frame, scroller, 14, 12)
        Ui.animateDialogIn(card)
    }

    private fun focusEndLabel(minutes: Int): String {
        val base = "Ends around ${Ui.formatEndTime(minutes * 60_000L)}"
        val focusToday = Prefs.focusMinutesToday(this)
        val goalMin = Prefs.dailyGoalMinutes(this).let { if (it <= 0) 120 else it }
        return if (focusToday < goalMin && focusToday + minutes >= goalMin) {
            "$base \u00B7 reaches ${Ui.formatDuration(goalMin)} goal"
        } else {
            base
        }
    }

    private fun renderFocusTab() {
        val act = this
        val isLand = resources.configuration.orientation == android.content.res.Configuration.ORIENTATION_LANDSCAPE
        val padH = Ui.dimenPx(act, R.dimen.screen_pad_h)
        val pendingBreak = Prefs.pendingBreakPlan(act) != null
        val breakLive = Prefs.isBreakActive(act)
        val sessionLive = Prefs.isSessionActive(act) || Prefs.isSessionPaused(act) || breakLive || pendingBreak ||
            Prefs.isFlowActive(act) || Prefs.isFlowPaused(act)

        val titleTv = Ui.singleLineEllipsize(TextView(act).apply {
            text = "Focus"; typeface = Ui.SERIF; textSize = if (isLand) 24f else 29f; setTextColor(Ui.TEXT)
        })
        val subtitleTv = TextView(act).apply {
            text = "Write your task, pick a preset, then start."
            typeface = Ui.SANS; textSize = if (isLand) 12f else 13.5f; setTextColor(Ui.MUTED)
            setPadding(0, Ui.dp(act, 2), 0, 0)
        }

        val modeWrap = LinearLayout(act).apply {
            orientation = LinearLayout.HORIZONTAL
            background = Ui.roundRect(Ui.SURFACE, Ui.dpf(act, 99f), Ui.LINE, Ui.hairlinePx(act))
            setPadding(Ui.dp(act, 3), Ui.dp(act, 3), Ui.dp(act, 3), Ui.dp(act, 3))
        }
        val countSeg = Ui.noBreak(TextView(act).apply {
            text = "Countdown"; typeface = Ui.SANS_MEDIUM; textSize = 12.5f
            setPadding(Ui.dp(act, 16), Ui.dp(act, 7), Ui.dp(act, 16), Ui.dp(act, 7)); isClickable = true
        })
        val flowSeg = Ui.noBreak(TextView(act).apply {
            text = "Flow \u221E"; typeface = Ui.SANS_MEDIUM; textSize = 12.5f
            setPadding(Ui.dp(act, 16), Ui.dp(act, 7), Ui.dp(act, 16), Ui.dp(act, 7)); isClickable = true
        })
        modeWrap.addView(countSeg); modeWrap.addView(flowSeg)
        val modeRow = LinearLayout(act).apply {
            orientation = LinearLayout.HORIZONTAL; addView(modeWrap)
            if (sessionLive) visibility = View.GONE
        }

        Prefs.consumeTomorrowPriorityIfDue(act)

        val taskField = if (!sessionLive) {
            EditText(act).apply {
                hint = "Working on (optional)..."; setHintTextColor(Ui.DIM); setTextColor(Ui.TEXT)
                typeface = Ui.SANS; textSize = 14f; isSingleLine = true
                setText(Prefs.continueTask(act)); setSelection(text.length)
                background = Ui.roundRect(Ui.SURFACE_2, Ui.dpf(act, 16f), Ui.LINE_STRONG, Ui.hairlinePx(act))
                setPadding(Ui.dp(act, 14), Ui.dp(act, 10), Ui.dp(act, 14), Ui.dp(act, 10))
                addTextChangedListener(object : TextWatcher {
                    override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
                    override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) { Prefs.setContinueTask(act, s?.toString() ?: "") }
                    override fun afterTextChanged(s: Editable?) {}
                })
            }
        } else null

        val cueLineTv = if (taskField != null && Prefs.activeCueLine(act).isNotBlank()) {
            Ui.noBreak(TextView(act).apply {
                text = Prefs.activeCueLine(act); typeface = Ui.SANS_MEDIUM; textSize = 11.5f; setTextColor(Ui.SAGE)
                setPadding(Ui.dp(act, 4), Ui.dp(act, 5), 0, 0)
            })
        } else null

        val calHintTv = if (taskField != null) {
            Ui.noBreak(TextView(act).apply {
                typeface = Ui.MONO; textSize = 9.5f; setTextColor(Ui.ALLOW); visibility = View.GONE
                setPadding(Ui.dp(act, 4), Ui.dp(act, 4), 0, 0)
            })
        } else null

        val recentRow = LinearLayout(act).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        val recentScroll = HorizontalScrollView(act).apply {
            isHorizontalScrollBarEnabled = false; visibility = View.GONE; addView(recentRow)
            setOnTouchListener { v, _ -> if (canScrollHorizontally(1) || canScrollHorizontally(-1)) v.parent?.requestDisallowInterceptTouchEvent(true); false }
        }

        if (taskField != null) {
            fun refreshCal(raw: String) {
                val cal = HistoryStore.taskCalibration(act, raw)
                if (cal != null && cal.first != cal.second) {
                    calHintTv?.text = "Past runs: planned ${cal.first}m \u00B7 actual ${cal.second}m"
                    calHintTv?.visibility = View.VISIBLE
                } else calHintTv?.visibility = View.GONE
            }
            refreshCal(taskField.text.toString())
            var hasRecentChips = false
            fun syncRecentVis() { recentScroll.visibility = if (hasRecentChips && taskField.text.isNullOrBlank()) View.VISIBLE else View.GONE }
            taskField.addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
                override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) { refreshCal(s?.toString() ?: ""); syncRecentVis() }
                override fun afterTextChanged(s: Editable?) {}
            })
            val fTok = ++focusLoadToken
            val appCtx = applicationContext
            Thread {
                val seen = HashSet<String>(); val recent = ArrayList<String>(3)
                val all = try { HistoryStore.allSessions(appCtx) } catch (_: Throwable) { emptyList() }
                for (s in all) {
                    val clean = s.task.trim()
                    if (clean.isEmpty()) continue
                    if (seen.add(clean.lowercase(Locale.ROOT))) { if (!s.taskDone) recent.add(clean); if (recent.size >= 3) break }
                }
                runOnUiThread {
                    if (isFinishing || isDestroyed || fTok != focusLoadToken) return@runOnUiThread
                    recentRow.removeAllViews()
                    recent.forEachIndexed { rIdx, task ->
                        recentRow.addView(Ui.noBreak(TextView(act).apply {
                            text = task; typeface = Ui.SANS_MEDIUM; textSize = 11.5f; setTextColor(Ui.MUTED)
                            Ui.applySmartDirection(this, task)
                            background = Ui.rippleRect(act, Ui.SURFACE, 99f, Ui.LINE_STRONG, Ui.hairlinePx(act))
                            setPadding(Ui.dp(act, 12), Ui.dp(act, 6), Ui.dp(act, 12), Ui.dp(act, 6)); isClickable = true; isFocusable = true
                            setOnClickListener { IconAnim.tapBounce(this); taskField.setText(task); taskField.setSelection(taskField.text.length) }
                        }), LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { if (rIdx < recent.lastIndex) marginEnd = Ui.dp(act, 7) })
                    }
                    hasRecentChips = recent.isNotEmpty(); syncRecentVis()
                }
            }.start()
        }

        val heroCard = LinearLayout(act).apply {
            orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL
            setPadding(Ui.dp(act, 16), Ui.dp(act, if (isLand) 12 else 15), Ui.dp(act, 16), Ui.dp(act, if (isLand) 12 else 15))
        }
        val heroCaps = Ui.capsLabel(act, "Selected Preset", Ui.SAGE, 9.5f)
        val heroTv = Ui.noBreak(TextView(act).apply {
            typeface = Ui.SERIF; textSize = if (isLand) 38f else 46f; setTextColor(Ui.TEXT); gravity = Gravity.CENTER
            setPadding(0, Ui.dp(act, 4), 0, Ui.dp(act, 2))
        })
        val endsTv = Ui.singleLineEllipsize(TextView(act).apply { typeface = Ui.SANS; textSize = 12f; setTextColor(Ui.MUTED); gravity = Gravity.CENTER })
        val pillsRow = WrapLayout(act, Ui.dp(act, 7), Ui.dp(act, 7)).apply { setPadding(0, Ui.dp(act, 10), 0, 0) }
        heroCard.addView(heroCaps); heroCard.addView(heroTv); heroCard.addView(endsTv); heroCard.addView(pillsRow)

        lateinit var refreshFocusUi: () -> Unit
        val presetsHeading = Ui.capsLabel(act, "Countdown Presets", Ui.MUTED, 9.5f)
        val newPresetBtn = Ui.pillAction(act, "+ New preset", Ui.SAGE_SOFT, Ui.SAGE, Ui.SAGE_BORDER) {
            showPresetEditorDialog(existing = null, isFlow = focusModeFlow) { refreshFocusUi() }
        }
        val presetsHeaderRow = LinearLayout(act).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; setPadding(0, 0, 0, Ui.dp(act, 10))
            addView(presetsHeading, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)); addView(newPresetBtn)
        }
        val presetsHolder = LinearLayout(act).apply { orientation = LinearLayout.VERTICAL }

        val startCtaLabel = when {
            pendingBreak -> "Session complete \u00B7 Break"
            breakLive -> "Open Break"
            sessionLive -> "Open Active Session"
            focusModeFlow -> "Start Flow Session"
            else -> "Start Focus Session"
        }
        val startBtn = Ui.creamButton(act, startCtaLabel, IconKind.PLAY) {
            if (sessionLive) { Ui.openSmooth(act, Intent(act, SessionActivity::class.java)); return@creamButton }
            val list = Prefs.getTemplates(act).filter { it.isFlow == focusModeFlow }
            val selId = if (focusModeFlow) selectedFlowPresetId else selectedCountdownPresetId
            val sel = list.firstOrNull { it.id == selId }
            if (sel == null) {
                Toast.makeText(act, "Create or select a preset first", Toast.LENGTH_SHORT).show()
                showPresetEditorDialog(existing = null, isFlow = focusModeFlow) { renderFocusTab() }
                return@creamButton
            }
            Prefs.setSessionStrict(act, sel.strictMode)
            if (focusModeFlow) { FlowScenePrefs.set(act, FlowScenePrefs.fromKey(sel.sceneStyle)); Prefs.setFlowHorizonMin(act, sel.softHorizonMin) }
            else { SessionScenePrefs.set(act, SessionScenePrefs.fromKey(sel.sceneStyle)) }
            Prefs.setSessionSound(act, if (sel.soundKey == SessionSound.CUSTOM && Prefs.soundCustomUri(act).isBlank()) SessionSound.OFF else sel.soundKey)
            val task = taskField?.text?.toString() ?: Prefs.continueTask(act)
            Ui.openSmooth(act, Intent(act, SessionActivity::class.java).apply {
                if (focusModeFlow) putExtra(SessionActivity.EXTRA_START_FLOW, true) else putExtra(SessionActivity.EXTRA_START_MINUTES, sel.minutes)
                putExtra(SessionActivity.EXTRA_START_TASK, task)
            })
        }
        val startBtnText = startBtn.getChildAt(1) as? TextView

        fun metaPill(label: String): TextView = Ui.noBreak(TextView(act).apply {
            text = label; typeface = Ui.SANS_MEDIUM; textSize = 11f; setTextColor(Ui.TEXT)
            background = Ui.roundRect(Ui.SURFACE_2, Ui.dpf(act, 99f), Ui.LINE_STRONG, Ui.hairlinePx(act))
            setPadding(Ui.dp(act, 11), Ui.dp(act, 4), Ui.dp(act, 11), Ui.dp(act, 4))
        })

        fun buildPresetChip(tpl: SessionTemplate, isSel: Boolean, flow: Boolean, fillWidth: Boolean): LinearLayout {
            val chipText = if (flow) "${tpl.name} \u00B7 ${sceneLabelFor(true, tpl.sceneStyle)}" else "${tpl.name} \u00B7 ${Ui.formatDuration(tpl.minutes)}"
            return LinearLayout(act).apply {
                orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
                background = Ui.roundRect(if (isSel) Ui.CTA_BG else Ui.SURFACE, Ui.dpf(act, if (fillWidth) 16f else 99f), if (isSel) Ui.CTA_BG else Ui.LINE_STRONG, Ui.hairlinePx(act))
                setPadding(Ui.dp(act, 13), Ui.dp(act, if (fillWidth) 11 else 8), Ui.dp(act, 8), Ui.dp(act, if (fillWidth) 11 else 8))
                isClickable = true; isLongClickable = true
                setOnClickListener {
                    IconAnim.tapBounce(this)
                    if (flow) selectedFlowPresetId = tpl.id else selectedCountdownPresetId = tpl.id
                    Prefs.setLastPresetId(act, flow, tpl.id); refreshFocusUi()
                }
                setOnLongClickListener { showPresetEditorDialog(tpl, isFlow = flow) { refreshFocusUi() }; true }
                addView(
                    Ui.singleLineEllipsize(TextView(act).apply { text = chipText; typeface = Ui.SANS_MEDIUM; textSize = 12f; setTextColor(if (isSel) Ui.CTA_FG else Ui.TEXT) }),
                    if (fillWidth) LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                    else LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT)
                )
                addView(Ui.noBreak(TextView(act).apply {
                    text = "Edit"; typeface = Ui.SANS_MEDIUM; textSize = 10f
                    setTextColor(if (isSel) Ui.CTA_FG else Ui.MUTED); alpha = if (isSel) 0.78f else 0.9f
                    background = Ui.roundRect(if (isSel) Color.argb(36, 128, 128, 128) else Ui.SURFACE_2, Ui.dpf(act, 99f))
                    setPadding(Ui.dp(act, 8), Ui.dp(act, 3), Ui.dp(act, 8), Ui.dp(act, 3)); isClickable = true
                    setOnClickListener { showPresetEditorDialog(tpl, isFlow = flow) { refreshFocusUi() } }
                }), LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { marginStart = Ui.dp(act, 7) })
            }
        }

        refreshFocusUi = focusUi@ {
            if (sessionLive) {
                heroCard.background = Ui.cardBg(act, if (Ui.isLight) Ui.SAGE_SOFT else Color.parseColor("#182319"), 16, Ui.SAGE_BORDER)
                val liveStatus = when {
                    pendingBreak -> Triple("SESSION COMPLETE", "Done", "Ready for your break")
                    breakLive -> Triple(if (Prefs.isLongBreak(act)) "LONG BREAK" else "BREAK", Ui.formatClock(Prefs.breakLeftMs(act)), "Apps stay locked during break")
                    Prefs.isFlowActive(act) -> Triple("FLOW ACTIVE", Ui.formatClock(Prefs.flowElapsedMs(act), countUp = true), "Counting up \u00B7 apps locked")
                    Prefs.isFlowPaused(act) -> Triple("FLOW PAUSED", Ui.formatClock(Prefs.flowElapsedMs(act), countUp = true), "Paused \u00B7 tap below to open")
                    Prefs.isSessionActive(act) -> Triple("SESSION ACTIVE", Ui.formatClock(Prefs.sessionLeftMs(act)), "${Ui.formatDuration(Prefs.getSessionMinutes(act))} focus \u00B7 apps locked")
                    else -> Triple("SESSION PAUSED", Ui.formatClock(Prefs.pausedLeftMs(act)), "${Ui.formatDuration(Prefs.getSessionMinutes(act))} focus \u00B7 paused")
                }
                heroCaps.text = liveStatus.first; heroTv.text = liveStatus.second; endsTv.text = liveStatus.third
                pillsRow.visibility = View.GONE; focusEndsRef = null; focusLiveClockRef = if (pendingBreak) null else heroTv
                return@focusUi
            }
            focusLiveClockRef = null
            val flow = focusModeFlow
            val activeBg = Ui.roundRect(Ui.SURFACE_3, Ui.dpf(act, 99f))
            countSeg.background = if (!flow) activeBg else null; countSeg.setTextColor(if (!flow) Ui.TEXT else Ui.MUTED)
            flowSeg.background = if (flow) activeBg else null; flowSeg.setTextColor(if (flow) Ui.TEXT else Ui.MUTED)

            val list = Prefs.getTemplates(act).filter { it.isFlow == flow }
            val currentSelId = if (flow) selectedFlowPresetId else selectedCountdownPresetId
            val sel = list.firstOrNull { it.id == currentSelId }
            if (sel == null) { if (flow) selectedFlowPresetId = null else selectedCountdownPresetId = null; Prefs.setLastPresetId(act, flow, null) }

            presetsHeading.text = if (flow) "Flow Presets" else "Countdown Presets"
            startBtnText?.text = if (flow) "Start Flow Session" else "Start Focus Session"
            pillsRow.removeAllViews()
            if (sel != null) {
                heroCard.background = Ui.cardBg(act, sceneTintFor(flow, sel.sceneStyle), 16, Ui.SAGE_BORDER)
                heroCaps.text = sel.name
                if (flow) { heroTv.text = "\u221E"; endsTv.text = "Counts up from 00:00 \u2014 finish whenever ready"; focusEndsRef = null }
                else { heroTv.text = Ui.formatDuration(sel.minutes); endsTv.text = focusEndLabel(sel.minutes); focusEndsRef = endsTv }
                pillsRow.addView(metaPill("Scene \u00B7 ${sceneLabelFor(flow, sel.sceneStyle)}"))
                pillsRow.addView(metaPill("Sound \u00B7 ${SessionSound.label(act, sel.soundKey)}"))
                pillsRow.visibility = View.VISIBLE
            } else {
                heroCard.background = Ui.cardBg(act, Ui.SURFACE, 16, Ui.LINE_STRONG)
                heroCaps.text = if (flow) "FLOW \u00B7 FREE SESSION" else "SELECTED PRESET"
                heroTv.text = if (flow) "\u221E" else "\u2014"
                endsTv.text = if (list.isEmpty()) "No presets yet \u2014 tap + New preset" else "Tap a preset to load it"
                focusEndsRef = null; pillsRow.visibility = View.GONE
            }

            presetsHolder.removeAllViews()
            if (list.isEmpty()) {
                val emptyBg = GradientDrawable().apply {
                    shape = GradientDrawable.RECTANGLE; cornerRadius = Ui.dpf(act, 16f); setColor(Color.TRANSPARENT)
                    setStroke(Ui.hairlinePx(act), Ui.LINE_STRONG, Ui.dpf(act, 5f), Ui.dpf(act, 4f))
                }
                presetsHolder.addView(TextView(act).apply {
                    text = if (flow) "No flow presets saved yet.\nCreate one with your preferred scene and sound."
                    else "No countdown presets saved yet.\nCreate one with your preferred time, scene, and sound."
                    typeface = Ui.SANS; textSize = 12.5f; setTextColor(Ui.MUTED); gravity = Gravity.CENTER
                    setLineSpacing(Ui.dpf(act, 2f), 1.15f); background = emptyBg
                    setPadding(Ui.dp(act, 16), Ui.dp(act, 18), Ui.dp(act, 16), Ui.dp(act, 18))
                }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))
            } else if (isLand) {
                for (pair in list.chunked(2)) {
                    val gridRow = LinearLayout(act).apply { orientation = LinearLayout.HORIZONTAL }
                    pair.forEachIndexed { cIdx, tpl ->
                        gridRow.addView(buildPresetChip(tpl, sel != null && sel.id == tpl.id, flow, fillWidth = true),
                            LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply { if (cIdx == 0 && pair.size > 1) marginEnd = Ui.dp(act, 8) })
                    }
                    if (pair.size == 1) gridRow.addView(View(act), LinearLayout.LayoutParams(0, 1, 1f))
                    presetsHolder.addView(gridRow, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { bottomMargin = Ui.dp(act, 8) })
                }
            } else {
                val row = LinearLayout(act).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
                val hScroll = HorizontalScrollView(act).apply {
                    isHorizontalScrollBarEnabled = false; addView(row)
                    setOnTouchListener { v, _ -> if (canScrollHorizontally(1) || canScrollHorizontally(-1)) v.parent?.requestDisallowInterceptTouchEvent(true); false }
                }
                list.forEachIndexed { idx, tpl ->
                    row.addView(buildPresetChip(tpl, sel != null && sel.id == tpl.id, flow, fillWidth = false),
                        LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { if (idx < list.lastIndex) marginEnd = Ui.dp(act, 8) })
                }
                presetsHolder.addView(hScroll, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))
            }
        }

        countSeg.setOnClickListener {
            if (!focusModeFlow) return@setOnClickListener
            IconAnim.tapBounce(it); focusModeFlow = false
            heroCard.animate().alpha(0.35f).setDuration(80L).withEndAction { refreshFocusUi(); heroCard.animate().alpha(1f).setDuration(170L).setInterpolator(Ui.SMOOTH_INTERPOLATOR).start() }.start()
        }
        flowSeg.setOnClickListener {
            if (focusModeFlow) return@setOnClickListener
            IconAnim.tapBounce(it); focusModeFlow = true
            heroCard.animate().alpha(0.35f).setDuration(80L).withEndAction { refreshFocusUi(); heroCard.animate().alpha(1f).setDuration(170L).setInterpolator(Ui.SMOOTH_INTERPOLATOR).start() }.start()
        }
        refreshFocusUi()

        if (isLand) {
            val root = LinearLayout(act).apply { orientation = LinearLayout.VERTICAL; layoutDirection = View.LAYOUT_DIRECTION_LTR; setPadding(padH, Ui.dp(act, 10), padH, 0) }
            root.addView(LinearLayout(act).apply {
                orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; setPadding(0, 0, 0, Ui.dp(act, 10))
                addView(LinearLayout(act).apply { orientation = LinearLayout.VERTICAL; addView(titleTv); addView(subtitleTv) }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
                addView(modeRow)
            })
            val leftCol = LinearLayout(act).apply { orientation = LinearLayout.VERTICAL; setPadding(0, 0, 0, Ui.dp(act, 96)) }
            if (taskField != null) leftCol.addView(taskField, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))
            if (cueLineTv != null) leftCol.addView(cueLineTv)
            if (calHintTv != null) leftCol.addView(calHintTv)
            if (taskField != null) leftCol.addView(recentScroll, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { topMargin = Ui.dp(act, 6) })
            leftCol.addView(heroCard, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { topMargin = Ui.dp(act, if (sessionLive) 0 else 10); bottomMargin = Ui.dp(act, 10) })
            leftCol.addView(startBtn, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, Ui.dp(act, 48)))
            val leftScroll = ScrollView(act).apply { isVerticalScrollBarEnabled = false; addView(leftCol) }
            if (sessionLive) {
                root.addView(leftScroll, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f))
            } else {
                val rightCol = LinearLayout(act).apply { orientation = LinearLayout.VERTICAL; setPadding(0, 0, 0, Ui.dp(act, 96)); addView(presetsHeaderRow); addView(presetsHolder) }
                val rightScroll = ScrollView(act).apply { isVerticalScrollBarEnabled = false; addView(rightCol) }
                root.addView(LinearLayout(act).apply {
                    orientation = LinearLayout.HORIZONTAL
                    addView(leftScroll, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 0.48f).apply { marginEnd = Ui.dp(act, 14) })
                    addView(rightScroll, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 0.52f))
                }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f))
            }
            Ui.applyImeBottomPadding(root) { imeVisible -> val vis = if (imeVisible) View.GONE else View.VISIBLE; tabBarWrapRef?.visibility = vis; tabBarScrimRef?.visibility = vis }
            setPageView(FOCUS_TAB, root)
        } else {
            val (scroll, body) = newTabScroll()
            body.addView(titleTv); body.addView(subtitleTv)
            body.addView(modeRow, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { topMargin = Ui.dp(act, 16) })
            if (taskField != null) body.addView(taskField, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { topMargin = Ui.dp(act, 14) })
            if (cueLineTv != null) body.addView(cueLineTv)
            if (calHintTv != null) body.addView(calHintTv)
            if (taskField != null) body.addView(recentScroll, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { topMargin = Ui.dp(act, 9) })
            body.addView(heroCard, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { topMargin = Ui.dp(act, 14); bottomMargin = Ui.dp(act, 12) })
            if (!sessionLive) { body.addView(presetsHeaderRow); body.addView(presetsHolder) }
            body.addView(startBtn, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, Ui.dp(act, 54)).apply { topMargin = Ui.dp(act, 14) })
            setPageView(FOCUS_TAB, scroll)
        }
    }

    private fun accordionCard(
        title: String,
        subtitle: String,
        trailingBadge: View,
        initiallyOpen: Boolean,
        onToggle: (Boolean) -> Unit,
        buildBody: (LinearLayout) -> Unit
    ): LinearLayout {
        val act = this
        var expanded = initiallyOpen
        var heightAnim: android.animation.ValueAnimator? = null
        val card = LinearLayout(act).apply {
            orientation = LinearLayout.VERTICAL
            background = Ui.cardBg(act, Ui.SURFACE, 22)
            clipToOutline = true
        }
        val chevron = VectorIconView(act, IconKind.CHEVRON_RIGHT, Ui.DIM, strokeDp = 2.0f).apply {
            rotation = if (expanded) 90f else 0f
        }
        val body = LinearLayout(act).apply {
            orientation = LinearLayout.VERTICAL
            visibility = if (expanded) View.VISIBLE else View.GONE
            alpha = if (expanded) 1f else 0f
            setPadding(Ui.dp(act, 10), Ui.dp(act, 4), Ui.dp(act, 10), Ui.dp(act, 14))
        }
        val bodyDivider = View(act).apply {
            setBackgroundColor(Ui.LINE)
            visibility = if (expanded) View.VISIBLE else View.GONE
        }
        buildBody(body)

        val head = LinearLayout(act).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            isClickable = true
            isFocusable = true
            setPadding(Ui.dp(act, 16), Ui.dp(act, 15), Ui.dp(act, 16), Ui.dp(act, 15))
            addView(LinearLayout(act).apply {
                orientation = LinearLayout.VERTICAL
                addView(Ui.capsLabel(act, title, Ui.MUTED))
                addView(Ui.singleLineEllipsize(TextView(act).apply {
                    text = subtitle
                    typeface = Ui.SANS
                    textSize = 11.5f
                    setTextColor(Ui.DIM)
                    setPadding(0, Ui.dp(act, 2), 0, 0)
                }))
            }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginEnd = Ui.dp(act, 8)
            })
            addView(trailingBadge, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                marginEnd = Ui.dp(act, 8)
            })
            addView(chevron, LinearLayout.LayoutParams(Ui.dp(act, 16), Ui.dp(act, 16)))
            setOnClickListener {
                IconAnim.tapBounce(this)
                expanded = !expanded
                heightAnim?.cancel()
                chevron.animate().rotation(if (expanded) 90f else 0f).setDuration(240L).setInterpolator(Ui.SMOOTH_INTERPOLATOR).start()
                if (expanded) {
                    val widthSpec = View.MeasureSpec.makeMeasureSpec(card.width.coerceAtLeast(1), View.MeasureSpec.EXACTLY)
                    val heightSpec = View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED)
                    body.visibility = View.VISIBLE
                    bodyDivider.visibility = View.VISIBLE
                    body.measure(widthSpec, heightSpec)
                    val targetH = body.measuredHeight.coerceAtLeast(1)
                    body.layoutParams = body.layoutParams.apply { height = 0 }
                    body.alpha = 0f
                    heightAnim = android.animation.ValueAnimator.ofInt(0, targetH).apply {
                        duration = 280L
                        interpolator = Ui.SMOOTH_INTERPOLATOR
                        addUpdateListener { anim ->
                            val v = anim.animatedValue as Int
                            body.layoutParams = body.layoutParams.apply { height = v }
                            body.alpha = (v.toFloat() / targetH.toFloat()).coerceIn(0f, 1f)
                        }
                        addListener(object : android.animation.AnimatorListenerAdapter() {
                            override fun onAnimationEnd(animation: android.animation.Animator) {
                                if (expanded) {
                                    body.layoutParams = body.layoutParams.apply { height = ViewGroup.LayoutParams.WRAP_CONTENT }
                                    body.alpha = 1f
                                }
                            }
                        })
                        start()
                    }
                } else {
                    val startH = body.height.coerceAtLeast(1)
                    heightAnim = android.animation.ValueAnimator.ofInt(startH, 0).apply {
                        duration = 230L
                        interpolator = Ui.SMOOTH_INTERPOLATOR
                        addUpdateListener { anim ->
                            val v = anim.animatedValue as Int
                            body.layoutParams = body.layoutParams.apply { height = v }
                            body.alpha = (v.toFloat() / startH.toFloat()).coerceIn(0f, 1f)
                        }
                        addListener(object : android.animation.AnimatorListenerAdapter() {
                            override fun onAnimationEnd(animation: android.animation.Animator) {
                                if (!expanded) {
                                    body.visibility = View.GONE
                                    bodyDivider.visibility = View.GONE
                                    body.layoutParams = body.layoutParams.apply { height = ViewGroup.LayoutParams.WRAP_CONTENT }
                                }
                            }
                        })
                        start()
                    }
                }
                onToggle(expanded)
            }
        }

        card.addView(head)
        card.addView(bodyDivider, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, Ui.dp(act, 1).coerceAtLeast(1)))
        card.addView(body)
        return card
    }

    private fun formatTime12h(hour: Int, minute: Int): String = Ui.formatTimeOfDay(hour, minute)

    private fun neutralPillBadge(label: String): TextView {
        val act = this
        return Ui.noBreak(TextView(act).apply {
            text = label
            typeface = Ui.SANS_MEDIUM
            textSize = 11f
            setTextColor(Ui.MUTED)
            background = Ui.roundRect(Ui.SURFACE_2, Ui.dpf(act, 99f), Ui.LINE, Ui.dp(act, 1).coerceAtLeast(1))
            setPadding(Ui.dp(act, 10), Ui.dp(act, 4), Ui.dp(act, 10), Ui.dp(act, 4))
        })
    }

    @Suppress("DEPRECATION")
    private fun renderSettingsTab() {
        val act = this
        val (scroll, body) = newTabScroll()
        settingsScrollRef = scroll
        fun rebuildSettingsPreservingScroll() {
            val savedY = settingsScrollRef?.scrollY ?: 0
            renderSettingsTab()
            settingsScrollRef?.post { settingsScrollRef?.scrollTo(0, savedY) }
        }
        val (permsReady, permsTotal) = permissionsProgress()

        // The page is built into five groups so portrait can show them as five collapsible
        // groups and landscape can show a rail plus a detail pane, with every card preserved.
        val gAppearance = LinearLayout(act).apply { orientation = LinearLayout.VERTICAL }
        val gGatekeeper = LinearLayout(act).apply { orientation = LinearLayout.VERTICAL }
        val gProtection = LinearLayout(act).apply { orientation = LinearLayout.VERTICAL }
        val gSessions = LinearLayout(act).apply { orientation = LinearLayout.VERTICAL }
        val gSystem = LinearLayout(act).apply { orientation = LinearLayout.VERTICAL }

        body.addView(LinearLayout(act).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, 0, 0, Ui.dp(act, 14))
            addView(Ui.singleLineEllipsize(TextView(act).apply {
                text = "Settings"
                typeface = Ui.SERIF
                textSize = 29f
                setTextColor(Ui.TEXT)
            }), LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        })

        // Appearance
        val appearanceCard = LinearLayout(act).apply {
            orientation = LinearLayout.VERTICAL
            background = Ui.cardBg(act, Ui.SURFACE, 22)
            setPadding(Ui.dp(act, 16), Ui.dp(act, 14), Ui.dp(act, 16), Ui.dp(act, 14))
            addView(Ui.capsLabel(act, "Appearance", Ui.MUTED).apply {
                setPadding(0, 0, 0, Ui.dp(act, 10))
            })
        }
        val appearanceWrap = LinearLayout(act).apply {
            orientation = LinearLayout.HORIZONTAL
            background = Ui.roundRect(Ui.SURFACE_2, Ui.dpf(act, 99f), Ui.LINE, Ui.dp(act, 1).coerceAtLeast(1))
            setPadding(Ui.dp(act, 3), Ui.dp(act, 3), Ui.dp(act, 3), Ui.dp(act, 3))
        }
        val modeChoices = listOf("light" to "Light", "dark" to "Dark", "system" to "System")
        modeChoices.forEach { (key, label) ->
            val tv = Ui.noBreak(TextView(act).apply {
                text = label
                typeface = Ui.SANS_MEDIUM
                textSize = 12.5f
                gravity = Gravity.CENTER
                setPadding(Ui.dp(act, 6), Ui.dp(act, 8), Ui.dp(act, 6), Ui.dp(act, 8))
                isClickable = true
                val active = Prefs.themeMode(act) == key
                background = if (active) Ui.roundRect(Ui.SURFACE_3, Ui.dpf(act, 99f)) else null
                setTextColor(if (active) Ui.TEXT else Ui.MUTED)
                setOnClickListener {
                    IconAnim.tapBounce(this)
                    Prefs.setThemeMode(act, key)
                    Ui.applyTheme(act)
                    recreate()
                    if (android.os.Build.VERSION.SDK_INT >= 34) {
                        overrideActivityTransition(OVERRIDE_TRANSITION_OPEN, android.R.anim.fade_in, android.R.anim.fade_out)
                    } else {
                        @Suppress("DEPRECATION")
                        overridePendingTransition(android.R.anim.fade_in, android.R.anim.fade_out)
                    }
                }
            })
            appearanceWrap.addView(tv, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        }
        appearanceCard.addView(appearanceWrap, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))
        appearanceCard.addView(LinearLayout(act).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, Ui.dp(act, 12), 0, 0)
            addView(LinearLayout(act).apply {
                orientation = LinearLayout.VERTICAL
                addView(Ui.noBreak(TextView(act).apply {
                    text = "Keep Focus sessions dark"
                    typeface = Ui.SANS_MEDIUM
                    textSize = 13.5f
                    setTextColor(Ui.TEXT)
                }))
                addView(TextView(act).apply {
                    text = "In light mode, sessions stay paper-light by default."
                    typeface = Ui.SANS
                    textSize = 11.5f
                    setTextColor(Ui.MUTED)
                })
            }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
            addView(Ui.toggleSwitch(act, Prefs.isKeepFocusDarkEnabled(act)) { on ->
                Prefs.setKeepFocusDarkEnabled(act, on)
            })
        })
        appearanceCard.addView(Ui.divider(act, 12))
        val curIconMode = IconThemeSwitcher.current(act)
        appearanceCard.addView(LinearLayout(act).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
            addView(TextView(act).apply { text = "App icon"; typeface = Ui.SANS_MEDIUM; textSize = 12.5f; setTextColor(Ui.TEXT) }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
            AppIconMode.values().forEachIndexed { idx, mode ->
                val active = curIconMode == mode
                addView(Ui.noBreak(TextView(act).apply {
                    text = mode.label; typeface = Ui.SANS_MEDIUM; textSize = 11.5f
                    setTextColor(if (active) Ui.CTA_FG else Ui.MUTED)
                    background = Ui.roundRect(if (active) Ui.CTA_BG else Ui.SURFACE_2, Ui.dpf(act, 99f))
                    setPadding(Ui.dp(act, 10), Ui.dp(act, 5), Ui.dp(act, 10), Ui.dp(act, 5))
                    isClickable = true
                    setOnClickListener {
                        if (curIconMode != mode) {
                            IconAnim.tapBounce(this)
                            IconThemeSwitcher.apply(act, mode)
                            Toast.makeText(act, "App icon: ${mode.label}", Toast.LENGTH_SHORT).show()
                            rebuildSettingsPreservingScroll()
                        }
                    }
                }), LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { if (idx < 2) marginEnd = Ui.dp(act, 5) })
            }
        })
        appearanceCard.addView(Ui.divider(act, 12))
        appearanceCard.addView(LinearLayout(act).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
            addView(TextView(act).apply { text = "Week starts"; typeface = Ui.SANS_MEDIUM; textSize = 12.5f; setTextColor(Ui.TEXT) }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
            val curWs = Prefs.weekStartDay(act)
            listOf(Calendar.SATURDAY to "Sat", Calendar.MONDAY to "Mon", Calendar.SUNDAY to "Sun").forEachIndexed { idx, (dow, lbl) ->
                val active = curWs == dow
                addView(Ui.noBreak(TextView(act).apply {
                    text = lbl; typeface = Ui.SANS_MEDIUM; textSize = 11.5f
                    setTextColor(if (active) Ui.CTA_FG else Ui.MUTED)
                    background = Ui.roundRect(if (active) Ui.CTA_BG else Ui.SURFACE_2, Ui.dpf(act, 99f))
                    setPadding(Ui.dp(act, 10), Ui.dp(act, 5), Ui.dp(act, 10), Ui.dp(act, 5))
                    isClickable = true
                    setOnClickListener {
                        Prefs.setWeekStartDay(act, dow)
                        invalidatePage(STATS_TAB)
                        rebuildSettingsPreservingScroll()
                    }
                }), LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { if (idx < 2) marginEnd = Ui.dp(act, 5) })
            }
        })
        appearanceCard.addView(LinearLayout(act).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
            setPadding(0, Ui.dp(act, 10), 0, 0)
            addView(TextView(act).apply { text = "Clock format"; typeface = Ui.SANS_MEDIUM; textSize = 12.5f; setTextColor(Ui.TEXT) }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
            val is24 = Prefs.is24HourClock(act)
            listOf(false to "12h", true to "24h").forEachIndexed { idx, (v, lbl) ->
                val active = is24 == v
                addView(Ui.noBreak(TextView(act).apply {
                    text = lbl; typeface = Ui.SANS_MEDIUM; textSize = 11.5f
                    setTextColor(if (active) Ui.CTA_FG else Ui.MUTED)
                    background = Ui.roundRect(if (active) Ui.CTA_BG else Ui.SURFACE_2, Ui.dpf(act, 99f))
                    setPadding(Ui.dp(act, 11), Ui.dp(act, 5), Ui.dp(act, 11), Ui.dp(act, 5))
                    isClickable = true
                    setOnClickListener {
                        Prefs.set24HourClock(act, v)
                        Ui.use24HourClock = v
                        invalidatePage(FOCUS_TAB)
                        rebuildSettingsPreservingScroll()
                    }
                }), LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { if (idx == 0) marginEnd = Ui.dp(act, 5) })
            }
        })
        gAppearance.addView(appearanceCard, cardLp(14))

        // Focus & Guard
        val guardCard = LinearLayout(act).apply {
            orientation = LinearLayout.VERTICAL
            background = Ui.cardBg(act, Ui.SURFACE, 22)
            setPadding(Ui.dp(act, 16), Ui.dp(act, 16), Ui.dp(act, 16), Ui.dp(act, 16))
            addView(Ui.capsLabel(act, "Focus & Guard", Ui.MUTED).apply {
                setPadding(0, 0, 0, Ui.dp(act, 10))
            })
        }
        guardCard.addView(LinearLayout(act).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            addView(LinearLayout(act).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(0, 0, Ui.dp(act, 10), 0)
                addView(Ui.noBreak(TextView(act).apply {
                    text = "Auto Do Not Disturb"
                    typeface = Ui.SANS_MEDIUM
                    textSize = 13.5f
                    setTextColor(Ui.TEXT)
                }))
                addView(TextView(act).apply {
                    text = "Silences notifications while a session runs and restores after"
                    typeface = Ui.SANS
                    textSize = 11.5f
                    setTextColor(Ui.MUTED)
                })
            }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
            addView(Ui.toggleSwitch(act, Prefs.isDndSyncEnabled(act)) { checked ->
                if (checked) {
                    Prefs.setDndSyncEnabled(act, true)
                    if (AppPermissions.dndPolicyState(act) == AppPermissions.State.OFF) {
                        Toast.makeText(act, "Allow Do Not Disturb access to enable auto-sync", Toast.LENGTH_SHORT).show()
                        AppPermissions.openDndSettings(act)
                    }
                } else {
                    val savedY = settingsScrollRef?.scrollY ?: 0
                    UnblockChallenge.request(
                        act,
                        "Auto Do Not Disturb",
                        onPassed = {
                            Prefs.setDndSyncEnabled(act, false)
                            DndSync.sync(act, shouldBeActive = false)
                        },
                        onClosed = {
                            renderSettingsTab()
                            settingsScrollRef?.post { settingsScrollRef?.scrollTo(0, savedY) }
                        },
                        eyebrow = "Guard setting",
                        title = "Turn off Auto Do Not Disturb",
                        description = "Weakening a guard setting has to be confirmed by hand.",
                        confirmLabel = "Turn off"
                    )
                }
            })
        })
        guardCard.addView(Ui.divider(act, 12))
        guardCard.addView(LinearLayout(act).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            addView(LinearLayout(act).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(0, 0, Ui.dp(act, 10), 0)
                addView(Ui.noBreak(TextView(act).apply {
                    text = "Breathing pause"
                    typeface = Ui.SANS_MEDIUM
                    textSize = 13.5f
                    setTextColor(Ui.TEXT)
                }))
                addView(TextView(act).apply {
                    text = "Scales 3s / 7s / 12s as repeated opens increase"
                    typeface = Ui.SANS
                    textSize = 11.5f
                    setTextColor(Ui.MUTED)
                })
            }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
            addView(Ui.toggleSwitch(act, Prefs.isBreathPauseEnabled(act)) { checked ->
                if (checked) {
                    Prefs.setBreathPauseEnabled(act, true)
                } else {
                    val savedY = settingsScrollRef?.scrollY ?: 0
                    UnblockChallenge.request(
                        act,
                        "Breathing pause",
                        onPassed = { Prefs.setBreathPauseEnabled(act, false) },
                        onClosed = {
                            renderSettingsTab()
                            settingsScrollRef?.post { settingsScrollRef?.scrollTo(0, savedY) }
                        },
                        eyebrow = "Guard setting",
                        title = "Turn off breathing pause",
                        description = "Weakening a guard setting has to be confirmed by hand.",
                        confirmLabel = "Turn off"
                    )
                }
            })
        })
        guardCard.addView(Ui.divider(act, 12))
        var curBaseHold = Prefs.baseHoldMinutes(act)
        val holdChips = ArrayList<Pair<Int, TextView>>()
        fun refreshHoldChips() {
            holdChips.forEach { (m, tv) ->
                val active = m == curBaseHold
                tv.background = Ui.roundRect(
                    if (active) Ui.CTA_BG else Ui.SURFACE_2,
                    Ui.dpf(act, 99f),
                    if (active) Ui.CTA_BG else Ui.LINE,
                    Ui.dp(act, 1).coerceAtLeast(1)
                )
                tv.setTextColor(if (active) Ui.CTA_FG else Ui.TEXT)
            }
        }
        guardCard.addView(LinearLayout(act).apply {
            orientation = LinearLayout.VERTICAL
            addView(LinearLayout(act).apply {
                orientation = LinearLayout.VERTICAL
                addView(Ui.noBreak(TextView(act).apply {
                    text = "Base hold duration"
                    typeface = Ui.SANS_MEDIUM
                    textSize = 13.5f
                    setTextColor(Ui.TEXT)
                }))
                addView(TextView(act).apply {
                    text = "Doubles on 3rd refusal/hr (max 15m)"
                    typeface = Ui.SANS
                    textSize = 11f
                    setTextColor(Ui.MUTED)
                })
            })
            val chipHolder = LinearLayout(act).apply { orientation = LinearLayout.HORIZONTAL }
            listOf(3, 5, 10).forEach { m ->
                val tv = Ui.noBreak(TextView(act).apply {
                    text = "${m}m"
                    typeface = Ui.SANS_MEDIUM
                    textSize = 12f
                    setPadding(Ui.dp(act, 12), Ui.dp(act, 6), Ui.dp(act, 12), Ui.dp(act, 6))
                    isClickable = true
                    setOnClickListener {
                        IconAnim.tapBounce(this)
                        if (m == curBaseHold) return@setOnClickListener
                        if (m < curBaseHold) {
                            UnblockChallenge.request(
                                act,
                                "Base hold (${m}m)",
                                onPassed = {
                                    curBaseHold = m
                                    Prefs.setBaseHoldMinutes(act, m)
                                    refreshHoldChips()
                                },
                                eyebrow = "Guard setting",
                                title = "Shorten base hold to ${m}m",
                                description = "Weakening a guard setting has to be confirmed by hand.",
                                confirmLabel = "Shorten"
                            )
                        } else {
                            curBaseHold = m
                            Prefs.setBaseHoldMinutes(act, m)
                            refreshHoldChips()
                        }
                    }
                })
                holdChips.add(m to tv)
                chipHolder.addView(tv, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                    marginEnd = Ui.dp(act, 8)
                })
            }
            refreshHoldChips()
            addView(chipHolder, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                topMargin = Ui.dp(act, 10)
            })
        })
        // F22: Pause reminder delay
        guardCard.addView(Ui.divider(act, 12))
        var curNudge = Prefs.pauseNudgeMinutes(act)
        val nudgeChips = ArrayList<Pair<Int, TextView>>()
        fun styleNudge() {
            nudgeChips.forEach { (m, tv) ->
                val on = m == curNudge
                tv.background = Ui.roundRect(if (on) Ui.CTA_BG else Ui.SURFACE_2, Ui.dpf(act, 99f), if (on) Ui.CTA_BG else Ui.LINE, Ui.dp(act, 1).coerceAtLeast(1))
                tv.setTextColor(if (on) Ui.CTA_FG else Ui.TEXT)
            }
        }
        guardCard.addView(TextView(act).apply { text = "Paused session reminder"; typeface = Ui.SANS_MEDIUM; textSize = 13.5f; setTextColor(Ui.TEXT) })
        val nudgeRow = LinearLayout(act).apply { orientation = LinearLayout.HORIZONTAL }
        listOf(5, 10, 15, 30).forEach { m ->
            val tv = Ui.noBreak(TextView(act).apply {
                text = "${m}m"; typeface = Ui.SANS_MEDIUM; textSize = 12f
                setPadding(Ui.dp(act, 12), Ui.dp(act, 6), Ui.dp(act, 12), Ui.dp(act, 6))
                isClickable = true
                setOnClickListener { curNudge = m; Prefs.setPauseNudgeMinutes(act, m); styleNudge() }
            })
            nudgeChips.add(m to tv)
            nudgeRow.addView(tv, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { marginEnd = Ui.dp(act, 7) })
        }
        styleNudge()
        guardCard.addView(nudgeRow, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { topMargin = Ui.dp(act, 8) })

        // F32: Optional Biometric Guard
        if (UnblockChallenge.canUseBiometric(act)) {
            guardCard.addView(Ui.divider(act, 12))
            guardCard.addView(LinearLayout(act).apply {
                orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
                addView(LinearLayout(act).apply {
                    orientation = LinearLayout.VERTICAL
                    addView(TextView(act).apply { text = "Biometric guard"; typeface = Ui.SANS_MEDIUM; textSize = 13.5f; setTextColor(Ui.TEXT) })
                    addView(TextView(act).apply { text = "Use fingerprint/PIN before code challenge"; typeface = Ui.SANS; textSize = 11f; setTextColor(Ui.MUTED) })
                }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
                addView(Ui.toggleSwitch(act, Prefs.isBiometricGuardEnabled(act)) { Prefs.setBiometricGuardEnabled(act, it) })
            })
        }

        // F03: Scheduled Guard Windows (2 slots)
        guardCard.addView(Ui.divider(act, 12))
        guardCard.addView(Ui.capsLabel(act, "Scheduled Curfew Windows", Ui.MUTED, 9.5f))
        val windows = Prefs.guardWindows(act).toMutableList()
        windows.forEachIndexed { wIdx, win ->
            lateinit var rangeBtn: TextView
            rangeBtn = Ui.noBreak(TextView(act).apply {
                text = "${Ui.formatTimeOfDay(win.startHour, win.startMin)}\u2013${Ui.formatTimeOfDay(win.endHour, win.endMin)}"
                typeface = Ui.MONO; textSize = 10f; setTextColor(Ui.SAGE)
                background = Ui.roundRect(Ui.SAGE_SOFT, Ui.dpf(act, 99f), Ui.SAGE_BORDER, Ui.dp(act, 1).coerceAtLeast(1))
                setPadding(Ui.dp(act, 9), Ui.dp(act, 4), Ui.dp(act, 9), Ui.dp(act, 4))
                isClickable = true
                fun openPickers() {
                    val is24 = Prefs.is24HourClock(act)
                    val p1 = TimePickerDialog(act, { _, sh, sm ->
                        val p2 = TimePickerDialog(act, { _, eh, em ->
                            windows[wIdx] = windows[wIdx].copy(startHour = sh, startMin = sm, endHour = eh, endMin = em)
                            Prefs.saveGuardWindows(act, windows)
                            rangeBtn.text = "${Ui.formatTimeOfDay(sh, sm)}\u2013${Ui.formatTimeOfDay(eh, em)}"
                        }, windows[wIdx].endHour, windows[wIdx].endMin, is24)
                        p2.show()
                        trackDialog(p2)
                    }, windows[wIdx].startHour, windows[wIdx].startMin, is24)
                    p1.show()
                    trackDialog(p1)
                }
                setOnClickListener {
                    val activeNow = Prefs.activeGuardWindowNow(act)
                    if (windows[wIdx].enabled && activeNow?.label == windows[wIdx].label) {
                        UnblockChallenge.request(
                            act, windows[wIdx].label, onPassed = { openPickers() },
                            eyebrow = "Guard setting", title = "Edit active ${windows[wIdx].label}",
                            description = "Changing an active curfew window has to be confirmed by hand.", confirmLabel = "Edit"
                        )
                    } else openPickers()
                }
            })
            guardCard.addView(LinearLayout(act).apply {
                orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
                setPadding(0, Ui.dp(act, 8), 0, 0)
                addView(TextView(act).apply { text = win.label; typeface = Ui.SANS_MEDIUM; textSize = 12.5f; setTextColor(Ui.TEXT) }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply { marginEnd = Ui.dp(act, 6) })
                addView(rangeBtn, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { marginEnd = Ui.dp(act, 8) })
                addView(Ui.toggleSwitch(act, win.enabled) { on ->
                    if (on) {
                        windows[wIdx] = windows[wIdx].copy(enabled = true)
                        Prefs.saveGuardWindows(act, windows)
                    } else {
                        UnblockChallenge.request(
                            act, windows[wIdx].label,
                            onPassed = { windows[wIdx] = windows[wIdx].copy(enabled = false); Prefs.saveGuardWindows(act, windows) },
                            onClosed = { rebuildSettingsPreservingScroll() },
                            eyebrow = "Guard setting", title = "Turn off ${windows[wIdx].label}",
                            description = "Weakening a guard setting has to be confirmed by hand.", confirmLabel = "Turn off"
                        )
                    }
                })
            })
        }

        gProtection.addView(guardCard, cardLp(14))

        val advBadgeText = if (permsReady < permsTotal) "Perms $permsReady/$permsTotal" else "System"
        val advBadgeView = if (permsReady < permsTotal) {
            Ui.statusBadge(act, advBadgeText, false)
        } else {
            neutralPillBadge(advBadgeText)
        }
            // Daily Receipt notification (compact row)
        val curHour = Prefs.receiptNotifHour(act)
        val curMin = Prefs.receiptNotifMinute(act)
        val timePillTv = Ui.noBreak(TextView(act).apply {
            text = formatTime12h(curHour, curMin)
            typeface = Ui.SANS_MEDIUM
            textSize = 12f
            setTextColor(Ui.SAGE)
            background = Ui.roundRect(Ui.SAGE_SOFT, Ui.dpf(act, 99f), Ui.SAGE_BORDER, Ui.dp(act, 1).coerceAtLeast(1))
            setPadding(Ui.dp(act, 12), Ui.dp(act, 6), Ui.dp(act, 12), Ui.dp(act, 6))
            isClickable = true
            setOnClickListener {
                IconAnim.tapBounce(this)
                val picker = TimePickerDialog(
                    act,
                    { _, h, m ->
                        Prefs.setReceiptNotifTime(act, h, m)
                        text = formatTime12h(h, m)
                        ReceiptAlarm.scheduleNext(act)
                    },
                    Prefs.receiptNotifHour(act),
                    Prefs.receiptNotifMinute(act),
                    Prefs.is24HourClock(act)
                )
                picker.show()
                trackDialog(picker)
            }
        })
        gSessions.addView(LinearLayout(act).apply {
            orientation = LinearLayout.VERTICAL
            background = Ui.cardBg(act, Ui.SURFACE, 22)
            setPadding(Ui.dp(act, 16), Ui.dp(act, 15), Ui.dp(act, 16), Ui.dp(act, 15))
            addView(LinearLayout(act).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                addView(LinearLayout(act).apply {
                    orientation = LinearLayout.VERTICAL
                    setPadding(0, 0, Ui.dp(act, 10), 0)
                    addView(Ui.noBreak(TextView(act).apply {
                        text = "Daily Receipt notification"
                        typeface = Ui.SANS_MEDIUM
                        textSize = 13.5f
                        setTextColor(Ui.TEXT)
                    }))
                    addView(TextView(act).apply {
                        text = "Sends nightly receipt even on quiet days"
                        typeface = Ui.SANS
                        textSize = 11.5f
                        setTextColor(Ui.MUTED)
                    })
                }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
                addView(Ui.toggleSwitch(act, Prefs.isReceiptNotifEnabled(act)) { enabled ->
                    Prefs.setReceiptNotifEnabled(act, enabled)
                    ReceiptAlarm.scheduleNext(act)
                    timePillTv.alpha = if (enabled) 1f else 0.45f
                })
            })
            addView(LinearLayout(act).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(0, Ui.dp(act, 11), 0, 0)
                addView(TextView(act).apply {
                    text = "Reminder time"
                    typeface = Ui.SANS
                    textSize = 12.5f
                    setTextColor(Ui.MUTED)
                }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
                timePillTv.alpha = if (Prefs.isReceiptNotifEnabled(act)) 1f else 0.45f
                addView(timePillTv)
            })
        }, cardLp(14))

        // Ambient Audio
        val volPctTv = Ui.noBreak(TextView(act).apply {
            text = "${(Prefs.soundVolume(act) * 100f).roundToInt()}%"
            typeface = Ui.SANS_MEDIUM
            textSize = 12.5f
            setTextColor(Ui.SAGE)
        })
        val volBar = SeekBar(act).apply {
            max = 95
            progress = ((Prefs.soundVolume(act) * 100f).roundToInt() - 5).coerceIn(0, 95)
            progressDrawable = Ui.roundRect(if (Ui.isLight) Ui.RING_TRACK else Color.parseColor("#232A20"), Ui.dpf(act, 4f))
            thumb = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setSize(Ui.dp(act, 20), Ui.dp(act, 20))
                setColor(Ui.CREAM)
                setStroke(Ui.dp(act, 2), Ui.SAGE)
            }
            splitTrack = false
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(sb: SeekBar?, p: Int, fromUser: Boolean) {
                    if (!fromUser) return
                    val pct = (p + 5).coerceIn(5, 100)
                    volPctTv.text = "$pct%"
                    Prefs.setSoundVolume(act, pct / 100f)
                }
                override fun onStartTrackingTouch(sb: SeekBar?) {}
                override fun onStopTrackingTouch(sb: SeekBar?) {}
            })
        }
        val customName = Prefs.soundCustomName(act)
        val hasCustomAudio = Prefs.soundCustomUri(act).isNotBlank()
        gSessions.addView(LinearLayout(act).apply {
            orientation = LinearLayout.VERTICAL
            background = Ui.cardBg(act, Ui.SURFACE, 22)
            setPadding(Ui.dp(act, 16), Ui.dp(act, 16), Ui.dp(act, 16), Ui.dp(act, 16))
            addView(LinearLayout(act).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                addView(Ui.capsLabel(act, "Ambient Audio", Ui.MUTED), LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
                addView(volPctTv)
            })
            addView(volBar, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, Ui.dp(act, 32)).apply {
                topMargin = Ui.dp(act, 8)
            })
            addView(Ui.divider(act, 10))
            addView(LinearLayout(act).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                addView(LinearLayout(act).apply {
                    orientation = LinearLayout.VERTICAL
                    setPadding(0, 0, Ui.dp(act, 8), 0)
                    addView(Ui.noBreak(TextView(act).apply {
                        text = "Custom loop"
                        typeface = Ui.SANS_MEDIUM
                        textSize = 13.5f
                        setTextColor(Ui.TEXT)
                    }))
                    addView(Ui.singleLineEllipsize(TextView(act).apply {
                        text = if (hasCustomAudio) customName.ifBlank { "Selected audio" } else "None selected (.ogg / .mp3)"
                        typeface = Ui.SANS
                        textSize = 11.5f
                        setTextColor(Ui.MUTED)
                    }))
                }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
                if (hasCustomAudio) {
                    addView(Ui.pillAction(act, "Clear", Ui.ERROR_BG, Ui.RED, Ui.ERROR_LINE) {
                        Prefs.clearSoundCustom(act)
                        rebuildSettingsPreservingScroll()
                    }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                        marginEnd = Ui.dp(act, 6)
                    })
                }
                addView(Ui.pillAction(act, "Pick file") {
                    val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
                        addCategory(Intent.CATEGORY_OPENABLE)
                        type = "audio/*"
                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION)
                    }
                    try {
                        startActivityForResult(intent, REQ_PICK_AUDIO)
                    } catch (_: Throwable) {
                        Toast.makeText(act, "No file picker available", Toast.LENGTH_SHORT).show()
                    }
                })
            })
        }, cardLp(14))

        // Accordion 1: Permissions (مقفولة افتراضياً، وتُفتح تلقائي عند قدوم المستخدم من تنبيه Today).
        val permsCard = accordionCard(
            title = "Permissions",
            subtitle = "Tap to review system access",
            trailingBadge = Ui.statusBadge(act, "$permsReady/$permsTotal On", permsReady == permsTotal),
            initiallyOpen = accPermissionsOpen,
            onToggle = { accPermissionsOpen = it }
        ) { permsBody ->
            fun permRow(icon: IconKind, title: String, desc: String, ok: Boolean, onTap: () -> Unit) {
                val row = LinearLayout(act).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    isClickable = true
                    isFocusable = true
                    setPadding(0, Ui.dp(act, 9), 0, Ui.dp(act, 9))
                    setOnClickListener {
                        IconAnim.tapBounce(this)
                        try { onTap() } catch (_: Exception) {}
                    }
                }
                row.addView(
                    Ui.iconChip(
                        act, icon,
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
                    LinearLayout.LayoutParams(Ui.dp(act, 36), Ui.dp(act, 36)).apply { marginEnd = Ui.dp(act, 12) }
                )
                row.addView(LinearLayout(act).apply {
                    orientation = LinearLayout.VERTICAL
                    setPadding(0, 0, Ui.dp(act, 8), 0)
                    addView(TextView(act).apply {
                        text = title
                        typeface = Ui.SANS_MEDIUM
                        textSize = 13.5f
                        setTextColor(Ui.TEXT)
                    })
                    addView(TextView(act).apply {
                        text = desc
                        typeface = Ui.SANS
                        textSize = 11.5f
                        setTextColor(Ui.MUTED)
                    })
                }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
                row.addView(Ui.statusBadge(act, if (ok) "On" else "Enable", ok))
                permsBody.addView(row)
            }

            fun stateBadge(state: AppPermissions.State): View = when (state) {
                AppPermissions.State.ON -> Ui.statusBadge(act, state.label, true)
                AppPermissions.State.OFF -> Ui.statusBadge(act, state.label, false)
                else -> neutralPillBadge(state.label)
            }

            fun permStateRow(icon: IconKind, title: String, desc: String, state: AppPermissions.State, onTap: () -> Unit) {
                val off = state == AppPermissions.State.OFF
                val row = LinearLayout(act).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    isClickable = off
                    isFocusable = off
                    setPadding(0, Ui.dp(act, 9), 0, Ui.dp(act, 9))
                    if (off) {
                        setOnClickListener {
                            IconAnim.tapBounce(this)
                            try { onTap() } catch (_: Exception) {}
                        }
                    }
                }
                row.addView(
                    Ui.iconChip(
                        act, icon,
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
                    LinearLayout.LayoutParams(Ui.dp(act, 36), Ui.dp(act, 36)).apply { marginEnd = Ui.dp(act, 12) }
                )
                row.addView(LinearLayout(act).apply {
                    orientation = LinearLayout.VERTICAL
                    setPadding(0, 0, Ui.dp(act, 8), 0)
                    addView(TextView(act).apply {
                        text = title
                        typeface = Ui.SANS_MEDIUM
                        textSize = 13.5f
                        setTextColor(Ui.TEXT)
                    })
                    addView(TextView(act).apply {
                        text = desc
                        typeface = Ui.SANS
                        textSize = 11.5f
                        setTextColor(Ui.MUTED)
                    })
                }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
                row.addView(stateBadge(state))
                permsBody.addView(row)
            }

            permRow(IconKind.SHIELD, "Accessibility Service", "Detects blocked app launches only \u2014 never reads messages or screen text", Ui.isAccessibilityEnabled(act)) {
                startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
            }
            permsBody.addView(Ui.divider(act, 2))
            permRow(IconKind.LAYERS, "Display over other apps", "Required so Check In appears above blocked apps instantly", Ui.canDrawOverlays(act)) {
                startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")))
            }
            permsBody.addView(Ui.divider(act, 2))
            permRow(IconKind.BATTERY, "Unrestricted Battery", "Stops timer delays \u00B7 <1%/day", Ui.isBatteryUnrestricted(act)) {
                startActivity(Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:$packageName")))
            }
            permsBody.addView(Ui.divider(act, 2))
            permStateRow(
                IconKind.BELL,
                "Notifications",
                "Needed on Android 13+ \u00B7 session alerts and daily receipt",
                AppPermissions.notificationsState(act)
            ) { AppPermissions.openNotificationSettings(act) }
            permsBody.addView(Ui.divider(act, 2))
            permStateRow(
                IconKind.STOPWATCH,
                "Exact alarms",
                "Needed on Android 12+ \u00B7 wakes a sleeping phone at session end",
                AppPermissions.exactAlarmsState(act)
            ) { AppPermissions.openExactAlarmSettings(act) }
            permsBody.addView(Ui.divider(act, 2))
            permStateRow(
                IconKind.BELL,
                "Do Not Disturb (optional)",
                "Only needed if you turn on Auto DND during sessions",
                AppPermissions.dndPolicyState(act)
            ) { AppPermissions.openDndSettings(act) }
        }
        permissionsCardRef = permsCard
        gSystem.addView(permsCard, cardLp(14))

        // Accordion 2: Season Note (مقفولة افتراضياً).
        val seasonBadge = neutralPillBadge(if (Prefs.seasonNote(act).isNotBlank()) "Set" else "Empty")
        gGatekeeper.addView(
            accordionCard(
                title = "Season Note",
                subtitle = "Context Gemini weighs with verdicts",
                trailingBadge = seasonBadge,
                initiallyOpen = accSeasonOpen,
                onToggle = { accSeasonOpen = it }
            ) { seasonBody ->
                seasonBody.addView(TextView(act).apply {
                    text = "One line about this season of your life. The gatekeeper weighs it with every verdict."
                    typeface = Ui.SANS
                    textSize = 11.5f
                    setTextColor(Ui.MUTED)
                    setPadding(0, Ui.dp(act, 6), 0, Ui.dp(act, 10))
                })
                seasonBody.addView(EditText(act).apply {
                    hint = "e.g. Finals in 3 weeks \u2014 protect my mornings"
                    setHintTextColor(Ui.DIM)
                    setTextColor(Ui.TEXT)
                    typeface = Ui.SANS
                    textSize = 13.5f
                    isSingleLine = false
                    maxLines = 2
                    setText(Prefs.seasonNote(act))
                    setSelection(text.length)
                    background = Ui.roundRect(
                        if (Ui.isLight) Ui.SURFACE_2 else Color.parseColor("#33141713"),
                        Ui.dpf(act, 16f),
                        if (Ui.isLight) Ui.LINE_STRONG else Color.parseColor("#33F2F1E8"),
                        Ui.dp(act, 1).coerceAtLeast(1)
                    )
                    setPadding(Ui.dp(act, 13), Ui.dp(act, 10), Ui.dp(act, 13), Ui.dp(act, 10))
                    addTextChangedListener(object : TextWatcher {
                        override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
                        override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                            seasonSaveRunnable?.let { handler.removeCallbacks(it) }
                            val value = s?.toString() ?: ""
                            seasonBadge.text = if (value.trim().isNotEmpty()) "Set" else "Empty"
                            val task = Runnable {
                                seasonSaveRunnable = null
                                Prefs.setSeasonNote(act, value)
                            }
                            seasonSaveRunnable = task
                            handler.postDelayed(task, 400L)
                        }
                        override fun afterTextChanged(s: Editable?) {}
                    })
                }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))
            },
            cardLp(14)
        )

        // Accordion 3: Gemini API (مقفولة افتراضياً).
        val currentKey = Prefs.getApiKey(act)
        val hasKey = currentKey.length >= 10
        val apiBadge = Ui.noBreak(TextView(act).apply {
            text = if (hasKey) "Connected" else "Missing"
            typeface = Ui.SANS_MEDIUM
            textSize = 11f
            setTextColor(if (hasKey) Ui.GREEN else Ui.RED)
            background = Ui.roundRect(
                if (hasKey) Ui.SAGE_SOFT else Ui.ERROR_BG,
                Ui.dpf(act, 99f),
                if (hasKey) Ui.SAGE_BORDER else Ui.ERROR_LINE,
                Ui.dp(act, 1).coerceAtLeast(1)
            )
            setPadding(Ui.dp(act, 10), Ui.dp(act, 4), Ui.dp(act, 10), Ui.dp(act, 4))
        })
        gGatekeeper.addView(
            accordionCard(
                title = "Gemini API",
                subtitle = "Key & language preferences",
                trailingBadge = apiBadge,
                initiallyOpen = accGeminiOpen,
                onToggle = { accGeminiOpen = it }
            ) { apiBody ->
                if (!editingApiKey && hasKey) {
                    val testResTv = TextView(act).apply {
                        typeface = Ui.MONO
                        textSize = 10.5f
                        visibility = View.GONE
                        setPadding(0, Ui.dp(act, 8), 0, 0)
                    }
                    val testBtn = Ui.pillAction(act, "Test key", Ui.SAGE_SOFT, Ui.SAGE, Ui.SAGE_BORDER) {}
                    testBtn.setOnClickListener {
                        IconAnim.tapBounce(testBtn)
                        val btnTv = testBtn.getChildAt(0) as? TextView
                        testBtn.isEnabled = false
                        btnTv?.text = "Testing\u2026"
                        testResTv.visibility = View.GONE
                        Thread {
                            val res = GeminiClient.testConnection(currentKey)
                            runOnUiThread {
                                if (isFinishing || isDestroyed) return@runOnUiThread
                                testBtn.isEnabled = true
                                btnTv?.text = "Test key"
                                res.onSuccess { info ->
                                    testResTv.setTextColor(Ui.GREEN)
                                    testResTv.text = "Connected \u00B7 $info"
                                    testResTv.visibility = View.VISIBLE
                                }.onFailure { err ->
                                    testResTv.setTextColor(Ui.RED)
                                    testResTv.text = err.message ?: "Connection failed"
                                    testResTv.visibility = View.VISIBLE
                                }
                            }
                        }.start()
                    }
                    apiBody.addView(LinearLayout(act).apply {
                        orientation = LinearLayout.HORIZONTAL
                        gravity = Gravity.CENTER_VERTICAL
                        setPadding(0, Ui.dp(act, 8), 0, 0)
                        addView(Ui.iconChip(act, IconKind.KEY), LinearLayout.LayoutParams(Ui.dp(act, 36), Ui.dp(act, 36)).apply { marginEnd = Ui.dp(act, 12) })
                        addView(TextView(act).apply {
                            text = "\u2022\u2022\u2022\u2022\u2022\u2022\u2022\u2022${currentKey.takeLast(4)}"
                            typeface = Ui.SANS_MEDIUM
                            textSize = 13.5f
                            letterSpacing = 0.08f
                            setTextColor(Ui.TEXT)
                        }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
                    })
                    apiBody.addView(LinearLayout(act).apply {
                        orientation = LinearLayout.HORIZONTAL
                        gravity = Gravity.END
                        setPadding(0, Ui.dp(act, 10), 0, 0)
                        addView(testBtn, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                            marginEnd = Ui.dp(act, 8)
                        })
                        addView(Ui.pillAction(act, "Change") {
                            editingApiKey = true
                            accGeminiOpen = true
                            rebuildSettingsPreservingScroll()
                        })
                    })
                    apiBody.addView(testResTv)
                } else {
                    val keyInput = EditText(act).apply {
                        hint = "Paste Gemini API key..."
                        setText(currentKey)
                        setHintTextColor(Ui.DIM)
                        setTextColor(Ui.TEXT)
                        typeface = Ui.SANS
                        textSize = 13f
                        isSingleLine = true
                        inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD
                        background = Ui.roundRect(Ui.SURFACE_2, Ui.dpf(act, 14f), Ui.LINE_STRONG, Ui.dp(act, 1).coerceAtLeast(1))
                        setPadding(Ui.dp(act, 14), Ui.dp(act, 12), Ui.dp(act, 14), Ui.dp(act, 12))
                    }
                    apiBody.addView(keyInput, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                        topMargin = Ui.dp(act, 8)
                        bottomMargin = Ui.dp(act, 10)
                    })
                    apiBody.addView(LinearLayout(act).apply {
                        orientation = LinearLayout.HORIZONTAL
                        gravity = Gravity.END
                        if (hasKey) {
                            addView(Ui.ghostButton(act, "Cancel") {
                                editingApiKey = false
                                accGeminiOpen = true
                                rebuildSettingsPreservingScroll()
                            })
                        }
                        addView(Ui.pillAction(act, "Save Key", Ui.SAGE, if (Ui.isLight) Ui.CREAM else Ui.INK, null) {
                            val v = keyInput.text.toString().trim()
                            if (v.length < 10) {
                                Toast.makeText(act, "Key must be at least 10 characters", Toast.LENGTH_SHORT).show()
                                return@pillAction
                            }
                            Prefs.setApiKey(act, v)
                            editingApiKey = false
                            accGeminiOpen = true
                            Toast.makeText(act, "API key saved", Toast.LENGTH_SHORT).show()
                            rebuildSettingsPreservingScroll()
                        })
                    })
                }
                apiBody.addView(TextView(act).apply {
                    text = "Gatekeeper tone"
                    typeface = Ui.SANS_MEDIUM; textSize = 11.5f; setTextColor(Ui.MUTED)
                    setPadding(0, Ui.dp(act, 12), 0, Ui.dp(act, 6))
                })
                var curTone = Prefs.gatekeeperTone(act)
                val toneRow = LinearLayout(act).apply { orientation = LinearLayout.HORIZONTAL }
                val toneChips = ArrayList<Pair<GatekeeperTone, TextView>>()
                fun styleTones() {
                    toneChips.forEach { (t, tv) ->
                        val on = t == curTone
                        tv.background = Ui.roundRect(if (on) Ui.CTA_BG else Ui.SURFACE_2, Ui.dpf(act, 99f), if (on) Ui.CTA_BG else Ui.LINE_STRONG, Ui.dp(act, 1).coerceAtLeast(1))
                        tv.setTextColor(if (on) Ui.CTA_FG else Ui.MUTED)
                    }
                }
                GatekeeperTone.values().forEachIndexed { idx, t ->
                    val tv = Ui.fitSingleLine(TextView(act).apply {
                        text = t.label; typeface = Ui.SANS_MEDIUM; textSize = 11f; gravity = Gravity.CENTER
                        setPadding(Ui.dp(act, 8), Ui.dp(act, 6), Ui.dp(act, 8), Ui.dp(act, 6))
                        isClickable = true
                        setOnClickListener { curTone = t; Prefs.setGatekeeperTone(act, t); styleTones() }
                    }, 8, 11)
                    toneChips.add(t to tv)
                    toneRow.addView(tv, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply { if (idx < 2) marginEnd = Ui.dp(act, 6) })
                }
                styleTones()
                apiBody.addView(toneRow)

                apiBody.addView(TextView(act).apply {
                    text = "Gatekeeper reply language"
                    typeface = Ui.SANS_MEDIUM; textSize = 11.5f; setTextColor(Ui.MUTED)
                    setPadding(0, Ui.dp(act, 10), 0, Ui.dp(act, 6))
                })
                var curLang = Prefs.gatekeeperLang(act)
                val langRow = LinearLayout(act).apply { orientation = LinearLayout.HORIZONTAL }
                val langChips = ArrayList<Pair<GatekeeperLanguage, TextView>>()
                fun styleLangs() {
                    langChips.forEach { (l, tv) ->
                        val on = l == curLang
                        tv.background = Ui.roundRect(if (on) Ui.CTA_BG else Ui.SURFACE_2, Ui.dpf(act, 99f), if (on) Ui.CTA_BG else Ui.LINE_STRONG, Ui.dp(act, 1).coerceAtLeast(1))
                        tv.setTextColor(if (on) Ui.CTA_FG else Ui.MUTED)
                    }
                }
                GatekeeperLanguage.values().forEachIndexed { idx, l ->
                    val tv = Ui.fitSingleLine(TextView(act).apply {
                        text = l.label; typeface = Ui.SANS_MEDIUM; textSize = 11f; gravity = Gravity.CENTER
                        setPadding(Ui.dp(act, 8), Ui.dp(act, 6), Ui.dp(act, 8), Ui.dp(act, 6))
                        isClickable = true
                        setOnClickListener { curLang = l; Prefs.setGatekeeperLang(act, l); styleLangs() }
                    }, 8, 11)
                    langChips.add(l to tv)
                    langRow.addView(tv, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply { if (idx < 2) marginEnd = Ui.dp(act, 6) })
                }
                styleLangs()
                apiBody.addView(langRow)
            },
            cardLp(14)
        )

        // Accordion 4: Backup & Restore (مقفولة افتراضياً).
        val lastBackupMs = Prefs.lastBackupAtMs(act)
        val backupBadge = if (lastBackupMs <= 0L) {
            if (Prefs.streakCount(act) > 0 || ArchiveStore.mountedCount(act) >= 5) {
                Ui.statusBadge(act, "Never", false)
            } else neutralPillBadge("JSON")
        } else {
            val daysAgo = ((System.currentTimeMillis() - lastBackupMs) / 86_400_000L).toInt().coerceAtLeast(0)
            when {
                daysAgo >= 30 -> Ui.statusBadge(act, "${daysAgo}d ago", false)
                daysAgo == 0 -> neutralPillBadge("Today")
                else -> neutralPillBadge("${daysAgo}d ago")
            }
        }
        gSystem.addView(
            accordionCard(
                title = "Backup & Restore",
                subtitle = "Local JSON export / import",
                trailingBadge = backupBadge,
                initiallyOpen = accBackupOpen,
                onToggle = { accBackupOpen = it }
            ) { backupBody ->
                backupBody.addView(TextView(act).apply {
                    text = "Save or restore settings, blocked apps, presets, and full history as a local JSON file."
                    typeface = Ui.SANS
                    textSize = 12f
                    setTextColor(Ui.MUTED)
                    setPadding(0, Ui.dp(act, 6), 0, Ui.dp(act, 6))
                })
                backupBody.addView(CheckBox(act).apply {
                    text = "Include Gemini API key when exporting"
                    isChecked = exportIncludeApiKey
                    setTextColor(Ui.MUTED)
                    textSize = 12f
                    typeface = Ui.SANS
                    setOnCheckedChangeListener { _, checked ->
                        exportIncludeApiKey = checked
                    }
                })
                backupBody.addView(LinearLayout(act).apply {
                    orientation = LinearLayout.HORIZONTAL
                    setPadding(0, Ui.dp(act, 10), 0, 0)
                    addView(Ui.pillAction(act, "Export JSON", Ui.CTA_BG, Ui.CTA_FG, null) {
                        val dateStamp = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
                        val intent = Intent(Intent.ACTION_CREATE_DOCUMENT).apply {
                            addCategory(Intent.CATEGORY_OPENABLE)
                            type = "application/json"
                            putExtra(Intent.EXTRA_TITLE, "awareness-backup-$dateStamp.json")
                        }
                        try {
                            startActivityForResult(intent, REQ_EXPORT_BACKUP)
                        } catch (_: Throwable) {
                            Toast.makeText(act, "No file picker available", Toast.LENGTH_SHORT).show()
                        }
                    }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply { marginEnd = Ui.dp(act, 8) })
                    addView(Ui.pillAction(act, "Import JSON", Ui.SURFACE_2, Ui.TEXT, Ui.LINE_STRONG) {
                        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
                            addCategory(Intent.CATEGORY_OPENABLE)
                            type = "*/*"
                        }
                        try {
                            startActivityForResult(intent, REQ_IMPORT_BACKUP)
                        } catch (_: Throwable) {
                            Toast.makeText(act, "No file picker available", Toast.LENGTH_SHORT).show()
                        }
                    }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
                })
                backupBody.addView(LinearLayout(act).apply {
                    orientation = LinearLayout.HORIZONTAL
                    setPadding(0, Ui.dp(act, 8), 0, 0)
                    addView(Ui.pillAction(act, "Export CSV", Ui.SURFACE_2, Ui.TEXT, Ui.LINE_STRONG) {
                        val ds = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
                        try {
                            startActivityForResult(Intent(Intent.ACTION_CREATE_DOCUMENT).apply {
                                addCategory(Intent.CATEGORY_OPENABLE); type = "text/csv"
                                putExtra(Intent.EXTRA_TITLE, "awareness-sessions-$ds.csv")
                            }, REQ_EXPORT_CSV)
                        } catch (_: Throwable) { Toast.makeText(act, "No file picker available", Toast.LENGTH_SHORT).show() }
                    }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply { marginEnd = Ui.dp(act, 8) })
                    addView(Ui.pillAction(act, "Export MD", Ui.SURFACE_2, Ui.TEXT, Ui.LINE_STRONG) {
                        val ds = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
                        try {
                            startActivityForResult(Intent(Intent.ACTION_CREATE_DOCUMENT).apply {
                                addCategory(Intent.CATEGORY_OPENABLE); type = "text/markdown"
                                putExtra(Intent.EXTRA_TITLE, "awareness-sessions-$ds.md")
                            }, REQ_EXPORT_MD)
                        } catch (_: Throwable) { Toast.makeText(act, "No file picker available", Toast.LENGTH_SHORT).show() }
                    }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
                })
            },
            cardLp(14)
        )

        val versionName = Ui.appVersionName(this)
        gSystem.addView(LinearLayout(act).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = Ui.cardBg(act, Ui.SURFACE, 22)
            setPadding(Ui.dp(act, 16), Ui.dp(act, 16), Ui.dp(act, 16), Ui.dp(act, 16))
            addView(LinearLayout(act).apply {
                orientation = LinearLayout.VERTICAL
                addView(Ui.capsLabel(act, "Awareness", Ui.MUTED))
                addView(TextView(act).apply {
                    text = "Version $versionName \u00B7 Local-only data"
                    typeface = Ui.SANS
                    textSize = 12f
                    setTextColor(Ui.DIM)
                    setPadding(0, Ui.dp(act, 4), 0, 0)
                })
            }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
            addView(Ui.pillAction(act, "Setup", Ui.SURFACE_2, Ui.TEXT, Ui.LINE, IconKind.ROTATE) {
                startActivity(Intent(act, OnboardingActivity::class.java))
            })
        }, cardLp(4))

        val groupTitles = listOf("Appearance", "Gatekeeper", "Protection", "Sessions", "System")
        val groupSubs = listOf(
            "Theme, icon, week & clock",
            "API key, tone, language & season",
            "Breathing, hold, curfew & pause nudge",
            "Receipt & ambient audio",
            "Permissions, backup & version"
        )
        val groupViews = listOf(gAppearance, gGatekeeper, gProtection, gSessions, gSystem)
        val groupBadges = listOf<View>(
            neutralPillBadge(Prefs.themeMode(act).replaceFirstChar { it.uppercase() }),
            if (hasKey) Ui.statusBadge(act, "Ready", true) else Ui.statusBadge(act, "No key", false),
            neutralPillBadge("${Prefs.baseHoldMinutes(act)}m"),
            neutralPillBadge(formatTime12h(Prefs.receiptNotifHour(act), Prefs.receiptNotifMinute(act))),
            advBadgeView
        )
        val isLandSettings = resources.configuration.orientation == android.content.res.Configuration.ORIENTATION_LANDSCAPE
        if (isLandSettings) {
            val padH = Ui.dimenPx(act, R.dimen.screen_pad_h)
            val root = LinearLayout(act).apply {
                orientation = LinearLayout.VERTICAL
                layoutDirection = View.LAYOUT_DIRECTION_LTR
                setPadding(padH, Ui.dp(act, 10), padH, 0)
            }
            root.addView(Ui.singleLineEllipsize(TextView(act).apply {
                text = "Settings"
                typeface = Ui.SERIF
                textSize = 24f
                setTextColor(Ui.TEXT)
                setPadding(0, 0, 0, Ui.dp(act, 10))
            }))
            val detailHost = LinearLayout(act).apply {
                orientation = LinearLayout.VERTICAL
                background = Ui.cardBg(act, Ui.SURFACE, 16)
                setPadding(Ui.dp(act, 16), Ui.dp(act, 14), Ui.dp(act, 16), Ui.dp(act, 16))
            }
            val detailScroll = ScrollView(act).apply {
                isVerticalScrollBarEnabled = false
                addView(LinearLayout(act).apply {
                    orientation = LinearLayout.VERTICAL
                    setPadding(0, 0, 0, Ui.dp(act, 100))
                    addView(detailHost)
                })
            }
            settingsScrollRef = detailScroll
            val railItems = ArrayList<TextView>()
            fun selectGroup(idx: Int, animate: Boolean) {
                landSettingsGroup = idx.coerceIn(0, groupTitles.lastIndex)
                railItems.forEachIndexed { rIdx, tv ->
                    val on = rIdx == landSettingsGroup
                    tv.background = Ui.roundRect(
                        if (on) Ui.SAGE_SOFT else Ui.SURFACE,
                        Ui.dpf(act, 12f),
                        if (on) Ui.SAGE_BORDER else Ui.LINE,
                        Ui.hairlinePx(act)
                    )
                    tv.setTextColor(if (on) Ui.SAGE else Ui.MUTED)
                }
                val mount = {
                    detailHost.removeAllViews()
                    detailHost.addView(Ui.capsLabel(act, groupTitles[landSettingsGroup], Ui.SAGE, 10f).apply {
                        setPadding(0, 0, 0, Ui.dp(act, 8))
                    })
                    detailHost.addView(groupViews[landSettingsGroup])
                    if (landSettingsGroup == 4) permissionsCardRef = detailHost
                }
                if (animate) {
                    detailHost.animate().alpha(0.3f).setDuration(75L).withEndAction {
                        mount()
                        detailHost.animate().alpha(1f).setDuration(150L).setInterpolator(Ui.SMOOTH_INTERPOLATOR).start()
                    }.start()
                } else {
                    mount()
                }
            }
            val rail = LinearLayout(act).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(0, 0, 0, Ui.dp(act, 100))
            }
            groupTitles.forEachIndexed { idx, title ->
                val tv = Ui.noBreak(TextView(act).apply {
                    text = title
                    typeface = Ui.SANS_MEDIUM
                    textSize = 13f
                    setPadding(Ui.dp(act, 14), Ui.dp(act, 11), Ui.dp(act, 14), Ui.dp(act, 11))
                    isClickable = true
                    setOnClickListener {
                        IconAnim.tapBounce(this)
                        selectGroup(idx, animate = true)
                    }
                })
                railItems.add(tv)
                rail.addView(tv, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { bottomMargin = Ui.dp(act, 7) })
            }
            root.addView(LinearLayout(act).apply {
                orientation = LinearLayout.HORIZONTAL
                addView(ScrollView(act).apply {
                    isVerticalScrollBarEnabled = false
                    addView(rail)
                }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 0.30f).apply { marginEnd = Ui.dp(act, 12) })
                addView(detailScroll, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 0.70f))
            }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f))
            selectGroup(landSettingsGroup, animate = false)
            Ui.applyImeBottomPadding(root) { imeVisible ->
                val vis = if (imeVisible) View.GONE else View.VISIBLE
                tabBarWrapRef?.visibility = vis
            }
            setPageView(SETTINGS_TAB, root)
        } else {
            val states = booleanArrayOf(grpAppearanceOpen, grpGatekeeperOpen, grpProtectionOpen, grpSessionsOpen, grpSystemOpen)
            groupTitles.forEachIndexed { idx, title ->
                val acc = accordionCard(
                    title = title,
                    subtitle = groupSubs[idx],
                    trailingBadge = groupBadges[idx],
                    initiallyOpen = states[idx],
                    onToggle = { open ->
                        when (idx) {
                            0 -> grpAppearanceOpen = open
                            1 -> grpGatekeeperOpen = open
                            2 -> grpProtectionOpen = open
                            3 -> grpSessionsOpen = open
                            else -> grpSystemOpen = open
                        }
                    },
                    buildBody = { host -> host.addView(groupViews[idx]) }
                )
                if (idx == 4) permissionsCardRef = acc
                body.addView(acc, cardLp(10))
            }
            setPageView(SETTINGS_TAB, scroll)
        }
    }

    companion object {
        const val EXTRA_OPEN_PERMISSIONS = "open_permissions_section"
        const val EXTRA_SHOW_FOCUS = "show_focus_tab"
        const val EXTRA_OPEN_RECEIPT_DATE = "open_receipt_date"
        const val EXTRA_SKIP_SPLASH = "skip_splash"
        const val ACTION_SHORTCUT_START_25 = "com.alsayed.gatekeeper.SHORTCUT_START_25"
        const val ACTION_SHORTCUT_START_FLOW = "com.alsayed.gatekeeper.SHORTCUT_START_FLOW"
        const val ACTION_SHORTCUT_LOCK_ALL = "com.alsayed.gatekeeper.SHORTCUT_LOCK_ALL"
        const val ACTION_SHORTCUT_START_LAST = "com.alsayed.gatekeeper.SHORTCUT_START_LAST"
        private const val TODAY_TAB = 0
        private const val FOCUS_TAB = 1
        private const val STATS_TAB = 2
        private const val APPS_TAB = 3
        private const val SETTINGS_TAB = 4

        /** ترتيب التابات في الشريط؛ لازم يطابق قيم *_TAB فوق. */
        private val TAB_ORDER = listOf(
            Triple(TODAY_TAB, "Today", IconKind.TODAY),
            Triple(FOCUS_TAB, "Focus", IconKind.FOCUS),
            Triple(STATS_TAB, "Stats", IconKind.STATS),
            Triple(APPS_TAB, "Apps", IconKind.APPS),
            Triple(SETTINGS_TAB, "Settings", IconKind.SETTINGS)
        )
        private val TAB_KINDS = TAB_ORDER.associate { it.first to it.third }

        /** بيتغيّر لو ترتيب التابات اتغيّر، عشان مفيش صفحة قديمة تفضل محسوبة إنها طازة. */
        private const val TAB_LAYOUT_REV = 3

        private const val REQ_PICK_AUDIO = 5101
        private const val REQ_EXPORT_BACKUP = 5102
        private const val REQ_IMPORT_BACKUP = 5103
        private const val REQ_SAVE_RECEIPT = 5104
        private const val REQ_SAVE_HADITH = 5106
        private const val REQ_SAVE_WEEKLY_RECEIPT = 5105
        private const val REQ_EXPORT_CSV = 5107
        private const val REQ_EXPORT_MD = 5108

        private const val STATE_TAB = "main_tab"
        private const val STATE_DAY_IDX = "main_day_idx"
        private const val STATE_SEARCH = "main_search"
        private const val STATE_EXPORT_KEY = "main_export_include_key"
        private const val STATE_FOCUS_FLOW = "main_focus_flow"
        private const val STATE_APPS_FILTER = "state_apps_filter"
        private const val STATE_SEL_CD_PRESET = "main_sel_cd_preset"
        private const val STATE_SEL_FLOW_PRESET = "main_sel_flow_preset"
        private const val STATE_ACC_PERMS = "main_acc_perms"
        private const val STATE_ACC_SEASON = "main_acc_season"
        private const val STATE_ACC_GEMINI = "main_acc_gemini"
        private const val STATE_ACC_BACKUP = "main_acc_backup"
        private const val STATE_GRP_APPEARANCE = "main_grp_appearance"
        private const val STATE_GRP_GATEKEEPER = "main_grp_gatekeeper"
        private const val STATE_GRP_PROTECTION = "main_grp_protection"
        private const val STATE_GRP_SESSIONS = "main_grp_sessions"
        private const val STATE_GRP_SYSTEM = "main_grp_system"
        private const val STATE_LAND_SETTINGS_GRP = "main_land_settings_grp"
        private const val STATE_EDITING_API = "main_editing_api"
        private const val STATE_RELIEF_OFFSET = "main_relief_offset"
        private const val STATE_ALL_APPS_30D = "main_all_apps_30d"
        private const val STATE_STATS_STACK = "main_stats_stack"
        private const val STATE_PENDING_RECEIPT_DATE = "main_pending_receipt_date"
        private const val STATE_PENDING_RECEIPT_STAMPS = "main_pending_receipt_stamps"
        private const val STATE_PENDING_WEEKLY_ANCHOR = "main_pending_weekly_anchor"
        private const val STATE_PENDING_HADITH_ID = "main_pending_hadith_id"
        private const val STATE_PENDING_TICKET_DARK = "main_pending_ticket_dark"
        private const val STATE_PENDING_TICKET_HIDE_TASK = "main_pending_ticket_hide_task"
        private const val PAYLOAD_ICON = "payload_icon"

    }
}
