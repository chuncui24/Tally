package com.example.budgetapp.util.autotrack;

import android.content.Context;

import com.example.budgetapp.util.AutoAssetManager;
import com.example.budgetapp.util.CategoryManager;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/**
 * 决策层：把解析结果映射为可直接落库的记账参数。
 *
 * <p>规则依据（汇总报告第二、三节）：</p>
 * <ul>
 *   <li>分类映射：渠道默认分类优先，其次用户关键词，最后「其他」</li>
 *   <li>账户映射：渠道账户词命中 → 用该账户；否则默认账户（出处：附件3 B3-26 渠道→账户映射）</li>
 *   <li>重复账单检查：金额相同 + 时间相近（1 分钟内）（出处：附件2 B2-13）</li>
 * </ul>
 */
public final class DecisionEngine {

    /** 重复账单时间窗口：1 分钟。出处：附件2 base2_report.md B2-13「金额相同 + 时间相近（1 分钟以内）」。 */
    public static final long DUPLICATE_WINDOW_MS = 60_000L;

    /** 金额比较容差（分）。 */
    private static final double AMOUNT_EPSILON = 0.005d;

    private DecisionEngine() {
    }

    /**
     * 决策结果。
     */
    public static final class Decision {
        public double amount;
        public int type;
        public String category = "";
        public String subCategory = "";
        public String merchant = "";
        public String remark = "";
        public int assetId = -1;
        public long time = -1L;
        public boolean duplicate = false;
        /** 命中重复时用于提示的文案。 */
        public String duplicateMessage = "";
    }

    /**
     * 生成记账决策。
     *
     * @param ctx     上下文，用于读取用户关键词与资产
     * @param bill    解析结果
     * @param nowTime 当前时间戳，用于补齐缺失的账单时间
     */
    public static Decision decide(Context ctx, ParsedBill bill, long nowTime) {
        Decision d = new Decision();
        if (bill == null) return d;

        d.amount = bill.amount;
        d.type = bill.type >= 0 ? bill.type : 0;
        d.merchant = bill.merchant != null ? bill.merchant : "";
        d.time = bill.time > 0 ? bill.time : nowTime;

        // 1. 分类：渠道默认分类 → 用户关键词命中的分类 → 兜底「其他」
        d.category = resolveCategory(ctx, bill, d.type);

        // 2. 子分类：暂不自动推断（见 TODO）
        d.subCategory = "";

        // 3. 备注：记录渠道与命中状态，便于回溯
        StringBuilder remark = new StringBuilder();
        if (bill.channel != null) {
            remark.append(bill.channel.displayName);
        }
        if (bill.matchedState != null && !bill.matchedState.isEmpty()) {
            if (remark.length() > 0) remark.append(" · ");
            remark.append(bill.matchedState);
        }
        d.remark = remark.toString();

        // 4. 账户：渠道账户词 → 默认账户
        d.assetId = resolveAsset(ctx, bill);

        return d;
    }

    /**
     * 分类解析。
     *
     * <p>优先级：用户 AutoTag 规则 → 用户关键词 → 渠道默认分类 → 「其他」。</p>
     *
     * <p>调整说明：原先「渠道默认分类」排第一，导致微信/支付宝的日常消费全被归为
     * 该渠道的默认分类（如「转账」），用户自定义规则与关键词永远无法生效。
     * 改为用户规则优先，渠道默认仅作兜底。</p>
     */
    private static String resolveCategory(Context ctx, ParsedBill bill, int type) {
        // 1. 用户 AutoTag 规则：关键词 + 金额区间 → 分类
        if (ctx != null) {
            String tagCategory = AutoTagStore.matchCategory(ctx, bill.rawText, bill.amount);
            if (tagCategory != null && !tagCategory.isEmpty()) return tagCategory;
        }

        // 2. 用户关键词：命中则使用该关键词作为分类（用户自定义分类名）
        //    出处：附件2 B2-16「类别首次需设置；内置类别名被重命名会导致映射失效」。
        if (ctx != null && bill.channel != null) {
            String pkg = packageOf(bill.channel);
            if (pkg != null) {
                Set<String> keywords = com.example.budgetapp.util.KeywordManager
                        .getKeywords(ctx, pkg, type == 1 ? 1 : 0);
                if (keywords != null) {
                    for (String k : keywords) {
                        if (k != null && !k.isEmpty() && bill.rawText != null
                                && bill.rawText.contains(k)) {
                            return k;
                        }
                    }
                }
            }
        }

        // 3. 渠道默认分类（兜底）
        if (bill.channel != null && bill.channel.defaultCategory != null
                && !bill.channel.defaultCategory.isEmpty()) {
            return bill.channel.defaultCategory;
        }

        return "其他";
    }

    /**
     * 账户解析：先按渠道账户词匹配已有资产名，再退回默认账户。
     *
     * <p>出处：附件3 base3_report.md B3-26「支出类且账户为 零钱 → 微信；收入类且账户为 余额 → 支付宝」，
     * 以及附件4 AutoParameter 的 defaultAsset 语义。</p>
     */
    private static int resolveAsset(Context ctx, ParsedBill bill) {
        if (ctx == null || bill == null) return -1;

        // 1. 用 AutoAssetManager 已有的「包名+关键词」规则匹配（用户精确规则 + 数据库模糊）
        try {
            if (bill.channel != null) {
                String pkg = packageOf(bill.channel);
                if (pkg != null) {
                    int id = AutoAssetManager.matchAsset(ctx, pkg, bill.rawText);
                    if (id > 0) return id;
                }
            }
        } catch (Exception ignored) {
            // 资产匹配失败不阻断记账，退回默认账户
        }

        // 2. 默认账户
        try {
            com.example.budgetapp.util.AssistantConfig cfg =
                    new com.example.budgetapp.util.AssistantConfig(ctx);
            int def = cfg.getDefaultAssetId();
            if (def > 0) return def;
        } catch (Exception ignored) {
            // 忽略
        }
        return -1;
    }

    /** 反查渠道对应的包名，供 KeywordManager / AutoAssetManager 使用。 */
    private static String packageOf(ChannelRule rule) {
        if (rule == null) return null;
        List<String> pkgs = new ArrayList<>(ChannelRegistry.allPackages());
        for (String pkg : pkgs) {
            for (ChannelRule r : ChannelRegistry.forPackage(pkg)) {
                if (r == rule || r.id.equals(rule.id)) return pkg;
            }
        }
        return null;
    }

    /**
     * 重复账单判定。
     *
     * <p>出处：附件2 base2_report.md B2-13，判定条件为「金额相同 + 时间相近（1 分钟以内）」。</p>
     *
     * @param newAmount 新账单金额
     * @param newTime   新账单时间
     * @param lastAmount 上一条已记账金额
     * @param lastTime   上一条已记账时间
     */
    public static boolean isDuplicate(double newAmount, long newTime, double lastAmount, long lastTime) {
        if (newAmount <= 0 || lastAmount <= 0) return false;
        if (Math.abs(newAmount - lastAmount) > AMOUNT_EPSILON) return false;
        if (newTime <= 0 || lastTime <= 0) return false;
        return Math.abs(newTime - lastTime) <= DUPLICATE_WINDOW_MS;
    }

    /**
     * 生成重复账单提示文案。
     * 出处：附件2 base2_report.md B2-13「该账单已添加」，可【继续识别】强制添加。
     */
    public static String duplicateMessage(double amount) {
        return "该账单已添加（" + String.format(java.util.Locale.CHINA, "%.2f", amount) + " 元，1 分钟内）";
    }
}
