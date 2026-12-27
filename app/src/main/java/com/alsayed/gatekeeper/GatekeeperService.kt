package com.alsayed.gatekeeper

import android.accessibilityservice.AccessibilityService
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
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

            if (hasActiveUnlock) {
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
        if (anyActive) {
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
        if (pkg == lastBlockedPkg && now - lastKickTime < 700L) return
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
        performGlobalAction(GLOBAL_ACTION_HOME)
        val intent = Intent(this, BlockActivity::class.java).apply {
            addFlags(
                Intent.FLAG_ACTIVITY_NEW_TASK or
                    Intent.FLAG_ACTIVITY_CLEAR_TOP or
                    Intent.FLAG_ACTIVITY_SINGLE_TOP
            )
            putExtra(BlockActivity.EXTRA_PACKAGE, pkg)
        }
        startActivity(intent)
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
