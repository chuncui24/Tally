package com.example.budgetapp.miuix

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.livedata.observeAsState
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.ViewModelProvider
import com.example.budgetapp.database.AppDatabase
import com.example.budgetapp.database.AssetAccount
import com.example.budgetapp.database.EntryTemplate
import com.example.budgetapp.entrytemplate.EntryTemplateManager
import com.example.budgetapp.util.BookkeepingToastHelper
import com.example.budgetapp.util.LedgerManager
import com.example.budgetapp.util.TagManager
import com.example.budgetapp.viewmodel.FinanceViewModel
import com.example.budgetapp.widget.EntryTemplateWidget
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme
import java.math.BigDecimal
import java.math.RoundingMode
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * 模板确认页：桌面组件/模板入口只负责预填，用户确认后仍通过普通记账路径写入。
 * 默认不会静默入账，也不会未经确认扣减任何资产。
 */
class MiuixTemplateRecordActivity : ComponentActivity() {
    companion object {
        const val EXTRA_TEMPLATE_ID = "extra_template_id"

        @JvmStatic
        fun start(context: Context, templateId: Int) {
            context.startActivity(
                Intent(context, MiuixTemplateRecordActivity::class.java)
                    .putExtra(EXTRA_TEMPLATE_ID, templateId)
            )
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        MiuixViewStyler.applySystemBars(this)
        val templateId = intent.getIntExtra(EXTRA_TEMPLATE_ID, 0)
        val viewModel = ViewModelProvider(this)[FinanceViewModel::class.java]
        setContent {
            MiuixTemplateRecordScreen(templateId, viewModel, onFinish = { finish() })
        }
    }
}

@Composable
private fun MiuixTemplateRecordScreen(
    templateId: Int,
    viewModel: FinanceViewModel,
    onFinish: () -> Unit
) {
    val context = LocalContext.current
    val db = remember { AppDatabase.getDatabase(context) }
    var loaded by remember(templateId) { mutableStateOf(false) }
    var template by remember(templateId) { mutableStateOf<EntryTemplate?>(null) }
    LaunchedEffect(templateId) {
        template = withContext(Dispatchers.IO) {
            db.entryTemplateDao().getByIdSync(templateId)?.takeIf { !it.archived }
        }
        loaded = true
    }

    if (!loaded) {
        MiuixAdaptiveScaffold(title = "模板记账", onBack = onFinish) { paddingValues, _ ->
            Column(
                modifier = Modifier.fillMaxSize().padding(paddingValues).padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                Text(text = "正在读取模板…", color = MiuixTheme.colorScheme.onSurfaceVariantSummary)
            }
        }
        return
    }

    val t = template
    if (t == null) {
        MiuixAdaptiveScaffold(title = "模板记账", onBack = onFinish) { paddingValues, _ ->
            MiuixSubPageCard(
                modifier = Modifier.padding(paddingValues).padding(16.dp).fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(20.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text(
                        text = "这个模板不存在或已归档",
                        fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = MiuixTheme.colorScheme.onSurface
                    )
                    MiuixGlassTextButton("返回", onFinish, Modifier.fillMaxWidth(), primary = true)
                }
            }
        }
        return
    }

    val assets by viewModel.allAssets.observeAsState(emptyList())
    val activeAssets = remember(assets) { assets.filter { it.type == 0 || it.type == 1 || it.type == 2 } }
    var amountText by remember(t.id) {
        mutableStateOf(if (t.amount > 0.0001) String.format(Locale.US, "%.2f", t.amount) else "")
    }
    var assetId by remember(t.id) { mutableIntStateOf(t.assetId) }
    var remark by remember(t.id) { mutableStateOf(t.remark ?: "") }
    var saving by remember(t.id) { mutableStateOf(false) }
    val chosenAsset = activeAssets.firstOrNull { it.id == assetId }
    val effectiveAssetId = chosenAsset?.id ?: 0
    val symbol = chosenAsset?.currencySymbol?.takeIf { it.isNotBlank() } ?: t.currencySymbol ?: "¥"
    val kind = if (t.type == 0) "支出" else "收入"
    val amountHint = if (t.amount > 0.0001) "已预填，可按实际修改" else "这笔模板未固定金额，请输入"

    MiuixAdaptiveScaffold(title = "确认${t.name ?: "记账"}", onBack = onFinish) { paddingValues, _ ->
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                start = 12.dp,
                end = 12.dp,
                top = paddingValues.calculateTopPadding() + 8.dp,
                bottom = paddingValues.calculateBottomPadding() + 28.dp
            ),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = t.name ?: "记账模板",
                                fontSize = 18.sp,
                                fontWeight = FontWeight.Bold,
                                color = MiuixTheme.colorScheme.onSurface
                            )
                            Text(
                                text = kind,
                                fontSize = 12.sp,
                                color = if (t.type == 0) MiuixTheme.colorScheme.primary else MiuixTheme.colorScheme.error,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(MiuixTheme.colorScheme.primary.copy(alpha = 0.10f))
                                    .padding(horizontal = 9.dp, vertical = 4.dp)
                            )
                        }
                        Text(
                            text = listOf(
                                t.category ?: "",
                                t.subCategory ?: "",
                                if (t.excludeFromBudget && t.type == 0) "不计入预算" else ""
                            ).filter { it.isNotBlank() }.joinToString(" · "),
                            fontSize = 12.5.sp,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                        )
                        if (!t.tags.isNullOrBlank()) {
                            Text(
                                text = "#" + t.tags!!.replace(",", " #"),
                                fontSize = 12.sp,
                                color = MiuixTheme.colorScheme.primary
                            )
                        }
                    }
                }
            }

            item {
                MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        MiuixGlassTextField(
                            value = amountText,
                            onValueChange = { value ->
                                val clean = value.filter { it.isDigit() || it == '.' }
                                if (clean.length <= 12) amountText = clean
                            },
                            label = "本次金额（$symbol）",
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            modifier = Modifier.fillMaxWidth()
                        )
                        Text(
                            text = amountHint,
                            fontSize = 11.5.sp,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                        )
                        Text(
                            text = "扣款 / 入账账户（可选）",
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.Medium,
                            color = MiuixTheme.colorScheme.onSurface
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            val options: List<Pair<Int, String>> = listOf(0 to "不指定") +
                                activeAssets.map { a -> a.id to "${a.name} · ${a.currencySymbol ?: "¥"}" }
                            options.forEach { (id, label) ->
                                val selected = id == effectiveAssetId
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(50))
                                        .background(
                                            if (selected) MiuixTheme.colorScheme.primary.copy(alpha = 0.15f)
                                            else MiuixTheme.colorScheme.onSurface.copy(alpha = 0.06f)
                                        )
                                        .clickable(enabled = !saving) { assetId = id }
                                        .padding(horizontal = 12.dp, vertical = 7.dp)
                                ) {
                                    Text(
                                        text = label,
                                        fontSize = 12.5.sp,
                                        color = if (selected) MiuixTheme.colorScheme.primary else MiuixTheme.colorScheme.onSurface
                                    )
                                }
                            }
                        }
                        if (t.assetId != 0 && chosenAsset == null && activeAssets.isNotEmpty()) {
                            Text(
                                text = "原默认账户已不可用，本次不会默认关联它；请重新选择或保持不指定。",
                                fontSize = 11.5.sp,
                                color = MiuixTheme.colorScheme.error
                            )
                        }
                        MiuixGlassTextField(
                            value = remark,
                            onValueChange = { if (it.length <= 120) remark = it },
                            label = "本次备注（可修改）",
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            }

            item {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    MiuixGlassTextButton(
                        text = if (saving) "正在保存…" else "确认记一笔",
                        onClick = {
                            if (saving) {
                                return@MiuixGlassTextButton
                            }
                            val amount = try {
                                BigDecimal(amountText.trim()).setScale(2, RoundingMode.HALF_UP).toDouble()
                            } catch (_: Exception) {
                                -1.0
                            }
                            if (!(amount > 0.0) || amount > 999999999.99) {
                                Toast.makeText(context, "请输入大于 0 的有效金额", Toast.LENGTH_SHORT).show()
                                return@MiuixGlassTextButton
                            }
                            val now = System.currentTimeMillis()
                            val ledgerId = try {
                                LedgerManager.resolveInAppDefaultTargetLedgerIdSync(context)
                            } catch (_: Throwable) {
                                LedgerManager.DEFAULT_LEDGER_ID
                            }
                            val safeRemark = remark.trim()
                            val tx = try {
                                EntryTemplateManager.buildTransaction(
                                    t, amount, effectiveAssetId, now, ledgerId, symbol,
                                    t.note.orEmpty(), safeRemark
                                )
                            } catch (e: Throwable) {
                                Toast.makeText(context, e.message ?: "无法创建账单", Toast.LENGTH_SHORT).show()
                                return@MiuixGlassTextButton
                            }
                            saving = true
                            val merged = TagManager.mergeTagsWithRemark(TagManager.parseTags(t.tags), safeRemark)
                            TagManager.recordUsedTags(context, merged)
                            viewModel.addTransactionWithAssetSync(tx)
                            AppDatabase.databaseWriteExecutor.execute {
                                try {
                                    db.entryTemplateDao().markUsed(t.id, now)
                                    com.example.budgetapp.BackupManager.triggerAutoUploadIfEnabled(context)
                                    EntryTemplateWidget.refreshAllWidgets(context)
                                } catch (_: Throwable) {
                                }
                            }
                            BookkeepingToastHelper.show(
                                context, "模板记账", tx.type, tx.amount, tx.category, tx.subCategory, tx.remark
                            )
                            onFinish()
                        },
                        modifier = Modifier.fillMaxWidth(),
                        primary = true
                    )
                    Text(
                        text = "确认后按普通手动记账入账；如选择真实账户，将同步更新相应余额。",
                        fontSize = 11.5.sp,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        modifier = Modifier.padding(horizontal = 6.dp)
                    )
                }
            }
        }
    }
}
