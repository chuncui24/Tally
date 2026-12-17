package com.example.budgetapp.miuix

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.livedata.observeAsState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.budgetapp.assets.AssetSnapshotManager
import com.example.budgetapp.database.AppDatabase
import com.example.budgetapp.database.AssetSnapshotSummary
import com.example.budgetapp.util.ThemeConfig
import top.yukonga.miuix.kmp.basic.HorizontalDivider
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme
import java.util.Locale
import kotlin.math.abs
import kotlin.math.max

/**
 * 资产真实快照与净资产趋势页。
 *
 * 页面只读取 asset_snapshots 的日汇总，不修改资产余额，不推算历史，也不跨币种折算。
 */
class MiuixAssetTrendActivity : ComponentActivity() {
    companion object {
        @JvmStatic
        fun start(context: Context) {
            context.startActivity(Intent(context, MiuixAssetTrendActivity::class.java))
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        MiuixViewStyler.applySystemBars(this)
        setContent {
            MiuixAssetTrendScreen(onBack = { finish() })
        }
    }

    override fun onResume() {
        super.onResume()
        // 自动采样内部有 in-flight 与 15 分钟/跨日节流；不会阻塞页面，也不会因失败弹错。
        AssetSnapshotManager.captureIfDue(this)
    }
}

@Composable
private fun MiuixAssetTrendScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val appContext = remember(context) { context.applicationContext }
    val prefs = remember(appContext) {
        appContext.getSharedPreferences(AssetSnapshotManager.PREFS_NAME, Context.MODE_PRIVATE)
    }
    val preferredCurrency = remember(prefs) {
        prefs.getString("default_currency_symbol", "¥")?.takeIf { it.isNotBlank() } ?: "¥"
    }
    val database = remember(appContext) { AppDatabase.getDatabase(appContext) }
    val summariesLiveData = remember(database) { database.assetSnapshotDao().getSummariesLive() }
    val summaries by summariesLiveData.observeAsState(emptyList())

    var selectedCurrency by remember { mutableStateOf<String?>(null) }
    var capturing by remember { mutableStateOf(false) }

    // 只在进入页面时触发一次；LiveData/币种切换不会重启该 effect，自动采样另有 manager 节流。
    LaunchedEffect(appContext) {
        AssetSnapshotManager.captureIfDue(appContext)
    }

    val groupedSummaries = remember(summaries) {
        summaries
            .groupBy { currencyKey(it.currencySymbol) }
            .mapValues { (_, points) -> points.sortedBy { it.snapshotDay.orEmpty() } }
    }
    val currencies = remember(groupedSummaries, preferredCurrency) {
        val keys = groupedSummaries.keys.toList()
        if (keys.contains(preferredCurrency)) {
            listOf(preferredCurrency) + keys.filterNot { it == preferredCurrency }
        } else {
            keys
        }
    }
    val activeCurrency = selectedCurrency?.takeIf { groupedSummaries.containsKey(it) }
        ?: preferredCurrency.takeIf { groupedSummaries.containsKey(it) }
        ?: currencies.firstOrNull()
    val activePoints = activeCurrency?.let { groupedSummaries[it] }.orEmpty()

    MiuixAdaptiveScaffold(
        title = "净资产趋势",
        onBack = onBack
    ) { paddingValues, listState ->
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                start = 12.dp,
                end = 12.dp,
                top = paddingValues.calculateTopPadding() + 10.dp,
                bottom = paddingValues.calculateBottomPadding() + 28.dp
            ),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (activeCurrency == null || activePoints.isEmpty()) {
                item {
                    EmptyTrendCard()
                }
                item {
                    CaptureActionCard(
                        capturing = capturing,
                        onCapture = {
                            if (!capturing) {
                                capturing = true
                                AssetSnapshotManager.captureNow(
                                    appContext,
                                    AssetSnapshotManager.SOURCE_MANUAL
                                ) { result ->
                                    capturing = false
                                    val message = if (result.success) {
                                        if (result.accountCount > 0) {
                                            "已记录今日快照（${result.accountCount} 个账户）"
                                        } else {
                                            "已更新今日快照：当前没有资产账户"
                                        }
                                    } else {
                                        "记录今日快照失败，请稍后重试"
                                    }
                                    Toast.makeText(appContext, message, Toast.LENGTH_SHORT).show()
                                }
                            }
                        }
                    )
                }
            } else {
                item {
                    TrendSummaryCard(points = activePoints, currency = activeCurrency)
                }
                item {
                    CurrencySwitcherCard(
                        currencies = currencies,
                        selectedCurrency = activeCurrency,
                        onSelect = { selectedCurrency = it }
                    )
                }
                item {
                    CaptureActionCard(
                        capturing = capturing,
                        onCapture = {
                            if (!capturing) {
                                capturing = true
                                AssetSnapshotManager.captureNow(
                                    appContext,
                                    AssetSnapshotManager.SOURCE_MANUAL
                                ) { result ->
                                    capturing = false
                                    val message = if (result.success) {
                                        if (result.accountCount > 0) {
                                            "已记录今日快照（${result.accountCount} 个账户）"
                                        } else {
                                            "已更新今日快照：当前没有资产账户"
                                        }
                                    } else {
                                        "记录今日快照失败，请稍后重试"
                                    }
                                    Toast.makeText(appContext, message, Toast.LENGTH_SHORT).show()
                                }
                            }
                        }
                    )
                }
                item {
                    TrendChartCard(points = activePoints, currency = activeCurrency)
                }
                item {
                    Text(
                        text = "每日快照",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        modifier = Modifier.padding(start = 4.dp, top = 4.dp)
                    )
                }
                itemsIndexed(activePoints.asReversed()) { index, point ->
                    SnapshotDayCard(
                        point = point,
                        currency = activeCurrency,
                        isLatest = index == 0
                    )
                }
            }
            item {
                Text(
                    text = "数据仅保存在本机；同一账户每天只保留一份当日快照，不做汇率折算。",
                    fontSize = 11.5.sp,
                    lineHeight = 17.sp,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp)
                )
            }
        }
    }
}

@Composable
private fun TrendSummaryCard(points: List<AssetSnapshotSummary>, currency: String) {
    val first = points.firstOrNull() ?: return
    val latest = points.lastOrNull() ?: return
    val context = LocalContext.current
    val isDark = ThemeConfig.isMiuixEffectiveDark(context)
    val positiveColor = if (isDark) FinanceColors.RedDark else FinanceColors.RedLight
    val negativeColor = if (isDark) FinanceColors.GreenDark else FinanceColors.GreenLight
    val mutedColor = MiuixTheme.colorScheme.onSurfaceVariantSummary
    val firstNetWorth = safeAmount(first.netWorth)
    val latestNetWorth = safeAmount(latest.netWorth)
    val delta = latestNetWorth - firstNetWorth
    val deltaColor = when {
        delta > 0.004999 -> positiveColor
        delta < -0.004999 -> negativeColor
        else -> mutedColor
    }
    val firstDay = dayLabel(first.snapshotDay)
    val lastDay = dayLabel(latest.snapshotDay)

    MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text = "最新净资产",
                fontSize = 12.5.sp,
                color = mutedColor
            )
            Text(
                text = formatAmount(currency, latestNetWorth),
                fontSize = 30.sp,
                fontWeight = FontWeight.Bold,
                color = MiuixTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                MetricColumn(
                    label = "最新总资产",
                    value = formatAmount(currency, safeAmount(latest.totalAssets)),
                    modifier = Modifier.weight(1f)
                )
                MetricColumn(
                    label = "最新总负债",
                    value = formatAmount(currency, safeAmount(latest.totalLiabilities)),
                    modifier = Modifier.weight(1f)
                )
            }
            HorizontalDivider(
                thickness = 0.5.dp,
                color = MiuixTheme.colorScheme.onSurface.copy(alpha = 0.08f)
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "快照数量",
                    fontSize = 12.sp,
                    color = mutedColor
                )
                Text(
                    text = "${points.size} 天",
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = MiuixTheme.colorScheme.onSurface
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "记录区间",
                    fontSize = 12.sp,
                    color = mutedColor
                )
                Text(
                    text = if (firstDay == lastDay) firstDay else "$firstDay ~ $lastDay",
                    fontSize = 12.5.sp,
                    color = MiuixTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.End,
                    modifier = Modifier
                        .weight(1f)
                        .padding(start = 12.dp)
                )
            }
            Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(
                    text = "首末变化",
                    fontSize = 12.sp,
                    color = mutedColor
                )
                Text(
                    text = buildChangeText(currency, delta, firstNetWorth, points.size),
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = deltaColor
                )
            }
        }
    }
}

@Composable
private fun MetricColumn(label: String, value: String, modifier: Modifier = Modifier) {
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Text(
            text = label,
            fontSize = 11.5.sp,
            color = MiuixTheme.colorScheme.onSurfaceVariantSummary
        )
        Text(
            text = value,
            fontSize = 14.5.sp,
            fontWeight = FontWeight.SemiBold,
            color = MiuixTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun CurrencySwitcherCard(
    currencies: List<String>,
    selectedCurrency: String,
    onSelect: (String) -> Unit
) {
    MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "币种",
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium,
                    color = MiuixTheme.colorScheme.onSurface
                )
                Text(
                    text = "按原币种独立统计",
                    fontSize = 11.5.sp,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .weight(1f)
                        .padding(start = 12.dp),
                    textAlign = TextAlign.End
                )
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                currencies.forEach { symbol ->
                    CurrencyChip(
                        symbol = symbol,
                        selected = symbol == selectedCurrency,
                        onClick = { onSelect(symbol) }
                    )
                }
            }
        }
    }
}

@Composable
private fun CurrencyChip(
    symbol: String,
    selected: Boolean,
    onClick: () -> Unit
) {
    Text(
        text = symbol,
        fontSize = 13.sp,
        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
        color = if (selected) MiuixTheme.colorScheme.primary else MiuixTheme.colorScheme.onSurface,
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(
                if (selected) MiuixTheme.colorScheme.primary.copy(alpha = 0.15f)
                else MiuixTheme.colorScheme.onSurface.copy(alpha = 0.06f)
            )
            .selectable(
                selected = selected,
                role = Role.RadioButton,
                onClick = onClick
            )
            .padding(horizontal = 14.dp, vertical = 8.dp)
    )
}

@Composable
private fun CaptureActionCard(
    capturing: Boolean,
    onCapture: () -> Unit
) {
    MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            MiuixGlassTextButton(
                text = if (capturing) "正在记录…" else "记录今日快照",
                onClick = { if (!capturing) onCapture() },
                primary = true,
                modifier = Modifier.fillMaxWidth()
            )
            Text(
                text = "只读取当前账户余额并写入今天的真实快照，不会改动账户余额；同一天重复记录只更新今日。",
                fontSize = 11.5.sp,
                lineHeight = 17.sp,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                modifier = Modifier.padding(horizontal = 2.dp)
            )
        }
    }
}

@Composable
private fun EmptyTrendCard() {
    MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 32.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = "还没有资产快照",
                fontSize = 17.sp,
                fontWeight = FontWeight.SemiBold,
                color = MiuixTheme.colorScheme.onSurface,
                textAlign = TextAlign.Center
            )
            Text(
                text = "从今天开始记录真实快照，历史不会被推算或篡改",
                fontSize = 13.sp,
                lineHeight = 19.sp,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                textAlign = TextAlign.Center
            )
        }
    }
}

@Composable
private fun TrendChartCard(points: List<AssetSnapshotSummary>, currency: String) {
    val first = points.firstOrNull()
    val last = points.lastOrNull()
    val chartDescription = remember(points, currency) {
        if (first == null || last == null) {
            "净资产趋势暂无数据"
        } else {
            "${currency}净资产趋势，共${points.size}个快照日，从${dayLabel(first.snapshotDay)}的" +
                "${formatAmount(currency, safeAmount(first.netWorth))}到${dayLabel(last.snapshotDay)}的" +
                formatAmount(currency, safeAmount(last.netWorth))
        }
    }

    MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "净资产走势",
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = MiuixTheme.colorScheme.onSurface
                )
                Text(
                    text = currency,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium,
                    color = MiuixTheme.colorScheme.primary
                )
            }
            AssetTrendChart(
                points = points,
                currency = currency,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(252.dp)
                    .semantics { contentDescription = chartDescription }
            )
            Text(
                text = "每个点代表一天的真实快照；共 ${points.size} 天。",
                fontSize = 11.5.sp,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary
            )
        }
    }
}

@Composable
private fun AssetTrendChart(
    points: List<AssetSnapshotSummary>,
    currency: String,
    modifier: Modifier = Modifier
) {
    val textMeasurer = rememberTextMeasurer(cacheSize = 64)
    val primary = MiuixTheme.colorScheme.primary
    val axisColor = MiuixTheme.colorScheme.onSurfaceVariantSummary
    val gridColor = MiuixTheme.colorScheme.onSurface.copy(alpha = 0.10f)
    val lineValues = remember(points) { points.map { safeAmount(it.netWorth) } }
    val dayLabels = remember(points) { points.map { dayLabel(it.snapshotDay) } }

    Canvas(modifier = modifier) {
        if (lineValues.isEmpty()) return@Canvas

        val axis = chartAxisBounds(lineValues.minOrNull() ?: 0.0, lineValues.maxOrNull() ?: 0.0)
        val low = axis.first
        val high = axis.second
        val range = (high - low).takeIf { it > 1e-9 } ?: 1.0
        val tickStyle = TextStyle(
            fontSize = 10.5.sp,
            color = axisColor,
            fontWeight = FontWeight.Medium
        )
        val tickValues = listOf(high, (high + low) / 2.0, low)
        val tickLayouts = tickValues.map { textMeasurer.measure(formatAxisAmount(currency, it), tickStyle) }
        val maxLabelWidth = tickLayouts.maxOfOrNull { it.size.width }?.toFloat() ?: 0f

        val plotLeft = max(maxLabelWidth + 10.dp.toPx(), 12.dp.toPx())
            .coerceAtMost(size.width * 0.55f)
        val plotRight = (size.width - 10.dp.toPx()).coerceAtLeast(plotLeft + 1f)
        val plotTop = 18.dp.toPx()
        val plotBottom = (size.height - 28.dp.toPx()).coerceAtLeast(plotTop + 1f)
        val plotWidth = plotRight - plotLeft
        val plotHeight = plotBottom - plotTop

        fun xFor(index: Int): Float {
            if (lineValues.size <= 1) return plotLeft + plotWidth / 2f
            return plotLeft + plotWidth * index.toFloat() / (lineValues.size - 1).toFloat()
        }

        fun yFor(value: Double): Float {
            val fraction = ((value - low) / range).toFloat().coerceIn(0f, 1f)
            return plotBottom - fraction * plotHeight
        }

        tickLayouts.forEachIndexed { index, layout ->
            val y = yFor(tickValues[index])
            drawLine(
                color = gridColor,
                start = Offset(plotLeft, y),
                end = Offset(plotRight, y),
                strokeWidth = 1.dp.toPx()
            )
            val labelX = (plotLeft - 6.dp.toPx() - layout.size.width).coerceAtLeast(0f)
            val labelY = (y - layout.size.height / 2f)
                .coerceIn(0f, (size.height - layout.size.height).coerceAtLeast(0f))
            drawText(layout, axisColor, topLeft = Offset(labelX, labelY))
        }

        if (lineValues.size > 1) {
            val path = Path()
            lineValues.forEachIndexed { index, value ->
                val x = xFor(index)
                val y = yFor(value)
                if (index == 0) path.moveTo(x, y) else path.lineTo(x, y)
            }
            drawPath(
                path = path,
                color = primary,
                style = Stroke(
                    width = 2.4.dp.toPx(),
                    cap = StrokeCap.Round,
                    join = StrokeJoin.Round
                )
            )
        }

        val smallDotRadius = if (lineValues.size > 40) 2.dp.toPx() else 3.dp.toPx()
        lineValues.forEachIndexed { index, value ->
            val center = Offset(xFor(index), yFor(value))
            if (index == lineValues.lastIndex) {
                drawCircle(color = primary.copy(alpha = 0.18f), radius = 8.dp.toPx(), center = center)
                drawCircle(color = primary, radius = 4.2.dp.toPx(), center = center)
            } else {
                drawCircle(color = primary.copy(alpha = 0.82f), radius = smallDotRadius, center = center)
            }
        }

        val dateStyle = TextStyle(
            fontSize = 10.5.sp,
            color = axisColor,
            fontWeight = FontWeight.Normal
        )
        val dateGap = 7.dp.toPx()

        if (lineValues.size == 1) {
            val layout = textMeasurer.measure(dayLabels[0], dateStyle)
            val left = (xFor(0) - layout.size.width / 2f)
                .coerceIn(0f, (size.width - layout.size.width).coerceAtLeast(0f))
            val top = (plotBottom + dateGap)
                .coerceAtMost((size.height - layout.size.height).coerceAtLeast(0f))
            drawText(layout, axisColor, topLeft = Offset(left, top))
        } else {
            val gap = 8.dp.toPx()
            val fullFirst = textMeasurer.measure(dayLabels.first(), dateStyle)
            val fullLast = textMeasurer.measure(dayLabels.last(), dateStyle)
            val useShort = fullFirst.size.width + fullLast.size.width + gap > plotWidth
            val firstLayout = if (useShort) {
                textMeasurer.measure(shortDayLabel(points.first().snapshotDay), dateStyle)
            } else {
                fullFirst
            }
            val lastLayout = if (useShort) {
                textMeasurer.measure(shortDayLabel(points.last().snapshotDay), dateStyle)
            } else {
                fullLast
            }
            val firstLeft = plotLeft.coerceIn(0f, (size.width - firstLayout.size.width).coerceAtLeast(0f))
            val lastLeft = (plotRight - lastLayout.size.width)
                .coerceIn(0f, (size.width - lastLayout.size.width).coerceAtLeast(0f))

            if (firstLeft + firstLayout.size.width + gap <= lastLeft) {
                val firstTop = (plotBottom + dateGap)
                    .coerceAtMost((size.height - firstLayout.size.height).coerceAtLeast(0f))
                val lastTop = (plotBottom + dateGap)
                    .coerceAtMost((size.height - lastLayout.size.height).coerceAtLeast(0f))
                drawText(firstLayout, axisColor, topLeft = Offset(firstLeft, firstTop))
                drawText(lastLayout, axisColor, topLeft = Offset(lastLeft, lastTop))

                if (lineValues.size >= 3) {
                    val midIndex = lineValues.size / 2
                    val midText = if (useShort) {
                        shortDayLabel(points[midIndex].snapshotDay)
                    } else {
                        dayLabels[midIndex]
                    }
                    val midLayout = textMeasurer.measure(midText, dateStyle)
                    val midLeft = xFor(midIndex) - midLayout.size.width / 2f
                    if (midLeft >= firstLeft + firstLayout.size.width + gap &&
                        midLeft + midLayout.size.width <= lastLeft - gap
                    ) {
                        val midTop = (plotBottom + dateGap)
                            .coerceAtMost((size.height - midLayout.size.height).coerceAtLeast(0f))
                        drawText(midLayout, axisColor, topLeft = Offset(midLeft, midTop))
                    }
                }
            } else {
                // 极窄屏或超大字体下只保留首日标签，完整日期仍可在下方明细中查看。
                val firstTop = (plotBottom + dateGap)
                    .coerceAtMost((size.height - firstLayout.size.height).coerceAtLeast(0f))
                drawText(firstLayout, axisColor, topLeft = Offset(firstLeft, firstTop))
            }
        }
    }
}

@Composable
private fun SnapshotDayCard(
    point: AssetSnapshotSummary,
    currency: String,
    isLatest: Boolean
) {
    MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 13.dp),
            verticalArrangement = Arrangement.spacedBy(9.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = dayLabel(point.snapshotDay),
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = MiuixTheme.colorScheme.onSurface
                )
                if (isLatest) {
                    Text(
                        text = "最新",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Medium,
                        color = MiuixTheme.colorScheme.primary,
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .background(MiuixTheme.colorScheme.primary.copy(alpha = 0.12f))
                            .padding(horizontal = 8.dp, vertical = 2.dp)
                    )
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                DayMetric(
                    label = "资产",
                    value = formatAmount(currency, safeAmount(point.totalAssets)),
                    modifier = Modifier.weight(1f)
                )
                DayMetric(
                    label = "负债",
                    value = formatAmount(currency, safeAmount(point.totalLiabilities)),
                    modifier = Modifier.weight(1f)
                )
                DayMetric(
                    label = "净资产",
                    value = formatAmount(currency, safeAmount(point.netWorth)),
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }
}

@Composable
private fun DayMetric(label: String, value: String, modifier: Modifier = Modifier) {
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(
            text = label,
            fontSize = 11.sp,
            color = MiuixTheme.colorScheme.onSurfaceVariantSummary
        )
        Text(
            text = value,
            fontSize = 13.sp,
            fontWeight = FontWeight.Medium,
            color = MiuixTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

private fun currencyKey(symbol: String?): String {
    val trimmed = symbol?.trim().orEmpty()
    return trimmed.ifEmpty { "¥" }
}

private fun dayLabel(rawDay: String?): String {
    val value = rawDay?.trim().orEmpty()
    return value.ifEmpty { "未知日期" }
}

private fun shortDayLabel(rawDay: String?): String {
    val value = rawDay?.trim().orEmpty()
    return if (value.length >= 10) value.substring(5, 10) else value.ifEmpty { "未知日期" }
}

private fun safeAmount(value: Double): Double = if (value.isFinite()) value else 0.0

private fun formatAmount(currency: String, value: Double): String {
    val safe = safeAmount(value)
    val rounded = if (abs(safe) < 0.005) 0.0 else safe
    val formatted = String.format(Locale.CHINA, "%,.2f", abs(rounded))
    return if (rounded < 0.0) "-$currency$formatted" else "$currency$formatted"
}

private fun formatSignedAmount(currency: String, value: Double): String {
    val safe = safeAmount(value)
    if (abs(safe) < 0.005) return formatAmount(currency, 0.0)
    val sign = if (safe > 0.0) "+" else "-"
    return sign + formatAmount(currency, abs(safe))
}

private fun buildChangeText(
    currency: String,
    delta: Double,
    firstNetWorth: Double,
    pointCount: Int
): String {
    val normalizedDelta = if (abs(safeAmount(delta)) < 0.005) 0.0 else safeAmount(delta)
    val amountText = formatSignedAmount(currency, normalizedDelta)
    if (pointCount <= 1) return "$amountText（仅 1 个真实快照点）"
    if (abs(safeAmount(firstNetWorth)) < 0.005) return "$amountText（首日为 0，暂不计算百分比）"
    val percent = normalizedDelta / abs(safeAmount(firstNetWorth)) * 100.0
    val percentText = if (abs(percent) < 0.005) {
        "0.00%"
    } else {
        String.format(Locale.CHINA, "%+.2f%%", percent)
    }
    return "$amountText（较首日 $percentText）"
}

private fun formatAxisAmount(currency: String, value: Double): String {
    val safe = safeAmount(value)
    if (abs(safe) < 0.005) return "${currency}0"
    val sign = if (safe < 0.0) "-" else ""
    val absolute = abs(safe)
    val body = when {
        absolute >= 100_000_000.0 -> "${trimDecimals(absolute / 100_000_000.0)}亿"
        absolute >= 10_000.0 -> "${trimDecimals(absolute / 10_000.0)}万"
        absolute >= 100.0 -> String.format(Locale.CHINA, "%.0f", absolute)
        else -> trimDecimals(absolute)
    }
    return "$sign$currency$body"
}

private fun trimDecimals(value: Double): String {
    return String.format(Locale.CHINA, "%.2f", value).trimEnd('0').trimEnd('.')
}

private fun chartAxisBounds(minValue: Double, maxValue: Double): Pair<Double, Double> {
    var low = if (minValue.isFinite()) minValue else 0.0
    var high = if (maxValue.isFinite()) maxValue else 0.0
    if (low > high) {
        val swap = low
        low = high
        high = swap
    }
    val span = high - low
    val padding = if (span <= 1e-9) max(abs(high) * 0.10, 1.0) else span * 0.12
    return Pair(low - padding, high + padding)
}
