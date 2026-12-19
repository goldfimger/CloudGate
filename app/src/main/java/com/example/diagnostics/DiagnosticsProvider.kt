package com.example.diagnostics

import android.app.ActivityManager
import android.content.Context
import android.os.Build
import android.os.Debug
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature

/**
 * Collects privacy-safe runtime diagnostics for the Settings & Diagnostics sheet.
 * Never reads cookies, URLs, passwords, or private user content.
 */
object DiagnosticsProvider {

    data class DiagnosticsSnapshot(
        val webViewProviderPackage: String,
        val webViewVersion: String,
        val androidRelease: String,
        val sdkInt: Int,
        val deviceLabel: String,
        val appHeapUsedMb: Long,
        val appHeapMaxMb: Long,
        val hostPssMb: Long,
        val deviceAvailRamMb: Long,
        val deviceTotalRamMb: Long,
        val isLowMemory: Boolean,
        val safeBrowsingSupported: Boolean,
        val webAuthnSupported: Boolean,
        val algorithmicDarkeningSupported: Boolean,
        val rendererRecoveryCount: Int
    )

    fun capture(context: Context, rendererRecoveryCount: Int): DiagnosticsSnapshot {
        val pkgInfo = WebViewCompat.getCurrentWebViewPackage(context)
        val runtime = Runtime.getRuntime()
        val heapUsedMb = (runtime.totalMemory() - runtime.freeMemory()) / BYTES_PER_MB
        val heapMaxMb = runtime.maxMemory() / BYTES_PER_MB

        val debugMem = Debug.MemoryInfo()
        Debug.getMemoryInfo(debugMem)
        val hostPssMb = debugMem.totalPss / KB_PER_MB

        val activityManager = context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        val memInfo = ActivityManager.MemoryInfo()
        activityManager.getMemoryInfo(memInfo)

        return DiagnosticsSnapshot(
            webViewProviderPackage = pkgInfo?.packageName ?: "Unavailable",
            webViewVersion = pkgInfo?.versionName ?: "Unavailable",
            androidRelease = Build.VERSION.RELEASE ?: "?",
            sdkInt = Build.VERSION.SDK_INT,
            deviceLabel = "${Build.MANUFACTURER} ${Build.MODEL}",
            appHeapUsedMb = heapUsedMb,
            appHeapMaxMb = heapMaxMb,
            hostPssMb = hostPssMb,
            deviceAvailRamMb = memInfo.availMem / BYTES_PER_MB,
            deviceTotalRamMb = memInfo.totalMem / BYTES_PER_MB,
            isLowMemory = memInfo.lowMemory,
            safeBrowsingSupported = WebViewFeature.isFeatureSupported(WebViewFeature.SAFE_BROWSING_ENABLE),
            webAuthnSupported = WebViewFeature.isFeatureSupported(WebViewFeature.WEB_AUTHENTICATION),
            algorithmicDarkeningSupported = WebViewFeature.isFeatureSupported(WebViewFeature.ALGORITHMIC_DARKENING),
            rendererRecoveryCount = rendererRecoveryCount
        )
    }

    private const val BYTES_PER_MB = 1024L * 1024L
    private const val KB_PER_MB = 1024L
}
