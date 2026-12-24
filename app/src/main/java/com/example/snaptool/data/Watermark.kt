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

enum class WatermarkPreset { CAMERA, MINIMAL, FILM, MAGAZINE }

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

    fun apply(bitmap: Bitmap, content: WatermarkContent, preset: WatermarkPreset) {
        if (content.isEmpty) return
        val canvas = Canvas(bitmap)
        when (preset) {
            WatermarkPreset.CAMERA -> drawCamera(canvas, bitmap, content)
            WatermarkPreset.MINIMAL -> drawMinimal(canvas, bitmap, content)
            WatermarkPreset.FILM -> drawFilm(canvas, bitmap, content)
            WatermarkPreset.MAGAZINE -> drawMagazine(canvas, bitmap, content)
        }
    }

    private fun drawCamera(canvas: Canvas, bitmap: Bitmap, content: WatermarkContent) {
        val width = bitmap.width.toFloat()
        val height = bitmap.height.toFloat()
        val shortSide = minOf(bitmap.width, bitmap.height).toFloat()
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
        if (brandText != null) fitTextSize(brandPaint, brandText, maxTextWidth)
        val infoText = content.info.joinToString(SEPARATOR)
        if (infoText.isNotEmpty()) fitTextSize(infoPaint, infoText, maxTextWidth)

        val brandMetrics = brandPaint.fontMetrics
        val infoMetrics = infoPaint.fontMetrics
        var brandBaseline = 0f
        var infoBaseline = 0f
        if (infoText.isNotEmpty()) infoBaseline = height - bottomMargin - infoMetrics.descent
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

        drawBottomGradient(
            canvas, width, height,
            maxOf(blockTop - shortSide * BAND_PADDING_RATIO, height - shortSide * BAND_RATIO),
            BAND_ALPHA
        )

        val accentPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = ACCENT_COLOR }
        canvas.drawRoundRect(
            RectF(margin, blockTop, margin + barWidth, blockBottom),
            barWidth / 2f, barWidth / 2f, accentPaint
        )
        if (brandText != null) canvas.drawText(brandText, textLeft, brandBaseline, brandPaint)
        if (infoText.isNotEmpty()) canvas.drawText(infoText, textLeft, infoBaseline, infoPaint)

        val logoCenterX = width - margin - logoRadius
        val ringPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = shortSide * LOGO_STROKE_RATIO
            color = Color.argb(LOGO_ALPHA, 255, 255, 255)
        }
        canvas.drawCircle(logoCenterX, blockCenter, logoRadius, ringPaint)
        canvas.drawCircle(logoCenterX, blockCenter, logoRadius * LOGO_DOT_RATIO, accentPaint)
    }

    private fun drawMinimal(canvas: Canvas, bitmap: Bitmap, content: WatermarkContent) {
        val shortSide = minOf(bitmap.width, bitmap.height).toFloat()
        val margin = shortSide * MINIMAL_MARGIN_RATIO
        val padding = shortSide * MINIMAL_PADDING_RATIO
        val text = joinText(content)
        val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = shortSide * MINIMAL_TEXT_RATIO
        }
        val dotRadius = textPaint.textSize * 0.3f
        val dotGap = textPaint.textSize * 0.45f
        val maxTextWidth = bitmap.width - margin * 2 - padding * 2 - dotRadius * 2 - dotGap
        fitTextSize(textPaint, text, maxTextWidth)

        val metrics = textPaint.fontMetrics
        val boxHeight = metrics.descent - metrics.ascent + padding * 2
        val boxWidth = dotRadius * 2 + dotGap + textPaint.measureText(text) + padding * 2
        val boxRight = bitmap.width - margin
        val boxBottom = bitmap.height - margin
        val boxLeft = boxRight - boxWidth
        val boxTop = boxBottom - boxHeight

        val background = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.argb(MINIMAL_BACKGROUND_ALPHA, 0, 0, 0) }
        canvas.drawRoundRect(RectF(boxLeft, boxTop, boxRight, boxBottom), boxHeight / 2f, boxHeight / 2f, background)

        val dotCenterX = boxLeft + padding + dotRadius
        val centerY = boxTop + boxHeight / 2f
        val accent = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = ACCENT_COLOR }
        canvas.drawCircle(dotCenterX, centerY, dotRadius, accent)

        val baseline = centerY - (metrics.ascent + metrics.descent) / 2f
        canvas.drawText(text, dotCenterX + dotRadius + dotGap, baseline, textPaint)
    }

    private fun drawFilm(canvas: Canvas, bitmap: Bitmap, content: WatermarkContent) {
        val width = bitmap.width.toFloat()
        val height = bitmap.height.toFloat()
        val shortSide = minOf(bitmap.width, bitmap.height).toFloat()
        val bar = shortSide * FILM_BAR_RATIO
        val barPaint = Paint().apply { color = Color.argb(FILM_BAR_ALPHA, 0, 0, 0) }
        canvas.drawRect(0f, 0f, width, bar, barPaint)
        canvas.drawRect(0f, height - bar, width, height, barPaint)
        val accent = Paint().apply { color = ACCENT_COLOR }
        canvas.drawRect(0f, height - bar, width, height - bar + shortSide * FILM_LINE_RATIO, accent)

        val text = joinText(content)
        val margin = shortSide * FILM_TEXT_MARGIN_RATIO
        val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = shortSide * FILM_TEXT_RATIO
            letterSpacing = FILM_LETTER_SPACING
        }
        fitTextSize(textPaint, text, width - margin * 2)
        val metrics = textPaint.fontMetrics
        val baseline = height - bar / 2f - (metrics.ascent + metrics.descent) / 2f
        canvas.drawText(text, (width - textPaint.measureText(text)) / 2f, baseline, textPaint)
    }

    private fun drawMagazine(canvas: Canvas, bitmap: Bitmap, content: WatermarkContent) {
        val width = bitmap.width.toFloat()
        val height = bitmap.height.toFloat()
        val shortSide = minOf(bitmap.width, bitmap.height).toFloat()
        val margin = shortSide * MAGAZINE_MARGIN_RATIO
        val bottomMargin = shortSide * MAGAZINE_BOTTOM_MARGIN_RATIO
        val brandPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = shortSide * MAGAZINE_BRAND_RATIO
            typeface = BRAND_TYPEFACE
            letterSpacing = MAGAZINE_LETTER_SPACING
        }
        val infoPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(INFO_ALPHA, 255, 255, 255)
            textSize = shortSide * MAGAZINE_INFO_RATIO
        }
        val brandText = content.brand
        val infoText = content.info.joinToString(SEPARATOR)
        val maxTextWidth = width - margin * 2
        if (brandText != null) fitTextSize(brandPaint, brandText, maxTextWidth)
        if (infoText.isNotEmpty()) fitTextSize(infoPaint, infoText, maxTextWidth)

        val brandMetrics = brandPaint.fontMetrics
        val infoMetrics = infoPaint.fontMetrics
        var brandBaseline = 0f
        var infoBaseline = 0f
        if (infoText.isNotEmpty()) infoBaseline = height - bottomMargin - infoMetrics.descent
        if (brandText != null) {
            brandBaseline = if (infoText.isNotEmpty()) {
                infoBaseline + infoMetrics.ascent - shortSide * MAGAZINE_LINE_GAP_RATIO - brandMetrics.descent
            } else {
                height - bottomMargin - brandMetrics.descent
            }
        }
        val blockTop = if (brandText != null) brandBaseline + brandMetrics.ascent else infoBaseline + infoMetrics.ascent
        drawBottomGradient(
            canvas, width, height,
            maxOf(blockTop - shortSide * BAND_PADDING_RATIO, height - shortSide * BAND_RATIO),
            BAND_ALPHA
        )
        val rulePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = ACCENT_COLOR }
        val ruleTop = blockTop - shortSide * MAGAZINE_RULE_OFFSET_RATIO
        canvas.drawRoundRect(
            RectF(margin, ruleTop, margin + shortSide * MAGAZINE_RULE_WIDTH_RATIO, ruleTop + shortSide * MAGAZINE_RULE_HEIGHT_RATIO),
            shortSide * MAGAZINE_RULE_HEIGHT_RATIO / 2f, shortSide * MAGAZINE_RULE_HEIGHT_RATIO / 2f, rulePaint
        )
        if (brandText != null) canvas.drawText(brandText, margin, brandBaseline, brandPaint)
        if (infoText.isNotEmpty()) canvas.drawText(infoText, margin, infoBaseline, infoPaint)
    }

    private fun joinText(content: WatermarkContent): String = listOfNotNull(
        content.brand,
        content.info.joinToString(SEPARATOR).takeIf { it.isNotEmpty() }
    ).joinToString(SEPARATOR)

    private fun fitTextSize(paint: Paint, text: String, maxWidth: Float) {
        val measured = paint.measureText(text)
        if (measured > maxWidth) paint.textSize *= maxWidth / measured
    }

    private fun drawBottomGradient(canvas: Canvas, width: Float, height: Float, top: Float, alpha: Int) {
        val paint = Paint().apply {
            shader = LinearGradient(
                0f, top, 0f, height,
                intArrayOf(Color.TRANSPARENT, Color.argb(alpha, 0, 0, 0)),
                null, Shader.TileMode.CLAMP
            )
        }
        canvas.drawRect(0f, top, width, height, paint)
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

    private const val MINIMAL_MARGIN_RATIO = 0.04f
    private const val MINIMAL_PADDING_RATIO = 0.018f
    private const val MINIMAL_TEXT_RATIO = 0.024f
    private const val MINIMAL_BACKGROUND_ALPHA = 135

    private const val FILM_BAR_RATIO = 0.12f
    private const val FILM_BAR_ALPHA = 238
    private const val FILM_LINE_RATIO = 0.005f
    private const val FILM_TEXT_RATIO = 0.026f
    private const val FILM_LETTER_SPACING = 0.08f
    private const val FILM_TEXT_MARGIN_RATIO = 0.05f

    private const val MAGAZINE_MARGIN_RATIO = 0.055f
    private const val MAGAZINE_BOTTOM_MARGIN_RATIO = 0.05f
    private const val MAGAZINE_BRAND_RATIO = 0.052f
    private const val MAGAZINE_INFO_RATIO = 0.024f
    private const val MAGAZINE_LETTER_SPACING = 0.08f
    private const val MAGAZINE_LINE_GAP_RATIO = 0.012f
    private const val MAGAZINE_RULE_OFFSET_RATIO = 0.028f
    private const val MAGAZINE_RULE_WIDTH_RATIO = 0.12f
    private const val MAGAZINE_RULE_HEIGHT_RATIO = 0.008f
}
