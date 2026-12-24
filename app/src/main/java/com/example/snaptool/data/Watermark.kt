package com.example.snaptool.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import com.example.snaptool.R
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

enum class WatermarkStyle { TEXT, AUTHOR, TIME, APP_NAME }

data class WatermarkContent(val brand: String?, val info: List<String>) {
    val isEmpty: Boolean get() = brand == null && info.isEmpty()
}

object Watermark {

    private val TIME_FORMAT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm")
    private val BRAND_TYPEFACE = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
    private val ACCENT_COLOR = Color.parseColor("#FF6A00")

    fun content(
        context: Context,
        styles: Set<WatermarkStyle>,
        customText: String,
        timeMillis: Long
    ): WatermarkContent {
        val brand = if (WatermarkStyle.APP_NAME in styles) {
            context.getString(R.string.watermark_brand).uppercase()
        } else {
            null
        }
        val info = WatermarkStyle.entries
            .filter { it in styles && it != WatermarkStyle.APP_NAME }
            .mapNotNull { style ->
                when (style) {
                    WatermarkStyle.TEXT -> customText.trim().takeIf { it.isNotEmpty() }
                    WatermarkStyle.AUTHOR -> context.getString(R.string.developer_name)
                    WatermarkStyle.TIME -> TIME_FORMAT.format(
                        Instant.ofEpochMilli(timeMillis).atZone(ZoneId.systemDefault())
                    )
                    WatermarkStyle.APP_NAME -> null
                }
            }
        return WatermarkContent(brand, info)
    }

    fun apply(bitmap: Bitmap, content: WatermarkContent) {
        if (content.isEmpty) return
        val width = bitmap.width.toFloat()
        val height = bitmap.height.toFloat()
        val shortSide = minOf(bitmap.width, bitmap.height)
        val margin = shortSide * MARGIN_RATIO
        val bottomMargin = shortSide * BOTTOM_MARGIN_RATIO
        val barWidth = shortSide * BAR_WIDTH_RATIO
        val logoRadius = shortSide * LOGO_RADIUS_RATIO
        val textLeft = margin + barWidth + shortSide * BAR_GAP_RATIO
        val textRight = width - margin - logoRadius * 2 - shortSide * BAR_GAP_RATIO
        val maxTextWidth = textRight - textLeft

        val brandPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = shortSide * BRAND_SIZE_RATIO
            typeface = BRAND_TYPEFACE
            letterSpacing = BRAND_LETTER_SPACING
        }
        val infoPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(INFO_ALPHA, 255, 255, 255)
            textSize = shortSide * INFO_SIZE_RATIO
        }

        val brandText = content.brand
        if (brandText != null) {
            val measured = brandPaint.measureText(brandText)
            if (measured > maxTextWidth) brandPaint.textSize *= maxTextWidth / measured
        }
        val infoText = content.info.joinToString(SEPARATOR)
        if (infoText.isNotEmpty()) {
            val measured = infoPaint.measureText(infoText)
            if (measured > maxTextWidth) infoPaint.textSize *= maxTextWidth / measured
        }

        val brandMetrics = brandPaint.fontMetrics
        val infoMetrics = infoPaint.fontMetrics
        var brandBaseline = 0f
        var infoBaseline = 0f
        if (infoText.isNotEmpty()) {
            infoBaseline = height - bottomMargin - infoMetrics.descent
        }
        if (brandText != null) {
            brandBaseline = if (infoText.isNotEmpty()) {
                infoBaseline + infoMetrics.ascent - shortSide * LINE_GAP_RATIO - brandMetrics.descent
            } else {
                height - bottomMargin - brandMetrics.descent
            }
        }
        val blockTop = if (brandText != null) brandBaseline + brandMetrics.ascent else infoBaseline + infoMetrics.ascent
        val blockBottom = if (infoText.isNotEmpty()) infoBaseline + infoMetrics.descent else brandBaseline + brandMetrics.descent
        val blockCenter = (blockTop + blockBottom) / 2f

        val canvas = Canvas(bitmap)

        // 底部渐变遮罩，保证浅色与深色画面上文字都清晰
        val bandTop = maxOf(blockTop - shortSide * BAND_PADDING_RATIO, height - shortSide * BAND_RATIO)
        val bandPaint = Paint().apply {
            shader = LinearGradient(
                0f, bandTop, 0f, height,
                intArrayOf(Color.TRANSPARENT, Color.argb(BAND_ALPHA, 0, 0, 0)),
                null, Shader.TileMode.CLAMP
            )
        }
        canvas.drawRect(0f, bandTop, width, height, bandPaint)

        val accentPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = ACCENT_COLOR }
        canvas.drawRoundRect(RectF(margin, blockTop, margin + barWidth, blockBottom), barWidth / 2f, barWidth / 2f, accentPaint)

        if (brandText != null) canvas.drawText(brandText, textLeft, brandBaseline, brandPaint)
        if (infoText.isNotEmpty()) canvas.drawText(infoText, textLeft, infoBaseline, infoPaint)

        // 镜头标记：白色圆环加橙色光点
        val logoCenterX = width - margin - logoRadius
        val ringPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = shortSide * LOGO_STROKE_RATIO
            color = Color.argb(LOGO_ALPHA, 255, 255, 255)
        }
        canvas.drawCircle(logoCenterX, blockCenter, logoRadius, ringPaint)
        canvas.drawCircle(logoCenterX, blockCenter, logoRadius * LOGO_DOT_RATIO, accentPaint)
    }

    private const val SEPARATOR = " · "
    private const val MARGIN_RATIO = 0.05f
    private const val BOTTOM_MARGIN_RATIO = 0.045f
    private const val BRAND_SIZE_RATIO = 0.036f
    private const val INFO_SIZE_RATIO = 0.025f
    private const val LINE_GAP_RATIO = 0.014f
    private const val BAR_WIDTH_RATIO = 0.008f
    private const val BAR_GAP_RATIO = 0.016f
    private const val LOGO_RADIUS_RATIO = 0.026f
    private const val LOGO_STROKE_RATIO = 0.005f
    private const val LOGO_DOT_RATIO = 0.42f
    private const val LOGO_ALPHA = 150
    private const val BRAND_LETTER_SPACING = 0.14f
    private const val INFO_ALPHA = 215
    private const val BAND_RATIO = 0.24f
    private const val BAND_PADDING_RATIO = 0.055f
    private const val BAND_ALPHA = 165
}
