package com.alsayed.gatekeeper

import android.app.NotificationManager
import android.content.Context

/**
 * مزامنة اختيارية لوضع عدم الإزعاج مع جلسة التركيز:
 * لو المستخدم مشغّل DND بإيده أصلًا، التطبيق مبيلمسوش ولا بيغيّره.
 */
object DndSync {

    fun sync(context: Context, shouldBeActive: Boolean) {
        val app = context.applicationContext
        val manager = app.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
        val enabled = Prefs.isDndSyncEnabled(app)
        val granted = try {
            manager.isNotificationPolicyAccessGranted
        } catch (_: Throwable) {
            false
        }

        if (!enabled || !granted) {
            if (Prefs.isDndSetByApp(app)) {
                restoreIfNeeded(app)
            }
            return
        }

        if (shouldBeActive) {
            if (!Prefs.isDndSetByApp(app)) {
                try {
                    val current = manager.currentInterruptionFilter
                    // لو الهاتف بالفعل في وضع كتم/أولوية/منبّهات يدوياً، نسيبه زي ما هو.
                    if (current == NotificationManager.INTERRUPTION_FILTER_ALL) {
                        Prefs.markDndApplied(app, current)
                        manager.setInterruptionFilter(NotificationManager.INTERRUPTION_FILTER_PRIORITY)
                    }
                } catch (_: Throwable) {
                }
            }
        } else {
            restoreIfNeeded(app)
        }
    }

    fun restoreIfNeeded(context: Context) {
        val app = context.applicationContext
        if (!Prefs.isDndSetByApp(app)) return
        val prev = Prefs.getDndPrevFilter(app).let {
            if (it == -1) NotificationManager.INTERRUPTION_FILTER_ALL else it
        }
        Prefs.clearDndApplied(app)
        val manager = app.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
        try {
            if (manager.isNotificationPolicyAccessGranted) {
                manager.setInterruptionFilter(prev)
            }
        } catch (_: Throwable) {
        }
    }
}
