package com.example.snaptool.data

import android.content.Context
import com.example.snaptool.update.UpdateSource

class AppSettings(context: Context) {

    private val prefs = context.applicationContext
        .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    var captureDelaySeconds: Int
        get() = prefs.getInt(KEY_DELAY_SECONDS, 0)
        set(value) = prefs.edit().putInt(KEY_DELAY_SECONDS, value).apply()

    var useJpeg: Boolean
        get() = prefs.getBoolean(KEY_USE_JPEG, false)
        set(value) = prefs.edit().putBoolean(KEY_USE_JPEG, value).apply()

    var jpegQuality: Int
        get() = prefs.getInt(KEY_JPEG_QUALITY, DEFAULT_JPEG_QUALITY)
        set(value) = prefs.edit().putInt(KEY_JPEG_QUALITY, value).apply()

    var openEditor: Boolean
        get() = prefs.getBoolean(KEY_OPEN_EDITOR, true)
        set(value) = prefs.edit().putBoolean(KEY_OPEN_EDITOR, value).apply()

    var watermarkStyles: Set<WatermarkStyle>
        get() = prefs.getStringSet(KEY_WATERMARK_STYLES, emptySet())
            .orEmpty()
            .mapNotNull { name -> WatermarkStyle.entries.firstOrNull { it.name == name } }
            .toSet()
        set(value) = prefs.edit().putStringSet(KEY_WATERMARK_STYLES, value.map { it.name }.toSet()).apply()

    var watermarkText: String
        get() = prefs.getString(KEY_WATERMARK_TEXT, "").orEmpty()
        set(value) = prefs.edit().putString(KEY_WATERMARK_TEXT, value).apply()

    var watermarkPreset: WatermarkPreset
        get() = prefs.getString(KEY_WATERMARK_PRESET, null)
            ?.let { name -> WatermarkPreset.entries.firstOrNull { it.name == name } }
            ?: WatermarkPreset.CAMERA
        set(value) = prefs.edit().putString(KEY_WATERMARK_PRESET, value.name).apply()

    var updateRepos: List<String>
        get() = prefs.getStringSet(KEY_UPDATE_REPOS, null)?.toList() ?: UpdateSource.DEFAULT_REPOS
        set(value) = prefs.edit().putStringSet(KEY_UPDATE_REPOS, value.toSet()).apply()

    var ballX: Int
        get() = prefs.getInt(KEY_BALL_X, NO_POSITION)
        set(value) = prefs.edit().putInt(KEY_BALL_X, value).apply()

    var ballY: Int
        get() = prefs.getInt(KEY_BALL_Y, NO_POSITION)
        set(value) = prefs.edit().putInt(KEY_BALL_Y, value).apply()

    companion object {
        const val NO_POSITION = Int.MIN_VALUE
        const val DEFAULT_JPEG_QUALITY = 90
        private const val PREFS_NAME = "settings"
        private const val KEY_DELAY_SECONDS = "delay_seconds"
        private const val KEY_USE_JPEG = "use_jpeg"
        private const val KEY_JPEG_QUALITY = "jpeg_quality"
        private const val KEY_OPEN_EDITOR = "open_editor"
        private const val KEY_WATERMARK_STYLES = "watermark_styles"
        private const val KEY_WATERMARK_TEXT = "watermark_text"
        private const val KEY_WATERMARK_PRESET = "watermark_preset"
        private const val KEY_UPDATE_REPOS = "update_repos"
        private const val KEY_BALL_X = "ball_x"
        private const val KEY_BALL_Y = "ball_y"
    }
}
