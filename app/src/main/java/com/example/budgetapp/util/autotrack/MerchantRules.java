package com.example.budgetapp.util.autotrack;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 商户名提取规则。
 *
 * <p>正则逐字抄录自附件1 base1_report.md R3/R4/R5，出处见各常量注释。</p>
 */
public final class MerchantRules {

    /**
     * 商户名：中文开头、后接中文/字母/数字/连字符/括号/间隔号，直到遇到正负号或货币符号。
     * 出处：附件1 R4，{@code Lyh/c.c(Ljava/lang/String;)Ljava/lang/String;}。
     */
    public static final Pattern MERCHANT =
            Pattern.compile("([\\u4e00-\\u9fa5][\\u4e00-\\u9fa5a-zA-Z0-9\\-()（）·]+)\\s*[\\-+一¥￥]");

    /**
     * 银行渠道名。
     * 出处：附件1 R3，{@code Lyh/c.d(Ljava/lang/String;)Ljava/lang/String;}。
     */
    public static final Pattern BANK_CARD =
            Pattern.compile("((?:招商|工商|建设|农业|中国|交通|邮储|民生|中信|光大|浦发|兴业|平安|广发|华夏)银行[^\\s,，]*卡)");

    /**
     * 转账收款对象。
     * 出处：附件1 R5，{@code Lyh/c.e(Ljava/lang/String;)Ljava/lang/String;}。
     */
    public static final Pattern TRANSFER_TO = Pattern.compile("转给\\s*(.+)");

    /**
     * 卡号 / 尾号（账户识别辅助）。
     * 出处：附件1 R21，{@code zh/n} 与 {@code zh/d} {@code <clinit>}。
     */
    public static final Pattern CARD_NO = Pattern.compile("卡号[:：]?([\\d*]{4,})");
    public static final Pattern CARD_TAIL = Pattern.compile("尾号\\s*(\\d{4,19})");

    /** 商户名最大长度，避免把整段文本当商户名。 */
    private static final int MAX_MERCHANT_LEN = 40;

    private MerchantRules() {
    }

    /**
     * 从文本中提取商户名。依次尝试：银行名 → 转给对象 → 通用商户正则。
     *
     * @return 商户名，未识别返回空串
     */
    public static String extract(String text) {
        if (text == null || text.isEmpty()) return "";

        Matcher m = BANK_CARD.matcher(text);
        if (m.find()) {
            String v = m.group(1).trim();
            if (!v.isEmpty()) return v;
        }

        m = TRANSFER_TO.matcher(text);
        if (m.find()) {
            String v = m.group(1).trim();
            // 只取第一行，避免吞掉后续文本
            int nl = v.indexOf('\n');
            if (nl > 0) v = v.substring(0, nl).trim();
            if (!v.isEmpty() && v.length() <= MAX_MERCHANT_LEN) return v;
        }

        m = MERCHANT.matcher(text);
        if (m.find()) {
            String v = m.group(1).trim();
            if (!v.isEmpty() && v.length() <= MAX_MERCHANT_LEN) return v;
        }
        return "";
    }

    /**
     * 提取卡号尾号，用于账户匹配。未识别返回空串。
     */
    public static String extractCardTail(String text) {
        if (text == null || text.isEmpty()) return "";
        Matcher m = CARD_TAIL.matcher(text);
        if (m.find()) return m.group(1);
        m = CARD_NO.matcher(text);
        if (m.find()) return m.group(1);
        return "";
    }
}
