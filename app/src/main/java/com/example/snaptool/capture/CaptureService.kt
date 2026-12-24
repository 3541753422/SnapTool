package com.example.snaptool.capture

import android.app.Activity
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Bitmap
import android.graphics.PixelFormat
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.Image
import android.media.ImageReader
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Handler
import android.os.HandlerThread
import android.os.IBinder
import android.os.Looper
import android.widget.Toast
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import androidx.core.content.IntentCompat
import com.example.snaptool.EditActivity
import com.example.snaptool.R
import com.example.snaptool.data.AppSettings
import com.example.snaptool.data.ImageStore
import com.example.snaptool.data.Watermark
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.atomic.AtomicBoolean

class CaptureService : Service() {

    private val mainHandler = Handler(Looper.getMainLooper())
    private val capturing = AtomicBoolean(false)
    private lateinit var captureThread: HandlerThread
    private lateinit var captureHandler: Handler
    private var projection: MediaProjection? = null
    private var floatingBall: FloatingBall? = null

    private val projectionCallback = object : MediaProjection.Callback() {
        override fun onStop() {
            stopSelf()
        }
    }

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()
        captureThread = HandlerThread("capture").apply { start() }
        captureHandler = Handler(captureThread.looper)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopSelf()
            return START_NOT_STICKY
        }
        startForeground(
            NOTIFICATION_ID,
            buildNotification(),
            ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION
        )
        val resultCode = intent?.getIntExtra(EXTRA_RESULT_CODE, Activity.RESULT_CANCELED)
            ?: Activity.RESULT_CANCELED
        val resultData = intent?.let {
            IntentCompat.getParcelableExtra(it, EXTRA_RESULT_DATA, Intent::class.java)
        }
        if (resultCode != Activity.RESULT_OK || resultData == null || !startProjection(resultCode, resultData)) {
            toast(R.string.capture_start_failed)
            stopSelf()
            return START_NOT_STICKY
        }
        showBall()
        _running.value = true
        return START_NOT_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        _running.value = false
        floatingBall?.destroy()
        floatingBall = null
        projection?.let {
            it.unregisterCallback(projectionCallback)
            it.stop()
        }
        projection = null
        captureThread.quitSafely()
        super.onDestroy()
    }

    private fun startProjection(resultCode: Int, resultData: Intent): Boolean {
        return try {
            val manager = getSystemService(MediaProjectionManager::class.java)
            val mediaProjection = manager.getMediaProjection(resultCode, resultData) ?: return false
            mediaProjection.registerCallback(projectionCallback, captureHandler)
            projection = mediaProjection
            true
        } catch (e: Exception) {
            false
        }
    }

    private fun showBall() {
        if (floatingBall == null) {
            floatingBall = FloatingBall(this) { capture() }
        }
        try {
            floatingBall?.show()
        } catch (e: Exception) {
            toast(R.string.need_overlay_permission)
            stopSelf()
        }
    }

    private fun capture() {
        val mediaProjection = projection ?: return
        if (!capturing.compareAndSet(false, true)) return
        floatingBall?.hide()
        val delaySeconds = AppSettings(this).captureDelaySeconds
        if (delaySeconds > 0) {
            toast(getString(R.string.capture_countdown, delaySeconds))
        }
        captureHandler.postDelayed(
            { captureScreen(mediaProjection) },
            BALL_HIDE_DELAY_MS + delaySeconds * 1000L
        )
    }

    private fun captureScreen(mediaProjection: MediaProjection) {
        val metrics = screenMetrics()
        val reader = ImageReader.newInstance(metrics.width, metrics.height, PixelFormat.RGBA_8888, 2)
        var virtualDisplay: VirtualDisplay? = null
        var finished = false
        val finish = {
            if (!finished) {
                finished = true
                virtualDisplay?.release()
                virtualDisplay = null
                reader.close()
            }
        }
        reader.setOnImageAvailableListener({ imageReader ->
            if (finished) return@setOnImageAvailableListener
            val image = try {
                imageReader.acquireLatestImage()
            } catch (e: Exception) {
                null
            } ?: return@setOnImageAvailableListener
            val bitmap = try {
                imageToBitmap(image, metrics.width, metrics.height)
            } catch (e: Exception) {
                null
            } finally {
                image.close()
            }
            if (finished) {
                bitmap?.recycle()
                return@setOnImageAvailableListener
            }
            finish()
            if (bitmap != null) {
                onCaptured(bitmap)
            } else {
                captureFailed()
            }
        }, captureHandler)
        try {
            virtualDisplay = mediaProjection.createVirtualDisplay(
                "SnapTool",
                metrics.width,
                metrics.height,
                metrics.densityDpi,
                DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
                reader.surface,
                null,
                captureHandler
            )
        } catch (e: Exception) {
            finish()
            captureFailed()
            return
        }
        captureHandler.postDelayed({
            if (!finished) {
                finish()
                captureFailed()
            }
        }, CAPTURE_TIMEOUT_MS)
    }

    private fun imageToBitmap(image: Image, width: Int, height: Int): Bitmap {
        val plane = image.planes[0]
        val pixelStride = plane.pixelStride
        val rowStride = plane.rowStride
        val rowPadding = rowStride - pixelStride * width
        val paddedWidth = width + rowPadding / pixelStride
        val bitmap = Bitmap.createBitmap(paddedWidth, height, Bitmap.Config.ARGB_8888)
        plane.buffer.rewind()
        bitmap.copyPixelsFromBuffer(plane.buffer)
        if (paddedWidth == width) return bitmap
        val cropped = Bitmap.createBitmap(bitmap, 0, 0, width, height)
        bitmap.recycle()
        return cropped
    }

    private fun onCaptured(bitmap: Bitmap) {
        val settings = AppSettings(this)
        Watermark.apply(
            bitmap,
            Watermark.content(this, settings.watermarkStyles, settings.watermarkText, System.currentTimeMillis()),
            settings.watermarkPreset
        )
        var failed = false
        try {
            if (settings.openEditor) {
                FileOutputStream(tempFile()).use { output ->
                    bitmap.compress(Bitmap.CompressFormat.PNG, 100, output)
                }
            } else {
                ImageStore.save(this, bitmap, settings.useJpeg, settings.jpegQuality)
            }
        } catch (e: Exception) {
            failed = true
        }
        bitmap.recycle()
        capturing.set(false)
        mainHandler.post {
            showBall()
            when {
                failed -> toast(R.string.capture_failed)
                settings.openEditor -> mainHandler.postDelayed({ openEditor() }, EDITOR_LAUNCH_DELAY_MS)
                else -> toast(R.string.saved)
            }
        }
    }

    private fun captureFailed() {
        capturing.set(false)
        mainHandler.post {
            showBall()
            toast(R.string.capture_failed)
        }
    }

    private fun openEditor() {
        val intent = Intent(this, EditActivity::class.java).apply {
            putExtra(EditActivity.EXTRA_IMAGE_PATH, tempFile().absolutePath)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
        }
        try {
            startActivity(intent)
        } catch (e: Exception) {
            toast(R.string.capture_failed)
        }
    }

    private fun tempFile(): File = File(cacheDir, TEMP_FILE_NAME)

    private fun toast(text: String) {
        Toast.makeText(this, text, Toast.LENGTH_SHORT).show()
    }

    private fun toast(resId: Int) = toast(getString(resId))

    private fun createNotificationChannel() {
        val manager = getSystemService(NotificationManager::class.java)
        val channel = NotificationChannel(
            CHANNEL_ID,
            getString(R.string.notif_channel_name),
            NotificationManager.IMPORTANCE_LOW
        )
        manager.createNotificationChannel(channel)
    }

    private fun buildNotification(): Notification {
        val stopIntent = PendingIntent.getService(
            this,
            0,
            Intent(this, CaptureService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(getString(R.string.notif_title))
            .setContentText(getString(R.string.notif_text))
            .setOngoing(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .addAction(0, getString(R.string.action_stop), stopIntent)
            .build()
    }

    companion object {
        private const val ACTION_STOP = "com.example.snaptool.action.STOP"
        private const val EXTRA_RESULT_CODE = "result_code"
        private const val EXTRA_RESULT_DATA = "result_data"
        private const val CHANNEL_ID = "capture_service"
        private const val NOTIFICATION_ID = 1001
        private const val TEMP_FILE_NAME = "capture_temp.png"
        private const val BALL_HIDE_DELAY_MS = 250L
        private const val CAPTURE_TIMEOUT_MS = 2000L
        private const val EDITOR_LAUNCH_DELAY_MS = 300L

        private val _running = MutableStateFlow(false)
        val isRunning: StateFlow<Boolean> = _running.asStateFlow()

        fun start(context: Context, resultCode: Int, resultData: Intent) {
            val intent = Intent(context, CaptureService::class.java).apply {
                putExtra(EXTRA_RESULT_CODE, resultCode)
                putExtra(EXTRA_RESULT_DATA, resultData)
            }
            ContextCompat.startForegroundService(context, intent)
        }

        fun stop(context: Context) {
            context.stopService(Intent(context, CaptureService::class.java))
        }
    }
}
