package com.example.budgetapp.miuix

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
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
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.ViewModelProvider
import com.example.budgetapp.database.AppDatabase
import com.example.budgetapp.database.AssetAccount
import com.example.budgetapp.database.EntryTemplate
import com.example.budgetapp.entrytemplate.EntryTemplateManager
import com.example.budgetapp.util.CategoryManager
import com.example.budgetapp.util.ThemeConfig
import com.example.budgetapp.viewmodel.FinanceViewModel
import com.example.budgetapp.widget.EntryTemplateWidget
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme
import java.math.BigDecimal
import java.math.RoundingMode
import java.util.Locale

/**
 * 记账模板管理：保存“记一笔”的预设，不自动扣款。
 * 模板列表走 Room LiveData，增删改在后台线程，保存后刷新桌面模板组件。
 */
class MiuixEntryTemplateManagerActivity : ComponentActivity() {
    companion object {
        @JvmStatic
        fun start(context: Context) {
            context.startActivity(Intent(context, MiuixEntryTemplateManagerActivity::class.java))
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        MiuixViewStyler.applySystemBars(this)
        val viewModel = ViewModelProvider(this)[FinanceViewModel::class.java]
        setContent {
            MiuixEntryTemplateManagerScreen(viewModel = viewModel, onBack = { finish() })
        }
    }
}

@Composable
private fun MiuixEntryTemplateManagerScreen(
    viewModel: FinanceViewModel,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val db = remember { AppDatabase.getDatabase(context) }
    val assets by viewModel.allAssets.observeAsState(emptyList())
    val templates by db.entryTemplateDao().getActiveTemplatesLive().observeAsState(emptyList())
    var editing by remember { mutableStateOf<EntryTemplate?>(null) }
    var pendingArchive by remember { mutableStateOf<EntryTemplate?>(null) }

    val draft = editing
    if (draft != null) {
        MiuixEntryTemplateEditor(
            original = draft,
            assets = assets,
            onCancel = { editing = null },
            onSave = { ready ->
                val now = System.currentTimeMillis()
                ready.updatedAt = now
                AppDatabase.databaseWriteExecutor.execute {
                    try {
                        if (ready.id == 0) {
                            ready.createdAt = now
                            db.entryTemplateDao().insert(ready)
                        } else {
                            db.entryTemplateDao().update(ready)
                        }
                        com.example.budgetapp.BackupManager.triggerAutoUploadIfEnabled(context)
                        EntryTemplateWidget.refreshAllWidgets(context)
                        Handler(Looper.getMainLooper()).post {
                            Toast.makeText(context, "模板已保存", Toast.LENGTH_SHORT).show()
                            editing = null
                        }
                    } catch (e: Throwable) {
                        Handler(Looper.getMainLooper()).post {
                            Toast.makeText(context, "保存失败：${e.message ?: "请重试"}", Toast.LENGTH_LONG).show()
                        }
                    }
                }
            }
        )
        return
    }

    MiuixAdaptiveScaffold(title = "记账模板", onBack = onBack) { paddingValues, _ ->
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
                        Text(
                            text = "常用支出，一次保存，一按带出",
                            fontSize = 15.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = MiuixTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "模板只预填分类、账户、标签等信息；每次打开后都可以确认或修改金额。桌面组件最多展示最近使用的 3 个模板。",
                            fontSize = 12.sp,
                            lineHeight = 18.sp,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                        )
                        MiuixGlassTextButton(
                            text = "＋ 新建模板",
                            onClick = { editing = newTemplateDraft(context) },
                            modifier = Modifier.fillMaxWidth(),
                            primary = true
                        )
                    }
                }
            }

            val deleting = pendingArchive
            if (deleting != null) {
                item {
                    MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
                        Column(
                            modifier = Modifier.fillMaxWidth().padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = "归档「${deleting.name}」？",
                                fontSize = 14.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = MiuixTheme.colorScheme.onSurface
                            )
                            Text(
                                text = "归档后不再出现在模板列表和桌面组件中，已生成的账单不受影响。",
                                fontSize = 12.sp,
                                color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                MiuixGlassTextButton(
                                    text = "取消",
                                    onClick = { pendingArchive = null },
                                    modifier = Modifier.weight(1f)
                                )
                                MiuixGlassTextButton(
                                    text = "确认归档",
                                    onClick = {
                                        pendingArchive = null
                                        val now = System.currentTimeMillis()
                                        AppDatabase.databaseWriteExecutor.execute {
                                            db.entryTemplateDao().archive(deleting.id, now)
                                            com.example.budgetapp.BackupManager.triggerAutoUploadIfEnabled(context)
                                            EntryTemplateWidget.refreshAllWidgets(context)
                                        }
                                    },
                                    modifier = Modifier.weight(1f),
                                    primary = true
                                )
                            }
                        }
                    }
                }
            }

            if (templates.isEmpty()) {
                item {
                    MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
                        Column(
                            modifier = Modifier.fillMaxWidth().padding(28.dp, 32.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = "还没有记账模板",
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Medium,
                                color = MiuixTheme.colorScheme.onSurface
                            )
                            Text(
                                text = "先保存一个最常重复的消费，例如早餐、停车或通勤。",
                                fontSize = 12.sp,
                                color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                            )
                        }
                    }
                }
            } else {
                items(templates, key = { it.id }) { template ->
                    TemplateListCard(
                        template = template,
                        onUse = { MiuixTemplateRecordActivity.start(context, template.id) },
                        onEdit = { editing = copyTemplate(template) },
                        onArchive = { pendingArchive = template }
                    )
                }
            }
        }
    }
}

@Composable
private fun TemplateListCard(
    template: EntryTemplate,
    onUse: () -> Unit,
    onEdit: () -> Unit,
    onArchive: () -> Unit
) {
    MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(7.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = template.name ?: "未命名模板",
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = MiuixTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                Text(
                    text = if (template.type == 0) "支出" else "收入",
                    fontSize = 11.5.sp,
                    color = MiuixTheme.colorScheme.primary,
                    modifier = Modifier
                        .clip(RoundedCornerShape(7.dp))
                        .background(MiuixTheme.colorScheme.primary.copy(alpha = 0.12f))
                        .padding(horizontal = 8.dp, vertical = 3.dp)
                )
            }
            val amountText = if (template.amount > 0.0001) {
                String.format(Locale.CHINA, "%s%.2f", template.currencySymbol ?: "¥", template.amount)
            } else {
                "每次确认时输入金额"
            }
            Text(
                text = listOf(
                    template.category ?: "",
                    template.subCategory ?: "",
                    amountText
                ).filter { it.isNotBlank() }.joinToString(" · "),
                fontSize = 12.5.sp,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary
            )
            val extras = buildList {
                if (!template.tags.isNullOrBlank()) add("#" + template.tags!!.replace(",", " #"))
                if (template.type == 0 && template.excludeFromBudget) add("不计预算")
                if (template.usageCount > 0) add("已用 ${template.usageCount} 次")
            }.joinToString(" · ")
            if (extras.isNotEmpty()) {
                Text(
                    text = extras,
                    fontSize = 11.5.sp,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                MiuixGlassTextButton("用这个记一笔", onUse, Modifier.weight(1.4f), primary = true)
                MiuixGlassTextButton("编辑", onEdit, Modifier.weight(1f))
                MiuixGlassTextButton("归档", onArchive, Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun MiuixEntryTemplateEditor(
    original: EntryTemplate,
    assets: List<AssetAccount>,
    onCancel: () -> Unit,
    onSave: (EntryTemplate) -> Unit
) {
    val context = LocalContext.current
    val prefs = remember { context.getSharedPreferences("app_prefs", Context.MODE_PRIVATE) }
    val defaultSymbol = remember { prefs.getString("default_currency_symbol", "¥") ?: "¥" }
    val expenseCategories = remember { CategoryManager.getExpenseCategories(context) }
    val incomeCategories = remember { CategoryManager.getIncomeCategories(context) }

    var name by remember(original.id) { mutableStateOf(original.name ?: "") }
    var type by remember(original.id) { mutableIntStateOf(original.type) }
    var category by remember(original.id) { mutableStateOf(original.category ?: "") }
    var subCategory by remember(original.id) { mutableStateOf(original.subCategory ?: "") }
    var assetId by remember(original.id) { mutableIntStateOf(original.assetId) }
    var amountText by remember(original.id) {
        mutableStateOf(if (original.amount > 0.0001) String.format(Locale.US, "%.2f", original.amount) else "")
    }
    var tags by remember(original.id) { mutableStateOf(original.tags ?: "") }
    var note by remember(original.id) { mutableStateOf(original.note ?: "") }
    var remark by remember(original.id) { mutableStateOf(original.remark ?: "") }
    var excludeBudget by remember(original.id) { mutableStateOf(original.excludeFromBudget) }

    val categories = if (type == 0) expenseCategories else incomeCategories
    val subCategories = remember(category) {
        if (category.isBlank()) emptyList() else CategoryManager.getSubCategories(context, category)
    }
    LaunchedEffect(type) {
        if (category !in categories) {
            category = categories.firstOrNull().orEmpty()
            subCategory = ""
        }
    }
    LaunchedEffect(category) {
        if (subCategory.isNotEmpty() && subCategory !in subCategories) subCategory = ""
    }

    val activeAssets = remember(assets) { assets.filter { it.type == 0 || it.type == 1 || it.type == 2 } }
    val chosenAsset = activeAssets.firstOrNull { it.id == assetId }
    val symbol = chosenAsset?.currencySymbol?.takeIf { it.isNotBlank() } ?: defaultSymbol

    MiuixAdaptiveScaffold(
        title = if (original.id == 0) "新建模板" else "编辑模板",
        onBack = onCancel
    ) { paddingValues, _ ->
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
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        MiuixGlassTextField(
                            value = name,
                            onValueChange = { if (it.length <= 24) name = it },
                            label = "模板名称（如 早餐 / 停车）",
                            modifier = Modifier.fillMaxWidth()
                        )
                        EditorLabel("收支类型")
                        ChipStrip(
                            options = listOf(0 to "支出", 1 to "收入"),
                            selected = type,
                            onSelected = { next ->
                                type = next
                                category = (if (next == 0) expenseCategories else incomeCategories).firstOrNull().orEmpty()
                                subCategory = ""
                            }
                        )
                        MiuixGlassTextField(
                            value = amountText,
                            onValueChange = { value ->
                                val clean = value.filter { it.isDigit() || it == '.' }
                                if (clean.length <= 12) amountText = clean
                            },
                            label = "预设金额（留空 = 每次输入）",
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            modifier = Modifier.fillMaxWidth()
                        )
                        Text(
                            text = "币种：$symbol（跟随所选账户；未选账户时用默认币种）",
                            fontSize = 11.5.sp,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                        )
                    }
                }
            }

            item {
                MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        EditorLabel("分类")
                        ChipStrip(
                            options = categories.mapIndexed { index, label -> index to label },
                            selected = categories.indexOf(category),
                            onSelected = { index ->
                                category = categories.getOrNull(index).orEmpty()
                                subCategory = ""
                            }
                        )
                        if (subCategories.isNotEmpty()) {
                            EditorLabel("二级分类（可选）")
                            ChipStrip(
                                options = listOf(-1 to "不设") + subCategories.mapIndexed { index, label -> index to label },
                                selected = if (subCategory.isBlank()) -1 else subCategories.indexOf(subCategory),
                                onSelected = { index -> subCategory = if (index < 0) "" else subCategories.getOrNull(index).orEmpty() }
                            )
                        }
                        EditorLabel("默认账户（可选）")
                        ChipStrip(
                            options = listOf(0 to "不指定") + activeAssets.map { it.id to "${it.name} · ${it.currencySymbol ?: "¥"}" },
                            selected = assetId,
                            onSelected = { assetId = it }
                        )
                    }
                }
            }

            item {
                MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        MiuixGlassTextField(
                            value = tags,
                            onValueChange = { tags = it },
                            label = "标签（逗号分隔，可留空）",
                            modifier = Modifier.fillMaxWidth()
                        )
                        MiuixGlassTextField(
                            value = note,
                            onValueChange = { note = it },
                            label = "商户 / 用途（可留空，默认用模板名）",
                            modifier = Modifier.fillMaxWidth()
                        )
                        MiuixGlassTextField(
                            value = remark,
                            onValueChange = { remark = it },
                            label = "备注（可留空）",
                            modifier = Modifier.fillMaxWidth()
                        )
                        if (type == 0) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(MiuixTheme.colorScheme.onSurface.copy(alpha = 0.05f))
                                    .clickable { excludeBudget = !excludeBudget }
                                    .padding(horizontal = 12.dp, vertical = 11.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "这笔模板不计入预算",
                                    fontSize = 13.sp,
                                    color = MiuixTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = if (excludeBudget) "是" else "否",
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = if (excludeBudget) MiuixTheme.colorScheme.primary else MiuixTheme.colorScheme.onSurfaceVariantSummary
                                )
                            }
                        }
                    }
                }
            }

            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    MiuixGlassTextButton("取消", onCancel, Modifier.weight(1f))
                    MiuixGlassTextButton(
                        text = "保存模板",
                        onClick = {
                            val parsedAmount = if (amountText.isBlank()) {
                                0.0
                            } else {
                                try {
                                    BigDecimal(amountText.trim()).setScale(2, RoundingMode.HALF_UP).toDouble()
                                } catch (_: Exception) {
                                    -1.0
                                }
                            }
                            if (parsedAmount < 0.0) {
                                Toast.makeText(context, "请输入正确的预设金额，或留空", Toast.LENGTH_SHORT).show()
                            } else {
                                val edited = copyTemplate(original).apply {
                                    this.name = name.trim()
                                    this.type = type
                                    this.amount = parsedAmount
                                    this.category = category
                                    this.subCategory = subCategory
                                    this.assetId = if (chosenAsset != null) assetId else 0
                                    this.currencySymbol = symbol
                                    this.tags = EntryTemplateManager.normalizeTags(tags)
                                    this.note = note.trim()
                                    this.remark = remark.trim()
                                    this.excludeFromBudget = type == 0 && excludeBudget
                                }
                                val error = EntryTemplateManager.validateForSave(edited)
                                if (error != null) {
                                    Toast.makeText(context, error, Toast.LENGTH_SHORT).show()
                                } else {
                                    onSave(edited)
                                }
                            }
                        },
                        modifier = Modifier.weight(1f),
                        primary = true
                    )
                }
            }
        }
    }
}

@Composable
private fun EditorLabel(text: String) {
    Text(
        text = text,
        fontSize = 12.5.sp,
        fontWeight = FontWeight.Medium,
        color = MiuixTheme.colorScheme.onSurface
    )
}

@Composable
private fun ChipStrip(
    options: List<Pair<Int, String>>,
    selected: Int,
    onSelected: (Int) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        options.forEach { (value, label) ->
            val isSelected = value == selected
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .background(
                        if (isSelected) MiuixTheme.colorScheme.primary.copy(alpha = 0.15f)
                        else MiuixTheme.colorScheme.onSurface.copy(alpha = 0.06f)
                    )
                    .clickable { onSelected(value) }
                    .padding(horizontal = 12.dp, vertical = 7.dp)
            ) {
                Text(
                    text = label,
                    fontSize = 12.5.sp,
                    fontWeight = if (isSelected) FontWeight.Medium else FontWeight.Normal,
                    color = if (isSelected) MiuixTheme.colorScheme.primary else MiuixTheme.colorScheme.onSurface
                )
            }
        }
    }
}

private fun newTemplateDraft(context: Context): EntryTemplate {
    val prefs = context.getSharedPreferences("app_prefs", Context.MODE_PRIVATE)
    val symbol = prefs.getString("default_currency_symbol", "¥") ?: "¥"
    return EntryTemplate().apply {
        currencySymbol = symbol
        type = 0
        category = CategoryManager.getExpenseCategories(context).firstOrNull().orEmpty()
    }
}

private fun copyTemplate(source: EntryTemplate): EntryTemplate =
    EntryTemplate().also { copy ->
        copy.id = source.id
        copy.name = source.name ?: ""
        copy.type = source.type
        copy.amount = source.amount
        copy.category = source.category ?: ""
        copy.subCategory = source.subCategory ?: ""
        copy.assetId = source.assetId
        copy.currencySymbol = source.currencySymbol ?: "¥"
        copy.tags = source.tags ?: ""
        copy.note = source.note ?: ""
        copy.remark = source.remark ?: ""
        copy.excludeFromBudget = source.excludeFromBudget
        copy.usageCount = source.usageCount
        copy.lastUsedAt = source.lastUsedAt
        copy.sortOrder = source.sortOrder
        copy.createdAt = source.createdAt
        copy.updatedAt = source.updatedAt
        copy.archived = source.archived
    }
