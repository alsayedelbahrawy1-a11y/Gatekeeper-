package com.alsayed.gatekeeper

import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import android.view.accessibility.AccessibilityEvent

/**
 * خدمة إمكانية الوصول: بتعرف التطبيق اللي مفتوح قدام المستخدم، بتحسب وقته،
 * ولما الوقت المسموح يخلص بتفتح شاشة الحجب (BlockActivity).
 */
class GatekeeperService : AccessibilityService() {

    companion object {
        @Volatile
        var running: Boolean = false

        private const val SYSTEM_UI = "com.android.systemui"
    }

    private var activeAppPkg: String = ""
    private var lastTickAt: Long = 0L
    private var lastKickPkg: String = ""
    private var lastKickAt: Long = 0L

    private val handler = Handler(Looper.getMainLooper())

    private val ticker = object : Runnable {
        override fun run() {
            tick()
            handler.postDelayed(this, 1000L)
        }
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        running = true
        lastTickAt = SystemClock.elapsedRealtime()
        handler.postDelayed(ticker, 1000L)
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        val e = event ?: return
        if (e.eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) return

        val pkg = e.packageName?.toString() ?: return
        // تطبيقنا هو نفسه ولا الـsystem ui مش مستهدفين.
        if (pkg == packageName || pkg == SYSTEM_UI) return

        if (pkg != activeAppPkg) {
            flushActive()
            activeAppPkg = pkg
        }
    }

    override fun onInterrupt() {}

    override fun onUnbind(intent: Intent?): Boolean {
        running = false
        handler.removeCallbacks(ticker)
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        running = false
        handler.removeCallbacks(ticker)
        super.onDestroy()
    }

    /** يحسب الوقت اللي فات على التطبيق اللي كان مفتوح قبل التبديل. */
    private fun flushActive() {
        val now = SystemClock.elapsedRealtime()
        val delta = (now - lastTickAt) / 1000L
        lastTickAt = now
        if (delta <= 0L) return
        if (activeAppPkg.isEmpty()) return
        if (!Prefs.isRestricted(this, activeAppPkg)) return
        Prefs.addUsageSeconds(this, activeAppPkg, delta.toInt())
    }

    private fun tick() {
        val now = SystemClock.elapsedRealtime()
        val delta = (now - lastTickAt) / 1000L
        lastTickAt = now

        val power = getSystemService(POWER_SERVICE) as? PowerManager
        if (power != null && !power.isInteractive) return
        if (delta <= 0L) return
        if (activeAppPkg.isEmpty()) return
        if (!Prefs.isRestricted(this, activeAppPkg)) return

        Prefs.addUsageSeconds(this, activeAppPkg, delta.toInt())

        if (Prefs.isBypassed(this, activeAppPkg)) return
        if (Prefs.remainingSeconds(this, activeAppPkg) > 0) return

        kickOut()
    }

    private fun kickOut() {
        if (BlockActivity.visible) return

        // rootInActiveWindow ممكن يكون null في الفيديو ملء الشاشة، فبنرجع لآخر تطبيق معروف.
        val activePkg = rootInActiveWindow?.packageName?.toString() ?: activeAppPkg
        if (activePkg == packageName) return
        if (!Prefs.isRestricted(this, activePkg)) return
        if (Prefs.isBypassed(this, activePkg)) return

        val now = System.currentTimeMillis()
        if (activePkg == lastKickPkg && now - lastKickAt < 3000L) return
        lastKickPkg = activePkg
        lastKickAt = now

        val intent = Intent(this, BlockActivity::class.java)
        intent.addFlags(
            Intent.FLAG_ACTIVITY_NEW_TASK or
                Intent.FLAG_ACTIVITY_CLEAR_TOP or
                Intent.FLAG_ACTIVITY_EXCLUDE_FROM_RECENTS
        )
        intent.putExtra(BlockActivity.EXTRA_PACKAGE, activePkg)
        intent.putExtra(BlockActivity.EXTRA_LABEL, appLabel(activePkg))
        try {
            startActivity(intent)
        } catch (e: Exception) {
            // لو الأندرويد رفض يفتح الشاشة، منكسرش الخدمة.
        }
    }

    private fun appLabel(pkg: String): String = try {
        val pm = packageManager
        pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString()
    } catch (e: Exception) {
        pkg
    }
}
