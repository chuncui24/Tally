package com.example.budgetapp.util.autotrack;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 金额识别规则。
 *
 * <p>所有正则均逐字抄录自反编译报告中标「已确认」的原文，不改写。出处见各常量的注释。</p>
 *
 * <p>金额字符串统一经 {@link #clean(String)} 清洗，对应附件4
 * {@code com.wangc.bill.auto.action.c.a(Ljava/lang/String;)Ljava/lang/String;} 的链式 replace
 * （字节码已核对：依次剥离 ￥、¥、半角逗号、全角逗号、元）。</p>
 */
public final class AmountRules {

    // ==================== 金额正则（原文抄录） ====================

    /**
     * 带正负号/货币符号的金额。
     * 出处：附件1 base1_report.md R1，classes3.dex {@code Lyh/c} {@code <clinit>}。
     */
    public static final Pattern SYMBOL_AMOUNT =
            Pattern.compile("(?<!\\d)[\\-+一长¥￥$][\\s长¥￥$]*(\\d{1,7}(?:[,]\\d{3})*(?:\\.\\d{1,2})?)");

    /**
     * 「数字+元」形式。
     * 出处：附件1 R1，{@code Lyh/c} {@code <clinit>}。
     */
    public static final Pattern YUAN_AMOUNT =
            Pattern.compile("(\\d{1,7}(?:[,]\\d{3})*(?:\\.\\d{1,2})?)\\s*元");

    /**
     * 仅货币符号前缀的金额（{@code Lyh/c.A}）。
     * 出处：附件1 R1，{@code Lyh/c.A(Ljava/lang/String;)Ljava/lang/String;}。
     */
    public static final Pattern CURRENCY_AMOUNT =
            Pattern.compile("(?<!\\d)[¥￥$]\\s*(\\d{1,7}(?:[,]\\d{3})*(?:\\.\\d{1,2})?)");

    /**
     * 标签级金额：标签词后 0-12 个字符内出现数字。
     * 出处：附件1 R14，{@code AutoBookkeepingAccessibilityService.y4(Ljava/lang/String;)Z}。
     */
    public static final Pattern LABEL_AMOUNT =
            Pattern.compile("(?:实付款|实际支付|合计|总计|应付|实付|付款金额|支付金额|消费金额|订单金额|金额)[^\\n]{0,12}\\d{1,7}(?:[,，]\\d{3})*(?:\\.\\d{1,2})?");

    /**
     * 行级金额：整行只有正负号+金额（可带货币符号与「元」）。
     * 出处：附件1 R14，{@code AutoBookkeepingAccessibilityService.y4}。
     */
    public static final Pattern LINE_AMOUNT =
            Pattern.compile("(?m)^\\s*[-−+]\\s*(?:[¥￥]\\s*)?\\d{1,7}(?:[,，]\\d{3})*(?:\\.\\d{1,2})?\\s*(?:元)?\\s*$");

    /**
     * 带正负号与可选货币符号与「元」的宽松金额。
     * 出处：附件1 R11，{@code vh/n} {@code <clinit>}。
     */
    public static final Pattern LOOSE_AMOUNT =
            Pattern.compile("[+＋\\-－−]?\\s*[¥￥]?\\s*(\\d{1,7}(?:,\\d{3})*(?:\\.\\d{1,2})?)\\s*(?:元)?");

    /**
     * 中文数字金额（含 元/块/圆/￥/¥、角/毛、分、万/千）。
     * 出处：附件4 base4_report.md B4-0e，{@code com.wangc.bill.recognize.a} {@code <clinit>}。
     */
    public static final Pattern CN_AMOUNT_WITH_UNIT = Pattern.compile(
            "(?<![.。0-9])([0-9零一二两三四五六七八九十百千万壹贰叁肆伍陆柒捌玖拾佰仟]+)[元块圆￥¥]"
                    + "(([0-9零一二两三四五六七八九十百千万壹贰叁肆伍陆柒捌玖拾佰仟]+)[角毛])?"
                    + "(([0-9零一二两三四五六七八九十百千万壹贰叁肆伍陆柒捌玖拾佰仟]+)分(?!钟))?");

    /**
     * 中文点号金额（如「三点五元」）。
     * 出处：附件4 B4-0e，{@code recognize/a}。
     */
    public static final Pattern CN_AMOUNT_DOT = Pattern.compile(
            "(?<![.。0-9])([0-9零一二两三四五六七八九十百千万壹贰叁肆伍陆柒捌玖拾佰仟]+)点"
                    + "([0-9零一二三四五六七八九壹贰叁肆伍陆柒捌玖]+)(万|千(?![克米瓦卡]))?[元块圆￥¥]");

    /** 出处：附件4 B4-0e，{@code recognize/a}。 */
    public static final Pattern DIGIT_DOT_AMOUNT =
            Pattern.compile("([0-9]+)[点.。]([0-9]+)(万|千(?![克米瓦卡]))?[元块圆￥¥]");

    /** 千分位金额。出处：附件4 B4-0e，{@code recognize/a}。 */
    public static final Pattern THOUSANDS_AMOUNT =
            Pattern.compile("[￥¥$]?([0-9]{1,3}(?:,[0-9]{3})+(?:[.。][0-9]+)?)[元块圆]?(?![0-9])");

    /** 纯数字金额。出处：附件1 R6，{@code Lyh/c.h}。 */
    public static final Pattern PLAIN_NUMBER = Pattern.compile("(\\d{1,7}(?:\\.\\d{1,2})?)");

    /** 数字前置于「元」。出处：附件1 R6，{@code Lyh/c.h}。 */
    public static final Pattern NUMBER_BEFORE_YUAN = Pattern.compile("(\\d{1,7}(?:\\.\\d{1,2})?)(?=元)");

    /** 整行纯金额。出处：附件1 R6，{@code Lyh/c.h}。 */
    public static final Pattern WHOLE_LINE_AMOUNT =
            Pattern.compile("^(\\d{1,7}(?:[,]\\d{3})*(?:\\.\\d{1,2})?)$");

    // ==================== 收支方向关键词（原文抄录） ====================

    /** 支出方向词。出处：附件1 R13 {@code zh/n}、R14 {@code vh/q}。 */
    public static final Pattern EXPENSE_WORD =
            Pattern.compile("(?:支出|收入)[¥￥]?(\\d+(?:\\.\\d{1,2})?)元");

    /** 收入/支出前缀 + 金额。出处：附件1 R14，{@code vh/q} {@code <clinit>}。 */
    public static final Pattern DIRECTION_AMOUNT =
            Pattern.compile("(?:收入|支出)\\s*[¥￥]?\\s*\\d{1,7}(?:,\\d{3})*(?:\\.\\d{1,2})?");

    /** 行首正号（收入）。出处：附件1 R15，{@code rh/c0}、{@code vh/b} {@code <clinit>}。 */
    public static final Pattern LINE_PLUS = Pattern.compile("(^|\\n)\\s*[+＋]\\s*[¥￥]?\\s*\\d");

    /** 行首负号（支出）。出处：附件1 R15，{@code rh/c0}、{@code vh/b} {@code <clinit>}。 */
    public static final Pattern LINE_MINUS = Pattern.compile("(^|\\n)\\s*[-－−]\\s*[¥￥]?\\s*\\d");

    // ==================== 金额清洗 ====================

    private static final String[] STRIP_TOKENS = {"￥", "¥", ",", "，", "元"};

    private AmountRules() {
    }

    /**
     * 金额字符串清洗。
     *
     * <p>出处：附件4 base4_report.md B4-0a，{@code com.wangc.bill.auto.action.c.a(String)}，
     * 字节码确认为链式 {@code String.replace}，依次以空串替换 ￥、¥、,、、元。</p>
     */
    public static String clean(String raw) {
        if (raw == null) return "";
        String s = raw;
        for (String token : STRIP_TOKENS) {
            s = s.replace(token, "");
        }
        return s.trim();
    }

    /**
     * 清洗并解析为 double，失败返回 -1。
     *
     * <p>清洗后再去掉千分位空格与正负号以外的非数字字符，兼容「1,234.50」与「¥1234」。</p>
     */
    public static double parseAmount(String raw) {
        String s = clean(raw);
        if (s.isEmpty()) return -1d;
        // 去掉除数字、小数点、负号外的所有字符
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if ((c >= '0' && c <= '9') || c == '.' || c == '-') sb.append(c);
        }
        String num = sb.toString();
        if (num.isEmpty() || "-".equals(num) || ".".equals(num)) return -1d;
        try {
            return Double.parseDouble(num);
        } catch (NumberFormatException e) {
            return -1d;
        }
    }

    /**
     * 从一段文本中提取所有候选金额（按出现顺序）。
     *
     * <p>依次尝试：符号金额 → 数字+元 → 货币符号金额 → 宽松金额 → 纯数字。
     * 命中即返回该模式的全部匹配，避免不同模式重复叠加。</p>
     */
    public static List<Double> extractAmounts(String text) {
        List<Double> out = new ArrayList<>();
        if (text == null || text.isEmpty()) return out;

        List<Double> hit = collect(text, SYMBOL_AMOUNT, 1);
        if (hit.isEmpty()) hit = collect(text, YUAN_AMOUNT, 1);
        if (hit.isEmpty()) hit = collect(text, CURRENCY_AMOUNT, 1);
        if (hit.isEmpty()) hit = collect(text, LOOSE_AMOUNT, 1);
        if (hit.isEmpty()) hit = collect(text, PLAIN_NUMBER, 1);
        out.addAll(hit);
        return out;
    }

    private static List<Double> collect(String text, Pattern p, int group) {
        List<Double> out = new ArrayList<>();
        Matcher m = p.matcher(text);
        while (m.find()) {
            String g = m.group(group);
            double v = parseAmount(g);
            if (v >= 0) out.add(v);
        }
        return out;
    }

    /**
     * 从文本中提取首个有效金额，失败返回 -1。
     */
    public static double firstAmount(String text) {
        List<Double> list = extractAmounts(text);
        return list.isEmpty() ? -1d : list.get(0);
    }

    /**
     * 判断文本是否为支出（依据行首负号或「支出」前缀）。
     * 出处：附件1 R14/R15。
     */
    public static boolean looksExpense(String text) {
        if (text == null) return false;
        return LINE_MINUS.matcher(text).find()
                || text.contains("支出")
                || text.contains("-￥")
                || text.contains("-¥");
    }

    /**
     * 判断文本是否为收入（依据行首正号或「收入」前缀）。
     * 出处：附件1 R14/R15。
     */
    public static boolean looksIncome(String text) {
        if (text == null) return false;
        return LINE_PLUS.matcher(text).find()
                || text.contains("收入")
                || text.contains("+￥")
                || text.contains("+¥");
    }
}
