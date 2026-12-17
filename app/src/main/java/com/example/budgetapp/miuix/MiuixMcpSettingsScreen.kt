package com.example.budgetapp.miuix

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.budgetapp.mcp.McpConfig
import com.example.budgetapp.mcp.McpLocalServer
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.extra.SuperSwitch
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * 「本地 MCP 服务」设置页。
 *
 * 面向 AI 客户端（Claude Desktop / Cherry Studio / DSH 等）的标准 Model Context Protocol 服务：
 * 只监听 127.0.0.1，默认关闭，由用户在本页手动开启；提供只读账本查询工具。
 */
@Composable
fun MiuixMcpSettingsScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    var enabled by remember { mutableStateOf(McpConfig.isEnabled(context)) }
    var portText by remember { mutableStateOf(McpConfig.getPort(context).toString()) }
    var token by remember { mutableStateOf(McpConfig.ensureToken(context)) }
    var running by remember { mutableStateOf(McpLocalServer.isRunning()) }
    var lastError by remember { mutableStateOf(McpLocalServer.getLastError()) }
    var refresh by remember { mutableStateOf(0) }

    fun refreshState() {
        running = McpLocalServer.isRunning()
        lastError = McpLocalServer.getLastError()
        enabled = McpConfig.isEnabled(context)
        token = McpConfig.ensureToken(context)
        refresh++
    }

    fun copyText(label: String, text: String) {
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        cm?.setPrimaryClip(ClipData.newPlainText(label, text))
        Toast.makeText(context, "已复制", Toast.LENGTH_SHORT).show()
    }

    val endpoint = "http://127.0.0.1:${McpConfig.getPort(context)}/mcp"
    val configJson = "{\n  \"mcpServers\": {\n    \"buka-ledger\": {\n" +
            "      \"type\": \"http\",\n" +
            "      \"url\": \"$endpoint\",\n" +
            "      \"headers\": { \"Authorization\": \"Bearer $token\" }\n" +
            "    }\n  }\n}"

    MiuixAdaptiveScaffold(title = "MCP 服务", onBack = onBack) { paddingValues, listState ->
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
                SmallTitle(text = "本地 MCP 服务")
                MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
                    SuperSwitch(
                        title = "启用本地 MCP 服务",
                        summary = "仅监听本机 127.0.0.1，默认关闭；供支持 Model Context Protocol 的 AI 客户端读取账本",
                        checked = enabled,
                        onCheckedChange = { checked ->
                            if (checked) {
                                McpConfig.setEnabled(context, true)
                                McpConfig.ensureToken(context)
                                val ok = McpLocalServer.start(context)
                                if (!ok) {
                                    McpConfig.setEnabled(context, false)
                                    McpLocalServer.stop()
                                    Toast.makeText(context, "启动失败：${McpLocalServer.getLastError()}", Toast.LENGTH_LONG).show()
                                } else {
                                    Toast.makeText(context, "本地 MCP 服务已开启", Toast.LENGTH_SHORT).show()
                                }
                            } else {
                                McpConfig.setEnabled(context, false)
                                McpLocalServer.stop()
                                Toast.makeText(context, "本地 MCP 服务已关闭", Toast.LENGTH_SHORT).show()
                            }
                            refreshState()
                        }
                    )
                    Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
                        Text(
                            text = if (running) "状态：运行中 · $endpoint" else "状态：已停止",
                            fontSize = 13.sp,
                            color = if (running) MiuixTheme.colorScheme.primary else MiuixTheme.colorScheme.onSurfaceVariantSummary
                        )
                        if (!running && lastError.isNotBlank()) {
                            Text(
                                text = "上次启动错误：$lastError",
                                fontSize = 12.sp,
                                color = MiuixTheme.colorScheme.error
                            )
                        }
                    }
                }
            }

            item {
                SmallTitle(text = "连接参数")
                MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            TextField(
                                value = portText,
                                onValueChange = { portText = it.filter { c -> c.isDigit() }.take(5) },
                                label = "端口（1024-65535）",
                                singleLine = true,
                                modifier = Modifier.weight(1f)
                            )
                            TextButton(
                                text = "保存端口",
                                onClick = {
                                    val p = portText.toIntOrNull()
                                    if (p == null || !McpConfig.isValidPort(p)) {
                                        Toast.makeText(context, "端口需在 1024-65535 之间", Toast.LENGTH_SHORT).show()
                                    } else {
                                        McpConfig.setPort(context, p)
                                        if (McpConfig.isEnabled(context)) {
                                            McpLocalServer.stop()
                                            McpLocalServer.start(context)
                                        }
                                        refreshState()
                                        Toast.makeText(context, "端口已保存", Toast.LENGTH_SHORT).show()
                                    }
                                },
                                modifier = Modifier.padding(top = 4.dp)
                            )
                        }
                        Text(
                            text = "访问令牌（Bearer）：$token",
                            fontSize = 13.sp,
                            color = MiuixTheme.colorScheme.onSurface
                        )
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            TextButton(
                                text = "复制令牌",
                                onClick = { copyText("MCP Token", token) },
                                modifier = Modifier.weight(1f)
                            )
                            TextButton(
                                text = "重置令牌",
                                onClick = {
                                    token = McpConfig.resetToken(context)
                                    if (McpLocalServer.isRunning()) {
                                        McpLocalServer.stop()
                                        McpLocalServer.start(context)
                                    }
                                    refreshState()
                                    Toast.makeText(context, "令牌已重置", Toast.LENGTH_SHORT).show()
                                },
                                modifier = Modifier.weight(1f)
                            )
                        }
                        TextButton(
                            text = "复制 MCP 客户端配置（JSON）",
                            colors = ButtonDefaults.textButtonColorsPrimary(),
                            onClick = { copyText("MCP Config", configJson) },
                            modifier = Modifier.fillMaxWidth()
                        )
                        Text(
                            text = "配置文件可直接粘贴到支持 MCP 的客户端（如 Claude Desktop、Cherry Studio）。手机端客户端填上面的地址与 Bearer 令牌；电脑端可先执行 adb forward tcp:${McpConfig.getPort(context)} tcp:${McpConfig.getPort(context)} 再连接 127.0.0.1。",
                            fontSize = 12.sp,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                        )
                    }
                }
            }

            item {
                SmallTitle(text = "可用工具（只读）")
                MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(text = "list_transactions · 按月份/类型/分类查询账单", fontSize = 14.sp, fontWeight = FontWeight.Medium, color = MiuixTheme.colorScheme.onSurface)
                        Text(text = "get_summary · 指定月份收入、支出、结余与笔数", fontSize = 14.sp, fontWeight = FontWeight.Medium, color = MiuixTheme.colorScheme.onSurface)
                        Text(text = "list_categories · 支出/收入分类与二级分类", fontSize = 14.sp, fontWeight = FontWeight.Medium, color = MiuixTheme.colorScheme.onSurface)
                        Text(text = "list_assets · 资产账户与余额", fontSize = 14.sp, fontWeight = FontWeight.Medium, color = MiuixTheme.colorScheme.onSurface)
                        Text(
                            text = "工具只读，不会修改账本。服务只在应用进程存活且开关开启时可用。",
                            fontSize = 12.sp,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                        )
                    }
                }
            }
        }
    }
}
