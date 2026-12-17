package com.example.budgetapp.miuix

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.livedata.observeAsState
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.ViewModelProvider
import com.example.budgetapp.budget.BudgetReport
import com.example.budgetapp.viewmodel.FinanceViewModel
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme
import java.time.LocalDate
import java.time.YearMonth
import java.util.Locale

/**
 * 预算对比与年度视图：只读展示「预算 vs 实际 vs 上月」，并提供两个显式动作：
 * 沿用上月预算（写入所选月份独立预算）、设为默认月预算（仅总额模式）。
 */
class MiuixBudgetOverviewActivity : ComponentActivity() {
    companion object {
        @JvmStatic
        fun start(context: Context) {
            context.startActivity(Intent(context, MiuixBudgetOverviewActivity::class.java))
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        MiuixViewStyler.applySystemBars(this)
        val viewModel = ViewModelProvider(this)[FinanceViewModel::class.java]
        setContent {
            BudgetOverviewScreen(activity = this, viewModel = viewModel, onBack = { finish() })
        }
    }
}

private fun money(value: Double): String =
    String.format(Locale.US, "¥%.2f", value)

private fun signedMoney(value: Double): String =
    String.format(Locale.US, "%s¥%.2f", if (value >= 0) "+" else "-", kotlin.math.abs(value))

@Composable
private fun BudgetOverviewScreen(
    activity: MiuixBudgetOverviewActivity,
    viewModel: FinanceViewModel,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val transactions by viewModel.allTransactions.observeAsState(emptyList())
    var selectedMonth by remember { mutableStateOf(YearMonth.now()) }
    var selectedYear by remember { mutableIntStateOf(LocalDate.now().year) }
    var reloadTick by remember { mutableIntStateOf(0) }

    val txList = transactions.orEmpty()
    val current = remember(selectedMonth, txList, reloadTick) {
        BudgetReport.month(context, txList, selectedMonth)
    }
    val previous = remember(selectedMonth, txList, reloadTick) {
        BudgetReport.month(context, txList, selectedMonth.minusMonths(1))
    }
    val yearData = remember(selectedYear, txList, reloadTick) {
        BudgetReport.year(context, txList, selectedYear)
    }
    val annualBudget = yearData.sumOf { it.budget }
    val annualSpent = yearData.sumOf { it.spent }
    val annualRemaining = annualBudget - annualSpent
    val budgetEnabled = remember(reloadTick) { BudgetReport.isEnabled(context) }
    val detailedBudget = remember(reloadTick) { BudgetReport.isDetailed(context) }

    MiuixAdaptiveScaffold(title = "预算对比与年度", onBack = onBack) { paddingValues, listState ->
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
            if (!budgetEnabled) {
                item {
                    MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
                        Text(
                            text = "预算模块尚未启用：下面仍会展示实际支出，但预算与结余为 0。请先到「预算管理设置」开启预算模块。",
                            fontSize = 12.sp,
                            lineHeight = 18.sp,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                            modifier = Modifier.fillMaxWidth().padding(16.dp)
                        )
                    }
                }
            }

            // ============ 月度对比 ============
            item {
                Text(
                    text = "月度对比",
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.Medium,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    modifier = Modifier.padding(horizontal = 8.dp)
                )
            }
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TextButton(
                        text = "‹ 上月",
                        onClick = { selectedMonth = selectedMonth.minusMonths(1) },
                        modifier = Modifier.weight(1f)
                    )
                    Text(
                        text = "${selectedMonth.year}年${selectedMonth.monthValue}月",
                        fontSize = 16.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = MiuixTheme.colorScheme.onSurface,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.weight(1.2f)
                    )
                    TextButton(
                        text = "下月 ›",
                        onClick = { selectedMonth = selectedMonth.plusMonths(1) },
                        modifier = Modifier.weight(1f)
                    )
                }
            }
            item {
                MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(9.dp)
                    ) {
                        Text(
                            text = "${current.year}年${current.month}月 ${
                                when {
                                    !budgetEnabled -> "预算未启用"
                                    current.isOverBudget -> "已超支"
                                    current.budget > 0 -> "预算使用率 " + String.format(Locale.US, "%.0f%%", current.spent / current.budget * 100.0)
                                    else -> "未设置预算"
                                }
                            }",
                            fontSize = 15.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = MiuixTheme.colorScheme.onSurface
                        )
                        BudgetStatRow("本月预算", money(current.budget))
                        BudgetStatRow("本月实际支出（报销后净额）", money(current.spent))
                        BudgetStatRow(
                            label = if (current.getRemaining() >= 0) "本月剩余" else "本月超支",
                            value = signedMoney(current.getRemaining()),
                            emphasize = true,
                            negative = current.getRemaining() < 0
                        )
                        BudgetStatRow(
                            label = "上月（${previous.year}年${previous.month}月）预算",
                            value = money(previous.budget)
                        )
                        BudgetStatRow("上月实际支出", money(previous.spent))
                        BudgetStatRow(
                            label = "预算较上月",
                            value = signedMoney(current.budget - previous.budget)
                        )
                        BudgetStatRow(
                            label = "支出较上月",
                            value = signedMoney(current.spent - previous.spent),
                            negative = current.spent > previous.spent
                        )
                        if (detailedBudget) {
                            Text(
                                text = "当前为详细分类预算：按月沿用暂不可用，分类预算在「预算管理设置」中统一维护。",
                                fontSize = 12.sp,
                                lineHeight = 18.sp,
                                color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                            )
                        }
                        MiuixGlassTextButton(
                            text = "沿用上月预算",
                            onClick = {
                                val reason = BudgetReport.carryForwardBlockReason(context, selectedMonth)
                                if (reason != null) {
                                    Toast.makeText(context, reason, Toast.LENGTH_LONG).show()
                                } else {
                                    val previousBudget = previous.budget
                                    MiuixDialogHelper.showConfirmDialog(
                                        activity = activity,
                                        title = "沿用上月预算？",
                                        summary = "将把 ${selectedMonth.minusMonths(1).let { "${it.year}年${it.monthValue}月" }} 的预算 ${money(previousBudget)} 写入 ${selectedMonth.year}年${selectedMonth.monthValue}月的独立预算；不会改动其他月份。",
                                        confirmText = "确认沿用",
                                        cancelText = "取消",
                                        isDestructive = false,
                                        onConfirm = Runnable {
                                            val ok = BudgetReport.carryForwardFromPreviousMonth(context, selectedMonth)
                                            reloadTick++
                                            Toast.makeText(
                                                context,
                                                if (ok) "已沿用上月预算 ${money(previousBudget)}" else "沿用失败：上月没有可用预算",
                                                Toast.LENGTH_SHORT
                                            ).show()
                                        }
                                    )
                                }
                            },
                            modifier = Modifier.fillMaxWidth(),
                            primary = true
                        )
                        MiuixGlassTextButton(
                            text = "设为默认月预算",
                            onClick = {
                                val reason = BudgetReport.saveAsDefaultBlockReason(context, selectedMonth)
                                if (reason != null) {
                                    Toast.makeText(context, reason, Toast.LENGTH_LONG).show()
                                } else {
                                    MiuixDialogHelper.showConfirmDialog(
                                        activity = activity,
                                        title = "设为默认月预算？",
                                        summary = "将把 ${selectedMonth.year}年${selectedMonth.monthValue}月 的预算 ${money(current.budget)} 设为默认月预算。未单独设置预算的月份会跟随该默认值（包括历史月份），已单独设置预算的月份不受影响。",
                                        confirmText = "设为默认",
                                        cancelText = "取消",
                                        isDestructive = false,
                                        onConfirm = Runnable {
                                            val ok = BudgetReport.saveAsDefaultBudget(context, selectedMonth)
                                            reloadTick++
                                            Toast.makeText(
                                                context,
                                                if (ok) "已设为默认月预算" else "设置失败：所选月份没有可用预算",
                                                Toast.LENGTH_SHORT
                                            ).show()
                                        }
                                    )
                                }
                            },
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            }

            // ============ 年度视图 ============
            item {
                Text(
                    text = "年度视图",
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.Medium,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                )
            }
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TextButton(
                        text = "‹ 上一年",
                        onClick = { selectedYear -= 1 },
                        modifier = Modifier.weight(1f)
                    )
                    Text(
                        text = "$selectedYear 年",
                        fontSize = 16.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = MiuixTheme.colorScheme.onSurface,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.weight(1.2f)
                    )
                    TextButton(
                        text = "下一年 ›",
                        onClick = { selectedYear += 1 },
                        modifier = Modifier.weight(1f)
                    )
                }
            }
            item {
                MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        BudgetStatRow("全年预算合计（按当前每月预算规则）", money(annualBudget))
                        BudgetStatRow("全年实际支出", money(annualSpent))
                        BudgetStatRow(
                            label = if (annualRemaining >= 0) "全年结余" else "全年超支",
                            value = signedMoney(annualRemaining),
                            emphasize = true,
                            negative = annualRemaining < 0
                        )
                        Text(
                            text = "年度合计按 12 个月分别解析预算：未单独设置的月份使用默认月预算，早于预算启用月份的预算为 0；实际支出只统计已生效的支出并扣除报销抵扣。",
                            fontSize = 12.sp,
                            lineHeight = 18.sp,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                        )
                    }
                }
            }
            item {
                MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp)
                    ) {
                        yearData.forEach { data ->
                            val isSelected = data.year == selectedMonth.year && data.month == selectedMonth.monthValue
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { selectedMonth = YearMonth.of(selectedYear, data.month) }
                                    .padding(horizontal = 16.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column(modifier = Modifier.weight(0.8f)) {
                                    Text(
                                        text = "${data.month}月",
                                        fontSize = 14.sp,
                                        fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                                        color = if (isSelected) MiuixTheme.colorScheme.primary else MiuixTheme.colorScheme.onSurface
                                    )
                                    Text(
                                        text = run {
                                            val ym = YearMonth.of(selectedYear, data.month)
                                            val nowMonth = YearMonth.now()
                                            when {
                                                ym.isBefore(nowMonth) -> "已过"
                                                ym.isAfter(nowMonth) -> "未来"
                                                isSelected -> "本月 · 当前所选"
                                                else -> "本月"
                                            }
                                        },
                                        fontSize = 10.sp,
                                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                                    )
                                }
                                Column(
                                    modifier = Modifier.weight(2.4f),
                                    horizontalAlignment = Alignment.End
                                ) {
                                    Text(
                                        text = "预算 ${money(data.budget)} · 支出 ${money(data.spent)}",
                                        fontSize = 12.sp,
                                        color = MiuixTheme.colorScheme.onSurface
                                    )
                                    Text(
                                        text = if (data.isOverBudget) "超支 ${signedMoney(data.getRemaining())}" else "结余 ${signedMoney(data.getRemaining())}",
                                        fontSize = 11.sp,
                                        color = if (data.getRemaining() < 0) MiuixTheme.colorScheme.error
                                        else MiuixTheme.colorScheme.onSurfaceVariantSummary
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
private fun BudgetStatRow(
    label: String,
    value: String,
    emphasize: Boolean = false,
    negative: Boolean = false
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            fontSize = 12.5.sp,
            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
            modifier = Modifier.weight(1.4f)
        )
        Text(
            text = value,
            fontSize = if (emphasize) 16.sp else 14.sp,
            fontWeight = if (emphasize) FontWeight.SemiBold else FontWeight.Normal,
            color = if (negative) MiuixTheme.colorScheme.error else MiuixTheme.colorScheme.onSurface,
            textAlign = TextAlign.End,
            modifier = Modifier.weight(1f)
        )
    }
}
