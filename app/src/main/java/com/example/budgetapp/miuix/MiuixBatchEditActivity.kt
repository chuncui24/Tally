package com.example.budgetapp.miuix

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.livedata.observeAsState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.ViewModelProvider
import com.example.budgetapp.batch.BulkDeleteResult
import com.example.budgetapp.batch.BulkEditResult
import com.example.budgetapp.batch.BulkEditSpec
import com.example.budgetapp.batch.BulkTransactionManager
import com.example.budgetapp.batch.BulkUndoResult
import com.example.budgetapp.database.Transaction
import com.example.budgetapp.util.ThemeConfig
import com.example.budgetapp.viewmodel.FinanceViewModel
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Switch
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * 交易多选批量编辑页（Miuix / Compose）。
 *
 * - 只展示当前有效账本中 isSettled 的真实交易；不直接访问 Room，全部通过 FinanceViewModel.allTransactions 观察。
 * - 支持本地关键字过滤、全选当前结果 / 清空、逐行点击选择。
 * - 内联“批量修改”表单：五类字段各自独立开关，仅应用启用项。
 * - “删除所选”二次确认后由 BulkTransactionManager 逐笔校验并跳过复杂账单；返回可撤销时展示“撤销删除”。
 */
class MiuixBatchEditActivity : ComponentActivity() {

    companion object {
        private const val EXTRA_INITIAL_ID = "extra_initial_selection_id"

        @JvmStatic
        fun start(context: Context) {
            context.startActivity(Intent(context, MiuixBatchEditActivity::class.java))
        }

        /** 从明细长按进入时预选被长按的那一笔（若它属于当前有效账本且已结算）。 */
        @JvmStatic
        fun startWithSelection(context: Context, transactionId: Int) {
            context.startActivity(
                Intent(context, MiuixBatchEditActivity::class.java)
                    .putExtra(EXTRA_INITIAL_ID, transactionId)
            )
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        MiuixViewStyler.applySystemBars(this)
        val viewModel = ViewModelProvider(this)[FinanceViewModel::class.java]
        val initialSelectionId = intent.getIntExtra(EXTRA_INITIAL_ID, 0)
        setContent {
            MiuixBatchEditScreen(
                viewModel = viewModel,
                onBack = { finish() },
                initialSelectionId = initialSelectionId
            )
        }
    }
}

@Composable
private fun MiuixBatchEditScreen(
    viewModel: FinanceViewModel,
    onBack: () -> Unit,
    initialSelectionId: Int = 0
) {
    val context = LocalContext.current
    val appContext = remember { context.applicationContext }
    val prefs = remember { context.getSharedPreferences("app_prefs", Context.MODE_PRIVATE) }
    val showCurrency = remember { prefs.getBoolean("enable_currency", false) }
    val defaultSymbol = remember { prefs.getString("default_currency_symbol", "¥") ?: "¥" }
    val sym = if (showCurrency) defaultSymbol else ""
    val isDark = ThemeConfig.isMiuixEffectiveDark(context)
    val expenseColor = if (isDark) FinanceColors.GreenDark else FinanceColors.GreenLight
    val incomeColor = if (isDark) FinanceColors.RedDark else FinanceColors.RedLight
    val warningColor = if (isDark) FinanceColors.WarningDark else FinanceColors.WarningLight
    val dateFmt = remember { SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.CHINA) }
    val scope = rememberCoroutineScope()

    val allTransactions by viewModel.allTransactions.observeAsState(emptyList())
    val allAssets by viewModel.allAssets.observeAsState(emptyList())
    val assetMap = remember(allAssets) { allAssets.associateBy { it.id } }

    // 只展示当前有效账本中已结算的真实交易；未结算的预生成账单不进入列表也不可被选中。
    val settledList = remember(allTransactions) {
        allTransactions
            .filter { it.isSettled }
            .sortedWith(compareByDescending<Transaction> { it.date }.thenByDescending { it.id })
    }

    var keyword by remember { mutableStateOf("") }
    val trimmedKeyword = keyword.trim()
    val filteredList = remember(settledList, trimmedKeyword) {
        if (trimmedKeyword.isEmpty()) settledList else settledList.filter { matchesKeyword(it, trimmedKeyword) }
    }
    val visibleIds = remember(filteredList) { filteredList.map { it.id }.toSet() }

    var selectedIds by remember {
        mutableStateOf(if (initialSelectionId > 0) setOf(initialSelectionId) else emptySet())
    }
    // 任何时刻只允许操作当前可见（筛选结果内）的交易，避免隐藏筛选结果被误改/误删。
    val effectiveSelectedIds = remember(selectedIds, visibleIds) { selectedIds.intersect(visibleIds) }
    val selectedCount = effectiveSelectedIds.size

    var showEditPanel by remember { mutableStateOf(false) }
    var showDeleteConfirm by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var undoAvailable by remember { mutableStateOf(false) }
    var lastDeletedCount by remember { mutableStateOf(0) }

    var editCategoryEnabled by remember { mutableStateOf(false) }
    var editCategory by remember { mutableStateOf("") }
    var editSubCategoryEnabled by remember { mutableStateOf(false) }
    var editSubCategory by remember { mutableStateOf("") }
    var editTagsEnabled by remember { mutableStateOf(false) }
    var editTags by remember { mutableStateOf("") }
    var editRemarkEnabled by remember { mutableStateOf(false) }
    var editRemark by remember { mutableStateOf("") }
    var editExcludeEnabled by remember { mutableStateOf(false) }
    var editExcludeValue by remember { mutableStateOf(false) }

    // 筛选词或底层数据变化后，自动剔除已不可见的选中项。
    LaunchedEffect(visibleIds) {
        if (selectedIds.any { it !in visibleIds }) {
            selectedIds = selectedIds.filter { it in visibleIds }.toSet()
        }
    }
    LaunchedEffect(selectedCount) {
        if (selectedCount == 0) {
            showEditPanel = false
        }
    }

    fun toggleSelection(id: Int) {
        if (busy) return
        selectedIds = if (id in selectedIds) selectedIds - id else selectedIds + id
    }

    fun resetEditForm() {
        editCategoryEnabled = false
        editCategory = ""
        editSubCategoryEnabled = false
        editSubCategory = ""
        editTagsEnabled = false
        editTags = ""
        editRemarkEnabled = false
        editRemark = ""
        editExcludeEnabled = false
        editExcludeValue = false
    }

    fun buildEditSpec(): BulkEditSpec? {
        val spec = BulkEditSpec()
        if (editCategoryEnabled) {
            spec.hasCategory = true
            spec.category = editCategory
        }
        if (editSubCategoryEnabled) {
            spec.hasSubCategory = true
            spec.subCategory = editSubCategory
        }
        if (editTagsEnabled) {
            spec.hasTags = true
            spec.tags = editTags
        }
        if (editRemarkEnabled) {
            spec.hasRemark = true
            spec.remark = editRemark
        }
        if (editExcludeEnabled) {
            spec.hasExcludeFromBudget = true
            spec.excludeFromBudget = editExcludeValue
        }
        val error = spec.validate()
        if (error != null) {
            Toast.makeText(appContext, error, Toast.LENGTH_SHORT).show()
            return null
        }
        return spec
    }

    fun applyEdit() {
        if (busy) return
        if (effectiveSelectedIds.isEmpty()) {
            Toast.makeText(appContext, "请先选择要修改的交易", Toast.LENGTH_SHORT).show()
            return
        }
        val spec = buildEditSpec() ?: return
        val ids = effectiveSelectedIds.toList()
        busy = true
        BulkTransactionManager.applyEdits(
            appContext,
            ids,
            spec,
            BulkTransactionManager.Callback<BulkEditResult> { result ->
                busy = false
                Toast.makeText(appContext, result.message, Toast.LENGTH_LONG).show()
                if (result.failedCount == 0 && result.successCount > 0) {
                    selectedIds = emptySet()
                    showEditPanel = false
                    resetEditForm()
                }
            }
        )
    }

    fun confirmDelete() {
        if (busy) return
        if (effectiveSelectedIds.isEmpty()) {
            Toast.makeText(appContext, "请先选择要删除的交易", Toast.LENGTH_SHORT).show()
            return
        }
        showDeleteConfirm = false
        val ids = effectiveSelectedIds.toList()
        busy = true
        BulkTransactionManager.deleteEligible(
            appContext,
            ids,
            BulkTransactionManager.Callback<BulkDeleteResult> { result ->
                busy = false
                undoAvailable = result.undoAvailable && result.deletedCount > 0
                lastDeletedCount = result.deletedCount
                Toast.makeText(appContext, result.message, Toast.LENGTH_LONG).show()
                if (result.failedCount == 0 && result.deletedCount > 0) {
                    selectedIds = emptySet()
                    showEditPanel = false
                }
            }
        )
    }

    fun performUndo() {
        if (busy) return
        busy = true
        BulkTransactionManager.undoLastDelete(
            appContext,
            BulkTransactionManager.Callback<BulkUndoResult> { result ->
                busy = false
                // 无论成功、过期还是 id 冲突，本次尝试后都不再展示旧的撤销入口；消息由 Toast 明确说明。
                undoAvailable = false
                lastDeletedCount = 0
                Toast.makeText(appContext, result.message, Toast.LENGTH_LONG).show()
            }
        )
    }

    MiuixAdaptiveScaffold(title = "批量编辑", onBack = onBack) { paddingValues, listState ->
        Box(modifier = Modifier.fillMaxSize()) {
            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(
                    start = 12.dp,
                    end = 12.dp,
                    top = paddingValues.calculateTopPadding() + 10.dp,
                    bottom = paddingValues.calculateBottomPadding() + 172.dp
                ),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                // 顶部状态与筛选
                item(key = "summary") {
                    MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Text(
                                text = "已选 $selectedCount / 当前 ${filteredList.size}",
                                fontSize = 18.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = MiuixTheme.colorScheme.onSurface
                            )
                            Text(
                                text = "仅展示当前账本中已结算的真实交易 · 共 ${settledList.size} 笔" +
                                    if (trimmedKeyword.isNotEmpty()) " · 筛选结果 ${filteredList.size} 笔" else "",
                                fontSize = 12.sp,
                                lineHeight = 17.sp,
                                color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                            )
                            TextField(
                                value = keyword,
                                onValueChange = { keyword = it },
                                label = "搜索备注 / 分类 / 金额",
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                TextButton(
                                    text = "全选当前结果",
                                    onClick = {
                                        if (!busy) {
                                            selectedIds = filteredList.map { it.id }.toSet()
                                        }
                                    },
                                    modifier = Modifier.weight(1f),
                                    enabled = !busy && filteredList.isNotEmpty(),
                                    colors = ButtonDefaults.textButtonColorsPrimary()
                                )
                                TextButton(
                                    text = "清空",
                                    onClick = {
                                        if (!busy) {
                                            selectedIds = emptySet()
                                            showEditPanel = false
                                        }
                                    },
                                    modifier = Modifier.weight(1f),
                                    enabled = !busy && selectedCount > 0
                                )
                            }
                        }
                    }
                }

                // 内联批量修改表单
                if (showEditPanel && selectedCount > 0) {
                    item(key = "edit_panel") {
                        MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Text(
                                    text = "批量修改（已选 $selectedCount 笔）",
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MiuixTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = "仅应用已开启的项目；未开启字段保持原样。金额、账户、类型、日期、账本与报销金额不会被修改。批量修改仅作用于已结算的收入/支出交易，其它类型会自动跳过。",
                                    fontSize = 12.sp,
                                    lineHeight = 17.sp,
                                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                                )

                                EditSwitchRow(
                                    title = "分类",
                                    subtitle = "替换一级分类（启用后必填）",
                                    checked = editCategoryEnabled,
                                    onCheckedChange = { editCategoryEnabled = it }
                                )
                                if (editCategoryEnabled) {
                                    TextField(
                                        value = editCategory,
                                        onValueChange = { editCategory = it.replace("\n", "") },
                                        label = "新的一级分类",
                                        singleLine = true,
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                }

                                EditSwitchRow(
                                    title = "二级分类",
                                    subtitle = "替换二级分类；留空表示清空",
                                    checked = editSubCategoryEnabled,
                                    onCheckedChange = { editSubCategoryEnabled = it }
                                )
                                if (editSubCategoryEnabled) {
                                    TextField(
                                        value = editSubCategory,
                                        onValueChange = { editSubCategory = it.replace("\n", "") },
                                        label = "新的二级分类（留空清空）",
                                        singleLine = true,
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                }

                                EditSwitchRow(
                                    title = "标签",
                                    subtitle = "替换场景标签；逗号分隔，无需 #，留空表示清空",
                                    checked = editTagsEnabled,
                                    onCheckedChange = { editTagsEnabled = it }
                                )
                                if (editTagsEnabled) {
                                    TextField(
                                        value = editTags,
                                        onValueChange = { editTags = it.replace("\n", "") },
                                        label = "新标签（如：旅行,摄影；留空清空）",
                                        singleLine = true,
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                    Text(
                                        text = "保存时自动去掉 #、去重并限制为最多 5 个标签。",
                                        fontSize = 11.5.sp,
                                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                                    )
                                }

                                EditSwitchRow(
                                    title = "备注",
                                    subtitle = "替换备注文本；留空表示清空（不会自动改动标签）",
                                    checked = editRemarkEnabled,
                                    onCheckedChange = { editRemarkEnabled = it }
                                )
                                if (editRemarkEnabled) {
                                    TextField(
                                        value = editRemark,
                                        onValueChange = { editRemark = it.replace("\n", "") },
                                        label = "新备注（留空清空）",
                                        singleLine = true,
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                }

                                EditSwitchRow(
                                    title = "不计预算",
                                    subtitle = "设置这些账单是否计入预算",
                                    checked = editExcludeEnabled,
                                    onCheckedChange = { editExcludeEnabled = it }
                                )
                                if (editExcludeEnabled) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 4.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = "新值：${if (editExcludeValue) "不计入预算" else "计入预算"}",
                                                fontSize = 13.5.sp,
                                                color = MiuixTheme.colorScheme.onSurface
                                            )
                                            Text(
                                                text = if (editExcludeValue) "所选账单将标记为不计预算" else "所选账单将恢复计入预算",
                                                fontSize = 11.5.sp,
                                                color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                                            )
                                        }
                                        Switch(
                                            checked = editExcludeValue,
                                            onCheckedChange = { editExcludeValue = it }
                                        )
                                    }
                                }

                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    TextButton(
                                        text = "取消",
                                        onClick = {
                                            if (!busy) {
                                                showEditPanel = false
                                            }
                                        },
                                        modifier = Modifier.weight(1f),
                                        enabled = !busy
                                    )
                                    TextButton(
                                        text = "应用修改",
                                        onClick = { applyEdit() },
                                        modifier = Modifier.weight(1f),
                                        enabled = !busy,
                                        colors = ButtonDefaults.textButtonColorsPrimary()
                                    )
                                }
                            }
                        }
                    }
                }

                if (filteredList.isEmpty()) {
                    item(key = "empty") {
                        MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 20.dp, vertical = 36.dp),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Text(
                                    text = if (settledList.isEmpty()) {
                                        "当前账本暂无可批量编辑的已结算交易"
                                    } else {
                                        "没有匹配「$trimmedKeyword」的交易"
                                    },
                                    fontSize = 14.5.sp,
                                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                                )
                            }
                        }
                    }
                } else {
                    items(items = filteredList, key = { it.id }) { tx ->
                        val isSelected = tx.id in effectiveSelectedIds
                        val assetName = assetMap[tx.assetId]?.name
                        val remark = ThemeConfig.extractEditableRemark(tx.note, tx.remark)
                        val badges = localSkipBadges(tx, assetMap[tx.assetId]?.type)
                        val amountColor = when (tx.type) {
                            1 -> incomeColor
                            0 -> expenseColor
                            else -> MiuixTheme.colorScheme.onSurface
                        }
                        val prefix = when (tx.type) {
                            1 -> "+"
                            0 -> "-"
                            else -> ""
                        }
                        val dateText = remember(tx.date) { dateFmt.format(Date(tx.date)) }
                        val subParts = buildList {
                            add(dateText)
                            add(typeLabel(tx.type))
                            if (!assetName.isNullOrBlank()) add("账户：$assetName")
                            if (remark.isNotEmpty()) add("备注：$remark")
                        }

                        MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable(enabled = !busy) { toggleSelection(tx.id) }
                                    .padding(horizontal = 14.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.Top
                            ) {
                                SelectionCircle(
                                    selected = isSelected,
                                    modifier = Modifier.padding(top = 2.dp)
                                )
                                Spacer(Modifier.width(11.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Text(
                                            text = tx.category?.takeIf { it.isNotBlank() } ?: "未分类",
                                            fontSize = 15.5.sp,
                                            fontWeight = FontWeight.Medium,
                                            color = MiuixTheme.colorScheme.onSurface,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f, fill = false)
                                        )
                                        val subCategory = tx.subCategory.orEmpty().trim()
                                        if (subCategory.isNotEmpty()) {
                                            Spacer(Modifier.width(6.dp))
                                            Text(
                                                text = subCategory,
                                                fontSize = 11.sp,
                                                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                                modifier = Modifier
                                                    .clip(RoundedCornerShape(6.dp))
                                                    .background(MiuixTheme.colorScheme.onSurface.copy(alpha = 0.06f))
                                                    .padding(horizontal = 6.dp, vertical = 2.dp)
                                            )
                                        }
                                    }
                                    Spacer(Modifier.height(4.dp))
                                    Text(
                                        text = subParts.joinToString(" · "),
                                        fontSize = 12.sp,
                                        lineHeight = 16.sp,
                                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    if (!tx.tags.isNullOrBlank()) {
                                        Spacer(Modifier.height(4.dp))
                                        Text(
                                            text = "# " + tx.tags.orEmpty(),
                                            fontSize = 11.5.sp,
                                            color = MiuixTheme.colorScheme.primary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    if (badges.isNotEmpty()) {
                                        Spacer(Modifier.height(4.dp))
                                        Text(
                                            text = badges.joinToString(" · "),
                                            fontSize = 11.sp,
                                            lineHeight = 15.sp,
                                            color = warningColor,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                                Spacer(Modifier.width(10.dp))
                                Text(
                                    text = String.format(Locale.CHINA, "%s%s%.2f", prefix, sym, tx.amount),
                                    fontSize = 15.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = amountColor,
                                    maxLines = 1
                                )
                            }
                        }
                    }
                }
            }

            // 底部操作栏（悬浮在列表上方，列表底部预留了足够 contentPadding）
            MiuixSubPageCard(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp)
                    .padding(bottom = paddingValues.calculateBottomPadding() + 10.dp)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    if (undoAvailable) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "最近删除 $lastDeletedCount 笔，5 分钟内可撤销",
                                fontSize = 12.sp,
                                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                modifier = Modifier.weight(1f)
                            )
                            TextButton(
                                text = "撤销删除",
                                onClick = { performUndo() },
                                enabled = !busy,
                                colors = ButtonDefaults.textButtonColorsPrimary()
                            )
                        }
                    }
                    if (busy) {
                        Text(
                            text = if (undoAvailable) "正在撤销，请稍候…" else "正在处理，请稍候…",
                            fontSize = 12.sp,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        TextButton(
                            text = if (showEditPanel) "收起修改" else "批量修改",
                            onClick = {
                                if (!busy) {
                                    if (effectiveSelectedIds.isEmpty()) {
                                        Toast.makeText(appContext, "请先选择要修改的交易", Toast.LENGTH_SHORT).show()
                                    } else {
                                        showEditPanel = !showEditPanel
                                        if (showEditPanel) {
                                            scope.launch { listState.animateScrollToItem(0) }
                                        }
                                    }
                                }
                            },
                            modifier = Modifier.weight(1f),
                            enabled = !busy && selectedCount > 0,
                            colors = ButtonDefaults.textButtonColorsPrimary()
                        )
                        TextButton(
                            text = "删除所选",
                            onClick = {
                                if (!busy) {
                                    if (effectiveSelectedIds.isEmpty()) {
                                        Toast.makeText(appContext, "请先选择要删除的交易", Toast.LENGTH_SHORT).show()
                                    } else {
                                        showDeleteConfirm = true
                                    }
                                }
                            },
                            modifier = Modifier.weight(1f),
                            enabled = !busy && selectedCount > 0
                        )
                    }
                }
            }
        }

        // 二次确认删除弹窗
        WindowDialog(
            show = showDeleteConfirm,
            title = "确认删除所选账单？",
            summary = "仅简单收支且未报销/未退款的账单会被删除，其余自动跳过",
            onDismissRequest = {
                if (!busy) {
                    showDeleteConfirm = false
                }
            }
        ) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = "本次已选 $selectedCount 笔。删除时会逐笔重新校验：未结算、转账/借还、已报销/已退款、周期记账、按月摊销、已关联大件或存钱计划、涉及理财/分期账户等复杂账单会被自动跳过，不可删除的原因会在结果中提示。",
                    fontSize = 12.5.sp,
                    lineHeight = 18.sp,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                )
                Text(
                    text = "删除后 5 分钟内可撤销最近一次成功删除；若原账单 ID 已被占用或关联账户状态已变化，将放弃整批撤销并提示。",
                    fontSize = 12.sp,
                    lineHeight = 17.sp,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    TextButton(
                        text = "取消",
                        onClick = { showDeleteConfirm = false },
                        modifier = Modifier.weight(1f),
                        enabled = !busy
                    )
                    TextButton(
                        text = "确认删除",
                        onClick = { confirmDelete() },
                        modifier = Modifier.weight(1f),
                        enabled = !busy,
                        colors = ButtonDefaults.textButtonColorsPrimary()
                    )
                }
            }
        }
    }
}

@Composable
private fun EditSwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                fontSize = 14.5.sp,
                fontWeight = FontWeight.Medium,
                color = MiuixTheme.colorScheme.onSurface
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = subtitle,
                fontSize = 11.5.sp,
                lineHeight = 16.sp,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary
            )
        }
        Spacer(Modifier.width(12.dp))
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

@Composable
private fun SelectionCircle(
    selected: Boolean,
    modifier: Modifier = Modifier
) {
    val shape = CircleShape
    Box(
        modifier = modifier
            .size(22.dp)
            .clip(shape)
            .background(if (selected) MiuixTheme.colorScheme.primary else Color.Transparent)
            .border(
                width = 1.5.dp,
                color = if (selected) MiuixTheme.colorScheme.primary
                else MiuixTheme.colorScheme.onSurfaceVariantSummary.copy(alpha = 0.5f),
                shape = shape
            ),
        contentAlignment = Alignment.Center
    ) {
        if (selected) {
            Text(
                text = "✓",
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold,
                color = Color.White
            )
        }
    }
}

private fun matchesKeyword(tx: Transaction, query: String): Boolean {
    val q = query.trim()
    if (q.isEmpty()) return true
    val remark = ThemeConfig.extractEditableRemark(tx.note, tx.remark).orEmpty()
    val amount2 = String.format(Locale.CHINA, "%.2f", tx.amount)
    val amountGrouped = String.format(Locale.CHINA, "%,.2f", tx.amount)
    return tx.category.orEmpty().contains(q, ignoreCase = true) ||
        tx.subCategory.orEmpty().contains(q, ignoreCase = true) ||
        remark.contains(q, ignoreCase = true) ||
        tx.note.orEmpty().contains(q, ignoreCase = true) ||
        tx.remark.orEmpty().contains(q, ignoreCase = true) ||
        tx.tags.orEmpty().contains(q, ignoreCase = true) ||
        amount2.contains(q, ignoreCase = true) ||
        amountGrouped.contains(q, ignoreCase = true) ||
        tx.amount.toString().contains(q, ignoreCase = true)
}

private fun typeLabel(type: Int): String = when (type) {
    0 -> "支出"
    1 -> "收入"
    2 -> "转账"
    3 -> "负债借入"
    4 -> "借出"
    else -> "其他($type)"
}

/**
 * 仅用于列表提示的本地可判定跳过标记；最终是否可删仍以 Manager 在事务内重新读取和校验的结果为准。
 */
private fun localSkipBadges(tx: Transaction, linkedAssetType: Int?): List<String> {
    val badges = mutableListOf<String>()
    if (tx.type != 0 && tx.type != 1) {
        badges.add("转账/借还·批量操作跳过")
        return badges
    }
    if (tx.reimburseStatus == Transaction.REIMBURSE_DONE || tx.reimbursedAmount > 0.004) {
        badges.add("已报销/已退款·删除跳过")
    }
    if (tx.reimburseStatus != Transaction.REIMBURSE_NONE &&
        tx.reimburseStatus != Transaction.REIMBURSE_PENDING &&
        tx.reimburseStatus != Transaction.REIMBURSE_DONE
    ) {
        badges.add("报销状态异常·删除跳过")
    }
    if (tx.recurringRuleId > 0) {
        badges.add("周期账单·删除跳过")
    }
    if (tx.type == 0 && tx.amortizeMonths >= 2) {
        badges.add("按月摊销·删除跳过")
    }
    if (tx.assetId != 0 && linkedAssetType != null && linkedAssetType !in 0..2) {
        badges.add("理财/分期账户·删除跳过")
    }
    return badges
}
