package com.example.budgetapp.miuix

import android.content.Context
import android.content.Intent
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import top.yukonga.miuix.kmp.symbol.rememberSymbolPainter
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.symbol.toImageVector
import top.yukonga.miuix.kmp.icon.symbol.FingerprintFacePassword
import top.yukonga.miuix.kmp.icon.symbol.Lock
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableIntState
import androidx.compose.runtime.MutableState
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.budgetapp.database.AppDatabase
import com.example.budgetapp.database.Goal
import com.example.budgetapp.database.Transaction
import com.example.budgetapp.pack.FeaturePackActivity
import com.example.budgetapp.pack.FeaturePackManager
import com.example.budgetapp.util.CategoryManager
import com.example.budgetapp.vector.BgeEmbedder
import com.example.budgetapp.vector.CategoryVectorStore
import com.example.budgetapp.vector.VectorConfig
import com.example.budgetapp.vector.VectorLearningPipeline
import com.example.budgetapp.viewmodel.FinanceViewModel
import kotlinx.coroutines.delay
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.LinearProgressIndicator
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.basic.TabRowDefaults
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.preference.SwitchPreference
import top.yukonga.miuix.kmp.theme.MiuixTheme
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.util.Locale

// =========================================================================
// 6. VectorLearningActivity (向量模型学习)
// =========================================================================

class MiuixVectorLearningBridge(
    val isRunning: MutableState<Boolean> = mutableStateOf(false),
    val stageLabel: MutableState<String> = mutableStateOf("准备中"),
    val progressPercent: MutableIntState = mutableIntStateOf(0),
    val progressDetail: MutableState<String> = mutableStateOf(""),
    val resultTitle: MutableState<String?> = mutableStateOf(null),
    val resultSummary: MutableState<String> = mutableStateOf(""),
    val resultDetail: MutableState<String> = mutableStateOf(""),
    val csvPicked: MutableState<Boolean> = mutableStateOf(false),
    val storeRefreshTick: MutableIntState = mutableIntStateOf(0)
)

interface MiuixVectorLearningCallbacks {
    fun onStartLearning(useCsv: Boolean)
    fun onCancelLearning()
}

object MiuixVectorLearningEntry {
    @JvmStatic
    fun attach(
        activity: ComponentActivity,
        bridge: MiuixVectorLearningBridge,
        callbacks: MiuixVectorLearningCallbacks
    ) {
        activity.setContent {
            MiuixVectorLearningScreen(
                bridge = bridge,
                callbacks = callbacks,
                onBack = { activity.finish() }
            )
        }
    }
}

@Composable
fun MiuixVectorLearningScreen(
    bridge: MiuixVectorLearningBridge,
    callbacks: MiuixVectorLearningCallbacks,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    var sourceIndex by remember { mutableIntStateOf(0) } // 0 = local, 1 = csv
    var predictSub by remember { mutableStateOf(VectorConfig.predictSubEnabled(context)) }
    var modelStatus by remember { mutableStateOf("正在检查模型...") }
    var storeInfo by remember { mutableStateOf("正在读取向量库...") }
    var showClearDialog by remember { mutableStateOf(false) }
    var vectorPackReady by remember { mutableStateOf(FeaturePackManager.isInstalled(context, FeaturePackManager.Pack.VECTOR)) }

    LaunchedEffect(Unit) {
        while (true) {
            val installed = FeaturePackManager.isInstalled(context, FeaturePackManager.Pack.VECTOR)
            vectorPackReady = installed
            if (!installed) {
                val packStatus = FeaturePackManager.getStatus(context, FeaturePackManager.Pack.VECTOR)
                modelStatus = when (packStatus.state) {
                    FeaturePackManager.PackStatus.State.DOWNLOADING -> "向量模型组件下载中 ${packStatus.progress}%…"
                    FeaturePackManager.PackStatus.State.VERIFYING -> "正在校验向量模型组件完整性…"
                    FeaturePackManager.PackStatus.State.OFFLINE,
                    FeaturePackManager.PackStatus.State.ERROR -> packStatus.message
                    else -> "向量模型组件未下载，点击下方按钮下载或导入离线功能包"
                }
                delay(1000)
                continue
            }
            val embedder = BgeEmbedder.get(context)
            if (embedder.isReady()) {
                modelStatus = "已就绪 · ${VectorConfig.modelVersion(context)}"
                break
            }
            modelStatus = "向量模型组件已就绪，正在加载模型..."
            embedder.warmUpAsync()
            repeat(20) {
                delay(1000)
                if (embedder.isReady()) {
                    modelStatus = "已就绪 · ${VectorConfig.modelVersion(context)}"
                    break
                } else {
                    modelStatus = "模型加载中，请稍候…"
                }
            }
            if (!embedder.isReady()) {
                modelStatus = embedder.lastLoadError.ifBlank { "模型加载失败，请重新下载组件后重试" }
            }
            break
        }
    }

    LaunchedEffect(bridge.storeRefreshTick.intValue) {
        AppDatabase.databaseWriteExecutor.execute {
            try {
                val store = CategoryVectorStore.get(context.applicationContext)
                val count = store.count()
                val pairs = store.countDistinctPairs()
                val cats = store.countDistinctCategories()
                val anchors = store.anchorCount()
                val dataBytes = store.totalBytes()
                val modelBytes = store.modelFileBytes(context.applicationContext)
                storeInfo = "向量库：$count 条 · $cats 个分类 · $pairs 个细分类 · 锚点 $anchors 个 · " +
                        "占用 ${CategoryVectorStore.formatBytes(dataBytes + modelBytes)}" +
                        "（模型 ${CategoryVectorStore.formatBytes(modelBytes)} + 数据 ${CategoryVectorStore.formatBytes(dataBytes)}）"
            } catch (_: Throwable) {
                storeInfo = "向量库不可用"
            }
        }
    }

    val isRunning = bridge.isRunning.value
    val resultTitle = bridge.resultTitle.value

    MiuixAdaptiveScaffold(title = "本地智能分类学习", onBack = onBack) { paddingValues, listState ->
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                start = 12.dp,
                end = 12.dp,
                top = paddingValues.calculateTopPadding() + 10.dp,
                bottom = paddingValues.calculateBottomPadding() + 20.dp
            ),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                SmallTitle(text = "模型与向量库状态")
                MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = modelStatus,
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Medium,
                            color = MiuixTheme.colorScheme.primary
                        )
                        Text(
                            text = storeInfo,
                            fontSize = 13.sp,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                        )
                        if (!vectorPackReady) {
                            Spacer(modifier = Modifier.height(6.dp))
                            TextButton(
                                text = "下载 / 导入向量组件",
                                colors = ButtonDefaults.textButtonColorsPrimary(),
                                onClick = {
                                    FeaturePackActivity.start(
                                        context,
                                        FeaturePackManager.Pack.VECTOR,
                                        true
                                    )
                                },
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    }
                }
            }

            item {
                SmallTitle(text = "学习设置")
                MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        TabRow(
                            tabs = listOf("本机账单", "导入 CSV"),
                            selectedTabIndex = sourceIndex,
                            colors = TabRowDefaults.tabRowColors(
                                selectedBackgroundColor = MiuixTheme.colorScheme.primary,
                                selectedContentColor = MiuixTheme.colorScheme.onPrimary
                            ),
                            onTabSelected = { sourceIndex = it }
                        )
                        Text(
                            text = if (sourceIndex == 1) {
                                if (bridge.csvPicked.value) "已选择文件，点击「开始学习」导入"
                                else "点击「开始学习」选择本应用导出的 CSV 文件"
                            } else {
                                "将扫描本机全部账单，剔除无商户信息的记录后学习"
                            },
                            fontSize = 13.sp,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                        )
                        TextButton(
                            text = if (isRunning) "学习中…" else "开始学习",
                            colors = ButtonDefaults.textButtonColorsPrimary(),
                            enabled = !isRunning,
                            onClick = { callbacks.onStartLearning(sourceIndex == 1) },
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            }

            item {
                MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
                    SwitchPreference(
                        title = "预测二级分类",
                        summary = "开启后同时预测账单的细分类别",
                        checked = predictSub,
                        onCheckedChange = { checked ->
                            predictSub = checked
                            VectorConfig.setPredictSubEnabled(context, checked)
                        }
                    )
                }
            }

            if (isRunning) {
                item {
                    SmallTitle(text = "学习进度")
                    MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = bridge.stageLabel.value,
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = MiuixTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = "${bridge.progressPercent.intValue}%",
                                    fontSize = 14.sp,
                                    color = MiuixTheme.colorScheme.primary
                                )
                            }
                            LinearProgressIndicator(
                                progress = (bridge.progressPercent.intValue / 100f).coerceIn(0f, 1f),
                                modifier = Modifier.fillMaxWidth()
                            )
                            if (bridge.progressDetail.value.isNotEmpty()) {
                                Text(
                                    text = bridge.progressDetail.value,
                                    fontSize = 13.sp,
                                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                                )
                            }
                            TextButton(
                                text = "取消学习",
                                onClick = { callbacks.onCancelLearning() },
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    }
                }
            }

            if (resultTitle != null) {
                item {
                    SmallTitle(text = "学习结果")
                    MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = resultTitle,
                                fontSize = 16.sp,
                                fontWeight = FontWeight.Medium,
                                color = MiuixTheme.colorScheme.onSurface
                            )
                            if (bridge.resultSummary.value.isNotEmpty()) {
                                Text(
                                    text = bridge.resultSummary.value,
                                    fontSize = 13.sp,
                                    color = MiuixTheme.colorScheme.primary
                                )
                            }
                            if (bridge.resultDetail.value.isNotEmpty()) {
                                Text(
                                    text = bridge.resultDetail.value,
                                    fontSize = 13.sp,
                                    lineHeight = 19.sp,
                                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                                )
                            }
                        }
                    }
                }
            }

            item {
                SmallTitle(text = "维护操作")
                MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        TextButton(
                            text = "重建锚点",
                            enabled = vectorPackReady && !isRunning,
                            onClick = {
                                Toast.makeText(context, "正在重建锚点…", Toast.LENGTH_SHORT).show()
                                BgeEmbedder.get(context).executor().execute {
                                    CategoryVectorStore.get(context).rebuildAnchors(context)
                                    bridge.storeRefreshTick.intValue++
                                    android.os.Handler(android.os.Looper.getMainLooper()).post {
                                        Toast.makeText(context, "锚点已重建", Toast.LENGTH_SHORT).show()
                                    }
                                }
                            },
                            modifier = Modifier.weight(1f)
                        )
                        TextButton(
                            text = "清空向量库",
                            onClick = { showClearDialog = true },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }
        }
    }

    WindowDialog(
        show = showClearDialog,
        title = "清空向量库",
        summary = "将删除全部已学习的样本与锚点，此操作不可撤销。清空后悬浮窗不再自动选择分类，需要重新学习才能恢复。",
        onDismissRequest = { showClearDialog = false }
    ) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            TextButton(text = "取消", onClick = { showClearDialog = false }, modifier = Modifier.weight(1f))
            TextButton(
                text = "清空",
                onClick = {
                    showClearDialog = false
                    val app = context.applicationContext
                    AppDatabase.databaseWriteExecutor.execute {
                        try {
                            CategoryVectorStore.get(app).clearAll()
                            bridge.storeRefreshTick.intValue++
                            bridge.resultTitle.value = null
                            android.os.Handler(android.os.Looper.getMainLooper()).post {
                                Toast.makeText(context, "向量库已清空", Toast.LENGTH_SHORT).show()
                            }
                        } catch (e: Throwable) {
                            android.os.Handler(android.os.Looper.getMainLooper()).post {
                                Toast.makeText(context, "清空失败：${e.message}", Toast.LENGTH_LONG).show()
                            }
                        }
                    }
                },
                modifier = Modifier.weight(1f)
            )
        }
    }
}

// =========================================================================
// 7. BudgetHistoryActivity (预算历史时间轴)
// =========================================================================

private sealed class MiuixTimelineEntry(val timestamp: Long) {
    class Month(ts: Long, val year: Int, val month: Int, val surplus: Double) : MiuixTimelineEntry(ts)
    class GoalAchieved(ts: Long, val goalName: String, val achievedDate: LocalDate, val goal: Goal) : MiuixTimelineEntry(ts)
}

object MiuixBudgetHistoryEntry {
    @JvmStatic
    fun attach(activity: ComponentActivity, viewModel: FinanceViewModel) {
        activity.setContent {
            MiuixBudgetHistoryScreen(viewModel = viewModel, onBack = { activity.finish() })
        }
    }
}

private fun buildBudgetTimeline(
    context: Context,
    transactions: List<Transaction>,
    goals: List<Goal>
): List<MiuixTimelineEntry> {
    val prefs = context.getSharedPreferences("app_prefs", Context.MODE_PRIVATE)
    val defaultBudget = prefs.getFloat("monthly_budget", 0f)
    val isDetailedEnabled = prefs.getBoolean("is_detailed_budget_enabled", false)
    var detailedTotalBudget = 0f
    if (isDetailedEnabled) {
        for (cat in CategoryManager.getExpenseCategories(context)) {
            detailedTotalBudget += prefs.getFloat("budget_cat_$cat", 0f)
        }
    }

    var startTs = prefs.getLong("budget_start_time", 0L)
    if (startTs == 0L) {
        var earliest = System.currentTimeMillis()
        for (g in goals) if (g.createdAt < earliest) earliest = g.createdAt
        startTs = earliest
        prefs.edit().putLong("budget_start_time", startTs).apply()
    }

    val zone = ZoneId.systemDefault()
    val earliestDate = Instant.ofEpochMilli(startTs).atZone(zone).toLocalDate().withDayOfMonth(1)
    val today = LocalDate.now()
    if (earliestDate.isAfter(today)) return emptyList()

    val timeline = ArrayList<MiuixTimelineEntry>()
    val pendingGoals = ArrayList(goals).apply {
        sortWith { g1, g2 ->
            when {
                g1.isPriority && !g2.isPriority -> -1
                !g1.isPriority && g2.isPriority -> 1
                else -> g1.createdAt.compareTo(g2.createdAt)
            }
        }
    }

    var pool = 0.0
    var currentProcessingMonth = YearMonth.from(earliestDate)
    var currentMonthExpense = 0.0
    var activeMonthBudget = if (isDetailedEnabled) {
        detailedTotalBudget
    } else {
        prefs.getFloat("budget_${currentProcessingMonth.year}_${currentProcessingMonth.monthValue}", defaultBudget)
    }

    var d = earliestDate
    while (!d.isAfter(today)) {
        val ym = YearMonth.from(d)
        if (ym != currentProcessingMonth) {
            val surplus = activeMonthBudget - currentMonthExpense
            val lastDay = currentProcessingMonth.atEndOfMonth()
            val ts = lastDay.atTime(23, 59, 59).atZone(zone).toInstant().toEpochMilli()
            timeline.add(MiuixTimelineEntry.Month(ts, currentProcessingMonth.year, currentProcessingMonth.monthValue, surplus))
            currentProcessingMonth = ym
            activeMonthBudget = if (isDetailedEnabled) {
                detailedTotalBudget
            } else {
                prefs.getFloat("budget_${ym.year}_${ym.monthValue}", defaultBudget)
            }
            currentMonthExpense = 0.0
        }

        val dailyBudget = if (activeMonthBudget > 0f) activeMonthBudget.toDouble() / d.lengthOfMonth() else 0.0
        val startOfDay = d.atStartOfDay(zone).toInstant().toEpochMilli()
        val endOfDay = d.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
        var expenseToday = 0.0
        for (t in transactions) {
            if (t.date in startOfDay until endOfDay && t.type == 0) {
                expenseToday += t.amount
            }
        }
        currentMonthExpense += expenseToday

        val hasActiveGoal = pendingGoals.any { g ->
            val createDate = Instant.ofEpochMilli(g.createdAt).atZone(zone).toLocalDate()
            !d.isBefore(createDate)
        }
        if (hasActiveGoal) {
            pool += (dailyBudget - expenseToday)
        } else {
            pool = 0.0
        }

        val it = pendingGoals.iterator()
        while (it.hasNext()) {
            val g = it.next()
            val goalCreateDate = Instant.ofEpochMilli(g.createdAt).atZone(zone).toLocalDate()
            if (d.isBefore(goalCreateDate)) continue

            if (g.isFinished) {
                val finishDate = Instant.ofEpochMilli(g.finishedDate).atZone(zone).toLocalDate()
                if (!d.isBefore(finishDate)) {
                    val ts = d.atTime(12, 0).atZone(zone).toInstant().toEpochMilli()
                    timeline.add(MiuixTimelineEntry.GoalAchieved(ts, g.name, d, g))
                    it.remove()
                    continue
                }
            }

            val needed = maxOf(0.0, g.targetAmount - g.savedAmount)
            if (needed <= 0.0) {
                val ts = d.atTime(12, 0).atZone(zone).toInstant().toEpochMilli()
                timeline.add(MiuixTimelineEntry.GoalAchieved(ts, g.name, d, g))
                it.remove()
            } else if (pool >= needed) {
                pool -= needed
                val ts = d.atTime(12, 0).atZone(zone).toInstant().toEpochMilli()
                timeline.add(MiuixTimelineEntry.GoalAchieved(ts, g.name, d, g))
                it.remove()
            } else {
                break
            }
        }
        d = d.plusDays(1)
    }

    timeline.sortBy { it.timestamp }
    return timeline
}

@Composable
fun MiuixBudgetHistoryScreen(viewModel: FinanceViewModel, onBack: () -> Unit) {
    val context = LocalContext.current
    val transactions by viewModel.allTransactions.observeAsState(emptyList())
    val goals by viewModel.allGoals.observeAsState(emptyList())
    val timeline = remember(transactions, goals) {
        buildBudgetTimeline(context, transactions.orEmpty(), goals.orEmpty())
    }
    var deletingGoal by remember { mutableStateOf<Goal?>(null) }

    MiuixAdaptiveScaffold(title = "预算历史", onBack = onBack) { paddingValues, listState ->
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                start = 12.dp,
                end = 12.dp,
                top = paddingValues.calculateTopPadding() + 10.dp,
                bottom = paddingValues.calculateBottomPadding() + 20.dp
            ),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            item {
                MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = "预算对比与年度视图",
                            fontSize = 15.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = MiuixTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "一页看清本月预算、实际支出与上月的对比；按年查看 12 个月，并可显式沿用上月预算或设为默认月预算。",
                            fontSize = 12.sp,
                            lineHeight = 18.sp,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                        )
                        MiuixGlassTextButton(
                            text = "打开预算对比与年度",
                            onClick = { MiuixBudgetOverviewActivity.start(context) },
                            modifier = Modifier.fillMaxWidth(),
                            primary = true
                        )
                    }
                }
            }

            if (timeline.isEmpty()) {
                item {
                    MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(28.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "暂无历史结余或达成的目标记录",
                                fontSize = 14.sp,
                                color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                            )
                        }
                    }
                }
            } else {
                items(timeline.size) { index ->
                    when (val entry = timeline[index]) {
                        is MiuixTimelineEntry.Month -> {
                            MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 16.dp, vertical = 14.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = "${entry.year}年 ${entry.month}月",
                                        fontSize = 16.sp,
                                        fontWeight = if (entry.month == 1) FontWeight.Medium else FontWeight.Medium,
                                        color = if (entry.month == 1) MiuixTheme.colorScheme.primary else MiuixTheme.colorScheme.onSurface
                                    )
                                    val sign = if (entry.surplus >= 0) "+ " else ""
                                    Text(
                                        text = String.format(Locale.getDefault(), "%s%.2f", sign, entry.surplus),
                                        fontSize = 16.sp,
                                        fontWeight = FontWeight.Medium,
                                        color = if (entry.surplus >= 0) MiuixTheme.colorScheme.primary else FinanceColors.incomeRed
                                    )
                                }
                            }
                        }

                        is MiuixTimelineEntry.GoalAchieved -> {
                            MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable { deletingGoal = entry.goal }
                                        .padding(horizontal = 16.dp, vertical = 14.dp),
                                    verticalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Text(
                                        text = "🎉 实现了目标：${entry.goalName}",
                                        fontSize = 16.sp,
                                        fontWeight = FontWeight.Medium,
                                        color = MiuixTheme.colorScheme.primary
                                    )
                                    Text(
                                        text = "${entry.achievedDate}（点击可删除记录）",
                                        fontSize = 13.sp,
                                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    WindowDialog(
        show = deletingGoal != null,
        title = "删除目标记录",
        summary = "确定要删除历史记录中的“${deletingGoal?.name.orEmpty()}”吗？删除后将无法恢复。",
        onDismissRequest = { deletingGoal = null }
    ) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            TextButton(text = "取消", onClick = { deletingGoal = null }, modifier = Modifier.weight(1f))
            TextButton(
                text = "删除",
                onClick = {
                    val target = deletingGoal ?: return@TextButton
                    viewModel.deleteGoal(target)
                    Toast.makeText(context, "已删除目标记录", Toast.LENGTH_SHORT).show()
                    deletingGoal = null
                },
                modifier = Modifier.weight(1f)
            )
        }
    }
}

// =========================================================================
// 8. AuthActivity (应用锁解锁页)
// =========================================================================

interface MiuixAuthCallbacks {
    fun onVerifyPassword(password: String): Boolean
    fun onBiometricClick()
}

object MiuixAuthEntry {
    @JvmStatic
    fun attach(
        activity: ComponentActivity,
        biometricEnabled: Boolean,
        callbacks: MiuixAuthCallbacks
    ) {
        activity.setContent {
            MiuixAuthScreen(
                biometricEnabled = biometricEnabled,
                callbacks = callbacks
            )
        }
    }
}

@Composable
fun MiuixAuthScreen(
    biometricEnabled: Boolean,
    callbacks: MiuixAuthCallbacks
) {
    var password by remember { mutableStateOf("") }

    BudgetMiuixTheme {
        Scaffold { innerPadding ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .padding(horizontal = 24.dp),
                contentAlignment = Alignment.Center
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(18.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(64.dp)
                            .clip(CircleShape)
                            .background(MiuixTheme.colorScheme.primary.copy(alpha = 0.14f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = MiuixIcons.Symbol.Lock.toImageVector(),
                            contentDescription = "应用锁",
                            tint = MiuixTheme.colorScheme.primary,
                            modifier = Modifier.size(30.dp)
                        )
                    }

                    Text(
                        text = "解锁 布卡记账",
                        fontSize = 22.sp,
                        fontWeight = FontWeight.Medium,
                        color = MiuixTheme.colorScheme.onSurface
                    )

                    MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
                        Column(
                            modifier = Modifier.padding(18.dp),
                            verticalArrangement = Arrangement.spacedBy(14.dp)
                        ) {
                            TextField(
                                value = password,
                                onValueChange = { password = it },
                                label = "请输入解锁密码",
                                singleLine = true,
                                visualTransformation = PasswordVisualTransformation()
                            )
                            TextButton(
                                text = "解锁",
                                colors = ButtonDefaults.textButtonColorsPrimary(),
                                onClick = {
                                    if (!callbacks.onVerifyPassword(password)) {
                                        password = ""
                                    }
                                },
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    }

                    if (biometricEnabled) {
                        Row(
                            modifier = Modifier
                                .clip(RoundedCornerShape(24.dp))
                                .background(MiuixTheme.colorScheme.surface)
                                .clickable { callbacks.onBiometricClick() }
                                .padding(horizontal = 18.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                painter = rememberSymbolPainter(MiuixIcons.Symbol.FingerprintFacePassword),
                                contentDescription = "生物识别解锁",
                                tint = MiuixTheme.colorScheme.primary,
                                modifier = Modifier.size(22.dp)
                            )
                            Text(
                                text = "使用生物识别解锁",
                                fontSize = 14.sp,
                                color = MiuixTheme.colorScheme.primary
                            )
                        }
                    }
                }
            }
        }
    }
}
