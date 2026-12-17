package com.example.budgetapp.capture

import android.content.Context
import android.content.SharedPreferences
import com.example.budgetapp.util.ShizukuManager

/**
 * 截图方式与 Shizuku 快捷触发的本地偏好。
 * 存储与旧版偏好隔离，避免升级时与「AI 截图自动保存」等开关冲突。
 */
object CaptureSettings {
    private const val PREFS = "capture_settings"
    private const val KEY_CAPTURE_MODE = "capture_mode"
    private const val KEY_NO_PROMPT = "media_projection_no_prompt_enabled"
    private const val KEY_VOLUME_SHORTCUT = "volume_key_shortcut_enabled"
    private const val KEY_SKIP_NEXT_ACCESSIBILITY_CONNECT = "skip_next_accessibility_connect"

    const val MODE_MEDIA_PROJECTION = "media_projection"
    const val MODE_SHIZUKU = "shizuku"
    const val MODE_ROOT = "root"

    @JvmField
    val MODES = arrayOf(MODE_MEDIA_PROJECTION, MODE_SHIZUKU, MODE_ROOT)

    @JvmField
    val MODE_LABELS = arrayOf("共享屏幕", "纯 Shizuku 模式", "Root 免授权")

    private fun prefs(context: Context): SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    @JvmStatic
    fun getMode(context: Context): String {
        val value = prefs(context).getString(KEY_CAPTURE_MODE, MODE_MEDIA_PROJECTION)
        return if (value in MODES) value!! else MODE_MEDIA_PROJECTION
    }

    @JvmStatic
    fun setMode(context: Context, mode: String) {
        val normalized = if (mode in MODES) mode else MODE_MEDIA_PROJECTION
        prefs(context).edit().putString(KEY_CAPTURE_MODE, normalized).apply()
    }

    @JvmStatic
    fun isNoPromptEnabled(context: Context): Boolean =
        prefs(context).getBoolean(KEY_NO_PROMPT, false)

    @JvmStatic
    fun setNoPromptEnabled(context: Context, enabled: Boolean) {
        prefs(context).edit().putBoolean(KEY_NO_PROMPT, enabled).apply()
    }

    @JvmStatic
    fun isVolumeShortcutEnabled(context: Context): Boolean =
        prefs(context).getBoolean(KEY_VOLUME_SHORTCUT, false)

    @JvmStatic
    fun setVolumeShortcutEnabled(context: Context, enabled: Boolean) {
        prefs(context).edit().putBoolean(KEY_VOLUME_SHORTCUT, enabled).apply()
    }

    @JvmStatic
    fun shouldSkipNextAccessibilityConnect(context: Context): Boolean =
        prefs(context).getBoolean(KEY_SKIP_NEXT_ACCESSIBILITY_CONNECT, false)

    @JvmStatic
    fun setSkipNextAccessibilityConnect(context: Context, skip: Boolean) {
        prefs(context).edit().putBoolean(KEY_SKIP_NEXT_ACCESSIBILITY_CONNECT, skip).apply()
    }

    @JvmStatic
    fun isShizukuReady(): Boolean = ShizukuManager.isShizukuReady()

    @JvmStatic
    fun isRootReady(): Boolean = RootHelper.isSuAvailable()

    @JvmStatic
    fun isModeAvailable(context: Context, mode: String): Boolean = when (mode) {
        MODE_SHIZUKU -> isShizukuReady()
        MODE_ROOT -> isRootReady()
        else -> true
    }

    @JvmStatic
    fun modeLabel(mode: String): String = when (mode) {
        MODE_SHIZUKU -> "纯 Shizuku 模式"
        MODE_ROOT -> "Root 免授权"
        else -> "共享屏幕"
    }

    @JvmStatic
    fun modeIndex(mode: String): Int = MODES.indexOf(mode).coerceAtLeast(0)
}
