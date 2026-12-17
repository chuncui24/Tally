package com.example.budgetapp.miuix

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.repeatOnLifecycle
import com.Badnng.moe.npu.NpuAccelerator
import com.Badnng.moe.npu.NpuCapability
import com.Badnng.moe.npu.NpuDeviceQuery
import com.Badnng.moe.npu.NpuModelDownloader
import com.Badnng.moe.npu.NpuStatusCode
import com.Badnng.moe.npu.NpuSupport
import com.example.budgetapp.BuildConfig
import com.example.budgetapp.capture.AccessibilityShortcutHelper
import com.example.budgetapp.capture.CaptureActivity
import com.example.budgetapp.capture.CaptureSettings
import com.example.budgetapp.capture.RootHelper
import com.example.budgetapp.keepalive.KeepAliveSettings
import com.example.budgetapp.recognition.RecognitionSettings
import com.example.budgetapp.service.KeepAliveService
import com.example.budgetapp.util.HapticUtils
import com.example.budgetapp.util.ShizukuManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.extra.SuperArrow
import top.yukonga.miuix.kmp.extra.SuperDropdown
import top.yukonga.miuix.kmp.extra.SuperSwitch
import top.yukonga.miuix.kmp.theme.MiuixTheme

// =========================================================================
// 截图方式
// =========================================================================

@Composable
fun MiuixScreenshotSettingsScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val hostView = LocalView.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()

    var mode by remember { mutableStateOf(CaptureSettings.getMode(context)) }
    var noPrompt by remember { mutableStateOf(CaptureSettings.isNoPromptEnabled(context)) }
    var shortcut by remember { mutableStateOf(CaptureSettings.isVolumeShortcutEnabled(context)) }
    var shizukuReady by remember { mutableStateOf(false) }
    var rootReady by remember { mutableStateOf(false) }
    var checking by remember { mutableStateOf(true) }
    var updating by remember { mutableStateOf(false) }

    suspend fun refreshAvailability() {
        val sh = withContext(Dispatchers.IO) { CaptureSettings.isShizukuReady() }
        val root = withContext(Dispatchers.IO) { CaptureSettings.isRootReady() }
        shizukuReady = sh
        rootReady = root
        checking = false
        val stored = CaptureSettings.getMode(context)
        if ((stored == CaptureSettings.MODE_SHIZUKU && !sh) ||
            (stored == CaptureSettings.MODE_ROOT && !root)
        ) {
            CaptureSettings.setMode(context, CaptureSettings.MODE_MEDIA_PROJECTION)
            mode = CaptureSettings.MODE_MEDIA_PROJECTION
        }
        val current = CaptureSettings.getMode(context)
        // 共享屏幕模式与音量键快捷触发互斥：退出 Root / Shizuku 模式时自动关闭快捷触发。
        if (current == CaptureSettings.MODE_MEDIA_PROJECTION && CaptureSettings.isVolumeShortcutEnabled(context)) {
            withContext(Dispatchers.IO) {
                if (root) AccessibilityShortcutHelper.disableServiceWithRoot(context)
                else if (sh) AccessibilityShortcutHelper.disableServiceWithShizuku(context)
            }
            CaptureSettings.setVolumeShortcutEnabled(context, false)
            shortcut = false
        }
        // 免授权弹窗仅依赖 Shizuku，关闭 Shizuku 后同步复位开关，避免展示不真实的状态。
        if (!sh && CaptureSettings.isNoPromptEnabled(context)) {
            CaptureSettings.setNoPromptEnabled(context, false)
            noPrompt = false
        }
    }

    LaunchedEffect(lifecycleOwner) {
        lifecycleOwner.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                refreshAvailability()
                delay(1500)
            }
        }
    }

    val noPromptEnabled = mode == CaptureSettings.MODE_MEDIA_PROJECTION && shizukuReady && !updating
    val conflict = mode == CaptureSettings.MODE_MEDIA_PROJECTION && noPrompt
    val shortcutEnabled = !updating && !conflict && (
        (mode == CaptureSettings.MODE_ROOT && rootReady) ||
            (mode == CaptureSettings.MODE_SHIZUKU && shizukuReady)
        )

    val noPromptSummary = when {
        mode != CaptureSettings.MODE_MEDIA_PROJECTION -> "仅在共享屏幕模式下可用"
        !shizukuReady -> "需要 Shizuku 运行并授权后才可开启"
        else -> "开启后将跳过共享屏幕授权弹窗（与音量键快捷触发互斥）"
    }
    val shortcutSummary = when {
        conflict -> "与「共享屏幕免授权弹窗」互斥"
        mode == CaptureSettings.MODE_ROOT && rootReady ->
            "通过 Root 一键配置无障碍快捷方式，启用后可使用音量+ -键快捷触发截图识别"
        mode == CaptureSettings.MODE_SHIZUKU && shizukuReady ->
            "通过 Shizuku 一键配置无障碍快捷方式，启用后可使用音量+ -键快捷触发截图识别"
        mode == CaptureSettings.MODE_MEDIA_PROJECTION -> "请先选择 Root 或 Shizuku 截图方案后再启用"
        else -> "当前方案不可用，请检查 Root/Shizuku 状态"
    }

    val selectMode: (Int) -> Unit = { index ->
        val target = CaptureSettings.MODES.getOrElse(index) { CaptureSettings.MODE_MEDIA_PROJECTION }
        val available = when (target) {
            CaptureSettings.MODE_SHIZUKU -> shizukuReady
            CaptureSettings.MODE_ROOT -> rootReady
            else -> true
        }
        if (!available) {
            Toast.makeText(
                context,
                if (target == CaptureSettings.MODE_ROOT) "未检测到可用的 Root 权限" else "请先启动并授权 Shizuku",
                Toast.LENGTH_SHORT
            ).show()
        } else if (target != mode) {
            HapticUtils.tap(hostView)
            val previous = mode
            mode = target
            CaptureSettings.setMode(context, target)
            if (target == CaptureSettings.MODE_MEDIA_PROJECTION && shortcut) {
                scope.launch {
                    withContext(Dispatchers.IO) {
                        if (previous == CaptureSettings.MODE_ROOT) AccessibilityShortcutHelper.disableServiceWithRoot(context)
                        else AccessibilityShortcutHelper.disableServiceWithShizuku(context)
                    }
                    CaptureSettings.setVolumeShortcutEnabled(context, false)
                    shortcut = false
                }
            }
        }
    }

    val toggleNoPrompt: (Boolean) -> Unit = { checked ->
        if (!updating && mode == CaptureSettings.MODE_MEDIA_PROJECTION && shizukuReady) {
            HapticUtils.toggle(hostView, checked)
            scope.launch {
                updating = true
                val ok = withContext(Dispatchers.IO) {
                    AccessibilityShortcutHelper.setProjectMediaAppOpsWithShizuku(context, checked)
                }
                updating = false
                if (ok) {
                    CaptureSettings.setNoPromptEnabled(context, checked)
                    noPrompt = checked
                    if (checked && shortcut) {
                        withContext(Dispatchers.IO) {
                            if (rootReady) AccessibilityShortcutHelper.disableServiceWithRoot(context)
                            else if (shizukuReady) AccessibilityShortcutHelper.disableServiceWithShizuku(context)
                        }
                        CaptureSettings.setVolumeShortcutEnabled(context, false)
                        shortcut = false
                    }
                    Toast.makeText(context, if (checked) "已开启共享屏幕免授权弹窗" else "已恢复共享屏幕授权弹窗", Toast.LENGTH_SHORT).show()
                } else {
                    Toast.makeText(context, "设置失败，请确认 Shizuku 授权及系统限制", Toast.LENGTH_LONG).show()
                }
            }
        }
    }

    val toggleShortcut: (Boolean) -> Unit = { checked ->
        if (!updating && shortcutEnabled) {
            HapticUtils.toggle(hostView, checked)
            scope.launch {
                updating = true
                CaptureSettings.setSkipNextAccessibilityConnect(context, checked)
                val ok = withContext(Dispatchers.IO) {
                    when {
                        mode == CaptureSettings.MODE_ROOT -> if (checked) {
                            AccessibilityShortcutHelper.configureShortcutWithRoot(context)
                        } else {
                            AccessibilityShortcutHelper.disableServiceWithRoot(context)
                        }
                        mode == CaptureSettings.MODE_SHIZUKU -> if (checked) {
                            AccessibilityShortcutHelper.configureShortcutWithShizuku(context)
                        } else {
                            AccessibilityShortcutHelper.disableServiceWithShizuku(context)
                        }
                        else -> false
                    }
                }
                updating = false
                if (ok) {
                    CaptureSettings.setVolumeShortcutEnabled(context, checked)
                    shortcut = checked
                    Toast.makeText(
                        context,
                        if (checked) "已启用，按音量+ 和音量- 可快捷触发截图" else "已关闭音量键快捷触发",
                        Toast.LENGTH_SHORT
                    ).show()
                } else {
                    CaptureSettings.setSkipNextAccessibilityConnect(context, false)
                    Toast.makeText(context, "配置失败，请检查当前截图方案的权限", Toast.LENGTH_LONG).show()
                }
            }
        }
    }

    MiuixAdaptiveScaffold(title = "截图方式", onBack = onBack) { paddingValues, listState ->
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                start = 12.dp,
                end = 12.dp,
                top = paddingValues.calculateTopPadding() + 10.dp,
                bottom = paddingValues.calculateBottomPadding() + 32.dp
            ),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                SmallTitle(text = "截图技术方案")
                MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
                    SuperDropdown(
                        title = "截图技术方案",
                        items = CaptureSettings.MODE_LABELS.toList(),
                        selectedIndex = CaptureSettings.modeIndex(mode),
                        onSelectedIndexChange = selectMode,
                    )
                }
            }

            item {
                SmallTitle(text = "Shizuku 相关设置")
                MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
                    SuperSwitch(
                        title = "共享屏幕免授权弹窗",
                        summary = noPromptSummary,
                        checked = noPrompt,
                        enabled = noPromptEnabled,
                        onCheckedChange = toggleNoPrompt,
                    )
                }
            }

            item {
                MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
                    SuperSwitch(
                        title = "音量键快捷触发",
                        summary = shortcutSummary,
                        checked = shortcut,
                        enabled = shortcutEnabled,
                        onCheckedChange = toggleShortcut,
                    )
                }
            }

            item {
                MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = "当前环境",
                            fontSize = 15.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = MiuixTheme.colorScheme.onSurface,
                        )
                        Text(
                            text = when {
                                checking -> "正在检测 Root 与 Shizuku 状态…"
                                mode == CaptureSettings.MODE_ROOT && rootReady -> "Root 可用：由 su 直接执行 screencap，无需每次授权。"
                                mode == CaptureSettings.MODE_SHIZUKU && shizukuReady -> "Shizuku 已授权：由系统权限直接截图，无需共享屏幕弹窗。"
                                mode == CaptureSettings.MODE_MEDIA_PROJECTION && shizukuReady ->
                                    "Shizuku 已授权，可开启「共享屏幕免授权弹窗」。"
                                else -> "共享屏幕方案始终可用；Root 与 Shizuku 状态会每 1.5 秒自动刷新。"
                            },
                            fontSize = 13.sp,
                            lineHeight = 19.sp,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        )
                        Text(
                            text = "白名单式能力校验：当前方案不可用时不会强行截图，也不会用假状态冒充已授权。",
                            fontSize = 12.sp,
                            lineHeight = 18.sp,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        )
                    }
                }
            }

            item {
                TextButton(
                    text = "立即测试截图识别",
                    onClick = {
                        HapticUtils.tap(hostView)
                        try {
                            context.startActivity(CaptureActivity.createIntent(context))
                        } catch (t: Throwable) {
                            Toast.makeText(context, "无法启动截图：${t.message}", Toast.LENGTH_LONG).show()
                        }
                    },
                    colors = ButtonDefaults.textButtonColorsPrimary(),
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
    }
}

// =========================================================================
// 识别方式与 NPU 加速
// =========================================================================

@Composable
fun MiuixRecognitionSettingsScreen(
    onBack: () -> Unit,
    onOpenAiSettings: () -> Unit = {},
) {
    val context = LocalContext.current
    val hostView = LocalView.current
    val scope = rememberCoroutineScope()
    val buildHasQnn = BuildConfig.HAS_QNN_RUNTIME

    var mode by remember { mutableStateOf(RecognitionSettings.getMode(context)) }
    var npuEnabled by remember { mutableStateOf(buildHasQnn && NpuAccelerator.isEnabled(context)) }
    var capability by remember { mutableStateOf<NpuCapability?>(null) }
    var deviceInfo by remember { mutableStateOf<NpuDeviceQuery.Info?>(null) }
    var checking by remember { mutableStateOf(true) }
    var downloading by remember { mutableStateOf(false) }
    var downloadPercent by remember { mutableStateOf(0f) }

    suspend fun refreshNpu() {
        checking = true
        if (!buildHasQnn) {
            deviceInfo = withContext(Dispatchers.IO) { NpuDeviceQuery.query() }
            capability = null
            checking = false
            if (NpuAccelerator.isEnabled(context)) {
                NpuAccelerator.setEnabled(context, false)
                npuEnabled = false
            }
            return
        }
        val result = withContext(Dispatchers.IO) {
            val info = NpuDeviceQuery.query()
            val cap = NpuSupport.detect(context.applicationContext, requireModel = true)
            info to cap
        }
        deviceInfo = result.first
        capability = result.second
        checking = false
        if (NpuAccelerator.isEnabled(context) && result.second.supported != true) {
            // 资源被清理或设备不再满足条件时，把开关同步回真实可用状态。
            NpuAccelerator.setEnabled(context, false)
            npuEnabled = false
        }
    }

    LaunchedEffect(Unit) { refreshNpu() }

    val status = capability?.status
    val downloadable = buildHasQnn && (status == NpuStatusCode.RUNTIME_NOT_DOWNLOADED ||
        status == NpuStatusCode.HTP_ARCH_LIB_MISSING ||
        status == NpuStatusCode.MODEL_NOT_FOUND)
    val hardwareSupported = buildHasQnn && capability?.let {
        it.supported || it.status in setOf(
            NpuStatusCode.RUNTIME_NOT_DOWNLOADED,
            NpuStatusCode.HTP_ARCH_LIB_MISSING,
            NpuStatusCode.MODEL_NOT_FOUND,
        )
    } ?: false
    val npuSwitchEnabled = !checking && !downloading && (hardwareSupported || npuEnabled)

    suspend fun downloadRuntimeAndEnable() {
        val arch = capability?.htpArch ?: NpuSupport.resolveHtpArch(deviceInfo)
        if (arch == null) {
            Toast.makeText(context, "未识别到可用的 Hexagon HTP 架构", Toast.LENGTH_LONG).show()
            return
        }
        downloading = true
        downloadPercent = 0f
        val downloader = NpuModelDownloader(context)
        downloader.onProgress = { progress ->
            val fraction = progress.map { it.fraction }.average().toFloat()
            scope.launch(Dispatchers.Main) {
                downloadPercent = fraction.coerceIn(0f, 1f)
            }
        }
        try {
            val result = downloader.download(arch)
            when (result) {
                is NpuModelDownloader.Result.Success -> {
                    refreshNpu()
                    if (capability?.supported == true) {
                        NpuAccelerator.setEnabled(context, true)
                        npuEnabled = true
                        Toast.makeText(context, "NPU 运行时已就绪，已开启骁龙 NPU 加速", Toast.LENGTH_SHORT).show()
                    } else {
                        Toast.makeText(context, capability?.message ?: "NPU 仍不可用", Toast.LENGTH_LONG).show()
                    }
                }
                is NpuModelDownloader.Result.Failed -> {
                    Toast.makeText(context, "NPU 运行时下载失败：${result.errors.firstOrNull() ?: "网络错误"}", Toast.LENGTH_LONG).show()
                }
                NpuModelDownloader.Result.Cancelled -> {
                    Toast.makeText(context, "已取消下载", Toast.LENGTH_SHORT).show()
                }
            }
        } catch (t: Throwable) {
            Toast.makeText(context, "NPU 初始化失败：${t.message ?: "未知错误"}", Toast.LENGTH_LONG).show()
        } finally {
            downloading = false
        }
    }

    val toggleNpu: (Boolean) -> Unit = { checked ->
        if (!buildHasQnn) {
            Toast.makeText(context, "当前安装包为通用版，未内置 QNN 运行时；请安装 NPU 版", Toast.LENGTH_LONG).show()
            npuEnabled = false
        } else if (!downloading) {
            HapticUtils.toggle(hostView, checked)
            if (!checked) {
                NpuAccelerator.setEnabled(context, false)
                npuEnabled = false
            } else if (capability?.supported == true) {
                NpuAccelerator.setEnabled(context, true)
                npuEnabled = true
                Toast.makeText(context, "已开启骁龙 NPU 加速", Toast.LENGTH_SHORT).show()
            } else if (downloadable) {
                scope.launch { downloadRuntimeAndEnable() }
            } else {
                Toast.makeText(context, capability?.message ?: "当前设备不支持骁龙 NPU 加速", Toast.LENGTH_LONG).show()
                npuEnabled = false
            }
        }
    }

    val modeIndex = RecognitionSettings.MODES.indexOf(mode).coerceAtLeast(0)
    val selectedArch = NpuSupport.resolveHtpArch(deviceInfo) ?: capability?.htpArch ?: deviceInfo?.htpArch
    val socDisplay = capability?.socName?.takeIf { it.isNotBlank() }
        ?: deviceInfo?.socModel?.takeIf { it.isNotBlank() }
        ?: (if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            runCatching { Build.SOC_MODEL }.getOrNull()?.takeIf { it.isNotBlank() && it != "unknown" }
        } else null)
        ?: "未知"

    MiuixAdaptiveScaffold(title = "识别方式", onBack = onBack) { paddingValues, listState ->
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                start = 12.dp,
                end = 12.dp,
                top = paddingValues.calculateTopPadding() + 10.dp,
                bottom = paddingValues.calculateBottomPadding() + 32.dp
            ),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                SmallTitle(text = "识别方式")
                MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
                    SuperDropdown(
                        title = "识别方式",
                        items = listOf("离线识别", "在线识别"),
                        selectedIndex = modeIndex,
                        onSelectedIndexChange = { index ->
                            val target = RecognitionSettings.MODES.getOrElse(index) { RecognitionSettings.MODE_OFFLINE }
                            mode = target
                            RecognitionSettings.setMode(context, target)
                            HapticUtils.tap(hostView)
                        },
                    )
                }
            }

            if (mode == RecognitionSettings.MODE_OFFLINE) {
                item {
                    SmallTitle(text = "NPU 加速")
                    MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
                        SuperSwitch(
                            title = "骁龙 NPU 加速",
                            summary = when {
                                checking -> "正在检测设备 NPU 能力…"
                                !buildHasQnn -> "当前安装包为通用版，未内置 QNN 运行时；请安装 NPU 版后开启"
                                capability?.status == NpuStatusCode.NOT_QUALCOMM ->
                                    "当前设备非高通骁龙平台，不支持 NPU 加速"
                                capability?.status == NpuStatusCode.ABI_UNSUPPORTED ->
                                    "设备 ABI 不含 arm64-v8a，无法加载 QNN NPU 运行时"
                                capability?.status == NpuStatusCode.SOC_UNKNOWN ->
                                    "无法识别当前 SoC 型号，NPU 加速不可用"
                                capability?.status == NpuStatusCode.SOC_NOT_WHITELISTED ->
                                    "当前骁龙平台暂未提供匹配的 HTP 运行库，NPU 加速不可用"
                                else -> "使用高通 Hexagon NPU 加速文字检测，识别更快更省电"
                            },
                            checked = npuEnabled,
                            enabled = npuSwitchEnabled,
                            onCheckedChange = toggleNpu,
                        )

                        if (npuEnabled) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 12.dp),
                                verticalArrangement = Arrangement.spacedBy(9.dp),
                            ) {
                                NpuInfoRow("设备型号", Build.MODEL ?: "未知")
                                NpuInfoRow("处理器", socDisplay)
                                NpuInfoRow(
                                    "NPU 架构",
                                    selectedArch?.let { "Hexagon HTP v$it" } ?: "未识别",
                                )
                                NpuInfoRow(
                                    "状态",
                                    when {
                                        checking -> "检测中…"
                                        capability?.supported == true -> "可用"
                                        else -> capability?.message ?: "未知"
                                    },
                                )
                            }
                        }

                        if (downloading) {
                            Column(
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Text(
                                    text = "正在准备 NPU 运行时与模型资源… ${(downloadPercent * 100).toInt()}%",
                                    fontSize = 13.sp,
                                    color = MiuixTheme.colorScheme.primary,
                                )
                                Text(
                                    text = "首次使用约需下载 25 MB（QNN 运行库 + 按本机 HTP 架构编译的检测模型），仅在点击开关后联网。",
                                    fontSize = 12.sp,
                                    lineHeight = 18.sp,
                                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                )
                            }
                        }
                    }
                }

                if (buildHasQnn && !checking && !npuEnabled && downloadable) {
                    item {
                        TextButton(
                            text = if (downloading) "正在下载 NPU 资源…" else "下载 / 修复 NPU 运行时（约 25 MB）",
                            onClick = {
                                if (!downloading) {
                                    HapticUtils.tap(hostView)
                                    scope.launch { downloadRuntimeAndEnable() }
                                }
                            },
                            enabled = !downloading,
                            colors = ButtonDefaults.textButtonColorsPrimary(),
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }

                item {
                    MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Text(
                                text = "离线识别说明",
                                fontSize = 15.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = MiuixTheme.colorScheme.onSurface,
                            )
                            Text(
                                text = "离线模式在本机完成取字与账单解析，不发送截图和识别文本。arm64 设备优先使用 PaddleOCR；其它架构自动回退系统离线 OCR。开启 NPU 后仅将文字检测模型交给 Hexagon HTP，识别模型仍留在 CPU，兼顾速度与精度。",
                                fontSize = 13.sp,
                                lineHeight = 19.sp,
                                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                            )
                        }
                    }
                }
            } else {
                item {
                    SmallTitle(text = "在线识别服务")
                    MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
                        SuperArrow(
                            title = "AI 记账配置",
                            summary = "配置视觉 / 文本模型、接口地址与 API Key",
                            onClick = onOpenAiSettings,
                        )
                    }
                }
                item {
                    MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Text(
                                text = "在线识别说明",
                                fontSize = 15.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = MiuixTheme.colorScheme.onSurface,
                            )
                            Text(
                                text = "优先调用已配置的视觉模型；未配置视觉模型或调用失败时，使用本地 OCR + 文本模型；在线模型不可用时自动回退到离线识别，不阻断记账。",
                                fontSize = 13.sp,
                                lineHeight = 19.sp,
                                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun NpuInfoRow(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.Top,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(
            text = label,
            fontSize = 13.sp,
            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
            modifier = Modifier.padding(end = 12.dp),
        )
        Text(
            text = value,
            fontSize = 13.sp,
            fontWeight = FontWeight.Medium,
            color = MiuixTheme.colorScheme.onSurface,
            modifier = Modifier.weight(1f),
            textAlign = androidx.compose.ui.text.style.TextAlign.End,
        )
    }
}

// =========================================================================
// 后台隐藏与保活
// =========================================================================

@Composable
fun MiuixKeepAliveSettingsScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val hostView = LocalView.current
    val lifecycleOwner = LocalLifecycleOwner.current

    var keepAlive by remember { mutableStateOf(KeepAliveSettings.isEnabled(context)) }
    var hideRecents by remember { mutableStateOf(KeepAliveSettings.isBackgroundHideRecentsEnabled(context)) }
    var hideForegroundNotification by remember {
        mutableStateOf(KeepAliveSettings.isHideNotificationInForegroundEnabled(context))
    }
    var ignoringBattery by remember { mutableStateOf(false) }
    var notificationGranted by remember {
        mutableStateOf(
            Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
                ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
                PackageManager.PERMISSION_GRANTED
        )
    }

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        notificationGranted = granted
        Toast.makeText(
            context,
            if (granted) "通知权限已授予" else "未授予通知权限，保活服务仍可运行但通知可能被系统隐藏",
            Toast.LENGTH_LONG
        ).show()
    }

    LaunchedEffect(lifecycleOwner) {
        lifecycleOwner.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                val pm = context.getSystemService(Context.POWER_SERVICE) as? PowerManager
                ignoringBattery = pm?.isIgnoringBatteryOptimizations(context.packageName) ?: false
                notificationGranted = Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
                    ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
                    PackageManager.PERMISSION_GRANTED
                delay(2000)
            }
        }
    }

    val openBatterySettings: () -> Unit = {
        HapticUtils.tap(hostView)
        try {
            context.startActivity(
                Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS).apply {
                    data = Uri.parse("package:${context.packageName}")
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
            )
        } catch (t: Throwable) {
            try {
                context.startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                })
            } catch (_: Throwable) {
                Toast.makeText(context, "无法打开电池优化设置，请手动前往系统设置", Toast.LENGTH_LONG).show()
            }
        }
    }

    MiuixAdaptiveScaffold(title = "后台隐藏与保活", onBack = onBack) { paddingValues, listState ->
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                start = 12.dp,
                end = 12.dp,
                top = paddingValues.calculateTopPadding() + 10.dp,
                bottom = paddingValues.calculateBottomPadding() + 36.dp
            ),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = "后台隐藏与保活",
                            fontSize = 15.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = MiuixTheme.colorScheme.primary,
                        )
                        Text(
                            text = "开启保活后，应用切到后台时会显示正在运行的常驻通知，并可按设置自动隐藏最近任务卡片，防止系统清理导致音量键截图识别、自动记账和周期提醒失效。",
                            fontSize = 13.sp,
                            lineHeight = 19.sp,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        )
                    }
                }
            }

            item {
                SmallTitle(text = "基础设置")
                MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
                    SuperSwitch(
                        title = "后台保活",
                        summary = "使用前台服务保持截图识别、自动记账与周期提醒可用；关闭后立即停止保活服务",
                        checked = keepAlive,
                        onCheckedChange = { checked ->
                            HapticUtils.toggle(hostView, checked)
                            keepAlive = checked
                            KeepAliveSettings.setEnabled(context, checked)
                            if (checked) {
                                KeepAliveService.startIfEnabled(context)
                                if (!notificationGranted && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                    notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                                }
                            } else {
                                KeepAliveService.stop(context)
                            }
                        },
                    )
                }
            }

            item {
                MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
                    SuperSwitch(
                        title = "后台隐藏任务卡片",
                        summary = if (hideRecents) {
                            "已开启：切到后台时自动从最近任务移除卡片，保活服务与进程继续运行"
                        } else {
                            "切到后台时自动从最近任务移除卡片；从桌面图标即可重新进入"
                        },
                        checked = hideRecents,
                        onCheckedChange = { checked ->
                            HapticUtils.toggle(hostView, checked)
                            hideRecents = checked
                            KeepAliveSettings.setBackgroundHideRecentsEnabled(context, checked)
                            if (!checked) {
                                com.example.budgetapp.keepalive.BackgroundHideHelper.setTasksHidden(context, false)
                            }
                        },
                    )
                }
            }

            if (keepAlive) {
                item {
                    MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
                        SuperSwitch(
                            title = "前台隐藏保活通知",
                            summary = if (hideForegroundNotification) {
                                "使用应用时隐藏常驻通知；离开应用后自动显示，回到前台自动隐藏"
                            } else {
                                "常驻通知始终显示，便于确认保活服务正在运行"
                            },
                            checked = hideForegroundNotification,
                            enabled = keepAlive,
                            onCheckedChange = { checked ->
                                HapticUtils.toggle(hostView, checked)
                                hideForegroundNotification = checked
                                KeepAliveSettings.setHideNotificationInForegroundEnabled(context, checked)
                                if (checked) KeepAliveService.stop(context) else KeepAliveService.startIfEnabled(context)
                            },
                        )
                    }
                }
            }

            item {
                SmallTitle(text = "电池优化与权限")
                MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
                    SuperArrow(
                        title = "忽略电池优化",
                        summary = if (ignoringBattery) "已加入电池优化白名单，应用不会被系统休眠策略限制"
                        else "加入电池优化白名单，防止系统休眠时清理应用",
                        onClick = openBatterySettings,
                    )
                    SuperArrow(
                        title = "通知权限",
                        summary = if (notificationGranted) "已授予，可在后台显示保活与截图识别状态通知"
                        else "未授予；点击申请，Android 13 及以上需要此权限显示常驻通知",
                        onClick = {
                            HapticUtils.tap(hostView)
                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !notificationGranted) {
                                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                            } else if (!notificationGranted) {
                                try {
                                    context.startActivity(
                                        Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
                                            putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
                                            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                        }
                                    )
                                } catch (_: Throwable) {
                                }
                            } else {
                                try {
                                    context.startActivity(
                                        Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
                                            putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
                                            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                        }
                                    )
                                } catch (_: Throwable) {
                                }
                            }
                        },
                    )
                    SuperArrow(
                        title = "系统应用设置",
                        summary = "打开应用详情，手动配置自启动、省电策略等厂商选项",
                        onClick = {
                            HapticUtils.tap(hostView)
                            try {
                                context.startActivity(
                                    Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                                        data = Uri.parse("package:${context.packageName}")
                                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                    }
                                )
                            } catch (_: Throwable) {
                                Toast.makeText(context, "无法打开应用详情", Toast.LENGTH_SHORT).show()
                            }
                        },
                    )
                }
            }

            item {
                SmallTitle(text = "锁定后台")
                MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = "在最近任务界面锁定应用，防止被系统一键清理：",
                            fontSize = 13.sp,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        )
                        Text(
                            text = "1. 打开最近任务界面（多任务键或手势上滑悬停）\n2. 找到布卡记账卡片\n3. 长按卡片后点击卡片上的锁图标，或下滑卡片使其变为锁定状态",
                            fontSize = 13.sp,
                            lineHeight = 20.sp,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        )
                        Text(
                            text = "锁定后卡片会显示锁图标，不会被一键清理。部分系统需同时开启自启动与无限制省电策略。",
                            fontSize = 12.sp,
                            lineHeight = 18.sp,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        )
                    }
                }
            }

            item {
                SmallTitle(text = "厂商后台管理")
                MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
                    Column {
                        VendorKeepAliveGuide(
                            vendor = "HyperOS / MIUI",
                            steps = listOf(
                                "设置 → 应用设置 → 应用管理 → 布卡记账",
                                "省电策略 → 无限制",
                                "自启动 → 开启；必要时允许后台弹出界面",
                            ),
                        )
                        VendorKeepAliveGuide(
                            vendor = "ColorOS / Realme UI",
                            steps = listOf(
                                "设置 → 应用管理 → 布卡记账",
                                "电池 → 允许后台运行 / 关闭后台冻结",
                                "自启动 → 开启",
                            ),
                        )
                        VendorKeepAliveGuide(
                            vendor = "OriginOS / FuntouchOS",
                            steps = listOf(
                                "设置 → 更多设置 → 权限管理 → 布卡记账",
                                "自启动 → 开启",
                                "后台弹出界面 → 允许；电池 → 高耗电时允许后台运行",
                            ),
                        )
                        VendorKeepAliveGuide(
                            vendor = "One UI",
                            steps = listOf(
                                "设置 → 应用程序 → 布卡记账",
                                "电池 → 不受限制",
                                "若使用设备维护，请将布卡记账从「正在休眠的应用」中移除",
                            ),
                        )
                        VendorKeepAliveGuide(
                            vendor = "其他 Android 设备",
                            steps = listOf(
                                "允许应用在后台运行，并关闭对布卡记账的电池优化",
                                "在系统管家中允许自启动、关联启动与后台活动",
                                "若最近任务被隐藏，从桌面图标返回应用即可恢复任务卡片",
                            ),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun VendorKeepAliveGuide(vendor: String, steps: List<String>) {
    var expanded by remember(vendor) { mutableStateOf(false) }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { expanded = !expanded }
            .padding(horizontal = 16.dp, vertical = 13.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = vendor,
                fontSize = 15.sp,
                fontWeight = FontWeight.Medium,
                color = MiuixTheme.colorScheme.onSurface,
            )
            Text(
                text = if (expanded) "收起" else "查看步骤",
                fontSize = 12.sp,
                color = MiuixTheme.colorScheme.primary,
            )
        }
        if (expanded) {
            Spacer(Modifier.height(8.dp))
            steps.forEachIndexed { index, step ->
                Text(
                    text = "${index + 1}. $step",
                    fontSize = 13.sp,
                    lineHeight = 20.sp,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    modifier = Modifier.padding(bottom = 2.dp),
                )
            }
        }
    }
}
