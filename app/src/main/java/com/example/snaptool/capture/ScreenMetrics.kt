package com.example.snaptool.capture

import android.content.Context
import android.os.Build
import android.util.DisplayMetrics
import android.view.WindowManager

data class ScreenMetrics(val width: Int, val height: Int, val densityDpi: Int)

fun Context.screenMetrics(): ScreenMetrics {
    val windowManager = getSystemService(WindowManager::class.java)
    return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
        val bounds = windowManager.maximumWindowMetrics.bounds
        ScreenMetrics(bounds.width(), bounds.height(), resources.configuration.densityDpi)
    } else {
        val metrics = DisplayMetrics()
        @Suppress("DEPRECATION")
        windowManager.defaultDisplay.getRealMetrics(metrics)
        ScreenMetrics(metrics.widthPixels, metrics.heightPixels, metrics.densityDpi)
    }
}
