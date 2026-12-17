package com.example.budgetapp.keepalive

import android.content.Context
import android.content.SharedPreferences

/**
 * 后台隐藏与保活相关的持久化开关。
 * 默认全部关闭，由用户在「设置 → 后台隐藏与保活」主动启用。
 */
object KeepAliveSettings {
    private const val PREFS = "keepalive_settings"
    private const val KEY_KEEP_ALIVE = "keep_alive_enabled"
    private const val KEY_HIDE_RECENTS = "background_hide_recents_enabled"
    private const val KEY_HIDE_NOTIFICATION_IN_FOREGROUND = "hide_notification_in_foreground"

    private fun prefs(context: Context): SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    @JvmStatic
    fun isEnabled(context: Context): Boolean = prefs(context).getBoolean(KEY_KEEP_ALIVE, false)

    @JvmStatic
    fun setEnabled(context: Context, enabled: Boolean) {
        prefs(context).edit().putBoolean(KEY_KEEP_ALIVE, enabled).apply()
    }

    @JvmStatic
    fun isBackgroundHideRecentsEnabled(context: Context): Boolean =
        prefs(context).getBoolean(KEY_HIDE_RECENTS, false)

    @JvmStatic
    fun setBackgroundHideRecentsEnabled(context: Context, enabled: Boolean) {
        prefs(context).edit().putBoolean(KEY_HIDE_RECENTS, enabled).apply()
    }

    @JvmStatic
    fun isHideNotificationInForegroundEnabled(context: Context): Boolean =
        prefs(context).getBoolean(KEY_HIDE_NOTIFICATION_IN_FOREGROUND, true)

    @JvmStatic
    fun setHideNotificationInForegroundEnabled(context: Context, enabled: Boolean) {
        prefs(context).edit().putBoolean(KEY_HIDE_NOTIFICATION_IN_FOREGROUND, enabled).apply()
    }
}
