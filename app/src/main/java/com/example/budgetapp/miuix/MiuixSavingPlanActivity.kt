package com.example.budgetapp.miuix

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.livedata.observeAsState
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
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
import androidx.core.view.WindowCompat
import com.example.budgetapp.database.AppDatabase
import com.example.budgetapp.database.AssetAccount
import com.example.budgetapp.database.SavingPlan
import com.example.budgetapp.database.SavingPlanDao
import com.example.budgetapp.database.SavingPlanEntry
import com.example.budgetapp.savingplan.SavingPlanCalculator
import com.example.budgetapp.savingplan.SavingPlanManager
import com.example.budgetapp.util.LedgerManager
import com.example.budgetapp.util.ThemeConfig
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.LinearProgressIndicator
import top.yukonga.miuix.kmp.basic.ProgressIndicatorDefaults
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.extra.SuperDropdown
import top.yukonga.miuix.kmp.theme.MiuixTheme
import java.math.BigDecimal
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * Structured saving plans: presets, editable rules, progress entries, and optional real asset
 * transfers. All persistence goes through [SavingPlanManager]; this Activity never touches Room on
 * the main thread and never moves money automatically.
 */
class MiuixSavingPlanActivity : ComponentActivity() {

    companion object {
        private const val EXTRA_PLAN_ID = "extra_saving_plan_id"

        @JvmStatic
        fun start(context: Context) {
            context.startActivity(Intent(context, MiuixSavingPlanActivity::class.java))
        }

        @JvmStatic
        fun startDetail(context: Context, planId: Int) {
            val intent = Intent(context, MiuixSavingPlanActivity::class.java).apply {
                putExtra(EXTRA_PLAN_ID, planId)
            }
            context.startActivity(intent)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        ThemeConfig.applyNightMode(this)
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        MiuixViewStyler.applySystemBars(this)
        val focusPlanId = intent.getIntExtra(EXTRA_PLAN_ID, 0)
        setContent {
            MiuixSavingPlanScreen(
                focusPlanId = focusPlanId,
                onBack = { finish() }
            )
        }
    }
}

private val FIXED_FREQUENCIES = listOf(
    SavingPlan.FREQ_DAILY,
    SavingPlan.FREQ_WEEKLY,
    SavingPlan.FREQ_BIWEEKLY,
    SavingPlan.FREQ_MONTHLY,
    SavingPlan.FREQ_QUARTERLY,
    SavingPlan.FREQ_YEARLY
)

private val SAVING_DATE_FORMATTER: DateTimeFormatter =
    DateTimeFormatter.ofPattern("yyyy-MM-dd", Locale.CHINA)

private val MONEY_INPUT_REGEX = Regex("^\\d{1,15}(\\.\\d{1,2})?$")

private data class MoneyPreview(val targetCents: Long?, val error: String?)

@Composable
private fun MiuixSavingPlanScreen(
    focusPlanId: Int,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val db = remember { AppDatabase.getDatabase(context) }
    val manager = remember { SavingPlanManager.getInstance(context) }
    val planDao = remember { db.savingPlanDao() }
    val prefs = remember { context.getSharedPreferences("app_prefs", Context.MODE_PRIVATE) }
    val defaultCurrency = remember {
        normalizeCurrencySymbol(prefs.getString("default_currency_symbol", SavingPlanCalculator.DEFAULT_CURRENCY))
    }

    val plans by remember { planDao.getVisiblePlansLive() }.observeAsState(initial = emptyList<SavingPlan>())
    val allAssets by remember { db.assetAccountDao().getAllAssets() }.observeAsState(initial = emptyList<AssetAccount>())

    var showCreateForm by remember { mutableStateOf(false) }
    var entryPlanId by remember { mutableStateOf<Int?>(null) }
    var entryDirection by remember { mutableIntStateOf(1) }
    var entryInitialCents by remember { mutableLongStateOf(0L) }
    var archivePlanId by remember { mutableStateOf<Int?>(null) }

    val entryPlan = entryPlanId?.let { id -> plans.firstOrNull { it.id == id } }
    val archivePlan = archivePlanId?.let { id -> plans.firstOrNull { it.id == id } }
    val nowMillis = System.currentTimeMillis()

    MiuixAdaptiveScaffold(
        title = "存钱计划",
        onBack = onBack
    ) { paddingValues, listState ->
        LaunchedEffect(plans, focusPlanId) {
            if (focusPlanId > 0) {
                val index = plans.indexOfFirst { it.id == focusPlanId }
                if (index >= 0) {
                    // item 0 is the create/header card; plan cards start at index 1.
                    listState.animateScrollToItem(index + 1)
                }
            }
        }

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
            item(key = "saving_plan_header") {
                if (!showCreateForm) {
                    MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Text(
                                text = "把目标拆成每一步",
                                fontSize = 17.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = MiuixTheme.colorScheme.onSurface
                            )
                            Text(
                                text = "按固定频率存钱，或自由设定目标。可只记录进度，也可关联真实资产账户转账；所有资金变动只会在你确认存取时发生，不会自动划款。",
                                fontSize = 12.5.sp,
                                color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                            )
                            TextButton(
                                text = "新建存钱计划",
                                onClick = { showCreateForm = true },
                                colors = ButtonDefaults.textButtonColorsPrimary(),
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    }
                } else {
                    CreatePlanForm(
                        manager = manager,
                        assets = allAssets,
                        defaultCurrency = defaultCurrency,
                        onCreated = { showCreateForm = false },
                        onCancel = { showCreateForm = false }
                    )
                }
            }

            if (plans.isEmpty()) {
                item(key = "saving_plan_empty") {
                    MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 20.dp, vertical = 34.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Text(
                                text = "还没有存钱计划",
                                fontSize = 14.5.sp,
                                fontWeight = FontWeight.Medium,
                                color = MiuixTheme.colorScheme.onSurface
                            )
                            Spacer(Modifier.height(8.dp))
                            Text(
                                text = "可以从 365 天递增、52 周挑战、12/36 存单或灵活目标开始。",
                                fontSize = 12.sp,
                                color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                            )
                        }
                    }
                }
            } else {
                items(items = plans, key = { it.id }) { plan ->
                    PlanCard(
                        plan = plan,
                        dao = planDao,
                        nowMillis = nowMillis,
                        onDeposit = { clicked, suggestedCents ->
                            entryPlanId = clicked.id
                            entryDirection = 1
                            entryInitialCents = suggestedCents
                        },
                        onWithdraw = { clicked ->
                            entryPlanId = clicked.id
                            entryDirection = -1
                            entryInitialCents = 0L
                        },
                        onPause = { clicked ->
                            manager.pausePlan(clicked.id, simpleResultCallback(context))
                        },
                        onResume = { clicked ->
                            manager.resumePlan(clicked.id, simpleResultCallback(context))
                        },
                        onArchive = { clicked ->
                            archivePlanId = clicked.id
                        }
                    )
                }
            }
        }

        if (entryPlan != null) {
            SavingPlanEntryDialog(
                plan = entryPlan,
                direction = entryDirection,
                initialCents = entryInitialCents,
                assets = allAssets,
                dao = planDao,
                manager = manager,
                onDismiss = { entryPlanId = null }
            )
        }

        if (archivePlan != null) {
            WindowDialog(
                show = true,
                title = "归档存钱计划",
                summary = "归档后「${archivePlan.name}」将从列表隐藏，已确认的存取记录和真实转账都会保留。",
                onDismissRequest = { archivePlanId = null }
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    TextButton(
                        text = "取消",
                        onClick = { archivePlanId = null },
                        modifier = Modifier.weight(1f)
                    )
                    TextButton(
                        text = "确认归档",
                        onClick = {
                            val id = archivePlan.id
                            archivePlanId = null
                            manager.archivePlan(id, simpleResultCallback(context))
                        },
                        colors = ButtonDefaults.textButtonColorsPrimary(),
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }
    }
}

@Composable
private fun PlanCard(
    plan: SavingPlan,
    dao: SavingPlanDao,
    nowMillis: Long,
    onDeposit: (SavingPlan, Long) -> Unit,
    onWithdraw: (SavingPlan) -> Unit,
    onPause: (SavingPlan) -> Unit,
    onResume: (SavingPlan) -> Unit,
    onArchive: (SavingPlan) -> Unit
) {
    val entries by remember(plan.id) { dao.getEntriesLive(plan.id) }
        .observeAsState(initial = emptyList<SavingPlanEntry>())

    val symbol = normalizeCurrencySymbol(plan.currencySymbol)
    val isFlexible = plan.ruleType == SavingPlan.RULE_FLEXIBLE
    val savedCents = entries.fold(0L) { acc, entry -> acc + entry.direction.toLong() * entry.amountCents }
    val netSavedCents = savedCents.coerceAtLeast(0L)
    val targetCents = plan.targetCents.coerceAtLeast(0L)
    val completedPeriods = entries.asSequence()
        .filter { it.direction == 1 && it.periodIndex > 0 }
        .map { it.periodIndex }
        .toSet()

    val next = if (isFlexible) {
        null
    } else {
        try {
            SavingPlanCalculator.nextInstallment(
                plan.ruleType, plan.frequency, plan.periodCount,
                plan.startAmountCents, plan.stepCents, plan.startDate,
                completedPeriods, nowMillis
            )
        } catch (e: IllegalArgumentException) {
            null
        }
    }

    val progress = when {
        targetCents > 0L -> (netSavedCents.toDouble() / targetCents.toDouble()).coerceIn(0.0, 1.0).toFloat()
        plan.status == SavingPlan.STATUS_COMPLETED -> 1f
        else -> 0f
    }
    val statusText = when (plan.status) {
        SavingPlan.STATUS_ACTIVE -> "进行中"
        SavingPlan.STATUS_PAUSED -> "已暂停"
        SavingPlan.STATUS_COMPLETED -> "已完成"
        SavingPlan.STATUS_ARCHIVED -> "已归档"
        else -> "未知"
    }
    val statusColor = if (plan.status == SavingPlan.STATUS_PAUSED) {
        MiuixTheme.colorScheme.onSurfaceVariantSummary
    } else {
        MiuixTheme.colorScheme.primary
    }
    val statusBackground = if (plan.status == SavingPlan.STATUS_PAUSED) {
        MiuixTheme.colorScheme.onSurface.copy(alpha = 0.06f)
    } else {
        MiuixTheme.colorScheme.primary.copy(alpha = 0.12f)
    }

    MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(9.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = plan.name,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = MiuixTheme.colorScheme.onSurface,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = SavingPlanCalculator.describeRule(plan.ruleType, plan.frequency, plan.periodCount),
                        fontSize = 12.sp,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                    )
                }
                Spacer(Modifier.width(8.dp))
                Text(
                    text = statusText,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Medium,
                    color = statusColor,
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(statusBackground)
                        .padding(horizontal = 8.dp, vertical = 3.dp)
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Bottom
            ) {
                Text(
                    text = "已存 ${formatMoney(netSavedCents, symbol)}",
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Medium,
                    color = MiuixTheme.colorScheme.onSurface
                )
                Text(
                    text = "目标 ${formatMoney(targetCents, symbol)}",
                    fontSize = 12.sp,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                )
            }

            LinearProgressIndicator(
                progress = progress,
                modifier = Modifier.fillMaxWidth(),
                height = 6.dp,
                colors = ProgressIndicatorDefaults.progressIndicatorColors(
                    foregroundColor = MiuixTheme.colorScheme.primary,
                    backgroundColor = MiuixTheme.colorScheme.primary.copy(alpha = 0.14f)
                )
            )

            when {
                plan.status == SavingPlan.STATUS_COMPLETED -> {
                    Text(
                        text = "目标已达成，计划已完成。归档后会保留全部历史记录。",
                        fontSize = 12.sp,
                        color = MiuixTheme.colorScheme.primary,
                        fontWeight = FontWeight.Medium
                    )
                }
                isFlexible -> {
                    Text(
                        text = "灵活目标 · 不设固定期数与日期，可随时按任意正金额存取",
                        fontSize = 12.sp,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                    )
                }
                next != null -> {
                    val overdue = next.overdue && plan.status == SavingPlan.STATUS_ACTIVE
                    Text(
                        text = "下一期：第 ${next.periodIndex}/${plan.periodCount} 期 · ${formatMoney(next.amountCents, symbol)} · ${formatDateMillis(next.dueDateMillis)}" +
                            if (overdue) " · 已逾期" else "",
                        fontSize = 12.sp,
                        fontWeight = if (overdue) FontWeight.Medium else FontWeight.Normal,
                        color = if (overdue) MiuixTheme.colorScheme.error else MiuixTheme.colorScheme.onSurfaceVariantSummary
                    )
                }
                else -> {
                    Text(
                        text = "全部 ${plan.periodCount} 期已确认",
                        fontSize = 12.sp,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                    )
                }
            }

            when (plan.status) {
                SavingPlan.STATUS_ACTIVE -> {
                    val canDeposit = isFlexible || next != null
                    val suggestedCents = if (isFlexible) {
                        (targetCents - netSavedCents).coerceAtLeast(0L)
                    } else {
                        next?.amountCents ?: 0L
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        TextButton(
                            text = "存一笔",
                            onClick = { onDeposit(plan, suggestedCents) },
                            enabled = canDeposit,
                            colors = ButtonDefaults.textButtonColorsPrimary(),
                            modifier = Modifier.weight(1f)
                        )
                        TextButton(
                            text = "取一笔",
                            onClick = { onWithdraw(plan) },
                            enabled = savedCents > 0L,
                            modifier = Modifier.weight(1f)
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        TextButton(
                            text = "暂停",
                            onClick = { onPause(plan) },
                            modifier = Modifier.weight(1f)
                        )
                        TextButton(
                            text = "归档",
                            onClick = { onArchive(plan) },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
                SavingPlan.STATUS_PAUSED -> {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        TextButton(
                            text = "继续",
                            onClick = { onResume(plan) },
                            colors = ButtonDefaults.textButtonColorsPrimary(),
                            modifier = Modifier.weight(1f)
                        )
                        TextButton(
                            text = "归档",
                            onClick = { onArchive(plan) },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
                SavingPlan.STATUS_COMPLETED -> {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Spacer(Modifier.weight(1f))
                        TextButton(
                            text = "归档",
                            onClick = { onArchive(plan) },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
                else -> Unit
            }
        }
    }
}

@Composable
private fun CreatePlanForm(
    manager: SavingPlanManager,
    assets: List<AssetAccount>,
    defaultCurrency: String,
    onCreated: () -> Unit,
    onCancel: () -> Unit
) {
    val context = LocalContext.current
    val presets = remember { SavingPlanCalculator.presets() }
    val presetTitles = remember(presets) { presets.map { it.title } }
    val frequencyLabels = remember { FIXED_FREQUENCIES.map { SavingPlanCalculator.frequencyLabel(it) } }
    val initialPreset = remember { presets.first() }

    var selectedPresetIndex by remember { mutableIntStateOf(0) }
    var name by remember { mutableStateOf(initialPreset.title) }
    var ruleType by remember { mutableStateOf(initialPreset.ruleType) }
    var frequency by remember {
        mutableStateOf(
            FIXED_FREQUENCIES.firstOrNull { it == initialPreset.frequency } ?: SavingPlan.FREQ_MONTHLY
        )
    }
    var periodCountText by remember {
        mutableStateOf(if (initialPreset.periodCount > 0) initialPreset.periodCount.toString() else "")
    }
    var startText by remember {
        mutableStateOf(if (initialPreset.startAmountCents > 0L) formatCentsPlain(initialPreset.startAmountCents) else "")
    }
    var stepText by remember {
        mutableStateOf(if (initialPreset.stepCents > 0L) formatCentsPlain(initialPreset.stepCents) else "")
    }
    var targetText by remember {
        mutableStateOf(if (initialPreset.targetCents > 0L) formatCentsPlain(initialPreset.targetCents) else "")
    }
    var currencyText by remember { mutableStateOf(defaultCurrency) }
    var sourceAssetId by remember { mutableIntStateOf(0) }
    var targetAssetId by remember { mutableIntStateOf(0) }
    var submitting by remember { mutableStateOf(false) }

    val isFlexible = ruleType == SavingPlan.RULE_FLEXIBLE
    val selectedPreset = presets.getOrNull(selectedPresetIndex) ?: initialPreset
    val preview = computePreview(ruleType, frequency, periodCountText, startText, stepText, targetText)
    val normalizedPlanCurrency = normalizeCurrencySymbol(currencyText)

    val eligibleAccounts = remember(assets, normalizedPlanCurrency) {
        assets.filter {
            (it.type == 0 || it.type == 3) &&
                normalizeCurrencySymbol(it.currencySymbol) == normalizedPlanCurrency
        }
    }
    val accountItems = remember(eligibleAccounts, normalizedPlanCurrency) {
        listOf("不设置（仅记进度）") + eligibleAccounts.map {
            "${accountDisplayName(it)} · ${formatAssetBalance(it.amount, normalizedPlanCurrency)}"
        }
    }
    val activeSourceId = eligibleAccounts.firstOrNull { it.id == sourceAssetId }?.id ?: 0
    val activeTargetId = eligibleAccounts.firstOrNull { it.id == targetAssetId }?.id ?: 0
    val selectedSourceIndex = if (activeSourceId > 0) {
        eligibleAccounts.indexOfFirst { it.id == activeSourceId } + 1
    } else {
        0
    }
    val selectedTargetIndex = if (activeTargetId > 0) {
        eligibleAccounts.indexOfFirst { it.id == activeTargetId } + 1
    } else {
        0
    }

    MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = "新建存钱计划",
                fontSize = 16.sp,
                fontWeight = FontWeight.SemiBold,
                color = MiuixTheme.colorScheme.onSurface
            )

            SuperDropdown(
                title = "选择模板",
                items = presetTitles,
                selectedIndex = selectedPresetIndex.coerceIn(0, presetTitles.lastIndex),
                onSelectedIndexChange = { index ->
                    if (index in presets.indices) {
                        val preset = presets[index]
                        selectedPresetIndex = index
                        name = preset.title
                        ruleType = preset.ruleType
                        frequency = if (preset.frequency == SavingPlan.FREQ_FLEXIBLE) {
                            SavingPlan.FREQ_MONTHLY
                        } else {
                            preset.frequency
                        }
                        periodCountText = if (preset.periodCount > 0) preset.periodCount.toString() else ""
                        startText = if (preset.startAmountCents > 0L) formatCentsPlain(preset.startAmountCents) else ""
                        stepText = if (preset.stepCents > 0L) formatCentsPlain(preset.stepCents) else ""
                        targetText = if (preset.targetCents > 0L) formatCentsPlain(preset.targetCents) else ""
                    }
                }
            )
            Text(
                text = selectedPreset.description,
                fontSize = 12.sp,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                modifier = Modifier.padding(horizontal = 4.dp)
            )

            TextField(
                value = name,
                onValueChange = { if (!submitting) name = it.replace("\n", "") },
                label = "计划名称",
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )

            if (!isFlexible) {
                val selectedFrequencyIndex = FIXED_FREQUENCIES.indexOf(frequency).coerceAtLeast(0)
                SuperDropdown(
                    title = "存钱频率",
                    items = frequencyLabels,
                    selectedIndex = selectedFrequencyIndex.coerceIn(0, frequencyLabels.lastIndex),
                    onSelectedIndexChange = { index ->
                        FIXED_FREQUENCIES.getOrNull(index)?.let { frequency = it }
                    }
                )
                TextField(
                    value = startText,
                    onValueChange = { if (!submitting) startText = sanitizeMoneyInput(it) },
                    label = when (ruleType) {
                        SavingPlan.RULE_FIXED -> "每期金额（元）"
                        SavingPlan.RULE_INCREASE -> "首期金额（元）"
                        else -> "首期金额（元）"
                    },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier.fillMaxWidth()
                )
                if (ruleType == SavingPlan.RULE_INCREASE || ruleType == SavingPlan.RULE_DECREASE) {
                    TextField(
                        value = stepText,
                        onValueChange = { if (!submitting) stepText = sanitizeMoneyInput(it) },
                        label = if (ruleType == SavingPlan.RULE_INCREASE) "每期递增金额（元，可为 0）" else "每期递减金额（元，可为 0）",
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                TextField(
                    value = periodCountText,
                    onValueChange = { if (!submitting) periodCountText = sanitizeDigits(it) },
                    label = "期数（1-1000）",
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.fillMaxWidth()
                )
            } else {
                Text(
                    text = "灵活目标不设固定期数、频率和到期日，可随时按任意正金额存取。",
                    fontSize = 12.5.sp,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                )
            }

            TextField(
                value = if (isFlexible) targetText else preview.targetCents?.let { formatCentsPlain(it) } ?: "",
                onValueChange = { if (isFlexible && !submitting) targetText = sanitizeMoneyInput(it) },
                label = if (isFlexible) "目标金额（元）" else "目标金额（自动计算，元）",
                singleLine = true,
                readOnly = !isFlexible,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                modifier = Modifier.fillMaxWidth()
            )
            Text(
                text = preview.error ?: if (isFlexible) {
                    "填写你希望达成的目标金额，后续可自由存取。"
                } else {
                    "固定期数计划的总目标按每期金额自动求和，不能手动修改。"
                },
                fontSize = 12.sp,
                color = if (preview.error != null) MiuixTheme.colorScheme.error else MiuixTheme.colorScheme.onSurfaceVariantSummary,
                modifier = Modifier.padding(horizontal = 4.dp)
            )

            TextField(
                value = currencyText,
                onValueChange = {
                    if (!submitting) {
                        currencyText = it.replace("\n", "").take(8)
                        sourceAssetId = 0
                        targetAssetId = 0
                    }
                },
                label = "币种符号",
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )

            Text(
                text = "真实转账账户（可选）",
                fontSize = 13.sp,
                fontWeight = FontWeight.Medium,
                color = MiuixTheme.colorScheme.onSurface
            )
            Text(
                text = "仅列出与计划币种相同、类型为资产或理财的账户。不设置时计划仍可正常只记进度；真实转账仅在确认存取时发生。",
                fontSize = 12.sp,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary
            )
            SuperDropdown(
                title = "资金来源账户",
                items = accountItems,
                selectedIndex = selectedSourceIndex.coerceIn(0, accountItems.lastIndex),
                onSelectedIndexChange = { index ->
                    sourceAssetId = eligibleAccounts.getOrNull(index - 1)?.id ?: 0
                }
            )
            SuperDropdown(
                title = "目标账户",
                items = accountItems,
                selectedIndex = selectedTargetIndex.coerceIn(0, accountItems.lastIndex),
                onSelectedIndexChange = { index ->
                    targetAssetId = eligibleAccounts.getOrNull(index - 1)?.id ?: 0
                }
            )
            if (activeSourceId > 0 && activeSourceId == activeTargetId) {
                Text(
                    text = "资金来源账户和目标账户不能相同。",
                    fontSize = 12.sp,
                    color = MiuixTheme.colorScheme.error,
                    modifier = Modifier.padding(horizontal = 4.dp)
                )
            } else if ((activeSourceId == 0) != (activeTargetId == 0)) {
                Text(
                    text = "请同时选择资金来源账户和目标账户，或都保持不设置。",
                    fontSize = 12.sp,
                    color = MiuixTheme.colorScheme.error,
                    modifier = Modifier.padding(horizontal = 4.dp)
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                TextButton(
                    text = "取消",
                    onClick = onCancel,
                    enabled = !submitting,
                    modifier = Modifier.weight(1f)
                )
                TextButton(
                    text = if (submitting) "创建中…" else "创建计划",
                    onClick = {
                        if (submitting) return@TextButton
                        val currentPreview = computePreview(
                            ruleType, frequency, periodCountText, startText, stepText, targetText
                        )
                        val computedTarget = currentPreview.targetCents
                        if (name.isBlank()) {
                            Toast.makeText(context.applicationContext, "请输入计划名称", Toast.LENGTH_SHORT).show()
                            return@TextButton
                        }
                        if (computedTarget == null || currentPreview.error != null) {
                            Toast.makeText(
                                context.applicationContext,
                                currentPreview.error ?: "请检查计划金额与期数",
                                Toast.LENGTH_SHORT
                            ).show()
                            return@TextButton
                        }
                        if (!isFlexible) {
                            if (yuanToCents(startText) == null || periodCountText.toIntOrNull() == null) {
                                Toast.makeText(context.applicationContext, "请检查起始金额与期数", Toast.LENGTH_SHORT).show()
                                return@TextButton
                            }
                            if (ruleType != SavingPlan.RULE_FIXED && stepText.isNotBlank() && yuanToCents(stepText) == null) {
                                Toast.makeText(context.applicationContext, "请输入有效的递增/递减金额", Toast.LENGTH_SHORT).show()
                                return@TextButton
                            }
                        }
                        if (isFlexible && (yuanToCents(targetText) ?: 0L) <= 0L) {
                            Toast.makeText(context.applicationContext, "目标金额必须大于 0", Toast.LENGTH_SHORT).show()
                            return@TextButton
                        }
                        if (activeSourceId != 0 && activeSourceId == activeTargetId) {
                            Toast.makeText(context.applicationContext, "资金来源账户和目标账户不能相同", Toast.LENGTH_SHORT).show()
                            return@TextButton
                        }
                        if ((activeSourceId == 0) != (activeTargetId == 0)) {
                            Toast.makeText(context.applicationContext, "请同时选择两个转账账户，或都保持不设置", Toast.LENGTH_SHORT).show()
                            return@TextButton
                        }

                        val draft = SavingPlan()
                        draft.name = name.trim()
                        draft.ruleType = ruleType
                        draft.preset = selectedPreset.id
                        draft.frequency = if (isFlexible) SavingPlan.FREQ_FLEXIBLE else frequency
                        draft.periodCount = if (isFlexible) 0 else (periodCountText.toIntOrNull() ?: 0)
                        draft.startAmountCents = if (isFlexible) 0L else (yuanToCents(startText) ?: 0L)
                        draft.stepCents = if (isFlexible || ruleType == SavingPlan.RULE_FIXED) {
                            0L
                        } else {
                            if (stepText.isBlank()) 0L else (yuanToCents(stepText) ?: 0L)
                        }
                        draft.targetCents = computedTarget
                        draft.currencySymbol = normalizeCurrencySymbol(currencyText)
                        draft.startDate = if (isFlexible) {
                            0L
                        } else {
                            SavingPlanCalculator.startOfTodayMillis(System.currentTimeMillis())
                        }
                        draft.sourceAssetId = activeSourceId
                        draft.targetAssetId = activeTargetId

                        submitting = true
                        manager.createPlan(draft, object : SavingPlanManager.Callback {
                            override fun onResult(result: SavingPlanManager.Result) {
                                submitting = false
                                Toast.makeText(context.applicationContext, result.message, Toast.LENGTH_SHORT).show()
                                if (result.ok) onCreated()
                            }
                        })
                    },
                    enabled = !submitting,
                    colors = ButtonDefaults.textButtonColorsPrimary(),
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }
}

@Composable
private fun SavingPlanEntryDialog(
    plan: SavingPlan,
    direction: Int,
    initialCents: Long,
    assets: List<AssetAccount>,
    dao: SavingPlanDao,
    manager: SavingPlanManager,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val entries by remember(plan.id) { dao.getEntriesLive(plan.id) }
        .observeAsState(initial = emptyList<SavingPlanEntry>())

    val symbol = normalizeCurrencySymbol(plan.currencySymbol)
    val isFlexible = plan.ruleType == SavingPlan.RULE_FLEXIBLE
    val savedCents = entries.fold(0L) { acc, entry -> acc + entry.direction.toLong() * entry.amountCents }
    val completedPeriods = entries.asSequence()
        .filter { it.direction == 1 && it.periodIndex > 0 }
        .map { it.periodIndex }
        .toSet()
    val next = if (!isFlexible && direction == 1) {
        try {
            SavingPlanCalculator.nextInstallment(
                plan.ruleType, plan.frequency, plan.periodCount,
                plan.startAmountCents, plan.stepCents, plan.startDate,
                completedPeriods, System.currentTimeMillis()
            )
        } catch (e: IllegalArgumentException) {
            null
        }
    } else {
        null
    }

    val planSource = assets.firstOrNull { it.id == plan.sourceAssetId }
    val planTarget = assets.firstOrNull { it.id == plan.targetAssetId }
    val transferIssue = transferAccountIssue(planSource, planTarget)
    val transferReady = transferIssue == null

    var amountText by remember(plan.id, direction, initialCents) {
        mutableStateOf(if (initialCents > 0L) formatCentsPlain(initialCents) else "")
    }
    var noteText by remember(plan.id, direction) { mutableStateOf("") }
    var useTransfer by remember(plan.id, direction) { mutableStateOf(false) }
    var submitting by remember { mutableStateOf(false) }

    LaunchedEffect(transferReady) {
        if (!transferReady) useTransfer = false
    }

    val actionTitle = if (direction == 1) "存一笔" else "取一笔"
    val canAttempt = !submitting && !(direction == 1 && !isFlexible && next == null)

    WindowDialog(
        show = true,
        title = actionTitle,
        summary = "${plan.name} · ${SavingPlanCalculator.describeRule(plan.ruleType, plan.frequency, plan.periodCount)}",
        onDismissRequest = { if (!submitting) onDismiss() }
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            when {
                direction == 1 && !isFlexible -> {
                    if (next != null) {
                        Text(
                            text = "第 ${next.periodIndex}/${plan.periodCount} 期 · 建议金额 ${formatMoney(next.amountCents, symbol)} · 到期日 ${formatDateMillis(next.dueDateMillis)}",
                            fontSize = 12.sp,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                        )
                    } else {
                        Text(
                            text = "当前计划没有待存入的固定期数。",
                            fontSize = 12.sp,
                            color = MiuixTheme.colorScheme.error
                        )
                    }
                }
                direction == -1 -> {
                    Text(
                        text = "计划当前已存 ${formatMoney(savedCents.coerceAtLeast(0L), symbol)}，取出金额不能超过已存金额。",
                        fontSize = 12.sp,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                    )
                }
                else -> {
                    Text(
                        text = "灵活目标当前已存 ${formatMoney(savedCents.coerceAtLeast(0L), symbol)}，本次可存入任意正金额。",
                        fontSize = 12.sp,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                    )
                }
            }

            TextField(
                value = amountText,
                onValueChange = { if (!submitting) amountText = sanitizeMoneyInput(it) },
                label = if (direction == 1) "存入金额（元）" else "取出金额（元）",
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                modifier = Modifier.fillMaxWidth()
            )

            Text(
                text = "记账方式",
                fontSize = 12.5.sp,
                fontWeight = FontWeight.Medium,
                color = MiuixTheme.colorScheme.onSurface
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                TextButton(
                    text = "只记进度",
                    onClick = { if (!submitting) useTransfer = false },
                    enabled = !submitting,
                    colors = if (!useTransfer) ButtonDefaults.textButtonColorsPrimary() else ButtonDefaults.textButtonColors(),
                    modifier = Modifier.weight(1f)
                )
                TextButton(
                    text = "真实资产转账",
                    onClick = { if (!submitting && transferReady) useTransfer = true },
                    enabled = !submitting && transferReady,
                    colors = if (useTransfer) ButtonDefaults.textButtonColorsPrimary() else ButtonDefaults.textButtonColors(),
                    modifier = Modifier.weight(1f)
                )
            }

            if (!transferReady) {
                Text(
                    text = (transferIssue ?: "该计划未配置可用的转账账户") + "；仍可选择只记进度。",
                    fontSize = 12.sp,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                )
            } else if (useTransfer) {
                val actualFrom = if (direction == 1) planSource else planTarget
                val actualTo = if (direction == 1) planTarget else planSource
                if (actualFrom != null && actualTo != null) {
                    Text(
                        text = "真实转账方向：${accountDisplayName(actualFrom)} → ${accountDisplayName(actualTo)}",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                        color = MiuixTheme.colorScheme.onSurface
                    )
                    Text(
                        text = "转出账户当前余额 ${formatAssetBalance(actualFrom.amount, normalizeCurrencySymbol(actualFrom.currencySymbol))}；确认后将生成一笔不计入预算的「资产互转」记录。",
                        fontSize = 12.sp,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                    )
                }
            } else {
                Text(
                    text = "只更新计划进度：不会改变任何资产余额，也不会生成交易记录。",
                    fontSize = 12.sp,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                )
            }

            TextField(
                value = noteText,
                onValueChange = { if (!submitting) noteText = it.replace("\n", "") },
                label = "备注（选填）",
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                TextButton(
                    text = "取消",
                    onClick = { if (!submitting) onDismiss() },
                    enabled = !submitting,
                    modifier = Modifier.weight(1f)
                )
                TextButton(
                    text = if (submitting) "处理中…" else if (direction == 1) "确认存入" else "确认取出",
                    onClick = {
                        if (submitting) return@TextButton
                        val amountCents = yuanToCents(amountText)
                        if (amountCents == null || amountCents <= 0L) {
                            Toast.makeText(context.applicationContext, "请输入大于 0 且最多两位小数的金额", Toast.LENGTH_SHORT).show()
                            return@TextButton
                        }
                        if (direction == 1 && !isFlexible && next == null) {
                            Toast.makeText(context.applicationContext, "当前计划没有待存入的固定期数", Toast.LENGTH_SHORT).show()
                            return@TextButton
                        }
                        if (direction == -1 && amountCents > savedCents) {
                            Toast.makeText(context.applicationContext, "取出金额不能超过计划已存金额", Toast.LENGTH_SHORT).show()
                            return@TextButton
                        }
                        if (useTransfer && !transferReady) {
                            Toast.makeText(
                                context.applicationContext,
                                transferIssue ?: "账户不满足真实转账条件",
                                Toast.LENGTH_SHORT
                            ).show()
                            return@TextButton
                        }

                        val periodIndex = if (direction == 1 && !isFlexible) next?.periodIndex ?: 0 else 0
                        val ledgerId = try {
                            val activeLedger = LedgerManager.getActiveLedgerId(context)
                            if (activeLedger > 0L) activeLedger else LedgerManager.DEFAULT_LEDGER_ID
                        } catch (e: Throwable) {
                            LedgerManager.DEFAULT_LEDGER_ID
                        }
                        submitting = true
                        manager.confirmEntry(
                            plan.id,
                            periodIndex,
                            amountCents,
                            direction,
                            System.currentTimeMillis(),
                            useTransfer,
                            ledgerId,
                            noteText.trim(),
                            object : SavingPlanManager.Callback {
                                override fun onResult(result: SavingPlanManager.Result) {
                                    submitting = false
                                    Toast.makeText(context.applicationContext, result.message, Toast.LENGTH_SHORT).show()
                                    if (result.ok) onDismiss()
                                }
                            }
                        )
                    },
                    enabled = canAttempt,
                    colors = ButtonDefaults.textButtonColorsPrimary(),
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }
}

// -------------------------------------------------------------------------------------------------
// Formatting, parsing and small helpers
// -------------------------------------------------------------------------------------------------

private fun simpleResultCallback(context: Context): SavingPlanManager.Callback {
    return object : SavingPlanManager.Callback {
        override fun onResult(result: SavingPlanManager.Result) {
            Toast.makeText(context.applicationContext, result.message, Toast.LENGTH_SHORT).show()
        }
    }
}

private fun computePreview(
    ruleType: String,
    frequency: String,
    periodCountText: String,
    startText: String,
    stepText: String,
    targetText: String
): MoneyPreview {
    if (ruleType == SavingPlan.RULE_FLEXIBLE) {
        val target = yuanToCents(targetText)
        return when {
            target == null -> MoneyPreview(null, "请输入有效的目标金额（最多两位小数）")
            target <= 0L -> MoneyPreview(null, "目标金额必须大于 0")
            else -> MoneyPreview(target, null)
        }
    }

    val start = yuanToCents(startText)
    if (start == null) return MoneyPreview(null, "请输入有效的起始金额（最多两位小数）")
    val step = when (ruleType) {
        SavingPlan.RULE_FIXED -> 0L
        else -> if (stepText.isBlank()) 0L else yuanToCents(stepText)
    }
    if (step == null) return MoneyPreview(null, "请输入有效的递增/递减金额（最多两位小数）")
    val count = periodCountText.toIntOrNull()
    if (count == null) return MoneyPreview(null, "期数必须为 1-1000 的整数")
    return try {
        val total = SavingPlanCalculator.calculateTotalCents(ruleType, frequency, count, start, step)
        MoneyPreview(total, null)
    } catch (e: IllegalArgumentException) {
        MoneyPreview(null, e.message ?: "计划参数无效")
    }
}

private fun transferAccountIssue(source: AssetAccount?, target: AssetAccount?): String? {
    if (source == null || target == null) {
        return "该计划未设置有效的转账账户"
    }
    if (!isEligibleTransferType(source.type) || !isEligibleTransferType(target.type)) {
        return "真实转账仅支持资产或理财账户"
    }
    if (source.id == target.id) {
        return "转出账户和转入账户必须不同"
    }
    if (normalizeCurrencySymbol(source.currencySymbol) != normalizeCurrencySymbol(target.currencySymbol)) {
        return "两个账户的币种不同"
    }
    return null
}

private fun isEligibleTransferType(type: Int): Boolean = type == 0 || type == 3

private fun normalizeCurrencySymbol(symbol: String?): String {
    return symbol?.trim()?.takeIf { it.isNotEmpty() } ?: SavingPlanCalculator.DEFAULT_CURRENCY
}

private fun accountDisplayName(account: AssetAccount): String {
    return account.name?.trim()?.takeIf { it.isNotEmpty() } ?: "未命名账户"
}

private fun formatCentsPlain(cents: Long): String {
    return BigDecimal.valueOf(cents, 2).stripTrailingZeros().toPlainString()
}

private fun formatMoney(cents: Long, symbol: String): String {
    return symbol + BigDecimal.valueOf(cents, 2).toPlainString()
}

private fun formatAssetBalance(amount: Double, symbol: String): String {
    return String.format(Locale.CHINA, "%s%.2f", symbol, amount)
}

private fun formatDateMillis(millis: Long): String {
    return Instant.ofEpochMilli(millis).atZone(ZoneId.systemDefault()).toLocalDate()
        .format(SAVING_DATE_FORMATTER)
}

private fun sanitizeMoneyInput(input: String): String {
    val builder = StringBuilder()
    var hasDot = false
    var decimals = 0
    for (ch in input) {
        if (ch.isDigit()) {
            if (hasDot) {
                if (decimals >= 2) continue
                decimals++
            }
            if (builder.length >= 18) break
            builder.append(ch)
        } else if ((ch == '.' || ch == '。') && !hasDot) {
            hasDot = true
            decimals = 0
            if (builder.isEmpty()) builder.append('0')
            builder.append('.')
        }
    }
    return builder.toString()
}

private fun sanitizeDigits(input: String): String {
    val builder = StringBuilder()
    for (ch in input) {
        if (ch.isDigit() && builder.length < 4) builder.append(ch)
    }
    return builder.toString()
}

private fun yuanToCents(raw: String): Long? {
    val text = raw.trim()
    if (!MONEY_INPUT_REGEX.matches(text)) return null
    return try {
        BigDecimal(text).movePointRight(2).longValueExact()
    } catch (e: RuntimeException) {
        null
    }
}
