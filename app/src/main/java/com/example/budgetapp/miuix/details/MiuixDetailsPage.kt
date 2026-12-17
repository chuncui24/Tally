package com.example.budgetapp.miuix.details

import android.content.Context
import android.content.Intent
import android.widget.ImageView
import android.widget.Toast
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.livedata.observeAsState
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.example.budgetapp.ai.AiConfig
import com.example.budgetapp.database.AppDatabase
import com.example.budgetapp.database.AssetAccount
import com.example.budgetapp.database.Transaction
import com.example.budgetapp.miuix.FinanceColors
import com.example.budgetapp.miuix.LocalMiuixBackdrop
import com.example.budgetapp.miuix.LocalMiuixInRootScaffold
import com.example.budgetapp.miuix.MiuixDateDetailActivity
import com.example.budgetapp.miuix.MiuixDatePickerHelper
import com.example.budgetapp.miuix.MiuixModuleDialogsHelper
import com.example.budgetapp.miuix.MiuixRecordEditorActivity
import com.example.budgetapp.miuix.MiuixSlidingTabRow
import com.example.budgetapp.miuix.MiuixSymbolIcon
import com.example.budgetapp.miuix.MiuixTopBarActionEdgePadding
import com.example.budgetapp.miuix.MiuixTopBarActionSpacing
import com.example.budgetapp.miuix.MiuixTopBarCircleButton
import com.example.budgetapp.miuix.SmallTitle
import com.example.budgetapp.miuix.TextButton
import com.example.budgetapp.miuix.WindowDialog
import com.example.budgetapp.miuix.rememberOs4EdgeStroke
import com.example.budgetapp.ui.AiChatActivity
import com.example.budgetapp.ui.ImageViewerActivity
import com.example.budgetapp.util.AssetIconHelper
import com.example.budgetapp.util.HapticUtils
import com.example.budgetapp.util.LedgerManager
import com.example.budgetapp.util.ThemeConfig
import com.example.budgetapp.viewmodel.FinanceViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.HorizontalDivider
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
import top.yukonga.miuix.kmp.icon.symbol.ChevronBackward
import top.yukonga.miuix.kmp.icon.symbol.ChevronForward
import top.yukonga.miuix.kmp.icon.symbol.Filter
import top.yukonga.miuix.kmp.icon.symbol.Image as MiuixImageIcon
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.utils.overScrollVertical
import java.text.SimpleDateFormat
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.temporal.TemporalAdjusters
import java.time.temporal.WeekFields
import java.util.Date
import java.util.Locale

private const val DETAILS_CENTER_POSITION = 5000
private const val DETAILS_TOTAL_PAGES = 10000

data class DetailsFilterState(
    val type: Int? = null,
    val minAmount: Float? = null,
    val maxAmount: Float? = null,
    val category: String? = null,
    val assetName: String? = null,
    val startTime: Long? = null,
    val endTime: Long? = null,
    val reimburseFilter: Int? = null,
    val tagFilter: String? = null
) {
    val isGlobalFilter: Boolean
        get() = startTime != null || endTime != null ||
            type != null || minAmount != null || maxAmount != null ||
            !category.isNullOrBlank() || !assetName.isNullOrBlank()
}

@Stable
class DetailsTabState(initialMode: Int = 1) {
    var currentMode by mutableIntStateOf(initialMode)
    var anchorDate by mutableStateOf(LocalDate.now())
    var pagerGeneration by mutableIntStateOf(0)
    var filter by mutableStateOf(DetailsFilterState())
}

private fun detailsDateForPage(mode: Int, anchorDate: LocalDate, page: Int, isGlobal: Boolean): LocalDate {
    if (isGlobal) return anchorDate
    val offset = (page - DETAILS_CENTER_POSITION).toLong()
    return when (mode) {
        0 -> anchorDate.plusYears(offset)
        2 -> anchorDate.plusWeeks(offset)
        else -> anchorDate.plusMonths(offset)
    }
}

private fun detailsTimeRangeForPage(
    mode: Int,
    anchorDate: LocalDate,
    page: Int,
    filter: DetailsFilterState
): LongArray {
    if (filter.startTime != null && filter.endTime != null) {
        return longArrayOf(filter.startTime, filter.endTime + 86400000L - 1L)
    }
    if (filter.startTime != null) {
        return longArrayOf(filter.startTime, System.currentTimeMillis())
    }
    if (filter.endTime != null) {
        return longArrayOf(946656000000L, filter.endTime + 86400000L - 1L)
    }
    if (filter.isGlobalFilter) {
        return longArrayOf(946656000000L, System.currentTimeMillis())
    }
    val d = detailsDateForPage(mode, anchorDate, page, false)
    val zone = ZoneId.systemDefault()
    return when (mode) {
        0 -> longArrayOf(
            d.with(TemporalAdjusters.firstDayOfYear()).atStartOfDay(zone).toInstant().toEpochMilli(),
            d.with(TemporalAdjusters.lastDayOfYear()).atTime(23, 59, 59, 999_000_000).atZone(zone).toInstant().toEpochMilli()
        )
        2 -> longArrayOf(
            d.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY)).atStartOfDay(zone).toInstant().toEpochMilli(),
            d.with(TemporalAdjusters.nextOrSame(DayOfWeek.SUNDAY)).atTime(23, 59, 59, 999_000_000).atZone(zone).toInstant().toEpochMilli()
        )
        else -> longArrayOf(
            d.with(TemporalAdjusters.firstDayOfMonth()).atStartOfDay(zone).toInstant().toEpochMilli(),
            d.with(TemporalAdjusters.lastDayOfMonth()).atTime(23, 59, 59, 999_000_000).atZone(zone).toInstant().toEpochMilli()
        )
    }
}

private fun detailsCompactPeriodTitle(mode: Int, date: LocalDate): String {
    return when (mode) {
        0 -> date.format(DateTimeFormatter.ofPattern("yyyy年", Locale.CHINA))
        1 -> date.format(DateTimeFormatter.ofPattern("yyyy年MM月", Locale.CHINA))
        else -> {
            val weekFields = WeekFields.of(Locale.CHINA)
            String.format(
                Locale.CHINA,
                "%s 第%d周",
                date.format(DateTimeFormatter.ofPattern("yyyy年M月", Locale.CHINA)),
                date.get(weekFields.weekOfMonth())
            )
        }
    }
}

@Composable
fun MiuixDetailsPage(
    viewModel: FinanceViewModel,
    state: DetailsTabState,
    bottomClearance: Dp,
    refreshTick: Int
) {
    val context = LocalContext.current
    val hostView = LocalView.current
    val detailsPrefs = remember(context) { context.getSharedPreferences("details_prefs", Context.MODE_PRIVATE) }
    val appPrefs = remember(context) { context.getSharedPreferences("app_prefs", Context.MODE_PRIVATE) }
    val scope = rememberCoroutineScope()

    val allAssets by viewModel.allAssets.observeAsState(emptyList())
    val assetMap = remember(allAssets) { allAssets.orEmpty().associateBy { it.id } }
    val effectiveLedgerId by viewModel.effectiveLedgerId.observeAsState(LedgerManager.getEffectiveLedgerId(context))

    val showQuickButton = remember(refreshTick) { appPrefs.getBoolean("details_quick_button", true) }
    val showCurrency = remember(refreshTick) { appPrefs.getBoolean("enable_currency", false) }
    val unifiedRemarkMode = remember(refreshTick) { ThemeConfig.isUnifiedRemarkMode(context) }
    val singleLineRemark = remember(refreshTick) { ThemeConfig.isSingleLineRemarkEnabled(context) }

    var deletingTransfer by remember { mutableStateOf<Transaction?>(null) }

    val scrollBehavior = MiuixScrollBehavior(rememberTopAppBarState())
    val bgColor = MiuixTheme.colorScheme.background
    val tabBackdrop = rememberLayerBackdrop(backgroundColor = bgColor)

    val isGlobal = state.filter.isGlobalFilter
    val pageCount = if (isGlobal) 1 else DETAILS_TOTAL_PAGES
    val centerPage = if (isGlobal) 0 else DETAILS_CENTER_POSITION

    val pagerState = key(state.pagerGeneration, isGlobal) {
        rememberPagerState(initialPage = centerPage, pageCount = { pageCount })
    }
    val visibleDate = remember(state.currentMode, state.anchorDate, pagerState.currentPage, isGlobal) {
        detailsDateForPage(state.currentMode, state.anchorDate, pagerState.currentPage, isGlobal)
    }
    val collapsed = scrollBehavior.state.collapsedFraction > 0.5f
    val topBarTitle = if (collapsed) detailsCompactPeriodTitle(state.currentMode, visibleDate) else "明细"

    val openQuickRecord = {
        HapticUtils.tap(hostView, HapticUtils.Scope.BUTTON_ACTION)
        val quickMode = appPrefs.getInt("quick_record_mode", 0)
        when (quickMode) {
            1 -> MiuixRecordEditorActivity.startForNew(context, LocalDate.now())
            2 -> {
                val aiCfg = AiConfig.load(context)
                if (aiCfg.isEnabledAndReady) {
                    context.startActivity(Intent(context, AiChatActivity::class.java))
                } else {
                    Toast.makeText(context, "请先在设置中启用 AI 记账，并至少填写 Base URL、API Key、文本模型。", Toast.LENGTH_LONG).show()
                }
            }
            else -> MiuixDateDetailActivity.start(context, LocalDate.now())
        }
    }

    val openQuickAi = {
        val aiCfg = AiConfig.load(context)
        if (aiCfg.isEnabledAndReady) {
            HapticUtils.longPress(hostView)
            context.startActivity(Intent(context, AiChatActivity::class.java))
        } else {
            Toast.makeText(context, "请先在设置中启用 AI 记账，并至少填写 Base URL、API Key、文本模型。", Toast.LENGTH_LONG).show()
        }
    }

    CompositionLocalProvider(
        LocalMiuixBackdrop provides tabBackdrop,
        LocalMiuixInRootScaffold provides true
    ) {
        Scaffold(
            containerColor = bgColor,
            topBar = {
                GlassTopAppBar(
                    title = topBarTitle,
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
                                symbol = MiuixIcons.Symbol.Filter,
                                contentDescription = "筛选",
                                onClick = {
                                    HapticUtils.tap(hostView, HapticUtils.Scope.BUTTON_ACTION)
                                    val f = state.filter
                                    MiuixModuleDialogsHelper.showDetailsFilterSheet(
                                        context,
                                        f.type,
                                        f.minAmount,
                                        f.maxAmount,
                                        f.category,
                                        f.assetName,
                                        f.startTime,
                                        f.endTime,
                                        f.reimburseFilter,
                                        f.tagFilter,
                                        object : MiuixModuleDialogsHelper.DetailsFilterCallback {
                                            override fun onApply(
                                                type: Int?,
                                                minAmount: Float?,
                                                maxAmount: Float?,
                                                category: String,
                                                assetName: String,
                                                startTime: Long?,
                                                endTime: Long?,
                                                reimburseFilter: Int?,
                                                tagFilter: String?
                                            ) {
                                                state.filter = DetailsFilterState(
                                                    type = type,
                                                    minAmount = minAmount,
                                                    maxAmount = maxAmount,
                                                    category = category.trim().ifEmpty { null },
                                                    assetName = assetName.trim().ifEmpty { null },
                                                    startTime = startTime,
                                                    endTime = endTime,
                                                    reimburseFilter = reimburseFilter,
                                                    tagFilter = tagFilter
                                                )
                                                state.pagerGeneration++
                                            }

                                            override fun onReset() {
                                                state.filter = DetailsFilterState()
                                                state.pagerGeneration++
                                            }
                                        }
                                    )
                                }
                            )
                            if (showQuickButton) {
                                MiuixTopBarCircleButton(
                                    symbol = MiuixIcons.Symbol.Add,
                                    contentDescription = "快捷记账",
                                    onClick = openQuickRecord,
                                    onLongClickLabel = "AI 记账",
                                    onLongClick = openQuickAi
                                )
                            }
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
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(top = innerPadding.calculateTopPadding())
                    ) {
                        MiuixSlidingTabRow(
                            tabs = listOf("年", "月", "周"),
                            selectedTabIndex = state.currentMode,
                            onTabSelected = { newMode ->
                                state.currentMode = newMode
                                detailsPrefs.edit().putInt("time_mode", newMode).apply()
                                state.anchorDate = visibleDate
                                state.pagerGeneration++
                            },
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)
                        )

                        DetailsPeriodNavigator(
                            mode = state.currentMode,
                            date = visibleDate,
                            isGlobal = isGlobal,
                            onPrev = {
                                if (!isGlobal && pagerState.currentPage > 0) {
                                    scope.launch { pagerState.animateScrollToPage(pagerState.currentPage - 1) }
                                }
                            },
                            onNext = {
                                if (!isGlobal && pagerState.currentPage < pageCount - 1) {
                                    scope.launch { pagerState.animateScrollToPage(pagerState.currentPage + 1) }
                                }
                            },
                            onPickDate = {
                                HapticUtils.tap(hostView, HapticUtils.Scope.CALENDAR)
                                MiuixDatePickerHelper.showDatePicker(
                                    context,
                                    visibleDate.year,
                                    visibleDate.monthValue,
                                    visibleDate.dayOfMonth
                                ) { y, m, d ->
                                    state.anchorDate = LocalDate.of(y, m, d)
                                    state.pagerGeneration++
                                }
                            }
                        )

                        if (isGlobal) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 2.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "已启用筛选条件（全范围结果）",
                                    fontSize = 12.sp,
                                    color = MiuixTheme.colorScheme.primary
                                )
                                Text(
                                    text = "清除",
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = MiuixTheme.colorScheme.primary,
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(8.dp))
                                        .clickable {
                                            state.filter = DetailsFilterState()
                                            state.pagerGeneration++
                                        }
                                        .padding(horizontal = 8.dp, vertical = 4.dp)
                                )
                            }
                        }

                        HorizontalPager(
                            state = pagerState,
                            modifier = Modifier.weight(1f)
                        ) { page ->
                            val isCurrentPage = page == pagerState.currentPage
                            val range = remember(state.currentMode, state.anchorDate, page, state.filter) {
                                detailsTimeRangeForPage(state.currentMode, state.anchorDate, page, state.filter)
                            }
                            val keyword = state.filter.category?.trim()?.ifEmpty { null }
                            val assetName = state.filter.assetName?.trim()?.ifEmpty { null }

                            val pageTransactions: List<Transaction> = if (isCurrentPage) {
                                val live = remember(
                                    range[0],
                                    range[1],
                                    state.filter.type,
                                    state.filter.minAmount,
                                    state.filter.maxAmount,
                                    keyword,
                                    assetName,
                                    effectiveLedgerId
                                ) {
                                    viewModel.getFilteredTransactions(
                                        range[0],
                                        range[1],
                                        state.filter.type,
                                        state.filter.minAmount,
                                        state.filter.maxAmount,
                                        keyword,
                                        assetName
                                    )
                                }
                                key(live) { live.observeAsState(emptyList()).value.orEmpty() }
                            } else {
                                val loaded by produceState<List<Transaction>>(
                                    initialValue = emptyList(),
                                    range[0],
                                    range[1],
                                    state.filter,
                                    effectiveLedgerId
                                ) {
                                    value = withContext(Dispatchers.IO) {
                                        val lid = effectiveLedgerId ?: LedgerManager.TOTAL_LEDGER_ID
                                        AppDatabase.getDatabase(context)
                                            .transactionDao()
                                            .getFilteredTransactionsByLedgerSync(
                                                range[0],
                                                range[1],
                                                state.filter.type,
                                                state.filter.minAmount,
                                                state.filter.maxAmount,
                                                keyword,
                                                assetName,
                                                lid
                                            ).orEmpty()
                                    }
                                }
                                loaded
                            }

                            DetailsPeriodContent(
                                transactions = pageTransactions,
                                assetMap = assetMap,
                                showCurrency = showCurrency,
                                unifiedRemarkMode = unifiedRemarkMode,
                                singleLineRemark = singleLineRemark,
                                bottomClearance = bottomClearance,
                                onTransactionClick = { tx ->
                                    val isTransfer = tx.type == 2 || tx.category == "资产互转"
                                    if (isTransfer) {
                                        deletingTransfer = tx
                                    } else {
                                        MiuixRecordEditorActivity.startForEdit(context, tx.id)
                                    }
                                },
                                onPhotoClick = { photoUri ->
                                    val intent = Intent(context, ImageViewerActivity::class.java)
                                    intent.putExtra("image_uri", photoUri)
                                    context.startActivity(intent)
                                }
                            )
                        }
                    }
                }
            }

            deletingTransfer?.let { tx ->
                WindowDialog(
                    show = true,
                    title = "删除记录",
                    summary = "确定要删除这条资产转移记录吗？",
                    onDismissRequest = { deletingTransfer = null }
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        TextButton(
                            text = "取消",
                            onClick = { deletingTransfer = null },
                            modifier = Modifier.weight(1f)
                        )
                        TextButton(
                            text = "删除",
                            colors = ButtonDefaults.textButtonColors(
                                color = MiuixTheme.colorScheme.errorContainer,
                                textColor = MiuixTheme.colorScheme.onErrorContainer
                            ),
                            onClick = {
                                viewModel.deleteTransaction(tx)
                                Toast.makeText(context, "转移记录已删除", Toast.LENGTH_SHORT).show()
                                deletingTransfer = null
                            },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun DetailsPeriodNavigator(
    mode: Int,
    date: LocalDate,
    isGlobal: Boolean,
    onPrev: () -> Unit,
    onNext: () -> Unit,
    onPickDate: () -> Unit
) {
    val hostView = LocalView.current
    val mainText = detailsCompactPeriodTitle(mode, date)
    val subText = if (mode == 2) {
        val start = date.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
        val end = date.with(TemporalAdjusters.nextOrSame(DayOfWeek.SUNDAY))
        val fmt = DateTimeFormatter.ofPattern("M月d日", Locale.CHINA)
        "${start.format(fmt)} - ${end.format(fmt)}"
    } else {
        null
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Box(
            modifier = Modifier
                .size(36.dp)
                .clip(CircleShape)
                .clickable(enabled = !isGlobal) {
                    HapticUtils.tap(hostView, HapticUtils.Scope.CALENDAR)
                    onPrev()
                }
                .alpha(if (isGlobal) 0.3f else 1f),
            contentAlignment = Alignment.Center
        ) {
            MiuixSymbolIcon(
                symbol = MiuixIcons.Symbol.ChevronBackward,
                contentDescription = "上一周期",
                modifier = Modifier.size(18.dp)
            )
        }

        Column(
            modifier = Modifier
                .clip(RoundedCornerShape(12.dp))
                .clickable { onPickDate() }
                .padding(horizontal = 14.dp, vertical = 4.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = mainText,
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold,
                color = MiuixTheme.colorScheme.onSurface
            )
            if (subText != null) {
                Text(
                    text = subText,
                    fontSize = 12.sp,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                )
            }
        }

        Box(
            modifier = Modifier
                .size(36.dp)
                .clip(CircleShape)
                .clickable(enabled = !isGlobal) {
                    HapticUtils.tap(hostView, HapticUtils.Scope.CALENDAR)
                    onNext()
                }
                .alpha(if (isGlobal) 0.3f else 1f),
            contentAlignment = Alignment.Center
        ) {
            MiuixSymbolIcon(
                symbol = MiuixIcons.Symbol.ChevronForward,
                contentDescription = "下一周期",
                modifier = Modifier.size(18.dp)
            )
        }
    }
}

@Composable
private fun DetailsPeriodContent(
    transactions: List<Transaction>,
    assetMap: Map<Int, AssetAccount>,
    showCurrency: Boolean,
    unifiedRemarkMode: Boolean,
    singleLineRemark: Boolean,
    bottomClearance: Dp,
    onTransactionClick: (Transaction) -> Unit,
    onPhotoClick: (String) -> Unit
) {
    val summary = remember(transactions) {
        var count = 0
        var exp = 0.0
        var inc = 0.0
        for (t in transactions) {
            if (t.type == 2 || t.category == "资产互转") continue
            count++
            if (t.type == 0) exp += t.amount
            else if (t.type == 1) inc += t.amount
        }
        Triple(count, exp, inc)
    }
    val (count, totalExpense, totalIncome) = summary
    val balance = totalIncome - totalExpense

    val groupedByDay = remember(transactions) {
        val zone = ZoneId.systemDefault()
        transactions.groupBy { t ->
            Instant.ofEpochMilli(t.date).atZone(zone).toLocalDate()
        }.entries.sortedByDescending { it.key }
    }

    val dayHeaderFmt = remember { DateTimeFormatter.ofPattern("MM月dd日 EEEE", Locale.CHINA) }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(
            start = 16.dp,
            end = 16.dp,
            top = 4.dp,
            bottom = bottomClearance
        ),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        item {
            val summaryText = buildAnnotatedString {
                withStyle(SpanStyle(color = MiuixTheme.colorScheme.onSurfaceVariantSummary)) {
                    append(String.format(Locale.CHINA, "账单 %d 条  ", count))
                }
                withStyle(SpanStyle(color = FinanceColors.expenseGreen)) {
                    append(String.format(Locale.CHINA, "支出 %.2f  ", totalExpense))
                }
                withStyle(SpanStyle(color = FinanceColors.incomeRed)) {
                    append(String.format(Locale.CHINA, "收入 %.2f  ", totalIncome))
                }
                withStyle(
                    SpanStyle(color = if (balance >= 0) FinanceColors.incomeRed else FinanceColors.expenseGreen)
                ) {
                    append(String.format(Locale.CHINA, "结余 %.2f", balance))
                }
            }
            Text(
                text = summaryText,
                fontSize = 12.5.sp,
                modifier = Modifier.padding(horizontal = 4.dp, vertical = 4.dp)
            )
        }

        if (groupedByDay.isEmpty()) {
            item {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 48.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "该周期暂无账单",
                        fontSize = 14.sp,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                    )
                }
            }
        } else {
            groupedByDay.forEach { (day, dayList) ->
                item(key = "hdr_${day.toEpochDay()}") {
                    SmallTitle(
                        text = day.format(dayHeaderFmt),
                        insideMargin = PaddingValues(horizontal = 4.dp, vertical = 4.dp)
                    )
                }
                item(key = "card_${day.toEpochDay()}") {
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        cornerRadius = 16.dp,
                        insideMargin = PaddingValues(0.dp)
                    ) {
                        Column(modifier = Modifier.fillMaxWidth()) {
                            dayList.forEachIndexed { idx, tx ->
                                DetailsTransactionRow(
                                    transaction = tx,
                                    asset = if (tx.assetId == 0) null else assetMap[tx.assetId],
                                    showCurrency = showCurrency,
                                    unifiedRemarkMode = unifiedRemarkMode,
                                    singleLineRemark = singleLineRemark,
                                    onClick = { onTransactionClick(tx) },
                                    onPhotoClick = onPhotoClick
                                )
                                if (idx < dayList.lastIndex) {
                                    HorizontalDivider(
                                        modifier = Modifier.padding(horizontal = 16.dp),
                                        color = MiuixTheme.colorScheme.dividerLine.copy(alpha = 0.55f)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DetailsTransactionRow(
    transaction: Transaction,
    asset: AssetAccount?,
    showCurrency: Boolean,
    unifiedRemarkMode: Boolean,
    singleLineRemark: Boolean,
    onClick: () -> Unit,
    onPhotoClick: (String) -> Unit
) {
    val context = LocalContext.current
    val noteTimeFormat = remember { SimpleDateFormat("MM-dd HH:mm", Locale.CHINA) }
    val settled = transaction.isSettled

    val symbol = if (!transaction.currencySymbol.isNullOrEmpty()) transaction.currencySymbol else "¥"
    val amountStr = String.format(Locale.CHINA, "%.2f", transaction.amount)
    val baseAmount = if (showCurrency) "$symbol $amountStr" else amountStr
    val displayAmount = when (transaction.type) {
        2 -> baseAmount
        1 -> "+$baseAmount"
        else -> "-$baseAmount"
    }

    val amountColor = when {
        !settled -> MiuixTheme.colorScheme.disabledOnSurface
        transaction.type == 2 -> MiuixTheme.colorScheme.primary
        transaction.type == 1 -> FinanceColors.incomeRed
        else -> FinanceColors.expenseGreen
    }
    val primaryColor = if (settled) MiuixTheme.colorScheme.onSurface else MiuixTheme.colorScheme.disabledOnSurface
    val secondaryColor = if (settled) MiuixTheme.colorScheme.onSurfaceVariantSummary else MiuixTheme.colorScheme.disabledOnSurface

    val noteText = remember(transaction.date, transaction.note, transaction.remark, unifiedRemarkMode) {
        if (unifiedRemarkMode) {
            val timeStr = noteTimeFormat.format(Date(transaction.date))
            val clean = ThemeConfig.extractEditableRemark(transaction.note, transaction.remark)
            if (clean.isEmpty()) timeStr else "$timeStr $clean"
        } else {
            transaction.note.orEmpty()
        }
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .alpha(if (settled) 1f else 0.6f)
            .clickable(enabled = settled, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = transaction.category ?: "其他",
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Medium,
                    color = primaryColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (!transaction.subCategory.isNullOrEmpty()) {
                    Text(
                        text = transaction.subCategory,
                        fontSize = 12.sp,
                        color = secondaryColor,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                if (!transaction.photoPath.isNullOrEmpty()) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .clickable(enabled = settled) { onPhotoClick(transaction.photoPath) }
                            .padding(2.dp)
                    ) {
                        MiuixSymbolIcon(
                            symbol = MiuixIcons.Symbol.MiuixImageIcon,
                            contentDescription = "查看照片",
                            modifier = Modifier.size(14.dp),
                            tint = MiuixTheme.colorScheme.primary
                        )
                    }
                }
            }
            if (noteText.isNotEmpty()) {
                Text(
                    text = noteText,
                    fontSize = 12.sp,
                    color = secondaryColor,
                    maxLines = if (singleLineRemark) 1 else Int.MAX_VALUE,
                    overflow = if (singleLineRemark) TextOverflow.Ellipsis else TextOverflow.Clip
                )
            }
        }

        Spacer(Modifier.width(12.dp))

        Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = displayAmount,
                fontSize = 15.5.sp,
                fontWeight = FontWeight.SemiBold,
                color = amountColor
            )
            if (asset != null) {
                val assetColor = if (!settled) {
                    MiuixTheme.colorScheme.disabledOnSurface
                } else if (unifiedRemarkMode) {
                    androidx.compose.ui.graphics.Color(ThemeConfig.resolveAssetDisplayColor(context, asset))
                } else {
                    val hasRemarkOrPhoto = !transaction.remark.isNullOrEmpty() || !transaction.photoPath.isNullOrEmpty()
                    if (hasRemarkOrPhoto) FinanceColors.expenseGreen else FinanceColors.incomeRed
                }
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    if (AssetIconHelper.hasSvgIcon(asset.svgIcon)) {
                        AndroidView(
                            modifier = Modifier.size(12.dp),
                            factory = { ctx -> ImageView(ctx) },
                            update = { iv -> AssetIconHelper.bindSvgIcon(iv, asset.svgIcon) }
                        )
                    }
                    Text(
                        text = asset.name,
                        fontSize = 11.sp,
                        color = assetColor,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            } else {
                val hasRemarkOrPhoto = !transaction.remark.isNullOrEmpty() || !transaction.photoPath.isNullOrEmpty()
                Box(
                    modifier = Modifier
                        .size(6.dp)
                        .clip(CircleShape)
                        .background(if (hasRemarkOrPhoto) FinanceColors.expenseGreen else FinanceColors.incomeRed)
                )
            }
        }
    }
}
