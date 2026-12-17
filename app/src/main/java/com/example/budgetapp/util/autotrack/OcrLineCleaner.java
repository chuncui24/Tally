package com.example.budgetapp.util.autotrack;

import java.util.regex.Pattern;

/**
 * OCR 文本行清洗。
 *
 * <p>正则与形近字表逐字抄录自附件4 base4_report.md R3.1，
 * 出处：{@code com.wangc.bill.auto.ocr.l} 静态初始化 {@code <clinit>()V}。</p>
 */
public final class OcrLineCleaner {

    /** 行首噪声。出处：附件4 R3.1。 */
    private static final Pattern LEADING_NOISE =
            Pattern.compile("^[\\s|｜丨·•<＜>＞《》〈〉‹›「」【】]+");

    /** 行尾噪声。出处：附件4 R3.1。 */
    private static final Pattern TRAILING_NOISE =
            Pattern.compile("[\\s|｜丨·•>＞》〉›」】]+$");

    /** 中文旁逗号归一。出处：附件4 R3.1。 */
    private static final Pattern CJK_COMMA =
            Pattern.compile("(?<=[\\u4e00-\\u9fa5]),|,(?=[\\u4e00-\\u9fa5])");

    /** 数字间冒号归一。出处：附件4 R3.1。 */
    private static final Pattern DIGIT_COLON = Pattern.compile("(?<=\\d)[：:](?=\\d)");

    /** 数字间句点归一。出处：附件4 R3.1。 */
    private static final Pattern DIGIT_DOT = Pattern.compile("(?<=\\d)[．。](?=\\d)");

    /** OCR 误识别的 ¥：单独成行。出处：附件4 R3.1。 */
    private static final Pattern YEN_ALONE = Pattern.compile("^[Y羊半丫*＊]$");

    /** OCR 误识别的 ¥：位于数字前。出处：附件4 R3.1。 */
    private static final Pattern YEN_BEFORE_NUM = Pattern.compile("^[Y羊半丫*＊](?=\\s*-?\\d)");

    /** 纯金额行。出处：附件4 R3.1。 */
    private static final Pattern PURE_AMOUNT_LINE =
            Pattern.compile("^(\\d{1,3}(,\\d{3})+|\\d+)\\.\\d{2}$");

    /**
     * 形近字纠错对。出处：附件4 R3.1 原串
     * 「已己 已巳 己巳 零季 额颜 情信 账帐 付什 支文 式武 密蜜 码玛 余佘 详洋 状壮 款欵 钱饯 功切 收牧 转砖 单甲」，
     * 报告中说明替换为空格。此处按对拆开，逐对把后者替换为空格（保留前者）。
     */
    private static final String CONFUSABLE_PAIRS =
            "已己 已巳 己巳 零季 额颜 情信 账帐 付什 支文 式武 密蜜 码玛 余佘 详洋 状壮 款欵 钱饯 功切 收牧 转砖 单甲";

    private OcrLineCleaner() {
    }

    /**
     * 清洗单行 OCR 文本。
     *
     * <p>处理顺序：行首噪声 → 行尾噪声 → 中文旁逗号 → 数字间冒号 → 数字间句点
     * → ¥ 形近字纠错 → 形近字对纠错 → 首尾空白。</p>
     */
    public static String cleanLine(String line) {
        if (line == null || line.isEmpty()) return "";
        String s = line;
        s = LEADING_NOISE.matcher(s).replaceAll("");
        s = TRAILING_NOISE.matcher(s).replaceAll("");
        s = CJK_COMMA.matcher(s).replaceAll(",");
        s = DIGIT_COLON.matcher(s).replaceAll(":");
        s = DIGIT_DOT.matcher(s).replaceAll(".");
        s = YEN_ALONE.matcher(s).replaceAll("¥");
        s = YEN_BEFORE_NUM.matcher(s).replaceAll("¥");
        s = fixConfusable(s);
        return s.trim();
    }

    /**
     * 形近字纠错：把每对中的第二个字替换为空格。
     *
     * <p>说明：报告只给出形近字对与「替换为空格」的结论，未给出逐对方向；
     * 这里按「保留第一个、剔除第二个」实现，属可调整策略，见 TODO。</p>
     */
    private static String fixConfusable(String s) {
        String out = s;
        String[] pairs = CONFUSABLE_PAIRS.split(" ");
        for (String pair : pairs) {
            if (pair.length() < 2) continue;
            // TODO(待验证)：形近字对的替换方向需按真实 OCR 样本校准，
            // 报告出处见 base4_report.md R3.1，验证办法：用真实微信账单截图跑 OCR 对比。
            char wrong = pair.charAt(1);
            out = out.replace(String.valueOf(wrong), " ");
        }
        return out;
    }

    /**
     * 判断一行是否「纯金额行」，用于按行定位主金额。
     * 出处：附件4 R3.1。
     */
    public static boolean isPureAmountLine(String line) {
        return line != null && PURE_AMOUNT_LINE.matcher(line.trim()).matches();
    }

    /**
     * 批量清洗文本行。
     */
    public static String[] cleanLines(String[] lines) {
        if (lines == null) return new String[0];
        String[] out = new String[lines.length];
        for (int i = 0; i < lines.length; i++) {
            out[i] = cleanLine(lines[i]);
        }
        return out;
    }
}
