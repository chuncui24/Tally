package com.example.budgetapp.service

import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.util.Log
import android.view.accessibility.AccessibilityEvent
import androidx.core.content.ContextCompat
import com.example.budgetapp.capture.CaptureActivity
import com.example.budgetapp.capture.CaptureSettings

/**
 * 仅用于接收系统「无障碍快捷方式」触发（通常为同时按音量加、音量减）。
 * 不读取任何窗口内容，触发一次后立即 disableSelf，不会常驻监听屏幕。
 */
class VolumeShortcutAccessibilityService : AccessibilityService() {
    override fun onAccessibilityEvent(event: AccessibilityEvent?) = Unit

    override fun onInterrupt() = Unit

    override fun onServiceConnected() {
        super.onServiceConnected()
        if (CaptureSettings.shouldSkipNextAccessibilityConnect(this)) {
            CaptureSettings.setSkipNextAccessibilityConnect(this, false)
            disableSelf()
            return
        }
        if (!CaptureSettings.isVolumeShortcutEnabled(this)) {
            disableSelf()
            return
        }
        val mode = CaptureSettings.getMode(this)
        val useShizuku = mode == CaptureSettings.MODE_SHIZUKU && CaptureSettings.isShizukuReady()
        val useRoot = mode == CaptureSettings.MODE_ROOT
        try {
            if (useShizuku || useRoot) {
                val intent = Intent(this, ScreenCaptureService::class.java).apply {
                    putExtra(ScreenCaptureService.EXTRA_USE_SHIZUKU, useShizuku)
                    putExtra(ScreenCaptureService.EXTRA_USE_ROOT, useRoot)
                    putExtra(ScreenCaptureService.EXTRA_FROM_ACCESSIBILITY_SHORTCUT, true)
                }
                ContextCompat.startForegroundService(this, intent)
            } else {
                startActivity(CaptureActivity.createIntent(this, fromAccessibilityShortcut = true))
            }
        } catch (t: Throwable) {
            Log.e("VolumeShortcutService", "Failed to launch screenshot flow", t)
        } finally {
            disableSelf()
        }
    }
}
