package com.example.budgetapp.miuix.assets

import android.content.Context
import android.content.Intent
import android.widget.ImageView
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.livedata.observeAsState
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.graphics.ColorUtils
import com.example.budgetapp.database.AssetAccount
import com.example.budgetapp.miuix.FinanceColors
import com.example.budgetapp.miuix.LocalMiuixBackdrop
import com.example.budgetapp.miuix.LocalMiuixInRootScaffold
import com.example.budgetapp.miuix.MiuixAssetEditorActivity
import com.example.budgetapp.miuix.MiuixAssetTransferActivity
import com.example.budgetapp.miuix.MiuixDebtLentActivity
import com.example.budgetapp.miuix.MiuixSlidingTabRow
import com.example.budgetapp.miuix.MiuixTopBarActionEdgePadding
import com.example.budgetapp.miuix.MiuixTopBarActionSpacing
import com.example.budgetapp.miuix.MiuixTopBarCircleButton
import com.example.budgetapp.miuix.rememberOs4EdgeStroke
import com.example.budgetapp.ui.InstallmentDetailActivity
import com.example.budgetapp.util.AssetCategoryManager
import com.example.budgetapp.util.AssetIconHelper
import com.example.budgetapp.util.AssistantConfig
import com.example.budgetapp.util.ExchangeRateManager
import com.example.budgetapp.util.HapticUtils
import com.example.budgetapp.viewmodel.FinanceViewModel
import kotlinx.coroutines.suspendCancellableCoroutine
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.CardDefaults
import top.yukonga.miuix.kmp.basic.MiuixScrollBehavior
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.rememberTopAppBarState
import top.yukonga.miuix.kmp.blur.layerBackdrop
import top.yukonga.miuix.kmp.blur.rememberLayerBackdrop
import top.yukonga.miuix.kmp.glass.GlassTopAppBar
import top.yukonga.miuix.kmp.glass.GlassTopAppBarDefaults
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Add
import top.yukonga.miuix.kmp.icon.symbol.Sort1
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.utils.overScrollVertical
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import java.util.TreeMap
import kotlin.coroutines.resume

@Stable
class AssetsTabState {
    var currentType by mutableIntStateOf(0)
    var selectedCategoryFilter by mutableStateOf("全部")
}

private data class AssetsSummaryDisplay(
    val totalAssetsText: String,
    val totalAssetsCompact: Boolean,
    val totalLiabilityText: String,
    val totalLentText: String
)

private val SYMBOL_TO_CURRENCY_CODE = mapOf(
    "¥" to "CNY",
    "$" to "USD",
    "€" to "EUR",
    "£" to "GBP",
    "HK$" to "HKD",
    "NT$" to "TWD",
    "JP¥" to "JPY",
    "₩" to "KRW",
    "C$" to "CAD",
    "A$" to "AUD",
    "S$" to "SGD",
    "NZ$" to "NZD",
    "₹" to "INR",
    "₽" to "RUB",
    "฿" to "THB",
    "₫" to "VND",
    "₱" to "PHP",
    "R$" to "BRL",
    "Rp" to "IDR",
    "RM" to "MYR",
    "CHF" to "CHF",
    "₺" to "TRY",
    "₪" to "ILS",
    "kr" to "SEK",
    "zł" to "PLN",
    "Kč" to "CZK",
    "Ft" to "HUF",
    "lei" to "RON",
    "лв" to "BGN",
    "RSD" to "RSD",
    "BYN" to "BYN",
    "₴" to "UAH",
    "L" to "MDL",
    "Lek" to "ALL",
    "KM" to "BAM",
    "den" to "MKD",
    "₾" to "GEL",
    "֏" to "AMD",
    "₼" to "AZN",
    "KD" to "KWD",
    "SR" to "SAR",
    "DH" to "AED",
    "R" to "ZAR",
    "₦" to "NGN",
    "E£" to "EGP"
)

private fun resolveCurrencyCode(symbol: String?): String {
    if (symbol.isNullOrEmpty()) return "CNY"
    return SYMBOL_TO_CURRENCY_CODE[symbol] ?: "CNY"
}

private fun formatMultiCurrencyMap(map: Map<String, Double>): String {
    if (map.isEmpty()) return "0.00"
    val sb = StringBuilder()
    for ((sym, value) in map) {
        if (sb.isNotEmpty()) sb.append("  ")
        sb.append(sym).append(String.format(Locale.CHINA, "%.2f", value))
    }
    return sb.toString()
}

private suspend fun convertCurrencyMap(
    rateManager: ExchangeRateManager,
    amounts: Map<String, Double>,
    targetCode: String
): Result<Double> = suspendCancellableCoroutine { cont ->
    rateManager.convertAmounts(
        amounts,
        targetCode,
        object : ExchangeRateManager.ConvertCallback {
            override fun onSuccess(convertedAmount: Double) {
                if (cont.isActive) cont.resume(Result.success(convertedAmount))
            }

            override fun onError(error: String) {
                if (cont.isActive) cont.resume(Result.failure(IllegalStateException(error)))
            }
        }
    )
}

@Composable
fun MiuixAssetsPage(
    viewModel: FinanceViewModel,
    state: AssetsTabState,
    bottomClearance: Dp,
    refreshTick: Int
) {
    val context = LocalContext.current
    val hostView = LocalView.current
    val prefs = remember(context) { context.getSharedPreferences("app_prefs", Context.MODE_PRIVATE) }
    val assetPrefs = remember(context) { context.getSharedPreferences("asset_display_prefs", Context.MODE_PRIVATE) }
    val config = remember(context) { AssistantConfig(context) }

    val allAccounts by viewModel.allAssets.observeAsState(emptyList())
    val safeAccounts = allAccounts.orEmpty()

    var defaultAssetId by remember(refreshTick) { mutableIntStateOf(config.defaultAssetId) }
    val isCurrencyEnabled = remember(refreshTick) { prefs.getBoolean("enable_currency", false) }
    val singleCurrencyMode = remember(refreshTick) { prefs.getBoolean("single_currency_mode", false) }
    val defaultCode = remember(refreshTick) { prefs.getString("default_currency_code", "CNY") ?: "CNY" }
    val defaultSymbol = remember(refreshTick) { prefs.getString("default_currency_symbol", "¥") ?: "¥" }
    val showAllAssets = remember(refreshTick) { assetPrefs.getBoolean("show_all_assets_in_total", false) }
    val isCategoryFilterEnabled = remember(refreshTick) { AssetCategoryManager.isEnabled(context) }
    val assetCategories = remember(refreshTick, isCategoryFilterEnabled) {
        if (isCategoryFilterEnabled) AssetCategoryManager.getCategories(context) else emptyList()
    }

    LaunchedEffect(state.currentType, assetCategories) {
        if (state.currentType != 0) {
            state.selectedCategoryFilter = "全部"
        } else if (state.selectedCategoryFilter != "全部" && !assetCategories.contains(state.selectedCategoryFilter)) {
            state.selectedCategoryFilter = "全部"
        }
    }

    var summaryDisplay by remember {
        mutableStateOf(
            AssetsSummaryDisplay(
                totalAssetsText = "0.00",
                totalAssetsCompact = false,
                totalLiabilityText = "0.00",
                totalLentText = "0.00"
            )
        )
    }

    LaunchedEffect(safeAccounts, isCurrencyEnabled, singleCurrencyMode, defaultCode, defaultSymbol, refreshTick) {
        if (!isCurrencyEnabled) {
            var totalAsset = 0.0
            var totalLiability = 0.0
            var totalLent = 0.0
            for (acc in safeAccounts) {
                if (acc.type == 1 || acc.type == 4) totalLiability += acc.amount
                else if (acc.type == 2) totalLent += acc.amount

                if (acc.isIncludedInTotal) {
                    when (acc.type) {
                        0, 3, 2 -> totalAsset += acc.amount
                        1, 4 -> totalAsset -= acc.amount
                    }
                }
            }
            summaryDisplay = AssetsSummaryDisplay(
                totalAssetsText = String.format(Locale.CHINA, "%.2f", totalAsset),
                totalAssetsCompact = false,
                totalLiabilityText = String.format(Locale.CHINA, "%.2f", totalLiability),
                totalLentText = String.format(Locale.CHINA, "%.2f", totalLent)
            )
        } else if (singleCurrencyMode) {
            summaryDisplay = AssetsSummaryDisplay(
                totalAssetsText = "$defaultSymbol 计算中...",
                totalAssetsCompact = false,
                totalLiabilityText = "$defaultSymbol 计算中...",
                totalLentText = "$defaultSymbol 计算中..."
            )
            val assetAmounts = HashMap<String, Double>()
            val liabilityAmounts = HashMap<String, Double>()
            val lentAmounts = HashMap<String, Double>()
            for (acc in safeAccounts) {
                val code = resolveCurrencyCode(acc.currencySymbol)
                if (acc.type == 1 || acc.type == 4) {
                    liabilityAmounts[code] = (liabilityAmounts[code] ?: 0.0) + acc.amount
                } else if (acc.type == 2) {
                    lentAmounts[code] = (lentAmounts[code] ?: 0.0) + acc.amount
                }
                if (acc.isIncludedInTotal) {
                    val cur = assetAmounts[code] ?: 0.0
                    when (acc.type) {
                        0, 3, 2 -> assetAmounts[code] = cur + acc.amount
                        1, 4 -> assetAmounts[code] = cur - acc.amount
                    }
                }
            }
            val rateManager = ExchangeRateManager(context)
            val assetRes = convertCurrencyMap(rateManager, assetAmounts, defaultCode)
            val liabRes = convertCurrencyMap(rateManager, liabilityAmounts, defaultCode)
            val lentRes = convertCurrencyMap(rateManager, lentAmounts, defaultCode)
            if (assetRes.isFailure) {
                Toast.makeText(context, "汇率获取失败: ${assetRes.exceptionOrNull()?.message.orEmpty()}", Toast.LENGTH_SHORT).show()
            }
            summaryDisplay = AssetsSummaryDisplay(
                totalAssetsText = assetRes.fold(
                    onSuccess = { "$defaultSymbol${String.format(Locale.CHINA, "%.2f", it)}" },
                    onFailure = { "$defaultSymbol 网络错误" }
                ),
                totalAssetsCompact = false,
                totalLiabilityText = liabRes.fold(
                    onSuccess = { "$defaultSymbol${String.format(Locale.CHINA, "%.2f", it)}" },
                    onFailure = { "$defaultSymbol -" }
                ),
                totalLentText = lentRes.fold(
                    onSuccess = { "$defaultSymbol${String.format(Locale.CHINA, "%.2f", it)}" },
                    onFailure = { "$defaultSymbol -" }
                )
            )
        } else {
            val assetMap = TreeMap<String, Double>()
            val liabilityMap = TreeMap<String, Double>()
            val lentMap = TreeMap<String, Double>()
            for (acc in safeAccounts) {
                val sym = if (!acc.currencySymbol.isNullOrEmpty()) acc.currencySymbol else "¥"
                if (acc.type == 1 || acc.type == 4) {
                    liabilityMap[sym] = (liabilityMap[sym] ?: 0.0) + acc.amount
                } else if (acc.type == 2) {
                    lentMap[sym] = (lentMap[sym] ?: 0.0) + acc.amount
                }
                if (acc.isIncludedInTotal) {
                    val cur = assetMap[sym] ?: 0.0
                    when (acc.type) {
                        0, 3, 2 -> assetMap[sym] = cur + acc.amount
                        1, 4 -> assetMap[sym] = cur - acc.amount
                    }
                }
            }
            summaryDisplay = AssetsSummaryDisplay(
                totalAssetsText = formatMultiCurrencyMap(assetMap),
                totalAssetsCompact = assetMap.size > 1,
                totalLiabilityText = formatMultiCurrencyMap(liabilityMap),
                totalLentText = formatMultiCurrencyMap(lentMap)
            )
        }
    }

    val filteredAccounts = remember(safeAccounts, state.currentType, state.selectedCategoryFilter, showAllAssets) {
        val list = ArrayList<AssetAccount>()
        if (state.currentType == 0 && showAllAssets) {
            for (acc in safeAccounts) {
                if (state.selectedCategoryFilter == "全部" || state.selectedCategoryFilter == acc.assetCategory) {
                    list.add(acc)
                }
            }
        } else {
            for (acc in safeAccounts) {
                when {
                    state.currentType == 0 && (acc.type == 0 || acc.type == 3) -> {
                        if (state.selectedCategoryFilter == "全部" || state.selectedCategoryFilter == acc.assetCategory) {
                            list.add(acc)
                        }
                    }
                    state.currentType == 1 && (acc.type == 1 || acc.type == 4) -> list.add(acc)
                    acc.type == state.currentType -> list.add(acc)
                }
            }
        }
        if (state.currentType == 0) {
            list.sortBy { it.type }
        }
        list
    }

    val scrollBehavior = MiuixScrollBehavior(rememberTopAppBarState())
    val bgColor = MiuixTheme.colorScheme.background
    val tabBackdrop = rememberLayerBackdrop(backgroundColor = bgColor)

    CompositionLocalProvider(
        LocalMiuixBackdrop provides tabBackdrop,
        LocalMiuixInRootScaffold provides true
    ) {
        Scaffold(
            containerColor = bgColor,
            topBar = {
                GlassTopAppBar(
                    title = "资产",
                    backdrop = tabBackdrop,
                    scrollBehavior = scrollBehavior,
                    progressiveBlur = true,
                    stroke = rememberOs4EdgeStroke(GlassTopAppBarDefaults.buttonStroke()),
                    actions = {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(MiuixTopBarActionSpacing),
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(end = MiuixTopBarActionEdgePadding)
                        ) {
                            MiuixTopBarCircleButton(
                                symbol = MiuixIcons.Symbol.Sort1,
                                contentDescription = "资产转移",
                                onClick = {
                                    HapticUtils.tap(hostView, HapticUtils.Scope.BUTTON_ACTION)
                                    if (safeAccounts.size < 2) {
                                        Toast.makeText(context, "至少需要两个资产账户才能进行转移", Toast.LENGTH_SHORT).show()
                                    } else {
                                        MiuixAssetTransferActivity.start(context)
                                    }
                                }
                            )
                            MiuixTopBarCircleButton(
                                symbol = MiuixIcons.Symbol.Add,
                                contentDescription = "新增资产",
                                onClick = {
                                    HapticUtils.tap(hostView, HapticUtils.Scope.BUTTON_ACTION)
                                    MiuixAssetEditorActivity.startForNew(context, state.currentType)
                                }
                            )
                        }
                    }
                )
            }
        ) { innerPadding ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .layerBackdrop(tabBackdrop)
                    .background(bgColor)
                    .overScrollVertical()
                    .nestedScroll(scrollBehavior.nestedScrollConnection)
            ) {
                CompositionLocalProvider(LocalMiuixBackdrop provides null) {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(
                            start = 16.dp,
                            end = 16.dp,
                            top = innerPadding.calculateTopPadding() + 8.dp,
                            bottom = bottomClearance
                        ),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        item {
                            AssetsSummaryHeroCard(
                                summary = summaryDisplay,
                                onSelectAssets = { state.currentType = 0 },
                                onSelectLiability = { state.currentType = 1 },
                                onOpenLiabilityDetail = {
                                    HapticUtils.longPress(hostView)
                                    MiuixDebtLentActivity.start(context, MiuixDebtLentActivity.MODE_LIABILITY)
                                },
                                onSelectLent = { state.currentType = 2 },
                                onOpenLentDetail = {
                                    HapticUtils.longPress(hostView)
                                    MiuixDebtLentActivity.start(context, MiuixDebtLentActivity.MODE_LENT)
                                }
                            )
                        }

                        item {
                            MiuixSlidingTabRow(
                                tabs = listOf("我的资产", "我的负债", "我的借出"),
                                selectedTabIndex = state.currentType,
                                onTabSelected = { state.currentType = it }
                            )
                        }

                        if (state.currentType == 0 && isCategoryFilterEnabled) {
                            item {
                                val filterOptions = remember(assetCategories) { listOf("全部") + assetCategories }
                                LazyRow(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    contentPadding = PaddingValues(vertical = 2.dp)
                                ) {
                                    items(filterOptions, key = { it }) { label ->
                                        val selected = label == state.selectedCategoryFilter
                                        Box(
                                            modifier = Modifier
                                                .clip(RoundedCornerShape(50))
                                                .background(
                                                    if (selected) MiuixTheme.colorScheme.primary
                                                    else MiuixTheme.colorScheme.surfaceContainerHigh
                                                )
                                                .combinedClickable(
                                                    onClick = {
                                                        HapticUtils.tap(hostView, HapticUtils.Scope.BUTTON_ACTION)
                                                        state.selectedCategoryFilter = label
                                                    }
                                                )
                                                .padding(horizontal = 14.dp, vertical = 7.dp)
                                        ) {
                                            Text(
                                                text = label,
                                                fontSize = 13.sp,
                                                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                                                color = if (selected) MiuixTheme.colorScheme.onPrimary else MiuixTheme.colorScheme.onSurface
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        if (filteredAccounts.isEmpty()) {
                            item {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(vertical = 36.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = "暂无账户记录，点击右上角 + 添加",
                                        fontSize = 14.sp,
                                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                                    )
                                }
                            }
                        } else {
                            items(filteredAccounts, key = { it.id }) { account ->
                                AssetAccountCard(
                                    account = account,
                                    isDefault = account.id == defaultAssetId,
                                    isCurrencyEnabled = isCurrencyEnabled,
                                    onClick = {
                                        HapticUtils.tap(hostView, HapticUtils.Scope.BUTTON_ACTION)
                                        if (account.type == 4) {
                                            val intent = Intent(context, InstallmentDetailActivity::class.java)
                                            intent.putExtra("account_id", account.id)
                                            context.startActivity(intent)
                                        } else {
                                            MiuixAssetEditorActivity.startForEdit(context, account.id)
                                        }
                                    },
                                    onLongClick = {
                                        if (account.type == 0 || account.type == 1) {
                                            HapticUtils.longPress(hostView)
                                            if (config.defaultAssetId == account.id) {
                                                config.defaultAssetId = -1
                                                defaultAssetId = -1
                                                Toast.makeText(context, "已取消默认支付项", Toast.LENGTH_SHORT).show()
                                            } else {
                                                config.defaultAssetId = account.id
                                                defaultAssetId = account.id
                                                Toast.makeText(context, "已设为默认支付项", Toast.LENGTH_SHORT).show()
                                            }
                                        } else {
                                            Toast.makeText(context, "仅支持将资产或负债设为默认支付项", Toast.LENGTH_SHORT).show()
                                        }
                                    }
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AssetsSummaryHeroCard(
    summary: AssetsSummaryDisplay,
    onSelectAssets: () -> Unit,
    onSelectLiability: () -> Unit,
    onOpenLiabilityDetail: () -> Unit,
    onSelectLent: () -> Unit,
    onOpenLentDetail: () -> Unit
) {
    val hostView = LocalView.current
    Card(
        modifier = Modifier.fillMaxWidth(),
        cornerRadius = 18.dp,
        insideMargin = PaddingValues(0.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .combinedClickable(onClick = {
                        HapticUtils.tap(hostView, HapticUtils.Scope.BUTTON_ACTION)
                        onSelectAssets()
                    })
                    .padding(vertical = 2.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    text = "总资产",
                    fontSize = 13.sp,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                )
                Text(
                    text = summary.totalAssetsText,
                    fontSize = if (summary.totalAssetsCompact) 20.sp else 32.sp,
                    fontWeight = FontWeight.Bold,
                    color = MiuixTheme.colorScheme.primary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(12.dp))
                        .combinedClickable(
                            onClick = {
                                HapticUtils.tap(hostView, HapticUtils.Scope.BUTTON_ACTION)
                                onSelectLiability()
                            },
                            onLongClick = onOpenLiabilityDetail
                        )
                        .padding(vertical = 4.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Text(
                        text = "负债",
                        fontSize = 12.sp,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                    )
                    Text(
                        text = summary.totalLiabilityText,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = FinanceColors.expenseGreen,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(12.dp))
                        .combinedClickable(
                            onClick = {
                                HapticUtils.tap(hostView, HapticUtils.Scope.BUTTON_ACTION)
                                onSelectLent()
                            },
                            onLongClick = onOpenLentDetail
                        )
                        .padding(vertical = 4.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Text(
                        text = "借出",
                        fontSize = 12.sp,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                    )
                    Text(
                        text = summary.totalLentText,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = FinanceColors.incomeRed,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

@Composable
private fun AssetAccountCard(
    account: AssetAccount,
    isDefault: Boolean,
    isCurrencyEnabled: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit
) {
    val symbol = if (!account.currencySymbol.isNullOrEmpty()) account.currencySymbol else "¥"
    val customBg: Color? = when (account.colorType) {
        1 -> FinanceColors.incomeRed
        2 -> FinanceColors.expenseGreen
        3 -> runCatching { Color(android.graphics.Color.parseColor(account.customColorHex)) }.getOrNull()
        else -> null
    }

    val containerColor = when {
        isDefault -> MiuixTheme.colorScheme.primary
        customBg != null -> customBg
        else -> MiuixTheme.colorScheme.surfaceContainer
    }
    val hasColoredBg = isDefault || customBg != null
    val contentColor = when {
        isDefault -> MiuixTheme.colorScheme.onPrimary
        customBg != null -> if (ColorUtils.calculateLuminance(customBg.toArgb()) > 0.40) Color(0xFF111111) else Color.White
        else -> MiuixTheme.colorScheme.onSurface
    }
    val subColor = if (hasColoredBg) contentColor.copy(alpha = 0.8f) else MiuixTheme.colorScheme.onSurfaceVariantSummary
    val hasSvg = remember(account.svgIcon) { AssetIconHelper.hasSvgIcon(account.svgIcon) }

    Card(
        modifier = Modifier.fillMaxWidth(),
        cornerRadius = 16.dp,
        insideMargin = PaddingValues(0.dp)
    ) {
        Box(modifier = Modifier.fillMaxWidth().background(containerColor)) {
        if (account.type == 3) {
            val typeStr = if (account.isFixedTerm) "定期" else "活期"
            val interestStr = if (account.isCompoundInterest) "复利" else "单利"
            val (depositStr, settlementStr) = remember(account.depositDate, account.durationMonths) {
                if (account.depositDate > 0L) {
                    val fmt = DateTimeFormatter.ofPattern("yyyy-MM-dd", Locale.CHINA)
                    val dDate = Instant.ofEpochMilli(account.depositDate).atZone(ZoneId.systemDefault()).toLocalDate()
                    val sDate = dDate.plusMonths(account.durationMonths.toLong())
                    dDate.format(fmt) to sDate.format(fmt)
                } else {
                    "--" to "--"
                }
            }
            val info = String.format(
                Locale.CHINA,
                "%s (%s | %s)\n本金: %s%.2f\n存入: %s | 结算: %s\n周期: %d个月 | 年化: %.2f%%\n预计结算: %s%.2f",
                account.name,
                typeStr,
                interestStr,
                symbol,
                account.amount,
                depositStr,
                settlementStr,
                account.durationMonths,
                account.interestRate,
                symbol,
                account.expectedReturn
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .combinedClickable(onClick = onClick, onLongClick = onLongClick)
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (hasSvg) {
                    AndroidView(
                        modifier = Modifier.size(28.dp),
                        factory = { ctx -> ImageView(ctx) },
                        update = { iv -> AssetIconHelper.bindSvgIcon(iv, account.svgIcon) }
                    )
                    Spacer(Modifier.width(12.dp))
                }
                Text(
                    text = info,
                    fontSize = 13.5.sp,
                    lineHeight = 20.sp,
                    color = contentColor,
                    modifier = Modifier.weight(1f)
                )
            }
        } else {
            val displaySymbol = if (isCurrencyEnabled) symbol else ""
            val amountStr = if (account.type == 4) {
                displaySymbol + String.format(Locale.CHINA, "%.2f", account.remainingAmount)
            } else {
                displaySymbol + String.format(Locale.CHINA, "%.2f", account.amount)
            }
            val subtitle = when {
                account.type == 4 -> String.format(
                    Locale.CHINA,
                    "还剩 %d/%d 期 | %s%.2f/期",
                    account.remainingInstallments,
                    account.totalInstallments,
                    displaySymbol,
                    account.installmentAmount
                )
                !account.assetCategory.isNullOrEmpty() -> account.assetCategory
                else -> null
            }
            val amountColor = when {
                hasColoredBg -> contentColor
                account.type == 0 -> MiuixTheme.colorScheme.primary
                account.type == 1 || account.type == 4 -> FinanceColors.expenseGreen
                else -> FinanceColors.incomeRed
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .combinedClickable(onClick = onClick, onLongClick = onLongClick)
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (hasSvg) {
                    AndroidView(
                        modifier = Modifier.size(24.dp),
                        factory = { ctx -> ImageView(ctx) },
                        update = { iv -> AssetIconHelper.bindSvgIcon(iv, account.svgIcon) }
                    )
                    Spacer(Modifier.width(12.dp))
                }
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = account.name,
                            fontSize = 15.5.sp,
                            fontWeight = FontWeight.Medium,
                            color = contentColor,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (isDefault) {
                            Text(
                                text = "默认",
                                fontSize = 11.sp,
                                color = contentColor.copy(alpha = 0.85f)
                            )
                        }
                    }
                    if (!subtitle.isNullOrEmpty()) {
                        Text(
                            text = subtitle,
                            fontSize = 12.sp,
                            color = subColor,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                Spacer(Modifier.width(12.dp))
                Text(
                    text = amountStr,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = amountColor
                )
            }
        }
        }
    }
}
