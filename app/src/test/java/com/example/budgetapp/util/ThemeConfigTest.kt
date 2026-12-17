package com.example.budgetapp.util

import android.content.SharedPreferences
import androidx.appcompat.app.AppCompatDelegate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * ThemeConfig 现在统一强制使用 Miuix 主题，旧版本保存的跟随系统/日间/夜间/自定义主题
 * 会在读取时迁移为 Miuix，并同步迁移配色模式和自定义背景 URI。
 */
class ThemeConfigTest {
    @Test
    fun unsetThemeDefaultsToMiuix() {
        val prefs = FakeSharedPreferences()
        assertEquals(ThemeConfig.THEME_MODE_MIUIX, ThemeConfig.resolveThemeMode(prefs))
    }

    @Test
    fun legacySavedThemeIsMigratedToMiuix() {
        val legacyModes = listOf(
            AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM,
            AppCompatDelegate.MODE_NIGHT_NO,
            AppCompatDelegate.MODE_NIGHT_YES,
            ThemeConfig.THEME_MODE_CUSTOM_BG
        )
        for (legacy in legacyModes) {
            val prefs = FakeSharedPreferences(mapOf(ThemeConfig.KEY_THEME_MODE to legacy))

            assertEquals(ThemeConfig.THEME_MODE_MIUIX, ThemeConfig.resolveThemeMode(prefs))
            assertEquals(ThemeConfig.THEME_MODE_MIUIX, prefs.getInt(ThemeConfig.KEY_THEME_MODE, -100))

            val expectedColorMode = when (legacy) {
                AppCompatDelegate.MODE_NIGHT_NO -> ThemeConfig.MIUIX_COLOR_LIGHT
                AppCompatDelegate.MODE_NIGHT_YES -> ThemeConfig.MIUIX_COLOR_DARK
                else -> ThemeConfig.MIUIX_COLOR_SYSTEM
            }
            assertEquals(expectedColorMode, prefs.getInt(ThemeConfig.KEY_MIUIX_COLOR_MODE, -100))
        }
    }

    @Test
    fun explicitMiuixThemeKeepsConfiguredColorMode() {
        val prefs = FakeSharedPreferences(
            mapOf(
                ThemeConfig.KEY_THEME_MODE to ThemeConfig.THEME_MODE_MIUIX,
                ThemeConfig.KEY_MIUIX_COLOR_MODE to ThemeConfig.MIUIX_COLOR_MONET_DARK
            )
        )
        assertEquals(ThemeConfig.THEME_MODE_MIUIX, ThemeConfig.resolveThemeMode(prefs))
        assertEquals(ThemeConfig.MIUIX_COLOR_MONET_DARK, prefs.getInt(ThemeConfig.KEY_MIUIX_COLOR_MODE, -100))
    }

    @Test
    fun legacyCustomBackgroundUrisAreMigrated() {
        val prefs = FakeSharedPreferences(
            mapOf(
                ThemeConfig.KEY_THEME_MODE to ThemeConfig.THEME_MODE_CUSTOM_BG,
                "custom_bg_day_uri" to "content://day",
                "custom_bg_night_uri" to "content://night"
            )
        )
        assertEquals(ThemeConfig.THEME_MODE_MIUIX, ThemeConfig.resolveThemeMode(prefs))

        assertEquals("content://day", prefs.getString(ThemeConfig.KEY_MIUIX_CUSTOM_BG_DAY, null))
        assertEquals("content://night", prefs.getString(ThemeConfig.KEY_MIUIX_CUSTOM_BG_NIGHT, null))
        assertTrue(prefs.getBoolean(ThemeConfig.KEY_MIUIX_CUSTOM_BG_ENABLED, false))
    }

    @Test
    fun existingMiuixColorModeIsNotOverwrittenDuringMigration() {
        val prefs = FakeSharedPreferences(
            mapOf(
                ThemeConfig.KEY_THEME_MODE to AppCompatDelegate.MODE_NIGHT_NO,
                ThemeConfig.KEY_MIUIX_COLOR_MODE to ThemeConfig.MIUIX_COLOR_MONET_LIGHT
            )
        )
        assertEquals(ThemeConfig.THEME_MODE_MIUIX, ThemeConfig.resolveThemeMode(prefs))
        assertEquals(ThemeConfig.MIUIX_COLOR_MONET_LIGHT, prefs.getInt(ThemeConfig.KEY_MIUIX_COLOR_MODE, -100))
    }

    @Test
    fun customBackgroundIsNotEnabledWithoutLegacyUri() {
        val prefs = FakeSharedPreferences(mapOf(ThemeConfig.KEY_THEME_MODE to ThemeConfig.THEME_MODE_CUSTOM_BG))
        assertEquals(ThemeConfig.THEME_MODE_MIUIX, ThemeConfig.resolveThemeMode(prefs))
        assertFalse(prefs.getBoolean(ThemeConfig.KEY_MIUIX_CUSTOM_BG_ENABLED, false))
    }

    /** 仅覆盖 ThemeConfig 实际使用到的接口面，避免依赖 Android 框架的真实 SharedPreferences。 */
    private class FakeSharedPreferences(
        initial: Map<String, Any?> = emptyMap()
    ) : SharedPreferences {
        private val values: MutableMap<String, Any?> = initial.toMutableMap()

        override fun getAll(): MutableMap<String, *> = values.toMutableMap()

        override fun getString(key: String, defValue: String?): String? =
            values[key] as? String ?: defValue

        @Suppress("UNCHECKED_CAST")
        override fun getStringSet(key: String, defValues: MutableSet<String>?): MutableSet<String>? =
            (values[key] as? Set<String>)?.toMutableSet() ?: defValues

        override fun getInt(key: String, defValue: Int): Int = values[key] as? Int ?: defValue

        override fun getLong(key: String, defValue: Long): Long = values[key] as? Long ?: defValue

        override fun getFloat(key: String, defValue: Float): Float = values[key] as? Float ?: defValue

        override fun getBoolean(key: String, defValue: Boolean): Boolean =
            values[key] as? Boolean ?: defValue

        override fun contains(key: String): Boolean = values.containsKey(key)

        override fun edit(): SharedPreferences.Editor = Editor()

        override fun registerOnSharedPreferenceChangeListener(
            listener: SharedPreferences.OnSharedPreferenceChangeListener?
        ) {
        }

        override fun unregisterOnSharedPreferenceChangeListener(
            listener: SharedPreferences.OnSharedPreferenceChangeListener?
        ) {
        }

        private inner class Editor : SharedPreferences.Editor {
            private val pending: MutableMap<String, Any?> = mutableMapOf()
            private val removals: MutableSet<String> = mutableSetOf()
            private var clearAll = false

            override fun putString(key: String, value: String?): SharedPreferences.Editor {
                pending[key] = value
                removals.remove(key)
                return this
            }

            override fun putStringSet(key: String, values: MutableSet<String>?): SharedPreferences.Editor {
                pending[key] = values?.toSet()
                removals.remove(key)
                return this
            }

            override fun putInt(key: String, value: Int): SharedPreferences.Editor {
                pending[key] = value
                removals.remove(key)
                return this
            }

            override fun putLong(key: String, value: Long): SharedPreferences.Editor {
                pending[key] = value
                removals.remove(key)
                return this
            }

            override fun putFloat(key: String, value: Float): SharedPreferences.Editor {
                pending[key] = value
                removals.remove(key)
                return this
            }

            override fun putBoolean(key: String, value: Boolean): SharedPreferences.Editor {
                pending[key] = value
                removals.remove(key)
                return this
            }

            override fun remove(key: String): SharedPreferences.Editor {
                pending.remove(key)
                removals.add(key)
                return this
            }

            override fun clear(): SharedPreferences.Editor {
                pending.clear()
                removals.clear()
                clearAll = true
                return this
            }

            override fun commit(): Boolean {
                apply()
                return true
            }

            override fun apply() {
                if (clearAll) values.clear()
                removals.forEach { values.remove(it) }
                values.putAll(pending)
            }
        }
    }
}
