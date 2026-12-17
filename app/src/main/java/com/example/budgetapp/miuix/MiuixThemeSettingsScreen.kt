package com.example.budgetapp.miuix

import android.os.Build
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.budgetapp.util.ThemeConfig
import top.yukonga.miuix.kmp.basic.ColorPalette
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.glass.GlassDropdownPreference
import top.yukonga.miuix.kmp.preference.SwitchPreference
import top.yukonga.miuix.kmp.theme.MiuixTheme

object MiuixThemeSettingsEntry {
    @JvmStatic
    fun attach(activity: ComponentActivity) {
        activity.setContent {
            MiuixThemeSettingsScreen(onBack = { activity.finish() })
        }
    }
}

@Composable
fun MiuixThemeSettingsScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val darkModeItems = remember { ThemeConfig.MIUIX_DARK_MODE_LABELS.toList() }
    val colorSourceItems = remember { ThemeConfig.MIUIX_COLOR_SOURCE_LABELS.toList() }
    val paletteStyleItems = remember { ThemeConfig.MIUIX_PALETTE_STYLE_LABELS.toList() }
    val presetSeeds = remember { ThemeConfig.MIUIX_PRESET_SEED_COLORS.toList() }

    var selectedDarkMode by remember { mutableIntStateOf(ThemeConfig.getMiuixDarkMode(context)) }
    var selectedColorSource by remember { mutableIntStateOf(ThemeConfig.getMiuixColorSource(context)) }
    var seedColorArgb by remember { mutableIntStateOf(ThemeConfig.getMiuixSeedColor(context)) }
    var paletteStyleIndex by remember { mutableIntStateOf(ThemeConfig.getMiuixPaletteStyleIndex(context)) }
    var monetUsePalette by remember { mutableStateOf(ThemeConfig.isMiuixMonetUsePaletteStyle(context)) }
    var tiltLightEnabled by remember { mutableStateOf(ThemeConfig.isMiuixTiltLightEnabled(context)) }

    val colorMode = remember(selectedDarkMode, selectedColorSource) {
        val base = if (selectedColorSource == ThemeConfig.MIUIX_COLOR_SOURCE_DEFAULT) {
            ThemeConfig.MIUIX_COLOR_SYSTEM
        } else {
            ThemeConfig.MIUIX_COLOR_MONET_SYSTEM
        }
        base + selectedDarkMode.coerceIn(ThemeConfig.MIUIX_DARK_SYSTEM, ThemeConfig.MIUIX_DARK_DARK)
    }

    MiuixAdaptiveScaffold(
        title = "主题设置",
        onBack = onBack,
        colorMode = colorMode,
        colorSourceOverride = selectedColorSource,
        seedColorOverride = seedColorArgb,
        paletteStyleIndexOverride = paletteStyleIndex,
        monetUsePaletteOverride = monetUsePalette,
        tiltLightEnabledOverride = tiltLightEnabled
    ) { paddingValues, listState ->
        val backdrop = LocalMiuixBackdrop.current
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                start = 12.dp,
                end = 12.dp,
                top = paddingValues.calculateTopPadding() + 12.dp,
                bottom = paddingValues.calculateBottomPadding() + 24.dp
            ),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                SmallTitle(text = "外观模式")
                MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
                    if (backdrop != null) {
                        GlassDropdownPreference(
                            title = "深浅色",
                            summary = darkModeItems.getOrElse(selectedDarkMode) { "跟随系统" },
                            items = darkModeItems,
                            selectedIndex = selectedDarkMode,
                            backdrop = backdrop,
                            onSelectedIndexChange = { index ->
                                selectedDarkMode = index
                                ThemeConfig.setMiuixAppearance(
                                    context,
                                    index,
                                    selectedColorSource != ThemeConfig.MIUIX_COLOR_SOURCE_DEFAULT
                                )
                                ThemeConfig.applyNightMode(context)
                            }
                        )
                        GlassDropdownPreference(
                            title = "配色来源",
                            summary = colorSourceItems.getOrElse(selectedColorSource) { "官方默认" },
                            items = colorSourceItems,
                            selectedIndex = selectedColorSource,
                            backdrop = backdrop,
                            onSelectedIndexChange = { index ->
                                selectedColorSource = index
                                ThemeConfig.setMiuixColorSource(context, index)
                                ThemeConfig.applyNightMode(context)
                            }
                        )
                    }
                }
            }

            if (selectedColorSource != ThemeConfig.MIUIX_COLOR_SOURCE_DEFAULT) {
                item {
                    SmallTitle(text = "OS4 调色板与种子色")
                    MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
                        if (selectedColorSource == ThemeConfig.MIUIX_COLOR_SOURCE_MONET) {
                            SwitchPreference(
                                title = "应用 OS4 调色板风格",
                                summary = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                                    "使用系统强调色驱动 CMF 等 OS4 调色板"
                                } else {
                                    "当前系统版本不支持系统 Monet，已自动回落为默认配色"
                                },
                                checked = monetUsePalette,
                                enabled = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S,
                                onCheckedChange = { checked ->
                                    monetUsePalette = checked
                                    ThemeConfig.setMiuixMonetUsePaletteStyle(context, checked)
                                }
                            )
                        }

                        if (selectedColorSource == ThemeConfig.MIUIX_COLOR_SOURCE_SEED || monetUsePalette) {
                            if (backdrop != null) {
                                GlassDropdownPreference(
                                    title = "调色板风格",
                                    summary = paletteStyleItems.getOrElse(paletteStyleIndex) { "CMF (OS4)" },
                                    items = paletteStyleItems,
                                    selectedIndex = paletteStyleIndex,
                                    backdrop = backdrop,
                                    onSelectedIndexChange = { index ->
                                        paletteStyleIndex = index
                                        ThemeConfig.setMiuixPaletteStyleIndex(context, index)
                                    }
                                )
                            }
                        }

                        if (selectedColorSource == ThemeConfig.MIUIX_COLOR_SOURCE_SEED) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 12.dp),
                                verticalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Text(
                                    text = "主题种子色",
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = MiuixTheme.colorScheme.onSurface
                                )
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    presetSeeds.forEach { preset ->
                                        val selected = preset == seedColorArgb
                                        Box(
                                            modifier = Modifier
                                                .size(34.dp)
                                                .clip(CircleShape)
                                                .background(Color(preset))
                                                .then(
                                                    if (selected) {
                                                        Modifier.border(2.5.dp, MiuixTheme.colorScheme.onSurface, CircleShape)
                                                    } else {
                                                        Modifier
                                                    }
                                                )
                                                .clickable {
                                                    seedColorArgb = preset
                                                    ThemeConfig.setMiuixSeedColor(context, preset)
                                                }
                                        )
                                    }
                                }
                                ColorPalette(
                                    color = Color(seedColorArgb),
                                    onColorChanged = { color ->
                                        val argb = color.toArgb()
                                        seedColorArgb = argb
                                        ThemeConfig.setMiuixSeedColor(context, argb)
                                    },
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }
                        }
                    }
                }
            }

            item {
                SmallTitle(text = "液态玻璃质感")
                MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
                    SwitchPreference(
                        title = "动态边缘高光 (TiltLight)",
                        summary = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                            "随设备倾斜动态折射玻璃边缘高光"
                        } else {
                            "需要 Android 13 及以上系统支持"
                        },
                        checked = tiltLightEnabled && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU,
                        enabled = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU,
                        onCheckedChange = { checked ->
                            tiltLightEnabled = checked
                            ThemeConfig.setMiuixTiltLightEnabled(context, checked)
                        }
                    )
                }
            }

            item {
                Spacer(modifier = Modifier.height(8.dp))
            }
        }
    }
}
