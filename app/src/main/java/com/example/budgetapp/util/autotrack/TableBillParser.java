package com.example.budgetapp.util.autotrack;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * 表格类账单（CSV / Excel / 表格截图 OCR）的列解析。
 *
 * <p>列头关键词逐字抄录自附件3 base3_report.md R8–R20（{@code Li82.r/u/A/B/z/D/E/v} 方法），
 * 匹配策略沿用报告标注的「精确 {@code equalsIgnoreCase} 优先，后模糊兜底」。</p>
 *
 * <p>适用场景：用户导入账单文件或截图为「表格形态」时，按表头定位金额/时间/分类等列。
 * 与既有逐页记账流程互不影响，由调用方自行决定何时使用。</p>
 */
public final class TableBillParser {

    // ==================== 列头关键词（逐字抄录） ====================

    /** 账户列。出处：附件3 R9。 */
    private static final String[] HEADER_ACCOUNT = {
            "wallet", "From account", "账户", "支付渠道", "收/付款方式", "资金账户名称",
            "帐户", "收支账户", "卡券", "支付方式", "使用账户", "使用帐户", "资金账户",
            "account", "Payment account"
    };

    /** 付款/流出列。出处：附件3 R10。 */
    private static final String[] HEADER_PAY_ACCOUNT = {
            "付款账户", "流出账户", "扣款账户", "转出账户", "付款", "流出", "扣款", "转出",
            "账户1", "transfer out", "roll out", "outflow"
    };

    /** 收款/流入列。出处：附件3 R11。 */
    private static final String[] HEADER_RECEIVE_ACCOUNT = {
            "收款账户", "流入账户", "转入账户", "收款", "流入", "转入", "账户2",
            "transfer in", "flow into", "Account receivable"
    };

    /** 大类列。出处：附件3 R12。 */
    private static final String[] HEADER_PARENT_CATEGORY = {
            "parent category", "top category", "大类", "大类别", "主类别", "主分类", "父分类",
            "父类", "父类别", "一级分类", "一级类别", "一级科目", "支出大类", "收入大类",
            "main category"
    };

    /** 分类列。出处：附件3 R13。 */
    private static final String[] HEADER_CATEGORY = {
            "分类", "category", "category name", "类别", "账目名称", "账目类别", "账目分类",
            "账单名称", "账单分类", "账单类别", "交易分类", "收入类别", "支出类别", "转账类别",
            "收入类型", "支出类型", "转账类型", "收入分类", "支出分类", "转账分类", "类型",
            "To category", "To account/To category"
    };

    /** 子分类列。出处：附件3 R14。 */
    private static final String[] HEADER_SUB_CATEGORY = {
            "Sub Category", "Category Children", "小类", "小类别", "子类", "子类别", "子分类",
            "二级分类", "二级类别", "二级科目", "支出小类", "收入小类", "child category"
    };

    /** 备注列。出处：附件3 R15。 */
    private static final String[] HEADER_NOTE = {
            "note", "notes", "商品", "商品名称", "商品说明", "备注", "消费心得", "账目备注",
            "description"
    };

    /** 项目列。出处：附件3 R16。 */
    private static final String[] HEADER_PROJECT = {"项目", "project"};

    /** 商户列。出处：附件3 R17。 */
    private static final String[] HEADER_MERCHANT = {"交易对方", "merchant", "商家", "商户"};

    /** 标签列。出处：附件3 R18。 */
    private static final String[] HEADER_TAG = {
            "Tag", "成员", "标签", "便签", "账目标签", "Labels", "Label", "Tags"
    };

    /** 类型列。出处：附件3 R19。 */
    private static final String[] HEADER_TYPE = {
            "type", "收/支", "收入/支出", "记账类型", "收支类型", "记账方式", "交易类型"
    };

    /** 币种列。出处：附件3 R20。 */
    private static final String[] HEADER_CURRENCY = {
            "Currency Code", "Cur", "货币", "币种", "货币类型", "货币代码", "货币符号",
            "交易币种", "Currency", "Ccy", "ISO Code", "Curr", "CurrencyCode"
    };

    /** 渠道列。出处：附件3 R8（表头含 支付宝 / 微信）。 */
    private static final String[] HEADER_CHANNEL = {"支付宝", "微信"};

    private TableBillParser() {
    }

    /**
     * 列索引表。key 为列语义，value 为该列在行中的下标，-1 表示未找到。
     */
    public static final class ColumnIndex {
        public int amount = -1;
        public int time = -1;
        public int account = -1;
        public int payAccount = -1;
        public int receiveAccount = -1;
        public int parentCategory = -1;
        public int category = -1;
        public int subCategory = -1;
        public int note = -1;
        public int project = -1;
        public int merchant = -1;
        public int tag = -1;
        public int type = -1;
        public int currency = -1;
        public int channel = -1;

        public boolean hasAmount() {
            return amount >= 0;
        }
    }

    /**
     * 由表头行定位各列下标。
     *
     * <p>匹配顺序（依据附件3 R9 标注）：先精确 {@code equalsIgnoreCase}，
     * 未命中再做「包含」模糊匹配。</p>
     *
     * <p><b>金额列与时间列</b>：附件3 R6/R7 标注为「结构定位，无表头关键词」，
     * 报告中未给出关键词，因此本实现不猜测关键词，只按调用方显式指定的下标填充
     * （见 {@link #parse(List, ColumnIndex)} 的说明）。</p>
     */
    public static ColumnIndex detectColumns(List<String> headerRow) {
        ColumnIndex idx = new ColumnIndex();
        if (headerRow == null || headerRow.isEmpty()) return idx;

        idx.account = findColumn(headerRow, HEADER_ACCOUNT);
        idx.payAccount = findColumn(headerRow, HEADER_PAY_ACCOUNT);
        idx.receiveAccount = findColumn(headerRow, HEADER_RECEIVE_ACCOUNT);
        idx.parentCategory = findColumn(headerRow, HEADER_PARENT_CATEGORY);
        idx.category = findColumn(headerRow, HEADER_CATEGORY);
        idx.subCategory = findColumn(headerRow, HEADER_SUB_CATEGORY);
        idx.note = findColumn(headerRow, HEADER_NOTE);
        idx.project = findColumn(headerRow, HEADER_PROJECT);
        idx.merchant = findColumn(headerRow, HEADER_MERCHANT);
        idx.tag = findColumn(headerRow, HEADER_TAG);
        idx.type = findColumn(headerRow, HEADER_TYPE);
        idx.currency = findColumn(headerRow, HEADER_CURRENCY);
        idx.channel = findColumn(headerRow, HEADER_CHANNEL);
        return idx;
    }

    /**
     * 在表头行中查找目标列。
     *
     * <p>先精确匹配（忽略大小写与首尾空白），再退化为包含匹配。</p>
     */
    private static int findColumn(List<String> headerRow, String[] keywords) {
        // 1. 精确匹配优先（附件3 R9：精确 equalsIgnoreCase 优先）
        for (int i = 0; i < headerRow.size(); i++) {
            String cell = normalize(headerRow.get(i));
            if (cell.isEmpty()) continue;
            for (String kw : keywords) {
                if (cell.equalsIgnoreCase(kw.trim())) return i;
            }
        }
        // 2. 模糊包含兜底（附件3 R9：后 fn1.e 模糊）
        for (int i = 0; i < headerRow.size(); i++) {
            String cell = normalize(headerRow.get(i));
            if (cell.isEmpty()) continue;
            String lower = cell.toLowerCase(Locale.ROOT);
            for (String kw : keywords) {
                String k = kw.trim().toLowerCase(Locale.ROOT);
                if (!k.isEmpty() && lower.contains(k)) return i;
            }
        }
        return -1;
    }

    private static String normalize(String s) {
        if (s == null) return "";
        return s.replace("\uFEFF", "").trim();
    }

    /**
     * 解析表格数据行。
     *
     * <p>只做「按已定位的列取值」这件事，不做金额/时间解析的二次加工：
     * 取出的字符串交给 {@link AmountRules} 与 {@link TimeRules} 处理，
     * 与逐页记账共用同一套解析器，避免两套规则漂移。</p>
     *
     * <p><b>金额列与时间列需由调用方提供下标</b>：附件3 R6/R7 明确标注这两列是
     * 「结构定位，无表头关键词」（日志 {@code Amount column is null:} 后中止），
     * 报告未给出可抄录的关键词，故此处不编造。</p>
     *
     * @param rows  表格数据行（不含表头）
     * @param idx   列索引
     * @return 解析出的账单列表，跳过无法解析的行
     */
    public static List<ParsedBill> parse(List<List<String>> rows, ColumnIndex idx) {
        List<ParsedBill> out = new ArrayList<>();
        if (rows == null || idx == null) return out;
        // 附件3 R6：金额列缺失则中止整轮扫描
        if (!idx.hasAmount()) return out;

        for (List<String> row : rows) {
            if (row == null || row.isEmpty()) continue;
            ParsedBill bill = new ParsedBill();
            bill.rawText = joinRow(row);

            // 金额（附件3 R6：金额列为结构定位，由调用方指定）
            String amountCell = cell(row, idx.amount);
            bill.amount = AmountRules.parseAmount(amountCell);
            if (bill.amount <= 0) continue;

            // 时间（附件3 R7：时间列为结构定位）
            String timeCell = cell(row, idx.time);
            bill.time = TimeRules.parseTime(timeCell);

            // 商户（附件3 R17）
            String merchant = cell(row, idx.merchant);
            bill.merchant = merchant.isEmpty() ? "" : merchant;

            // 收支方向（附件3 R21 行分类关键词 + R22 金额符号兜底）
            bill.type = resolveType(row, idx, amountCell);

            out.add(bill);
        }
        return out;
    }

    /**
     * 行类型判定。
     *
     * <p>依据附件3 R21：{@code 支出}/{@code 支出退款}/{@code expense} → 支出；
     * {@code 收入}/{@code 收入退款}/{@code income} → 收入；
     * {@code 转账}/{@code 余额变更}/{@code 余额调整}/{@code 转入}/{@code transfer in}/
     * {@code 转出}/{@code transfer out} → 转账（本项目 Transaction 中转账为 type=2）。</p>
     *
     * <p>依据附件3 R22：关键词未命中时用金额符号兜底（{@code <0} 收入、{@code >0} 支出）。</p>
     */
    private static int resolveType(List<String> row, ColumnIndex idx, String amountCell) {
        String typeCell = cell(row, idx.type);
        if (!typeCell.isEmpty()) {
            String t = typeCell.trim();
            if (equalsAnyIgnoreCase(t, "支出", "支出退款", "expense")) return 0;
            if (equalsAnyIgnoreCase(t, "收入", "收入退款", "income")) return 1;
            if (equalsAnyIgnoreCase(t, "转账", "余额变更", "余额调整", "转入",
                    "transfer in", "转出", "transfer out")) return 2;
        }
        // 金额符号兜底
        String raw = amountCell == null ? "" : amountCell.trim();
        if (raw.startsWith("-")) return 1;
        if (raw.startsWith("+")) return 0;
        return 0;
    }

    private static boolean equalsAnyIgnoreCase(String value, String... candidates) {
        for (String c : candidates) {
            if (value.equalsIgnoreCase(c)) return true;
        }
        return false;
    }

    private static String cell(List<String> row, int index) {
        if (index < 0 || index >= row.size()) return "";
        String v = row.get(index);
        return v == null ? "" : v.trim();
    }

    private static String joinRow(List<String> row) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < row.size(); i++) {
            if (i > 0) sb.append(' ');
            String v = row.get(i);
            if (v != null) sb.append(v);
        }
        return sb.toString();
    }

    /**
     * 把 CSV 文本切成二维表（简单实现：逗号分隔、支持双引号包裹、跳过空行）。
     *
     * <p>仅供表格账单导入使用；复杂 CSV 建议先用项目既有的导入流程解析。</p>
     */
    public static List<List<String>> parseCsv(String csv) {
        List<List<String>> table = new ArrayList<>();
        if (csv == null || csv.isEmpty()) return table;
        String[] lines = csv.split("\\r?\\n");
        for (String line : lines) {
            if (line == null || line.trim().isEmpty()) continue;
            table.add(splitCsvLine(line));
        }
        return table;
    }

    private static List<String> splitCsvLine(String line) {
        List<String> cells = new ArrayList<>();
        StringBuilder cur = new StringBuilder();
        boolean inQuote = false;
        for (int i = 0; i < line.length(); i++) {
            char c = line.charAt(i);
            if (c == '"') {
                if (inQuote && i + 1 < line.length() && line.charAt(i + 1) == '"') {
                    cur.append('"');
                    i++;
                } else {
                    inQuote = !inQuote;
                }
            } else if (c == ',' && !inQuote) {
                cells.add(cur.toString());
                cur.setLength(0);
            } else {
                cur.append(c);
            }
        }
        cells.add(cur.toString());
        return cells;
    }

    /**
     * 便捷入口：从 CSV 文本解析账单。
     *
     * @param csv           CSV 全文（第一行视为表头）
     * @param amountColumn  金额列下标（附件3 R6：结构定位，需调用方指定）
     * @param timeColumn    时间列下标（附件3 R7：结构定位，需调用方指定）
     */
    public static List<ParsedBill> parseCsv(String csv, int amountColumn, int timeColumn) {
        List<List<String>> table = parseCsv(csv);
        if (table.size() < 2) return new ArrayList<>();
        List<String> header = table.get(0);
        ColumnIndex idx = detectColumns(header);
        idx.amount = amountColumn;
        idx.time = timeColumn;
        return parse(table.subList(1, table.size()), idx);
    }

    /** 调试用：返回各列语义到关键词的映射，便于日志排查。 */
    static Map<String, String[]> keywordMap() {
        Map<String, String[]> m = new LinkedHashMap<>();
        m.put("account", HEADER_ACCOUNT);
        m.put("payAccount", HEADER_PAY_ACCOUNT);
        m.put("receiveAccount", HEADER_RECEIVE_ACCOUNT);
        m.put("parentCategory", HEADER_PARENT_CATEGORY);
        m.put("category", HEADER_CATEGORY);
        m.put("subCategory", HEADER_SUB_CATEGORY);
        m.put("note", HEADER_NOTE);
        m.put("project", HEADER_PROJECT);
        m.put("merchant", HEADER_MERCHANT);
        m.put("tag", HEADER_TAG);
        m.put("type", HEADER_TYPE);
        m.put("currency", HEADER_CURRENCY);
        m.put("channel", HEADER_CHANNEL);
        return m;
    }
}
