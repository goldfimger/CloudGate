package com.example.ui

import android.view.View
import android.view.Window
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat

/**
 * Edge-to-edge WindowInsets helper compatible with Android 8.0 through Android 15+.
 */
object InsetsHelper {

    fun applyChromeInsets(topBar: View, bottomBar: View) {
        val topInitialPadding = topBar.paddingTop
        val topStartPadding = topBar.paddingStart
        val topEndPadding = topBar.paddingEnd
        val bottomInitialPadding = bottomBar.paddingBottom

        ViewCompat.setOnApplyWindowInsetsListener(topBar) { view, insets ->
            val bars = insets.getInsets(
                WindowInsetsCompat.Type.statusBars() or WindowInsetsCompat.Type.displayCutout()
            )
            view.setPaddingRelative(
                topStartPadding + bars.left,
                topInitialPadding + bars.top,
                topEndPadding + bars.right,
                view.paddingBottom
            )
            insets
        }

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

    fun setImmersiveFullscreen(window: Window, enabled: Boolean) {
        val controller = WindowInsetsControllerCompat(window, window.decorView)
        if (enabled) {
            controller.systemBarsBehavior =
                WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            controller.hide(WindowInsetsCompat.Type.systemBars())
        } else {
            controller.show(WindowInsetsCompat.Type.systemBars())
        }
    }
}
