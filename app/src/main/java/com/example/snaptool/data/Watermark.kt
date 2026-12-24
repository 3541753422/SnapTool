package com.example.snaptool.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import com.example.snaptool.R
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

enum class WatermarkStyle { TEXT, AUTHOR, TIME, APP_NAME }

object Watermark {

    private val TIME_FORMAT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm")

    fun texts(
        context: Context,
        styles: Set<WatermarkStyle>,
        customText: String,
        timeMillis: Long
    ): List<String> = WatermarkStyle.entries.filter { it in styles }.mapNotNull { style ->
        when (style) {
            WatermarkStyle.TEXT -> customText.trim().takeIf { it.isNotEmpty() }
            WatermarkStyle.AUTHOR -> context.getString(R.string.developer_name)
            WatermarkStyle.TIME -> TIME_FORMAT.format(
                Instant.ofEpochMilli(timeMillis).atZone(ZoneId.systemDefault())
            )
            WatermarkStyle.APP_NAME -> context.getString(R.string.app_name)
        }
    }

    fun apply(bitmap: Bitmap, texts: List<String>) {
        if (texts.isEmpty()) return
        val shortSide = minOf(bitmap.width, bitmap.height)
        val margin = shortSide * MARGIN_RATIO
        val available = bitmap.width - margin * 2
        val baseTextSize = shortSide * TEXT_SIZE_RATIO
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(TEXT_ALPHA, 255, 255, 255)
        }
        val canvas = Canvas(bitmap)
        var baseline = bitmap.height - margin
        for (text in texts) {
            paint.textSize = baseTextSize
            val measured = paint.measureText(text)
            if (measured > available) {
                paint.textSize *= available / measured
            }
            paint.setShadowLayer(
                paint.textSize * SHADOW_RATIO,
                0f,
                0f,
                Color.argb(SHADOW_ALPHA, 0, 0, 0)
            )
            canvas.drawText(text, bitmap.width - margin - paint.measureText(text), baseline, paint)
            baseline -= paint.textSize * LINE_SPACING
        }
    }

    private const val TEXT_SIZE_RATIO = 0.035f
    private const val MARGIN_RATIO = 0.03f
    private const val SHADOW_RATIO = 0.08f
    private const val LINE_SPACING = 1.3f
    private const val TEXT_ALPHA = 220
    private const val SHADOW_ALPHA = 160
}
