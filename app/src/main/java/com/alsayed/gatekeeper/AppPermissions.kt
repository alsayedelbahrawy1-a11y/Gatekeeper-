package com.alsayed.gatekeeper

import android.app.AlarmManager
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.app.NotificationManagerCompat

/**
 * الأذونات اللي مالهاش سويتش واضح جوه التطبيق: الإشعارات (أندرويد ١٣ وطالع)،
 * المنبّهات الدقيقة (أندرويد ١٢ وطالع)، وصلاحية عدم الإزعاج (اختيارية).
 */
object AppPermissions {

    /** حالة إذن واحد زي ما النظام بيقولها دلوقتي. */
    enum class State(val label: String) {
        ON("On"),
        OFF("Off"),
        NOT_NEEDED("Not needed")
    }

    private fun notificationsSupported(): Boolean =
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU

    private fun exactAlarmsSupported(): Boolean =
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.S

    fun notificationsState(context: Context): State {
        if (!notificationsSupported()) return State.NOT_NEEDED
        val enabled = try {
            NotificationManagerCompat.from(context).areNotificationsEnabled()
        } catch (_: Throwable) {
            true
        }
        return if (enabled) State.ON else State.OFF
    }

    fun exactAlarmsState(context: Context): State {
        if (!exactAlarmsSupported()) return State.NOT_NEEDED
        val manager = context.getSystemService(AlarmManager::class.java)
        val allowed = try {
            manager?.canScheduleExactAlarms() ?: false
        } catch (_: Throwable) {
            false
        }
        return if (allowed) State.ON else State.OFF
    }

    fun dndPolicyState(context: Context): State {
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
            ?: return State.OFF
        val granted = try {
            manager.isNotificationPolicyAccessGranted
        } catch (_: Throwable) {
            false
        }
        return if (granted) State.ON else State.OFF
    }

    /** أسماء الأذونات الناقصة الأساسية، جاهزة للعرض في الديالوج. */
    fun missingLabels(context: Context): List<String> {
        val missing = ArrayList<String>(2)
        if (notificationsState(context) == State.OFF) missing.add("Notifications")
        if (exactAlarmsState(context) == State.OFF) missing.add("Exact alarms")
        return missing
    }

    fun openNotificationSettings(context: Context) {
        val appIntent = Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
            putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        val fallback = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
            data = Uri.parse("package:${context.packageName}")
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        try {
            context.startActivity(appIntent)
        } catch (_: Throwable) {
            try {
                context.startActivity(fallback)
            } catch (_: Throwable) {
            }
        }
    }

    fun openExactAlarmSettings(context: Context) {
        val exact = Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM).apply {
            data = Uri.parse("package:${context.packageName}")
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        try {
            context.startActivity(exact)
        } catch (_: Throwable) {
            try {
                context.startActivity(Intent(Settings.ACTION_SETTINGS).apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) })
            } catch (_: Throwable) {
            }
        }
    }

    fun openDndSettings(context: Context) {
        val intent = Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        try {
            context.startActivity(intent)
        } catch (_: Throwable) {
            try {
                context.startActivity(Intent(Settings.ACTION_SETTINGS).apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) })
            } catch (_: Throwable) {
            }
        }
    }

    fun openAppSettingsSection(context: Context) {
        val intent = Intent(context, MainActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            putExtra(MainActivity.EXTRA_OPEN_PERMISSIONS, true)
        }
        try {
            context.startActivity(intent)
        } catch (_: Throwable) {
        }
    }
}
