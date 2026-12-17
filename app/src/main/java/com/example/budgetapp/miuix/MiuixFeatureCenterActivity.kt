package com.example.budgetapp.miuix

import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * 四个新能力的统一备用入口：即使预算/资产模块关闭、极简模式隐藏了顶栏，也能到达。
 * 各模块自己的自然入口仍然保留。
 */
class MiuixFeatureCenterActivity : ComponentActivity() {
    companion object {
        @JvmStatic
        fun start(context: Context) {
            context.startActivity(Intent(context, MiuixFeatureCenterActivity::class.java))
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        MiuixViewStyler.applySystemBars(this)
        setContent { FeatureCenterScreen(onBack = { finish() }) }
    }
}

@Composable
private fun FeatureCenterScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    MiuixAdaptiveScaffold(title = "效率工具箱", onBack = onBack) { paddingValues, _ ->
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                start = 12.dp,
                end = 12.dp,
                top = paddingValues.calculateTopPadding() + 10.dp,
                bottom = paddingValues.calculateBottomPadding() + 28.dp
            ),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = "少点重复操作，多留长期记录",
                            fontSize = 16.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = MiuixTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "全部数据继续保存在本机；模板与存钱计划都不会静默扣款。",
                            fontSize = 12.sp,
                            lineHeight = 18.sp,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                        )
                    }
                }
            }

            item {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = "日常效率",
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.Medium,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        modifier = Modifier.padding(horizontal = 8.dp)
                    )
                    MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
                        MiuixArrowPreference(
                            title = "记账模板",
                            summary = "保存分类、账户、标签预设，从顶栏或桌面组件快速带出确认页",
                            onClick = { MiuixEntryTemplateManagerActivity.start(context) }
                        )
                        MiuixArrowPreference(
                            title = "批量编辑账单",
                            summary = "多选修改分类、标签、备注或不计预算；简单账单可安全删除",
                            onClick = { MiuixBatchEditActivity.start(context) }
                        )
                        MiuixArrowPreference(
                            title = "报销单",
                            summary = "把多张垫付账单归到一个报销项目，一次到账自动分摊，支持撤销整单到账",
                            onClick = { MiuixReimbursementClaimsActivity.start(context) }
                        )
                    }
                }
            }

            item {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = "资产与储蓄",
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.Medium,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        modifier = Modifier.padding(horizontal = 8.dp)
                    )
                    MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
                        MiuixArrowPreference(
                            title = "净资产趋势",
                            summary = "按自然日记录真实资产快照，查看资产、负债与净资产变化",
                            onClick = { MiuixAssetTrendActivity.start(context) }
                        )
                        MiuixArrowPreference(
                            title = "存钱计划",
                            summary = "365 天、52 周、存单法或灵活目标；存入可选生成真实转账",
                            onClick = { MiuixSavingPlanActivity.start(context) }
                        )
                        MiuixArrowPreference(
                            title = "预算对比与年度视图",
                            summary = "预算 vs 实际 vs 上月，年度 12 个月汇总，并可沿用上月预算或设为默认",
                            onClick = { MiuixBudgetOverviewActivity.start(context) }
                        )
                        MiuixArrowPreference(
                            title = "信用卡免息期速查",
                            summary = "按各信用账户的账单日与还款日，查看今天消费的免息天数与最长免息卡",
                            onClick = { MiuixInterestFreeActivity.start(context) }
                        )
                    }
                }
            }
        }
    }
}
