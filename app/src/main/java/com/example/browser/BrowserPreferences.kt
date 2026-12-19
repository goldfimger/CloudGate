package com.example.browser

import android.content.Context
import android.content.SharedPreferences

/**
 * Lightweight SharedPreferences wrapper for non-sensitive UI preferences only.
 * Never stores credentials, cookies, tokens, or browsing history.
 */
class BrowserPreferences(context: Context) {

    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    var isDesktopMode: Boolean
        get() = prefs.getBoolean(KEY_DESKTOP_MODE, false)
        set(value) = prefs.edit().putBoolean(KEY_DESKTOP_MODE, value).apply()

    var themeMode: ThemeMode
        get() = ThemeMode.fromKey(prefs.getString(KEY_THEME_MODE, ThemeMode.SYSTEM.key))
        set(value) = prefs.edit().putString(KEY_THEME_MODE, value.key).apply()

    var useDownloadSubfolder: Boolean
        get() = prefs.getBoolean(KEY_DOWNLOAD_SUBFOLDER, true)
        set(value) = prefs.edit().putBoolean(KEY_DOWNLOAD_SUBFOLDER, value).apply()

    var disclaimerAccepted: Boolean
        get() = prefs.getBoolean(KEY_DISCLAIMER_ACCEPTED, false)
        set(value) = prefs.edit().putBoolean(KEY_DISCLAIMER_ACCEPTED, value).apply()

    companion object {
        private const val PREFS_NAME = "cloudgate_prefs"
        private const val KEY_DESKTOP_MODE = "desktop_mode"
        private const val KEY_THEME_MODE = "theme_mode"
        private const val KEY_DOWNLOAD_SUBFOLDER = "download_subfolder"
        private const val KEY_DISCLAIMER_ACCEPTED = "disclaimer_accepted"
    }
}
