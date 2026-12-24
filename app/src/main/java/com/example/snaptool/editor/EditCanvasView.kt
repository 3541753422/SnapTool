package com.example.snaptool.editor

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PointF
import android.graphics.Rect
import android.graphics.RectF
import android.util.AttributeSet
import android.util.TypedValue
import android.view.MotionEvent
import android.view.View
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

class EditCanvasView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : View(context, attrs) {

    enum class Tool { CROP, BRUSH, TEXT, MOSAIC }

    private sealed class Op {
        class Stroke(val path: Path, val color: Int, val width: Float) : Op()
        class Text(val text: String, val x: Float, val y: Float, val color: Int, val size: Float) : Op()
        class Mosaic(val rect: RectF) : Op()
    }

    private sealed class Action {
        class Add(val op: Op) : Action()
        class Crop(val before: RectF, val after: RectF) : Action()
    }

    private enum class Handle { NONE, MOVE, TOP_LEFT, TOP_RIGHT, BOTTOM_LEFT, BOTTOM_RIGHT }

    var onTextRequested: (() -> Unit)? = null
    var onChanged: (() -> Unit)? = null

    private var base: Bitmap? = null
    private var mosaicSource: Bitmap? = null
    private var mosaicBlock = 8f

    private val ops = mutableListOf<Op>()
    private val history = mutableListOf<Action>()

    private val fullRect = RectF()
    private val crop = RectF()
    private val viewRect = RectF()

    private var tool = Tool.BRUSH
    private var color = Color.RED
    private var strokeWidthDp = DEFAULT_STROKE_DP

    private val matrix = Matrix()
    private val inverse = Matrix()
    private val point = FloatArray(2)

    private var currentPath: Path? = null
    private var mosaicPreview: RectF? = null
    private var dragStartX = 0f
    private var dragStartY = 0f
    private var pendingTextX = 0f
    private var pendingTextY = 0f
    private var activeHandle = Handle.NONE
    private var lastTouchX = 0f
    private var lastTouchY = 0f

    private val basePaint = Paint(Paint.FILTER_BITMAP_FLAG)
    private val mosaicPaint = Paint().apply { isFilterBitmap = false }
    private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val textFillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val textOutlinePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeJoin = Paint.Join.ROUND
        color = Color.BLACK
    }
    private val dimPaint = Paint().apply { color = 0x99000000.toInt() }
    private val cropBorderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        style = Paint.Style.STROKE
        strokeWidth = dp(1.5f)
    }
    private val gridPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0x99FFFFFF.toInt()
        style = Paint.Style.STROKE
        strokeWidth = dp(1f)
    }
    private val handlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        style = Paint.Style.STROKE
        strokeWidth = dp(4f)
        strokeCap = Paint.Cap.SQUARE
    }

    fun setImage(bitmap: Bitmap) {
        base = bitmap
        mosaicSource = null
        ops.clear()
        history.clear()
        fullRect.set(0f, 0f, bitmap.width.toFloat(), bitmap.height.toFloat())
        crop.set(fullRect)
        viewRect.set(fullRect)
        mosaicBlock = max(8f, bitmap.width / MOSAIC_COLUMNS)
        updateMatrix()
        invalidate()
    }

    fun setTool(newTool: Tool) {
        if (newTool == tool) return
        if (tool == Tool.CROP) applyPendingCrop()
        if (newTool == Tool.CROP) crop.set(viewRect)
        tool = newTool
        currentPath = null
        mosaicPreview = null
        invalidate()
    }

    fun setColor(color: Int) {
        this.color = color
    }

    fun setStrokeWidth(dp: Float) {
        strokeWidthDp = dp
    }

    fun addText(text: String) {
        if (text.isBlank()) return
        val size = imageLength(TEXT_SIZE_DP)
        textFillPaint.textSize = size
        val textWidth = textFillPaint.measureText(text)
        addOp(Op.Text(text, pendingTextX - textWidth / 2f, pendingTextY + size / 2f, color, size))
        invalidate()
    }

    fun undo() {
        if (hasPendingCrop()) {
            crop.set(viewRect)
            invalidate()
            return
        }
        val action = history.removeLastOrNull() ?: return
        when (action) {
            is Action.Add -> ops.remove(action.op)
            is Action.Crop -> {
                crop.set(action.before)
                viewRect.set(action.before)
                updateMatrix()
            }
        }
        onChanged?.invoke()
        invalidate()
    }

    fun hasPendingCrop(): Boolean = tool == Tool.CROP && crop != viewRect

    fun applyPendingCrop(): Boolean {
        if (!hasPendingCrop()) return false
        history += Action.Crop(RectF(viewRect), RectF(crop))
        viewRect.set(crop)
        updateMatrix()
        onChanged?.invoke()
        invalidate()
        return true
    }

    fun hasChanges(): Boolean = history.isNotEmpty() || hasPendingCrop()

    fun render(): Bitmap {
        val bitmap = base ?: throw IllegalStateException("No image set")
        val output = Bitmap.createBitmap(
            crop.width().toInt().coerceAtLeast(1),
            crop.height().toInt().coerceAtLeast(1),
            Bitmap.Config.ARGB_8888
        )
        val canvas = Canvas(output)
        canvas.translate(-crop.left, -crop.top)
        canvas.clipRect(crop)
        canvas.drawBitmap(bitmap, 0f, 0f, basePaint)
        for (op in ops) drawOp(canvas, op)
        return output
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        updateMatrix()
    }

    override fun onDraw(canvas: Canvas) {
        val bitmap = base ?: return
        canvas.save()
        canvas.concat(matrix)
        canvas.clipRect(viewRect)
        canvas.drawBitmap(bitmap, 0f, 0f, basePaint)
        for (op in ops) drawOp(canvas, op)
        currentPath?.let { drawStroke(canvas, Op.Stroke(it, color, imageLength(strokeWidthDp))) }
        mosaicPreview?.let { drawMosaic(canvas, it) }
        if (tool == Tool.CROP) {
            canvas.clipOutRect(crop)
            canvas.drawPaint(dimPaint)
        }
        canvas.restore()
        if (tool == Tool.CROP) drawCropOverlay(canvas)
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (base == null) return false
        when (tool) {
            Tool.CROP -> handleCrop(event)
            Tool.BRUSH -> handleBrush(event)
            Tool.MOSAIC -> handleMosaic(event)
            Tool.TEXT -> handleText(event)
        }
        return true
    }

    private fun handleBrush(event: MotionEvent) {
        val p = toImage(event.x, event.y)
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                currentPath = Path().apply {
                    moveTo(p.x, p.y)
                    lineTo(p.x + 0.1f, p.y)
                }
                invalidate()
            }

            MotionEvent.ACTION_MOVE -> {
                currentPath?.lineTo(p.x, p.y)
                invalidate()
            }

            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                currentPath?.let { addOp(Op.Stroke(it, color, imageLength(strokeWidthDp))) }
                currentPath = null
                invalidate()
            }
        }
    }

    private fun handleMosaic(event: MotionEvent) {
        val p = toImage(event.x, event.y)
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                dragStartX = p.x
                dragStartY = p.y
                mosaicPreview = RectF(p.x, p.y, p.x, p.y)
                invalidate()
            }

            MotionEvent.ACTION_MOVE -> {
                mosaicPreview?.let {
                    it.set(
                        min(dragStartX, p.x),
                        min(dragStartY, p.y),
                        max(dragStartX, p.x),
                        max(dragStartY, p.y)
                    )
                    invalidate()
                }
            }

            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                val preview = mosaicPreview
                mosaicPreview = null
                val minSize = imageLength(MIN_MOSAIC_DP)
                if (preview != null && preview.width() > minSize && preview.height() > minSize) {
                    addOp(Op.Mosaic(RectF(preview)))
                }
                invalidate()
            }
        }
    }

    private fun handleText(event: MotionEvent) {
        if (event.actionMasked != MotionEvent.ACTION_UP) return
        val p = toImage(event.x, event.y)
        pendingTextX = p.x
        pendingTextY = p.y
        onTextRequested?.invoke()
    }

    private fun handleCrop(event: MotionEvent) {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                activeHandle = hitHandle(event.x, event.y)
                val p = toImage(event.x, event.y)
                lastTouchX = p.x
                lastTouchY = p.y
            }

            MotionEvent.ACTION_MOVE -> {
                if (activeHandle == Handle.NONE) return
                val p = toImage(event.x, event.y)
                val minSize = imageLength(MIN_CROP_DP)
                when (activeHandle) {
                    Handle.MOVE -> {
                        val dx = (p.x - lastTouchX).coerceIn(viewRect.left - crop.left, viewRect.right - crop.right)
                        val dy = (p.y - lastTouchY).coerceIn(viewRect.top - crop.top, viewRect.bottom - crop.bottom)
                        crop.offset(dx, dy)
                    }

                    Handle.TOP_LEFT -> {
                        crop.left = p.x.coerceIn(viewRect.left, crop.right - minSize)
                        crop.top = p.y.coerceIn(viewRect.top, crop.bottom - minSize)
                    }

                    Handle.TOP_RIGHT -> {
                        crop.right = p.x.coerceIn(crop.left + minSize, viewRect.right)
                        crop.top = p.y.coerceIn(viewRect.top, crop.bottom - minSize)
                    }

                    Handle.BOTTOM_LEFT -> {
                        crop.left = p.x.coerceIn(viewRect.left, crop.right - minSize)
                        crop.bottom = p.y.coerceIn(crop.top + minSize, viewRect.bottom)
                    }

                    Handle.BOTTOM_RIGHT -> {
                        crop.right = p.x.coerceIn(crop.left + minSize, viewRect.right)
                        crop.bottom = p.y.coerceIn(crop.top + minSize, viewRect.bottom)
                    }

                    Handle.NONE -> Unit
                }
                lastTouchX = p.x
                lastTouchY = p.y
                invalidate()
            }

            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> activeHandle = Handle.NONE
        }
    }

    private fun hitHandle(viewX: Float, viewY: Float): Handle {
        val rect = RectF()
        matrix.mapRect(rect, crop)
        val reach = dp(HANDLE_REACH_DP)
        val corners = listOf(
            Handle.TOP_LEFT to PointF(rect.left, rect.top),
            Handle.TOP_RIGHT to PointF(rect.right, rect.top),
            Handle.BOTTOM_LEFT to PointF(rect.left, rect.bottom),
            Handle.BOTTOM_RIGHT to PointF(rect.right, rect.bottom)
        )
        var best = Handle.NONE
        var bestDistance = reach
        for ((handle, corner) in corners) {
            val distance = hypot(viewX - corner.x, viewY - corner.y)
            if (distance <= bestDistance) {
                best = handle
                bestDistance = distance
            }
        }
        return if (best != Handle.NONE) best else if (rect.contains(viewX, viewY)) Handle.MOVE else Handle.NONE
    }

    private fun drawCropOverlay(canvas: Canvas) {
        val rect = RectF()
        matrix.mapRect(rect, crop)
        canvas.drawRect(rect, cropBorderPaint)
        val thirdWidth = rect.width() / 3f
        val thirdHeight = rect.height() / 3f
        for (i in 1..2) {
            canvas.drawLine(rect.left + thirdWidth * i, rect.top, rect.left + thirdWidth * i, rect.bottom, gridPaint)
            canvas.drawLine(rect.left, rect.top + thirdHeight * i, rect.right, rect.top + thirdHeight * i, gridPaint)
        }
        val length = dp(HANDLE_LENGTH_DP)
        val left = rect.left
        val top = rect.top
        val right = rect.right
        val bottom = rect.bottom
        canvas.drawLine(left, top, left + length, top, handlePaint)
        canvas.drawLine(left, top, left, top + length, handlePaint)
        canvas.drawLine(right, top, right - length, top, handlePaint)
        canvas.drawLine(right, top, right, top + length, handlePaint)
        canvas.drawLine(left, bottom, left + length, bottom, handlePaint)
        canvas.drawLine(left, bottom, left, bottom - length, handlePaint)
        canvas.drawLine(right, bottom, right - length, bottom, handlePaint)
        canvas.drawLine(right, bottom, right, bottom - length, handlePaint)
    }

    private fun drawOp(canvas: Canvas, op: Op) {
        when (op) {
            is Op.Stroke -> drawStroke(canvas, op)
            is Op.Text -> drawText(canvas, op)
            is Op.Mosaic -> drawMosaic(canvas, op.rect)
        }
    }

    private fun drawStroke(canvas: Canvas, op: Op.Stroke) {
        strokePaint.color = op.color
        strokePaint.strokeWidth = op.width
        canvas.drawPath(op.path, strokePaint)
    }

    private fun drawText(canvas: Canvas, op: Op.Text) {
        textFillPaint.color = op.color
        textFillPaint.textSize = op.size
        textOutlinePaint.strokeWidth = op.size / 10f
        canvas.drawText(op.text, op.x, op.y, textOutlinePaint)
        canvas.drawText(op.text, op.x, op.y, textFillPaint)
    }

    private fun drawMosaic(canvas: Canvas, rect: RectF) {
        val source = mosaicSource() ?: return
        val scaleX = source.width / fullRect.width()
        val scaleY = source.height / fullRect.height()
        val src = Rect(
            (rect.left * scaleX).toInt().coerceIn(0, source.width),
            (rect.top * scaleY).toInt().coerceIn(0, source.height),
            (rect.right * scaleX).toInt().coerceIn(0, source.width),
            (rect.bottom * scaleY).toInt().coerceIn(0, source.height)
        )
        if (src.width() <= 0 || src.height() <= 0) return
        canvas.drawBitmap(source, src, rect, mosaicPaint)
    }

    private fun mosaicSource(): Bitmap? {
        val bitmap = base ?: return null
        mosaicSource?.let { return it }
        val width = max(1, (bitmap.width / mosaicBlock).toInt())
        val height = max(1, (bitmap.height / mosaicBlock).toInt())
        return Bitmap.createScaledBitmap(bitmap, width, height, false).also { mosaicSource = it }
    }

    private fun addOp(op: Op) {
        ops += op
        history += Action.Add(op)
        onChanged?.invoke()
    }

    private fun updateMatrix() {
        val viewWidth = width - paddingLeft - paddingRight
        val viewHeight = height - paddingTop - paddingBottom
        if (viewWidth <= 0 || viewHeight <= 0 || viewRect.isEmpty) return
        val scale = min(viewWidth / viewRect.width(), viewHeight / viewRect.height())
        val translateX = paddingLeft + (viewWidth - viewRect.width() * scale) / 2f - viewRect.left * scale
        val translateY = paddingTop + (viewHeight - viewRect.height() * scale) / 2f - viewRect.top * scale
        matrix.reset()
        matrix.postScale(scale, scale)
        matrix.postTranslate(translateX, translateY)
        matrix.invert(inverse)
    }

    private fun toImage(viewX: Float, viewY: Float): PointF {
        point[0] = viewX
        point[1] = viewY
        inverse.mapPoints(point)
        return PointF(point[0], point[1])
    }

    private fun imageLength(dpValue: Float): Float {
        val scale = matrix.mapRadius(1f)
        return if (scale == 0f) dp(dpValue) else dp(dpValue) / scale
    }

    private fun dp(value: Float): Float = TypedValue.applyDimension(
        TypedValue.COMPLEX_UNIT_DIP,
        value,
        resources.displayMetrics
    )

    private companion object {
        const val DEFAULT_STROKE_DP = 4f
        const val TEXT_SIZE_DP = 20f
        const val MIN_CROP_DP = 48f
        const val MIN_MOSAIC_DP = 8f
        const val HANDLE_REACH_DP = 28f
        const val HANDLE_LENGTH_DP = 18f
        const val MOSAIC_COLUMNS = 90f
    }
}
