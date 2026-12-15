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
    fun savedThemeOverridesTheDefault() {
        for (theme in listOf(
            AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM,
            AppCompatDelegate.MODE_NIGHT_NO,
            AppCompatDelegate.MODE_NIGHT_YES,
            ThemeConfig.THEME_MODE_CUSTOM_BG,
            ThemeConfig.THEME_MODE_MIUIX
        )) {
            assertEquals(theme, ThemeConfig.resolveThemeMode(preferences(mapOf(ThemeConfig.KEY_THEME_MODE to theme))))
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
        return Proxy.newProxyInstance(type.classLoader, arrayOf(type)) { _, method, args ->
            when (method.name) {
                "contains" -> values.containsKey(args[0] as String)
                "getInt" -> (values[args[0] as String] as? Int) ?: args[1]
                "getBoolean" -> (values[args[0] as String] as? Boolean) ?: args[1]
                "getString" -> (values[args[0] as String] as? String) ?: args[1]
                else -> error("Unexpected SharedPreferences method: ${method.name}")
            }
        } as SharedPreferences
    }
}
