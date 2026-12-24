package com.example.snaptool.data

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF

object WatermarkPreview {

    private const val WIDTH = 360
    private const val HEIGHT = 640

    fun render(content: WatermarkContent, preset: WatermarkPreset): Bitmap {
        val bitmap = Bitmap.createBitmap(WIDTH, HEIGHT, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val w = WIDTH.toFloat()
        val h = HEIGHT.toFloat()
        canvas.drawColor(Color.parseColor("#F4F5F7"))
        val block = Paint(Paint.ANTI_ALIAS_FLAG)
        block.color = Color.parseColor("#DDE1E6")
        canvas.drawRoundRect(RectF(w * 0.06f, h * 0.05f, w * 0.62f, h * 0.11f), 10f, 10f, block)
        canvas.drawRoundRect(RectF(w * 0.30f, h * 0.13f, w * 0.94f, h * 0.19f), 10f, 10f, block)
        block.color = Color.parseColor("#BBD7FF")
        canvas.drawRoundRect(RectF(w * 0.06f, h * 0.25f, w * 0.74f, h * 0.36f), 10f, 10f, block)
        block.color = Color.parseColor("#E7E9EC")
        canvas.drawRoundRect(RectF(w * 0.06f, h * 0.42f, w * 0.50f, h * 0.48f), 10f, 10f, block)
        block.color = Color.WHITE
        canvas.drawRect(0f, h * 0.92f, w, h, block)
        Watermark.apply(bitmap, content, preset)
        return bitmap
    }
}
