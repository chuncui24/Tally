package com.example.budgetapp.miuix

import android.content.Context
import android.content.Intent
import android.view.View
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableIntState
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.unit.dp
import com.example.budgetapp.R
import com.example.budgetapp.ui.SettingsActivity
import com.example.budgetapp.util.HapticUtils
import com.example.budgetapp.util.LedgerManager
import com.example.budgetapp.util.ThemeConfig
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.blur.Backdrop
import top.yukonga.miuix.kmp.blur.rememberLayerBackdrop
import top.yukonga.miuix.kmp.glass.GlassNavigationBar
import top.yukonga.miuix.kmp.glass.GlassNavigationBarDefaults
import top.yukonga.miuix.kmp.glass.GlassNavigationItem
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.BankCards
import top.yukonga.miuix.kmp.icon.symbol.DigitalStatistics
import top.yukonga.miuix.kmp.icon.symbol.Months
import top.yukonga.miuix.kmp.icon.symbol.Notes
import top.yukonga.miuix.kmp.icon.symbol.Wallet
import top.yukonga.miuix.kmp.symbol.VariableSymbol
import top.yukonga.miuix.kmp.symbol.toImageVector
import top.yukonga.miuix.kmp.theme.MiuixTheme

data class MiuixNavTab(
    val destinationId: Int,
    val label: String,
    val symbol: VariableSymbol
) {
    val icon: ImageVector by lazy { symbol.toImageVector() }
}

class MiuixFloatingNavController(
    private val composeView: ComposeView,
    @Suppress("UNUSED_PARAMETER") blurSourceView: View?,
    initialDestinationId: Int,
    initialColorMode: Int,
    showBudget: Boolean,
    showAssets: Boolean,
    showDetails: Boolean,
    private val onSelectDestination: (Int) -> Unit
) {
    private val selectedIdState: MutableIntState = mutableIntStateOf(initialDestinationId)
    private val colorModeState: MutableIntState = mutableIntStateOf(initialColorMode)
    private var showBudgetState: Boolean = showBudget
    private var showAssetsState: Boolean = showAssets
    private var showDetailsState: Boolean = showDetails
    private var recordLabelState: String = "记账"
    private val visibleTabsState: MutableState<List<MiuixNavTab>> = mutableStateOf(
        buildTabs(showBudget, showAssets, showDetails, recordLabelState)
    )

    init {
        composeView.setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
        composeView.setContent {
            BudgetMiuixTheme(miuixColorMode = colorModeState.intValue) {
                val backdrop = rememberLayerBackdrop(backgroundColor = MiuixTheme.colorScheme.background)
                MiuixOs4FloatingNavBar(
                    tabs = visibleTabsState.value,
                    selectedDestinationId = selectedIdState.intValue,
                    backdrop = backdrop,
                    onSelect = { destId ->
                        selectedIdState.intValue = destId
                        onSelectDestination(destId)
                    }
                )
            }
        }
    }

    fun setSelectedDestination(destinationId: Int) {
        selectedIdState.intValue = destinationId
    }

    fun updateState(
        colorMode: Int,
        showBudget: Boolean,
        showAssets: Boolean,
        showDetails: Boolean
    ) {
        colorModeState.intValue = colorMode
        showBudgetState = showBudget
        showAssetsState = showAssets
        showDetailsState = showDetails
        visibleTabsState.value = buildTabs(showBudget, showAssets, showDetails, recordLabelState)
    }

    fun setRecordTabLabel(label: String) {
        val clean = label.ifBlank { "记账" }
        if (recordLabelState != clean) {
            recordLabelState = clean
            visibleTabsState.value = buildTabs(showBudgetState, showAssetsState, showDetailsState, recordLabelState)
        }
    }

    companion object {
        @JvmStatic
        fun attach(
            composeView: ComposeView,
            blurSourceView: View?,
            initialDestinationId: Int,
            initialColorMode: Int,
            showBudget: Boolean,
            showAssets: Boolean,
            showDetails: Boolean,
            onSelectDestination: java.util.function.IntConsumer
        ): MiuixFloatingNavController {
            return MiuixFloatingNavController(
                composeView = composeView,
                blurSourceView = blurSourceView,
                initialDestinationId = initialDestinationId,
                initialColorMode = initialColorMode,
                showBudget = showBudget,
                showAssets = showAssets,
                showDetails = showDetails,
                onSelectDestination = { destId -> onSelectDestination.accept(destId) }
            )
        }

        fun buildTabs(
            showBudget: Boolean,
            showAssets: Boolean,
            showDetails: Boolean,
            recordLabel: String = "记账"
        ): List<MiuixNavTab> = buildList {
            add(MiuixNavTab(R.id.nav_record, recordLabel.ifBlank { "记账" }, MiuixIcons.Symbol.Months))
            if (showBudget) {
                add(MiuixNavTab(R.id.nav_budget, "预算", MiuixIcons.Symbol.Wallet))
            }
            if (showAssets) {
                add(MiuixNavTab(R.id.nav_assets, "资产", MiuixIcons.Symbol.BankCards))
            }
            if (showDetails) {
                add(MiuixNavTab(R.id.nav_details, "明细", MiuixIcons.Symbol.Notes))
            }
            add(MiuixNavTab(R.id.nav_stats, "统计", MiuixIcons.Symbol.DigitalStatistics))
        }
    }
}

@Composable
fun MiuixOs4FloatingNavBar(
    tabs: List<MiuixNavTab>,
    selectedDestinationId: Int,
    backdrop: Backdrop?,
    modifier: Modifier = Modifier,
    onSelect: (Int) -> Unit
) {
    val hostView = LocalView.current
    val selectedIndex = tabs.indexOfFirst { it.destinationId == selectedDestinationId }
        .coerceIn(0, (tabs.size - 1).coerceAtLeast(0))
    val items = tabs.map { tab ->
        GlassNavigationItem(
            icon = tab.icon,
            label = tab.label
        )
    }

    BoxWithConstraints(
        modifier = modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(horizontal = 20.dp, vertical = 10.dp)
            .pointerInput(tabs) {
                val longPressTimeoutMs = viewConfiguration.longPressTimeoutMillis
                coroutineScope {
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                        val tabCount = tabs.size.coerceAtLeast(1)
                        val idx = ((down.position.x / size.width.toFloat().coerceAtLeast(1f)) * tabCount)
                            .toInt()
                            .coerceIn(0, tabCount - 1)
                        val tab = tabs[idx]
                        var triggered = false
                        val job = launch {
                            delay(longPressTimeoutMs)
                            triggered = true
                            handleNavTabLongPress(hostView, tab.destinationId)
                        }
                        waitForUpOrCancellation(pass = PointerEventPass.Initial)
                        job.cancel()
                        if (triggered) {
                            down.consume()
                        }
                    }
                }
            },
        contentAlignment = Alignment.BottomCenter
    ) {
        GlassNavigationBar(
            items = items,
            selectedIndex = selectedIndex,
            onSelect = { idx ->
                val target = tabs.getOrNull(idx) ?: return@GlassNavigationBar
                HapticUtils.tap(hostView, HapticUtils.Scope.NAV_BAR)
                onSelect(target.destinationId)
            },
            backdrop = backdrop,
            defaultWindowInsetsPadding = false,
            stroke = rememberOs4EdgeStroke(GlassNavigationBarDefaults.stroke())
        )
    }
}

private fun handleNavTabLongPress(hostView: View, destinationId: Int) {
    val ctx = hostView.context
    when (destinationId) {
        R.id.nav_record -> {
            if (LedgerManager.isMultiLedgerEnabled(ctx)) {
                HapticUtils.longPress(hostView)
                MiuixLedgerManagerActivity.start(ctx)
            }
        }
        R.id.nav_stats -> {
            val prefs = ctx.getSharedPreferences(ThemeConfig.PREFS_NAME, Context.MODE_PRIVATE)
            val isMinimalist = try {
                prefs.getBoolean("minimalist_mode", false)
            } catch (_: Exception) {
                false
            }
            if (isMinimalist) {
                HapticUtils.longPress(hostView)
                ctx.startActivity(Intent(ctx, SettingsActivity::class.java))
            }
        }
    }
}
