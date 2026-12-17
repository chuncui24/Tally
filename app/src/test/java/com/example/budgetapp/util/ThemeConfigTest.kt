package com.example.budgetapp.util

import android.content.SharedPreferences
import androidx.appcompat.app.AppCompatDelegate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.lang.reflect.Proxy

class ThemeConfigTest {
    @Test
    fun unsetThemeDefaultsToMiuix() {
        assertEquals(ThemeConfig.THEME_MODE_MIUIX, ThemeConfig.resolveThemeMode(preferences()))
    }

    @Test
    fun legacySavedThemeNormalizesToMiuix() {
        for (theme in listOf(
            AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM,
            AppCompatDelegate.MODE_NIGHT_NO,
            AppCompatDelegate.MODE_NIGHT_YES,
            ThemeConfig.THEME_MODE_CUSTOM_BG,
            ThemeConfig.THEME_MODE_MIUIX
        )) {
            assertEquals(ThemeConfig.THEME_MODE_MIUIX, ThemeConfig.resolveThemeMode(preferences(mapOf(ThemeConfig.KEY_THEME_MODE to theme))))
        }
    }

    @Test
    fun os4ThemeDefaultsMatchSpec() {
        val prefs = preferences()
        assertEquals(ThemeConfig.MIUIX_COLOR_SOURCE_DEFAULT, ThemeConfig.resolveColorSource(prefs))
        assertEquals(ThemeConfig.DEFAULT_MIUIX_SEED_COLOR, ThemeConfig.resolveSeedColor(prefs))
        assertEquals(0, ThemeConfig.resolvePaletteStyleIndex(prefs))
        assertFalse(ThemeConfig.resolveMonetUsePaletteStyle(prefs))
        assertTrue(ThemeConfig.resolveTiltLightEnabled(prefs))
    }

    @Test
    fun legacyMonetColorModeInfersMonetSourceWhenNewKeyUnset() {
        val prefs = preferences(mapOf(ThemeConfig.KEY_MIUIX_COLOR_MODE to ThemeConfig.MIUIX_COLOR_MONET_DARK))
        assertEquals(ThemeConfig.MIUIX_COLOR_SOURCE_MONET, ThemeConfig.resolveColorSource(prefs))
    }

    @Test
    fun explicitColorSourceOverridesLegacyMonetMode() {
        val prefs = preferences(
            mapOf(
                ThemeConfig.KEY_MIUIX_COLOR_MODE to ThemeConfig.MIUIX_COLOR_MONET_SYSTEM,
                ThemeConfig.KEY_MIUIX_COLOR_SOURCE to ThemeConfig.MIUIX_COLOR_SOURCE_SEED
            )
        )
        assertEquals(ThemeConfig.MIUIX_COLOR_SOURCE_SEED, ThemeConfig.resolveColorSource(prefs))
    }

    private fun preferences(values: Map<String, Any> = emptyMap()): SharedPreferences {
        val type = SharedPreferences::class.java
        val editorType = SharedPreferences.Editor::class.java
        val store = values.toMutableMap()
        lateinit var editor: SharedPreferences.Editor
        editor = Proxy.newProxyInstance(editorType.classLoader, arrayOf(editorType)) { _, method, args ->
            when (method.name) {
                "putInt" -> { store[args[0] as String] = args[1] as Int; editor }
                "putString" -> { store[args[0] as String] = args[1] as String; editor }
                "putBoolean" -> { store[args[0] as String] = args[1] as Boolean; editor }
                "apply", "commit" -> true
                else -> error("Unexpected Editor method: ${method.name}")
            }
        } as SharedPreferences.Editor
        return Proxy.newProxyInstance(type.classLoader, arrayOf(type)) { _, method, args ->
            when (method.name) {
                "contains" -> store.containsKey(args[0] as String)
                "getInt" -> (store[args[0] as String] as? Int) ?: args[1]
                "getBoolean" -> (store[args[0] as String] as? Boolean) ?: args[1]
                "getString" -> (store[args[0] as String] as? String) ?: args[1]
                "edit" -> editor
                else -> error("Unexpected SharedPreferences method: ${method.name}")
            }
        } as SharedPreferences
    }
}