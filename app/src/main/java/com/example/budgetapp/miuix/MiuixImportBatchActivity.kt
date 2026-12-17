package com.example.budgetapp.miuix

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.livedata.observeAsState
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.budgetapp.database.AppDatabase
import com.example.budgetapp.database.ImportBatch
import com.example.budgetapp.importbatch.ImportBatchManager
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * 已导入批次管理：查看来源、入账数量与撤销状态，按批次撤销未修改的导入账单。
 */
class MiuixImportBatchActivity : ComponentActivity() {
    companion object {
        @JvmStatic
        fun start(context: Context) {
            context.startActivity(Intent(context, MiuixImportBatchActivity::class.java))
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        MiuixViewStyler.applySystemBars(this)
        setContent { ImportBatchScreen(activity = this, onBack = { finish() }) }
    }
}

@Composable
private fun ImportBatchScreen(
    activity: MiuixImportBatchActivity,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val db = remember { AppDatabase.getDatabase(context) }
    val batches by db.importBatchDao().getAllLive().observeAsState(emptyList())
    var busyBatchId by remember { mutableLongStateOf(-1L) }

    MiuixAdaptiveScaffold(title = "导入批次管理", onBack = onBack) { paddingValues, listState ->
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
                            text = "只撤销你还没有改过的导入账单",
                            fontSize = 16.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = MiuixTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "通用智能导入、微信、支付宝、小米钱包，以及 Verifin、咔皮记账、小星记账在确认写入后会记录批次。撤销只删除本批次写入且指纹未变化的账单；已修改、已删除或受报销、存钱计划等关联保护的账单会保留。导入本身没有改动账户余额，撤销也不会反向加减资产；导入时自动创建的账户与分类会保留。",
                            fontSize = 12.sp,
                            lineHeight = 18.sp,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                        )
                    }
                }
            }

            if (batches.isEmpty()) {
                item {
                    MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
                        Column(
                            modifier = Modifier.fillMaxWidth().padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text(
                                text = "还没有可管理的导入批次",
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Medium,
                                color = MiuixTheme.colorScheme.onSurface
                            )
                            Text(
                                text = "从「数据备份与恢复」经上述支持预演的入口导入后，会在这里留下记录。",
                                fontSize = 12.sp,
                                lineHeight = 18.sp,
                                color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                            )
                        }
                    }
                }
            }

            items(batches, key = { it.id }) { batch ->
                ImportBatchCard(
                    batch = batch,
                    busy = busyBatchId == batch.id,
                    onUndo = {
                        MiuixDialogHelper.showConfirmDialog(
                            activity = activity,
                            title = "撤销这次导入？",
                            summary = "将删除「${batch.sourceName}」批次中仍未修改的 ${batch.insertedCount - batch.undoneCount} 条账单。已修改或受关联保护的账单会保留，删除后无法恢复。",
                            confirmText = "撤销导入",
                            cancelText = "取消",
                            isDestructive = true,
                            onConfirm = Runnable {
                                busyBatchId = batch.id
                                Thread {
                                    val result = try {
                                        ImportBatchManager.undoBatchSync(context.applicationContext, batch.id)
                                    } catch (t: Throwable) {
                                        com.example.budgetapp.importbatch.ImportUndoResult.failure("撤销失败：${t.message ?: "请重试"}")
                                    }
                                    activity.runOnUiThread {
                                        busyBatchId = -1L
                                        Toast.makeText(context, result.message, Toast.LENGTH_LONG).show()
                                    }
                                }.start()
                            }
                        )
                    }
                )
            }
        }
    }
}

@Composable
private fun ImportBatchCard(
    batch: ImportBatch,
    busy: Boolean,
    onUndo: () -> Unit
) {
    val time = remember(batch.createdAt) {
        SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault()).format(Date(batch.createdAt))
    }
    val statusText = when (batch.status) {
        ImportBatch.STATUS_ACTIVE -> "可撤销"
        ImportBatch.STATUS_PARTIAL -> if (batch.undoneCount > 0) "已部分撤销" else "无可撤销账单（均已修改或受保护）"
        ImportBatch.STATUS_UNDONE -> "已全部撤销"
        else -> "状态未知"
    }
    MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Text(
                text = "${batch.sourceName.ifBlank { "未知来源" }} · ${batch.insertedCount} 条",
                fontSize = 16.sp,
                fontWeight = FontWeight.SemiBold,
                color = MiuixTheme.colorScheme.onSurface
            )
            Text(
                text = "$time · $statusText",
                fontSize = 12.sp,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary
            )
            if (batch.fileName.isNotBlank()) {
                Text(
                    text = "文件：${batch.fileName}",
                    fontSize = 12.sp,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            val counts = buildString {
                append("候选 ${batch.totalRows} 条，入账 ${batch.insertedCount} 条，跳过 ${batch.skippedCount} 条")
                if (batch.undoneCount > 0) append("，已撤销 ${batch.undoneCount} 条")
            }
            Text(
                text = counts,
                fontSize = 12.sp,
                lineHeight = 18.sp,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary
            )
            if (batch.summary.isNotBlank() && batch.summary != batch.sourceName) {
                Text(
                    text = batch.summary,
                    fontSize = 12.sp,
                    lineHeight = 18.sp,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
            if (batch.status == ImportBatch.STATUS_ACTIVE) {
                if (busy) {
                    Text(
                        text = "正在撤销…",
                        fontSize = 13.sp,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                    )
                } else {
                    MiuixGlassTextButton(
                        text = "撤销未修改的账单",
                        onClick = onUndo,
                        modifier = Modifier.fillMaxWidth(),
                        primary = true
                    )
                }
            }
        }
    }
}
