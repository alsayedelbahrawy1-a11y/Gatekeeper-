package com.alsayed.gatekeeper

import android.accessibilityservice.AccessibilityService
import android.content.Context
import android.content.Intent
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityWindowInfo
import android.view.inputmethod.InputMethodManager
import android.widget.Toast

/**
 * خدمة إمكانية الوصول — نموذج 1.3: التطبيق المقيد مقفول من الأول.
 *
 * أي فتح لتطبيق مقيد بيروح على طول لشاشة الحجب، ومفيش «وقت مسموح يومي» يتصرف.
 * الـGatekeeper بس هو اللي بيديك نافذة فتح بالدقايق لما يوافق على سببك، والخدمة
 * بتراقب النافذة دي: أول ما تخلص، بتطردك بره التطبيق، وأول فتح بعده بيرجع للحجب.
 *
 * بنقرا التطبيق اللي قدام المستخدم من النوافذ نفسها كل ثانية (مش من أحداث النافذة بس)
 * عشان يوتيوب في الفيديو ملء الشاشة ما يهربش من الحساب.
 */
class GatekeeperService : AccessibilityService() {

    companion object {
        @Volatile
        var running: Boolean = false

        /** نفس الخدمة الشغالة، عشان BlockActivity تعرّفها إن الـGatekeeper فتح نافذة. */
        @Volatile
        var instance: GatekeeperService? = null

        private const val SYSTEM_UI = "com.android.systemui"

        /** الاحتياطي: بعد كده بنعمل HOME تاني لو شاشة الحجب مظهرتش والتطبيق لسه ظاهر. */
        private const val BLOCK_FALLBACK_MS = 700L

        /** أقصى تكرار لنفس الشاشة، عشان كل حدث نافذة ميعملش عشر محاولات. */
        private const val BLOCK_COOLDOWN_MS = 500L
    }

    private var activeAppPkg: String = ""
    private var lastTickAt: Long = 0L
    private var lastBlockPkg: String = ""
    private var lastBlockAt: Long = 0L

    private val handler = Handler(Looper.getMainLooper())

    /** مؤقت احتياطي لكل تطبيق، عشان نهاية نافذة الفتح متعتمدش على العدّاد بس. */
    private val backstopTasks = HashMap<String, Runnable>()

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

        // أي نافذة فتح لسه شغالة: بنحط مؤقت على نهايتها.
        for (pkg in Prefs.blockedPackages(this)) {
            if (Prefs.isUnlocked(this, pkg)) scheduleBackstop(pkg)
        }
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        val e = event ?: return
        when (e.eventType) {
            AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED -> {
                val pkg = e.packageName?.toString() ?: return
                if (isIgnorablePkg(pkg)) return
                onForegroundPkg(pkg)
            }

            // نافذة اتغيّرت من غير حدث حالة (فيديو ملء الشاشة، تطبيق رجع من الخلفية).
            AccessibilityEvent.TYPE_WINDOWS_CHANGED -> {
                val pkg = currentForegroundPkg() ?: return
                if (isIgnorablePkg(pkg)) return
                onForegroundPkg(pkg)
            }
        }
    }

    /**
     * التطبيق اللي قدام المستخدم بقى pkg.
     * لو مقيد ومفيش نافذة فتح شغالة: شاشة الحجب على طول.
     */
    private fun onForegroundPkg(pkg: String) {
        if (pkg != activeAppPkg) {
            flushActive()
            activeAppPkg = pkg
        }

        if (!Prefs.isRestricted(this, pkg)) return
        if (Prefs.isUnlocked(this, pkg)) {
            // نافذة فتح شغالة: بنسيب المستخدم يكمل وبنحط مؤقت على نهايتها.
            scheduleBackstop(pkg)
            return
        }

        // مقفول: مفيش وقت بيتحسب، وشاشة الحجب بتظهر على طول.
        activeAppPkg = ""
        enforceBlock(pkg)
    }

    override fun onInterrupt() {}

    override fun onUnbind(intent: Intent?): Boolean {
        running = false
        if (instance === this) instance = null
        handler.removeCallbacks(ticker)
        for (task in backstopTasks.values) handler.removeCallbacks(task)
        backstopTasks.clear()
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        running = false
        if (instance === this) instance = null
        handler.removeCallbacks(ticker)
        for (task in backstopTasks.values) handler.removeCallbacks(task)
        backstopTasks.clear()
        super.onDestroy()
    }

    // ---------------- التطبيق اللي قدام المستخدم ----------------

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

    /** باكدج النافذة النشطة دلوقتي، أو null لو مش معروف. */
    private fun currentForegroundPkg(): String? {
        foregroundFromWindows()?.let { return it }
        try {
            val active = rootInActiveWindow?.packageName?.toString()
            if (!active.isNullOrEmpty()) return active
        } catch (e: Exception) {
        }
        return activeAppPkg.ifEmpty { null }
    }

    /**
     * التطبيق اللي فعلاً قدام المستخدم، من قائمة النوافذ نفسها.
     * ده اللي بيمسك يوتيوب في الفيديو ملء الشاشة: النافذة بتفضل APPLICATION
     * ونشطة، بس أحداث حالة النافذة مبتجيش كل ثانية.
     */
    private fun foregroundFromWindows(): String? {
        try {
            val wins = windows ?: return null
            for (w in wins) {
                try {
                    if (w == null || w.type != AccessibilityWindowInfo.TYPE_APPLICATION) continue
                    if (!w.isActive && !w.isFocused) continue
                    val pkg = w.root?.packageName?.toString()
                    if (!pkg.isNullOrEmpty()) return pkg
                } catch (e: Exception) {
                    // نافذة اتقفلت في النص.
                }
            }
        } catch (e: Exception) {
            // مفيش صلاحية نوافذ.
        }
        return null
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

    // ---------------- الحجب ----------------

    /**
     * بتفتح شاشة الحجب على طول. بتتنادى من كل حدث نافذة على تطبيق مقيد مفيهوش
     * نافذة فتح، ومن العدّاد لو التطبيق ظهر من غير حدث.
     */
    fun enforceBlock(targetPkg: String) {
        if (targetPkg.isEmpty()) return
        if (BlockActivity.visible) return
        if (!Prefs.isBlockedNow(this, targetPkg)) return

        val now = System.currentTimeMillis()
        if (targetPkg == lastBlockPkg && now - lastBlockAt < BLOCK_COOLDOWN_MS) return
        lastBlockPkg = targetPkg
        lastBlockAt = now

        val intent = Intent(this, BlockActivity::class.java)
        intent.addFlags(
            Intent.FLAG_ACTIVITY_NEW_TASK or
                Intent.FLAG_ACTIVITY_CLEAR_TOP or
                Intent.FLAG_ACTIVITY_EXCLUDE_FROM_RECENTS
        )
        intent.putExtra(BlockActivity.EXTRA_PACKAGE, targetPkg)
        intent.putExtra(BlockActivity.EXTRA_LABEL, appLabel(targetPkg))

        var started = false
        try {
            startActivity(intent)
            started = true
        } catch (e: Exception) {
            // الأندرويد رفض يفتح الشاشة (قيود تشغيل الأنشطة من الخلفية) — نطلع HOME.
        }

        if (!started) {
            performGlobalAction(GLOBAL_ACTION_HOME)
            Toast.makeText(applicationContext, "🛡️ التطبيق ده مقفول — افتح حارس التطبيقات", Toast.LENGTH_LONG).show()
            return
        }

        // احتياطي: لو شاشة الحجب مظهرتش (أو طلعت ورا فيديو ملء الشاشة)،
        // بنطلع HOME — الشاشة بتبقى في task لوحدها وبتظهر فوق الرئيسية.
        handler.postDelayed({
            val top = currentForegroundPkg()
            if (top == targetPkg) {
                performGlobalAction(GLOBAL_ACTION_HOME)
                Toast.makeText(applicationContext, "🛡️ التطبيق ده مقفول — افتح حارس التطبيقات", Toast.LENGTH_LONG).show()
            }
        }, BLOCK_FALLBACK_MS)
    }

    /** بتطرد المستخدم بره التطبيق لما نافذة الفتح تخلص. */
    private fun kickOut(targetPkg: String) {
        performGlobalAction(GLOBAL_ACTION_HOME)
        Toast.makeText(
            applicationContext,
            "⏰ وقت " + appLabel(targetPkg) + " خلص — ارجع للحارس لو محتاج تكمّل",
            Toast.LENGTH_LONG
        ).show()

        handler.postDelayed({
            if (isAppVisible(targetPkg)) {
                performGlobalAction(GLOBAL_ACTION_HOME)
            }
        }, 350L)
    }

    // ---------------- مؤقت نهاية نافذة الفتح ----------------

    /**
     * مؤقت بيتضرب مع نهاية النافذة، عشان لو التطبيق كان مفتوح وانت مش بتلمس الشاشة
     * (فيديو مثلًا) الطرد يحصل في وقته حتى لو العدّاد اتأخر.
     */
    fun scheduleBackstop(targetPkg: String) {
        if (targetPkg.isEmpty()) return
        handler.post {
            backstopTasks.remove(targetPkg)?.let { handler.removeCallbacks(it) }
            val remaining = Prefs.unlockRemainingMillis(this, targetPkg)
            if (remaining <= 0L) {
                onBackstop(targetPkg)
                return@post
            }
            val task = Runnable { onBackstop(targetPkg) }
            backstopTasks[targetPkg] = task
            handler.postDelayed(task, remaining + 300L)
        }
    }

    private fun onBackstop(targetPkg: String) {
        backstopTasks.remove(targetPkg)

        val remaining = Prefs.unlockRemainingMillis(this, targetPkg)
        if (remaining > 0L) {
            // النافذة اتمدّدت — نعيد الجدولة للمتبقي.
            val task = Runnable { onBackstop(targetPkg) }
            backstopTasks[targetPkg] = task
            handler.postDelayed(task, remaining + 300L)
            return
        }

        Prefs.clearExpiry(this, targetPkg)
        if (!isAppVisible(targetPkg)) return
        if (activeAppPkg == targetPkg) activeAppPkg = ""
        kickOut(targetPkg)
    }

    /**
     * بتتنادى من BlockActivity لما الـGatekeeper يوافق: التطبيق بقى له نافذة فتح،
     * فبنشيل كولداون الحجب وبنحط المؤقت على نهاية النافذة.
     */
    fun onUnlockGranted(targetPkg: String) {
        if (targetPkg.isEmpty()) return
        handler.post {
            lastBlockPkg = ""
            lastBlockAt = 0L
            scheduleBackstop(targetPkg)
        }
    }

    // ---------------- العدّاد ----------------

    /** يحسب الوقت اللي فات على التطبيق اللي كان مفتوح قبل التبديل. */
    private fun flushActive() {
        val now = SystemClock.elapsedRealtime()
        val delta = (now - lastTickAt) / 1000L
        lastTickAt = now
        if (delta <= 0L) return
        if (activeAppPkg.isEmpty()) return
        if (BlockActivity.visible) return
        if (!Prefs.isRestricted(this, activeAppPkg)) return
        if (!Prefs.isUnlocked(this, activeAppPkg)) return
        Prefs.addUsageSeconds(this, activeAppPkg, delta.toInt())
    }

    private fun tick() {
        val now = SystemClock.elapsedRealtime()
        val delta = (now - lastTickAt) / 1000L
        lastTickAt = now
        if (delta <= 0L) return

        // الشاشة اللي قدام المستخدم هي شاشة الحجب: مش بنحسب وقت ولا بنحجب تاني.
        if (BlockActivity.visible) return

        val power = getSystemService(POWER_SERVICE) as? PowerManager
        if (power != null && !power.isInteractive) return

        // كل ثانية بنتأكد مين قدام المستخدم من النوافذ، مش بس من آخر حدث
        // (يوتيوب في فيديو ملء الشاشة مش بيبعت أحداث حالة نافذة باستمرار).
        val foreground = foregroundFromWindows()
        val switched = foreground != null &&
            foreground != activeAppPkg &&
            !isIgnorablePkg(foreground)
        if (switched) {
            flushActive()
            activeAppPkg = foreground ?: activeAppPkg
        }

        val pkg = activeAppPkg
        if (pkg.isEmpty()) return
        if (!Prefs.isRestricted(this, pkg)) return

        if (Prefs.isUnlocked(this, pkg)) {
            // جوّه نافذة فتح: بنعدّي الوقت (للعرض بس).
            Prefs.addUsageSeconds(this, pkg, delta.toInt())
            return
        }

        // التطبيق مفتوح ومفيش نافذة شغالة: إما فتح جديد (نحجب)
        // أو النافذة لسه خلصت دلوقتي (نطرد بره).
        Prefs.clearExpiry(this, pkg)
        activeAppPkg = ""
        if (switched) {
            enforceBlock(pkg)
        } else {
            kickOut(pkg)
        }
    }

    private fun appLabel(pkg: String): String = try {
        val pm = packageManager
        pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString()
    } catch (e: Exception) {
        pkg
    }
}
