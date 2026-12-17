package com.example.budgetapp.miuix

import androidx.appcompat.app.AppCompatActivity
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.budgetapp.database.AppDatabase
import com.example.budgetapp.util.HapticUtils
import com.example.budgetapp.util.LedgerManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme
import java.time.LocalDate
import java.time.LocalTime
import java.time.YearMonth
import java.time.ZoneId
import java.util.function.BiConsumer

object MiuixYearCalendarEntry {
    @JvmStatic
    fun attach(
        activity: AppCompatActivity,
        initialYear: Int,
        onMonthSelected: BiConsumer<Int, Int>
    ) {
        val composeView = ComposeView(activity).apply {
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
            setContent {
                BudgetMiuixTheme {
                    MiuixYearCalendarScreen(
                        initialYear = initialYear,
                        onBack = { activity.finish() },
                        onMonthSelected = { y, m -> onMonthSelected.accept(y, m) }
                    )
                }
            }
        }
        activity.setContentView(composeView)
    }
}

private const val YEAR_PAGER_CENTER = 5000
private const val YEAR_PAGER_TOTAL = 10000

@Composable
private fun MiuixYearCalendarScreen(
    initialYear: Int,
    onBack: () -> Unit,
    onMonthSelected: (Int, Int) -> Unit
) {
    val context = LocalContext.current
    val pagerState = rememberPagerState(
        initialPage = YEAR_PAGER_CENTER,
        pageCount = { YEAR_PAGER_TOTAL }
    )
    val currentYear = initialYear + (pagerState.currentPage - YEAR_PAGER_CENTER)
    val yearMonthsCache = remember { mutableStateMapOf<Int, Set<Int>>() }

    LaunchedEffect(currentYear) {
        val offsets = listOf(0, -1, 1)
        for (offset in offsets) {
            val targetYear = currentYear + offset
            if (!yearMonthsCache.containsKey(targetYear)) {
                val months = withContext(Dispatchers.IO) {
                    runCatching {
                        val zone = ZoneId.systemDefault()
                        val start = LocalDate.of(targetYear, 1, 1).atStartOfDay(zone).toInstant().toEpochMilli()
                        val end = LocalDate.of(targetYear, 12, 31).atTime(LocalTime.MAX).atZone(zone).toInstant().toEpochMilli()
                        val ledgerId = LedgerManager.getEffectiveLedgerId(context.applicationContext)
                        AppDatabase.getDatabase(context.applicationContext)
                            .transactionDao()
                            .getMonthsWithDataByLedgerSync(start, end, ledgerId)
                            .orEmpty()
                            .toSet()
                    }.getOrDefault(emptySet())
                }
                yearMonthsCache[targetYear] = months
            }
        }
    }

    MiuixAdaptiveScaffold(
        title = "$currentYear",
        onBack = onBack
    ) { contentPadding, _ ->
        HorizontalPager(
            state = pagerState,
            beyondViewportPageCount = 1,
            modifier = Modifier.fillMaxSize()
        ) { page ->
            val pageYear = initialYear + (page - YEAR_PAGER_CENTER)
            val monthsWithData = yearMonthsCache[pageYear].orEmpty()
            YearMonthsGridPage(
                year = pageYear,
                monthsWithData = monthsWithData,
                contentPadding = contentPadding,
                onMonthClick = { month -> onMonthSelected(pageYear, month) }
            )
        }
    }
}

@Composable
private fun YearMonthsGridPage(
    year: Int,
    monthsWithData: Set<Int>,
    contentPadding: PaddingValues,
    onMonthClick: (Int) -> Unit
) {
    val today = remember { LocalDate.now() }
    val hostView = LocalView.current
    val rows = remember { (1..12).chunked(3) }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .navigationBarsPadding(),
        contentPadding = PaddingValues(
            start = 14.dp,
            end = 14.dp,
            top = contentPadding.calculateTopPadding() + 8.dp,
            bottom = contentPadding.calculateBottomPadding() + 20.dp
        ),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        items(rows.size, key = { rows[it].first() }) { rowIndex ->
            val rowMonths = rows[rowIndex]
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                rowMonths.forEach { month ->
                    val hasData = monthsWithData.contains(month)
                    Card(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(16.dp))
                            .clickable {
                                HapticUtils.tap(hostView)
                                onMonthClick(month)
                            },
                        cornerRadius = 16.dp
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 10.dp, vertical = 10.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = "${month}月",
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = if (year == today.year && month == today.monthValue) {
                                        MiuixTheme.colorScheme.primary
                                    } else {
                                        MiuixTheme.colorScheme.onSurface
                                    }
                                )
                                if (hasData) {
                                    Box(
                                        modifier = Modifier
                                            .size(6.dp)
                                            .clip(CircleShape)
                                            .background(MiuixTheme.colorScheme.primary)
                                    )
                                }
                            }
                            MiniMonthGrid(year = year, month = month, today = today)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MiniMonthGrid(
    year: Int,
    month: Int,
    today: LocalDate
) {
    val ym = remember(year, month) { YearMonth.of(year, month) }
    val leading = remember(ym) { ym.atDay(1).dayOfWeek.value - 1 }
    val days = remember(ym) { ym.lengthOfMonth() }
    val totalCells = remember(leading, days) { ((leading + days + 6) / 7) * 7 }

    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        for (rowStart in 0 until totalCells step 7) {
            Row(modifier = Modifier.fillMaxWidth()) {
                for (col in 0 until 7) {
                    val idx = rowStart + col
                    val dayNum = idx - leading + 1
                    val valid = dayNum in 1..days
                    val isToday = valid && year == today.year && month == today.monthValue && dayNum == today.dayOfMonth
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(14.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        if (valid) {
                            Text(
                                text = dayNum.toString(),
                                fontSize = 8.5.sp,
                                textAlign = TextAlign.Center,
                                fontWeight = if (isToday) FontWeight.Bold else FontWeight.Normal,
                                color = if (isToday) {
                                    MiuixTheme.colorScheme.primary
                                } else {
                                    MiuixTheme.colorScheme.onSurfaceVariantSummary
                                }
                            )
                        }
                    }
                }
            }
        }
    }
}
