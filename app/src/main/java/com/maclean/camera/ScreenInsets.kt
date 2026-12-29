package com.maclean.camera

import android.graphics.Color
import android.view.View
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat

/** Keeps a screen clear of the status bar, navigation bar and keyboard. */
@Suppress("DEPRECATION")
fun AppCompatActivity.applyScreenInsets(
    root: View,
    darkIcons: Boolean,
    onKeyboard: (visible: Boolean) -> Unit = {}
) {
    WindowCompat.setDecorFitsSystemWindows(window, false)
    window.statusBarColor = Color.TRANSPARENT
    window.navigationBarColor = Color.TRANSPARENT

    WindowCompat.getInsetsController(window, root).apply {
        isAppearanceLightStatusBars = darkIcons
        isAppearanceLightNavigationBars = darkIcons
    }

    ViewCompat.setOnApplyWindowInsetsListener(root) { view, insets ->
        val area = insets.getInsets(
            WindowInsetsCompat.Type.systemBars() or
                WindowInsetsCompat.Type.displayCutout() or
                WindowInsetsCompat.Type.ime()
        )
        view.setPadding(area.left, area.top, area.right, area.bottom)
        onKeyboard(insets.isVisible(WindowInsetsCompat.Type.ime()))
        WindowInsetsCompat.CONSUMED
    }
}
