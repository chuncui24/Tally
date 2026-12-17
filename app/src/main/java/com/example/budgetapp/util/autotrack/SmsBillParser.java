package com.example.budgetapp.util.autotrack;

import android.content.Context;
import android.content.SharedPreferences;

import java.util.HashSet;
import java.util.Set;

/**
 * 银行短信解析与过滤。
 *
 * <p>规则依据：附件2 base2_report.md R9/R10/R11/R26（短信通道为官方文档明确说明的功能），
 * 以及附件1 base1_report.md 的金额/时间/商户正则（短信文本与页面文本共用同一套提取规则）。</p>
 *
 * <p><b>重要说明</b>：附件2 的业务 dex 被百度加固加密，静态脱壳失败，
 * 「银行短信规则」的精确正则未获取（见 base2_report.md 第四节）。
 * 因此本类只实现文档明确说明的部分（入口、过滤、字段方向），
 * 精确的银行短信匹配模式留 TODO，见 {@link #isBankSms(String)}。</p>
 */
public final class SmsBillParser {

    /** 过滤关键字存储（用户自定义）。出处：附件2 R9「内容含配置关键字则不触发识别与通知」。 */
    private static final String PREF_NAME = "auto_track_sms_prefs";
    private static final String KEY_FILTER_WORDS = "sms_filter_words";
    private static final String KEY_ENABLE = "sms_enable";

    private SmsBillParser() {
    }

    /** 短信通道开关，默认关闭（需用户主动授予短信权限）。 */
    public static boolean isEnabled(Context ctx) {
        if (ctx == null) return false;
        return ctx.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
                .getBoolean(KEY_ENABLE, false);
    }

    public static void setEnabled(Context ctx, boolean enabled) {
        if (ctx == null) return;
        ctx.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
                .edit().putBoolean(KEY_ENABLE, enabled).apply();
    }

    /** 用户自定义过滤关键字。出处：附件2 R9「短信过滤」。 */
    public static Set<String> getFilterWords(Context ctx) {
        if (ctx == null) return new HashSet<>();
        SharedPreferences p = ctx.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE);
        return new HashSet<>(p.getStringSet(KEY_FILTER_WORDS, new HashSet<>()));
    }

    public static void setFilterWords(Context ctx, Set<String> words) {
        if (ctx == null) return;
        ctx.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
                .edit().putStringSet(KEY_FILTER_WORDS, words).apply();
    }

    /**
     * 是否命中用户配置的过滤关键字（命中则不识别、不通知）。
     * 出处：附件2 R9。
     */
    public static boolean isFiltered(Context ctx, String body) {
        if (body == null || body.isEmpty()) return true;
        for (String w : getFilterWords(ctx)) {
            if (w != null && !w.isEmpty() && body.contains(w)) return true;
        }
        return false;
    }

    /**
     * 是否为可识别的银行/支付短信。
     *
     * <p>已改用真实规则引擎：{@link SmsRuleEngine} 加载的 921 条规则
     * （877 解析 + 44 过滤），覆盖 204 家银行/机构。
     * 命中解析规则返回 true；命中过滤规则返回 false（营销短信）。</p>
     *
     * <p>规则数据来源：附件2 base(2).apk 的 {@code assets/s} 经动态脱壳与 AES 解密，
     * 详见 {@code apk_analysis/work/base2_report.md} 第三节。</p>
     */
    public static boolean isBankSms(Context ctx, String body) {
        SmsRuleEngine.Match m = SmsRuleEngine.match(ctx, body);
        return m != null && !m.isFilter && m.amount > 0;
    }

    /**
     * 解析短信为账单。
     *
     * <p>使用真实规则引擎 {@link SmsRuleEngine}：
     * 模板匹配 → 按字段码提取金额/时间/账户/商户 → 方向取规则表 {@code d} 字段。</p>
     *
     * <p>规则出处：附件2 base2_report.md 第三节（921 条规则，解密自 {@code assets/s}）。</p>
     *
     * @return 解析结果；命中过滤规则或无匹配时返回无效结果（{@code isValid()==false}）
     */
    public static ParsedBill parse(Context ctx, String body) {
        ParsedBill bill = new ParsedBill();
        bill.rawText = body != null ? body : "";
        if (body == null || body.isEmpty()) return bill;

        SmsRuleEngine.Match m = SmsRuleEngine.match(ctx, body);
        if (m == null || m.isFilter) {
            // 未命中规则或命中营销过滤规则：不记账
            return bill;
        }

        bill.amount = m.amount;
        // 方向：规则表 d 字段（0支出/1收入/2转账/3其他），需归一化到 Transaction.type 的取值域
        bill.type = normalizeDirection(m.direction);
        bill.merchant = m.merchant != null && !m.merchant.isEmpty()
                ? m.merchant
                : (m.rule != null && m.rule.bank != null ? m.rule.bank : "银行短信");
        bill.time = m.time;
        if (m.rule != null) {
            bill.matchedState = m.rule.bank;
        }
        return bill;
    }

    /**
     * 方向归一化。
     *
     * <p>规则表的 {@code d} 取值域是 0/1/2/3（支出/收入/转账/其他），
     * 而 {@code Transaction.type} 只有 0支出 / 1收入 / 2转账 三个合法值。
     * 规则表中 {@code d=3} 的 2 条（招商银行e招贷、小米随星借）本质是放款/还款类操作，
     * 归入「转账」最贴近语义，避免把非法值 3 写进数据库。</p>
     *
     * @param d 规则表方向码
     * @return 合法的 Transaction.type（0/1/2）
     */
    private static int normalizeDirection(int d) {
        switch (d) {
            case 0:
                return 0; // 支出
            case 1:
                return 1; // 收入
            case 2:
                return 2; // 转账
            case 3:
            default:
                return 2; // 其他 → 归入转账，避免非法值落库
        }
    }
}
