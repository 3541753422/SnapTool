package com.example.snaptool.ui

import android.app.Activity

fun applyGlassBackground(activity: Activity) {
    activity.window.setBackgroundDrawable(GlassBackgroundDrawable(activity))
}
