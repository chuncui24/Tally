package com.example.budgetapp.miuix

import android.content.Context
import android.content.Intent
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.budgetapp.ui.AssistantManagerActivity
import com.example.budgetapp.util.HapticUtils
import com.example.budgetapp.util.ThemeConfig
import com.example.budgetapp.viewmodel.FinanceViewModel
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.preference.ArrowPreference
import top.yukonga.miuix.kmp.glass.GlassDropdownPreference
import top.yukonga.miuix.kmp.preference.SwitchPreference

interface MiuixSettingsCallbacks {
    fun onBackupAction(actionKey: String)
}

object MiuixSettingsEntry {
    @JvmStatic
    fun attach(activity: ComponentActivity, callbacks: MiuixSettingsCallbacks) {
        activity.setContent {
            MiuixSettingsScreen(
                activity = activity,
                onBack = { activity.finish() },
                callbacks = callbacks
            )
        }
    }
}

@Composable
fun MiuixSettingsScreen(
    activity: ComponentActivity,
    onBack: () -> Unit,
    callbacks: MiuixSettingsCallbacks
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val prefs = remember { context.getSharedPreferences(ThemeConfig.PREFS_NAME, Context.MODE_PRIVATE) }

    var colorMode by remember { mutableIntStateOf(ThemeConfig.getMiuixColorMode(context)) }
    var customBgActive by remember { mutableStateOf(ThemeConfig.isMiuixCustomBgActive(context)) }
    var hideOvertime by remember { mutableStateOf(ThemeConfig.isHideOvertimeEnabled(context)) }
    var minimalist by remember { mutableStateOf(prefs.getBoolean("minimalist_mode", false)) }
    var multiLedgerEnabled by remember {
        mutableStateOf(com.example.budgetapp.util.LedgerManager.isMultiLedgerEnabled(context))
    }
    var singleLineRemark by remember { mutableStateOf(ThemeConfig.isSingleLineRemarkEnabled(context)) }
    var hapticEnabled by remember { mutableStateOf(com.example.budgetapp.util.HapticUtils.isEnabled(context)) }
    var hapticScopeVersion by remember { mutableIntStateOf(0) }
    val hapticScopes = remember { com.example.budgetapp.util.HapticUtils.Scope.values().toList() }
    val enabledHapticScopeCount = remember(hapticScopeVersion, hapticEnabled) {
        com.example.budgetapp.util.HapticUtils.getEnabledScopeCount(context)
    }
    var demoMode by remember { mutableStateOf(com.example.budgetapp.util.DemoModeManager.isDemoMode(context)) }
    var demoSwitching by remember { mutableStateOf(false) }
    val appPrefs = remember { context.getSharedPreferences("app_prefs", Context.MODE_PRIVATE) }
    val hostView = androidx.compose.ui.platform.LocalView.current
    var superIslandEnabled by remember {
        mutableStateOf(com.example.budgetapp.util.SuperIslandNotifier.isEnabled(context))
    }
    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        superIslandEnabled = granted
        com.example.budgetapp.util.SuperIslandNotifier.setEnabled(context, granted)
    }

    val displayItems = remember(hideOvertime) {
        if (hideOvertime) listOf("结余", "收入", "支出") else listOf("结余", "收入", "支出", "加班")
    }
    val quickItems = remember { listOf("进入账单详情页", "直接进入记一笔", "直接进入AI记账助手") }
    var displayMode by remember {
        mutableIntStateOf(
            appPrefs.getInt("default_record_mode", 0)
                .let { if (hideOvertime && it >= 3) 0 else it }
                .coerceIn(0, displayItems.lastIndex)
        )
    }
    var quickMode by remember {
        mutableIntStateOf(appPrefs.getInt("quick_record_mode", 0).coerceIn(0, quickItems.lastIndex))
    }

    var colorSource by remember { mutableIntStateOf(ThemeConfig.getMiuixColorSource(context)) }
    var paletteStyleIndex by remember { mutableIntStateOf(ThemeConfig.getMiuixPaletteStyleIndex(context)) }

    val refreshRootSummary: () -> Unit = {
        colorMode = ThemeConfig.getMiuixColorMode(context)
        colorSource = ThemeConfig.getMiuixColorSource(context)
        paletteStyleIndex = ThemeConfig.getMiuixPaletteStyleIndex(context)
        customBgActive = ThemeConfig.isMiuixCustomBgActive(context)
        hapticEnabled = com.example.budgetapp.util.HapticUtils.isEnabled(context)
        hapticScopeVersion++
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                refreshRootSummary()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val darkModeLabel = ThemeConfig.MIUIX_DARK_MODE_LABELS.getOrElse(ThemeConfig.getMiuixDarkMode(context)) { "跟随系统" }
    val colorSourceLabel = ThemeConfig.MIUIX_COLOR_SOURCE_LABELS.getOrElse(colorSource) { "官方默认" }
    val paletteStyleLabel = ThemeConfig.MIUIX_PALETTE_STYLE_LABELS.getOrElse(paletteStyleIndex) { "CMF (OS4)" }
    val colorModeLabel = if (colorSource == ThemeConfig.MIUIX_COLOR_SOURCE_DEFAULT) {
        "$darkModeLabel · $colorSourceLabel"
    } else {
        "$darkModeLabel · $colorSourceLabel · $paletteStyleLabel"
    }
    val navState = rememberMiuixNavStackState<MiuixSettingsRoute>(MiuixSettingsRoute.Root)
    val financeViewModel = remember(activity) {
        ViewModelProvider(activity)[FinanceViewModel::class.java]
    }

    CompositionLocalProvider(
        LocalMiuixSettingsNavigator provides { route -> navState.push(route) }
    ) {
        MiuixNavStackHost(
            state = navState,
            onPoppedToRoot = {
                refreshRootSummary()
            }
        ) { route ->
            val popPage: () -> Unit = {
                if (!navState.pop()) {
                    onBack()
                }
            }
            when (route) {
                MiuixSettingsRoute.Root -> key(customBgActive) {
                    var showMultiLedgerHintDialog by remember { mutableStateOf(false) }
                    MiuixAdaptiveScaffold(
                        title = "设置",
                        onBack = onBack,
                        colorMode = colorMode
                    ) { paddingValues, listState ->
                        LazyColumn(
                            state = listState,
                            modifier = Modifier.fillMaxSize(),
                            contentPadding = PaddingValues(
                                start = 12.dp,
                                end = 12.dp,
                                top = paddingValues.calculateTopPadding() + 10.dp,
                                bottom = paddingValues.calculateBottomPadding() + 16.dp
                            ),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            item {
                                SmallTitle(text = "外观与体验")
                                MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
                                    ArrowPreference(
                                        title = "主题设置",
                                        summary = if (customBgActive) "$colorModeLabel · 自定义背景" else colorModeLabel,
                                        onClick = { navState.push(MiuixSettingsRoute.ThemeSettings) }
                                    )
                                    ArrowPreference(
                                        title = "应用默认页面设置",
                                        onClick = { navState.push(MiuixSettingsRoute.DefaultPage) }
                                    )
                        GlassDropdownPreference(
                            backdrop = LocalMiuixBackdrop.current,
                            title = "记账界面默认显示",
                            summary = displayItems[displayMode],
                            items = displayItems,
                            selectedIndex = displayMode,
                            onSelectedIndexChange = { idx ->
                                displayMode = idx
                                appPrefs.edit().putInt("default_record_mode", idx).apply()
                                Toast.makeText(context, "已设置为默认显示: ${displayItems[idx]}", Toast.LENGTH_SHORT).show()
                            }
                        )
                        GlassDropdownPreference(
                            backdrop = LocalMiuixBackdrop.current,
                            title = "快捷按钮设置",
                            summary = quickItems[quickMode],
                            items = quickItems,
                            selectedIndex = quickMode,
                            onSelectedIndexChange = { idx ->
                                quickMode = idx
                                appPrefs.edit().putInt("quick_record_mode", idx).apply()
                                Toast.makeText(context, "已设置为: ${quickItems[idx]}", Toast.LENGTH_SHORT).show()
                            }
                        )
                        SwitchPreference(
                            title = "振动",
                            summary = "开启点击、滑动与切换的触感反馈",
                            checked = hapticEnabled,
                            onCheckedChange = { checked ->
                                hapticEnabled = checked
                                com.example.budgetapp.util.HapticUtils.setEnabled(context, checked)
                                if (checked) {
                                    com.example.budgetapp.util.HapticUtils.toggle(hostView, true)
                                }
                            }
                        )
                        if (hapticEnabled) {
                            ArrowPreference(
                                title = "振动控件细分",
                                summary = "已开启 $enabledHapticScopeCount/${hapticScopes.size} 项（导航栏、日历、选择器等）",
                                onClick = { navState.push(MiuixSettingsRoute.HapticSettings) }
                            )
                        }
                        SwitchPreference(
                            title = "账单备注单行显示",
                            summary = "开启后账单列表中的长备注仅显示一行，超出以“...”省略",
                            checked = singleLineRemark,
                            onCheckedChange = { checked ->
                                singleLineRemark = checked
                                com.example.budgetapp.util.HapticUtils.toggle(hostView, checked)
                                ThemeConfig.setSingleLineRemarkEnabled(context, checked)
                            }
                        )
                        SwitchPreference(
                            title = "隐藏加班",
                            summary = "开启后隐藏所有加班相关入口与统计",
                            checked = hideOvertime,
                            onCheckedChange = { checked ->
                                hideOvertime = checked
                                com.example.budgetapp.util.HapticUtils.toggle(hostView, checked)
                                ThemeConfig.setHideOvertimeEnabled(context, checked)
                                if (checked && displayMode >= 3) {
                                    displayMode = 0
                                }
                                Toast.makeText(
                                    context,
                                    if (checked) "已隐藏加班元素" else "已显示加班元素",
                                    Toast.LENGTH_SHORT
                                ).show()
                            }
                        )
                        SwitchPreference(
                            title = "极简模式",
                            summary = "开启后隐藏记账页设置按钮，改为长按底部「统计」进入设置",
                            checked = minimalist,
                            onCheckedChange = { checked ->
                                minimalist = checked
                                com.example.budgetapp.util.HapticUtils.toggle(hostView, checked)
                                prefs.edit().putBoolean("minimalist_mode", checked).apply()
                                Toast.makeText(
                                    context,
                                    if (checked) "极简模式已开启" else "极简模式已关闭",
                                    Toast.LENGTH_SHORT
                                ).show()
                            }
                        )
                    }
                }

                item {
                    SmallTitle(text = "记账与财务")
                    MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
                        SwitchPreference(
                            title = "多账本",
                            summary = "开启后，长按底部「记账」图标可切换或管理账本",
                            checked = multiLedgerEnabled,
                            onCheckedChange = { checked ->
                                multiLedgerEnabled = checked
                                com.example.budgetapp.util.HapticUtils.toggle(hostView, checked)
                                com.example.budgetapp.util.LedgerManager.setMultiLedgerEnabled(context, checked)
                                if (checked && !com.example.budgetapp.util.LedgerManager.hasShownFirstEnableHint(context)) {
                                    com.example.budgetapp.util.LedgerManager.markFirstEnableHintShown(context)
                                    showMultiLedgerHintDialog = true
                                } else {
                                    Toast.makeText(
                                        context,
                                        if (checked) "多账本已开启，长按底部「记账」可管理账本" else "多账本已关闭，已自动汇总显示总账本",
                                        Toast.LENGTH_SHORT
                                    ).show()
                                }
                            }
                        )
                        ArrowPreference(
                            title = "分类预设设置",
                            onClick = { navState.push(MiuixSettingsRoute.CategorySettings) }
                        )
                        ArrowPreference(
                            title = "预算管理设置",
                            onClick = { navState.push(MiuixSettingsRoute.BudgetManagement) }
                        )
                        ArrowPreference(
                            title = "资产设置",
                            onClick = { navState.push(MiuixSettingsRoute.AutoAsset) }
                        )
                        ArrowPreference(
                            title = "货币单位设置",
                            onClick = { navState.push(MiuixSettingsRoute.CurrencySettings) }
                        )
                        ArrowPreference(
                            title = "周期记账设置",
                            onClick = { navState.push(MiuixSettingsRoute.RecurringTransaction) }
                        )
                        ArrowPreference(
                            title = "自动续费设置",
                            onClick = { navState.push(MiuixSettingsRoute.AutoRenewal) }
                        )
                        MiuixArrowPreference(
                            title = "效率工具箱",
                            summary = "记账模板、批量编辑、净资产趋势与存钱计划",
                            onClick = { context.startActivity(Intent(context, MiuixFeatureCenterActivity::class.java)) }
                        )
                        if (!hideOvertime) {
                            ArrowPreference(
                                title = "加班薪资标准",
                                onClick = { navState.push(MiuixSettingsRoute.OvertimeSettings) }
                            )
                        }
                    }
                }

                item {
                    SmallTitle(text = "智能与自动化")
                    MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
                        ArrowPreference(
                            title = "AI 记账配置",
                            onClick = { navState.push(MiuixSettingsRoute.AiSetting) }
                        )
                        ArrowPreference(
                            title = "截图方式",
                            summary = com.example.budgetapp.capture.CaptureSettings.modeLabel(
                                com.example.budgetapp.capture.CaptureSettings.getMode(context)
                            ),
                            onClick = { navState.push(MiuixSettingsRoute.ScreenshotSettings) }
                        )
                        ArrowPreference(
                            title = "识别方式",
                            summary = com.example.budgetapp.recognition.RecognitionSettings.label(
                                com.example.budgetapp.recognition.RecognitionSettings.getMode(context)
                            ),
                            onClick = { navState.push(MiuixSettingsRoute.RecognitionSettings) }
                        )
                        ArrowPreference(
                            title = "记账助手设置",
                            onClick = { context.startActivity(Intent(context, AssistantManagerActivity::class.java)) }
                        )
                        ArrowPreference(
                            title = "日志",
                            onClick = { navState.push(MiuixSettingsRoute.AutoTrackLog) }
                        )
                        ArrowPreference(
                            title = "后台隐藏与保活",
                            summary = if (com.example.budgetapp.keepalive.KeepAliveSettings.isEnabled(context)) "保活已开启" else "常驻通知、隐藏任务卡片与电池白名单",
                            onClick = { navState.push(MiuixSettingsRoute.KeepAliveSettings) }
                        )
                        ArrowPreference(
                            title = "MCP 服务",
                            summary = if (com.example.budgetapp.mcp.McpLocalServer.isRunning()) "已开启 · 仅本机 127.0.0.1" else "本地 AI 客户端接入（默认关闭）",
                            onClick = { navState.push(MiuixSettingsRoute.McpSettings) }
                        )
                        SwitchPreference(
                            title = "记账成功提醒",
                            summary = "记账后弹出通知，在支持的设备上以小米超级岛展示",
                            checked = superIslandEnabled,
                            onCheckedChange = { checked ->
                                com.example.budgetapp.util.HapticUtils.toggle(hostView, checked)
                                val needsPermission = android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU
                                    && ContextCompat.checkSelfPermission(
                                        context,
                                        android.Manifest.permission.POST_NOTIFICATIONS
                                    ) != android.content.pm.PackageManager.PERMISSION_GRANTED
                                if (checked && needsPermission) {
                                    notificationPermissionLauncher.launch(android.Manifest.permission.POST_NOTIFICATIONS)
                                } else {
                                    superIslandEnabled = checked
                                    com.example.budgetapp.util.SuperIslandNotifier.setEnabled(context, checked)
                                }
                            }
                        )
                    }
                }

                item {
                    SmallTitle(text = "数据与安全")
                    MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
                        ArrowPreference(
                            title = "数据备份与恢复",
                            onClick = { navState.push(MiuixSettingsRoute.BackupRestore) }
                        )
                        ArrowPreference(
                            title = "WebDAV 云端备份",
                            onClick = { navState.push(MiuixSettingsRoute.WebdavSettings) }
                        )
                        ArrowPreference(
                            title = "照片备注设置",
                            onClick = { navState.push(MiuixSettingsRoute.PhotoBackup) }
                        )
                        ArrowPreference(
                            title = "密码与生物识别",
                            onClick = { navState.push(MiuixSettingsRoute.SecuritySettings) }
                        )
                        SwitchPreference(
                            title = "演示数据",
                            summary = "开启后使用虚拟数据覆盖显示，关闭后恢复原数据",
                            checked = demoMode,
                            enabled = !demoSwitching,
                            onCheckedChange = { checked ->
                                if (demoSwitching) return@SwitchPreference
                                demoSwitching = true
                                demoMode = checked
                                com.example.budgetapp.util.HapticUtils.toggle(hostView, checked)
                                if (checked) {
                                    com.example.budgetapp.util.DemoModeManager.enableDemoMode(context) {
                                        demoSwitching = false
                                        Toast.makeText(context, "已切换至演示数据", Toast.LENGTH_SHORT).show()
                                        com.example.budgetapp.util.DemoModeManager.restartToMain(context)
                                    }
                                } else {
                                    com.example.budgetapp.util.DemoModeManager.disableDemoMode(context) {
                                        demoSwitching = false
                                        Toast.makeText(context, "已恢复原有数据", Toast.LENGTH_SHORT).show()
                                        com.example.budgetapp.util.DemoModeManager.restartToMain(context)
                                    }
                                }
                            }
                        )
                    }
                }

                item {
                    SmallTitle(text = "其他")
                    MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
                        ArrowPreference(
                            title = "关于",
                            onClick = { navState.push(MiuixSettingsRoute.About) }
                        )
                    }
                }
                        }

                        WindowDialog(
                            show = showMultiLedgerHintDialog,
                            title = "已开启多账本",
                            summary = "长按底部导航栏「记账」图标，即可随时切换或管理账本。现在去管理账本吗？",
                            onDismissRequest = { showMultiLedgerHintDialog = false }
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                TextButton(
                                    text = "知道了",
                                    onClick = { showMultiLedgerHintDialog = false },
                                    modifier = Modifier.weight(1f)
                                )
                                TextButton(
                                    text = "去管理账本",
                                    onClick = {
                                        showMultiLedgerHintDialog = false
                                        MiuixLedgerManagerActivity.start(context)
                                    },
                                    colors = ButtonDefaults.textButtonColorsPrimary(),
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }

                    }
                }

                MiuixSettingsRoute.ThemeSettings -> MiuixThemeSettingsScreen(onBack = popPage)
                MiuixSettingsRoute.DefaultPage -> MiuixDefaultPageScreen(onBack = popPage)
                MiuixSettingsRoute.HapticSettings -> MiuixHapticSettingsPage(
                    onBack = {
                        refreshRootSummary()
                        popPage()
                    }
                )
                MiuixSettingsRoute.CategorySettings -> MiuixCategorySettingsScreen(onBack = popPage)
                MiuixSettingsRoute.BudgetManagement -> MiuixBudgetManagementScreen(onBack = popPage)
                MiuixSettingsRoute.AutoAsset -> MiuixAutoAssetScreen(onBack = popPage)
                MiuixSettingsRoute.AssetCategorySettings -> MiuixAssetCategorySettingsScreen(onBack = popPage)
                MiuixSettingsRoute.CurrencySettings -> MiuixCurrencySettingsScreen(onBack = popPage)
                MiuixSettingsRoute.RecurringTransaction -> MiuixRecurringTransactionScreen(
                    viewModel = financeViewModel,
                    onBack = popPage
                )
                MiuixSettingsRoute.AutoRenewal -> MiuixAutoRenewalScreen(onBack = popPage)
                MiuixSettingsRoute.OvertimeSettings -> MiuixOvertimeSettingsPage(onBack = popPage)
                MiuixSettingsRoute.AiSetting -> MiuixAiSettingScreen(onBack = popPage)
                is MiuixSettingsRoute.AiModelManager -> MiuixAiModelManagerScreen(
                    modelType = route.modelType,
                    onBack = popPage
                )
                MiuixSettingsRoute.AiCategoryRule -> MiuixAiCategoryRuleScreen(onBack = popPage)
                MiuixSettingsRoute.AiGuide -> MiuixAiGuideScreen(onBack = popPage)
                MiuixSettingsRoute.AutoTrackLog -> MiuixAutoTrackLogScreen(
                    activity = activity,
                    onBack = popPage
                )
                MiuixSettingsRoute.ScreenshotSettings -> MiuixScreenshotSettingsScreen(onBack = popPage)
                MiuixSettingsRoute.RecognitionSettings -> MiuixRecognitionSettingsScreen(
                    onBack = popPage,
                    onOpenAiSettings = { navState.push(MiuixSettingsRoute.AiSetting) }
                )
                MiuixSettingsRoute.KeepAliveSettings -> MiuixKeepAliveSettingsScreen(onBack = popPage)
                MiuixSettingsRoute.McpSettings -> MiuixMcpSettingsScreen(onBack = popPage)
                MiuixSettingsRoute.BackupRestore -> MiuixBackupRestorePage(
                    onBack = popPage,
                    onAction = { key -> callbacks.onBackupAction(key) }
                )
                MiuixSettingsRoute.WebdavSettings -> MiuixWebdavScreen(
                    activity = activity,
                    onBack = popPage
                )
                MiuixSettingsRoute.PhotoBackup -> MiuixPhotoBackupHost(onBack = popPage)
                MiuixSettingsRoute.SecuritySettings -> MiuixSecurityHost(
                    activity = activity,
                    onBack = popPage
                )
                MiuixSettingsRoute.About -> MiuixAboutScreen(
                    viewModel = financeViewModel,
                    onBack = popPage
                )
                MiuixSettingsRoute.UserNotice -> MiuixUserNoticeScreen(onBack = popPage)
                MiuixSettingsRoute.PrivacyPolicy -> MiuixPrivacyPolicyScreen(onBack = popPage)
                MiuixSettingsRoute.OpenSourceLicense -> MiuixOpenSourceLicenseScreen(onBack = popPage)
                MiuixSettingsRoute.KeywordSetting -> MiuixKeywordSettingScreen(onBack = popPage)
            }
        }
    }
}

@Composable
private fun MiuixPhotoBackupHost(onBack: () -> Unit) {
    val context = LocalContext.current
    val prefs = remember { context.getSharedPreferences(ThemeConfig.PREFS_NAME, Context.MODE_PRIVATE) }
    var pathText by remember {
        mutableStateOf(
            MiuixPhotoBackupEntry.resolveDisplayPath(context, prefs.getString("photo_backup_uri", "") ?: "")
        )
    }
    val openDocTreeLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree()
    ) { uri ->
        if (uri != null) {
            try {
                context.contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                )
            } catch (_: SecurityException) {
            }
            prefs.edit().putString("photo_backup_uri", uri.toString()).apply()
            pathText = MiuixPhotoBackupEntry.resolveDisplayPath(context, uri.toString())
            Toast.makeText(context, "路径已设置", Toast.LENGTH_SHORT).show()
        }
    }
    MiuixPhotoBackupScreen(
        pathText = pathText,
        onPickFolder = { openDocTreeLauncher.launch(null) },
        onBack = onBack
    )
}

@Composable
private fun MiuixSecurityHost(activity: ComponentActivity, onBack: () -> Unit) {
    val context = LocalContext.current
    val prefs = remember { context.getSharedPreferences(ThemeConfig.PREFS_NAME, Context.MODE_PRIVATE) }
    val biometricState = remember { mutableStateOf(prefs.getBoolean("biometric_enabled", false)) }

    val requestEnableBiometric: () -> Unit = {
        val biometricManager = BiometricManager.from(context)
        val status = biometricManager.canAuthenticate(
            BiometricManager.Authenticators.BIOMETRIC_STRONG or BiometricManager.Authenticators.DEVICE_CREDENTIAL
        )
        val hostActivity = activity as? FragmentActivity
        if (status == BiometricManager.BIOMETRIC_SUCCESS && hostActivity != null) {
            val executor = ContextCompat.getMainExecutor(context)
            val biometricPrompt = BiometricPrompt(
                hostActivity,
                executor,
                object : BiometricPrompt.AuthenticationCallback() {
                    override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                        super.onAuthenticationError(errorCode, errString)
                        Toast.makeText(context.applicationContext, "验证错误: $errString", Toast.LENGTH_SHORT).show()
                        biometricState.value = false
                    }

                    override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                        super.onAuthenticationSucceeded(result)
                        prefs.edit().putBoolean("biometric_enabled", true).apply()
                        Toast.makeText(context.applicationContext, "指纹验证成功，已开启", Toast.LENGTH_SHORT).show()
                        biometricState.value = true
                    }

                    override fun onAuthenticationFailed() {
                        super.onAuthenticationFailed()
                        Toast.makeText(context.applicationContext, "验证失败，请重试", Toast.LENGTH_SHORT).show()
                        biometricState.value = false
                    }
                }
            )
            val promptInfo = BiometricPrompt.PromptInfo.Builder()
                .setTitle("验证指纹")
                .setSubtitle("请验证以开启生物识别登录功能")
                .setNegativeButtonText("取 消")
                .build()
            biometricPrompt.authenticate(promptInfo)
        } else {
            Toast.makeText(context, "设备不支持或未录入指纹识别", Toast.LENGTH_LONG).show()
            biometricState.value = false
        }
    }

    MiuixSecurityScreen(
        biometricState = biometricState,
        onRequestEnableBiometric = requestEnableBiometric,
        onBack = onBack
    )
}

@Composable
private fun MiuixHapticSettingsPage(onBack: () -> Unit) {
    val context = LocalContext.current
    val hostView = androidx.compose.ui.platform.LocalView.current
    var globalEnabled by remember { mutableStateOf(com.example.budgetapp.util.HapticUtils.isEnabled(context)) }
    var scopeVersion by remember { mutableIntStateOf(0) }
    val scopes = remember { com.example.budgetapp.util.HapticUtils.Scope.values().toList() }
    val enabledCount = remember(scopeVersion, globalEnabled) {
        com.example.budgetapp.util.HapticUtils.getEnabledScopeCount(context)
    }

    MiuixAdaptiveScaffold(
        title = "振动控件细分",
        onBack = onBack
    ) { paddingValues, listState ->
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
                SmallTitle(text = "总开关")
                MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
                    SwitchPreference(
                        title = "开启振动反馈",
                        summary = if (globalEnabled) "已开启 $enabledCount/${scopes.size} 类控件触感反馈" else "已关闭全部触感反馈",
                        checked = globalEnabled,
                        onCheckedChange = { checked ->
                            globalEnabled = checked
                            com.example.budgetapp.util.HapticUtils.setEnabled(context, checked)
                            if (checked) {
                                com.example.budgetapp.util.HapticUtils.toggle(hostView, true)
                            }
                        }
                    )
                }
            }

            if (globalEnabled) {
                item {
                    SmallTitle(text = "按控件细分")
                    MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
                        scopes.forEach { scope ->
                            val checked = remember(scopeVersion, scope) {
                                com.example.budgetapp.util.HapticUtils.isScopeFlagEnabled(context, scope)
                            }
                            SwitchPreference(
                                title = scope.title,
                                summary = scope.summary,
                                checked = checked,
                                onCheckedChange = { enabled ->
                                    com.example.budgetapp.util.HapticUtils.setScopeEnabled(context, scope, enabled)
                                    scopeVersion++
                                    if (enabled) {
                                        com.example.budgetapp.util.HapticUtils.preview(hostView, scope)
                                    }
                                }
                            )
                        }
                    }
                }

                item {
                    TextButton(
                        text = if (enabledCount == scopes.size) "全部关闭" else "全部开启",
                        onClick = {
                            val target = enabledCount != scopes.size
                            scopes.forEach { s ->
                                com.example.budgetapp.util.HapticUtils.setScopeEnabled(context, s, target)
                            }
                            scopeVersion++
                            if (target) {
                                com.example.budgetapp.util.HapticUtils.toggle(hostView, true)
                            }
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 4.dp)
                    )
                }
            }
        }
    }
}
