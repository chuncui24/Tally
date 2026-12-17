package com.example.budgetapp.util

import org.apache.poi.xssf.usermodel.XSSFWorkbook
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.nio.charset.Charset
import java.util.Calendar

class BookkeepingFileParserTest {
    @Test
    fun csvWithQuotedCommaAndSeparateCategory() {
        val csv = """
            随手记账单导出
            导出时间,2026-12-01
            交易时间,收支,分类,二级分类,金额,账户,备注
            2026-11-30 12:35:20,支出,餐饮,午餐,35.50,零钱,"牛肉面,加蛋"
            2026-12-01 09:05:00,收入,工资,,8000,银行卡,11月工资
        """.trimIndent()
        val parsed = BookkeepingFileParser.parse(csv.toByteArray(), "suishouji.csv")
        assertEquals("CSV", parsed.format)
        assertEquals("warnings=${parsed.warnings} skipped=${parsed.skippedRows} headers=${parsed.headers}", 2, parsed.records.size)
        val first = parsed.records[0]
        assertEquals("2026-11-30 12:35:20", first.dateText)
        assertEquals("支出", first.typeText)
        assertEquals("餐饮", first.category)
        assertEquals("午餐", first.subCategory)
        assertEquals("35.50", first.amountText)
        assertEquals("零钱", first.account)
        assertEquals("牛肉面,加蛋", first.note)
        assertEquals(0, BookkeepingFileParser.parseType(first.typeText, first.amountText, first.incomeAmountText, first.expenseAmountText))
        assertEquals(35.5, BookkeepingFileParser.resolveAmount(0, first.amountText, first.incomeAmountText, first.expenseAmountText)!!, 0.001)
        assertEquals(1, BookkeepingFileParser.parseType(parsed.records[1].typeText, parsed.records[1].amountText, parsed.records[1].incomeAmountText, parsed.records[1].expenseAmountText))
    }

    @Test
    fun csvWithSeparateIncomeExpenseColumns() {
        val csv = "日期,收入金额,支出金额,交易分类,备注,账户\n" +
            "2026/12/01,120.00,,兼职,稿费,支付宝\n" +
            "2026/12/02,,28.80,交通,地铁,微信\n"
        val parsed = BookkeepingFileParser.parse(csv.toByteArray(), "generic.csv")
        assertEquals("warnings=${parsed.warnings} skipped=${parsed.skippedRows} headers=${parsed.headers}", 2, parsed.records.size)
        assertEquals(1, BookkeepingFileParser.parseType(parsed.records[0].typeText, parsed.records[0].amountText, parsed.records[0].incomeAmountText, parsed.records[0].expenseAmountText))
        assertEquals(120.0, BookkeepingFileParser.resolveAmount(1, parsed.records[0].amountText, parsed.records[0].incomeAmountText, parsed.records[0].expenseAmountText)!!, 0.001)
        assertEquals(0, BookkeepingFileParser.parseType(parsed.records[1].typeText, parsed.records[1].amountText, parsed.records[1].incomeAmountText, parsed.records[1].expenseAmountText))
        assertEquals(28.8, BookkeepingFileParser.resolveAmount(0, parsed.records[1].amountText, parsed.records[1].incomeAmountText, parsed.records[1].expenseAmountText)!!, 0.001)
    }

    @Test
    fun jsonNestedCategoryAndMoneyField() {
        val json = """
            {"data":{"list":[
              {"date":"2026-12-01 08:30:00","type":"支出","category":{"name":"餐饮"},"money":18.5,"remark":"早餐","account":{"name":"微信零钱"}},
              {"date":"2026-12-01 10:00:00","type":"收入","category":"奖金","amount":"¥500.00","note":"月度奖励"}
            ]}}
        """.trimIndent()
        val parsed = BookkeepingFileParser.parse(json.toByteArray(), "export.json")
        assertEquals("JSON", parsed.format)
        assertEquals(2, parsed.records.size)
        assertEquals("餐饮", parsed.records[0].category)
        assertEquals("18.5", parsed.records[0].amountText)
        assertEquals("微信零钱", parsed.records[0].account)
        assertEquals("¥500.00", parsed.records[1].amountText)
        assertEquals("奖金", parsed.records[1].category)
    }

    @Test
    fun gbkCsvIsDecoded() {
        val csv = "交易日期,收/支,交易分类,交易金额,交易对方,支付方式\n" +
            "2026-11-20 19:00:00,支出,购物,66.00,超市,银行卡\n"
        val bytes = csv.toByteArray(Charset.forName("GBK"))
        val parsed = BookkeepingFileParser.parse(bytes, "gbk.csv")
        assertEquals(1, parsed.records.size)
        assertEquals("购物", parsed.records[0].category)
        assertEquals("超市", parsed.records[0].note)
        assertEquals("银行卡", parsed.records[0].account)
    }

    @Test
    fun xlsxDateCellsAreParsed() {
        val workbook = XSSFWorkbook()
        val sheet = workbook.createSheet("账单")
        val meta = sheet.createRow(0)
        meta.createCell(0).setCellValue("导出时间")
        meta.createCell(1).setCellValue("2026-12-02")
        val header = sheet.createRow(1)
        listOf("日期", "类型", "分类", "金额", "账户", "备注").forEachIndexed { idx, text ->
            header.createCell(idx).setCellValue(text)
        }
        val row = sheet.createRow(2)
        val cal = Calendar.getInstance().apply { set(2026, Calendar.NOVEMBER, 30, 12, 30, 0); set(Calendar.MILLISECOND, 0) }
        row.createCell(0).setCellValue(cal.time)
        row.createCell(1).setCellValue("支出")
        row.createCell(2).setCellValue("餐饮")
        row.createCell(3).setCellValue(42.0)
        row.createCell(4).setCellValue("现金")
        row.createCell(5).setCellValue("午饭")
        val out = ByteArrayOutputStream()
        workbook.use { it.write(out) }

        val parsed = BookkeepingFileParser.parse(out.toByteArray(), "bills.xlsx")
        assertEquals("Excel", parsed.format)
        assertEquals(1, parsed.records.size)
        val rec = parsed.records[0]
        assertEquals("支出", rec.typeText)
        assertEquals(42.0, BookkeepingFileParser.parseAmount(rec.amountText)!!, 0.001)
        val millis = BookkeepingFileParser.parseDateTime(rec.dateText, rec.timeText)
        assertNotNull(millis)
        val calCheck = Calendar.getInstance().apply { timeInMillis = millis!! }
        assertEquals(2026, calCheck.get(Calendar.YEAR))
        assertEquals(Calendar.NOVEMBER, calCheck.get(Calendar.MONTH))
        assertEquals(30, calCheck.get(Calendar.DAY_OF_MONTH))
    }

    @Test
    fun amountAndDateEdgeCases() {
        assertEquals(1234.56, BookkeepingFileParser.parseAmount("¥1,234.56")!!, 0.001)
        assertEquals(-50.0, BookkeepingFileParser.parseAmount("(50.00)")!!, 0.001)
        assertEquals(-12.3, BookkeepingFileParser.parseAmount("-12.30元")!!, 0.001)
        assertEquals(-1, BookkeepingFileParser.parseType("不计收支", "10", null, null))
        assertEquals(0, BookkeepingFileParser.parseType("支出", "10", null, null))
        assertEquals(1, BookkeepingFileParser.parseType("收入", "10", null, null))
        assertNotNull(BookkeepingFileParser.parseDateTime("2026年12月1日 09:08"))
        assertNotNull(BookkeepingFileParser.parseDateTime("2026-12-01", "09:08:07"))
    }
}
