package com.example.budgetapp.miuix

import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.budgetapp.util.autotrack.AutoTagStore
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.HorizontalDivider
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.symbol.rememberSymbolPainter
import top.yukonga.miuix.kmp.icon.symbol.Add
import top.yukonga.miuix.kmp.icon.symbol.Delete
import top.yukonga.miuix.kmp.theme.MiuixTheme
import java.util.Locale

/**
 * AutoTagSettingsActivity 的 Miuix Compose 外观实现。
 *
 * 规则读取、保存、按旧值定位替换/删除与输入校验均沿用传统页面的逻辑，
 * 仅将 Activity 内容替换为 Miuix 组件。
 */
object MiuixAutoTagSettingsEntry {
    @JvmStatic
    fun attach(activity: ComponentActivity) {
        activity.setContent {
            MiuixAutoTagSettingsScreen(onBack = { activity.finish() })
        }
    }
}

private fun parseAutoTagDouble(value: String, defaultValue: Double): Double {
    val text = value.trim()
    if (text.isEmpty()) return defaultValue
    return text.toDoubleOrNull() ?: defaultValue
}

private fun formatAutoTagRange(rule: AutoTagStore.Rule): String {
    return if (rule.maxNum >= Double.MAX_VALUE / 2) {
        String.format(Locale.CHINA, "≥ %.2f 元", rule.minNum)
    } else {
        String.format(Locale.CHINA, "%.2f ~ %.2f 元", rule.minNum, rule.maxNum)
    }
}

@Composable
internal fun MiuixAutoTagSettingsScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    var refreshTick by remember { mutableIntStateOf(0) }
    val rules = remember(refreshTick) { AutoTagStore.getRules(context).toList() }

    var showEditor by remember { mutableStateOf(false) }
    var editingRule by remember { mutableStateOf<AutoTagStore.Rule?>(null) }
    var keyword by remember { mutableStateOf("") }
    var minText by remember { mutableStateOf("") }
    var maxText by remember { mutableStateOf("") }
    var category by remember { mutableStateOf("") }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                refreshTick++
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    fun openEditor(old: AutoTagStore.Rule?) {
        editingRule = old
        keyword = old?.remarkKey.orEmpty()
        minText = old?.let { String.format(Locale.CHINA, "%.2f", it.minNum) }.orEmpty()
        maxText = old?.takeIf { it.maxNum < Double.MAX_VALUE / 2 }
            ?.let { String.format(Locale.CHINA, "%.2f", it.maxNum) }
            .orEmpty()
        category = old?.category.orEmpty()
        showEditor = true
    }

    fun deleteRule(target: AutoTagStore.Rule) {
        val current = AutoTagStore.getRules(context)
        for (i in current.indices) {
            val candidate = current[i]
            if (candidate.remarkKey == target.remarkKey
                && candidate.category == target.category
                && Math.abs(candidate.minNum - target.minNum) < 1e-6
            ) {
                current.removeAt(i)
                break
            }
        }
        AutoTagStore.saveRules(context, current)
        refreshTick++
        Toast.makeText(context, "已删除", Toast.LENGTH_SHORT).show()
    }

    MiuixAdaptiveScaffold(
        title = "分类规则",
        onBack = onBack,
        actions = {
            MiuixTopBarCircleButton(
                painter = rememberSymbolPainter(MiuixIcons.Symbol.Add),
                contentDescription = "新增分类规则",
                onClick = { openEditor(null) },
                modifier = Modifier.padding(end = 14.dp)
            )
        }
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
                Text(
                    text = "按「关键词 + 金额区间」自动归类。命中多条时取区间更窄的一条。",
                    fontSize = 13.sp,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    modifier = Modifier.padding(horizontal = 6.dp)
                )
            }

            if (rules.isEmpty()) {
                item {
                    MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(24.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Text(
                                text = "还没有规则，点击右上角「+」添加",
                                fontSize = 14.sp,
                                color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                            )
                            Spacer(modifier = Modifier.height(14.dp))
                            TextButton(
                                text = "新增规则",
                                colors = ButtonDefaults.textButtonColorsPrimary(),
                                onClick = { openEditor(null) }
                            )
                        }
                    }
                }
            } else {
                item {
                    SmallTitle(text = "已配置规则（${rules.size}）")
                    MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
                        rules.forEachIndexed { index, rule ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { openEditor(rule) }
                                    .padding(horizontal = 16.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = rule.remarkKey,
                                        fontSize = 16.sp,
                                        fontWeight = FontWeight.Medium,
                                        color = MiuixTheme.colorScheme.onSurface
                                    )
                                    Spacer(modifier = Modifier.height(2.dp))
                                    Text(
                                        text = formatAutoTagRange(rule),
                                        fontSize = 13.sp,
                                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                                    )
                                    Spacer(modifier = Modifier.height(2.dp))
                                    Text(
                                        text = "→ ${rule.category}",
                                        fontSize = 14.sp,
                                        color = MiuixTheme.colorScheme.onSurface
                                    )
                                }
                                IconButton(onClick = { deleteRule(rule) }) {
                                    Icon(
                                        painter = rememberSymbolPainter(MiuixIcons.Symbol.Delete),
                                        contentDescription = "删除",
                                        tint = MiuixTheme.colorScheme.error,
                                        modifier = Modifier.size(22.dp)
                                    )
                                }
                            }
                            if (index < rules.lastIndex) {
                                HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                            }
                        }
                    }
                }
            }
        }
    }

    WindowDialog(
        show = showEditor,
        title = if (editingRule == null) "新增分类规则" else "编辑分类规则",
        onDismissRequest = { showEditor = false }
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 520.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            TextField(
                value = keyword,
                onValueChange = { keyword = it },
                label = "关键词（账单文本包含即命中）",
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            TextField(
                value = minText,
                onValueChange = { minText = it },
                label = "金额下限（元，可留空）",
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            TextField(
                value = maxText,
                onValueChange = { maxText = it },
                label = "金额上限（元，可留空表示不限）",
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            TextField(
                value = category,
                onValueChange = { category = it },
                label = "命中后归入的分类",
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(modifier = Modifier.height(4.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                TextButton(
                    text = "取消",
                    onClick = { showEditor = false },
                    modifier = Modifier.weight(1f)
                )
                TextButton(
                    text = "保存",
                    colors = ButtonDefaults.textButtonColorsPrimary(),
                    onClick = {
                        val trimmedKeyword = keyword.trim()
                        val trimmedCategory = category.trim()
                        if (trimmedKeyword.isEmpty()) {
                            Toast.makeText(context, "关键词不能为空", Toast.LENGTH_SHORT).show()
                            showEditor = false
                            return@TextButton
                        }
                        if (trimmedCategory.isEmpty()) {
                            Toast.makeText(context, "分类不能为空", Toast.LENGTH_SHORT).show()
                            showEditor = false
                            return@TextButton
                        }

                        val newRule = AutoTagStore.Rule().apply {
                            remarkKey = trimmedKeyword
                            category = trimmedCategory
                            minNum = parseAutoTagDouble(minText, 0.0)
                            maxNum = parseAutoTagDouble(maxText, Double.MAX_VALUE)
                        }
                        val current = AutoTagStore.getRules(context)
                        val old = editingRule
                        if (old != null) {
                            for (i in current.indices) {
                                val rule = current[i]
                                if (rule.remarkKey == old.remarkKey
                                    && rule.category == old.category
                                    && Math.abs(rule.minNum - old.minNum) < 1e-6
                                ) {
                                    current[i] = newRule
                                    break
                                }
                            }
                        } else {
                            current.add(newRule)
                        }
                        AutoTagStore.saveRules(context, current)
                        refreshTick++
                        showEditor = false
                        Toast.makeText(context, "已保存", Toast.LENGTH_SHORT).show()
                    },
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }
}
