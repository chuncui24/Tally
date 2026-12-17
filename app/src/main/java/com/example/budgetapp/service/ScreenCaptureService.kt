package com.example.budgetapp.service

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
import android.graphics.BitmapFactory
import android.graphics.PixelFormat
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.ImageReader
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.util.DisplayMetrics
import android.util.Log
import android.widget.Toast
import androidx.core.app.NotificationCompat
import androidx.core.content.FileProvider
import com.example.budgetapp.MainActivity
import com.example.budgetapp.R
import com.example.budgetapp.capture.CaptureSettings
import com.example.budgetapp.capture.RootHelper
import com.example.budgetapp.ui.AiChatActivity
import com.example.budgetapp.util.ShizukuManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.io.File
import java.io.FileOutputStream

/**
 * 截取当前屏幕并把截图交给「AI 记账助手」：支持 MediaProjection、Shizuku、Root 三条路径。
 * Shizuku / Root 模式不会弹出屏幕共享授权框；MediaProjection 模式必须持有系统返回的授权结果。
 */
class ScreenCaptureService : Service() {
    private var mediaProjection: MediaProjection? = null
    private var virtualDisplay: VirtualDisplay? = null
    private var imageReader: ImageReader? = null
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val explicitRoot = intent?.getBooleanExtra(EXTRA_USE_ROOT, false) ?: false
        val explicitShizuku = intent?.getBooleanExtra(EXTRA_USE_SHIZUKU, false) ?: false
        val fromShortcut = intent?.getBooleanExtra(EXTRA_FROM_ACCESSIBILITY_SHORTCUT, false) ?: false
        val storedMode = CaptureSettings.getMode(this)
        val useRoot = explicitRoot || (!explicitShizuku && storedMode == CaptureSettings.MODE_ROOT)
        val useShizuku = !useRoot && (explicitShizuku || storedMode == CaptureSettings.MODE_SHIZUKU)

        if (!startAsForeground(useRoot || useShizuku)) {
            stopSelf()
            return START_NOT_STICKY
        }

        when {
            useRoot -> scope.launch {
                delay(if (fromShortcut) 900L else 500L)
                val bitmap = RootHelper.captureScreenshot()
                handleCaptured(bitmap, "Root 截图失败，请确认已授予 Root 权限")
                stopSelf()
            }

            useShizuku -> scope.launch {
                delay(if (fromShortcut) 900L else 500L)
                val bitmap = ShizukuManager.captureScreenshot()
                handleCaptured(bitmap, "Shizuku 截图失败，请确认 Shizuku 正在运行且已授权")
                stopSelf()
            }

            else -> startMediaProjectionCapture(intent, fromShortcut)
        }
        return START_NOT_STICKY
    }

    private fun startAsForeground(usePrivilegedCapture: Boolean): Boolean {
        return try {
            val notification = buildNotification()
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val type = if (usePrivilegedCapture) {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                        ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
                    } else {
                        ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
                    }
                } else {
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION
                }
                startForeground(NOTIFICATION_ID, notification, type)
            } else {
                startForeground(NOTIFICATION_ID, notification)
            }
            true
        } catch (t: Throwable) {
            Log.e(TAG, "Unable to start capture foreground service", t)
            toast("无法启动截图服务：${t.message ?: "系统限制"}")
            false
        }
    }

    private fun startMediaProjectionCapture(intent: Intent?, fromShortcut: Boolean) {
        val resultCode = intent?.getIntExtra(EXTRA_RESULT_CODE, Activity.RESULT_CANCELED)
            ?: Activity.RESULT_CANCELED
        val resultData: Intent? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            intent?.getParcelableExtra(EXTRA_RESULT_DATA, Intent::class.java)
        } else {
            @Suppress("DEPRECATION")
            intent?.getParcelableExtra(EXTRA_RESULT_DATA)
        }
        if (resultCode != Activity.RESULT_OK || resultData == null) {
            Log.w(TAG, "MediaProjection permission was not granted")
            stopSelf()
            return
        }

        try {
            val manager = getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
            val projection = manager.getMediaProjection(resultCode, resultData)
            if (projection == null) {
                toast("屏幕共享授权无效，请重新尝试")
                stopSelf()
                return
            }
            mediaProjection = projection
            projection.registerCallback(object : MediaProjection.Callback() {
                override fun onStop() {
                    stopSelf()
                }
            }, Handler(Looper.getMainLooper()))

            val width: Int
            val height: Int
            val density: Int
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                val windowManager = getSystemService(Context.WINDOW_SERVICE) as android.view.WindowManager
                val bounds = windowManager.currentWindowMetrics.bounds
                width = bounds.width()
                height = bounds.height()
                density = resources.configuration.densityDpi
            } else {
                val metrics: DisplayMetrics = resources.displayMetrics
                width = metrics.widthPixels
                height = metrics.heightPixels
                density = metrics.densityDpi
            }

            val reader = ImageReader.newInstance(width, height, PixelFormat.RGBA_8888, 3)
            imageReader = reader
            virtualDisplay = projection.createVirtualDisplay(
                "TallyScreenshot",
                width,
                height,
                density,
                DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
                reader.surface,
                null,
                Handler(Looper.getMainLooper()),
            )

            scope.launch {
                try {
                    delay(if (fromShortcut) 900L else 650L)
                    var bitmap: Bitmap? = null
                    // 刚创建 VirtualDisplay 时第一帧可能尚未到达，最多重试数次。
                    repeat(5) {
                        if (bitmap == null) {
                            bitmap = readLatestImage(reader, width, height)
                            if (bitmap == null) delay(160L)
                        }
                    }
                    handleCaptured(bitmap, "截取屏幕失败，请保持屏幕亮起后重试")
                } finally {
                    stopSelf()
                }
            }
        } catch (t: Throwable) {
            Log.e(TAG, "MediaProjection capture failed", t)
            toast("共享屏幕截图失败：${t.message ?: "系统限制"}")
            stopSelf()
        }
    }

    private fun readLatestImage(reader: ImageReader, width: Int, height: Int): Bitmap? {
        val image = try {
            reader.acquireLatestImage()
        } catch (t: Throwable) {
            Log.w(TAG, "acquireLatestImage failed", t)
            null
        } ?: return null

        return try {
            val plane = image.planes[0]
            val buffer = plane.buffer
            val pixelStride = plane.pixelStride
            val rowStride = plane.rowStride
            val rowPadding = rowStride - pixelStride * image.width
            val paddedWidth = image.width + rowPadding / pixelStride
            val padded = Bitmap.createBitmap(paddedWidth, image.height, Bitmap.Config.ARGB_8888)
            padded.copyPixelsFromBuffer(buffer)
            val clean = Bitmap.createBitmap(padded, 0, 0, image.width.coerceAtMost(width), image.height.coerceAtMost(height))
            if (clean !== padded) padded.recycle()
            clean
        } catch (t: Throwable) {
            Log.w(TAG, "convert Image to Bitmap failed", t)
            null
        } finally {
            image.close()
        }
    }

    private fun handleCaptured(bitmap: Bitmap?, failureMessage: String) {
        if (bitmap == null) {
            toast(failureMessage)
            return
        }
        try {
            val dir = File(cacheDir, CapturesDir).apply { mkdirs() }
            val file = File(dir, "capture_${System.currentTimeMillis()}.jpg")
            FileOutputStream(file).use { out ->
                bitmap.compress(Bitmap.CompressFormat.JPEG, 92, out)
            }
            val uri = FileProvider.getUriForFile(this, "$packageName.fileprovider", file)
            val intent = Intent(this, AiChatActivity::class.java).apply {
                action = Intent.ACTION_SEND
                type = "image/jpeg"
                putExtra(Intent.EXTRA_STREAM, uri)
                addFlags(
                    Intent.FLAG_ACTIVITY_NEW_TASK or
                        Intent.FLAG_ACTIVITY_CLEAR_TOP or
                        Intent.FLAG_ACTIVITY_SINGLE_TOP or
                        Intent.FLAG_GRANT_READ_URI_PERMISSION,
                )
            }
            startActivity(intent)
        } catch (t: Throwable) {
            Log.e(TAG, "Launch recognizer failed", t)
            toast("截图已生成但无法打开识别页面：${t.message ?: "未知错误"}")
        } finally {
            bitmap.recycle()
        }
    }

    private fun buildNotification(): Notification {
        val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID, "截图记账", NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "截取当前屏幕并识别为账单时显示"
                setShowBadge(false)
            }
            manager.createNotificationChannel(channel)
        }
        val contentIntent = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_qs_record)
            .setContentTitle("布卡记账正在截图")
            .setContentText("正在截取当前屏幕并准备识别账单…")
            .setOngoing(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setContentIntent(contentIntent)
            .build()
    }

    private fun toast(message: String) {
        Handler(Looper.getMainLooper()).post {
            Toast.makeText(applicationContext, message, Toast.LENGTH_LONG).show()
        }
    }

    override fun onDestroy() {
        try {
            virtualDisplay?.release()
        } catch (_: Throwable) {
        }
        try {
            imageReader?.close()
        } catch (_: Throwable) {
        }
        try {
            mediaProjection?.stop()
        } catch (_: Throwable) {
        }
        virtualDisplay = null
        imageReader = null
        mediaProjection = null
        scope.cancel()
        super.onDestroy()
    }

    companion object {
        private const val TAG = "TallyScreenCapture"
        private const val CHANNEL_ID = "tally_screen_capture"
        private const val NOTIFICATION_ID = 1001
        const val CapturesDir = "captures"

        const val EXTRA_RESULT_CODE = "resultCode"
        const val EXTRA_RESULT_DATA = "data"
        const val EXTRA_USE_SHIZUKU = "use_shizuku"
        const val EXTRA_USE_ROOT = "use_root"
        const val EXTRA_FROM_ACCESSIBILITY_SHORTCUT = "triggered_by_accessibility_shortcut"
    }
}
