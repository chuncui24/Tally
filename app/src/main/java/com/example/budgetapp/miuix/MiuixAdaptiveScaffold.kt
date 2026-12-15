package com.example.budgetapp.miuix

import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.MiuixScrollBehavior
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.basic.TabRowColors
import top.yukonga.miuix.kmp.basic.TabRowDefaults
import top.yukonga.miuix.kmp.basic.TextButtonColors
import top.yukonga.miuix.kmp.basic.TextFieldDefaults
import top.yukonga.miuix.kmp.basic.rememberTopAppBarState
import top.yukonga.miuix.kmp.blur.layerBackdrop
import top.yukonga.miuix.kmp.blur.rememberLayerBackdrop
import top.yukonga.miuix.kmp.glass.GlassBottomSheet
import top.yukonga.miuix.kmp.glass.GlassBottomSheetDefaults
import top.yukonga.miuix.kmp.glass.GlassDialog
import top.yukonga.miuix.kmp.glass.GlassDialogDefaults
import top.yukonga.miuix.kmp.glass.GlassIconButton
import top.yukonga.miuix.kmp.glass.GlassTextField
import top.yukonga.miuix.kmp.glass.GlassTopAppBar
import top.yukonga.miuix.kmp.glass.GlassTopAppBarDefaults
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.ChevronBackward
import top.yukonga.miuix.kmp.symbol.Symbol
import top.yukonga.miuix.kmp.symbol.VariableSymbol
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.utils.overScrollVertical
import top.yukonga.miuix.kmp.basic.SmallTitle as MiuixBaseSmallTitle
import top.yukonga.miuix.kmp.basic.TextButton as MiuixBaseTextButton

internal val LocalMiuixInRootScaffold = compositionLocalOf { false }

@Composable
fun TextButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    colors: TextButtonColors = ButtonDefaults.textButtonColors(),
    cornerRadius: Dp = ButtonDefaults.CornerRadius,
    minWidth: Dp = ButtonDefaults.MinWidth,
    minHeight: Dp = ButtonDefaults.MinHeight,
    insideMargin: PaddingValues = ButtonDefaults.InsideMargin
) {
    MiuixBaseTextButton(
        text = text,
        onClick = onClick,
        modifier = modifier,
        enabled = enabled,
        colors = colors,
        cornerRadius = cornerRadius,
        minWidth = minWidth,
        minHeight = minHeight,
        insideMargin = insideMargin
    )
}

@Composable
fun TextField(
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
    keyboardActions: KeyboardActions = KeyboardActions.Default,
    cornerRadius: Dp = TextFieldDefaults.CornerRadius
) {
    GlassTextField(
        value = value,
        onValueChange = onValueChange,
        modifier = modifier,
        cornerRadius = cornerRadius,
        label = label,
        enabled = enabled,
        readOnly = readOnly,
        keyboardOptions = keyboardOptions,
        keyboardActions = keyboardActions,
        singleLine = singleLine,
        maxLines = maxLines,
        minLines = minLines,
        visualTransformation = visualTransformation
    )
}

@Composable
fun MiuixGlassTextButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    primary: Boolean = false
) {
    TextButton(
        text = text,
        onClick = onClick,
        modifier = modifier,
        colors = if (primary) ButtonDefaults.textButtonColorsPrimary() else ButtonDefaults.textButtonColors()
    )
}

@Composable
fun MiuixGlassTextField(
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    label: String = "",
    singleLine: Boolean = true,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    keyboardActions: KeyboardActions = KeyboardActions.Default
) {
    TextField(
        value = value,
        onValueChange = onValueChange,
        modifier = modifier,
        label = label,
        singleLine = singleLine,
        keyboardOptions = keyboardOptions,
        keyboardActions = keyboardActions
    )
}

@Composable
fun MiuixSubPageCard(
    modifier: Modifier = Modifier,
    cornerRadius: Dp = 16.dp,
    insideMargin: PaddingValues = PaddingValues(0.dp),
    content: @Composable ColumnScope.() -> Unit
) {
    Card(
        modifier = modifier,
        cornerRadius = cornerRadius,
        insideMargin = insideMargin,
        content = content
    )
}

@Composable
fun MiuixTopBarCircleButton(
    imageVector: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    onLongClickLabel: String? = null,
    onLongClick: (() -> Unit)? = null
) {
    val backdrop = LocalMiuixBackdrop.current
    val stroke = rememberOs4EdgeStroke(GlassTopAppBarDefaults.buttonStroke())
    GlassIconButton(
        onClick = onClick,
        modifier = modifier,
        inheritTopBarMaterial = true,
        backdrop = backdrop,
        size = MiuixTopBarActionSize,
        stroke = stroke
    ) {
        val iconContent: @Composable () -> Unit = {
            Icon(
                imageVector = imageVector,
                contentDescription = contentDescription,
                tint = MiuixTheme.colorScheme.onSurface,
                modifier = Modifier.size(MiuixTopBarActionIconSize)
            )
        }
        if (onLongClick == null) {
            iconContent()
        } else {
            Box(
                modifier = Modifier
                    .size(MiuixTopBarActionSize)
                    .combinedClickable(
                        role = Role.Button,
                        onClick = onClick,
                        onLongClickLabel = onLongClickLabel,
                        onLongClick = onLongClick
                    ),
                contentAlignment = Alignment.Center
            ) {
                iconContent()
            }
        }
    }
}

@Composable
fun MiuixTopBarCircleButton(
    symbol: VariableSymbol,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    onLongClickLabel: String? = null,
    onLongClick: (() -> Unit)? = null
) {
    val backdrop = LocalMiuixBackdrop.current
    val stroke = rememberOs4EdgeStroke(GlassTopAppBarDefaults.buttonStroke())
    GlassIconButton(
        onClick = onClick,
        modifier = modifier,
        inheritTopBarMaterial = true,
        backdrop = backdrop,
        size = MiuixTopBarActionSize,
        stroke = stroke
    ) {
        val iconContent: @Composable () -> Unit = {
            Symbol(
                symbol = symbol,
                contentDescription = contentDescription,
                tint = MiuixTheme.colorScheme.onSurface,
                modifier = Modifier.size(MiuixTopBarActionIconSize)
            )
        }
        if (onLongClick == null) {
            iconContent()
        } else {
            Box(
                modifier = Modifier
                    .size(MiuixTopBarActionSize)
                    .combinedClickable(
                        role = Role.Button,
                        onClick = onClick,
                        onLongClickLabel = onLongClickLabel,
                        onLongClick = onLongClick
                    ),
                contentAlignment = Alignment.Center
            ) {
                iconContent()
            }
        }
    }
}

@Composable
fun MiuixAdaptiveScaffold(
    title: String,
    onBack: () -> Unit,
    colorMode: Int? = null,
    topBarStyleOverride: Int? = null,
    colorSourceOverride: Int? = null,
    seedColorOverride: Int? = null,
    paletteStyleIndexOverride: Int? = null,
    monetUsePaletteOverride: Boolean? = null,
    tiltLightEnabledOverride: Boolean? = null,
    listState: LazyListState = rememberLazyListState(),
    actions: @Composable RowScope.() -> Unit = {},
    floatingActionButton: @Composable () -> Unit = {},
    content: @Composable (PaddingValues, LazyListState) -> Unit
) {
    val scrollBehavior = MiuixScrollBehavior(rememberTopAppBarState())

    BudgetMiuixTheme(
        miuixColorMode = colorMode,
        colorSourceOverride = colorSourceOverride,
        seedColorOverride = seedColorOverride,
        paletteStyleIndexOverride = paletteStyleIndexOverride,
        monetUsePaletteOverride = monetUsePaletteOverride,
        tiltLightEnabledOverride = tiltLightEnabledOverride
    ) {
        val bgColor = MiuixTheme.colorScheme.background
        val backdrop = rememberLayerBackdrop(backgroundColor = bgColor)

        CompositionLocalProvider(
            LocalMiuixBackdrop provides backdrop,
            LocalMiuixInRootScaffold provides true
        ) {
            Scaffold(
                containerColor = bgColor,
                topBar = {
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
                },
                floatingActionButton = floatingActionButton
            ) { innerPadding ->
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .layerBackdrop(backdrop)
                        .background(bgColor)
                        .overScrollVertical()
                        .nestedScroll(scrollBehavior.nestedScrollConnection)
                ) {
                    content(innerPadding, listState)
                }
            }
        }
    }
}

@Composable
fun miuixBareWallpaperTextColor(isSecondary: Boolean = false): Color {
    return if (isSecondary) {
        MiuixTheme.colorScheme.onSurfaceVariantSummary
    } else {
        MiuixTheme.colorScheme.onSurface
    }
}

@Composable
fun miuixBareWallpaperShadow(): Shadow? = null

@Composable
fun SmallTitle(
    text: String,
    modifier: Modifier = Modifier,
    textColor: Color = Color.Unspecified,
    insideMargin: PaddingValues = PaddingValues(horizontal = 16.dp, vertical = 8.dp)
) {
    MiuixBaseSmallTitle(
        text = text,
        modifier = modifier,
        textColor = if (textColor != Color.Unspecified) textColor else MiuixTheme.colorScheme.onBackgroundVariant,
        insideMargin = insideMargin
    )
}

@Composable
fun TabRow(
    tabs: List<String>,
    selectedTabIndex: Int,
    modifier: Modifier = Modifier,
    colors: TabRowColors = TabRowDefaults.tabRowColors(),
    onTabSelected: (Int) -> Unit
) {
    MiuixSlidingTabRow(
        tabs = tabs,
        selectedTabIndex = selectedTabIndex,
        onTabSelected = onTabSelected,
        modifier = modifier
    )
}

@Composable
fun WindowDialog(
    show: MutableState<Boolean>,
    title: String? = null,
    summary: String? = null,
    onDismissRequest: (() -> Unit)? = null,
    content: @Composable () -> Unit
) {
    WindowDialog(
        show = show.value,
        title = title,
        summary = summary,
        onDismissRequest = {
            if (onDismissRequest != null) {
                onDismissRequest()
            } else {
                show.value = false
            }
        },
        content = content
    )
}

@Composable
fun WindowDialog(
    show: Boolean,
    title: String? = null,
    summary: String? = null,
    onDismissRequest: (() -> Unit)? = null,
    content: @Composable () -> Unit
) {
    val inRootScaffold = LocalMiuixInRootScaffold.current
    if (!inRootScaffold) {
        if (!show) return
        val fallbackBackdrop = LocalMiuixBackdrop.current ?: rememberLayerBackdrop(backgroundColor = Color.Transparent)
        Scaffold(containerColor = Color.Transparent) {
            CompositionLocalProvider(
                LocalMiuixInRootScaffold provides true,
                LocalMiuixBackdrop provides fallbackBackdrop
            ) {
                val stroke = rememberOs4EdgeStroke(GlassDialogDefaults.stroke())
                GlassDialog(
                    onDismissRequest = onDismissRequest ?: {},
                    show = show,
                    backdrop = fallbackBackdrop,
                    renderInRootScaffold = true,
                    title = title,
                    summary = summary,
                    stroke = stroke,
                    content = content
                )
            }
        }
        return
    }
    val backdrop = LocalMiuixBackdrop.current
    val stroke = rememberOs4EdgeStroke(GlassDialogDefaults.stroke())
    GlassDialog(
        onDismissRequest = onDismissRequest ?: {},
        show = show,
        backdrop = backdrop,
        renderInRootScaffold = true,
        title = title,
        summary = summary,
        stroke = stroke,
        content = content
    )
}

@Composable
fun WindowBottomSheet(
    show: Boolean,
    title: String? = null,
    startAction: (@Composable () -> Unit)? = null,
    endAction: (@Composable () -> Unit)? = null,
    allowDismiss: Boolean = true,
    onDismissRequest: (() -> Unit)? = null,
    content: @Composable () -> Unit
) {
    val inRootScaffold = LocalMiuixInRootScaffold.current
    if (!inRootScaffold) {
        if (!show) return
        val fallbackBackdrop = LocalMiuixBackdrop.current ?: rememberLayerBackdrop(backgroundColor = Color.Transparent)
        Scaffold(containerColor = Color.Transparent) {
            CompositionLocalProvider(
                LocalMiuixInRootScaffold provides true,
                LocalMiuixBackdrop provides fallbackBackdrop
            ) {
                val stroke = rememberOs4EdgeStroke(GlassBottomSheetDefaults.stroke())
                GlassBottomSheet(
                    onDismissRequest = onDismissRequest ?: {},
                    show = show,
                    backdrop = fallbackBackdrop,
                    allowDismiss = allowDismiss,
                    renderInRootScaffold = true,
                    progressiveBlur = true,
                    title = title,
                    startAction = startAction,
                    endAction = endAction,
                    stroke = stroke
                ) { innerPadding ->
                    Box(modifier = Modifier.padding(innerPadding)) {
                        content()
                    }
                }
            }
        }
        return
    }
    val backdrop = LocalMiuixBackdrop.current
    val stroke = rememberOs4EdgeStroke(GlassBottomSheetDefaults.stroke())
    GlassBottomSheet(
        onDismissRequest = onDismissRequest ?: {},
        show = show,
        backdrop = backdrop,
        allowDismiss = allowDismiss,
        renderInRootScaffold = true,
        progressiveBlur = true,
        title = title,
        startAction = startAction,
        endAction = endAction,
        stroke = stroke
    ) { innerPadding ->
        Box(modifier = Modifier.padding(innerPadding)) {
            content()
        }
    }
}

@Composable
fun Modifier.miuixDialogItemGlass(
    cornerRadius: Dp = 12.dp,
    fallbackBg: Color = Color.Unspecified,
    tintBaseColor: Color? = null,
    tintAlpha: Int? = null,
    highlighted: Boolean = false
): Modifier {
    val shape = RoundedCornerShape(cornerRadius)
    val resolvedBg = when {
        fallbackBg != Color.Unspecified -> fallbackBg
        highlighted -> MiuixTheme.colorScheme.primary.copy(alpha = 0.14f)
        else -> MiuixTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)
    }
    return this
        .clip(shape)
        .background(resolvedBg)
}
