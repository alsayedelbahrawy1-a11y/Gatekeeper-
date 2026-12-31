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
        val manager = app.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
        val granted = try {
            manager.isNotificationPolicyAccessGranted
        } catch (_: Throwable) {
            false
        }
        // الإذن مش موجود: بنسيب العلامة زي ما هي، عشان الاسترجاع يتم لما الإذن يرجع مش يضيع.
        if (!granted) return
        val current = try {
            manager.currentInterruptionFilter
        } catch (_: Throwable) {
            -1
        }
        // لو المستخدم غيّر الوضع بإيده في نص الجلسة، قراره هو اللي يمشي ومش بنرجّع حاجة.
        if (current != NotificationManager.INTERRUPTION_FILTER_PRIORITY) {
            Prefs.clearDndApplied(app)
            return
        }
        val prev = Prefs.getDndPrevFilter(app).let {
            if (it == -1) NotificationManager.INTERRUPTION_FILTER_ALL else it
        }
        val restored = try {
            manager.setInterruptionFilter(prev)
            true
        } catch (_: Throwable) {
            false
        }
        if (restored) Prefs.clearDndApplied(app)
    }
}
