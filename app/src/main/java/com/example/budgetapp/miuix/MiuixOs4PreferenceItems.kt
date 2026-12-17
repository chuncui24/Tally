package com.example.budgetapp.miuix

import androidx.compose.runtime.Composable
import top.yukonga.miuix.kmp.glass.GlassDropdownPreference
import top.yukonga.miuix.kmp.preference.ArrowPreference
import top.yukonga.miuix.kmp.preference.SwitchPreference

/**
 * OS4 (Miuix 0.9.5) 偏好项封装：
 * 统一为 12-17 新增页面提供与旧 Super* 调用点一致的命名参数，
 * 底层全部使用 Miuix OS4 的 ArrowPreference / SwitchPreference / GlassDropdownPreference。
 */
@Composable
fun MiuixArrowPreference(
    title: String,
    onClick: () -> Unit,
    summary: String? = null,
    enabled: Boolean = true
) {
    ArrowPreference(
        title = title,
        summary = summary,
        onClick = onClick,
        enabled = enabled
    )
}

@Composable
fun MiuixSwitchPreference(
    title: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    summary: String? = null,
    enabled: Boolean = true
) {
    SwitchPreference(
        title = title,
        summary = summary,
        checked = checked,
        onCheckedChange = onCheckedChange,
        enabled = enabled
    )
}

@Composable
fun MiuixDropdownPreference(
    title: String,
    items: List<String>,
    selectedIndex: Int,
    onSelectedIndexChange: (Int) -> Unit,
    summary: String? = null
) {
    GlassDropdownPreference(
        title = title,
        summary = summary,
        items = items,
        selectedIndex = selectedIndex,
        onSelectedIndexChange = onSelectedIndexChange,
        backdrop = LocalMiuixBackdrop.current
    )
}