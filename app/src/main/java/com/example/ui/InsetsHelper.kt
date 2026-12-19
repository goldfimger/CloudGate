package com.example.ui

import android.os.Build
import android.view.View
import android.view.Window
import android.view.WindowManager
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat

/**
 * Edge-to-edge WindowInsets helper compatible with Android 8.0 through Android 15+.
 * Supports clean fullscreen top display (hiding the status bar with transient swipe reveal)
 * while keeping the compact bottom dock safely above navigation gestures and the keyboard.
 */
object InsetsHelper {

    fun applyBottomBarInsets(bottomBar: View) {
        val bottomInitialPadding = bottomBar.paddingBottom

        ViewCompat.setOnApplyWindowInsetsListener(bottomBar) { view, insets ->
            val navBars = insets.getInsets(WindowInsetsCompat.Type.navigationBars())
            val ime = insets.getInsets(WindowInsetsCompat.Type.ime())
            val bottom = maxOf(navBars.bottom, ime.bottom)
            view.setPaddingRelative(
                navBars.left,
                view.paddingTop,
                navBars.right,
                bottomInitialPadding + bottom
            )
            insets
        }
    }

    /**
     * Hides the top status bar so web content enjoys a clean, unobstructed fullscreen top edge.
     * Swiping down from the top transiently reveals the status bar.
     */
    fun applyCleanTopFullscreen(window: Window) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            window.attributes = window.attributes.apply {
                layoutInDisplayCutoutMode =
                    WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            }
        }
        val controller = WindowInsetsControllerCompat(window, window.decorView)
        controller.systemBarsBehavior =
            WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        controller.hide(WindowInsetsCompat.Type.statusBars())
    }

    /**
     * Toggles full immersive mode (both status bar and navigation bar hidden) for
     * fullscreen media playback via WebChromeClient.onShowCustomView.
     */
    fun setImmersiveFullscreen(window: Window, enabled: Boolean) {
        val controller = WindowInsetsControllerCompat(window, window.decorView)
        controller.systemBarsBehavior =
            WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        if (enabled) {
            controller.hide(WindowInsetsCompat.Type.systemBars())
        } else {
            controller.show(WindowInsetsCompat.Type.navigationBars())
            controller.hide(WindowInsetsCompat.Type.statusBars())
        }
    }
}
