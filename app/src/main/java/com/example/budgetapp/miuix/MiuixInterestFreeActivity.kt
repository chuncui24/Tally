package com.example.budgetapp.miuix

import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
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
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.ViewModelProvider
import com.example.budgetapp.util.CreditCardBillingHelper
import com.example.budgetapp.util.CreditCardInterestFreeCalculator
import com.example.budgetapp.viewmodel.FinanceViewModel
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme
import java.time.LocalDate
import java.time.format.DateTimeFormatter

/**
 * 信用卡 / 花呗 / 白条免息期速查：按已配置的账单日与还款规则，计算“今天消费”的免息天数。
 */
class MiuixInterestFreeActivity : ComponentActivity() {
    companion object {
        @JvmStatic
        fun start(context: Context) {
            context.startActivity(Intent(context, MiuixInterestFreeActivity::class.java))
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        MiuixViewStyler.applySystemBars(this)
        val viewModel = ViewModelProvider(this)[FinanceViewModel::class.java]
        setContent {
            MiuixInterestFreeScreen(viewModel = viewModel, onBack = { finish() })
        }
    }
}

@Composable
private fun MiuixInterestFreeScreen(
    viewModel: FinanceViewModel,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val accounts by viewModel.allAssets.observeAsState(emptyList())
    var tick by remember { mutableIntStateOf(0) }
    val today = remember(tick) { LocalDate.now() }
    val periods = remember(accounts, today) {
        CreditCardInterestFreeCalculator.calculate(accounts.orEmpty(), today)
    }
    val longest = remember(periods) { CreditCardInterestFreeCalculator.longest(periods) }
    val dateFmt = remember { DateTimeFormatter.ofPattern("yyyy-MM-dd") }

    MiuixAdaptiveScaffold(title = "信用卡免息期速查", onBack = onBack) { paddingValues, listState ->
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
            item {
                MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = "今天 ${today.format(dateFmt)} 消费",
                            fontSize = 12.sp,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                        )
                        if (longest != null) {
                            Text(
                                text = "最长免息 ${longest.freeDays} 天：${longest.account.name}",
                                fontSize = 18.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = MiuixTheme.colorScheme.primary
                            )
                            Text(
                                text = "若今天入账，将于 ${longest.statementDate.format(dateFmt)} 出账，${longest.dueDate.format(dateFmt)} 到期还款。",
                                fontSize = 12.sp,
                                lineHeight = 18.sp,
                                color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                            )
                        } else {
                            Text(
                                text = "还没有可计算的信用账户",
                                fontSize = 16.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = MiuixTheme.colorScheme.onSurface
                            )
                            Text(
                                text = "请先在资产页编辑信用卡、花呗或白条等负债账户，在「信用账单与还款日」中启用账单日与还款日。",
                                fontSize = 12.sp,
                                lineHeight = 18.sp,
                                color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                            )
                        }
                        MiuixGlassTextButton(
                            text = "按今天重新计算",
                            onClick = { tick += 1 },
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            }

            if (periods.isNotEmpty()) {
                item {
                    Text(
                        text = "各卡今日免息期",
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.Medium,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        modifier = Modifier.padding(horizontal = 8.dp)
                    )
                }
            }

            periods.forEach { period ->
                item {
                    MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
                        Column(
                            modifier = Modifier.fillMaxWidth().padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = period.account.name,
                                    fontSize = 16.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MiuixTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = "免息 ${period.freeDays} 天",
                                    fontSize = 16.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = if (longest != null && longest.account.id == period.account.id) {
                                        MiuixTheme.colorScheme.primary
                                    } else {
                                        MiuixTheme.colorScheme.onSurface
                                    }
                                )
                            }
                            Text(
                                text = CreditCardBillingHelper.formatRuleShortText(period.account),
                                fontSize = 12.sp,
                                color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                            )
                            Text(
                                text = "本次账单日：${period.statementDate.format(dateFmt)}（${if (period.nextStatement) "下一期账单" else "本期账单"}）",
                                fontSize = 12.sp,
                                color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                            )
                            Text(
                                text = "到期还款日：${period.dueDate.format(dateFmt)}",
                                fontSize = 12.sp,
                                color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                            )
                            if (period.account.amount > 0.004) {
                                Text(
                                    text = "当前待还：${period.account.currencySymbol}${String.format(java.util.Locale.US, "%.2f", period.account.amount)}",
                                    fontSize = 12.sp,
                                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                                )
                            }
                        }
                    }
                }
            }

            item {
                MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
                    Text(
                        text = "计算口径：今天未过本月账单日（含账单日当天）计入本期账单；已过账单日计入下一期账单；账单日/还款日遇小月自动对齐月末。实际入账时间、银行宽限期和分期规则以发卡行为准，本页仅作速查。",
                        fontSize = 12.sp,
                        lineHeight = 18.sp,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        modifier = Modifier.fillMaxWidth().padding(16.dp)
                    )
                }
            }
        }
    }
}
