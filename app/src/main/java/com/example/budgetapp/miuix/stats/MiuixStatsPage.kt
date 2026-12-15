package com.example.budgetapp.miuix.stats

import android.content.Context
import android.graphics.Color as AndroidColor
import android.graphics.drawable.GradientDrawable
import androidx.compose.foundation.Canvas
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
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
import com.example.budgetapp.R
import com.example.budgetapp.database.AppDatabase
import com.example.budgetapp.database.Transaction
import com.example.budgetapp.miuix.FinanceColors
import com.example.budgetapp.miuix.LocalMiuixBackdrop
import com.example.budgetapp.miuix.LocalMiuixInRootScaffold
import com.example.budgetapp.miuix.MiuixCategoryListActivity
import com.example.budgetapp.miuix.MiuixDatePickerHelper
import com.example.budgetapp.miuix.MiuixRecordEditorActivity
import com.example.budgetapp.miuix.MiuixSlidingTabRow
import com.example.budgetapp.miuix.MiuixStatsSectionDialogHelper
import com.example.budgetapp.miuix.MiuixSymbolIcon
import com.example.budgetapp.miuix.MiuixTopBarActionEdgePadding
import com.example.budgetapp.miuix.MiuixTopBarCircleButton
import com.example.budgetapp.miuix.rememberOs4EdgeStroke
import com.example.budgetapp.ui.CustomMarkerView
import com.example.budgetapp.util.AssistantConfig
import com.example.budgetapp.util.HapticUtils
import com.example.budgetapp.util.LedgerManager
import com.example.budgetapp.util.ThemeConfig
import com.example.budgetapp.viewmodel.FinanceViewModel
import com.github.mikephil.charting.charts.LineChart
import com.github.mikephil.charting.charts.PieChart
import com.github.mikephil.charting.components.Legend
import com.github.mikephil.charting.components.XAxis
import com.github.mikephil.charting.data.Entry
import com.github.mikephil.charting.data.LineData
import com.github.mikephil.charting.data.LineDataSet
import com.github.mikephil.charting.data.PieData
import com.github.mikephil.charting.data.PieDataSet
import com.github.mikephil.charting.data.PieEntry
import com.github.mikephil.charting.formatter.ValueFormatter
import com.github.mikephil.charting.highlight.Highlight
import com.github.mikephil.charting.listener.OnChartValueSelectedListener
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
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
import top.yukonga.miuix.kmp.icon.symbol.ChevronBackward
import top.yukonga.miuix.kmp.icon.symbol.ChevronForward
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.utils.overScrollVertical
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.temporal.TemporalAdjusters
import java.time.temporal.WeekFields
import java.util.Locale

private const val STATS_CENTER_POSITION = 5000
private const val STATS_TOTAL_PAGES = 10000

@Stable
class StatsTabState(initialMode: Int = 2) {
    var currentMode by mutableIntStateOf(initialMode)
    var anchorDate by mutableStateOf(LocalDate.now())
    var pagerGeneration by mutableIntStateOf(0)
}

private fun statsDateForPage(mode: Int, anchorDate: LocalDate, page: Int): LocalDate {
    val offset = (page - STATS_CENTER_POSITION).toLong()
    return when (mode) {
        0 -> anchorDate.plusYears(offset)
        1 -> anchorDate.plusMonths(offset)
        else -> anchorDate.plusWeeks(offset)
    }
}

private fun statsCompactPeriodTitle(mode: Int, date: LocalDate): String {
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
fun MiuixStatsPage(
    viewModel: FinanceViewModel,
    state: StatsTabState,
    bottomClearance: Dp,
    refreshTick: Int
) {
    val context = LocalContext.current
    val hostView = LocalView.current
    val scope = rememberCoroutineScope()

    val statsPrefs = remember(context) { context.getSharedPreferences("stats_section_prefs", Context.MODE_PRIVATE) }
    var sectionRevision by remember { mutableIntStateOf(0) }

    val showOverview = remember(refreshTick, sectionRevision) { statsPrefs.getBoolean("show_overview", true) }
    val showTrend = remember(refreshTick, sectionRevision) { statsPrefs.getBoolean("show_trend", true) }
    val showExpensePie = remember(refreshTick, sectionRevision) { statsPrefs.getBoolean("show_expense_pie", true) }
    val showIncomePie = remember(refreshTick, sectionRevision) { statsPrefs.getBoolean("show_income_pie", true) }
    val showTopExpenses = remember(refreshTick, sectionRevision) { statsPrefs.getBoolean("show_top_expenses", true) }
    val showFrequentPlaces = remember(refreshTick, sectionRevision) { statsPrefs.getBoolean("show_frequent_places", true) }
    val showHabits = remember(refreshTick, sectionRevision) { statsPrefs.getBoolean("show_habits", true) }
    val showSummary = remember(refreshTick, sectionRevision) { statsPrefs.getBoolean("show_summary", true) }

    val hideOvertime = remember(refreshTick) { ThemeConfig.isHideOvertimeEnabled(context) }
    val monthlyBaseSalary = remember(refreshTick) { AssistantConfig(context).monthlyBaseSalary }
    val effectiveLedgerId by viewModel.effectiveLedgerId.observeAsState(LedgerManager.getEffectiveLedgerId(context))

    val scrollBehavior = MiuixScrollBehavior(rememberTopAppBarState())
    val bgColor = MiuixTheme.colorScheme.background
    val tabBackdrop = rememberLayerBackdrop(backgroundColor = bgColor)

    val pagerState = key(state.pagerGeneration) {
        rememberPagerState(initialPage = STATS_CENTER_POSITION, pageCount = { STATS_TOTAL_PAGES })
    }
    val visibleDate = remember(state.currentMode, state.anchorDate, pagerState.currentPage) {
        statsDateForPage(state.currentMode, state.anchorDate, pagerState.currentPage)
    }
    val collapsed = scrollBehavior.state.collapsedFraction > 0.5f
    val topBarTitle = if (collapsed) statsCompactPeriodTitle(state.currentMode, visibleDate) else "统计"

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
                        MiuixTopBarCircleButton(
                            imageVector = MiuixStatsSectionDialogHelper.StatsSectionsIcon,
                            contentDescription = "统计板块管理",
                            onClick = {
                                HapticUtils.tap(hostView, HapticUtils.Scope.BUTTON_ACTION)
                                MiuixStatsSectionDialogHelper.show(context) { sectionRevision++ }
                            },
                            modifier = Modifier.padding(end = MiuixTopBarActionEdgePadding)
                        )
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
                                state.anchorDate = visibleDate
                                state.pagerGeneration++
                            },
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)
                        )

                        StatsPeriodNavigator(
                            mode = state.currentMode,
                            date = visibleDate,
                            onPrev = {
                                if (pagerState.currentPage > 0) {
                                    scope.launch { pagerState.animateScrollToPage(pagerState.currentPage - 1) }
                                }
                            },
                            onNext = {
                                if (pagerState.currentPage < STATS_TOTAL_PAGES - 1) {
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

                        HorizontalPager(
                            state = pagerState,
                            modifier = Modifier.weight(1f)
                        ) { page ->
                            val isCurrentPage = page == pagerState.currentPage
                            val periodDate = remember(state.currentMode, state.anchorDate, page) {
                                statsDateForPage(state.currentMode, state.anchorDate, page)
                            }
                            val range = remember(state.currentMode, periodDate) {
                                StatsAggregator.periodRangeMillis(state.currentMode, periodDate)
                            }
                            val prevDate = remember(state.currentMode, state.anchorDate, page) {
                                statsDateForPage(state.currentMode, state.anchorDate, page - 1)
                            }
                            val prevRange = remember(state.currentMode, prevDate) {
                                StatsAggregator.periodRangeMillis(state.currentMode, prevDate)
                            }

                            val pageTx: List<Transaction> = if (isCurrentPage) {
                                val live = remember(range[0], range[1], effectiveLedgerId) {
                                    viewModel.getSettledTransactionsByRangeLive(range[0], range[1])
                                }
                                key(live) { live.observeAsState(emptyList()).value.orEmpty() }
                            } else {
                                val loaded by produceState<List<Transaction>>(
                                    initialValue = emptyList(),
                                    range[0],
                                    range[1],
                                    effectiveLedgerId
                                ) {
                                    value = withContext(Dispatchers.IO) {
                                        val lid = effectiveLedgerId ?: LedgerManager.TOTAL_LEDGER_ID
                                        AppDatabase.getDatabase(context)
                                            .transactionDao()
                                            .getFilteredTransactionsByLedgerSync(
                                                range[0], range[1], null, null, null, null, null, lid
                                            ).orEmpty()
                                    }
                                }
                                loaded
                            }

                            val prevTx by produceState<List<Transaction>?>(
                                initialValue = null,
                                prevRange[0],
                                prevRange[1],
                                effectiveLedgerId
                            ) {
                                value = withContext(Dispatchers.IO) {
                                    val lid = effectiveLedgerId ?: LedgerManager.TOTAL_LEDGER_ID
                                    AppDatabase.getDatabase(context)
                                        .transactionDao()
                                        .getFilteredTransactionsByLedgerSync(
                                            prevRange[0], prevRange[1], null, null, null, null, null, lid
                                        ).orEmpty()
                                }
                            }

                            val snapshot by produceState<StatsSnapshot?>(
                                initialValue = null,
                                state.currentMode,
                                periodDate,
                                pageTx,
                                prevTx,
                                hideOvertime,
                                monthlyBaseSalary
                            ) {
                                value = withContext(Dispatchers.Default) {
                                    StatsAggregator.aggregate(
                                        mode = state.currentMode,
                                        periodDate = periodDate,
                                        transactions = pageTx,
                                        prevTransactions = prevTx,
                                        hideOvertime = hideOvertime,
                                        monthlyBaseSalary = monthlyBaseSalary
                                    )
                                }
                            }

                            val snap = snapshot
                            if (snap != null) {
                                StatsPageSections(
                                    snapshot = snap,
                                    showOverview = showOverview,
                                    showTrend = showTrend,
                                    showExpensePie = showExpensePie,
                                    showIncomePie = showIncomePie,
                                    showTopExpenses = showTopExpenses,
                                    showFrequentPlaces = showFrequentPlaces,
                                    showHabits = showHabits,
                                    showSummary = showSummary,
                                    bottomClearance = bottomClearance,
                                    onPieSliceClick = { category, type ->
                                        MiuixCategoryListActivity.start(
                                            context,
                                            category,
                                            type,
                                            snap.mode,
                                            snap.periodDate
                                        )
                                    },
                                    onExpenseClick = { tx ->
                                        MiuixRecordEditorActivity.startForEdit(context, tx.id)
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
private fun StatsPeriodNavigator(
    mode: Int,
    date: LocalDate,
    onPrev: () -> Unit,
    onNext: () -> Unit,
    onPickDate: () -> Unit
) {
    val hostView = LocalView.current
    val mainText = statsCompactPeriodTitle(mode, date)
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
                .clickable {
                    HapticUtils.tap(hostView, HapticUtils.Scope.CALENDAR)
                    onPrev()
                },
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
                .clickable {
                    HapticUtils.tap(hostView, HapticUtils.Scope.CALENDAR)
                    onNext()
                },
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
private fun StatsPageSections(
    snapshot: StatsSnapshot,
    showOverview: Boolean,
    showTrend: Boolean,
    showExpensePie: Boolean,
    showIncomePie: Boolean,
    showTopExpenses: Boolean,
    showFrequentPlaces: Boolean,
    showHabits: Boolean,
    showSummary: Boolean,
    bottomClearance: Dp,
    onPieSliceClick: (category: String, type: Int) -> Unit,
    onExpenseClick: (Transaction) -> Unit
) {
    val hasOverview = showOverview && snapshot.overview != null
    val hasTrend = showTrend && (snapshot.incomeSeries.isNotEmpty() || snapshot.expenseSeries.isNotEmpty())
    val hasExpensePie = showExpensePie && snapshot.expensePieSlices.isNotEmpty()
    val hasIncomePie = showIncomePie && snapshot.incomePieSlices.isNotEmpty()
    val hasTop = showTopExpenses && snapshot.topExpenses.isNotEmpty()
    val hasPlaces = showFrequentPlaces && snapshot.frequentPlaces.isNotEmpty()
    val hasHabits = showHabits && (
        (snapshot.mode == 0 && snapshot.heatmapDailyExpenses.isNotEmpty()) ||
            (snapshot.mode != 0 && snapshot.timeSlots.isNotEmpty())
        )
    val hasSummary = showSummary && (
        snapshot.totalExpense > 0.001 || snapshot.totalIncome > 0.001 || snapshot.overtime != null
        )
    val anyVisible = hasOverview || hasTrend || hasExpensePie || hasIncomePie || hasTop || hasPlaces || hasHabits || hasSummary

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 6.dp, bottom = bottomClearance),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        if (!anyVisible) {
            item {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 48.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "该周期暂无统计数据",
                        fontSize = 14.sp,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                    )
                }
            }
            return@LazyColumn
        }

        if (hasOverview) {
            item(key = "sec_overview") {
                StatsOverviewCard(overview = snapshot.overview!!)
            }
        }
        if (hasTrend) {
            item(key = "sec_trend") {
                StatsTrendCard(snapshot = snapshot)
            }
        }
        if (hasExpensePie) {
            item(key = "sec_exp_pie") {
                StatsPieCard(
                    title = "支出构成",
                    slices = snapshot.expensePieSlices,
                    type = 0,
                    onSliceClick = { cat -> onPieSliceClick(cat, 0) }
                )
            }
        }
        if (hasIncomePie) {
            item(key = "sec_inc_pie") {
                StatsPieCard(
                    title = "收入构成",
                    slices = snapshot.incomePieSlices,
                    type = 1,
                    onSliceClick = { cat -> onPieSliceClick(cat, 1) }
                )
            }
        }
        if (hasTop) {
            item(key = "sec_top_exp") {
                StatsTopExpensesCard(
                    expenses = snapshot.topExpenses,
                    onExpenseClick = onExpenseClick
                )
            }
        }
        if (hasPlaces) {
            item(key = "sec_places") {
                StatsFrequentPlacesCard(places = snapshot.frequentPlaces)
            }
        }
        if (hasHabits) {
            item(key = "sec_habits") {
                StatsHabitsCard(snapshot = snapshot)
            }
        }
        if (hasSummary) {
            item(key = "sec_summary") {
                StatsSummaryCard(snapshot = snapshot)
            }
        }
    }
}

@Composable
private fun StatsOverviewCard(overview: StatsOverview) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        cornerRadius = 18.dp,
        insideMargin = PaddingValues(16.dp)
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(
                text = "周期概览",
                fontSize = 16.sp,
                fontWeight = FontWeight.SemiBold,
                color = MiuixTheme.colorScheme.onSurface
            )
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("总支出", fontSize = 12.sp, color = MiuixTheme.colorScheme.onSurfaceVariantSummary)
                    Text(
                        text = String.format(Locale.CHINA, "%.2f", overview.expense),
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold,
                        color = FinanceColors.expenseGreen
                    )
                    overview.expenseMomPct?.let { pct ->
                        val momColor = if (pct <= 0) FinanceColors.expenseGreen else FinanceColors.incomeRed
                        MomPill(
                            text = String.format(
                                Locale.CHINA,
                                "%s %s%.1f%% %s",
                                overview.prevLabel,
                                if (pct >= 0) "+" else "",
                                pct,
                                if (pct >= 0) "↑" else "↓"
                            ),
                            color = momColor
                        )
                    }
                }
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("总收入", fontSize = 12.sp, color = MiuixTheme.colorScheme.onSurfaceVariantSummary)
                    Text(
                        text = String.format(Locale.CHINA, "%.2f", overview.income),
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold,
                        color = FinanceColors.incomeRed
                    )
                    overview.incomeMomPct?.let { pct ->
                        val momColor = if (pct >= 0) FinanceColors.incomeRed else FinanceColors.expenseGreen
                        MomPill(
                            text = String.format(
                                Locale.CHINA,
                                "%s %s%.1f%% %s",
                                overview.prevLabel,
                                if (pct >= 0) "+" else "",
                                pct,
                                if (pct >= 0) "↑" else "↓"
                            ),
                            color = momColor
                        )
                    }
                }
            }
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text("净结余", fontSize = 12.sp, color = MiuixTheme.colorScheme.onSurfaceVariantSummary)
                    Text(
                        text = String.format(Locale.CHINA, "%s%.2f", if (overview.balance >= 0) "+" else "", overview.balance),
                        fontSize = 16.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = if (overview.balance >= 0) FinanceColors.incomeRed else FinanceColors.expenseGreen
                    )
                }
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text("日均消费", fontSize = 12.sp, color = MiuixTheme.colorScheme.onSurfaceVariantSummary)
                    Text(
                        text = String.format(Locale.CHINA, "%.2f", overview.dailyAvg),
                        fontSize = 16.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = MiuixTheme.colorScheme.onSurface
                    )
                }
            }
        }
    }
}

@Composable
private fun MomPill(text: String, color: Color) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(6.dp))
            .background(color.copy(alpha = 0.12f))
            .padding(horizontal = 6.dp, vertical = 2.dp)
    ) {
        Text(
            text = text,
            fontSize = 11.sp,
            color = color,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun StatsTrendCard(snapshot: StatsSnapshot) {
    val primaryArgb = MiuixTheme.colorScheme.primary.toArgb()
    val incomeArgb = FinanceColors.incomeRed.toArgb()
    val expenseArgb = FinanceColors.expenseGreen.toArgb()
    val onSurfaceArgb = MiuixTheme.colorScheme.onSurface.toArgb()
    val summaryTextArgb = MiuixTheme.colorScheme.onSurfaceVariantSummary.toArgb()
    val dividerArgb = MiuixTheme.colorScheme.dividerLine.toArgb()
    val cardSurfaceArgb = MiuixTheme.colorScheme.surfaceContainer.toArgb()
    val isDark = ThemeConfig.isMiuixEffectiveDark(LocalContext.current)

    Card(
        modifier = Modifier.fillMaxWidth(),
        cornerRadius = 18.dp,
        insideMargin = PaddingValues(16.dp)
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                text = "收支趋势",
                fontSize = 16.sp,
                fontWeight = FontWeight.SemiBold,
                color = MiuixTheme.colorScheme.onSurface
            )
            AndroidView(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(220.dp),
                factory = { ctx ->
                    LineChart(ctx).apply {
                        description.isEnabled = false
                        axisRight.isEnabled = false
                        axisLeft.setDrawAxisLine(false)
                        axisLeft.enableGridDashedLine(10f, 8f, 0f)
                        xAxis.position = XAxis.XAxisPosition.BOTTOM
                        xAxis.granularity = 1f
                        xAxis.setDrawGridLines(false)
                        xAxis.setDrawAxisLine(false)
                        legend.form = Legend.LegendForm.CIRCLE
                        legend.formSize = 8f
                        legend.xEntrySpace = 14f
                        extraBottomOffset = 10f
                        isDragEnabled = false
                        setScaleEnabled(false)
                        isHighlightPerDragEnabled = false
                        val mv = CustomMarkerView(ctx, R.layout.view_chart_marker)
                        mv.setChartView(this)
                        marker = mv
                    }
                },
                update = { chart ->
                    chart.axisLeft.textColor = summaryTextArgb
                    chart.axisLeft.gridColor = dividerArgb
                    chart.xAxis.textColor = summaryTextArgb
                    chart.legend.textColor = summaryTextArgb

                    val inEntries = ArrayList<Entry>()
                    val outEntries = ArrayList<Entry>()
                    val netEntries = ArrayList<Entry>()
                    for (i in 1..snapshot.maxX) {
                        val inc = snapshot.incomeSeries[i] ?: 0.0
                        val exp = snapshot.expenseSeries[i] ?: 0.0
                        if (snapshot.incomeSeries.containsKey(i)) inEntries.add(Entry(i.toFloat(), inc.toFloat()))
                        if (snapshot.expenseSeries.containsKey(i)) outEntries.add(Entry(i.toFloat(), exp.toFloat()))
                        if (snapshot.incomeSeries.containsKey(i) || snapshot.expenseSeries.containsKey(i)) {
                            netEntries.add(Entry(i.toFloat(), (inc - exp).toFloat()))
                        }
                    }

                    fun buildSet(entries: List<Entry>, label: String, color: Int, dashed: Boolean): LineDataSet {
                        return LineDataSet(entries, label).apply {
                            highLightColor = primaryArgb
                            highlightLineWidth = 1.2f
                            this.color = color
                            setCircleColor(color)
                            circleRadius = 3.2f
                            setDrawCircleHole(true)
                            circleHoleRadius = 1.6f
                            circleHoleColor = cardSurfaceArgb
                            lineWidth = 2.4f
                            setDrawValues(false)
                            mode = LineDataSet.Mode.HORIZONTAL_BEZIER
                            cubicIntensity = 0.18f
                            setDrawFilled(true)
                            val topAlpha = if (isDark) 0x38 else 0x28
                            val topColor = (color and 0x00FFFFFF) or (topAlpha shl 24)
                            fillDrawable = GradientDrawable(
                                GradientDrawable.Orientation.TOP_BOTTOM,
                                intArrayOf(topColor, AndroidColor.TRANSPARENT)
                            )
                            if (dashed) enableDashedLine(10f, 5f, 0f)
                        }
                    }

                    chart.data = LineData(
                        buildSet(inEntries, "收入", incomeArgb, false),
                        buildSet(outEntries, "支出", expenseArgb, false),
                        buildSet(netEntries, "净收支", primaryArgb, true)
                    )
                    chart.xAxis.axisMinimum = 1f
                    chart.xAxis.axisMaximum = snapshot.maxX.toFloat()
                    chart.xAxis.labelCount = if (snapshot.maxX <= 12) snapshot.maxX else 6
                    chart.xAxis.valueFormatter = object : ValueFormatter() {
                        override fun getFormattedValue(value: Float): String {
                            val idx = value.toInt()
                            if (idx < 1 || idx > snapshot.maxX) return ""
                            val labels = snapshot.customXLabels
                            if (labels != null) {
                                return if (idx in 1 until labels.size) labels[idx] else ""
                            }
                            return "$idx${snapshot.xSuffix}"
                        }
                    }
                    (chart.marker as? CustomMarkerView)?.apply {
                        applyThemeColors(
                            cardSurfaceArgb,
                            onSurfaceArgb,
                            incomeArgb,
                            expenseArgb,
                            primaryArgb,
                            dividerArgb,
                            isDark
                        )
                        setSourceData(
                            snapshot.incomeSeries,
                            snapshot.expenseSeries,
                            if (snapshot.customXLabels != null) "" else snapshot.xSuffix,
                            snapshot.customXLabels?.toTypedArray()
                        )
                    }
                    chart.invalidate()
                }
            )
        }
    }
}

@Composable
private fun StatsPieCard(
    title: String,
    slices: List<StatsPieSlice>,
    type: Int,
    onSliceClick: (String) -> Unit
) {
    val primaryArgb = MiuixTheme.colorScheme.primary.toArgb()
    val onSurfaceArgb = MiuixTheme.colorScheme.onSurface.toArgb()
    val outlineArgb = MiuixTheme.colorScheme.outline.toArgb()
    val paletteColors = remember(primaryArgb) {
        intArrayOf(
            primaryArgb,
            AndroidColor.parseColor("#FF6B6B"),
            AndroidColor.parseColor("#26A69A"),
            AndroidColor.parseColor("#FFA726"),
            AndroidColor.parseColor("#AB47BC"),
            AndroidColor.parseColor("#42A5F5"),
            AndroidColor.parseColor("#66BB6A"),
            AndroidColor.parseColor("#EC407A"),
            AndroidColor.parseColor("#5C6BC0"),
            AndroidColor.parseColor("#26C6DA")
        )
    }

    Card(
        modifier = Modifier.fillMaxWidth(),
        cornerRadius = 18.dp,
        insideMargin = PaddingValues(16.dp)
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                text = title,
                fontSize = 16.sp,
                fontWeight = FontWeight.SemiBold,
                color = MiuixTheme.colorScheme.onSurface
            )
            AndroidView(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(240.dp),
                factory = { ctx ->
                    PieChart(ctx).apply {
                        description.isEnabled = false
                        holeRadius = 58f
                        transparentCircleRadius = 62f
                        setTransparentCircleAlpha(25)
                        setHoleColor(AndroidColor.TRANSPARENT)
                        setEntryLabelTextSize(10f)
                        isRotationEnabled = false
                        setUsePercentValues(true)
                        setExtraOffsets(25f, 10f, 25f, 10f)
                        legend.verticalAlignment = Legend.LegendVerticalAlignment.BOTTOM
                        legend.horizontalAlignment = Legend.LegendHorizontalAlignment.CENTER
                        legend.orientation = Legend.LegendOrientation.HORIZONTAL
                        legend.setDrawInside(false)
                        legend.form = Legend.LegendForm.CIRCLE
                        legend.formSize = 8f
                        legend.xEntrySpace = 12f
                    }
                },
                update = { chart ->
                    val entries = ArrayList<PieEntry>()
                    val colors = ArrayList<Int>()
                    var colorIdx = 0
                    for (slice in slices) {
                        entries.add(PieEntry(slice.amount.toFloat(), slice.label))
                        if (slice.isOther) {
                            colors.add(AndroidColor.LTGRAY)
                        } else {
                            colors.add(paletteColors[colorIdx % paletteColors.size])
                            colorIdx++
                        }
                    }

                    val pieSet = PieDataSet(entries, "").apply {
                        this.colors = colors
                        yValuePosition = PieDataSet.ValuePosition.OUTSIDE_SLICE
                        xValuePosition = PieDataSet.ValuePosition.OUTSIDE_SLICE
                        valueLineColor = outlineArgb
                        valueLineWidth = 1.0f
                        sliceSpace = 3f
                        valueLinePart1OffsetPercentage = 80f
                        valueLinePart1Length = 0.3f
                        valueLinePart2Length = 0.8f
                        valueTextSize = 11f
                        valueTextColor = onSurfaceArgb
                        valueFormatter = object : ValueFormatter() {
                            override fun getFormattedValue(value: Float): String =
                                String.format(Locale.CHINA, "%.1f%%", value)
                        }
                    }
                    chart.setCenterTextColor(onSurfaceArgb)
                    chart.setEntryLabelColor(onSurfaceArgb)
                    chart.legend.textColor = onSurfaceArgb
                    chart.data = PieData(pieSet).apply {
                        setValueTextSize(11f)
                        setValueTextColor(onSurfaceArgb)
                    }
                    chart.setOnChartValueSelectedListener(object : OnChartValueSelectedListener {
                        override fun onValueSelected(e: Entry?, h: Highlight?) {
                            val label = (e as? PieEntry)?.label ?: return
                            onSliceClick(label)
                        }

                        override fun onNothingSelected() {}
                    })
                    chart.invalidate()
                }
            )
        }
    }
}

@Composable
private fun StatsTopExpensesCard(
    expenses: List<Transaction>,
    onExpenseClick: (Transaction) -> Unit
) {
    val timeFmt = remember { DateTimeFormatter.ofPattern("MM-dd HH:mm", Locale.CHINA) }
    Card(
        modifier = Modifier.fillMaxWidth(),
        cornerRadius = 18.dp,
        insideMargin = PaddingValues(16.dp)
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                text = "单笔大额 Top 5",
                fontSize = 16.sp,
                fontWeight = FontWeight.SemiBold,
                color = MiuixTheme.colorScheme.onSurface
            )
            expenses.forEachIndexed { idx, tx ->
                val catTitle = if (!tx.subCategory.isNullOrBlank()) {
                    "${tx.category ?: "其他"} · ${tx.subCategory.trim()}"
                } else {
                    tx.category ?: "其他"
                }
                val timeStr = Instant.ofEpochMilli(tx.date)
                    .atZone(ZoneId.systemDefault())
                    .toLocalDateTime()
                    .format(timeFmt)
                val note = if (!tx.remark.isNullOrBlank()) tx.remark.trim() else tx.note?.trim().orEmpty()
                val sub = if (note.isEmpty()) timeStr else "$timeStr · $note"

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .clickable { onExpenseClick(tx) }
                        .padding(vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    RankBadge(rank = idx + 1)
                    Spacer(Modifier.width(10.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = catTitle,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = MiuixTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = sub,
                            fontSize = 11.5.sp,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = String.format(Locale.CHINA, "-%.2f", tx.amount),
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold,
                        color = FinanceColors.expenseGreen
                    )
                }
                if (idx < expenses.lastIndex) {
                    HorizontalDivider(color = MiuixTheme.colorScheme.dividerLine.copy(alpha = 0.5f))
                }
            }
        }
    }
}

@Composable
private fun StatsFrequentPlacesCard(places: List<StatsFrequentPlace>) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        cornerRadius = 18.dp,
        insideMargin = PaddingValues(16.dp)
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                text = "高频去处 Top 5",
                fontSize = 16.sp,
                fontWeight = FontWeight.SemiBold,
                color = MiuixTheme.colorScheme.onSurface
            )
            places.forEachIndexed { idx, place ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    RankBadge(rank = idx + 1)
                    Spacer(Modifier.width(10.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = place.name,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = MiuixTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = String.format(Locale.CHINA, "消费 %d 次 · 均单 %.2f 元", place.visits, place.avgAmount),
                            fontSize = 11.5.sp,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = String.format(Locale.CHINA, "-%.2f", place.totalAmount),
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold,
                        color = FinanceColors.expenseGreen
                    )
                }
                if (idx < places.lastIndex) {
                    HorizontalDivider(color = MiuixTheme.colorScheme.dividerLine.copy(alpha = 0.45f))
                }
            }
        }
    }
}

@Composable
private fun RankBadge(rank: Int) {
    val bgAlpha = when (rank) {
        1 -> 0.88f
        2 -> 0.60f
        else -> 0.35f
    }
    Box(
        modifier = Modifier
            .size(22.dp)
            .clip(CircleShape)
            .background(MiuixTheme.colorScheme.primary.copy(alpha = bgAlpha)),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = rank.toString(),
            fontSize = 11.sp,
            fontWeight = FontWeight.Bold,
            color = if (rank <= 2) Color.White else MiuixTheme.colorScheme.onSurface
        )
    }
}

@Composable
private fun StatsHabitsCard(snapshot: StatsSnapshot) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        cornerRadius = 18.dp,
        insideMargin = PaddingValues(16.dp)
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (snapshot.mode == 0) {
                Text(
                    text = "年度消费热力图",
                    fontSize = 16.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = MiuixTheme.colorScheme.onSurface
                )
                YearHeatmapCanvas(
                    year = snapshot.periodDate.year,
                    dailyExpenses = snapshot.heatmapDailyExpenses,
                    maxDailyExpense = snapshot.heatmapMaxDay
                )
                Text(
                    text = String.format(
                        Locale.CHINA,
                        "全年有消费记录 %d 天 · 单日最高 %.2f 元",
                        snapshot.heatmapActiveDays,
                        snapshot.heatmapMaxDay
                    ),
                    fontSize = 12.sp,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                )
            } else {
                Text(
                    text = "消费时段分布",
                    fontSize = 16.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = MiuixTheme.colorScheme.onSurface
                )
                val accent = MiuixTheme.colorScheme.primary
                snapshot.timeSlots.forEachIndexed { idx, slot ->
                    Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(slot.label, fontSize = 13.sp, color = MiuixTheme.colorScheme.onSurface)
                            Text(
                                text = String.format(Locale.CHINA, "%.2f 元 (%.1f%%)", slot.amount, slot.percent),
                                fontSize = 12.sp,
                                color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                            )
                        }
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(7.dp)
                                .clip(RoundedCornerShape(4.dp))
                                .background(accent.copy(alpha = 0.14f))
                        ) {
                            val fraction = (slot.percent / 100.0).toFloat().coerceIn(0.001f, 1f)
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth(fraction)
                                    .height(7.dp)
                                    .clip(RoundedCornerShape(4.dp))
                                    .background(accent.copy(alpha = if (idx == snapshot.peakTimeSlotIndex) 0.94f else 0.58f))
                            )
                        }
                    }
                }
                val peak = snapshot.timeSlots.getOrNull(snapshot.peakTimeSlotIndex)
                if (peak != null) {
                    Text(
                        text = String.format(
                            Locale.CHINA,
                            "%s消费最集中，共 %d 笔，占总支出的 %.1f%%",
                            peak.label.take(2),
                            peak.count,
                            peak.percent
                        ),
                        fontSize = 12.sp,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                    )
                }
            }
        }
    }
}

@Composable
private fun YearHeatmapCanvas(
    year: Int,
    dailyExpenses: Map<LocalDate, Double>,
    maxDailyExpense: Double
) {
    val accent = MiuixTheme.colorScheme.primary
    val emptyColor = MiuixTheme.colorScheme.onSurface.copy(alpha = 0.10f)
    val labelArgb = MiuixTheme.colorScheme.onSurfaceVariantSummary.toArgb()
    val density = LocalDensity.current
    val labelPaint = remember(labelArgb, density) {
        android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
            textSize = with(density) { 9.5.sp.toPx() }
            textAlign = android.graphics.Paint.Align.LEFT
            color = labelArgb
        }
    }

    Canvas(
        modifier = Modifier
            .fillMaxWidth()
            .height(106.dp)
    ) {
        val cols = 53
        val gap = 2.dp.toPx()
        val cellSize = ((size.width - gap * (cols - 1)) / cols).coerceAtLeast(2.dp.toPx())
        val corner = (cellSize * 0.3f).coerceAtMost(2.2.dp.toPx())
        val labelH = 14.dp.toPx()
        val startY = labelH
        val minLabelGap = 24.dp.toPx()

        val jan1 = LocalDate.of(year, 1, 1)
        val dec31 = LocalDate.of(year, 12, 31)
        val startDow = jan1.dayOfWeek.value - 1
        var lastLabelMonth = -1
        var lastLabelX = -100f

        var cur = jan1
        var dayIdx = 0
        while (!cur.isAfter(dec31)) {
            val slot = startDow + dayIdx
            val col = slot / 7
            val row = slot % 7
            if (col >= cols) break

            val x = col * (cellSize + gap)
            val y = startY + row * (cellSize + gap)

            if (cur.dayOfMonth == 1 && cur.monthValue != lastLabelMonth) {
                if (x - lastLabelX >= minLabelGap) {
                    drawContext.canvas.nativeCanvas.drawText("${cur.monthValue}月", x, 10.dp.toPx(), labelPaint)
                    lastLabelX = x
                }
                lastLabelMonth = cur.monthValue
            }

            val amount = dailyExpenses[cur] ?: 0.0
            val cellColor = if (amount <= 0.001 || maxDailyExpense <= 0.001) {
                emptyColor
            } else {
                val ratio = amount / maxDailyExpense
                val alpha = when {
                    ratio < 0.2 -> 0.28f
                    ratio < 0.45 -> 0.52f
                    ratio < 0.75 -> 0.75f
                    else -> 1f
                }
                accent.copy(alpha = alpha)
            }
            drawRoundRect(
                color = cellColor,
                topLeft = Offset(x, y),
                size = Size(cellSize, cellSize),
                cornerRadius = CornerRadius(corner, corner)
            )
            cur = cur.plusDays(1)
            dayIdx++
        }
    }
}

@Composable
private fun StatsSummaryCard(snapshot: StatsSnapshot) {
    val primary = MiuixTheme.colorScheme.primary
    val expenseColor = FinanceColors.expenseGreen
    val incomeColor = FinanceColors.incomeRed
    val prefixes = listOf("最多是", "其次是", "然后是")

    Card(
        modifier = Modifier.fillMaxWidth(),
        cornerRadius = 18.dp,
        insideMargin = PaddingValues(16.dp)
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(
                text = "${snapshot.scopeStr}消费",
                fontSize = 16.sp,
                fontWeight = FontWeight.SemiBold,
                color = MiuixTheme.colorScheme.onSurface
            )
            if (snapshot.totalExpense <= 0.001) {
                Text("暂无消费记录", fontSize = 13.5.sp, color = MiuixTheme.colorScheme.onSurfaceVariantSummary)
            } else {
                val expenseSummary = buildAnnotatedString {
                    snapshot.topExpenseCategories.forEachIndexed { idx, (cat, amt) ->
                        if (idx > 0) append("\n")
                        val pct = (amt / snapshot.totalExpense) * 100.0
                        append(prefixes[idx])
                        withStyle(SpanStyle(color = primary)) { append(cat) }
                        append(", 占比")
                        withStyle(SpanStyle(color = expenseColor)) {
                            append(String.format(Locale.CHINA, "%.1f%%", pct))
                        }
                        append(", 消费")
                        withStyle(SpanStyle(color = incomeColor)) {
                            append(String.format(Locale.CHINA, "%.2f", amt))
                        }
                        append("元")
                    }
                    append("\n共计消费")
                    withStyle(SpanStyle(color = incomeColor)) {
                        append(String.format(Locale.CHINA, "%.2f", snapshot.totalExpense))
                    }
                    append("元, 日均消费")
                    withStyle(SpanStyle(color = incomeColor)) {
                        append(String.format(Locale.CHINA, "%.2f", snapshot.dailyAvgExpense))
                    }
                    append("元")
                }
                Text(text = expenseSummary, fontSize = 13.5.sp, lineHeight = 20.sp, color = MiuixTheme.colorScheme.onSurface)
            }

            if (snapshot.totalIncome > 0.001) {
                HorizontalDivider(color = MiuixTheme.colorScheme.dividerLine.copy(alpha = 0.5f))
                Text(
                    text = "${snapshot.scopeStr}收入",
                    fontSize = 16.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = MiuixTheme.colorScheme.onSurface
                )
                val incomeSummary = buildAnnotatedString {
                    snapshot.topIncomeCategories.forEachIndexed { idx, (cat, amt) ->
                        if (idx > 0) append("\n")
                        val pct = (amt / snapshot.totalIncome) * 100.0
                        append(prefixes[idx])
                        withStyle(SpanStyle(color = primary)) { append(cat) }
                        append(", 占比")
                        withStyle(SpanStyle(color = expenseColor)) {
                            append(String.format(Locale.CHINA, "%.1f%%", pct))
                        }
                        append(", 收入")
                        withStyle(SpanStyle(color = incomeColor)) {
                            append(String.format(Locale.CHINA, "%.2f", amt))
                        }
                        append("元")
                    }
                    append("\n共计收入")
                    withStyle(SpanStyle(color = incomeColor)) {
                        append(String.format(Locale.CHINA, "%.2f", snapshot.totalIncome))
                    }
                    append("元")
                    if (snapshot.mode == 0 || snapshot.mode == 1) {
                        val balance = snapshot.totalIncome - snapshot.totalExpense
                        val label = if (snapshot.mode == 0) ", 本年结余" else ", 本月结余"
                        append(label)
                        withStyle(SpanStyle(color = if (balance >= 0) incomeColor else expenseColor)) {
                            append(String.format(Locale.CHINA, "%.2f", balance))
                        }
                        append("元")
                    }
                }
                Text(text = incomeSummary, fontSize = 13.5.sp, lineHeight = 20.sp, color = MiuixTheme.colorScheme.onSurface)
            }

            snapshot.overtime?.let { ot ->
                HorizontalDivider(color = MiuixTheme.colorScheme.dividerLine.copy(alpha = 0.5f))
                Text(
                    text = "${snapshot.scopeStr}加班",
                    fontSize = 16.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = MiuixTheme.colorScheme.onSurface
                )
                val otSummary = buildAnnotatedString {
                    append("共计")
                    withStyle(SpanStyle(color = incomeColor)) {
                        append(String.format(Locale.CHINA, "%.1f", ot.totalHours))
                    }
                    append("小时, 共计获得")
                    withStyle(SpanStyle(color = incomeColor)) {
                        append(String.format(Locale.CHINA, "%.2f", ot.totalIncome))
                    }
                    append("元\n工作日加班")
                    withStyle(SpanStyle(color = incomeColor)) {
                        append(String.format(Locale.CHINA, "%.1f", ot.weekdayHours))
                    }
                    append("小时, 节假日加班")
                    withStyle(SpanStyle(color = incomeColor)) {
                        append(String.format(Locale.CHINA, "%.1f", ot.holidayHours))
                    }
                    append("小时")
                    ot.estimatedMonthlySalary?.let { salary ->
                        append("\n本月工资")
                        withStyle(SpanStyle(color = incomeColor)) {
                            append(String.format(Locale.CHINA, "%.2f", salary))
                        }
                        append("元")
                    }
                }
                Text(text = otSummary, fontSize = 13.5.sp, lineHeight = 20.sp, color = MiuixTheme.colorScheme.onSurface)
            }
        }
    }
}
