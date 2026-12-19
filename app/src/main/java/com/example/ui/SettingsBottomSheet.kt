package com.example.ui

import android.content.Context
import android.view.LayoutInflater
import com.example.BuildConfig
import com.example.R
import com.example.browser.BrowserPreferences
import com.example.browser.ThemeMode
import com.example.databinding.SheetSettingsBinding
import com.example.diagnostics.DiagnosticsProvider
import com.google.android.material.bottomsheet.BottomSheetBehavior
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.android.material.dialog.MaterialAlertDialogBuilder

/**
 * Native Material 3 settings, privacy controls, and runtime diagnostics sheet.
 */
object SettingsBottomSheet {

    interface Callbacks {
        fun onDesktopModeToggled(enabled: Boolean)
        fun onThemeModeSelected(mode: ThemeMode)
        fun onDownloadSubfolderToggled(enabled: Boolean)
        fun onOpenDownloadsRequested()
        fun onClearCacheRequested()
        fun onClearCookiesConfirmed()
        fun onShowDisclaimerRequested()
    }

    fun show(
        context: Context,
        preferences: BrowserPreferences,
        downloadCount: Int,
        rendererRecoveryCount: Int,
        callbacks: Callbacks
    ) {
        val dialog = BottomSheetDialog(context)
        val binding = SheetSettingsBinding.inflate(LayoutInflater.from(context))
        dialog.setContentView(binding.root)
        dialog.behavior.state = BottomSheetBehavior.STATE_EXPANDED
        dialog.behavior.skipCollapsed = true

        binding.btnCloseSettings.setOnClickListener { dialog.dismiss() }

        // Browser settings
        binding.switchDesktopMode.isChecked = preferences.isDesktopMode
        binding.switchDesktopMode.setOnCheckedChangeListener { _, isChecked ->
            callbacks.onDesktopModeToggled(isChecked)
        }

        val initialThemeButton = when (preferences.themeMode) {
            ThemeMode.SYSTEM -> R.id.btnThemeSystem
            ThemeMode.LIGHT -> R.id.btnThemeLight
            ThemeMode.DARK -> R.id.btnThemeDark
        }
        binding.themeToggleGroup.check(initialThemeButton)
        binding.themeToggleGroup.addOnButtonCheckedListener { _, checkedId, isChecked ->
            if (!isChecked) return@addOnButtonCheckedListener
            val mode = when (checkedId) {
                R.id.btnThemeLight -> ThemeMode.LIGHT
                R.id.btnThemeDark -> ThemeMode.DARK
                else -> ThemeMode.SYSTEM
            }
            if (mode != preferences.themeMode) {
                dialog.dismiss()
                callbacks.onThemeModeSelected(mode)
            }
        }

        fun updateSubfolderDesc(enabled: Boolean) {
            binding.downloadSubfolderDesc.text = context.getString(
                if (enabled) R.string.settings_download_subfolder_desc_on
                else R.string.settings_download_subfolder_desc_off
            )
        }
        binding.switchDownloadSubfolder.isChecked = preferences.useDownloadSubfolder
        updateSubfolderDesc(preferences.useDownloadSubfolder)
        binding.switchDownloadSubfolder.setOnCheckedChangeListener { _, isChecked ->
            updateSubfolderDesc(isChecked)
            callbacks.onDownloadSubfolderToggled(isChecked)
        }

        // Data & Privacy
        binding.downloadsCountText.text =
            context.getString(R.string.settings_open_downloads_desc, downloadCount)
        binding.rowOpenDownloads.setOnClickListener {
            dialog.dismiss()
            callbacks.onOpenDownloadsRequested()
        }
        binding.rowClearCache.setOnClickListener {
            callbacks.onClearCacheRequested()
        }
        binding.rowClearCookies.setOnClickListener {
            MaterialAlertDialogBuilder(context)
                .setTitle(R.string.clear_cookies_confirm_title)
                .setMessage(R.string.clear_cookies_confirm_body)
                .setNegativeButton(R.string.action_cancel, null)
                .setPositiveButton(R.string.action_clear_session) { _, _ ->
                    dialog.dismiss()
                    callbacks.onClearCookiesConfirmed()
                }
                .show()
        }

        // Diagnostics snapshot (no cookies, URLs, or credentials accessed)
        val diag = DiagnosticsProvider.capture(context, rendererRecoveryCount)
        val supported = context.getString(R.string.diag_supported)
        val notSupported = context.getString(R.string.diag_not_supported)
        binding.diagText.text = buildString {
            appendLine("${context.getString(R.string.diag_webview_provider)}: ${diag.webViewProviderPackage}")
            appendLine("${context.getString(R.string.diag_webview_version)}: ${diag.webViewVersion}")
            appendLine("${context.getString(R.string.diag_android_version)}: Android ${diag.androidRelease} (API ${diag.sdkInt}) • ${diag.deviceLabel}")
            appendLine("${context.getString(R.string.diag_ram_title)}: Heap ${diag.appHeapUsedMb}/${diag.appHeapMaxMb} MB • Host PSS ${diag.hostPssMb} MB")
            appendLine("Device RAM: ${diag.deviceAvailRamMb}/${diag.deviceTotalRamMb} MB free${if (diag.isLowMemory) " (LOW)" else ""}")
            appendLine("${context.getString(R.string.diag_safe_browsing)}: ${if (diag.safeBrowsingSupported) supported else notSupported}")
            appendLine("${context.getString(R.string.diag_webauthn)}: ${if (diag.webAuthnSupported) "$supported (DAL required)" else notSupported}")
            appendLine("${context.getString(R.string.diag_darkening)}: ${if (diag.algorithmicDarkeningSupported) supported else notSupported}")
            append("${context.getString(R.string.diag_renderer_restarts)}: ${diag.rendererRecoveryCount}")
        }

        // Security & About
        binding.aboutVersionText.text = context.getString(R.string.about_version, BuildConfig.VERSION_NAME)
        binding.btnViewDisclaimer.setOnClickListener {
            dialog.dismiss()
            callbacks.onShowDisclaimerRequested()
        }

        dialog.show()
    }
}
