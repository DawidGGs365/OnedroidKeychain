package com.dawidggs.onedroidkeychain.ui

import android.content.Context
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.content.edit

/**
 * Plain (unencrypted) SharedPreferences for non-sensitive UI settings such as
 * the colour theme.  Theme mode is intentionally NOT stored in
 * EncryptedSharedPreferences because (a) it is not sensitive and (b) it must
 * be readable before the vault is unlocked so it can be applied at cold start.
 */
object UiPrefsManager {

    enum class ThemeMode(val delegateMode: Int) {
        SYSTEM(AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM),
        LIGHT(AppCompatDelegate.MODE_NIGHT_NO),
        DARK(AppCompatDelegate.MODE_NIGHT_YES);

        companion object {
            fun fromString(s: String?) = entries.firstOrNull { it.name == s } ?: SYSTEM
        }
    }

    private const val PREF_FILE             = "ui_prefs"
    private const val KEY_THEME             = "theme_mode"
    private const val KEY_SECURITY_CHECKUP  = "security_checkup_enabled"

    private fun prefs(context: Context) =
        context.getSharedPreferences(PREF_FILE, Context.MODE_PRIVATE)

    fun getThemeMode(context: Context): ThemeMode =
        ThemeMode.fromString(prefs(context).getString(KEY_THEME, null))

    fun setThemeMode(context: Context, mode: ThemeMode) {
        prefs(context).edit { putString(KEY_THEME, mode.name) }
        AppCompatDelegate.setDefaultNightMode(mode.delegateMode)
    }

    fun isSecurityCheckupEnabled(context: Context): Boolean =
        prefs(context).getBoolean(KEY_SECURITY_CHECKUP, true)

    fun setSecurityCheckupEnabled(context: Context, enabled: Boolean) {
        prefs(context).edit { putBoolean(KEY_SECURITY_CHECKUP, enabled) }
    }

    /** Call once in Application.onCreate() before any Activity is created. */
    fun applyTheme(context: Context) {
        AppCompatDelegate.setDefaultNightMode(getThemeMode(context).delegateMode)
    }
}