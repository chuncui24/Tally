package com.example.budgetapp.miuix

import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import top.yukonga.miuix.kmp.basic.ScrollBehavior
import top.yukonga.miuix.kmp.glass.GlassTopAppBar
import top.yukonga.miuix.kmp.glass.GlassTopAppBarDefaults
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.ChevronBackward

/** 玻璃刷新标记；OS4 路径下保留给旧的大件页刷新触发使用。 */
internal val LocalMiuixGlassRefreshTick = compositionLocalOf<State<Int>?> { null }

/** OS4 玻璃顶部栏（AI 记账等自绘 Scaffold 页面使用）。 */
@Composable
fun MiuixAdaptiveTopAppBar(
    title: String,
    onBack: () -> Unit,
    scrollBehavior: ScrollBehavior,
    actions: @Composable RowScope.() -> Unit = {}
) {
    val backdrop = LocalMiuixBackdrop.current
    GlassTopAppBar(
        title = title,
        backdrop = backdrop,
        scrollBehavior = scrollBehavior,
        progressiveBlur = true,
        stroke = rememberOs4EdgeStroke(GlassTopAppBarDefaults.buttonStroke()),
        navigationIcon = {
            MiuixTopBarCircleButton(
                symbol = MiuixIcons.Symbol.ChevronBackward,
                contentDescription = "返回",
                onClick = onBack,
                modifier = Modifier.padding(start = MiuixTopBarActionEdgePadding)
            )
        },
        actions = actions
    )
}

/** OS4 玻璃输入框，兼容 12-17 新增页面中的调用。 */
@Composable
fun MiuixOs4TextField(
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    readOnly: Boolean = false,
    label: String = "",
    singleLine: Boolean = false,
    maxLines: Int = if (singleLine) 1 else Int.MAX_VALUE,
    minLines: Int = 1,
    visualTransformation: VisualTransformation = VisualTransformation.None,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    keyboardActions: KeyboardActions = KeyboardActions.Default
) {
    TextField(
        value = value,
        onValueChange = onValueChange,
        modifier = modifier,
        enabled = enabled,
        readOnly = readOnly,
        label = label,
        singleLine = singleLine,
        maxLines = maxLines,
        minLines = minLines,
        visualTransformation = visualTransformation,
        keyboardOptions = keyboardOptions,
        keyboardActions = keyboardActions
    )
}