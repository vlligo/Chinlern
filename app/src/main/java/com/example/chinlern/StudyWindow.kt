package com.example.chinlern

import android.os.Build
import android.view.Window
import androidx.core.view.WindowCompat

@Suppress("DEPRECATION") // The navigation-bar color is only set where dark navigation icons are unavailable.
internal fun Window.enableStudyEdgeToEdge() {
    if (Build.VERSION.SDK_INT < 35) {
        WindowCompat.enableEdgeToEdge(this)
        if (Build.VERSION.SDK_INT >= 29) isNavigationBarContrastEnforced = true
        if (Build.VERSION.SDK_INT < 26) navigationBarColor = 0x801B1B1B.toInt()
    }
    WindowCompat.getInsetsController(this, decorView).apply {
        isAppearanceLightStatusBars = true
        isAppearanceLightNavigationBars = true
    }
}
