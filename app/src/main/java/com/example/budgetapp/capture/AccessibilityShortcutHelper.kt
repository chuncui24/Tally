package com.example.budgetapp.capture

import android.content.ComponentName
import android.content.Context
import android.provider.Settings
import android.util.Log
import com.example.budgetapp.service.VolumeShortcutAccessibilityService
import com.example.budgetapp.util.ShizukuManager

/**
 * 通过 Shizuku / Root 写入 Android 无障碍快捷方式设置。
 * 开启时备份原有设置，关闭时原样恢复，避免影响用户已有的快捷方式。
 */
object AccessibilityShortcutHelper {
    private const val TAG = "AccessibilityShortcut"
    private const val SP_NAME = "accessibility_shortcut_backup"

    private const val KEY_TARGET = "accessibility_shortcut_target_service"
    private const val KEY_TARGETS = "accessibility_shortcut_targets"
    private const val KEY_ENABLED = "accessibility_shortcut_enabled"
    private const val KEY_DIALOG_SHOWN = "accessibility_shortcut_dialog_shown"
    private const val KEY_ON_LOCK_SCREEN = "accessibility_shortcut_on_lock_screen"

    private val BACKUP_KEYS = listOf(KEY_TARGET, KEY_TARGETS, KEY_ENABLED, KEY_DIALOG_SHOWN, KEY_ON_LOCK_SCREEN)
    private const val FLAG_PREFIX = "exists_"
    private const val VALUE_PREFIX = "value_"

    @JvmStatic
    fun getServiceComponent(context: Context): String =
        ComponentName(context, VolumeShortcutAccessibilityService::class.java).flattenToString()

    @JvmStatic
    fun isServiceEnabled(context: Context): Boolean {
        val enabled = Settings.Secure.getString(context.contentResolver, "enabled_accessibility_services").orEmpty()
        return enabled.split(':').any { it == getServiceComponent(context) }
    }

    @JvmStatic
    fun setProjectMediaAppOpsWithShizuku(context: Context, allow: Boolean): Boolean {
        if (!ShizukuManager.isShizukuReady()) return false
        return try {
            ShizukuManager.execCommandOk(
                arrayOf(
                    "cmd", "appops", "set", "--user", "0",
                    context.packageName, "PROJECT_MEDIA", if (allow) "allow" else "default",
                )
            )
        } catch (t: Throwable) {
            Log.e(TAG, "set PROJECT_MEDIA failed", t)
            false
        }
    }

    @JvmStatic
    fun configureShortcutWithShizuku(context: Context): Boolean {
        if (!ShizukuManager.isShizukuReady()) return false
        backupCurrentSettings(context) { key -> settingsGetViaShizuku(key) }
        return configureShortcut(context) { key, value -> settingsPutViaShizuku(key, value) }
    }

    @JvmStatic
    fun configureShortcutWithRoot(context: Context): Boolean {
        if (!RootHelper.hasRootAccess(forceRefresh = true)) return false
        backupCurrentSettings(context) { key -> settingsGetViaRoot(key) }
        return configureShortcut(context) { key, value -> settingsPutViaRoot(key, value) }
    }

    private fun configureShortcut(context: Context, putter: (String, String) -> Boolean): Boolean {
        val component = getServiceComponent(context)
        val results = listOf(
            KEY_TARGET to component,
            KEY_TARGETS to component,
            KEY_ENABLED to "1",
            KEY_DIALOG_SHOWN to "1",
            KEY_ON_LOCK_SCREEN to "1",
        ).map { (key, value) -> putter(key, value) }
        return results.all { it }
    }

    @JvmStatic
    fun disableServiceWithShizuku(context: Context): Boolean {
        if (!ShizukuManager.isShizukuReady()) return false
        if (restoreBackedUpSettings(
                context,
                { key, value -> settingsPutViaShizuku(key, value) },
                { key -> settingsDeleteViaShizuku(key) },
            )
        ) return true
        return listOf(
            KEY_TARGET to "", KEY_TARGETS to "", KEY_ENABLED to "0", KEY_ON_LOCK_SCREEN to "0"
        ).all { (key, value) -> settingsPutViaShizuku(key, value) }
    }

    @JvmStatic
    fun disableServiceWithRoot(context: Context): Boolean {
        if (!RootHelper.hasRootAccess(forceRefresh = true)) return false
        if (restoreBackedUpSettings(
                context,
                { key, value -> settingsPutViaRoot(key, value) },
                { key -> settingsDeleteViaRoot(key) },
            )
        ) return true
        return listOf(
            KEY_TARGET to "", KEY_TARGETS to "", KEY_ENABLED to "0", KEY_ON_LOCK_SCREEN to "0"
        ).all { (key, value) -> settingsPutViaRoot(key, value) }
    }

    private fun settingsPutViaShizuku(key: String, value: String): Boolean =
        ShizukuManager.execCommandOk(arrayOf("settings", "put", "secure", key, value))

    private fun settingsGetViaShizuku(key: String): String? {
        val output = ShizukuManager.execCommand(arrayOf("settings", "get", "secure", key))?.trim()
        return output?.takeIf { it.isNotEmpty() && it != "null" }
    }

    private fun settingsDeleteViaShizuku(key: String): Boolean =
        ShizukuManager.execCommandOk(arrayOf("settings", "delete", "secure", key))

    private fun settingsPutViaRoot(key: String, value: String): Boolean =
        RootHelper.exec("settings put secure ${shellQuote(key)} ${shellQuote(value)}") != null

    private fun settingsGetViaRoot(key: String): String? {
        val output = RootHelper.exec("settings get secure ${shellQuote(key)}")?.trim()
        return output?.takeIf { it.isNotEmpty() && it != "null" }
    }

    private fun settingsDeleteViaRoot(key: String): Boolean =
        RootHelper.exec("settings delete secure ${shellQuote(key)}") != null

    private fun shellQuote(value: String): String = "'" + value.replace("'", "'\\''") + "'"

    private fun backupCurrentSettings(context: Context, getter: (String) -> String?) {
        try {
            val sp = context.getSharedPreferences(SP_NAME, Context.MODE_PRIVATE)
            val editor = sp.edit()
            BACKUP_KEYS.forEach { key ->
                val current = getter(key)
                if (current == null) {
                    editor.putBoolean("$FLAG_PREFIX$key", false)
                    editor.remove("$VALUE_PREFIX$key")
                } else {
                    editor.putBoolean("$FLAG_PREFIX$key", true)
                    editor.putString("$VALUE_PREFIX$key", current)
                }
            }
            editor.apply()
        } catch (t: Throwable) {
            Log.e(TAG, "backup shortcut settings failed", t)
        }
    }

    private fun restoreBackedUpSettings(
        context: Context,
        putter: (String, String) -> Boolean,
        deleter: (String) -> Boolean,
    ): Boolean {
        return try {
            val sp = context.getSharedPreferences(SP_NAME, Context.MODE_PRIVATE)
            if (!BACKUP_KEYS.any { sp.contains("$FLAG_PREFIX$it") }) return false
            var ok = true
            BACKUP_KEYS.forEach { key ->
                val existed = sp.getBoolean("$FLAG_PREFIX$key", false)
                ok = ok && if (existed) {
                    val value = sp.getString("$VALUE_PREFIX$key", null)
                    value != null && putter(key, value)
                } else {
                    deleter(key)
                }
            }
            if (ok) {
                val editor = sp.edit()
                BACKUP_KEYS.forEach { key ->
                    editor.remove("$FLAG_PREFIX$key")
                    editor.remove("$VALUE_PREFIX$key")
                }
                editor.apply()
            }
            ok
        } catch (t: Throwable) {
            Log.e(TAG, "restore shortcut settings failed", t)
            false
        }
    }
}
