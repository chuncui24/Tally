package com.example.budgetapp.util

import android.content.Context
import android.net.Uri
import com.example.budgetapp.BackupData
import com.example.budgetapp.database.AssetAccount
import com.example.budgetapp.database.Transaction
import java.io.ByteArrayOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * 通用第三方记账软件导入器。
 *
 * 混合 CSV / Excel / JSON 导出文件均可通过表头自动匹配导入。预设的「随手记」「鲨鱼记账」等入口
 * 与本导入器共用解析逻辑；格式差异主要由表头别名和字段值规则处理，不需要为每个应用复制一套代码。
 */
object UniversalBookkeepingImporter {
    private const val MAX_FILE_BYTES = 80 * 1024 * 1024

    /** 最近一次导入的统计文案，供设置页在导入完成后提示用户。 */
    @Volatile
    var lastSummary: String = ""
        private set

    @JvmStatic
    fun importFromUri(context: Context, uri: Uri, sourceName: String, allAssets: List<AssetAccount>?): BackupData {
        val bytes = readAllBytes(context, uri)
        val displayName = queryDisplayName(context, uri)
        val parsed = BookkeepingFileParser.parse(bytes, displayName)

        val expCats = ArrayList(CategoryManager.getExpenseCategories(context))
        val incCats = ArrayList(CategoryManager.getIncomeCategories(context))
        val subCatMap = LinkedHashMap<String, MutableList<String>>()
        for (cat in expCats + incCats) {
            val subs = CategoryManager.getSubCategories(context, cat)
            if (!subs.isNullOrEmpty()) subCatMap[cat] = ArrayList(subs)
        }

        val existingAssets = allAssets.orEmpty()
        var maxAssetId = existingAssets.maxOfOrNull { it.id } ?: 0
        val newAssets = ArrayList<AssetAccount>()
        val assetIds = LinkedHashMap<String, Int>()
        fun resolveAsset(accountName: String): Int {
            val name = accountName.trim()
            if (name.isEmpty()) return 0
            existingAssets.firstOrNull { it.name.equals(name, ignoreCase = true) }?.let { return it.id }
            assetIds[name]?.let { return it }
            val id = ++maxAssetId
            val asset = AssetAccount(name, 0.0, 0)
            asset.id = id
            newAssets.add(asset)
            assetIds[name] = id
            return id
        }

        val transactions = ArrayList<Transaction>()
        var skipped = parsed.skippedRows
        var skippedTransfer = 0
        val noteTime = SimpleDateFormat("MM-dd HH:mm ", Locale.getDefault())

        for (rec in parsed.records) {
            val type = BookkeepingFileParser.parseType(
                rec.typeText, rec.amountText, rec.incomeAmountText, rec.expenseAmountText
            )
            if (type == -1) {
                skippedTransfer++
                continue
            }
            if (type !in 0..1) {
                skipped++
                continue
            }
            val amount = BookkeepingFileParser.resolveAmount(
                type, rec.amountText, rec.incomeAmountText, rec.expenseAmountText
            )
            if (amount == null || amount <= 0.0) {
                skipped++
                continue
            }
            val parsedDate = BookkeepingFileParser.parseDateTime(rec.dateText, rec.timeText)
            if (parsedDate == null) {
                skipped++
                continue
            }

            var category = rec.category.trim()
            var subCategory = rec.subCategory.trim()
            if (category.isNotEmpty() && subCategory.isEmpty()) {
                val split = splitCategory(category)
                if (split != null) {
                    category = split.first
                    subCategory = split.second
                }
            }
            val validList = if (type == 1) incCats else expCats
            if (category.isEmpty()) category = if (type == 1) "其他收入" else "其他"
            val canonical = validList.firstOrNull { it.equals(category, ignoreCase = true) } ?: category
            if (canonical !in validList) {
                validList.add(canonical)
            }
            category = canonical

            if (subCategory.isNotBlank()) {
                val subs = subCatMap.getOrPut(category) { ArrayList() }
                if (subs.none { it.equals(subCategory, ignoreCase = true) }) subs.add(subCategory)
            }

            var note = rec.note.trim()
            if (note.isEmpty()) note = rec.category.trim()
            if (note.isEmpty()) note = "$sourceName 导入"
            if (note.length > 80) note = note.take(80)

            val t = Transaction()
            t.date = parsedDate
            t.type = type
            t.amount = Math.round(amount * 100.0) / 100.0
            t.category = category
            t.subCategory = subCategory
            t.note = noteTime.format(Date(parsedDate)) + note
            t.remark = ""
            t.assetId = resolveAsset(rec.account)
            t.currencySymbol = normalizeCurrency(rec.currency)
            t.photoPath = ""
            t.targetObject = ""
            t.isSettled = true
            t.ledgerId = 1L
            transactions.add(t)
        }

        val details = ArrayList<String>()
        if (skipped > 0) details.add("跳过 $skipped 行无效或缺少日期/金额的数据")
        if (skippedTransfer > 0) details.add("忽略 $skippedTransfer 条转账/中性流水")
        parsed.warnings.firstOrNull()?.let { if (transactions.isEmpty()) details.add(it) }
        lastSummary = if (transactions.isNotEmpty()) {
            "识别到 ${transactions.size} 条账单" + if (details.isNotEmpty()) "（${details.joinToString("，")}）" else ""
        } else {
            "未能解析账单" + if (details.isNotEmpty()) "：${details.joinToString("；")}" else "，请检查导出文件是否包含日期、金额和收支方向列"
        }

        if (transactions.isEmpty()) {
            throw IllegalArgumentException(lastSummary)
        }

        val data = BackupData(transactions, newAssets)
        data.expenseCategories = expCats
        data.incomeCategories = incCats
        data.subCategoryMap = subCatMap
        return data
    }

    private fun splitCategory(category: String): Pair<String, String>? {
        val separators = listOf(" / ", " > ", " - ", "/", ">", "|", " - ")
        for (sep in separators) {
            val idx = category.indexOf(sep)
            if (idx in 1 until category.length - 1) {
                val left = category.substring(0, idx).trim()
                val right = category.substring(idx + sep.length).trim()
                if (left.isNotEmpty() && right.isNotEmpty() && left.length <= 12 && right.length <= 20) {
                    return left to right
                }
            }
        }
        return null
    }

    private fun normalizeCurrency(raw: String): String {
        val s = raw.trim()
        if (s.isEmpty()) return "¥"
        return when {
            s.contains("USD", true) || s.contains("美元") || s.contains("$") -> "$"
            s.contains("EUR", true) || s.contains("欧元") || s.contains("€") -> "€"
            s.contains("GBP", true) || s.contains("英镑") || s.contains("£") -> "£"
            s.contains("JPY", true) || s.contains("日元") || s.contains("円") -> "¥"
            s.contains("HKD", true) || s.contains("港币") -> "HK$"
            s.contains("CNY", true) || s.contains("RMB", true) || s.contains("人民币") || s.contains("¥") || s.contains("￥") -> "¥"
            else -> s.take(4)
        }
    }

    private fun readAllBytes(context: Context, uri: Uri): ByteArray {
        val input = context.contentResolver.openInputStream(uri)
            ?: throw IllegalArgumentException("无法打开所选文件")
        input.use { stream ->
            val out = ByteArrayOutputStream()
            val buffer = ByteArray(32 * 1024)
            var total = 0
            while (true) {
                val read = stream.read(buffer)
                if (read < 0) break
                total += read
                if (total > MAX_FILE_BYTES) throw IllegalArgumentException("文件超过 80 MB，请先拆分后导入")
                out.write(buffer, 0, read)
            }
            return out.toByteArray()
        }
    }

    private fun queryDisplayName(context: Context, uri: Uri): String? {
        return try {
            context.contentResolver.query(uri, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null)
                ?.use { cursor ->
                    if (cursor.moveToFirst()) cursor.getString(0) else null
                }
        } catch (_: Throwable) {
            uri.lastPathSegment
        }
    }
}
