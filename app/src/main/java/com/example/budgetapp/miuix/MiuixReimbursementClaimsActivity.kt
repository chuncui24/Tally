package com.example.budgetapp.miuix

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import com.example.budgetapp.database.ReimbursementClaimDao
import com.example.budgetapp.database.ReimbursementClaimItem
import com.example.budgetapp.database.ReimbursementClaimPayout
import com.example.budgetapp.database.ReimbursementClaimSummary
import com.example.budgetapp.database.Transaction
import com.example.budgetapp.reimbursement.ReimbursementClaimCalculator
import com.example.budgetapp.reimbursement.ReimbursementClaimManager
import com.example.budgetapp.reimbursement.ReimbursementPayoutCalculator
import com.example.budgetapp.util.ThemeConfig
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.extra.SuperArrow
import top.yukonga.miuix.kmp.extra.SuperDropdown
import top.yukonga.miuix.kmp.theme.MiuixTheme
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Calendar
import java.util.Locale

/**
 * 报销单（多张支出归集 + 整单到账 FIFO 核销 + 单次到账撤销）。
 *
 * 页面只观察 Room LiveData；所有写操作都经 ReimbursementClaimManager 在后台事务中完成，
 * 回调回到主线程后仅做 Toast 与输入状态清理。未关联账单不会出现在候选列表中。
 */
class MiuixReimbursementClaimsActivity : ComponentActivity() {

    companion object {
        @JvmStatic
        fun start(context: Context) {
            context.startActivity(Intent(context, MiuixReimbursementClaimsActivity::class.java))
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        ThemeConfig.applyNightMode(this)
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        MiuixViewStyler.applySystemBars(this)
        setContent {
            MiuixReimbursementClaimsScreen(onBack = { finish() })
        }
    }
}

private val CLAIM_DATE_FORMATTER: DateTimeFormatter =
    DateTimeFormatter.ofPattern("yyyy-MM-dd", Locale.CHINA)
private val CLAIM_DATE_TIME_FORMATTER: DateTimeFormatter =
    DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm", Locale.CHINA)
private val CLAIM_AMOUNT_REGEX = Regex("^\\d{1,12}(\\.\\d{1,6})?$")

private data class ClaimRevokeRequest(
    val summary: ReimbursementClaimSummary,
    val payout: ReimbursementClaimPayout
)

@Composable
private fun MiuixReimbursementClaimsScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val db = remember { AppDatabase.getDatabase(context) }
    val dao = remember { db.reimbursementClaimDao() }
    val manager = remember { ReimbursementClaimManager.getInstance(context) }

    val summaries by remember { dao.getActiveSummariesLive() }
        .observeAsState(initial = emptyList<ReimbursementClaimSummary>())
    val allTransactions by remember { db.transactionDao().getAllTransactions() }
        .observeAsState(initial = emptyList<Transaction>())
    val allAssets by remember { db.assetAccountDao().getAllAssets() }
        .observeAsState(initial = emptyList<AssetAccount>())

    var selectedId by remember { mutableStateOf<Int?>(null) }
    val activeId = selectedId?.takeIf { id -> summaries.any { it.id == id } }
        ?: summaries.firstOrNull()?.id

    var showCreateDialog by remember { mutableStateOf(false) }
    var editTarget by remember { mutableStateOf<ReimbursementClaimSummary?>(null) }
    var metadataSubmitting by remember { mutableStateOf(false) }
    var archiveTarget by remember { mutableStateOf<ReimbursementClaimSummary?>(null) }
    var archiveSubmitting by remember { mutableStateOf(false) }
    var revokeRequest by remember { mutableStateOf<ClaimRevokeRequest?>(null) }
    var revoking by remember { mutableStateOf(false) }

    MiuixAdaptiveScaffold(
        title = "报销单",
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
            item(key = "claims_header") {
                ClaimsHeaderCard(onCreate = { showCreateDialog = true })
            }
            if (summaries.isEmpty()) {
                item(key = "claims_empty") {
                    MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 20.dp, vertical = 34.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Text(
                                text = "还没有报销单",
                                fontSize = 14.5.sp,
                                fontWeight = FontWeight.Medium,
                                color = MiuixTheme.colorScheme.onSurface
                            )
                            Spacer(Modifier.height(8.dp))
                            Text(
                                text = "新建一张报销单，把同一笔报销的支出账单归集起来，再整单登记到账。",
                                fontSize = 12.sp,
                                color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                            )
                        }
                    }
                }
            } else {
                items(items = summaries, key = { it.id }) { summary ->
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        ClaimSummaryCard(
                            summary = summary,
                            selected = summary.id == activeId,
                            onSelect = { selectedId = summary.id }
                        )
                        if (summary.id == activeId) {
                            ClaimDetailSection(
                                summary = summary,
                                allTransactions = allTransactions,
                                allAssets = allAssets,
                                manager = manager,
                                dao = dao,
                                onEdit = { editTarget = summary },
                                onArchive = { archiveTarget = summary },
                                onRevokePayout = { payout ->
                                    revokeRequest = ClaimRevokeRequest(summary, payout)
                                }
                            )
                        }
                    }
                }
            }
        }

        if (showCreateDialog) {
            ClaimMetadataDialog(
                initial = null,
                submitting = metadataSubmitting,
                onDismiss = { if (!metadataSubmitting) showCreateDialog = false },
                onSubmit = { title, payer, currency, note ->
                    metadataSubmitting = true
                    manager.create(
                        title,
                        payer,
                        currency,
                        note,
                        object : ReimbursementClaimManager.Callback {
                            override fun onResult(result: ReimbursementClaimManager.Result) {
                                metadataSubmitting = false
                                toastClaim(context, result.message)
                                if (result.ok) {
                                    showCreateDialog = false
                                    selectedId = result.claimId
                                }
                            }
                        }
                    )
                }
            )
        }

        val editing = editTarget
        if (editing != null) {
            ClaimMetadataDialog(
                initial = editing,
                submitting = metadataSubmitting,
                onDismiss = { if (!metadataSubmitting) editTarget = null },
                onSubmit = { title, payer, currency, note ->
                    metadataSubmitting = true
                    manager.updateMetadata(
                        editing.id,
                        title,
                        payer,
                        currency,
                        note,
                        object : ReimbursementClaimManager.Callback {
                            override fun onResult(result: ReimbursementClaimManager.Result) {
                                metadataSubmitting = false
                                toastClaim(context, result.message)
                                if (result.ok) editTarget = null
                            }
                        }
                    )
                }
            )
        }

        val archiving = archiveTarget
        if (archiving != null) {
            WindowDialog(
                show = true,
                title = "归档报销单",
                summary = "归档后「${archiving.title ?: ""}」将从报销单列表隐藏；已关联的账单、到账记录和分摊明细都会保留。",
                onDismissRequest = { if (!archiveSubmitting) archiveTarget = null }
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    TextButton(
                        text = "取消",
                        onClick = { if (!archiveSubmitting) archiveTarget = null },
                        enabled = !archiveSubmitting,
                        modifier = Modifier.weight(1f)
                    )
                    TextButton(
                        text = if (archiveSubmitting) "归档中…" else "确认归档",
                        onClick = {
                            if (archiveSubmitting) return@TextButton
                            archiveSubmitting = true
                            val id = archiving.id
                            manager.archiveClaim(
                                id,
                                object : ReimbursementClaimManager.Callback {
                                    override fun onResult(result: ReimbursementClaimManager.Result) {
                                        archiveSubmitting = false
                                        toastClaim(context, result.message)
                                        if (result.ok) {
                                            archiveTarget = null
                                            if (selectedId == id) selectedId = null
                                        }
                                    }
                                }
                            )
                        },
                        enabled = !archiveSubmitting,
                        colors = ButtonDefaults.textButtonColorsPrimary(),
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }

        val revoke = revokeRequest
        if (revoke != null) {
            WindowDialog(
                show = true,
                title = "撤销此到账",
                summary = "将回滚本次到账 ${formatClaimMoneyFromCents(revoke.payout.amountCents, revoke.summary.currencySymbol)} 的账单分摊与资产余额；只撤销这一次整单到账，不影响其他到账记录。",
                onDismissRequest = { if (!revoking) revokeRequest = null }
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    TextButton(
                        text = "取消",
                        onClick = { if (!revoking) revokeRequest = null },
                        enabled = !revoking,
                        modifier = Modifier.weight(1f)
                    )
                    TextButton(
                        text = if (revoking) "撤销中…" else "确认撤销",
                        onClick = {
                            if (revoking) return@TextButton
                            revoking = true
                            manager.revokePayout(
                                revoke.payout.id,
                                object : ReimbursementClaimManager.Callback {
                                    override fun onResult(result: ReimbursementClaimManager.Result) {
                                        revoking = false
                                        toastClaim(context, result.message)
                                        if (result.ok) revokeRequest = null
                                    }
                                }
                            )
                        },
                        enabled = !revoking,
                        colors = ButtonDefaults.textButtonColorsPrimary(),
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }
    }
}

@Composable
private fun ClaimsHeaderCard(onCreate: () -> Unit) {
    MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = "按报销单归集支出",
                fontSize = 17.sp,
                fontWeight = FontWeight.SemiBold,
                color = MiuixTheme.colorScheme.onSurface
            )
            Text(
                text = "把同一笔报销的多张支出放进一张报销单；整单到账按账单日期先后依次核销，撤销某次到账只回滚该次分摊。",
                fontSize = 12.5.sp,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary
            )
            MiuixGlassTextButton(
                text = "新建报销单",
                onClick = onCreate,
                primary = true,
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}

@Composable
private fun ClaimSummaryCard(
    summary: ReimbursementClaimSummary,
    selected: Boolean,
    onSelect: () -> Unit
) {
    val status = ReimbursementClaimCalculator.statusOf(summary)
    val statusLabel = ReimbursementClaimCalculator.labelFor(status)
    val symbol = ReimbursementClaimCalculator.normalizeCurrency(summary.currencySymbol)
    val highlighted = status == ReimbursementClaimCalculator.STATUS_SETTLED ||
        status == ReimbursementClaimCalculator.STATUS_PARTIAL
    val statusColor = if (highlighted) {
        MiuixTheme.colorScheme.primary
    } else {
        MiuixTheme.colorScheme.onSurfaceVariantSummary
    }
    val statusBackground = if (highlighted) {
        MiuixTheme.colorScheme.primary.copy(alpha = 0.12f)
    } else {
        MiuixTheme.colorScheme.onSurface.copy(alpha = 0.06f)
    }
    val payerText = summary.payer?.takeIf { it.isNotBlank() } ?: "未填写"

    MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(onClick = onSelect)
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Top
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = summary.title ?: "",
                        fontSize = 16.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = MiuixTheme.colorScheme.onSurface,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "报销对象：$payerText",
                        fontSize = 12.sp,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Spacer(Modifier.width(8.dp))
                Text(
                    text = statusLabel,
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
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                ClaimAmountCell(
                    label = "总报销额",
                    value = formatClaimMoney(summary.totalAmount, symbol),
                    modifier = Modifier.weight(1f)
                )
                ClaimAmountCell(
                    label = "已到账",
                    value = formatClaimMoney(summary.reimbursedAmount, symbol),
                    modifier = Modifier.weight(1f)
                )
                ClaimAmountCell(
                    label = "待收",
                    value = formatClaimMoney(summary.remainingAmount, symbol),
                    modifier = Modifier.weight(1f)
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "${summary.itemCount} 笔账单" + if (selected) " · 已展开" else " · 点击查看",
                    fontSize = 11.5.sp,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                )
                Text(
                    text = if (summary.submittedAt > 0L) {
                        "提交于 ${formatClaimDateTime(summary.submittedAt)}"
                    } else {
                        "尚未提交"
                    },
                    fontSize = 11.5.sp,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                )
            }
        }
    }
}

@Composable
private fun ClaimAmountCell(
    label: String,
    value: String,
    modifier: Modifier = Modifier
) {
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(
            text = label,
            fontSize = 11.sp,
            color = MiuixTheme.colorScheme.onSurfaceVariantSummary
        )
        Text(
            text = value,
            fontSize = 13.5.sp,
            fontWeight = FontWeight.Medium,
            color = MiuixTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun ClaimDetailSection(
    summary: ReimbursementClaimSummary,
    allTransactions: List<Transaction>,
    allAssets: List<AssetAccount>,
    manager: ReimbursementClaimManager,
    dao: ReimbursementClaimDao,
    onEdit: () -> Unit,
    onArchive: () -> Unit,
    onRevokePayout: (ReimbursementClaimPayout) -> Unit
) {
    val context = LocalContext.current
    val status = ReimbursementClaimCalculator.statusOf(summary)
    val symbol = ReimbursementClaimCalculator.normalizeCurrency(summary.currencySymbol)
    val items by remember(summary.id) { dao.getItemsLive(summary.id) }
        .observeAsState(initial = emptyList<ReimbursementClaimItem>())
    val payouts by remember(summary.id) { dao.getPayoutsLive(summary.id) }
        .observeAsState(initial = emptyList<ReimbursementClaimPayout>())
    val txById = remember(allTransactions) { allTransactions.associateBy { it.id } }
    val assetById = remember(allAssets) { allAssets.associateBy { it.id } }

    var claimedIds by remember(summary.id) { mutableStateOf(emptySet<Int>()) }
    LaunchedEffect(summary.id, items) {
        // 加入/移出账单后 items 会变化；同步刷新全局已归集集合，避免刚移出的账单无法重新加入。
        manager.loadClaimedTransactionIds { ids -> claimedIds = ids }
    }

    var showAddList by remember(summary.id) { mutableStateOf(false) }
    var showPayoutForm by remember(summary.id) { mutableStateOf(false) }
    var payoutAmountText by remember(summary.id) { mutableStateOf("") }
    var payoutNoteText by remember(summary.id) { mutableStateOf("") }
    var payoutAssetId by remember(summary.id) { mutableIntStateOf(0) }
    var payoutReceivedAt by remember(summary.id) { mutableLongStateOf(System.currentTimeMillis()) }
    var payoutSubmitting by remember(summary.id) { mutableStateOf(false) }

    val distributableCents = remember(items, txById) {
        var total = 0L
        for (item in items) {
            val tx = txById[item.transactionId]
            if (tx != null) total += ReimbursementPayoutCalculator.remainingCents(tx)
        }
        total
    }

    MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text = "报销单详情",
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold,
                color = MiuixTheme.colorScheme.onSurface
            )
            if (!summary.note.isNullOrBlank()) {
                Text(
                    text = "备注：${summary.note}",
                    fontSize = 12.sp,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                MiuixGlassTextButton(
                    text = "编辑信息",
                    onClick = onEdit,
                    modifier = Modifier.weight(1f)
                )
                if (status == ReimbursementClaimCalculator.STATUS_DRAFT) {
                    MiuixGlassTextButton(
                        text = "标记已提交",
                        onClick = {
                            manager.markSubmitted(
                                summary.id,
                                System.currentTimeMillis(),
                                toastCallback(context)
                            )
                        },
                        primary = true,
                        modifier = Modifier.weight(1f)
                    )
                }
                MiuixGlassTextButton(
                    text = "归档",
                    onClick = onArchive,
                    modifier = Modifier.weight(1f)
                )
            }

            // ---- 本单账单 ----
            ClaimSectionTitle("本单账单（${items.size} 笔）")
            if (items.isEmpty()) {
                ClaimHintText("还没有账单，可在下方添加同币种的待报销支出。")
            } else {
                val canRemove = ReimbursementClaimCalculator.canEditItems(status)
                for (item in items) {
                    val tx = txById[item.transactionId]
                    if (tx == null) {
                        ClaimOrphanBillRow(
                            transactionId = item.transactionId,
                            removable = canRemove,
                            onRemove = {
                                manager.removeTransaction(
                                    summary.id,
                                    item.transactionId,
                                    toastCallback(context)
                                )
                            }
                        )
                    } else {
                        ClaimBillRow(
                            tx = tx,
                            symbol = symbol,
                            removable = canRemove,
                            onRemove = {
                                manager.removeTransaction(
                                    summary.id,
                                    tx.id,
                                    toastCallback(context)
                                )
                            }
                        )
                    }
                }
            }

            // ---- 添加账单 ----
            if (ReimbursementClaimCalculator.canEditItems(status)) {
                MiuixGlassTextButton(
                    text = if (showAddList) "收起可选账单" else "添加账单",
                    onClick = { showAddList = !showAddList },
                    primary = !showAddList,
                    modifier = Modifier.fillMaxWidth()
                )
                if (showAddList) {
                    val currentItemIds = items.map { it.transactionId }.toSet()
                    val candidates = allTransactions.filter { tx ->
                        tx.type == 0 &&
                            tx.isSettled &&
                            tx.remainingReimbursableAmount >
                            ReimbursementClaimCalculator.REIMBURSABLE_EPSILON &&
                            !currentItemIds.contains(tx.id) &&
                            !claimedIds.contains(tx.id) &&
                            ReimbursementClaimCalculator.normalizeCurrency(tx.currencySymbol) == symbol
                    }
                    if (candidates.isEmpty()) {
                        ClaimHintText("暂无可加入的账单：仅列出同币种、已结算且仍有可报销余额、尚未归入其他报销单的支出。")
                    } else {
                        for (tx in candidates) {
                            ClaimCandidateBillRow(
                                tx = tx,
                                symbol = symbol,
                                onAdd = {
                                    manager.addTransactions(
                                        summary.id,
                                        intArrayOf(tx.id),
                                        toastCallback(context)
                                    )
                                }
                            )
                        }
                    }
                }
            } else if (status == ReimbursementClaimCalculator.STATUS_SETTLED) {
                ClaimHintText("已结清的报销单不可再追加账单；如需调整，请先撤销对应的整单到账。")
            }

            // ---- 整单到账表单 ----
            if (distributableCents > 0L) {
                MiuixGlassTextButton(
                    text = if (showPayoutForm) "收起到账登记" else "登记整单到账",
                    onClick = { if (!payoutSubmitting) showPayoutForm = !showPayoutForm },
                    primary = !showPayoutForm,
                    modifier = Modifier.fillMaxWidth()
                )
            } else {
                ClaimHintText("当前没有可登记的待收金额。")
            }

            if (showPayoutForm && distributableCents > 0L) {
                ClaimSectionTitle("登记整单到账")
                ClaimHintText("整单到账按关联账单日期从早到晚依次分摊；可只登记部分到账，金额不能超过当前待收。")
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "本次可核销待收 ${formatClaimMoneyFromCents(distributableCents, symbol)}",
                        fontSize = 12.sp,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        modifier = Modifier.weight(1f)
                    )
                    Spacer(Modifier.width(8.dp))
                    MiuixGlassTextButton(
                        text = "填入全额",
                        onClick = {
                            if (!payoutSubmitting) {
                                payoutAmountText = formatClaimCentsPlain(distributableCents)
                            }
                        },
                        modifier = Modifier.width(108.dp)
                    )
                }
                TextField(
                    value = payoutAmountText,
                    onValueChange = {
                        if (!payoutSubmitting) payoutAmountText = sanitizeClaimAmountInput(it)
                    },
                    label = "到账金额（元）",
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier.fillMaxWidth()
                )
                val eligibleAssets = remember(allAssets) {
                    allAssets.filter { ReimbursementPayoutCalculator.isSupportedAssetType(it.type) }
                }
                val assetDropdownItems = remember(eligibleAssets) {
                    listOf("不关联资产（仅记录核销）") + eligibleAssets.map { asset ->
                        val assetName = asset.name?.takeIf { it.isNotBlank() } ?: "未命名账户"
                        val assetCurrency = ReimbursementClaimCalculator.normalizeCurrency(asset.currencySymbol)
                        "$assetName · ${claimAssetTypeLabel(asset.type)} · 余额 " +
                            formatClaimMoney(asset.amount, assetCurrency)
                    }
                }
                val selectedAssetIndex = eligibleAssets.indexOfFirst { it.id == payoutAssetId }
                    .let { index -> if (index >= 0) index + 1 else 0 }
                SuperDropdown(
                    title = "入账资产",
                    summary = "仅列出资产、负债/信用与借出账户；也可只记核销不关联资产",
                    items = assetDropdownItems,
                    selectedIndex = selectedAssetIndex.coerceIn(0, assetDropdownItems.lastIndex),
                    onSelectedIndexChange = { index ->
                        payoutAssetId = if (index <= 0) {
                            0
                        } else {
                            eligibleAssets.getOrNull(index - 1)?.id ?: 0
                        }
                    }
                )
                SuperArrow(
                    title = "到账日期",
                    summary = formatClaimDate(payoutReceivedAt),
                    onClick = {
                        if (payoutSubmitting) return@SuperArrow
                        val calendar = Calendar.getInstance().apply {
                            timeInMillis = payoutReceivedAt
                        }
                        MiuixDatePickerHelper.showDatePicker(
                            context,
                            calendar.get(Calendar.YEAR),
                            calendar.get(Calendar.MONTH) + 1,
                            calendar.get(Calendar.DAY_OF_MONTH)
                        ) { year, month, day ->
                            payoutReceivedAt = Calendar.getInstance().apply {
                                set(year, month - 1, day, 12, 0, 0)
                                set(Calendar.MILLISECOND, 0)
                            }.timeInMillis
                        }
                    }
                )
                TextField(
                    value = payoutNoteText,
                    onValueChange = {
                        if (!payoutSubmitting) payoutNoteText = it.replace("\n", " ").take(120)
                    },
                    label = "到账备注（选填）",
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    TextButton(
                        text = "取消",
                        onClick = {
                            if (!payoutSubmitting) {
                                showPayoutForm = false
                                payoutAmountText = ""
                                payoutNoteText = ""
                                payoutAssetId = 0
                                payoutReceivedAt = System.currentTimeMillis()
                            }
                        },
                        enabled = !payoutSubmitting,
                        modifier = Modifier.weight(1f)
                    )
                    TextButton(
                        text = if (payoutSubmitting) "登记中…" else "确认登记到账",
                        onClick = {
                            if (payoutSubmitting) return@TextButton
                            val cents = parseClaimYuanToCents(payoutAmountText)
                            if (cents == null) {
                                toastClaim(context, "请输入有效的到账金额（最多两位小数）")
                                return@TextButton
                            }
                            if (cents <= 0L) {
                                toastClaim(context, "到账金额必须大于0")
                                return@TextButton
                            }
                            val effectiveAssetId = eligibleAssets
                                .firstOrNull { it.id == payoutAssetId }?.id ?: 0
                            payoutSubmitting = true
                            manager.receivePayout(
                                summary.id,
                                cents,
                                effectiveAssetId,
                                payoutReceivedAt,
                                payoutNoteText.trim(),
                                object : ReimbursementClaimManager.Callback {
                                    override fun onResult(result: ReimbursementClaimManager.Result) {
                                        payoutSubmitting = false
                                        toastClaim(context, result.message)
                                        if (result.ok) {
                                            payoutAmountText = ""
                                            payoutNoteText = ""
                                            payoutAssetId = 0
                                            payoutReceivedAt = System.currentTimeMillis()
                                            showPayoutForm = false
                                        }
                                    }
                                }
                            )
                        },
                        enabled = !payoutSubmitting,
                        colors = ButtonDefaults.textButtonColorsPrimary(),
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            // ---- 到账记录 ----
            ClaimSectionTitle("到账记录（${payouts.size} 笔）")
            if (payouts.isEmpty()) {
                ClaimHintText("暂无整单到账记录。")
            } else {
                for (payout in payouts) {
                    val assetName = when {
                        payout.assetId == 0 -> "未关联资产"
                        else -> assetById[payout.assetId]?.let { asset ->
                            asset.name?.takeIf { it.isNotBlank() } ?: "未命名账户"
                        } ?: "资产已删除（#${payout.assetId}）"
                    }
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(MiuixTheme.colorScheme.onSurface.copy(alpha = 0.04f))
                            .padding(10.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = formatClaimDate(payout.receivedAt),
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.Medium,
                                color = MiuixTheme.colorScheme.onSurface
                            )
                            Text(
                                text = formatClaimMoneyFromCents(payout.amountCents, symbol),
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = MiuixTheme.colorScheme.onSurface
                            )
                        }
                        Text(
                            text = "入账资产：$assetName",
                            fontSize = 11.5.sp,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                        )
                        Text(
                            text = "备注：${payout.note?.takeIf { it.isNotBlank() } ?: "无"}",
                            fontSize = 11.5.sp,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.End
                        ) {
                            MiuixGlassTextButton(
                                text = "撤销此到账",
                                onClick = { onRevokePayout(payout) },
                                modifier = Modifier.width(136.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ClaimSectionTitle(text: String) {
    Text(
        text = text,
        fontSize = 13.5.sp,
        fontWeight = FontWeight.SemiBold,
        color = MiuixTheme.colorScheme.onSurface
    )
}

@Composable
private fun ClaimHintText(text: String) {
    Text(
        text = text,
        fontSize = 12.sp,
        color = MiuixTheme.colorScheme.onSurfaceVariantSummary
    )
}

@Composable
private fun ClaimBillRow(
    tx: Transaction,
    symbol: String,
    removable: Boolean,
    onRemove: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(MiuixTheme.colorScheme.onSurface.copy(alpha = 0.04f))
            .padding(10.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.Top
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "${formatClaimDate(tx.date)} · ${tx.category?.takeIf { it.isNotBlank() } ?: "未分类"}",
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium,
                    color = MiuixTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (!tx.note.isNullOrBlank()) {
                    Text(
                        text = tx.note,
                        fontSize = 12.sp,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            Spacer(Modifier.width(8.dp))
            Text(
                text = formatClaimMoney(tx.amount, symbol),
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
                text = "已抵 ${formatClaimMoney(tx.reimbursedAmount, symbol)} · 剩余 ${formatClaimMoney(tx.remainingReimbursableAmount, symbol)}",
                fontSize = 11.5.sp,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                modifier = Modifier.weight(1f)
            )
            if (removable) {
                Spacer(Modifier.width(6.dp))
                MiuixGlassTextButton(
                    text = "移出",
                    onClick = onRemove,
                    modifier = Modifier.width(82.dp)
                )
            }
        }
    }
}

@Composable
private fun ClaimOrphanBillRow(
    transactionId: Int,
    removable: Boolean,
    onRemove: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(MiuixTheme.colorScheme.onSurface.copy(alpha = 0.04f))
            .padding(10.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = "账单 #$transactionId 已不存在",
            fontSize = 12.sp,
            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
            modifier = Modifier.weight(1f)
        )
        if (removable) {
            Spacer(Modifier.width(8.dp))
            MiuixGlassTextButton(
                text = "移出",
                onClick = onRemove,
                modifier = Modifier.width(82.dp)
            )
        }
    }
}

@Composable
private fun ClaimCandidateBillRow(
    tx: Transaction,
    symbol: String,
    onAdd: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(MiuixTheme.colorScheme.onSurface.copy(alpha = 0.04f))
            .padding(10.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.Top
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "${formatClaimDate(tx.date)} · ${tx.category?.takeIf { it.isNotBlank() } ?: "未分类"}",
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium,
                    color = MiuixTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (!tx.note.isNullOrBlank()) {
                    Text(
                        text = tx.note,
                        fontSize = 12.sp,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            Spacer(Modifier.width(6.dp))
            MiuixGlassTextButton(
                text = "加入",
                onClick = onAdd,
                primary = true,
                modifier = Modifier.width(82.dp)
            )
        }
        Text(
            text = "金额 ${formatClaimMoney(tx.amount, symbol)} · 已抵 ${formatClaimMoney(tx.reimbursedAmount, symbol)} · 剩余 ${formatClaimMoney(tx.remainingReimbursableAmount, symbol)}",
            fontSize = 11.5.sp,
            color = MiuixTheme.colorScheme.onSurfaceVariantSummary
        )
    }
}

@Composable
private fun ClaimMetadataDialog(
    initial: ReimbursementClaimSummary?,
    submitting: Boolean,
    onDismiss: () -> Unit,
    onSubmit: (title: String, payer: String, currencySymbol: String, note: String) -> Unit
) {
    val context = LocalContext.current
    var title by remember(initial?.id) { mutableStateOf(initial?.title ?: "") }
    var payer by remember(initial?.id) { mutableStateOf(initial?.payer ?: "") }
    var currency by remember(initial?.id) {
        mutableStateOf(
            initial?.currencySymbol?.takeIf { it.isNotBlank() } ?: "¥"
        )
    }
    var note by remember(initial?.id) { mutableStateOf(initial?.note ?: "") }
    val isCreate = initial == null

    WindowDialog(
        show = true,
        title = if (isCreate) "新建报销单" else "编辑报销单",
        summary = if (isCreate) {
            "报销单把同一笔报销的支出归集在一起，后续可整单登记到账并按账单依次分摊。"
        } else {
            "修改标题、报销对象、币种或备注，不影响已关联的账单与到账记录。"
        },
        onDismissRequest = { if (!submitting) onDismiss() }
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            MiuixGlassTextField(
                value = title,
                onValueChange = { if (!submitting) title = it.replace("\n", "").take(60) },
                label = "标题（必填，最多30字）",
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            MiuixGlassTextField(
                value = payer,
                onValueChange = { if (!submitting) payer = it.replace("\n", "").take(60) },
                label = "报销对象（选填，如公司）",
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            MiuixGlassTextField(
                value = currency,
                onValueChange = { if (!submitting) currency = it.replace("\n", "").take(8) },
                label = "币种符号（默认 ¥）",
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            MiuixGlassTextField(
                value = note,
                onValueChange = { if (!submitting) note = it.replace("\n", " ").take(200) },
                label = "备注（选填）",
                singleLine = false,
                modifier = Modifier.fillMaxWidth()
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                TextButton(
                    text = "取消",
                    onClick = onDismiss,
                    enabled = !submitting,
                    modifier = Modifier.weight(1f)
                )
                TextButton(
                    text = when {
                        submitting -> "保存中…"
                        isCreate -> "创建报销单"
                        else -> "保存修改"
                    },
                    onClick = {
                        if (submitting) return@TextButton
                        val error = ReimbursementClaimCalculator.validateTitle(title)
                        if (error != null) {
                            toastClaim(context, error)
                            return@TextButton
                        }
                        onSubmit(
                            title.trim(),
                            payer.trim(),
                            currency.trim().ifEmpty { "¥" },
                            note.trim()
                        )
                    },
                    enabled = !submitting,
                    colors = ButtonDefaults.textButtonColorsPrimary(),
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }
}

// -------------------------------------------------------------------------------------------------
// Formatting / parsing helpers
// -------------------------------------------------------------------------------------------------

private fun toastClaim(context: Context, message: String) {
    Toast.makeText(context.applicationContext, message, Toast.LENGTH_SHORT).show()
}

private fun toastCallback(context: Context): ReimbursementClaimManager.Callback {
    return object : ReimbursementClaimManager.Callback {
        override fun onResult(result: ReimbursementClaimManager.Result) {
            toastClaim(context, result.message)
        }
    }
}

private fun claimAssetTypeLabel(type: Int): String = when (type) {
    0 -> "资产"
    1 -> "负债/信用"
    2 -> "借出"
    else -> "其他"
}

private fun formatClaimMoney(amount: Double, symbol: String?): String {
    return ReimbursementClaimCalculator.normalizeCurrency(symbol) +
        String.format(Locale.CHINA, "%.2f", amount)
}

private fun formatClaimMoneyFromCents(cents: Long, symbol: String?): String {
    return ReimbursementClaimCalculator.normalizeCurrency(symbol) +
        BigDecimal.valueOf(cents, 2).toPlainString()
}

private fun formatClaimCentsPlain(cents: Long): String {
    return BigDecimal.valueOf(cents, 2).stripTrailingZeros().toPlainString()
}

private fun formatClaimDate(millis: Long): String {
    if (millis <= 0L) return "—"
    return Instant.ofEpochMilli(millis).atZone(ZoneId.systemDefault())
        .toLocalDate().format(CLAIM_DATE_FORMATTER)
}

private fun formatClaimDateTime(millis: Long): String {
    if (millis <= 0L) return "—"
    return Instant.ofEpochMilli(millis).atZone(ZoneId.systemDefault())
        .format(CLAIM_DATE_TIME_FORMATTER)
}

private fun sanitizeClaimAmountInput(input: String): String {
    val builder = StringBuilder()
    var hasDot = false
    var integerDigits = 0
    var decimals = 0
    for (ch in input) {
        if (ch.isDigit()) {
            if (hasDot) {
                if (decimals >= 4) continue
                decimals++
            } else {
                if (integerDigits >= 12) continue
                integerDigits++
            }
            builder.append(ch)
        } else if ((ch == '.' || ch == '。') && !hasDot) {
            hasDot = true
            if (builder.isEmpty()) builder.append('0')
            builder.append('.')
        }
    }
    return builder.toString()
}

private fun parseClaimYuanToCents(raw: String): Long? {
    val text = raw.trim()
    if (text.isEmpty() || !CLAIM_AMOUNT_REGEX.matches(text)) return null
    return try {
        BigDecimal(text)
            .movePointRight(2)
            .setScale(0, RoundingMode.HALF_UP)
            .longValueExact()
    } catch (e: RuntimeException) {
        null
    }
}
