package com.example.budgetapp.util.autotrack;

import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

/**
 * 决策层与表格解析单元测试（不依赖 Android Context 的部分）。
 *
 * <p>规则出处：附件2 B2-13（重复账单）、附件3 R6–R22（表格列）。</p>
 */
public class DecisionAndTableTest {

    // ==================== 重复账单判定（附件2 B2-13） ====================

    @Test
    public void duplicate_sameAmountWithinOneMinute() {
        // 出处：附件2 B2-13「金额相同 + 时间相近（1 分钟以内）」
        long t = 1_700_000_000_000L;
        assertTrue(DecisionEngine.isDuplicate(28.50, t, 28.50, t + 30_000));
        assertTrue(DecisionEngine.isDuplicate(28.50, t, 28.50, t + 60_000));
    }

    @Test
    public void duplicate_differentAmountNotDuplicate() {
        long t = 1_700_000_000_000L;
        assertFalse(DecisionEngine.isDuplicate(28.50, t, 28.51, t + 1_000));
    }

    @Test
    public void duplicate_beyondOneMinuteNotDuplicate() {
        long t = 1_700_000_000_000L;
        assertFalse(DecisionEngine.isDuplicate(28.50, t, 28.50, t + 61_000));
    }

    @Test
    public void duplicate_invalidInputsNotDuplicate() {
        assertFalse(DecisionEngine.isDuplicate(0, 0, 0, 0));
        assertFalse(DecisionEngine.isDuplicate(-1, 1_000, -1, 1_000));
    }

    @Test
    public void duplicateWindowIsOneMinute() {
        assertEquals(60_000L, DecisionEngine.DUPLICATE_WINDOW_MS);
    }

    // ==================== 表格列定位（附件3 R8–R20） ====================

    @Test
    public void table_detectColumnsChineseHeaders() {
        // 表头关键词出处：附件3 R9/R12/R13/R14/R15/R17/R19/R20
        List<String> header = Arrays.asList(
                "日期", "收支类型", "金额", "类别", "二级分类", "账户", "备注", "商户", "币种");
        TableBillParser.ColumnIndex idx = TableBillParser.detectColumns(header);
        assertEquals("收支类型列", 1, idx.type);
        assertEquals("类别列", 3, idx.category);
        assertEquals("二级分类列", 4, idx.subCategory);
        assertEquals("账户列", 5, idx.account);
        assertEquals("备注列", 6, idx.note);
        assertEquals("商户列", 7, idx.merchant);
        assertEquals("币种列", 8, idx.currency);
    }

    @Test
    public void table_detectColumnsEnglishHeaders() {
        // 英文表头，出处：附件3 R9/R12/R13/R14/R20
        List<String> header = Arrays.asList(
                "Date", "type", "amount", "category", "Sub Category", "account",
                "note", "merchant", "Currency Code");
        TableBillParser.ColumnIndex idx = TableBillParser.detectColumns(header);
        assertEquals(1, idx.type);
        assertEquals(3, idx.category);
        assertEquals(4, idx.subCategory);
        assertEquals(5, idx.account);
        assertEquals(6, idx.note);
        assertEquals(7, idx.merchant);
        assertEquals(8, idx.currency);
    }

    @Test
    public void table_exactMatchTakesPriorityOverContains() {
        // 附件3 R9：精确 equalsIgnoreCase 优先于模糊包含
        List<String> header = Arrays.asList("账户名称", "账户");
        TableBillParser.ColumnIndex idx = TableBillParser.detectColumns(header);
        assertEquals("应命中精确的「账户」列", 1, idx.account);
    }

    @Test
    public void table_parseRowsWithGivenAmountAndTimeColumns() {
        // 金额/时间列为结构定位（附件3 R6/R7），由调用方指定下标
        List<String> header = Arrays.asList("日期", "收支类型", "金额", "类别", "商户");
        TableBillParser.ColumnIndex idx = TableBillParser.detectColumns(header);
        idx.amount = 2;
        idx.time = 0;

        List<List<String>> rows = new ArrayList<>();
        rows.add(Arrays.asList("2024-12-08 21:04:33", "支出", "28.50", "餐饮", "益禾堂"));
        rows.add(Arrays.asList("2024-12-09 10:00:00", "收入", "100.00", "工资", "公司"));

        List<ParsedBill> bills = TableBillParser.parse(rows, idx);
        assertEquals(2, bills.size());
        assertEquals(28.50d, bills.get(0).amount, 0.001d);
        assertEquals("支出", 0, bills.get(0).type);
        assertEquals("益禾堂", bills.get(0).merchant);
        assertTrue(bills.get(0).time > 0);

        assertEquals(100.00d, bills.get(1).amount, 0.001d);
        assertEquals("收入", 1, bills.get(1).type);
    }

    @Test
    public void table_abortsWhenAmountColumnMissing() {
        // 附件3 R6：金额列缺失则中止整轮扫描
        TableBillParser.ColumnIndex idx = new TableBillParser.ColumnIndex();
        idx.time = 0;
        List<List<String>> rows = new ArrayList<>();
        rows.add(Arrays.asList("2024-12-08", "支出", "28.50"));
        assertTrue(TableBillParser.parse(rows, idx).isEmpty());
    }

    @Test
    public void table_csvParsing() {
        String csv = "日期,收支类型,金额,类别,商户\n"
                + "2024-12-08 21:04:33,支出,28.50,餐饮,益禾堂\n"
                + "2024-12-09 10:00:00,收入,100.00,工资,公司\n";
        List<ParsedBill> bills = TableBillParser.parseCsv(csv, 2, 0);
        assertEquals(2, bills.size());
        assertEquals(28.50d, bills.get(0).amount, 0.001d);
        assertEquals(1, bills.get(1).type);
    }

    @Test
    public void table_csvWithQuotedComma() {
        String csv = "日期,金额,商户\n2024-12-08,\"1,234.00\",\"益禾堂, 旗舰店\"\n";
        List<ParsedBill> bills = TableBillParser.parseCsv(csv, 1, 0);
        assertEquals(1, bills.size());
        assertEquals(1234.00d, bills.get(0).amount, 0.001d);
    }

    @Test
    public void table_rowTypeKeywordMatching() {
        // 附件3 R21：支出/收入/转账关键词
        List<String> header = Arrays.asList("日期", "收支类型", "金额");
        TableBillParser.ColumnIndex idx = TableBillParser.detectColumns(header);
        idx.amount = 2;
        idx.time = 0;
        List<List<String>> rows = new ArrayList<>();
        rows.add(Arrays.asList("2024-12-08", "expense", "10.00"));
        rows.add(Arrays.asList("2024-12-08", "income", "20.00"));
        rows.add(Arrays.asList("2024-12-08", "transfer out", "30.00"));
        List<ParsedBill> bills = TableBillParser.parse(rows, idx);
        assertEquals(3, bills.size());
        assertEquals(0, bills.get(0).type);
        assertEquals(1, bills.get(1).type);
        assertEquals("转账应为 type=2", 2, bills.get(2).type);
    }
}
