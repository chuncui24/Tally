package com.example.budgetapp.miuix.record

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.os.Bundle
import android.view.View
import android.view.ViewTreeObserver
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.LinearLayout
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.livedata.observeAsState
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.currentStateAsState
import com.example.budgetapp.R
import com.example.budgetapp.aa.AaQuickRecordHelper
import com.example.budgetapp.ai.AiConfig
import com.example.budgetapp.database.Transaction
import com.example.budgetapp.miuix.BudgetMiuixTheme
import com.example.budgetapp.miuix.MIUIX_MODULE_TITLE_SIZE_SP
import com.example.budgetapp.miuix.MIUIX_MODULE_TITLE_WEIGHT
import com.example.budgetapp.miuix.MiuixAaLedgerActivity
import com.example.budgetapp.miuix.MiuixDateDetailActivity
import com.example.budgetapp.miuix.MiuixDatePickerHelper
import com.example.budgetapp.miuix.MiuixModuleContentTopSpacing
import com.example.budgetapp.miuix.MiuixModuleTopBarContentOffset
import com.example.budgetapp.miuix.MiuixModuleTopBarHeight
import com.example.budgetapp.miuix.MiuixModuleTitleStartPadding
import com.example.budgetapp.miuix.MiuixRecordEditorActivity
import com.example.budgetapp.miuix.MiuixTopBarActionEdgePadding
import com.example.budgetapp.miuix.MiuixTopBarActionSpacing
import com.example.budgetapp.miuix.MiuixTopBarCircleButton
import com.example.budgetapp.miuix.TextButton
import com.example.budgetapp.miuix.WindowDialog
import com.example.budgetapp.miuix.LocalMiuixBackdrop
import com.example.budgetapp.miuix.isMiuixDarkTheme
import com.example.budgetapp.ui.AiChatActivity
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.blur.layerBackdrop
import top.yukonga.miuix.kmp.blur.rememberLayerBackdrop
import com.example.budgetapp.ui.SettingsActivity
import com.example.budgetapp.ui.CalendarMonthPagerAdapter
import com.example.budgetapp.util.AssistantConfig
import com.example.budgetapp.util.HapticUtils
import com.example.budgetapp.util.MonthlyBudget
import com.example.budgetapp.util.ThemeConfig
import com.example.budgetapp.viewmodel.FinanceViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Edit
import top.yukonga.miuix.kmp.icon.symbol.Add
import top.yukonga.miuix.kmp.icon.symbol.Community
import top.yukonga.miuix.kmp.icon.symbol.More
import top.yukonga.miuix.kmp.theme.MiuixTheme
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import java.util.function.BooleanSupplier
import java.util.function.Consumer

internal fun relativeCalendarDateLabel(today: LocalDate, date: LocalDate): String? {
    val days = ChronoUnit.DAYS.between(today, date)
    return when {
        days > 0 -> "${days}天后"
        days < 0 -> "${-days}天前"
        else -> null
    }
}

class MiuixRecordPage(
    private val activity: Activity,
    private val viewModel: FinanceViewModel,
    savedState: Bundle?,
    private val quickRecord: Consumer<View>,
    private val quickAi: BooleanSupplier,
    private val dayDetails: Consumer<LocalDate>,
    private val openBill: Consumer<Transaction>,
    private val billActions: Consumer<Transaction>,
) {
    private val prefs = activity.getSharedPreferences("app_prefs", Context.MODE_PRIVATE)
    private val assistantConfig = AssistantConfig(activity)
    private var today by mutableStateOf(LocalDate.now())
    private var dateSelection by mutableStateOf(CalendarDateSelection(
        savedState?.takeIf { it.containsKey("miuix_record_date") }
            ?.let { LocalDate.ofEpochDay(it.getLong("miuix_record_date")) } ?: today
    ))
    private val selectedDate get() = dateSelection.date
    private var mode by mutableStateOf(
        CalendarMode.entries.getOrNull(savedState?.getInt("miuix_record_mode", -1) ?: -1)
            ?: CalendarMode.MONTH
    )
    private val yearTransition = RecordYearTransition(
        YearMonth.from(selectedDate),
        savedState?.takeIf { it.containsKey("miuix_record_year") }?.getInt("miuix_record_year")
    )
    private var filter by mutableIntStateOf(
        (savedState?.getInt("miuix_record_filter", defaultFilter()) ?: defaultFilter()).let {
            if (ThemeConfig.isHideOvertimeEnabled(activity) && it in 3..4) 0 else it
        }
    )
    private var hideOvertime by mutableStateOf(ThemeConfig.isHideOvertimeEnabled(activity))
    private var showSettings by mutableStateOf(!prefs.getBoolean("minimalist_mode", false))
    private var aaTakeoverLedgerId by mutableLongStateOf(AaQuickRecordHelper.getTakeoverLedgerId(activity))
    private var renewalItems by mutableStateOf(assistantConfig.renewalList.toList())
    private var budgetRevision by mutableIntStateOf(0)
    private var yearDataRevision by mutableIntStateOf(0)

    val view = LinearLayout(activity).apply {
        id = R.id.miuix_record_page
        orientation = LinearLayout.VERTICAL
        // The tab animator keeps this header fixed while the calendar content translates.
        addView(ComposeView(activity).apply {
            id = R.id.layout_top_bar
            consumeWindowInsets = false
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
            setContent { BudgetMiuixTheme { RecordTopBar() } }
        }, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
        addView(ComposeView(activity).apply {
            id = R.id.miuix_record_content
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
            setContent { BudgetMiuixTheme { RecordContent() } }
        }, LinearLayout.LayoutParams(MATCH_PARENT, 0, 1f))
    }

    fun selectMonth(month: YearMonth) {
        dateSelection = CalendarDateSelection(month.atDay(selectedDate.dayOfMonth.coerceAtMost(month.lengthOfMonth())))
    }

    private fun openYear(month: YearMonth) {
        if (yearTransition.stage != YearStage.MONTH) return
        yearTransition.year = month.year
        yearTransition.anchorMonth = month.monthValue
        yearTransition.stage = YearStage.ENTERING
    }

    private fun closeYear(month: YearMonth? = null) {
        if (yearTransition.stage != YearStage.YEAR) return
        if (month != null) selectMonth(month)
        yearTransition.anchorMonth = selectedDate.monthValue
        mode = CalendarMode.MONTH
        yearTransition.stage = YearStage.LEAVING
    }

    private fun openDatePicker(hostView: View) {
        if (yearTransition.stage == YearStage.ENTERING || yearTransition.stage == YearStage.LEAVING) return
        HapticUtils.tap(hostView, HapticUtils.Scope.CALENDAR)
        val date = selectedDate
        MiuixDatePickerHelper.showDatePicker(activity, date.year, date.monthValue, date.dayOfMonth) { year, month, day ->
            dateSelection = CalendarDateSelection(LocalDate.of(year, month, day))
            closeYear()
        }
    }

    fun save(state: Bundle) {
        state.putLong("miuix_record_date", selectedDate.toEpochDay())
        state.putInt("miuix_record_mode", mode.ordinal)
        state.putInt("miuix_record_filter", filter)
        if (yearTransition.stage == YearStage.YEAR || yearTransition.stage == YearStage.ENTERING) {
            state.putInt("miuix_record_year", yearTransition.year)
        }
    }

    fun refresh() {
        today = LocalDate.now()
        hideOvertime = ThemeConfig.isHideOvertimeEnabled(activity)
        if (hideOvertime && filter in 3..4) filter = 0
        showSettings = !prefs.getBoolean("minimalist_mode", false)
        aaTakeoverLedgerId = AaQuickRecordHelper.getTakeoverLedgerId(activity)
        renewalItems = assistantConfig.renewalList.toList()
        budgetRevision++
        invalidateRecordYearMonthsCache()
        yearDataRevision++
    }

    private fun defaultFilter(): Int {
        val mode = prefs.getInt("default_record_mode", 0)
        if (ThemeConfig.isHideOvertimeEnabled(activity) && mode in 3..4) return 0
        return if (mode in 3..4) prefs.getInt("overtime_display_mode", 3) else mode
    }

    private fun changeFilter(value: Int) {
        if (value == 3 && hideOvertime) return
        if (value != 3) {
            filter = value
            return
        }
        val next = when (filter) {
            3 -> 4
            4 -> 3
            else -> prefs.getInt("overtime_display_mode", 3)
        }
        if (filter in 3..4) prefs.edit().putInt("overtime_display_mode", next).apply()
        filter = next
    }

    @Composable
    private fun RecordTopBar() {
        val hostView = LocalView.current
        val allLedgers by viewModel.allLedgers.observeAsState(emptyList())
        DisposableEffect(prefs) {
            val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
                if (key == null || key == AaQuickRecordHelper.KEY_TAKEOVER_LEDGER_ID) {
                    aaTakeoverLedgerId = AaQuickRecordHelper.getTakeoverLedgerId(activity)
                }
            }
            prefs.registerOnSharedPreferenceChangeListener(listener)
            onDispose { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
        }
        val activeTakeoverAaLedger = remember(allLedgers, aaTakeoverLedgerId) {
            if (aaTakeoverLedgerId > 0L) {
                allLedgers.orEmpty().firstOrNull {
                    it.id == aaTakeoverLedgerId && it.isAaMode && !it.isArchived
                }
            } else {
                null
            }
        }
        val month = YearMonth.from(selectedDate)
        val title = if (month.year == today.year) "${month.monthValue}月" else "${month.year}/${month.monthValue}"
        val relativeDate = relativeCalendarDateLabel(today, selectedDate)
        val modeSetting = ThemeConfig.getMiuixColorMode(activity)
        val dark = isMiuixDarkTheme(modeSetting)
        val wallpaper = false
        val colors = MiuixTheme.colorScheme
        val monet = ThemeConfig.getMiuixColorSource(activity) != ThemeConfig.MIUIX_COLOR_SOURCE_DEFAULT
        val titleBackground = if (monet) colors.surface else if (dark) Color.Black else Color.White
        Box(
            Modifier.fillMaxWidth()
                                .background(titleBackground)
        ) {
            
            Row(
                Modifier.fillMaxWidth()
                    .statusBarsPadding()
                    .height(MiuixModuleTopBarHeight)
                    .offset(y = MiuixModuleTopBarContentOffset)
                    .padding(start = MiuixModuleTitleStartPadding, end = MiuixTopBarActionEdgePadding),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(MiuixTopBarActionSpacing)
            ) {
                Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                    if (yearTransition.stage != YearStage.YEAR) {
                        Row(
                            Modifier.fillMaxWidth().graphicsLayer { alpha = yearTransition.monthTitleAlpha },
                            horizontalArrangement = Arrangement.spacedBy(3.dp)
                        ) {
                            Text(
                                title,
                                modifier = Modifier.alignByBaseline().clickable(
                                    enabled = yearTransition.stage == YearStage.MONTH,
                                    interactionSource = null,
                                    indication = null,
                                    onClickLabel = "打开年视图",
                                    onClick = { openYear(month) }
                                ),
                                color = colors.onSurface,
                                fontSize = (MIUIX_MODULE_TITLE_SIZE_SP + 2).sp,
                                fontWeight = FontWeight(MIUIX_MODULE_TITLE_WEIGHT),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            if (relativeDate != null) {
                                Text(
                                    relativeDate,
                                    modifier = Modifier.weight(1f, fill = false).alignByBaseline(),
                                    color = colors.onSurface,
                                    fontSize = 12.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                    if (yearTransition.stage != YearStage.MONTH) {
                        Text(
                            yearTransition.year.toString(),
                            modifier = Modifier.graphicsLayer { alpha = yearTransition.yearTitleAlpha },
                            color = colors.onSurface,
                            fontSize = (MIUIX_MODULE_TITLE_SIZE_SP + 2).sp,
                            fontWeight = FontWeight(MIUIX_MODULE_TITLE_WEIGHT),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                MiuixTopBarCircleButton(
                    imageVector = ImageVector.vectorResource(R.drawable.ic_miuix_jump_previous),
                    contentDescription = "跳转到日期",
                    onClick = { openDatePicker(hostView) }
                )
                if (activeTakeoverAaLedger != null) {
                    MiuixTopBarCircleButton(
                        symbol = MiuixIcons.Symbol.Community,
                        contentDescription = "进入AA账本「${activeTakeoverAaLedger.name}」",
                        onClick = {
                            HapticUtils.tap(hostView)
                            MiuixAaLedgerActivity.start(activity, activeTakeoverAaLedger.id)
                        }
                    )
                }
                MiuixTopBarCircleButton(
                    symbol = MiuixIcons.Symbol.Edit,
                    contentDescription = "记账模板",
                    onClick = {
                        HapticUtils.tap(hostView)
                        com.example.budgetapp.miuix.MiuixEntryTemplateManagerActivity.start(activity)
                    }
                )
                MiuixTopBarCircleButton(
                    symbol = MiuixIcons.Symbol.Add,
                    contentDescription = "记一笔",
                    onClick = { quickRecord.accept(view) },
                    onLongClickLabel = "AI 记账",
                    onLongClick = { quickAi.asBoolean }
                )
                if (showSettings) {
                    MiuixTopBarCircleButton(
                        symbol = MiuixIcons.Symbol.More,
                        contentDescription = "设置",
                        onClick = { activity.startActivity(Intent(activity, SettingsActivity::class.java)) }
                    )
                }
            }
        }
    }

    @Composable
    private fun RecordContent() {
        val stage = yearTransition.stage
        val lifecycleState by LocalLifecycleOwner.current.lifecycle.currentStateAsState()
        BackHandler(enabled = stage != YearStage.MONTH && lifecycleState == Lifecycle.State.RESUMED) {
            closeYear()
        }
        LaunchedEffect(stage) {
            if (stage != YearStage.ENTERING && stage != YearStage.LEAVING) return@LaunchedEffect
            // Let both calendars lay out before starting their shared transition.
            withFrameNanos { }
            val entering = stage == YearStage.ENTERING
            yearTransition.animate(entering)
            yearTransition.stage = if (entering) YearStage.YEAR else YearStage.MONTH
        }
        val month = YearMonth.from(selectedDate)
        val zone = ZoneId.systemDefault()
        // Keep a 7-month preloaded window and only re-center when nearing the edge so swiping avoids Room/lunar rebuilds.
        var anchorMonth by remember { mutableStateOf(month) }
        if (ChronoUnit.MONTHS.between(anchorMonth, month) !in -2L..2L) {
            anchorMonth = month
        }
        val firstDay = monthGridStart(anchorMonth.minusMonths(3))
        val endDay = monthGridStart(anchorMonth.plusMonths(3)).plusWeeks(monthRows(anchorMonth.plusMonths(3)).toLong())
        val source = remember(firstDay, endDay, zone) {
            viewModel.observeTransactionsInRange(
                firstDay.atStartOfDay(zone).toInstant().toEpochMilli(),
                endDay.atStartOfDay(zone).toInstant().toEpochMilli() - 1
            )
        }
        val transactions = key(source) { source.observeAsState().value }
        LaunchedEffect(transactions) {
            if (transactions != null) {
                invalidateRecordYearMonthsCache()
                yearDataRevision++
            }
        }
        val loadedLedger by produceState<Pair<ClosedRange<LocalDate>, RecordCalendarLedger>?>(
            null, transactions, firstDay, endDay, zone
        ) {
            if (transactions != null) {
                value = (firstDay..endDay.minusDays(1)) to withContext(Dispatchers.Default) {
                    RecordCalendarLedger.from(transactions, zone)
                }
            }
        }
        val ledger = loadedLedger?.second ?: RecordCalendarLedger.Empty
        DisposableEffect(prefs) {
            val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
                if (key == null || key == "is_budget_enabled" || key == "is_detailed_budget_enabled" ||
                    key == "monthly_budget" || key.startsWith("budget_")
                ) budgetRevision++
            }
            prefs.registerOnSharedPreferenceChangeListener(listener)
            onDispose { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
        }
        val budgetEnabled = remember(budgetRevision) { prefs.getBoolean("is_budget_enabled", false) }
        val showBudgetDates = remember(budgetRevision) {
            budgetEnabled && prefs.getBoolean(MonthlyBudget.KEY_RECORD_DATE_BACKGROUND, true)
        }
        val showBudgetCard = remember(budgetRevision) {
            budgetEnabled && prefs.getBoolean(MonthlyBudget.KEY_RECORD_CARD, true)
        }
        val monthlyBudgets = remember(firstDay, endDay, budgetRevision) {
            if (!showBudgetDates && !showBudgetCard) emptyMap() else {
                val lastMonth = YearMonth.from(endDay.minusDays(1))
                generateSequence(YearMonth.from(firstDay)) { it.plusMonths(1) }
                    .takeWhile { it <= lastMonth }
                    .associateWith { MonthlyBudget.resolve(activity, it) }
            }
        }
        val dailyBudgets = remember(loadedLedger, monthlyBudgets) {
            if (monthlyBudgets.isEmpty()) emptyMap() else loadedLedger?.let { (dates, data) ->
                buildMap {
                    generateSequence(dates.start) { it.plusDays(1) }.takeWhile { it <= dates.endInclusive }
                        .forEach { date ->
                            recordDayBudget(date, monthlyBudgets, data.dailyTotals[date])?.let { put(date, it) }
                        }
                }
            }.orEmpty()
        }
        val initialLunar = remember(firstDay, endDay) { snapshotRecordLunar(firstDay, endDay) }
        val lunar by produceState(initialLunar, firstDay, endDay) {
            value = withContext(Dispatchers.Default) {
                resolveRecordLunarRange(firstDay, endDay)
            }
        }
        val assets by viewModel.allAssets.observeAsState(emptyList())
        val assetsById = remember(assets) { assets.orEmpty().associateBy { it.id } }
        val dayBills = ledger.billsByDay[selectedDate].orEmpty()
        val density = LocalDensity.current
        val nav = activity.findViewById<View>(R.id.miuix_floating_nav)
        var navHeight by remember(nav) { mutableIntStateOf(nav?.height ?: 0) }
        DisposableEffect(nav) {
            val listener = View.OnLayoutChangeListener { _, _, top, _, bottom, _, _, _, _ ->
                navHeight = bottom - top
            }
            nav?.addOnLayoutChangeListener(listener)
            onDispose { nav?.removeOnLayoutChangeListener(listener) }
        }
        val navInset = WindowInsets.navigationBars.getBottom(density)
        val bottomClearance = with(density) {
            if (navHeight > 0) navHeight.toDp() + 8.dp else navInset.toDp() + 90.dp
        }
        val modeSetting = ThemeConfig.getMiuixColorMode(activity)
        val dark = isMiuixDarkTheme(modeSetting)
        val wallpaper = false
        if (wallpaper) {
            val host = LocalView.current
            DisposableEffect(host) {
                val observer = host.viewTreeObserver
                val listener = ViewTreeObserver.OnPreDrawListener {
                    // The calendar moves the bill sheet by placement, without a native scroll event.
                    
                    true
                }
                observer.addOnPreDrawListener(listener)
                onDispose {
                    if (observer.isAlive) observer.removeOnPreDrawListener(listener)
                }
            }
        }
        val colors = MiuixTheme.colorScheme
        val monet = ThemeConfig.getMiuixColorSource(activity) != ThemeConfig.MIUIX_COLOR_SOURCE_DEFAULT
        val calendarBackground = if (monet) colors.surface else if (dark) Color.Black else Color.White
        val summaryBackground = if (monet || dark) colors.surfaceContainer else Color.White
        val drawerBackground = when {
            wallpaper -> Color.Transparent
            dark -> Color.Black
            else -> colors.surface
        }
        run {
            BoxWithConstraints(Modifier.fillMaxSize().background(drawerBackground).clipToBounds()) {
                val yearContentPadding = PaddingValues(
                    start = 12.dp,
                    end = 12.dp,
                    top = MiuixModuleContentTopSpacing,
                    bottom = bottomClearance
                )
                val defaultWeekHeaderHeightPx = with(density) { (MiuixModuleContentTopSpacing + 32.dp).roundToPx() }
                var weekHeaderHeightPx by remember(defaultWeekHeaderHeightPx) {
                    mutableIntStateOf(defaultWeekHeaderHeightPx)
                }
                val transitionGeometry = with(density) {
                    yearTransitionGeometry(
                        contentWidth = constraints.maxWidth.toFloat(),
                        contentHeight = constraints.maxHeight.toFloat(),
                        weekHeaderHeight = weekHeaderHeightPx.toFloat(),
                        yearPaddingLeft = 12.dp.toPx(),
                        yearPaddingRight = 12.dp.toPx(),
                        yearPaddingTop = MiuixModuleContentTopSpacing.toPx(),
                        yearPaddingBottom = bottomClearance.toPx(),
                        tileHorizontalPadding = 10.dp.toPx(),
                        monthHorizontalPadding = 16.dp.toPx(),
                        anchorMonth = yearTransition.anchorMonth,
                    )
                }
                Layout(
                    modifier = Modifier.fillMaxSize(),
                    content = {
                        Box(
                            Modifier.fillMaxWidth()
                                .background(if (!wallpaper) calendarBackground else Color.Transparent)
                        ) {
                            
                        }
                        Box(
                            Modifier.fillMaxSize()
                                .graphicsLayer { alpha = if (wallpaper) 0f else yearTransition.yearAlpha }
                        ) {
                            if (!wallpaper && stage != YearStage.MONTH) {
                                Box(Modifier.matchParentSize().background(calendarBackground))
                            }
                        }
                        ThreeStateCalendar(
                            modifier = Modifier.fillMaxSize()
                                .then(if (stage == YearStage.MONTH) Modifier else Modifier.blockCalendarInput()),
                            selection = dateSelection,
                            today = today,
                            mode = mode,
                            yearTransition = yearTransition,
                            yearTransitionGeometry = transitionGeometry,
                            onMode = { mode = it },
                            onPageDate = {
                                if (yearTransition.stage == YearStage.MONTH) dateSelection = CalendarDateSelection(it)
                            },
                            onSelectDate = { date ->
                                if (date != selectedDate) {
                                    dateSelection = CalendarDateSelection(date, animateOutline = date != today)
                                } else {
                                    dayDetails.accept(date)
                                }
                            },
                            summaries = ledger.dailyTotals,
                            dailyBudgets = dailyBudgets,
                            showBudgetDates = showBudgetDates,
                            showBudgetCard = showBudgetCard,
                            budgetLoaded = loadedLedger?.first?.contains(selectedDate) == true,
                            lunar = lunar,
                            monthly = ledger.monthlyTotals[month] ?: RecordCalendarTotals(),
                            filter = filter,
                            hideOvertime = hideOvertime,
                            onFilter = ::changeFilter,
                            renewalItems = renewalItems,
                            bills = dayBills,
                            assets = assetsById,
                            bottomClearance = bottomClearance,
                            calendarBackground = calendarBackground,
                            drawerBackground = drawerBackground,
                            summaryBackground = summaryBackground,
                            openBill = { openBill.accept(it) },
                            billActions = { billActions.accept(it) }
                        )
                        Box(Modifier.fillMaxSize()) {
                            if (stage != YearStage.MONTH) {
                                RecordYearOverview(
                                    modifier = Modifier.fillMaxSize(),
                                    contentPadding = yearContentPadding,
                                    transition = yearTransition,
                                    geometry = transitionGeometry,
                                    today = today,
                                    dataRevision = yearDataRevision,
                                    onMonthSelected = { closeYear(it) }
                                )
                            }
                        }
                        Box(
                            Modifier.fillMaxWidth()
                                .padding(top = MiuixModuleContentTopSpacing)
                                .graphicsLayer { alpha = yearTransition.monthTitleAlpha }
                                .then(if (stage == YearStage.MONTH) Modifier else Modifier.clearAndSetSemantics { })
                        ) {
                            CalendarWeekHeader()
                        }
                    }
                ) { measurables, bounds ->
                    val weekHeader = measurables[4].measure(bounds.copy(minHeight = 0))
                    if (weekHeaderHeightPx != weekHeader.height) weekHeaderHeightPx = weekHeader.height
                    val weekHeaderBackdrop = measurables[0].measure(
                        bounds.copy(minHeight = weekHeader.height, maxHeight = weekHeader.height)
                    )
                    val yearBackdrop = measurables[1].measure(bounds)
                    val calendarHeight = (bounds.maxHeight - weekHeader.height).coerceAtLeast(0)
                    val calendar = measurables[2].measure(
                        bounds.copy(minHeight = calendarHeight, maxHeight = calendarHeight)
                    )
                    val yearOverview = measurables[3].measure(bounds)
                    layout(bounds.maxWidth, bounds.maxHeight) {
                        weekHeaderBackdrop.placeRelative(0, 0)
                        yearBackdrop.placeRelative(0, 0)
                        calendar.placeRelative(0, weekHeader.height)
                        yearOverview.placeRelative(0, 0)
                        weekHeader.placeRelative(0, 0)
                    }
                }
            }
        }
    }
}

private val recordLunarCache = java.util.concurrent.ConcurrentHashMap<LocalDate, String>()

private fun snapshotRecordLunar(firstDay: LocalDate, endDay: LocalDate): Map<LocalDate, String> {
    if (recordLunarCache.isEmpty()) return emptyMap()
    return buildMap {
        var d = firstDay
        while (d < endDay) {
            recordLunarCache[d]?.let { put(d, it) }
            d = d.plusDays(1)
        }
    }
}

private fun resolveRecordLunarRange(firstDay: LocalDate, endDay: LocalDate): Map<LocalDate, String> {
    return buildMap {
        var d = firstDay
        while (d < endDay) {
            val text = recordLunarCache[d] ?: CalendarMonthPagerAdapter.getLunarText(d).also {
                recordLunarCache[d] = it
            }
            put(d, text)
            d = d.plusDays(1)
        }
    }
}

private fun Modifier.blockCalendarInput(): Modifier = clearAndSetSemantics { }
    .pointerInput(Unit) {
        awaitPointerEventScope {
            while (true) {
                awaitPointerEvent(PointerEventPass.Initial).changes.forEach { it.consume() }
            }
        }
    }

@Stable
class MiuixRecordTabState(context: Context) {
    private val prefs = context.getSharedPreferences("app_prefs", Context.MODE_PRIVATE)
    var today by mutableStateOf(LocalDate.now())
    internal var dateSelection by mutableStateOf(CalendarDateSelection(today))
    internal var mode by mutableStateOf(CalendarMode.MONTH)
    internal val yearTransition = RecordYearTransition(YearMonth.from(dateSelection.date), null)
    var filter by mutableIntStateOf(resolveDefaultFilter(context, prefs))
    var hideOvertime by mutableStateOf(ThemeConfig.isHideOvertimeEnabled(context))
    var showSettings by mutableStateOf(!prefs.getBoolean("minimalist_mode", false))
    var aaTakeoverLedgerId by mutableLongStateOf(AaQuickRecordHelper.getTakeoverLedgerId(context))
    var renewalItems by mutableStateOf(AssistantConfig(context).renewalList.toList())
    var budgetRevision by mutableIntStateOf(0)
    var yearDataRevision by mutableIntStateOf(0)

    fun refresh(context: Context) {
        today = LocalDate.now()
        hideOvertime = ThemeConfig.isHideOvertimeEnabled(context)
        if (hideOvertime && filter in 3..4) filter = 0
        showSettings = !prefs.getBoolean("minimalist_mode", false)
        aaTakeoverLedgerId = AaQuickRecordHelper.getTakeoverLedgerId(context)
        renewalItems = AssistantConfig(context).renewalList.toList()
        budgetRevision++
        invalidateRecordYearMonthsCache()
        yearDataRevision++
    }

    private fun resolveDefaultFilter(context: Context, prefs: SharedPreferences): Int {
        val m = prefs.getInt("default_record_mode", 0)
        if (ThemeConfig.isHideOvertimeEnabled(context) && m in 3..4) return 0
        return if (m in 3..4) prefs.getInt("overtime_display_mode", 3) else m
    }
}

@Composable
fun MiuixRecordTabScreen(
    viewModel: FinanceViewModel,
    state: MiuixRecordTabState,
    bottomClearance: Dp,
    refreshTick: Int
) {
    val context = LocalContext.current
    val hostView = LocalView.current
    val activity = context as? Activity
    val prefs = remember(context) { context.getSharedPreferences("app_prefs", Context.MODE_PRIVATE) }

    LaunchedEffect(refreshTick) {
        state.refresh(context)
    }

    var deletingTransfer by remember { mutableStateOf<Transaction?>(null) }
    var actionBill by remember { mutableStateOf<Transaction?>(null) }

    val openQuickRecord: (View) -> Unit = { v ->
        HapticUtils.tap(v)
        val quickMode = prefs.getInt("quick_record_mode", 0)
        when (quickMode) {
            1 -> MiuixRecordEditorActivity.startForNew(context, LocalDate.now())
            2 -> {
                if (AiConfig.load(context).isEnabledAndReady) {
                    context.startActivity(Intent(context, AiChatActivity::class.java))
                } else {
                    Toast.makeText(context, "请先在设置中启用 AI 记账，并至少填写 Base URL、API Key、文本模型。", Toast.LENGTH_LONG).show()
                }
            }
            else -> MiuixDateDetailActivity.start(context, LocalDate.now())
        }
    }

    val openQuickAi: () -> Boolean = {
        if (AiConfig.load(context).isEnabledAndReady) {
            HapticUtils.longPress(hostView)
            context.startActivity(Intent(context, AiChatActivity::class.java))
            true
        } else {
            Toast.makeText(context, "请先在设置中启用 AI 记账，并至少填写 Base URL、API Key、文本模型。", Toast.LENGTH_SHORT).show()
            false
        }
    }

    val openBill: (Transaction) -> Unit = { tx ->
        if (tx.type == 2 || tx.category == "资产互转") {
            deletingTransfer = tx
        } else {
            MiuixRecordEditorActivity.startForEdit(context, tx.id)
        }
    }

    val selectedDate = state.dateSelection.date
    val month = YearMonth.from(selectedDate)
    val stage = state.yearTransition.stage
    val lifecycleState by LocalLifecycleOwner.current.lifecycle.currentStateAsState()

    BackHandler(enabled = stage != YearStage.MONTH && lifecycleState == Lifecycle.State.RESUMED) {
        if (state.yearTransition.stage == YearStage.YEAR) {
            state.yearTransition.anchorMonth = selectedDate.monthValue
            state.mode = CalendarMode.MONTH
            state.yearTransition.stage = YearStage.LEAVING
        }
    }
    LaunchedEffect(stage) {
        if (stage != YearStage.ENTERING && stage != YearStage.LEAVING) return@LaunchedEffect
        withFrameNanos { }
        val entering = stage == YearStage.ENTERING
        state.yearTransition.animate(entering)
        state.yearTransition.stage = if (entering) YearStage.YEAR else YearStage.MONTH
    }

    val allLedgers by viewModel.allLedgers.observeAsState(emptyList())
    DisposableEffect(prefs) {
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
            if (key == null || key == AaQuickRecordHelper.KEY_TAKEOVER_LEDGER_ID) {
                state.aaTakeoverLedgerId = AaQuickRecordHelper.getTakeoverLedgerId(context)
            } else if (key == "is_budget_enabled" || key == "is_detailed_budget_enabled" ||
                key == "monthly_budget" || key.startsWith("budget_")
            ) {
                state.budgetRevision++
            }
        }
        prefs.registerOnSharedPreferenceChangeListener(listener)
        onDispose { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }

    val activeTakeoverAaLedger = remember(allLedgers, state.aaTakeoverLedgerId) {
        if (state.aaTakeoverLedgerId > 0L) {
            allLedgers.orEmpty().firstOrNull {
                it.id == state.aaTakeoverLedgerId && it.isAaMode && !it.isArchived
            }
        } else {
            null
        }
    }

    val dark = isMiuixDarkTheme(ThemeConfig.getMiuixColorMode(context))
    val colors = MiuixTheme.colorScheme
    val monet = ThemeConfig.getMiuixColorSource(context) != ThemeConfig.MIUIX_COLOR_SOURCE_DEFAULT
    val calendarBackground = if (monet) colors.surface else if (dark) Color.Black else Color.White
    val summaryBackground = if (monet || dark) colors.surfaceContainer else Color.White
    val drawerBackground = if (dark) Color.Black else colors.surface

    val zone = ZoneId.systemDefault()
    var anchorMonth by remember { mutableStateOf(month) }
    if (ChronoUnit.MONTHS.between(anchorMonth, month) !in -2L..2L) {
        anchorMonth = month
    }
    val firstDay = monthGridStart(anchorMonth.minusMonths(3))
    val endDay = monthGridStart(anchorMonth.plusMonths(3)).plusWeeks(monthRows(anchorMonth.plusMonths(3)).toLong())
    val source = remember(firstDay, endDay, zone) {
        viewModel.observeTransactionsInRange(
            firstDay.atStartOfDay(zone).toInstant().toEpochMilli(),
            endDay.atStartOfDay(zone).toInstant().toEpochMilli() - 1
        )
    }
    val transactions = key(source) { source.observeAsState().value }
    LaunchedEffect(transactions) {
        if (transactions != null) {
            invalidateRecordYearMonthsCache()
            state.yearDataRevision++
        }
    }
    val loadedLedger by produceState<Pair<ClosedRange<LocalDate>, RecordCalendarLedger>?>(
        null, transactions, firstDay, endDay, zone
    ) {
        if (transactions != null) {
            value = (firstDay..endDay.minusDays(1)) to withContext(Dispatchers.Default) {
                RecordCalendarLedger.from(transactions, zone)
            }
        }
    }
    val ledger = loadedLedger?.second ?: RecordCalendarLedger.Empty

    val budgetEnabled = remember(state.budgetRevision) { prefs.getBoolean("is_budget_enabled", false) }
    val showBudgetDates = remember(state.budgetRevision) {
        budgetEnabled && prefs.getBoolean(MonthlyBudget.KEY_RECORD_DATE_BACKGROUND, true)
    }
    val showBudgetCard = remember(state.budgetRevision) {
        budgetEnabled && prefs.getBoolean(MonthlyBudget.KEY_RECORD_CARD, true)
    }
    val monthlyBudgets = remember(firstDay, endDay, state.budgetRevision) {
        if (!showBudgetDates && !showBudgetCard) emptyMap() else {
            val lastMonth = YearMonth.from(endDay.minusDays(1))
            generateSequence(YearMonth.from(firstDay)) { it.plusMonths(1) }
                .takeWhile { it <= lastMonth }
                .associateWith { MonthlyBudget.resolve(context, it) }
        }
    }
    val dailyBudgets = remember(loadedLedger, monthlyBudgets) {
        if (monthlyBudgets.isEmpty()) emptyMap() else loadedLedger?.let { (dates, data) ->
            buildMap {
                generateSequence(dates.start) { it.plusDays(1) }.takeWhile { it <= dates.endInclusive }
                    .forEach { date ->
                        recordDayBudget(date, monthlyBudgets, data.dailyTotals[date])?.let { put(date, it) }
                    }
            }
        }.orEmpty()
    }
    val initialLunar = remember(firstDay, endDay) { snapshotRecordLunar(firstDay, endDay) }
    val lunar by produceState(initialLunar, firstDay, endDay) {
        value = withContext(Dispatchers.Default) { resolveRecordLunarRange(firstDay, endDay) }
    }
    val assets by viewModel.allAssets.observeAsState(emptyList())
    val assetsById = remember(assets) { assets.orEmpty().associateBy { it.id } }
    val dayBills = ledger.billsByDay[selectedDate].orEmpty()
    val density = LocalDensity.current

    Column(modifier = Modifier.fillMaxSize().background(drawerBackground)) {
        val title = if (month.year == state.today.year) "${month.monthValue}月" else "${month.year}/${month.monthValue}"
        val relativeDate = relativeCalendarDateLabel(state.today, selectedDate)
        Box(
            Modifier.fillMaxWidth().background(calendarBackground)
        ) {
            Row(
                Modifier.fillMaxWidth()
                    .statusBarsPadding()
                    .height(MiuixModuleTopBarHeight)
                    .offset(y = MiuixModuleTopBarContentOffset)
                    .padding(start = MiuixModuleTitleStartPadding, end = MiuixTopBarActionEdgePadding),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(MiuixTopBarActionSpacing)
            ) {
                Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                    if (state.yearTransition.stage != YearStage.YEAR) {
                        Row(
                            Modifier.fillMaxWidth().graphicsLayer { alpha = state.yearTransition.monthTitleAlpha },
                            horizontalArrangement = Arrangement.spacedBy(3.dp)
                        ) {
                            Text(
                                title,
                                modifier = Modifier.alignByBaseline().clickable(
                                    enabled = state.yearTransition.stage == YearStage.MONTH,
                                    interactionSource = null,
                                    indication = null,
                                    onClickLabel = "打开年视图",
                                    onClick = {
                                        if (state.yearTransition.stage == YearStage.MONTH) {
                                            state.yearTransition.year = month.year
                                            state.yearTransition.anchorMonth = month.monthValue
                                            state.yearTransition.stage = YearStage.ENTERING
                                        }
                                    }
                                ),
                                color = colors.onSurface,
                                fontSize = (MIUIX_MODULE_TITLE_SIZE_SP + 2).sp,
                                fontWeight = FontWeight(MIUIX_MODULE_TITLE_WEIGHT),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            if (relativeDate != null) {
                                Text(
                                    relativeDate,
                                    modifier = Modifier.weight(1f, fill = false).alignByBaseline(),
                                    color = colors.onSurface,
                                    fontSize = 12.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                    if (state.yearTransition.stage != YearStage.MONTH) {
                        Text(
                            state.yearTransition.year.toString(),
                            modifier = Modifier.graphicsLayer { alpha = state.yearTransition.yearTitleAlpha },
                            color = colors.onSurface,
                            fontSize = (MIUIX_MODULE_TITLE_SIZE_SP + 2).sp,
                            fontWeight = FontWeight(MIUIX_MODULE_TITLE_WEIGHT),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                MiuixTopBarCircleButton(
                    imageVector = ImageVector.vectorResource(R.drawable.ic_miuix_jump_previous),
                    contentDescription = "跳转到日期",
                    onClick = {
                        if (state.yearTransition.stage != YearStage.ENTERING && state.yearTransition.stage != YearStage.LEAVING) {
                            HapticUtils.tap(hostView, HapticUtils.Scope.CALENDAR)
                            MiuixDatePickerHelper.showDatePicker(
                                activity ?: context,
                                selectedDate.year,
                                selectedDate.monthValue,
                                selectedDate.dayOfMonth
                            ) { y, m, d ->
                                state.dateSelection = CalendarDateSelection(LocalDate.of(y, m, d))
                                if (state.yearTransition.stage == YearStage.YEAR) {
                                    state.yearTransition.anchorMonth = state.dateSelection.date.monthValue
                                    state.mode = CalendarMode.MONTH
                                    state.yearTransition.stage = YearStage.LEAVING
                                }
                            }
                        }
                    }
                )
                if (activeTakeoverAaLedger != null) {
                    MiuixTopBarCircleButton(
                        symbol = MiuixIcons.Symbol.Community,
                        contentDescription = "进入AA账本「${activeTakeoverAaLedger.name}」",
                        onClick = {
                            HapticUtils.tap(hostView)
                            MiuixAaLedgerActivity.start(context, activeTakeoverAaLedger.id)
                        }
                    )
                }
                MiuixTopBarCircleButton(
                    symbol = MiuixIcons.Symbol.Add,
                    contentDescription = "记一笔",
                    onClick = { openQuickRecord(hostView) },
                    onLongClickLabel = "AI 记账",
                    onLongClick = { openQuickAi() }
                )
                if (state.showSettings) {
                    MiuixTopBarCircleButton(
                        symbol = MiuixIcons.Symbol.More,
                        contentDescription = "设置",
                        onClick = { context.startActivity(Intent(context, SettingsActivity::class.java)) }
                    )
                }
            }
        }

        BoxWithConstraints(
            Modifier.weight(1f).fillMaxWidth().background(drawerBackground).clipToBounds()
        ) {
            val yearContentPadding = PaddingValues(
                start = 12.dp,
                end = 12.dp,
                top = MiuixModuleContentTopSpacing,
                bottom = bottomClearance
            )
            val defaultWeekHeaderHeightPx = with(density) { (MiuixModuleContentTopSpacing + 32.dp).roundToPx() }
            var weekHeaderHeightPx by remember(defaultWeekHeaderHeightPx) {
                mutableIntStateOf(defaultWeekHeaderHeightPx)
            }
            val transitionGeometry = with(density) {
                yearTransitionGeometry(
                    contentWidth = constraints.maxWidth.toFloat(),
                    contentHeight = constraints.maxHeight.toFloat(),
                    weekHeaderHeight = weekHeaderHeightPx.toFloat(),
                    yearPaddingLeft = 12.dp.toPx(),
                    yearPaddingRight = 12.dp.toPx(),
                    yearPaddingTop = MiuixModuleContentTopSpacing.toPx(),
                    yearPaddingBottom = bottomClearance.toPx(),
                    tileHorizontalPadding = 10.dp.toPx(),
                    monthHorizontalPadding = 16.dp.toPx(),
                    anchorMonth = state.yearTransition.anchorMonth,
                )
            }
            Layout(
                modifier = Modifier.fillMaxSize(),
                content = {
                    Box(Modifier.fillMaxWidth().background(calendarBackground)) {}
                    Box(Modifier.fillMaxSize().graphicsLayer { alpha = state.yearTransition.yearAlpha }) {
                        if (stage != YearStage.MONTH) {
                            Box(Modifier.matchParentSize().background(calendarBackground))
                        }
                    }
                    ThreeStateCalendar(
                        modifier = Modifier.fillMaxSize()
                            .then(if (stage == YearStage.MONTH) Modifier else Modifier.blockCalendarInput()),
                        selection = state.dateSelection,
                        today = state.today,
                        mode = state.mode,
                        yearTransition = state.yearTransition,
                        yearTransitionGeometry = transitionGeometry,
                        onMode = { state.mode = it },
                        onPageDate = {
                            if (state.yearTransition.stage == YearStage.MONTH) {
                                state.dateSelection = CalendarDateSelection(it)
                            }
                        },
                        onSelectDate = { date ->
                            if (date != selectedDate) {
                                state.dateSelection = CalendarDateSelection(date, animateOutline = date != state.today)
                            } else if (date != state.today) {
                                MiuixDateDetailActivity.start(context, date)
                            }
                        },
                        summaries = ledger.dailyTotals,
                        dailyBudgets = dailyBudgets,
                        showBudgetDates = showBudgetDates,
                        showBudgetCard = showBudgetCard,
                        budgetLoaded = loadedLedger?.first?.contains(selectedDate) == true,
                        lunar = lunar,
                        monthly = ledger.monthlyTotals[month] ?: RecordCalendarTotals(),
                        filter = state.filter,
                        hideOvertime = state.hideOvertime,
                        onFilter = { value ->
                            if (!(value == 3 && state.hideOvertime)) {
                                if (value != 3) {
                                    state.filter = value
                                } else {
                                    val next = when (state.filter) {
                                        3 -> 4
                                        4 -> 3
                                        else -> prefs.getInt("overtime_display_mode", 3)
                                    }
                                    if (state.filter in 3..4) prefs.edit().putInt("overtime_display_mode", next).apply()
                                    state.filter = next
                                }
                            }
                        },
                        renewalItems = state.renewalItems,
                        bills = dayBills,
                        assets = assetsById,
                        bottomClearance = bottomClearance,
                        calendarBackground = calendarBackground,
                        drawerBackground = drawerBackground,
                        summaryBackground = summaryBackground,
                        openBill = openBill,
                        billActions = { actionBill = it }
                    )
                    Box(Modifier.fillMaxSize()) {
                        if (stage != YearStage.MONTH) {
                            RecordYearOverview(
                                modifier = Modifier.fillMaxSize(),
                                contentPadding = yearContentPadding,
                                transition = state.yearTransition,
                                geometry = transitionGeometry,
                                today = state.today,
                                dataRevision = state.yearDataRevision,
                                onMonthSelected = { ym ->
                                    if (state.yearTransition.stage == YearStage.YEAR) {
                                        val target = ym.atDay(selectedDate.dayOfMonth.coerceAtMost(ym.lengthOfMonth()))
                                        state.dateSelection = CalendarDateSelection(target)
                                        state.yearTransition.anchorMonth = target.monthValue
                                        state.mode = CalendarMode.MONTH
                                        state.yearTransition.stage = YearStage.LEAVING
                                    }
                                }
                            )
                        }
                    }
                    Box(
                        Modifier.fillMaxWidth()
                            .padding(top = MiuixModuleContentTopSpacing)
                            .graphicsLayer { alpha = state.yearTransition.monthTitleAlpha }
                            .then(if (stage == YearStage.MONTH) Modifier else Modifier.clearAndSetSemantics { })
                    ) {
                        CalendarWeekHeader()
                    }
                }
            ) { measurables, bounds ->
                val weekHeader = measurables[4].measure(bounds.copy(minHeight = 0))
                if (weekHeaderHeightPx != weekHeader.height) weekHeaderHeightPx = weekHeader.height
                val weekHeaderBackdrop = measurables[0].measure(
                    bounds.copy(minHeight = weekHeader.height, maxHeight = weekHeader.height)
                )
                val yearBackdrop = measurables[1].measure(bounds)
                val calendarHeight = (bounds.maxHeight - weekHeader.height).coerceAtLeast(0)
                val calendar = measurables[2].measure(
                    bounds.copy(minHeight = calendarHeight, maxHeight = calendarHeight)
                )
                val yearOverview = measurables[3].measure(bounds)
                layout(bounds.maxWidth, bounds.maxHeight) {
                    weekHeaderBackdrop.placeRelative(0, 0)
                    yearBackdrop.placeRelative(0, 0)
                    calendar.placeRelative(0, weekHeader.height)
                    yearOverview.placeRelative(0, 0)
                    weekHeader.placeRelative(0, 0)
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

    actionBill?.let { tx ->
        val transfer = tx.type == 2 || tx.category == "资产互转"
        WindowDialog(
            show = true,
            title = if (transfer) "转账操作" else "账单操作",
            onDismissRequest = { actionBill = null }
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                TextButton(
                    text = if (transfer) "删除转账" else "编辑账单",
                    colors = ButtonDefaults.textButtonColorsPrimary(),
                    onClick = {
                        actionBill = null
                        openBill(tx)
                    },
                    modifier = Modifier.fillMaxWidth()
                )
                TextButton(
                    text = "查看当日明细",
                    onClick = {
                        actionBill = null
                        val d = Instant.ofEpochMilli(tx.date).atZone(ZoneId.systemDefault()).toLocalDate()
                        MiuixDateDetailActivity.start(context, d)
                    },
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
    }
}

