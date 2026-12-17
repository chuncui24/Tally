package com.example.budgetapp.util.autotrack;

import java.util.List;
import java.util.Set;

/**
 * 「标签 → 值」配对提取器。
 *
 * <p>这是四个 APK 自动记账的共同核心机制：账单页上「收款方」「商户全称」「付款方式」
 * 等标签与对应的值通常位于相邻节点，按「命中标签行 → 取其后第一个非标签行」即可配对。</p>
 *
 * <p>标签词表来自 {@link ChannelRule#fieldLabels}，逐字取自附件4各 {@code action} 类的
 * 字段标签原串（详见 base4_report.md R2–R15）。</p>
 *
 * <p>支持三种排版：</p>
 * <ol>
 *   <li>标签与值分属两行（最常见）：{@code ["收款方", "益禾堂"]}</li>
 *   <li>同一行用冒号分隔：{@code ["收款方：益禾堂"]}</li>
 *   <li>同一行用空格分隔：{@code ["收款方 益禾堂"]}</li>
 * </ol>
 */
public final class LabelValueExtractor {

    /** 值的最长长度，超过视为误匹配（多为一大段说明文字）。 */
    private static final int MAX_VALUE_LEN = 40;

    /**
     * 商户类标签词（按优先级排列）。
     *
     * <p>逐字取自附件4 base4_report.md 各渠道的字段标签原串：
     * R2 支付宝「收款方」、R3 微信「付款商家」「商户简称」「商品名称」、
     * R5 京东「收款方」、R17 通用「交易对方」「merchant」「商家」「商户」等。</p>
     *
     * <p>注意：不能直接拿 {@link ChannelRule#fieldLabels} 全表做配对——
     * 那张表里混有渠道词（如「微信支付」「零钱」），它们不是「标签→值」结构，
     * 按阅读顺序取下一个节点会误把「支付成功」当成商户名。</p>
     */
    private static final String[] MERCHANT_LABELS = {
            "收款方", "收款方全称", "商户全称", "商户名称", "商户简称", "商户名",
            "付款商家", "商家", "交易对方", "对方账户", "收款商户",
            "商品名称", "商品说明", "商品"
    };

    private LabelValueExtractor() {
    }

    /**
     * 提取商户名：按 {@link #MERCHANT_LABELS} 的优先级逐个尝试「标签→值」配对。
     *
     * @return 命中的商户名，未命中返回空串
     */
    public static String extractMerchant(List<String> lines) {
        if (lines == null || lines.isEmpty()) return "";
        for (String label : MERCHANT_LABELS) {
            String v = extract(lines, java.util.Collections.singleton(label));
            if (!v.isEmpty()) return v;
        }
        return "";
    }

    /**
     * 在一组文本行中，按标签词表查找「标签 → 值」。
     *
     * @param lines  节点文本行（按阅读顺序）
     * @param labels 标签词表
     * @return 命中的值，未命中返回空串
     */
    public static String extract(List<String> lines, Set<String> labels) {
        if (lines == null || lines.isEmpty() || labels == null || labels.isEmpty()) return "";

        // 1. 标签与值分属两行（仅当该行是「纯标签」，不含同行值时才走这条）
        for (int i = 0; i < lines.size(); i++) {
            String line = normalize(lines.get(i));
            if (line.isEmpty()) continue;
            if (!isPureLabel(line, labels)) continue;

            // 取其后第一个非空、且本身不是标签的行
            for (int j = i + 1; j < lines.size() && j <= i + 3; j++) {
                String value = normalize(lines.get(j));
                if (value.isEmpty()) continue;
                if (isPureLabel(value, labels)) break; // 连续两个标签，说明该标签没有值
                if (value.length() > MAX_VALUE_LEN) break;
                return value;
            }
        }

        // 2. 同一行内「标签：值」或「标签 值」
        for (String raw : lines) {
            String line = normalize(raw);
            if (line.isEmpty()) continue;
            for (String label : labels) {
                if (label == null || label.isEmpty()) continue;
                // 只认「行首标签」，避免句中偶然包含（如「支付成功」里含「支付」）
                if (!line.startsWith(label)) continue;
                String rest = line.substring(label.length());
                if (rest.isEmpty()) continue; // 纯标签，交给分支 1
                char first = rest.charAt(0);
                if (first != '：' && first != ':' && first != ' ' && first != '\u3000' && first != '\t') {
                    continue; // 标签后没有分隔符（如「收款方备注」），不是「标签：值」形式
                }
                String value = stripLeadingSeparators(rest);
                if (!value.isEmpty() && value.length() <= MAX_VALUE_LEN) {
                    return value;
                }
            }
        }
        return "";
    }

    /**
     * 提取账户/付款方式。
     *
     * <p>优先用显式的账户类标签，其次用规则表里的账户词。</p>
     */
    public static String extractAccount(List<String> lines, ChannelRule rule) {
        if (rule == null) return "";
        // 账户类标签（取自各渠道 fieldLabels 中的账户相关项）
        String[] accountLabels = {
                "付款方式", "支付方式", "交易方式", "付款卡", "收款卡", "付款账户",
                "到账账户", "收款方式", "扣费方式", "提现到", "退款至", "转出至",
                "入账账户", "转入账户", "到账银行卡", "银行卡", "付款信息", "支付工具"
        };
        Set<String> labelSet = new java.util.LinkedHashSet<>();
        for (String s : accountLabels) labelSet.add(s);
        // 只用该渠道确实声明过的标签，避免跨渠道误取
        labelSet.retainAll(rule.fieldLabels);
        String fromLabel = extract(lines, labelSet);
        if (!fromLabel.isEmpty()) return fromLabel;

        // 兜底：在文本里找渠道账户词
        for (String word : rule.accountWords) {
            for (String line : lines) {
                if (line != null && line.contains(word)) return word;
            }
        }
        return "";
    }

    /** 是否命中标签词表（完全相等，或行内包含标签且后接分隔符）。 */
    private static boolean isLabel(String line, Set<String> labels) {
        for (String label : labels) {
            if (label == null || label.isEmpty()) continue;
            if (line.equals(label)) return true;
            if (line.startsWith(label + "：") || line.startsWith(label + ":")) return true;
        }
        return false;
    }

    /**
     * 是否为「纯标签」行：整行恰好等于某个标签词。
     *
     * <p>与 {@link #isLabel} 的区别：像「收款方：益禾堂」这种带值的行
     * 不是纯标签，不应进入「取下一行作为值」的分支，否则会把下一行的
     * 内容误当成该标签的值。</p>
     */
    private static boolean isPureLabel(String line, Set<String> labels) {
        for (String label : labels) {
            if (label != null && !label.isEmpty() && line.equals(label)) return true;
        }
        return false;
    }

    private static String stripLeadingSeparators(String s) {
        int i = 0;
        while (i < s.length()) {
            char c = s.charAt(i);
            if (c == '：' || c == ':' || c == ' ' || c == '\u3000' || c == '\t' || c == '-') {
                i++;
            } else {
                break;
            }
        }
        return s.substring(i).trim();
    }

    private static String normalize(String s) {
        if (s == null) return "";
        return s.replace("\uFEFF", "").trim();
    }
}