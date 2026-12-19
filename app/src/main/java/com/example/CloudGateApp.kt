package com.example

import android.app.Application
import androidx.appcompat.app.AppCompatDelegate
import com.example.browser.BrowserPreferences
import com.example.browser.ThemeMode

/**
 * Lightweight Application entry point for CloudGate.
 * Applies the persisted day/night preference before any Activity is created
 * and avoids spawning background services or heavy SDK initializers.
 */
class CloudGateApp : Application() {

    override fun onCreate() {
        super.onCreate()
        val preferences = BrowserPreferences(this)
        AppCompatDelegate.setDefaultNightMode(preferences.themeMode.toNightMode())
    }

    private fun ThemeMode.toNightMode(): Int = when (this) {
        ThemeMode.SYSTEM -> AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM
        ThemeMode.LIGHT -> AppCompatDelegate.MODE_NIGHT_NO
        ThemeMode.DARK -> AppCompatDelegate.MODE_NIGHT_YES
    }
}
