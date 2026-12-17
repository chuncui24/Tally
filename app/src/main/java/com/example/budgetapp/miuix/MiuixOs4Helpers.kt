package com.example.budgetapp.miuix

import android.os.Build
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import top.yukonga.miuix.kmp.material.EdgeStroke
import top.yukonga.miuix.kmp.material.rememberTiltLight
import top.yukonga.miuix.kmp.symbol.Symbol
import top.yukonga.miuix.kmp.symbol.VariableSymbol
import top.yukonga.miuix.kmp.symbol.toImageVector
import top.yukonga.miuix.kmp.theme.MiuixTheme

internal val MiuixModuleTopBarHeight = 56.dp
internal val MiuixModuleTopBarContentOffset = 4.dp
internal val MiuixModuleTitleStartPadding = 24.dp
internal val MiuixModuleContentTopSpacing = 16.dp
internal val MiuixTopBarActionSize = 42.dp
internal val MiuixTopBarActionIconSize = 24.dp
internal val MiuixTopBarActionEdgePadding = 14.dp
internal val MiuixTopBarActionSpacing = 6.dp
internal const val MIUIX_MODULE_TITLE_SIZE_SP = 28
internal const val MIUIX_MODULE_TITLE_WEIGHT = 600

@Composable
fun rememberOs4EdgeStroke(base: EdgeStroke): EdgeStroke {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU || !LocalMiuixTiltLightEnabled.current) {
        return base
    }
    val primary = base.primary ?: return base
    val tiltedPrimary = rememberTiltLight(primary)
    val secondary = base.secondary
    val tiltedSecondary = if (secondary != null) rememberTiltLight(secondary) else null
    return remember(base, tiltedPrimary, tiltedSecondary) {
        if (tiltedSecondary != null) {
            base.copy(primary = tiltedPrimary, secondary = tiltedSecondary)
        } else {
            base.copy(primary = tiltedPrimary)
        }
    }
}

@Composable
fun rememberSymbolImageVector(symbol: VariableSymbol): ImageVector {
    return remember(symbol) {
        symbol.toImageVector()
    }
}

@Composable
fun MiuixSymbolIcon(
    symbol: VariableSymbol,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    tint: Color = MiuixTheme.colorScheme.onSurface
) {
    Symbol(
        symbol = symbol,
        contentDescription = contentDescription,
        modifier = modifier,
        tint = tint
    )
}

fun applyOs4SystemBars(activity: android.app.Activity) {
    val isDark = com.example.budgetapp.util.ThemeConfig.isMiuixEffectiveDark(activity)
    val window = activity.window ?: return
    @Suppress("DEPRECATION")
    window.statusBarColor = android.graphics.Color.TRANSPARENT
    @Suppress("DEPRECATION")
    window.navigationBarColor = android.graphics.Color.TRANSPARENT
    androidx.core.view.WindowCompat.getInsetsController(window, window.decorView).apply {
        isAppearanceLightStatusBars = !isDark
        isAppearanceLightNavigationBars = !isDark
    }
}

object MiuixOs4SystemBars {
    @JvmStatic
    fun apply(activity: android.app.Activity) = applyOs4SystemBars(activity)
}
