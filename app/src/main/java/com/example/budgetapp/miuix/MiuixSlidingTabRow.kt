package com.example.budgetapp.miuix

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalView
import com.example.budgetapp.util.HapticUtils
import top.yukonga.miuix.kmp.blur.rememberLayerBackdrop
import top.yukonga.miuix.kmp.glass.GlassSegmentedTabRow
import top.yukonga.miuix.kmp.glass.GlassTabRowDefaults
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * OS4 segmented tab row backed by official [GlassSegmentedTabRow].
 */
@Composable
fun MiuixSlidingTabRow(
    tabs: List<String>,
    selectedTabIndex: Int,
    onTabSelected: (Int) -> Unit,
    modifier: Modifier = Modifier,
    useHostGlassBackground: Boolean = false
) {
    val view = LocalView.current
    val backdrop = LocalMiuixBackdrop.current ?: rememberLayerBackdrop(backgroundColor = MiuixTheme.colorScheme.background)
    val safeIndex = selectedTabIndex.coerceIn(0, (tabs.size - 1).coerceAtLeast(0))
    GlassSegmentedTabRow(
        tabs = tabs,
        selectedIndex = safeIndex,
        onSelect = { index ->
            if (index != safeIndex) {
                HapticUtils.tap(view)
                onTabSelected(index)
            }
        },
        backdrop = backdrop,
        modifier = modifier.fillMaxWidth(),
        stroke = rememberOs4EdgeStroke(GlassTabRowDefaults.stroke())
    )
}
