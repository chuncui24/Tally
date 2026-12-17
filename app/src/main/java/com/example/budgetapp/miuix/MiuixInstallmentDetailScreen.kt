package com.example.budgetapp.miuix

import android.content.Context
import android.widget.Toast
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.livedata.observeAsState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.budgetapp.BackupManager
import com.example.budgetapp.database.AssetAccount
import com.example.budgetapp.util.HapticUtils
import com.example.budgetapp.viewmodel.FinanceViewModel
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.LinearProgressIndicator
import top.yukonga.miuix.kmp.basic.ProgressIndicatorDefaults
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Delete
import top.yukonga.miuix.kmp.icon.symbol.Edit
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.window.WindowDialog
import java.util.Locale

object MiuixInstallmentDetailEntry {
    @JvmStatic
    fun attach(
        activity: AppCompatActivity,
        viewModel: FinanceViewModel,
        accountId: Int
    ) {
        val composeView = ComposeView(activity).apply {
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
            setContent {
                BudgetMiuixTheme {
                    MiuixInstallmentDetailScreen(
                        viewModel = viewModel,
                        accountId = accountId,
                        onBack = { activity.finish() }
                    )
                }
            }
        }
        activity.setContentView(composeView)
    }
}

@Composable
private fun MiuixInstallmentDetailScreen(
    viewModel: FinanceViewModel,
    accountId: Int,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val hostView = LocalView.current
    val allAssets by viewModel.allAssets.observeAsState(emptyList())
    val account = remember(allAssets, accountId) {
        allAssets.orEmpty().firstOrNull { it.id == accountId }
    }

    var showEditDialog by remember { mutableStateOf(false) }
    var showDeleteDialog by remember { mutableStateOf(false) }

    MiuixAdaptiveScaffold(
        title = "分期详情",
        onBack = onBack,
        actions = {
            if (account != null) {
                MiuixTopBarCircleButton(
                    symbol = MiuixIcons.Symbol.Edit,
                    contentDescription = "修改分期",
                    onClick = { showEditDialog = true }
                )
                MiuixTopBarCircleButton(
                    symbol = MiuixIcons.Symbol.Delete,
                    contentDescription = "删除分期",
                    onClick = { showDeleteDialog = true }
                )
            }
        }
    ) { contentPadding, _ ->
        if (account == null) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(contentPadding),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "加载分期信息中...",
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    fontSize = 14.sp
                )
            }
        } else {
            val showCurrency = remember(context) {
                context.getSharedPreferences("app_prefs", Context.MODE_PRIVATE)
                    .getBoolean("enable_currency", false)
            }
            val symbol = if (showCurrency) {
                account.currencySymbol?.takeIf { it.isNotEmpty() } ?: "¥"
            } else {
                ""
            }
            val paidList = account.paidInstallmentsList
            val paidCount = paidList.size
            val progress = if (account.totalInstallments > 0) {
                (paidCount.toFloat() / account.totalInstallments.toFloat()).coerceIn(0f, 1f)
            } else {
                0f
            }

            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .navigationBarsPadding(),
                contentPadding = PaddingValues(
                    start = 16.dp,
                    end = 16.dp,
                    top = contentPadding.calculateTopPadding() + 8.dp,
                    bottom = contentPadding.calculateBottomPadding() + 24.dp
                ),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                item(key = "hero_summary") {
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        cornerRadius = 22.dp
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 20.dp, vertical = 18.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Text(
                                text = account.name.orEmpty(),
                                fontSize = 18.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = MiuixTheme.colorScheme.onSurface
                            )
                            Text(
                                text = String.format(Locale.CHINA, "%s%.2f", symbol, account.totalAmount),
                                fontSize = 32.sp,
                                fontWeight = FontWeight.Bold,
                                color = MiuixTheme.colorScheme.onSurface
                            )
                            Text(
                                text = String.format(
                                    Locale.CHINA,
                                    "%d 期 · 每期 %s%.2f",
                                    account.totalInstallments,
                                    symbol,
                                    account.installmentAmount
                                ),
                                fontSize = 13.5.sp,
                                color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                            )
                            Spacer(modifier = Modifier.height(2.dp))
                            LinearProgressIndicator(
                                progress = progress,
                                modifier = Modifier.fillMaxWidth(),
                                height = 8.dp,
                                colors = ProgressIndicatorDefaults.progressIndicatorColors(
                                    foregroundColor = MiuixTheme.colorScheme.primary,
                                    backgroundColor = MiuixTheme.colorScheme.surfaceContainerHigh
                                )
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = String.format(
                                        Locale.CHINA,
                                        "已还 %d 期 (%s%.2f)",
                                        paidCount,
                                        symbol,
                                        account.paidAmount
                                    ),
                                    fontSize = 12.5.sp,
                                    color = MiuixTheme.colorScheme.primary
                                )
                                Text(
                                    text = String.format(
                                        Locale.CHINA,
                                        "剩余 %d 期 (%s%.2f)",
                                        account.remainingInstallments,
                                        symbol,
                                        account.remainingAmount
                                    ),
                                    fontSize = 12.5.sp,
                                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                                )
                            }
                        }
                    }
                }

                item(key = "period_grid") {
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        cornerRadius = 22.dp
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Text(
                                text = "还款期数",
                                fontSize = 15.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = MiuixTheme.colorScheme.onSurface
                            )
                            val totalPeriods = account.totalInstallments.coerceAtLeast(0)
                            val rows = (1..totalPeriods).chunked(4)
                            rows.forEach { rowPeriods ->
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    rowPeriods.forEach { period ->
                                        val isPaid = paidList.contains(period)
                                        val bg = if (isPaid) {
                                            MiuixTheme.colorScheme.primary
                                        } else {
                                            MiuixTheme.colorScheme.surfaceContainerHigh
                                        }
                                        val fg = if (isPaid) {
                                            MiuixTheme.colorScheme.onPrimary
                                        } else {
                                            MiuixTheme.colorScheme.onSurfaceVariantSummary
                                        }
                                        Box(
                                            modifier = Modifier
                                                .weight(1f)
                                                .height(48.dp)
                                                .clip(RoundedCornerShape(14.dp))
                                                .background(bg)
                                                .clickable {
                                                    HapticUtils.tap(hostView)
                                                    val updated = account.paidInstallmentsList.toMutableList()
                                                    if (updated.contains(period)) {
                                                        updated.remove(period)
                                                    } else {
                                                        updated.add(period)
                                                    }
                                                    account.setPaidInstallmentsList(updated)
                                                    account.amount = account.remainingAmount
                                                    viewModel.updateAsset(account)
                                                    BackupManager.triggerAutoUploadIfEnabled(context)
                                                },
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Text(
                                                text = "$period",
                                                fontSize = 15.sp,
                                                fontWeight = if (isPaid) FontWeight.SemiBold else FontWeight.Medium,
                                                color = fg
                                            )
                                        }
                                    }
                                    repeat(4 - rowPeriods.size) {
                                        Spacer(modifier = Modifier.weight(1f))
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showEditDialog && account != null) {
        EditInstallmentDialog(
            account = account,
            onDismiss = { showEditDialog = false },
            onSave = { newName, newPeriods, newAmount ->
                if (newPeriods != account.totalInstallments) {
                    val trimmed = account.paidInstallmentsList.filter { it <= newPeriods }
                    account.setPaidInstallmentsList(trimmed)
                }
                account.name = newName
                account.totalInstallments = newPeriods
                account.installmentAmount = newAmount
                account.amount = account.remainingAmount
                account.updateTime = System.currentTimeMillis()
                viewModel.updateAsset(account)
                BackupManager.triggerAutoUploadIfEnabled(context)
                Toast.makeText(context, "修改成功", Toast.LENGTH_SHORT).show()
                showEditDialog = false
            }
        )
    }

    if (showDeleteDialog && account != null) {
        WindowDialog(
            show = true,
            title = "删除分期",
            onDismissRequest = { showDeleteDialog = false }
        ) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                Text(
                    text = "确定要删除分期 \"${account.name}\" 吗？\n所有还款记录将被删除。",
                    fontSize = 14.5.sp,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    TextButton(
                        text = "取消",
                        onClick = { showDeleteDialog = false },
                        modifier = Modifier.weight(1f)
                    )
                    TextButton(
                        text = "删除",
                        onClick = {
                            viewModel.deleteAsset(account)
                            BackupManager.triggerAutoUploadIfEnabled(context)
                            Toast.makeText(context, "分期已删除", Toast.LENGTH_SHORT).show()
                            showDeleteDialog = false
                            onBack()
                        },
                        modifier = Modifier.weight(1f),
                        colors = ButtonDefaults.textButtonColorsPrimary()
                    )
                }
            }
        }
    }
}

@Composable
private fun EditInstallmentDialog(
    account: AssetAccount,
    onDismiss: () -> Unit,
    onSave: (String, Int, Double) -> Unit
) {
    val context = LocalContext.current
    var nameText by remember(account.id) { mutableStateOf(account.name.orEmpty()) }
    var periodsText by remember(account.id) { mutableStateOf(account.totalInstallments.toString()) }
    var amountText by remember(account.id) {
        mutableStateOf(String.format(Locale.US, "%.2f", account.installmentAmount))
    }

    val previewTotal = remember(periodsText, amountText) {
        val p = periodsText.trim().toIntOrNull() ?: 0
        val a = amountText.trim().toDoubleOrNull() ?: 0.0
        p * a
    }

    WindowDialog(
        show = true,
        title = "修改分期",
        onDismissRequest = onDismiss
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            MiuixOs4TextField(
                value = nameText,
                onValueChange = { nameText = it },
                label = "分期对象",
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            MiuixOs4TextField(
                value = periodsText,
                onValueChange = { periodsText = it },
                label = "总期数",
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                modifier = Modifier.fillMaxWidth()
            )
            MiuixOs4TextField(
                value = amountText,
                onValueChange = { amountText = it },
                label = "每期金额",
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                modifier = Modifier.fillMaxWidth()
            )
            Text(
                text = String.format(Locale.CHINA, "总金额：¥%.2f", previewTotal),
                fontSize = 13.5.sp,
                fontWeight = FontWeight.Medium,
                color = MiuixTheme.colorScheme.primary
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                TextButton(
                    text = "取消",
                    onClick = onDismiss,
                    modifier = Modifier.weight(1f)
                )
                TextButton(
                    text = "保存",
                    onClick = {
                        val name = nameText.trim()
                        val periods = periodsText.trim().toIntOrNull()
                        val amount = amountText.trim().toDoubleOrNull()
                        when {
                            name.isEmpty() -> Toast.makeText(context, "请输入分期对象名称", Toast.LENGTH_SHORT).show()
                            periods == null || periods <= 0 -> Toast.makeText(context, "总期数必须大于0", Toast.LENGTH_SHORT).show()
                            amount == null || amount <= 0.0 -> Toast.makeText(context, "每期金额必须大于0", Toast.LENGTH_SHORT).show()
                            else -> onSave(name, periods, amount)
                        }
                    },
                    modifier = Modifier.weight(1f),
                    colors = ButtonDefaults.textButtonColorsPrimary()
                )
            }
        }
    }
}
