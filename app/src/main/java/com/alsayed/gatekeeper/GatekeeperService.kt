package com.alsayed.gatekeeper

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.AccessibilityWindowInfo
import android.content.Context
import android.content.Intent
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import android.view.accessibility.AccessibilityEvent
import android.view.inputmethod.InputMethodManager
import android.widget.Toast

/**
 * خدمة إمكانية الوصول: بتعرف التطبيق اللي مفتوح قدام المستخدم، بتحسب وقته،
 * ولما الوقت المسموح يخلص بتفتح شاشة الحجب (BlockActivity).
 * وكمان بتجدول الطرد من التطبيق نفسه مع نهاية أي سماح مؤقت يديه الـGatekeeper.
 */
class GatekeeperService : AccessibilityService() {

    companion object {
        @Volatile
        var running: Boolean = false

        /** نفس الخدمة الشغالة، عشان BlockActivity تقدر تجدول الطرد أول ما تاخد الموافقة. */
        @Volatile
        var instance: GatekeeperService? = null

        private const val SYSTEM_UI = "com.android.systemui"

        /** الاحتياطي: بعد كده بنعمل HOME تاني لو التطبيق لسه ظاهر. */
        private const val KICK_FALLBACK_MS = 400L
    }

    private var activeAppPkg: String = ""
    private var lastTickAt: Long = 0L
    private var lastKickPkg: String = ""
    private var lastKickAt: Long = 0L

    private val handler = Handler(Looper.getMainLooper())

    /** مؤقت طرد لكل تطبيق، عشان إعادة الجدولة متعملش أكتر من مؤقت واحد. */
    private val kickTasks = HashMap<String, Runnable>()

    private val ticker = object : Runnable {
        override fun run() {
            tick()
            handler.postDelayed(this, 1000L)
        }
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
        running = true
        lastTickAt = SystemClock.elapsedRealtime()
        handler.removeCallbacks(ticker)
        handler.postDelayed(ticker, 1000L)

        // لو في سماح ساري من قبل ما الخدمة تتوصل تاني، بنجدول الطرد من جديد.
        for (pkg in Prefs.blockedPackages(this)) {
            if (Prefs.getExpiry(this, pkg) > System.currentTimeMillis()) scheduleKickout(pkg)
        }
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        val e = event ?: return
        if (e.eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) return

        val pkg = e.packageName?.toString() ?: return
        // الكيبورد واللانشر والسيستم وبتاعنا مش تطبيق قدام المستخدم.
        if (isIgnorablePkg(pkg)) return

        if (pkg != activeAppPkg) {
            flushActive()
            activeAppPkg = pkg
        }
    }

    override fun onInterrupt() {}

    override fun onUnbind(intent: Intent?): Boolean {
        running = false
        if (instance === this) instance = null
        handler.removeCallbacks(ticker)
        for (task in kickTasks.values) handler.removeCallbacks(task)
        kickTasks.clear()
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        running = false
        if (instance === this) instance = null
        handler.removeCallbacks(ticker)
        for (task in kickTasks.values) handler.removeCallbacks(task)
        kickTasks.clear()
        super.onDestroy()
    }

    // ---------------- التطبيق اللي قدام المستخدم ----------------

    /** الباكدجات اللي مش بتتحسب كتطبيق قدام المستخدم. */
    private fun isIgnorablePkg(pkg: String): Boolean {
        if (pkg.isEmpty()) return true
        if (pkg == packageName) return true
        if (pkg == SYSTEM_UI) return true
        if (pkg == homePackage()) return true
        if (isKeyboardPkg(pkg)) return true
        return false
    }

    private fun homePackage(): String = try {
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
        packageManager.resolveActivity(intent, 0)?.activityInfo?.packageName ?: ""
    } catch (e: Exception) {
        ""
    }

    private fun isKeyboardPkg(pkg: String): Boolean = try {
        val imm = getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager
        imm?.enabledInputMethodList?.any { it.packageName == pkg } ?: false
    } catch (e: Exception) {
        false
    }

    /**
     * هل التطبيق المستهدف ظاهر دلوقتي؟
     * rootInActiveWindow بيرجع null في الفيديو ملء الشاشة أو وقت ما الكيبورد مفتوح،
     * فبنفحص كل النوافذ الأول، وبعدين النافذة النشطة، وبعدين آخر تطبيق معروف.
     */
    fun isAppVisible(targetPkg: String): Boolean {
        if (targetPkg.isEmpty()) return false

        try {
            val wins = windows
            if (wins != null) {
                for (w in wins) {
                    try {
                        if (w == null || w.type != AccessibilityWindowInfo.TYPE_APPLICATION) continue
                        if (w.root?.packageName?.toString() == targetPkg) return true
                    } catch (e: Exception) {
                        // نافذة اتقفلت في النص — نكمل الباقي.
                    }
                }
            }
        } catch (e: Exception) {
            // مفيش صلاحية نوافذ — بنكمل بالطرق التانية.
        }

        try {
            if (rootInActiveWindow?.packageName?.toString() == targetPkg) return true
        } catch (e: Exception) {
        }

        return activeAppPkg == targetPkg
    }

    // ---------------- الطرد مع نهاية السماح ----------------

    /**
     * بيتنادى من BlockActivity أول ما الـGatekeeper يوافق: بيجدول الطرد مع نهاية المدة،
     * حتى لو المستخدم قفل الشاشة أو التطبيق راح في الخلفية ورجع.
     */
    fun scheduleKickout(targetPkg: String) {
        if (targetPkg.isEmpty()) return
        handler.post {
            kickTasks.remove(targetPkg)?.let { handler.removeCallbacks(it) }
            val remaining = Prefs.getExpiry(this, targetPkg) - System.currentTimeMillis()
            if (remaining <= 0L) {
                onKickTimer(targetPkg)
                return@post
            }
            val task = Runnable { onKickTimer(targetPkg) }
            kickTasks[targetPkg] = task
            handler.postDelayed(task, remaining)
        }
    }

    private fun onKickTimer(targetPkg: String) {
        kickTasks.remove(targetPkg)

        val remaining = Prefs.getExpiry(this, targetPkg) - System.currentTimeMillis()
        if (remaining > 500L) {
            // الوقت اتمدد وهو شغال (موافقة تانية) — نعيد الجدولة للمتبقي.
            val task = Runnable { onKickTimer(targetPkg) }
            kickTasks[targetPkg] = task
            handler.postDelayed(task, remaining)
            return
        }

        Prefs.clearExpiry(this, targetPkg)

        if (!isAppVisible(targetPkg)) return

        performGlobalAction(GLOBAL_ACTION_HOME)
        Toast.makeText(applicationContext, "⏰ وقتك خلص!", Toast.LENGTH_LONG).show()

        // احتياطي: في أجهزة بتتأخر في تنفيذ HOME، فبنعيدها كمان مرة.
        handler.postDelayed({
            if (isAppVisible(targetPkg)) performGlobalAction(GLOBAL_ACTION_HOME)
        }, KICK_FALLBACK_MS)
    }

    // ---------------- حساب الوقت ----------------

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
