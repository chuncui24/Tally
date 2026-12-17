package com.example.budgetapp.pack

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.budgetapp.miuix.MiuixAdaptiveScaffold
import com.example.budgetapp.miuix.MiuixSubPageCard
import com.example.budgetapp.miuix.SmallTitle
import com.example.budgetapp.miuix.TextButton
import kotlinx.coroutines.delay
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.LinearProgressIndicator
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * 离线识别组件的下载/导入页面：展示每个组件的未下载、下载中、校验中、已就绪、离线或失败状态。
 */
class FeaturePackActivity : ComponentActivity() {

    companion object {
        const val EXTRA_PACK = "extra_pack"
        const val EXTRA_AUTO_START = "extra_auto_start"

        @JvmStatic
        fun start(context: Context, pack: FeaturePackManager.Pack, autoStart: Boolean) {
            val intent = Intent(context, FeaturePackActivity::class.java)
                .putExtra(EXTRA_PACK, pack.id)
                .putExtra(EXTRA_AUTO_START, autoStart)
            if (context !is Activity) {
                intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val initialPackId = intent.getStringExtra(EXTRA_PACK)
        val autoStart = intent.getBooleanExtra(EXTRA_AUTO_START, false)
        setContent {
            FeaturePackScreen(
                initialPackId = initialPackId,
                autoStart = autoStart,
                onBack = { finish() }
            )
        }
    }
}

@Composable
private fun FeaturePackScreen(
    initialPackId: String?,
    autoStart: Boolean,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    var tick by remember { mutableIntStateOf(0) }
    var importTarget by remember { mutableStateOf<FeaturePackManager.Pack?>(null) }
    var autoStarted by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        while (true) {
            delay(250)
            tick++
        }
    }

    val importLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        val target = importTarget
        if (uri != null && target != null) {
            FeaturePackManager.importFromUri(context, target, uri, null)
        }
    }

    LaunchedEffect(initialPackId) {
        if (autoStart && !autoStarted) {
            autoStarted = true
            val target = FeaturePackManager.Pack.values().firstOrNull { it.id == initialPackId }
            if (target != null && !FeaturePackManager.isInstalled(context, target)) {
                val current = FeaturePackManager.getStatus(context, target)
                if (!current.isBusy) {
                    FeaturePackManager.startDownload(context, target, null)
                }
            }
        }
    }

    val packs = FeaturePackManager.Pack.values().toList()
    val statuses = remember(tick) {
        packs.associateWith { FeaturePackManager.getStatus(context, it) }
    }

    MiuixAdaptiveScaffold(title = "离线识别组件", onBack = onBack) { paddingValues, listState ->
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                start = 12.dp,
                end = 12.dp,
                top = paddingValues.calculateTopPadding() + 10.dp,
                bottom = paddingValues.calculateBottomPadding() + 20.dp
            ),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                Text(
                    text = "向量模型和 OCR 引擎按需下载到应用私有目录，下载后校验 SHA-256；已就绪的组件不会重复下载。无网络或无法使用在线下载时，可先把对应的离线 zip 传到手机，再点「导入离线包」。",
                    fontSize = 13.sp,
                    lineHeight = 19.sp,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    modifier = Modifier.padding(horizontal = 6.dp)
                )
            }

            items(packs, key = { it.id }) { pack ->
                val status = statuses[pack] ?: FeaturePackManager.getStatus(context, pack)
                PackCard(
                    pack = pack,
                    status = status,
                    onDownload = {
                        tick++
                        FeaturePackManager.startDownload(context, pack, null)
                    },
                    onImport = {
                        importTarget = pack
                        importLauncher.launch(arrayOf("*/*"))
                    }
                )
            }
        }
    }
}

@Composable
private fun PackCard(
    pack: FeaturePackManager.Pack,
    status: FeaturePackManager.PackStatus,
    onDownload: () -> Unit,
    onImport: () -> Unit
) {
    val statusColor = when (status.state) {
        FeaturePackManager.PackStatus.State.READY -> MiuixTheme.colorScheme.primary
        FeaturePackManager.PackStatus.State.OFFLINE,
        FeaturePackManager.PackStatus.State.ERROR -> MiuixTheme.colorScheme.error
        else -> MiuixTheme.colorScheme.onSurface
    }
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        SmallTitle(text = pack.displayName)
        MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = pack.description,
                    fontSize = 13.sp,
                    lineHeight = 19.sp,
                    color = MiuixTheme.colorScheme.onSurface
                )
                Text(
                    text = "状态：${status.message}",
                    fontSize = 15.sp,
                    lineHeight = 20.sp,
                    fontWeight = FontWeight.Medium,
                    color = statusColor
                )
                if (status.isBusy) {
                    if (status.state == FeaturePackManager.PackStatus.State.DOWNLOADING) {
                        LinearProgressIndicator(
                            progress = (status.progress / 100f).coerceIn(0f, 1f),
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
                Text(
                    text = "离线包：${pack.fileName} · 约 ${pack.approximateSize()}\nSHA-256：${pack.zipSha256.take(24)}…",
                    fontSize = 12.sp,
                    lineHeight = 18.sp,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                )
                if (status.isReady()) {
                    Text(
                        text = "已保存到应用私有目录并通过完整性校验，后续使用不会重复下载。",
                        fontSize = 12.sp,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                    )
                }
                Spacer(modifier = Modifier.height(2.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    TextButton(
                        text = if (status.isReady()) "已下载" else "在线下载",
                        colors = ButtonDefaults.textButtonColorsPrimary(),
                        enabled = !status.isBusy && !status.isReady(),
                        onClick = onDownload,
                        modifier = Modifier.weight(1f)
                    )
                    TextButton(
                        text = "导入离线包",
                        enabled = !status.isBusy,
                        onClick = onImport,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }
    }
}
