package com.example.budgetapp.util.autotrack;

import java.util.ArrayList;
import java.util.List;

/**
 * 单条账单的解析结果。
 */
public final class ParsedBill {

    /** 金额，未识别为 -1。 */
    public double amount = -1d;
    /** 收支方向：0 支出，1 收入，-1 未判定。 */
    public int type = -1;
    /** 商户名。 */
    public String merchant = "";
    /** 时间戳（毫秒），未识别为 -1。 */
    public long time = -1L;
    /** 命中的渠道规则，可为 null。 */
    public ChannelRule channel;
    /** 命中的状态词。 */
    public String matchedState = "";
    /** 命中的字段标签。 */
    public String matchedLabel = "";
    /** 账户/付款方式（标签配对或渠道账户词），未识别为空串。 */
    public String account = "";
    /** 原始文本，便于排查。 */
    public String rawText = "";
    /** 是否被判定为重复账单。 */
    public boolean duplicate = false;
    /** TimeExp 全量正则命中的时间片段（固定格式正则失败时的兜底结果），未命中为空串。 */
    public String timeExpHit = "";

    /** 解析是否有效（金额与方向均识别成功）。 */
    public boolean isValid() {
        return amount > 0 && type >= 0;
    }

    @Override
    public String toString() {
        return "ParsedBill{amount=" + amount
                + ", type=" + type
                + ", merchant='" + merchant + '\''
                + ", time=" + time
                + ", channel=" + (channel != null ? channel.id : "null")
                + ", state='" + matchedState + '\''
                + ", duplicate=" + duplicate
                + '}';
    }

    /**
     * 账单文本解析器：把无障碍节点文本（或 OCR 文本）解析为 {@link ParsedBill}。
     *
     * <p>处理顺序依据汇总报告第三节「解析层」：
     * 状态词判定方向 → 金额提取 → 商户提取 → 时间提取。</p>
     */
    public static final class Parser {

        private Parser() {
        }

        /**
         * 解析账单文本。
         *
         * @param channel 已路由到的渠道规则，可为 null（走通用规则）
         * @param text    页面拼接文本（多行用 \n 分隔）
         */
        public static ParsedBill parse(ChannelRule channel, String text) {
            return parse(channel, text, null);
        }

        /**
         * 解析账单文本（带节点行列表，用于「标签 → 值」配对提取真实商户名/账户名）。
         *
         * @param channel 已路由到的渠道规则，可为 null
         * @param text    页面拼接文本
         * @param lines   节点文本行（按阅读顺序），可为 null
         */
        public static ParsedBill parse(ChannelRule channel, String text, java.util.List<String> lines) {
            ParsedBill bill = new ParsedBill();
            bill.channel = channel;
            bill.rawText = text != null ? text : "";
            if (text == null || text.isEmpty()) return bill;

            // 1. 状态词判定方向（渠道规则优先）
            if (channel != null) {
                String state = matchState(channel, text);
                if (state != null) {
                    bill.matchedState = state;
                    bill.type = channel.isIncomeState(state) ? 1 : 0;
                }
            }

            // 2. 金额提取
            bill.amount = AmountRules.firstAmount(text);

            // 3. 方向兜底：状态词未命中时按行首符号/「支出」「收入」判定
            if (bill.type < 0) {
                if (AmountRules.looksIncome(text)) {
                    bill.type = 1;
                } else if (AmountRules.looksExpense(text)) {
                    bill.type = 0;
                }
            }

            // 4. 商户提取（三层优先级）：
            //    a) 标签 → 值配对（真实商户名，如「收款方：益禾堂」）
            //    b) 通用商户正则
            //    c) 渠道展示名兜底
            //    出处：附件4各 action 类均以「标签取值」方式提取商户（base4_report.md R2–R15）
            String merchantFromLabel = "";
            if (lines != null && !lines.isEmpty()) {
                merchantFromLabel = LabelValueExtractor.extractMerchant(lines);
            }
            if (!merchantFromLabel.isEmpty()) {
                bill.merchant = merchantFromLabel;
                bill.matchedLabel = "标签配对";
            } else if (channel != null && channel.displayName != null
                    && !channel.displayName.isEmpty()) {
                // 无标签时退化为渠道展示名（保持既有行为）
                bill.merchant = channel.displayName;
            } else {
                bill.merchant = MerchantRules.extract(text);
            }

            // 4.1 账户提取（标签 → 值，或渠道账户词兜底）
            if (channel != null && lines != null && !lines.isEmpty()) {
                bill.account = LabelValueExtractor.extractAccount(lines, channel);
            }

            // 5. 时间提取
            bill.time = TimeRules.parseTime(text);

            return bill;
        }

        /**
         * 带上下文的解析：额外加载 TimeExp 全量时间正则作为兜底。
         *
         * <p>与 {@link #parse(ChannelRule, String)} 的差别仅在时间字段：
         * 固定格式正则全部失败时，用 TimeExp 判断文本中是否存在时间表达，
         * 命中则记录到 {@link ParsedBill#timeExpHit} 供上层决定是否采用（不强行换算成时间戳）。</p>
         *
         * <p>规则出处：附件4 base4_report.md B4-0d（assets/TimeExp.m 全量中文时间正则）。</p>
         */
        public static ParsedBill parse(android.content.Context ctx, ChannelRule channel, String text) {
            return parse(ctx, channel, text, null);
        }

        /**
         * 带上下文与行列表的解析：启用 TimeExp 兜底 + 标签→值配对。
         */
        public static ParsedBill parse(android.content.Context ctx, ChannelRule channel, String text,
                                       java.util.List<String> lines) {
            ParsedBill bill = parse(channel, text, lines);
            if (ctx != null && bill.time <= 0) {
                TimeRules.ensureTimeExpLoaded(ctx);
                bill.timeExpHit = TimeRules.findTimeExpMatch(text);
            }
            return bill;
        }

        /**
         * 在文本中查找命中的状态词。支出与收入状态词都检查，
         * 优先返回文本中出现位置更靠前的那个（页面首屏状态通常在最上方）。
         */
        private static String matchState(ChannelRule channel, String text) {
            String best = null;
            int bestPos = Integer.MAX_VALUE;

            for (String s : channel.incomeStates) {
                int p = text.indexOf(s);
                if (p >= 0 && p < bestPos) {
                    bestPos = p;
                    best = s;
                }
            }
            for (String s : channel.expenseStates) {
                int p = text.indexOf(s);
                if (p >= 0 && p < bestPos) {
                    bestPos = p;
                    best = s;
                }
            }
            return best;
        }

        /**
         * 从多行文本中提取非空行，供 OCR 与节点树共用。
         */
        public static List<String> splitLines(String text) {
            List<String> out = new ArrayList<>();
            if (text == null) return out;
            for (String line : text.split("\n")) {
                String t = line.trim();
                if (!t.isEmpty()) out.add(t);
            }
            return out;
        }
    }
}
