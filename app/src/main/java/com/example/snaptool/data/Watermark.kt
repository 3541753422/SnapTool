package com.example.snaptool.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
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
        val baseTextSize = shortSide * TEXT_SIZE_RATIO
        val padding = baseTextSize * PADDING_RATIO
        val available = bitmap.width - margin * 2 - padding * 2
        val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE }
        val backgroundPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(BACKGROUND_ALPHA, 0, 0, 0)
        }
        val canvas = Canvas(bitmap)
        val right = bitmap.width - margin
        var baseline = bitmap.height - margin - padding
        for (text in texts) {
            textPaint.textSize = baseTextSize
            val measured = textPaint.measureText(text)
            if (measured > available) {
                textPaint.textSize *= available / measured
            }
            val metrics = textPaint.fontMetrics
            val textWidth = textPaint.measureText(text)
            // 半透明深色圆角底，保证白字在浅色和深色背景上都看得清
            val box = RectF(
                right - textWidth - padding * 2,
                baseline + metrics.ascent - padding,
                right,
                baseline + metrics.descent + padding
            )
            canvas.drawRoundRect(box, box.height() / 2, box.height() / 2, backgroundPaint)
            canvas.drawText(text, right - padding - textWidth, baseline, textPaint)
            baseline = box.top - padding * LINE_GAP_RATIO - padding - metrics.descent
        }
    }

    private const val TEXT_SIZE_RATIO = 0.035f
    private const val MARGIN_RATIO = 0.03f
    private const val PADDING_RATIO = 0.35f
    private const val LINE_GAP_RATIO = 0.4f
    private const val BACKGROUND_ALPHA = 140
}
