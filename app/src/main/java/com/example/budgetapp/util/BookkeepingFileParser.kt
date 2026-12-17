package com.example.budgetapp.util

import com.google.gson.JsonArray
import com.google.gson.JsonElement
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import org.apache.poi.ss.usermodel.Cell
import org.apache.poi.ss.usermodel.CellType
import org.apache.poi.ss.usermodel.DateUtil
import org.apache.poi.ss.usermodel.Row
import org.apache.poi.ss.usermodel.Sheet
import org.apache.poi.ss.usermodel.WorkbookFactory
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.charset.CodingErrorAction
import java.nio.charset.StandardCharsets
import java.text.ParsePosition
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale
import java.util.TimeZone
import java.util.zip.ZipInputStream

/**
 * 通用账单文件解析器（不依赖 Android Context）。
 *
 * 支持 CSV / TSV、Excel（xls / xlsx）、JSON，以及包含 CSV / JSON 的 ZIP。
 * 通过表头别名自动识别日期、收支、金额、分类、备注、账户等列，便于接入不同记账软件的导出文件。
 */
object BookkeepingFileParser {
    data class RawRecord(
        val dateText: String,
        val timeText: String,
        val typeText: String,
        val amountText: String,
        val incomeAmountText: String,
        val expenseAmountText: String,
        val category: String,
        val subCategory: String,
        val note: String,
        val account: String,
        val currency: String,
    )

    data class ParsedFile(
        val format: String,
        val headers: MutableList<String> = mutableListOf(),
        val records: MutableList<RawRecord> = mutableListOf(),
        var skippedRows: Int = 0,
        val warnings: MutableList<String> = mutableListOf(),
    )

    private data class ColumnMap(
        val date: Int = -1,
        val time: Int = -1,
        val type: Int = -1,
        val amount: Int = -1,
        val incomeAmount: Int = -1,
        val expenseAmount: Int = -1,
        val category: Int = -1,
        val subCategory: Int = -1,
        val note: Int = -1,
        val account: Int = -1,
        val currency: Int = -1,
    ) {
        val hasAmount: Boolean get() = amount >= 0 || incomeAmount >= 0 || expenseAmount >= 0
        val hasDate: Boolean get() = date >= 0
    }

    fun parse(bytes: ByteArray, fileName: String? = null): ParsedFile {
        if (bytes.isEmpty()) return ParsedFile("unknown", mutableListOf()).apply { warnings += "文件为空" }
        if (isZipOrXlsx(bytes)) {
            // 先尝试 Excel。xlsx 与普通 ZIP 都是 PK 头，WorkbookFactory 判定更准确。
            try {
                return parseWorkbook(bytes)
            } catch (t: Throwable) {
                val zipped = parseZipOfText(bytes)
                if (zipped != null) return zipped
            }
        }
        val text = decodeText(bytes).trimStart('\uFEFF')
        val trimmed = text.trimStart()
        if (trimmed.startsWith("{") || trimmed.startsWith("[")) {
            try {
                return parseJson(trimmed)
            } catch (t: Throwable) {
                // 个别导出文件扩展名是 JSON 但实际为 CSV，继续尝试文本解析。
            }
        }
        return parseDelimited(text, if (fileName?.endsWith(".tsv", true) == true) '\t' else null)
    }

    private fun isZipOrXlsx(bytes: ByteArray): Boolean =
        bytes.size >= 4 && bytes[0] == 0x50.toByte() && bytes[1] == 0x4B.toByte()

    private fun decodeText(bytes: ByteArray): String {
        if (bytes.size >= 2) {
            val b0 = bytes[0].toInt() and 0xFF
            val b1 = bytes[1].toInt() and 0xFF
            if (b0 == 0xFF && b1 == 0xFE) return String(bytes, 2, bytes.size - 2, Charsets.UTF_16LE)
            if (b0 == 0xFE && b1 == 0xFF) return String(bytes, 2, bytes.size - 2, Charsets.UTF_16BE)
        }
        val decoder = StandardCharsets.UTF_8.newDecoder()
            .onMalformedInput(CodingErrorAction.REPORT)
            .onUnmappableCharacter(CodingErrorAction.REPORT)
        return try {
            decoder.decode(ByteBuffer.wrap(bytes)).toString()
        } catch (_: Throwable) {
            String(bytes, charset("GB18030"))
        }
    }

    private fun parseWorkbook(bytes: ByteArray): ParsedFile {
        val result = ParsedFile("Excel", mutableListOf())
        WorkbookFactory.create(ByteArrayInputStream(bytes)).use { workbook ->
            val formatter = org.apache.poi.ss.usermodel.DataFormatter(Locale.CHINA)
            val allHeaders = LinkedHashSet<String>()
            for (sheetIndex in 0 until workbook.numberOfSheets) {
                val sheet = workbook.getSheetAt(sheetIndex)
                val rows = sheetRows(sheet, formatter)
                val (headerIndex, mapping) = findHeader(rows)
                if (headerIndex < 0 || !mapping.hasAmount) {
                    continue
                }
                val headers = rows[headerIndex].map { it.trim() }
                allHeaders.addAll(headers.filter { it.isNotEmpty() })
                for (r in headerIndex + 1 until rows.size) {
                    val row = rows[r]
                    if (row.all { it.isBlank() }) continue
                    val rec = toRecord(row, mapping)
                    if (rec == null) {
                        if (rowHasAnyValue(row)) result.skippedRows++
                    } else {
                        result.records.add(rec)
                    }
                }
            }
            if (result.records.isEmpty()) {
                result.warnings += "未在 Excel 中识别到同时包含日期和金额的数据表"
            }
            result.headers.clear()
            result.headers.addAll(allHeaders)
        }
        return result
    }

    private fun sheetRows(sheet: Sheet, formatter: org.apache.poi.ss.usermodel.DataFormatter): List<List<String>> {
        val rows = ArrayList<List<String>>()
        for (row: Row in sheet) {
            val maxCols = row.lastCellNum.coerceAtLeast(1).toInt()
            val cells = ArrayList<String>(maxCols)
            for (c in 0 until maxCols) {
                val cell: Cell? = row.getCell(c)
                val value = try {
                    if (cell != null && DateUtil.isCellDateFormatted(cell)) {
                        SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.CHINA).format(cell.dateCellValue)
                    } else {
                        formatter.formatCellValue(cell).trim()
                    }
                } catch (_: Throwable) {
                    formatter.formatCellValue(cell).trim()
                }
                cells.add(value)
            }
            rows.add(cells)
        }
        return rows
    }

    private fun parseDelimited(text: String, expectedDelimiter: Char?): ParsedFile {
        if (text.isBlank()) return ParsedFile("CSV", mutableListOf()).apply { warnings += "文件内容为空" }
        val delimiter = expectedDelimiter ?: detectDelimiter(text)
        val rows = parseCsv(text, delimiter)
        val result = ParsedFile(if (delimiter == '\t') "TSV" else "CSV", mutableListOf())
        val (headerIndex, mapping) = findHeader(rows)
        if (headerIndex < 0 || !mapping.hasAmount) {
            result.warnings += "未能识别表头中的金额列，请确认导出文件包含「金额」或「收入/支出金额」列"
            return result
        }
        result.headers.addAll(rows[headerIndex].map { it.trim() }.filter { it.isNotEmpty() })
        for (r in headerIndex + 1 until rows.size) {
            val row = rows[r]
            if (row.all { it.isBlank() }) continue
            val rec = toRecord(row, mapping)
            if (rec == null) {
                if (rowHasAnyValue(row)) result.skippedRows++
            } else {
                result.records.add(rec)
            }
        }
        return result
    }

    private fun detectDelimiter(text: String): Char {
        val sample = text.lineSequence().take(12).toList()
        val candidates = charArrayOf(',', '\t', ';', '|')
        var best = ','
        var bestScore = -1
        for (c in candidates) {
            val score = sample.maxOfOrNull { line -> countOutsideQuotes(line, c) } ?: 0
            if (score > bestScore) {
                bestScore = score
                best = c
            }
        }
        return best
    }

    private fun countOutsideQuotes(line: String, target: Char): Int {
        var quoted = false
        var count = 0
        for (ch in line) {
            if (ch == '"') quoted = !quoted
            else if (!quoted && ch == target) count++
        }
        return count
    }

    fun parseCsv(text: String, delimiter: Char): List<List<String>> {
        val rows = ArrayList<List<String>>()
        var row = ArrayList<String>()
        val field = StringBuilder()
        var quoted = false
        var i = 0
        while (i < text.length) {
            val ch = text[i]
            when {
                quoted -> {
                    if (ch == '"') {
                        if (i + 1 < text.length && text[i + 1] == '"') {
                            field.append('"')
                            i++
                        } else {
                            quoted = false
                        }
                    } else {
                        field.append(ch)
                    }
                }
                ch == '"' && field.isEmpty() -> quoted = true
                ch == delimiter -> {
                    row.add(field.toString().trim())
                    field.setLength(0)
                }
                ch == '\r' || ch == '\n' -> {
                    if (ch == '\r' && i + 1 < text.length && text[i + 1] == '\n') i++
                    row.add(field.toString().trim())
                    field.setLength(0)
                    if (row.any { it.isNotEmpty() }) rows.add(row)
                    row = ArrayList()
                }
                else -> field.append(ch)
            }
            i++
        }
        if (field.isNotEmpty() || row.isNotEmpty()) {
            row.add(field.toString().trim())
            if (row.any { it.isNotEmpty() }) rows.add(row)
        }
        return rows
    }

    private fun parseJson(text: String): ParsedFile {
        val root = JsonParser.parseString(text)
        val arrays = ArrayList<JsonArray>()
        collectArrays(root, arrays, 0)
        val array = arrays.filter { it.size() > 0 && it.any { e -> e.isJsonObject } }
            .maxByOrNull { it.size() }
            ?: return ParsedFile("JSON", mutableListOf()).apply { warnings += "未找到包含账单对象的 JSON 数组" }

        val canonicalHeaders = listOf(
            "交易时间", "日期", "时间", "收支", "分类", "二级分类",
            "金额", "收入金额", "支出金额", "备注", "账户", "币种",
        )
        val objectRows = ArrayList<LinkedHashMap<String, String>>()
        for (element in array) {
            if (!element.isJsonObject) continue
            val obj = element.asJsonObject
            val flattened = LinkedHashMap<String, String>()
            for ((key, value) in obj.entrySet()) {
                val canonical = canonicalJsonHeader(key) ?: continue
                val text = jsonValueToString(value)
                if (text.isNotBlank() && flattened[canonical].isNullOrBlank()) {
                    flattened[canonical] = text
                }
            }
            if (flattened.values.any { it.isNotBlank() }) objectRows.add(flattened)
        }
        val headers = canonicalHeaders
        val mapping = mapHeaders(headers)
        val result = ParsedFile("JSON", headers.toMutableList())
        if (!mapping.hasAmount) {
            result.warnings += "JSON 中未识别到金额字段（支持 amount / money / 金额 / 收支金额 等）"
            return result
        }
        for (row in objectRows) {
            val values = headers.map { row[it].orEmpty() }
            val rec = toRecord(values, mapping)
            if (rec == null) result.skippedRows++ else result.records.add(rec)
        }
        return result
    }

    /** 把 JSON 中不同软件使用的字段名归一为通用表头的列名。 */
    private fun canonicalJsonHeader(rawKey: String): String? {
        val h = normalizeHeader(rawKey)
        if (h.isEmpty()) return null
        if (h.contains("二级") || h.contains("子分类") || h.contains("子类别") || h == "subcategory") return "二级分类"
        return when {
            h == "date" || h == "日期" || h.contains("交易日期") || h.contains("记账日期") -> "日期"
            h == "time" || h == "时间" -> "时间"
            h == "datetime" || h.contains("交易时间") || h.contains("记账时间") || h.contains("创建时间") ||
                h.contains("付款时间") || h.contains("消费时间") || h.contains("发生时间") -> "日期"
            h == "type" || h == "direction" || h.contains("收支") || h == "类型" || h == "交易类型" -> "收支"
            h.contains("分类") || h.contains("类别") || h == "category" -> "分类"
            h.contains("收入") && (h.contains("金额") || h == "income") -> "收入金额"
            h.contains("支出") && (h.contains("金额") || h == "expense") -> "支出金额"
            h == "amount" || h == "money" || h == "total" || h == "value" || h == "金额" || h.contains("金额") -> "金额"
            h.contains("账户") || h == "account" || h == "accountname" || h.contains("支付方式") -> "账户"
            h.contains("币种") || h == "currency" || h == "currencycode" -> "币种"
            h.contains("备注") || h.contains("说明") || h.contains("商品") || h.contains("商户") ||
                h.contains("对方") || h.contains("标题") || h.contains("摘要") || h.contains("交易名称") ||
                h == "note" || h == "remark" || h == "memo" || h == "description" || h == "name" ||
                h == "payee" || h == "merchant" -> "备注"
            else -> null
        }
    }

    private fun collectArrays(element: JsonElement, out: MutableList<JsonArray>, depth: Int) {
        if (depth > 6) return
        if (element.isJsonArray) {
            out.add(element.asJsonArray)
            // 只向下一层寻找嵌套明细数组，防止把标签数组当作账单数组。
            for (item in element.asJsonArray) {
                if (item.isJsonObject) {
                    for ((_, value) in item.asJsonObject.entrySet()) {
                        if (value.isJsonArray) collectArrays(value, out, depth + 1)
                    }
                }
            }
        } else if (element.isJsonObject) {
            for ((_, value) in element.asJsonObject.entrySet()) {
                collectArrays(value, out, depth + 1)
            }
        }
    }

    private fun jsonValueToString(value: JsonElement): String {
        if (value == null || value.isJsonNull) return ""
        if (value.isJsonPrimitive) return value.asJsonPrimitive.asString.trim()
        if (value.isJsonObject) {
            val obj: JsonObject = value.asJsonObject
            for (key in listOf("name", "title", "displayName", "categoryName", "accountName", "value", "label")) {
                val v = obj.get(key)
                if (v != null && v.isJsonPrimitive) return v.asString.trim()
            }
            return obj.entrySet().joinToString(" ") { (k, v) ->
                if (v.isJsonPrimitive) "${k}:${v.asString}" else ""
            }.trim()
        }
        if (value.isJsonArray) {
            return value.asJsonArray.mapNotNull { if (it.isJsonPrimitive) it.asString else null }.joinToString("/")
        }
        return ""
    }

    private fun parseZipOfText(bytes: ByteArray): ParsedFile? {
        val merged = ParsedFile("ZIP", mutableListOf())
        var found = false
        try {
            ZipInputStream(ByteArrayInputStream(bytes)).use { zip ->
                var entry = zip.nextEntry
                while (entry != null) {
                    val name = entry.name.lowercase(Locale.ROOT)
                    if (!entry.isDirectory && (name.endsWith(".csv") || name.endsWith(".tsv") ||
                            name.endsWith(".json") || name.endsWith(".txt"))) {
                        val out = ByteArrayOutputStream()
                        val buf = ByteArray(16 * 1024)
                        var total = 0
                        while (true) {
                            val read = zip.read(buf)
                            if (read < 0) break
                            total += read
                            if (total > 40 * 1024 * 1024) break
                            out.write(buf, 0, read)
                        }
                        if (total <= 40 * 1024 * 1024) {
                            val text = decodeText(out.toByteArray()).trimStart('\uFEFF')
                            val parsed = if (text.trimStart().startsWith("{") || text.trimStart().startsWith("[")) {
                                runCatching { parseJson(text.trimStart()) }.getOrNull()
                            } else {
                                parseDelimited(text, if (name.endsWith(".tsv")) '\t' else null)
                            }
                            if (parsed != null && parsed.records.isNotEmpty()) {
                                found = true
                                merged.records.addAll(parsed.records)
                                merged.headers.addAll(parsed.headers)
                                merged.skippedRows += parsed.skippedRows
                                merged.warnings.addAll(parsed.warnings)
                            }
                        }
                    }
                    zip.closeEntry()
                    entry = zip.nextEntry
                }
            }
        } catch (t: Throwable) {
            return null
        }
        if (!found) return null
        merged.headers.distinct()
        return merged
    }

    private fun findHeader(rows: List<List<String>>): Pair<Int, ColumnMap> {
        var bestIndex = -1
        var bestMap = ColumnMap()
        var bestScore = 0
        val limit = minOf(rows.size, 50)
        for (i in 0 until limit) {
            val row = rows[i]
            if (row.count { it.isNotBlank() } < 2) continue
            val map = mapHeaders(row)
            if (!map.hasAmount) continue
            val score = (if (map.hasDate) 5 else 0) + (if (map.amount >= 0) 3 else 0) +
                (if (map.type >= 0) 2 else 0) + (if (map.incomeAmount >= 0 || map.expenseAmount >= 0) 2 else 0) +
                (if (map.category >= 0) 2 else 0) + (if (map.note >= 0) 1 else 0) +
                (if (map.account >= 0) 1 else 0)
            if (score > bestScore) {
                bestScore = score
                bestIndex = i
                bestMap = map
            }
        }
        return bestIndex to bestMap
    }

    private fun normalizeHeader(raw: String): String {
        var s = raw.replace("\uFEFF", "").trim().lowercase(Locale.ROOT)
        s = s.replace('（', '(').replace('）', ')').replace('：', ':')
        s = s.replace(Regex("""\s+"""), "").replace("_", "").replace("-", "")
        s = s.replace(Regex("""\(.*?\)"""), "")
        s = s.replace(Regex("""\[.*?]"""), "")
        s = s.replace("人民币", "").replace("(元)", "").replace("元", "")
        s = s.replace("rmb", "").replace("cny", "")
        return s
    }

    private fun mapHeaders(rawHeaders: List<String>): ColumnMap {
        val headers = rawHeaders.map { normalizeHeader(it) }
        var date = -1; var time = -1; var type = -1; var amount = -1
        var incomeAmount = -1; var expenseAmount = -1; var category = -1
        var subCategory = -1; var note = -1; var account = -1; var currency = -1

        fun firstMatch(aliases: List<String>, exclude: (String) -> Boolean = { false }): Int {
            // 精确匹配优先，其次按包含关系匹配。
            aliases.forEach { alias ->
                val idx = headers.indexOfFirst { it == alias && !exclude(it) }
                if (idx >= 0) return idx
            }
            aliases.forEach { alias ->
                if (alias.length < 2) return@forEach
                val idx = headers.indexOfFirst { it.contains(alias) && !exclude(it) }
                if (idx >= 0) return idx
            }
            return -1
        }

        val amountExclude = { h: String ->
            h.contains("收入") || h.contains("支出") || h.contains("余额") || h.contains("优惠") ||
                h.contains("折扣") || h.contains("手续费") || h.contains("原价") || h.contains("预算") ||
                h.contains("额度") || h.contains("退款") && !h.contains("交易") || h.contains("报销")
        }
        incomeAmount = firstMatch(
            listOf("收入金额", "收入额", "收入", "收入(元)", "贷方金额", "入账金额", "credit", "income"),
        ) { h -> h.contains("收支") || h.contains("类型") || h.contains("分类") }
        expenseAmount = firstMatch(
            listOf("支出金额", "支出额", "支出", "支出(元)", "借方金额", "消费金额", "debit", "expense"),
        ) { h -> h.contains("收支") || h.contains("类型") || h.contains("分类") }
        amount = firstMatch(
            listOf(
                "金额", "交易金额", "收支金额", "发生金额", "交易额", "账单金额", "总金额", "支付金额",
                "消费金额", "记账金额", "money", "amount", "total", "value",
            ),
            amountExclude,
        )
        if (amount < 0 && incomeAmount < 0 && expenseAmount < 0) {
            amount = headers.indexOfFirst { it.contains("金额") && !amountExclude(it) }
        }

        subCategory = firstMatch(listOf("二级分类", "子分类", "子类别", "小分类", "subcategory", "sub_category"))
        category = firstMatch(
            listOf("分类", "类别", "交易分类", "账目分类", "收支分类", "一级分类", "消费分类", "category"),
        ) { h -> h == headers.getOrNull(subCategory) || h.contains("二级") || h.contains("子分类") || h.contains("收支类型") || h.contains("交易类型") }

        type = firstMatch(
            listOf(
                "收支", "收/支", "收支类型", "收支方向", "方向", "类型", "交易类型", "借贷标志",
                "资金方向", "in/out", "income/expense", "type", "direction",
            ),
        ) { h -> h.contains("分类") || h.contains("类别") }

        subCategory = if (subCategory >= 0) subCategory else firstMatch(
            listOf("二级分类", "子分类", "子类别", "小分类", "subcategory", "sub_category"),
        )
        category = if (category >= 0) category else firstMatch(
            listOf("分类", "类别", "交易分类", "账目分类", "收支分类", "一级分类", "消费分类", "category"),
        ) { h -> h.contains("二级") || h.contains("子分类") || h.contains("类型") && h.contains("交易") }

        note = firstMatch(
            listOf(
                "备注", "备注说明", "说明", "商品说明", "商品名称", "商品", "商户", "商户名称",
                "交易对方", "交易对象", "对方", "交易商户", "收款方", "付款方", "标题", "摘要",
                "交易名称", "交易信息", "note", "remark", "memo", "description", "payee", "merchant", "name",
            ),
        ) { h -> h == headers.getOrNull(category) || h == headers.getOrNull(subCategory) || h.contains("分类") }
        account = firstMatch(
            listOf(
                "账户", "账户名称", "支付账户", "资金账户", "资产", "账户1", "支付方式",
                "收付款方式", "收付款账户", "资金来源", "钱包", "account", "accountname", "payment",
            ),
        ) { h -> h == headers.getOrNull(note) && h.contains("备注") }
        currency = firstMatch(listOf("币种", "货币", "currency", "currencycode"))

        // 日期列：优先明确含「日期」的列，否则选择完整的交易时间列。
        date = firstMatch(
            listOf("日期", "交易时间", "交易日期", "记账时间", "记账日期", "消费时间", "消费日期", "付款时间", "创建时间", "date", "datetime", "time", "发生时间"),
        ) { h -> h.contains("类型") || h.contains("时长") }
        val explicitDate = headers.indexOfFirst { it.contains("日期") || it == "date" }.let { idx ->
            if (idx >= 0) idx else headers.indexOfFirst {
                it.contains("交易时间") || it.contains("记账时间") || it == "datetime"
            }
        }
        if (explicitDate >= 0) date = explicitDate
        // 单独的时间列：只接受“时间”“time”“交易时间”，且不能与日期列相同。
        time = headers.indices.firstOrNull { idx ->
            idx != date && (headers[idx] == "时间" || headers[idx] == "time" || headers[idx] == "交易时间") &&
                !headers[idx].contains("日期")
        } ?: -1
        if (time < 0) {
            val timeToken = headers.indexOfFirst { it == "时分秒" || it == "交易时分" }
            if (timeToken >= 0 && timeToken != date) time = timeToken
        }
        if (date < 0) {
            date = headers.indexOfFirst { it == "交易时间" || it == "datetime" || it == "time" }
        }

        return ColumnMap(
            date, time, type, amount, incomeAmount, expenseAmount,
            category, subCategory, note, account, currency,
        )
    }

    private fun cell(row: List<String>, index: Int): String {
        if (index < 0 || index >= row.size) return ""
        return row[index].trim()
    }

    private fun toRecord(row: List<String>, map: ColumnMap): RawRecord? {
        if (!map.hasAmount || !map.hasDate) return null
        val date = cell(row, map.date)
        val time = cell(row, map.time)
        val type = cell(row, map.type)
        val amount = cell(row, map.amount)
        val income = cell(row, map.incomeAmount)
        val expense = cell(row, map.expenseAmount)
        if (date.isBlank()) return null
        if (amount.isBlank() && income.isBlank() && expense.isBlank()) return null
        return RawRecord(
            dateText = date,
            timeText = time,
            typeText = type,
            amountText = amount,
            incomeAmountText = income,
            expenseAmountText = expense,
            category = cell(row, map.category),
            subCategory = cell(row, map.subCategory),
            note = cell(row, map.note),
            account = cell(row, map.account),
            currency = cell(row, map.currency),
        )
    }

    private fun rowHasAnyValue(row: List<String>): Boolean = row.any { it.isNotBlank() }

    /** 将常见的导出时间格式解析为毫秒时间戳；失败返回 null。 */
    fun parseDateTime(dateText: String, timeText: String = "", nowMillis: Long = System.currentTimeMillis()): Long? {
        var raw = dateText.trim().replace("\uFEFF", "")
        if (raw.isBlank()) return null
        val time = timeText.trim().replace('：', ':')

        // Unix 时间戳（秒或毫秒）
        raw.toLongOrNull()?.let { numeric ->
            if (numeric in 1_000_000_000L..4_000_000_000L) return numeric * 1000L
            if (numeric in 1_000_000_000_000L..4_000_000_000_000L) return numeric
            // Excel 序列日期（1900 日期系统）
            if (numeric.toDouble() in 20_000.0..90_000.0) {
                return ((numeric.toDouble() - 25569.0) * 86400000.0).toLong()
            }
        }
        raw.toDoubleOrNull()?.let { numeric ->
            if (numeric in 20_000.0..90_000.0) {
                return ((numeric - 25569.0) * 86400000.0).toLong()
            }
        }

        raw = raw.replace("年", "-").replace("月", "-").replace("日", " ")
            .replace("/", "-").replace(".", "-")
        if (raw.contains("T")) raw = raw.replace("T", " ")
        raw = raw.replace(Regex("""\s+"""), " ").trim()
        val normalizedTime = time.replace(Regex("""\s+"""), " ").trim()
        var combined = raw
        val hasTimeInDate = Regex("""\d{1,2}:\d{2}""").containsMatchIn(raw)
        if (!hasTimeInDate && normalizedTime.isNotBlank()) {
            if (normalizedTime.contains(":")) combined = "$raw $normalizedTime"
            else if (normalizedTime.matches(Regex("""\d{5,6}"""))) {
                combined = "$raw ${normalizedTime.padStart(6, '0').let { "${it.substring(0, 2)}:${it.substring(2, 4)}:${it.substring(4, 6)}" }}"
            }
        }
        combined = combined.replace('：', ':')

        val fullPatterns = listOf(
            "yyyy-M-d H:m:s", "yyyy-M-d H:m", "yyyy-M-d", "yyyyMMdd HHmmss", "yyyyMMdd HH:mm:ss",
            "yyyyMMdd", "M-d H:m:s", "M-d H:m", "yyyy-M-d'T'H:m:s",
        )
        for (pattern in fullPatterns) {
            val sdf = SimpleDateFormat(pattern, Locale.CHINA).apply { isLenient = false }
            val pos = ParsePosition(0)
            val parsed = sdf.parse(combined, pos)
            if (parsed != null && pos.index >= combined.length - 1) {
                if (!pattern.contains("y")) {
                    val cal = Calendar.getInstance().apply {
                        timeInMillis = parsed.time
                        set(Calendar.YEAR, Calendar.getInstance().apply { timeInMillis = nowMillis }.get(Calendar.YEAR))
                    }
                    return cal.timeInMillis
                }
                // 只有日期的格式，默认落在当天中午，避免时区/夏令时造成跨日。
                if (!pattern.contains("H")) {
                    val cal = Calendar.getInstance().apply {
                        timeInMillis = parsed.time
                        set(Calendar.HOUR_OF_DAY, 12)
                        set(Calendar.MINUTE, 0)
                        set(Calendar.SECOND, 0)
                        set(Calendar.MILLISECOND, 0)
                    }
                    return cal.timeInMillis
                }
                return parsed.time
            }
        }
        return null
    }

    /** 金额清洗：去掉货币符号、千分位、括号负数、中文后缀。返回带符号的金额；无法解析返回 null。 */
    fun parseAmount(raw: String): Double? {
        if (raw.isBlank()) return null
        var s = raw.trim().replace("\uFEFF", "").replace(" ", "")
        var negative = false
        if (s.startsWith("(") && s.endsWith(")")) {
            negative = true
            s = s.substring(1, s.length - 1)
        }
        if (s.startsWith("-") || s.startsWith("−")) {
            negative = true
            s = s.substring(1)
        }
        s = s.replace(Regex("""(?i)[¥￥$€£]|rmb|cny|usd|元|块"""), "")
        s = s.replace(",", "").replace("，", "")
        val value = s.toDoubleOrNull() ?: return null
        if (value.isNaN() || value.isInfinite()) return null
        return if (negative) -kotlin.math.abs(value) else value
    }

    /** 收支方向：0 支出、1 收入、-1 跳过（转账/中性）、-2 无法判断。 */
    fun parseType(typeText: String, amountText: String?, incomeText: String?, expenseText: String?): Int {
        val t = typeText.trim().lowercase(Locale.ROOT)
        if (t.isNotEmpty()) {
            if (listOf("转账", "资产互转", "内部转账", "还款", "不计收支", "中性", "其他", "transfer").any { t.contains(it) }) return -1
            if (listOf("收入", "入账", "收款", "退款", "返现", "报销", "income", "credit", "in").any {
                    t == it || t.contains(it)
                }) return 1
            if (listOf("支出", "付款", "消费", "expense", "debit", "out").any { t == it || t.contains(it) }) return 0
            if (t == "收" || t == "入") return 1
            if (t == "支" || t == "出") return 0
        }
        val income = parseAmount(incomeText.orEmpty())
        val expense = parseAmount(expenseText.orEmpty())
        if (income != null && kotlin.math.abs(income) > 0.0001 && (expense == null || kotlin.math.abs(expense) < 0.0001)) return 1
        if (expense != null && kotlin.math.abs(expense) > 0.0001 && (income == null || kotlin.math.abs(income) < 0.0001)) return 0
        if (t.isEmpty()) {
            // 没有方向列时，带负号的金额通常表示支出；正数默认支出。
            return 0
        }
        return -2
    }

    fun resolveAmount(type: Int, amountText: String?, incomeText: String?, expenseText: String?): Double? {
        val chosen = when (type) {
            1 -> incomeText?.takeIf { it.isNotBlank() } ?: amountText
            else -> if (amountText.isNullOrBlank()) expenseText else amountText
        }
        return parseAmount(chosen.orEmpty())?.let { kotlin.math.abs(it) }
    }
}
