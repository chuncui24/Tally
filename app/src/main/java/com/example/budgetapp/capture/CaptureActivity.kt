package com.example.budgetapp.capture

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.media.projection.MediaProjectionManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import com.example.budgetapp.service.ScreenCaptureService

/**
 * 轻量透明入口：根据「截图方式」直接启动 Shizuku / Root 截图，
 * 或为共享屏幕方案弹出系统 MediaProjection 授权页。不会在最近任务留下卡片。
 */
class CaptureActivity : ComponentActivity() {
    private var fromAccessibilityShortcut = false

    private val projectionLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK && result.data != null) {
            val serviceIntent = Intent(this, ScreenCaptureService::class.java).apply {
                putExtra(ScreenCaptureService.EXTRA_RESULT_CODE, result.resultCode)
                putExtra(ScreenCaptureService.EXTRA_RESULT_DATA, result.data)
                putExtra(ScreenCaptureService.EXTRA_FROM_ACCESSIBILITY_SHORTCUT, fromAccessibilityShortcut)
            }
            try {
                ContextCompat.startForegroundService(this, serviceIntent)
            } catch (t: Throwable) {
                Toast.makeText(this, "无法启动截图服务：${t.message ?: "系统限制"}", Toast.LENGTH_LONG).show()
            }
        }
        finish()
        overridePendingTransition(0, 0)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        fromAccessibilityShortcut = intent.getBooleanExtra(
            ScreenCaptureService.EXTRA_FROM_ACCESSIBILITY_SHORTCUT, false
        )
        startCaptureForCurrentMode()
    }

    private fun startCaptureForCurrentMode() {
        var mode = CaptureSettings.getMode(this)
        if (mode == CaptureSettings.MODE_ROOT && !CaptureSettings.isRootReady()) {
            mode = CaptureSettings.MODE_MEDIA_PROJECTION
            CaptureSettings.setMode(this, mode)
            Toast.makeText(this, "Root 不可用，已切换到共享屏幕截图", Toast.LENGTH_SHORT).show()
        } else if (mode == CaptureSettings.MODE_SHIZUKU && !CaptureSettings.isShizukuReady()) {
            mode = CaptureSettings.MODE_MEDIA_PROJECTION
            CaptureSettings.setMode(this, mode)
            Toast.makeText(this, "Shizuku 未授权，已切换到共享屏幕截图", Toast.LENGTH_SHORT).show()
        }

        if (mode == CaptureSettings.MODE_ROOT || mode == CaptureSettings.MODE_SHIZUKU) {
            val serviceIntent = Intent(this, ScreenCaptureService::class.java).apply {
                putExtra(ScreenCaptureService.EXTRA_USE_ROOT, mode == CaptureSettings.MODE_ROOT)
                putExtra(ScreenCaptureService.EXTRA_USE_SHIZUKU, mode == CaptureSettings.MODE_SHIZUKU)
                putExtra(ScreenCaptureService.EXTRA_FROM_ACCESSIBILITY_SHORTCUT, fromAccessibilityShortcut)
            }
            try {
                ContextCompat.startForegroundService(this, serviceIntent)
            } catch (t: Throwable) {
                Toast.makeText(this, "无法启动截图服务：${t.message ?: "系统限制"}", Toast.LENGTH_LONG).show()
            }
            finish()
            overridePendingTransition(0, 0)
            return
        }

        val projectionManager = getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
        Handler(Looper.getMainLooper()).postDelayed({
            try {
                projectionLauncher.launch(projectionManager.createScreenCaptureIntent())
            } catch (t: Throwable) {
                Toast.makeText(this, "无法发起屏幕共享授权：${t.message ?: "系统限制"}", Toast.LENGTH_LONG).show()
                finish()
            }
        }, 160L)
    }

    companion object {
        @JvmStatic
        fun createIntent(context: Context, fromAccessibilityShortcut: Boolean = false): Intent =
            Intent(context, CaptureActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_NO_ANIMATION)
                putExtra(ScreenCaptureService.EXTRA_FROM_ACCESSIBILITY_SHORTCUT, fromAccessibilityShortcut)
            }
    }
}
