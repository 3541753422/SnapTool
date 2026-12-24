package com.example.snaptool.ui

import android.content.Context
import android.content.res.Configuration
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorFilter
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.RadialGradient
import android.graphics.Shader
import android.graphics.drawable.Drawable

class GlassBackgroundDrawable(context: Context) : Drawable() {

    private val night = context.resources.configuration.uiMode and
        Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES

    private val baseColors = if (night) {
        intArrayOf(Color.parseColor("#0B1024"), Color.parseColor("#1B1430"), Color.parseColor("#0F1C2A"))
    } else {
        intArrayOf(Color.parseColor("#E8F1FF"), Color.parseColor("#F4E9FF"), Color.parseColor("#FFEEE0"))
    }

    private val blobs = if (night) {
        listOf(
            Blob(0.90f, 0.04f, 0.62f, Color.parseColor("#664F7DFF")),
            Blob(0.02f, 0.28f, 0.55f, Color.parseColor("#668E6BFF")),
            Blob(0.98f, 0.56f, 0.55f, Color.parseColor("#66FF8A4C")),
            Blob(0.06f, 0.86f, 0.58f, Color.parseColor("#4D2FD4C0")),
            Blob(0.72f, 0.98f, 0.45f, Color.parseColor("#4DFF5FA8"))
        )
    } else {
        listOf(
            Blob(0.90f, 0.04f, 0.62f, Color.parseColor("#8C6FA8FF")),
            Blob(0.02f, 0.28f, 0.55f, Color.parseColor("#80B49CFF")),
            Blob(0.98f, 0.56f, 0.55f, Color.parseColor("#73FFB27A")),
            Blob(0.06f, 0.86f, 0.58f, Color.parseColor("#6684E4D0")),
            Blob(0.72f, 0.98f, 0.45f, Color.parseColor("#66FF9CC8"))
        )
    }

    private val basePaint = Paint()
    private val blobPaint = Paint(Paint.ANTI_ALIAS_FLAG)

    override fun draw(canvas: Canvas) {
        val rect = bounds
        val width = rect.width().toFloat()
        val height = rect.height().toFloat()
        if (width <= 0f || height <= 0f) return
        basePaint.shader = LinearGradient(
            rect.left.toFloat(), rect.top.toFloat(), rect.left + width, rect.top + height,
            baseColors, null, Shader.TileMode.CLAMP
        )
        canvas.drawRect(rect, basePaint)
        val unit = maxOf(width, height)
        for (blob in blobs) {
            blobPaint.shader = RadialGradient(
                rect.left + width * blob.x, rect.top + height * blob.y, unit * blob.radius,
                intArrayOf(blob.color, blob.color and 0x00FFFFFF), null, Shader.TileMode.CLAMP
            )
            canvas.drawRect(rect, blobPaint)
        }
    }

    override fun setAlpha(alpha: Int) = Unit

    override fun setColorFilter(colorFilter: ColorFilter?) = Unit

    @Suppress("OVERRIDE_DEPRECATION")
    override fun getOpacity(): Int = PixelFormat.TRANSLUCENT

    private data class Blob(val x: Float, val y: Float, val radius: Float, val color: Int)
}
