package com.example.budgetapp.recognition

import android.content.Context
import android.content.SharedPreferences

/**
 * 截图识别模式偏好。
 *
 * - offline：只在本机完成 OCR 与账单解析，识别方式页可进一步开启骁龙 NPU 加速。
 * - online：使用「AI 记账配置」中的视觉 / 文本模型；网络不可用时自动回退离线识别。
 */
object RecognitionSettings {
    private const val PREFS = "recognition_settings"
    private const val KEY_MODE = "recognition_mode"

    const val MODE_OFFLINE = "offline"
    const val MODE_ONLINE = "online"

    @JvmField
    val MODES = arrayOf(MODE_OFFLINE, MODE_ONLINE)

    @JvmStatic
    fun getMode(context: Context): String {
        val prefs: SharedPreferences = context.applicationContext
            .getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        return prefs.getString(KEY_MODE, MODE_OFFLINE)?.takeIf {
            it == MODE_OFFLINE || it == MODE_ONLINE
        } ?: MODE_OFFLINE
    }

    @JvmStatic
    fun setMode(context: Context, mode: String) {
        val normalized = if (mode == MODE_ONLINE) MODE_ONLINE else MODE_OFFLINE
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putString(KEY_MODE, normalized).apply()
    }

    @JvmStatic
    fun isOffline(context: Context): Boolean = getMode(context) == MODE_OFFLINE

    @JvmStatic
    fun label(mode: String): String = if (mode == MODE_ONLINE) "在线识别" else "离线识别"
}
