package com.example.snaptool.capture

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.RectF
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.WindowManager
import android.view.animation.DecelerateInterpolator
import com.example.snaptool.data.AppSettings
import kotlin.math.hypot
import kotlin.math.min

class FloatingBall(private val context: Context, private val onClick: () -> Unit) {

    private val windowManager = context.getSystemService(WindowManager::class.java)
    private val settings = AppSettings(context)
    private val size = dp(BALL_SIZE_DP)
    private val edgeMargin = dp(EDGE_MARGIN_DP)
    private val touchSlop = ViewConfiguration.get(context).scaledTouchSlop
    private val screen = context.screenMetrics()

    private val params = WindowManager.LayoutParams(
        size,
        size,
        WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
        PixelFormat.TRANSLUCENT
    ).apply {
        gravity = Gravity.TOP or Gravity.START
    }

    private val view = BallView(context)
    private var added = false

    init {
        val defaultX = screen.width - size - edgeMargin
        val defaultY = (screen.height * DEFAULT_Y_RATIO).toInt()
        params.x = settings.ballX.takeIf { it != AppSettings.NO_POSITION } ?: defaultX
        params.y = settings.ballY.takeIf { it != AppSettings.NO_POSITION } ?: defaultY
        params.x = params.x.coerceIn(0, screen.width - size)
        params.y = params.y.coerceIn(0, screen.height - size)
    }

    fun show() {
        if (added) return
        windowManager.addView(view, params)
        added = true
    }

    fun hide() {
        if (!added) return
        windowManager.removeView(view)
        added = false
    }

    fun destroy() = hide()

    private fun snapToEdge() {
        val target = if (params.x + size / 2 < screen.width / 2) edgeMargin else screen.width - size - edgeMargin
        ValueAnimator.ofInt(params.x, target).apply {
            duration = SNAP_DURATION_MS
            interpolator = DecelerateInterpolator()
            addUpdateListener { animation ->
                params.x = animation.animatedValue as Int
                if (added) windowManager.updateViewLayout(view, params)
            }
            start()
        }
        settings.ballX = target
        settings.ballY = params.y
    }

    private fun dp(value: Int): Int = TypedValue.applyDimension(
        TypedValue.COMPLEX_UNIT_DIP,
        value.toFloat(),
        context.resources.displayMetrics
    ).toInt()

    private inner class BallView(context: Context) : View(context) {

        private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xCC0B57D0.toInt()
            style = Paint.Style.FILL
        }
        private val iconPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            style = Paint.Style.STROKE
            strokeWidth = dp(2).toFloat()
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
        }
        private val lensPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            style = Paint.Style.FILL
        }
        private val body = RectF()

        private var downX = 0f
        private var downY = 0f
        private var startX = 0
        private var startY = 0
        private var dragging = false

        override fun onDraw(canvas: Canvas) {
            val centerX = width / 2f
            val centerY = height / 2f
            canvas.drawCircle(centerX, centerY, min(centerX, centerY), fillPaint)

            val bodyWidth = width * 0.5f
            val bodyHeight = height * 0.34f
            val bodyCenterY = centerY + height * 0.04f
            body.set(
                centerX - bodyWidth / 2f,
                bodyCenterY - bodyHeight / 2f,
                centerX + bodyWidth / 2f,
                bodyCenterY + bodyHeight / 2f
            )
            val corner = dp(3).toFloat()
            canvas.drawRoundRect(body, corner, corner, iconPaint)
            canvas.drawLine(
                centerX - width * 0.08f,
                body.top - dp(2),
                centerX + width * 0.08f,
                body.top - dp(2),
                iconPaint
            )
            canvas.drawCircle(centerX, body.centerY(), height * 0.09f, lensPaint)
        }

        override fun onTouchEvent(event: MotionEvent): Boolean {
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    downX = event.rawX
                    downY = event.rawY
                    startX = params.x
                    startY = params.y
                    dragging = false
                    return true
                }

                MotionEvent.ACTION_MOVE -> {
                    val dx = event.rawX - downX
                    val dy = event.rawY - downY
                    if (!dragging && hypot(dx, dy) > touchSlop) {
                        dragging = true
                    }
                    if (dragging) {
                        params.x = (startX + dx.toInt()).coerceIn(0, screen.width - size)
                        params.y = (startY + dy.toInt()).coerceIn(0, screen.height - size)
                        windowManager.updateViewLayout(this, params)
                    }
                    return true
                }

                MotionEvent.ACTION_UP -> {
                    if (dragging) snapToEdge() else performClick()
                    return true
                }

                MotionEvent.ACTION_CANCEL -> {
                    if (dragging) snapToEdge()
                    return true
                }
            }
            return super.onTouchEvent(event)
        }

        override fun performClick(): Boolean {
            super.performClick()
            onClick()
            return true
        }
    }

    private companion object {
        const val BALL_SIZE_DP = 52
        const val EDGE_MARGIN_DP = 8
        const val DEFAULT_Y_RATIO = 0.4f
        const val SNAP_DURATION_MS = 150L
    }
}
