package com.example.budgetapp.miuix

import android.app.Activity
import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
import com.example.budgetapp.util.ThemeConfig
import top.yukonga.miuix.kmp.blur.Backdrop
import top.yukonga.miuix.kmp.theme.MiuixTheme

val LocalMiuixBackdrop = compositionLocalOf<Backdrop?> { null }
val LocalMiuixTiltLightEnabled = compositionLocalOf { false }

object FinanceColors {
    // HyperOS / Miuix harmonized semantic finance tokens (Chinese accounting convention: 收入红 / 支出绿)
    val RedLight = Color(0xFFE53935)
    val RedDark = Color(0xFFFF6B60)
    val GreenLight = Color(0xFF24B47E)
    val GreenDark = Color(0xFF4CD99A)
    val WarningLight = Color(0xFFFB8C00)
    val WarningDark = Color(0xFFFFB74D)

    val ExpenseLight = RedLight
    val ExpenseDark = RedDark
    val IncomeLight = GreenLight
    val IncomeDark = GreenDark

    val destructive: Color
        @Composable get() = MiuixTheme.colorScheme.error

    val incomeRed: Color
        @Composable get() {
            val dark = isMiuixDarkTheme(ThemeConfig.getMiuixColorMode(LocalContext.current))
            return if (dark) RedDark else RedLight
        }

    val expenseGreen: Color
        @Composable get() {
            val dark = isMiuixDarkTheme(ThemeConfig.getMiuixColorMode(LocalContext.current))
            return if (dark) GreenDark else GreenLight
        }

    val warning: Color
        @Composable get() {
            val dark = isMiuixDarkTheme(ThemeConfig.getMiuixColorMode(LocalContext.current))
            return if (dark) WarningDark else WarningLight
        }
}

@Composable
fun isMiuixDarkTheme(miuixColorMode: Int): Boolean {
    return when (miuixColorMode) {
        ThemeConfig.MIUIX_COLOR_LIGHT, ThemeConfig.MIUIX_COLOR_MONET_LIGHT -> false
        ThemeConfig.MIUIX_COLOR_DARK, ThemeConfig.MIUIX_COLOR_MONET_DARK -> true
        else -> isSystemInDarkTheme()
    }
}

@Composable
fun BudgetMiuixTheme(
    miuixColorMode: Int? = null,
    colorSourceOverride: Int? = null,
    seedColorOverride: Int? = null,
    paletteStyleIndexOverride: Int? = null,
    monetUsePaletteOverride: Boolean? = null,
    tiltLightEnabledOverride: Boolean? = null,
    content: @Composable () -> Unit
) {
    val context = LocalContext.current
    val resolvedMode = miuixColorMode ?: ThemeConfig.getMiuixColorMode(context)
    val isDark = isMiuixDarkTheme(resolvedMode)

    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? Activity)?.window ?: return@SideEffect
            WindowCompat.getInsetsController(window, view).apply {
                isAppearanceLightStatusBars = !isDark
                isAppearanceLightNavigationBars = !isDark
            }
        }
    }

    val configuration = LocalConfiguration.current
    val controller = remember(
        context,
        configuration,
        resolvedMode,
        colorSourceOverride,
        seedColorOverride,
        paletteStyleIndexOverride,
        monetUsePaletteOverride
    ) {
        buildMiuixThemeController(
            context = context,
            colorModeOverride = resolvedMode,
            colorSourceOverride = colorSourceOverride,
            seedColorOverride = seedColorOverride,
            paletteStyleIndexOverride = paletteStyleIndexOverride,
            monetUsePaletteOverride = monetUsePaletteOverride
        )
    }

    val tiltLightEnabled = (tiltLightEnabledOverride ?: ThemeConfig.isMiuixTiltLightEnabled(context)) &&
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU

    MiuixTheme(controller = controller) {
        CompositionLocalProvider(LocalMiuixTiltLightEnabled provides tiltLightEnabled) {
            content()
        }
    }
}
