package com.example.budgetapp.miuix

import android.content.Context
import android.content.SharedPreferences
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.livedata.observeAsState
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.unit.dp
import com.example.budgetapp.R
import com.example.budgetapp.miuix.assets.AssetsTabState
import com.example.budgetapp.miuix.assets.MiuixAssetsPage
import com.example.budgetapp.miuix.budget.MiuixBudgetPage
import com.example.budgetapp.miuix.details.DetailsTabState
import com.example.budgetapp.miuix.details.MiuixDetailsPage
import com.example.budgetapp.miuix.record.MiuixRecordTabScreen
import com.example.budgetapp.miuix.record.MiuixRecordTabState
import com.example.budgetapp.miuix.stats.MiuixStatsPage
import com.example.budgetapp.miuix.stats.StatsTabState
import com.example.budgetapp.util.AssistantConfig
import com.example.budgetapp.util.LedgerManager
import com.example.budgetapp.viewmodel.FinanceViewModel
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.blur.layerBackdrop
import top.yukonga.miuix.kmp.blur.rememberLayerBackdrop
import top.yukonga.miuix.kmp.theme.MiuixTheme

private val TabSlideEasing = CubicBezierEasing(0.20f, 0.90f, 0.22f, 1.0f)

class MiuixMainShellController private constructor(
    initialTabId: Int,
    initialShowBudget: Boolean,
    initialShowAssets: Boolean,
    initialShowDetails: Boolean
) {
    internal var currentTabId by mutableIntStateOf(initialTabId)
    internal var showBudget by mutableStateOf(initialShowBudget)
    internal var showAssets by mutableStateOf(initialShowAssets)
    internal var showDetails by mutableStateOf(initialShowDetails)
    internal var refreshTick by mutableIntStateOf(0)

    fun getCurrentTabId(): Int = currentTabId

    fun selectTab(destId: Int) {
        if (destId != currentTabId) {
            currentTabId = destId
        }
    }

    fun refreshFromPrefs(context: Context) {
        val prefs = context.getSharedPreferences("app_prefs", Context.MODE_PRIVATE)
        val config = AssistantConfig(context)
        val nextBudget = safeBoolean(prefs, "is_budget_enabled", false)
        val nextAssets = config.isAssetsEnabled
        val nextDetails = config.isDetailsEnabled
        showBudget = nextBudget
        showAssets = nextAssets
        showDetails = nextDetails
        if ((currentTabId == R.id.nav_budget && !nextBudget) ||
            (currentTabId == R.id.nav_assets && !nextAssets) ||
            (currentTabId == R.id.nav_details && !nextDetails)
        ) {
            currentTabId = R.id.nav_record
        }
        refreshTick++
    }

    companion object {
        private fun safeBoolean(prefs: SharedPreferences, key: String, def: Boolean): Boolean {
            return try {
                prefs.getBoolean(key, def)
            } catch (_: ClassCastException) {
                runCatching { prefs.getString(key, def.toString())?.toBoolean() ?: def }.getOrDefault(def)
            }
        }

        @JvmStatic
        fun attach(
            activity: AppCompatActivity,
            viewModel: FinanceViewModel,
            initialTabId: Int
        ): MiuixMainShellController {
            val prefs = activity.getSharedPreferences("app_prefs", Context.MODE_PRIVATE)
            val config = AssistantConfig(activity)
            val showBudget = safeBoolean(prefs, "is_budget_enabled", false)
            val showAssets = config.isAssetsEnabled
            val showDetails = config.isDetailsEnabled
            val resolvedInitial = when (initialTabId) {
                R.id.nav_budget -> if (showBudget) initialTabId else R.id.nav_record
                R.id.nav_assets -> if (showAssets) initialTabId else R.id.nav_record
                R.id.nav_details -> if (showDetails) initialTabId else R.id.nav_record
                else -> initialTabId
            }
            val controller = MiuixMainShellController(
                initialTabId = resolvedInitial,
                initialShowBudget = showBudget,
                initialShowAssets = showAssets,
                initialShowDetails = showDetails
            )
            val composeView = ComposeView(activity).apply {
                setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
                setContent {
                    MiuixMainShell(
                        viewModel = viewModel,
                        controller = controller
                    )
                }
            }
            activity.setContentView(composeView)
            return controller
        }
    }
}

private fun tabOrderIndex(destId: Int): Int = when (destId) {
    R.id.nav_record -> 0
    R.id.nav_budget -> 1
    R.id.nav_assets -> 2
    R.id.nav_details -> 3
    R.id.nav_stats -> 4
    else -> 0
}

@Composable
private fun MiuixMainShell(
    viewModel: FinanceViewModel,
    controller: MiuixMainShellController
) {
    val context = LocalContext.current
    val density = LocalDensity.current

    val allLedgers by viewModel.allLedgers.observeAsState(emptyList())
    val multiLedgerEnabled by viewModel.multiLedgerEnabled.observeAsState(false)
    val activeLedgerId by viewModel.activeLedgerId.observeAsState(LedgerManager.DEFAULT_LEDGER_ID)

    val recordLabel = remember(multiLedgerEnabled, activeLedgerId, allLedgers) {
        LedgerManager.resolveRecordTabLabel(
            multiLedgerEnabled == true,
            activeLedgerId ?: LedgerManager.DEFAULT_LEDGER_ID,
            allLedgers.orEmpty()
        )
    }

    val visibleTabs = remember(controller.showBudget, controller.showAssets, controller.showDetails, recordLabel) {
        MiuixFloatingNavController.buildTabs(
            showBudget = controller.showBudget,
            showAssets = controller.showAssets,
            showDetails = controller.showDetails,
            recordLabel = recordLabel
        )
    }

    val recordState = remember { MiuixRecordTabState(context) }
    val assetsState = remember { AssetsTabState() }
    val detailsState = remember {
        val initialMode = context.getSharedPreferences("details_prefs", Context.MODE_PRIVATE)
            .getInt("time_mode", 1)
        DetailsTabState(initialMode)
    }
    val statsState = remember { StatsTabState(initialMode = 2) }
    val stateHolder = rememberSaveableStateHolder()

    var navHeightPx by remember { mutableIntStateOf(0) }
    val navInset = WindowInsets.navigationBars.getBottom(density)
    val bottomClearance = with(density) {
        if (navHeightPx > 0) navHeightPx.toDp() + 8.dp else navInset.toDp() + 92.dp
    }

    BudgetMiuixTheme {
        val bgColor = MiuixTheme.colorScheme.background
        val rootBackdrop = rememberLayerBackdrop(backgroundColor = bgColor)

        CompositionLocalProvider(LocalMiuixInRootScaffold provides true) {
            Scaffold(containerColor = bgColor) { _ ->
                Box(modifier = Modifier.fillMaxSize()) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .layerBackdrop(rootBackdrop)
                        .background(bgColor)
                ) {
                    AnimatedContent(
                        targetState = controller.currentTabId,
                        transitionSpec = {
                            val forward = tabOrderIndex(targetState) >= tabOrderIndex(initialState)
                            slideInHorizontally(
                                animationSpec = tween(260, easing = TabSlideEasing),
                                initialOffsetX = { fullWidth -> if (forward) fullWidth else -fullWidth }
                            ) togetherWith slideOutHorizontally(
                                animationSpec = tween(260, easing = TabSlideEasing),
                                targetOffsetX = { fullWidth -> if (forward) -fullWidth else fullWidth }
                            )
                        },
                        label = "main_tab_transition"
                    ) { tabId ->
                        stateHolder.SaveableStateProvider(key = tabId) {
                            when (tabId) {
                                R.id.nav_budget -> MiuixBudgetPage(
                                    viewModel = viewModel,
                                    bottomClearance = bottomClearance,
                                    refreshTick = controller.refreshTick
                                )
                                R.id.nav_assets -> MiuixAssetsPage(
                                    viewModel = viewModel,
                                    state = assetsState,
                                    bottomClearance = bottomClearance,
                                    refreshTick = controller.refreshTick
                                )
                                R.id.nav_details -> MiuixDetailsPage(
                                    viewModel = viewModel,
                                    state = detailsState,
                                    bottomClearance = bottomClearance,
                                    refreshTick = controller.refreshTick
                                )
                                R.id.nav_stats -> MiuixStatsPage(
                                    viewModel = viewModel,
                                    state = statsState,
                                    bottomClearance = bottomClearance,
                                    refreshTick = controller.refreshTick
                                )
                                else -> MiuixRecordTabScreen(
                                    viewModel = viewModel,
                                    state = recordState,
                                    bottomClearance = bottomClearance,
                                    refreshTick = controller.refreshTick
                                )
                            }
                        }
                    }
                }

                MiuixOs4FloatingNavBar(
                    tabs = visibleTabs,
                    selectedDestinationId = controller.currentTabId,
                    backdrop = rootBackdrop,
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .onSizeChanged { navHeightPx = it.height },
                    onSelect = { destId -> controller.selectTab(destId) }
                )
            }
            }
        }
    }
}
