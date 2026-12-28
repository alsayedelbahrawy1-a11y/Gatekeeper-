package com.alsayed.gatekeeper

import android.accessibilityservice.AccessibilityService
import android.app.ActivityOptions
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityWindowInfo
import android.view.inputmethod.InputMethodManager
import android.widget.Toast

class GatekeeperService : AccessibilityService() {

    private val handler = Handler(Looper.getMainLooper())
    private var tickerRunning = false
    private var lastSeenAppPkg: String? = null
    private var lastBlockedPkg: String? = null
    private var lastKickTime: Long = 0L

    private val prefListener = SharedPreferences.OnSharedPreferenceChangeListener { _, _ ->
        ensureTickerRunning()
    }

    private val tickerRunnable = object : Runnable {
        override fun run() {
            val now = System.currentTimeMillis()
            val blocked = Prefs.getBlockedPackages(this@GatekeeperService)
            var hasActiveUnlock = false

            for (pkg in blocked) {
                val exp = Prefs.getExpiry(this@GatekeeperService, pkg)
                if (exp <= 0L) continue

                if (now < exp) {
                    hasActiveUnlock = true
                } else {
                    Prefs.clearExpiry(this@GatekeeperService, pkg)
                    if (isAppVisible(pkg)) {
                        forceExitToHome(pkg)
                    }
                }
            }

            // تنبيه آخر الجلسة بيتطلق من هنا، عشان يشتغل مهما كان اللي قدام الشاشة.
            val sessionEnd = Prefs.getSessionEnd(this@GatekeeperService)
            if (sessionEnd > 0L && now >= sessionEnd && Prefs.alertedSessionEnd(this@GatekeeperService) != sessionEnd) {
                Prefs.markSessionEndAlerted(this@GatekeeperService, sessionEnd)
                SessionEndAlert.fire(this@GatekeeperService)
                val breakPlan = SessionEndNotifier.previewBreak(this@GatekeeperService)
                SessionEndNotifier.post(this@GatekeeperService, breakPlan.first, breakPlan.second)
            }

            if (hasActiveUnlock || Prefs.sessionAlertWatch(this@GatekeeperService)) {
                handler.postDelayed(this, 1000L)
            } else {
                tickerRunning = false
            }
        }
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
        getSharedPreferences("gatekeeper_prefs", Context.MODE_PRIVATE)
            .registerOnSharedPreferenceChangeListener(prefListener)
        ensureTickerRunning()
    }

    fun ensureTickerRunning() {
        if (tickerRunning) return
        val now = System.currentTimeMillis()
        val anyActive = Prefs.getBlockedPackages(this).any { Prefs.getExpiry(this, it) > now }
        if (anyActive || Prefs.sessionAlertWatch(this)) {
            tickerRunning = true
            handler.post(tickerRunnable)
        }
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event == null) return
        if (event.eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) return

        val pkg = event.packageName?.toString() ?: return
        if (pkg == packageName || pkg == "com.android.systemui" || pkg == "com.samsung.android.app.cocktailbarservice") return
        if (isKeyboardPackage(pkg)) return

        lastSeenAppPkg = pkg

        val blocked = Prefs.getBlockedPackages(this)
        if (!blocked.contains(pkg)) return

        if (Prefs.isUnlocked(this, pkg)) {
            ensureTickerRunning()
            return
        }

        val now = System.currentTimeMillis()
        if (pkg == lastBlockedPkg && now - lastKickTime < 1500L) return
        lastBlockedPkg = pkg
        lastKickTime = now

        kickAndPrompt(pkg)
    }

    private fun isKeyboardPackage(pkg: String): Boolean {
        return try {
            val imm = getSystemService(INPUT_METHOD_SERVICE) as InputMethodManager
            imm.enabledInputMethodList.any { it.packageName == pkg }
        } catch (_: Exception) {
            false
        }
    }

    private fun isAppVisible(targetPkg: String): Boolean {
        try {
            for (w in windows) {
                if (w.type == AccessibilityWindowInfo.TYPE_APPLICATION) {
                    val wPkg = w.root?.packageName?.toString()
                    if (wPkg == targetPkg) return true
                }
            }
        } catch (_: Exception) {
        }

        val rootPkg = rootInActiveWindow?.packageName?.toString()
        if (rootPkg == targetPkg) return true

        return lastSeenAppPkg == targetPkg
    }

    private fun forceExitToHome(pkg: String) {
        val label = try {
            val info = packageManager.getApplicationInfo(pkg, 0)
            packageManager.getApplicationLabel(info).toString()
        } catch (_: Exception) {
            pkg
        }

        performGlobalAction(GLOBAL_ACTION_HOME)
        Toast.makeText(this, "⏰ وقتك خلص في $label!", Toast.LENGTH_LONG).show()

        handler.postDelayed({
            if (isAppVisible(pkg)) {
                performGlobalAction(GLOBAL_ACTION_HOME)
                val home = Intent(Intent.ACTION_MAIN).apply {
                    addCategory(Intent.CATEGORY_HOME)
                    flags = Intent.FLAG_ACTIVITY_NEW_TASK
                }
                startActivity(home)
            }
        }, 350L)
    }

    private fun kickAndPrompt(pkg: String) {
        // رقم اليوم في شاشة «النهاردة»: محاولة فتح اتقفلت.
        Prefs.noteBlock(this)

        // 1) نرجّع المستخدم للهوم الأول.
        performGlobalAction(GLOBAL_ACTION_HOME)

        // 2) نستنى 300ms قبل ما نفتح شاشة الحجب، عشان اللانشر ميلحقش يغطيها.
        handler.postDelayed({ showBlockActivity(pkg) }, 300L)
    }

    private fun showBlockActivity(pkg: String) {
        val intent = Intent(this, BlockActivity::class.java).apply {
            addFlags(
                Intent.FLAG_ACTIVITY_NEW_TASK or
                    Intent.FLAG_ACTIVITY_CLEAR_TOP or
                    Intent.FLAG_ACTIVITY_SINGLE_TOP
            )
            putExtra(BlockActivity.EXTRA_PACKAGE, pkg)
        }

        var launchError: Exception? = null

        try {
            startActivity(intent)
            return
        } catch (e: Exception) {
            launchError = e
        }

        // أندرويد 14+ بيمنع فتح الأنشطة من الخلفية، فبنجرب PendingIntent بالسماح الصريح.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            try {
                val pending = PendingIntent.getActivity(
                    this,
                    0,
                    intent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )
                val options = ActivityOptions.makeBasic().apply {
                    setPendingIntentBackgroundActivityStartMode(
                        ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOWED
                    )
                }
                pending.send(this, 0, null, null, null, null, options.toBundle())
                return
            } catch (e: Exception) {
                launchError = e
            }
        }

        Toast.makeText(
            this,
            "خطأ في فتح شاشة الحجب: ${launchError?.message ?: "غير معروف"}",
            Toast.LENGTH_LONG
        ).show()
    }

    override fun onInterrupt() {}

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        tickerRunning = false
        try {
            getSharedPreferences("gatekeeper_prefs", Context.MODE_PRIVATE)
                .unregisterOnSharedPreferenceChangeListener(prefListener)
        } catch (_: Exception) {
        }
        if (instance === this) instance = null
        super.onDestroy()
    }

    companion object {
        @Volatile
        var instance: GatekeeperService? = null
    }
}
