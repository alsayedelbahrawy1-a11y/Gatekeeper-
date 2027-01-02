package com.alsayed.gatekeeper

import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager

enum class AppIconMode(val key: String, val label: String) {
    AUTO("auto", "Auto"),
    DARK("dark", "Dark"),
    LIGHT("light", "Light");

    companion object {
        fun fromKey(raw: String?): AppIconMode = values().firstOrNull { it.key == raw } ?: AUTO
    }
}

object IconThemeSwitcher {
    private const val PREF_FILE = "gatekeeper_ui_prefs"
    private const val KEY_MODE = "app_icon_mode"

    fun current(context: Context): AppIconMode {
        val raw = context.getSharedPreferences(PREF_FILE, Context.MODE_PRIVATE)
            .getString(KEY_MODE, AppIconMode.AUTO.key)
        return AppIconMode.fromKey(raw)
    }

    fun apply(context: Context, mode: AppIconMode) {
        val app = context.applicationContext
        app.getSharedPreferences(PREF_FILE, Context.MODE_PRIVATE)
            .edit().putString(KEY_MODE, mode.key).apply()
        val pm = app.packageManager
        val pkg = app.packageName
        val aliases = listOf(
            AppIconMode.AUTO to "$pkg.LauncherAuto",
            AppIconMode.DARK to "$pkg.LauncherDark",
            AppIconMode.LIGHT to "$pkg.LauncherLight"
        )
        // Enable the chosen alias BEFORE disabling the others, so a failure can never leave
        // the app with no launcher entry at all.
        val chosen = aliases.firstOrNull { it.first == mode } ?: aliases.first()
        try {
            pm.setComponentEnabledSetting(
                ComponentName(pkg, chosen.second),
                PackageManager.COMPONENT_ENABLED_STATE_ENABLED,
                PackageManager.DONT_KILL_APP
            )
        } catch (_: Throwable) {
            return
        }
        for ((m, cls) in aliases) {
            if (m == chosen.first) continue
            try {
                pm.setComponentEnabledSetting(
                    ComponentName(pkg, cls),
                    PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
                    PackageManager.DONT_KILL_APP
                )
            } catch (_: Throwable) {
            }
        }
    }
}
