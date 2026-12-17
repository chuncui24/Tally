package com.example.budgetapp.util.autotrack;

import android.content.Context;

import com.example.budgetapp.recognition.DefaultCategoryRules;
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

        // 1. 分类：用户规则 → 平台显式分类 → 内置识别数据 → 渠道默认 → 兜底
        CategoryChoice choice = resolveCategory(ctx, bill, d.type);
        d.category = choice.category;
        d.subCategory = choice.subCategory;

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

    /** 分类解析结果（一级 + 可选二级）。 */
    private static final class CategoryChoice {
        final String category;
        final String subCategory;

        CategoryChoice(String category, String subCategory) {
            this.category = category == null ? "" : category;
            this.subCategory = subCategory == null ? "" : subCategory;
        }
    }

    /**
     * 分类解析。优先级（用户反馈「分类不够精准」后统一）：
     * <ol>
     *   <li>用户 AutoTag 规则（关键词 + 金额区间 → 分类）</li>
     *   <li>用户分类关键词规则（AiCategoryRuleManager，校验启用树）</li>
     *   <li>平台显式分类字段（如微信「账单分类 投资理财」）</li>
     *   <li>内置识别数据（DefaultCategoryRules：品牌 + 预设同义词，按关键词长度优先）</li>
     *   <li>渠道默认分类（仅当该分类在用户启用树中）</li>
     *   <li>「其他 / 其他收入」</li>
     * </ol>
     * 用户规则优先；内置规则只写入用户当前启用的分类树。
     */
    private static CategoryChoice resolveCategory(Context ctx, ParsedBill bill, int type) {
        String rawText = bill.rawText != null ? bill.rawText : "";
        String merchant = bill.merchant != null ? bill.merchant : "";
        String signal = com.example.budgetapp.recognition.RecognitionRulePack.buildCategorySignalText(rawText);
        String subject = (merchant + " " + signal).trim();

        // 1. 用户 AutoTag 规则：关键词 + 金额区间 → 分类
        if (ctx != null) {
            try {
                String tagCategory = AutoTagStore.matchCategory(ctx, rawText, bill.amount);
                if (tagCategory != null && !tagCategory.trim().isEmpty()
                        && DefaultCategoryRules.buildActiveTree(ctx, type).containsKey(tagCategory.trim())) {
                    return new CategoryChoice(tagCategory.trim(), "");
                }
            } catch (Throwable ignored) {
                // 读取用户配置失败不阻断记账
            }
        }

        // 2. 用户分类关键词规则（与在线 AI / 离线截图共用同一份配置）
        if (ctx != null) {
            try {
                com.example.budgetapp.util.CategoryRule rule =
                        com.example.budgetapp.util.AiCategoryRuleManager.findMatchingRule(ctx, type, subject);
                if (rule != null) {
                    return new CategoryChoice(rule.getCategory(), rule.getSubCategory());
                }
            } catch (Throwable ignored) {
                // ignore
            }
        }

        if (ctx != null) {
            java.util.Map<String, java.util.List<String>> tree =
                    DefaultCategoryRules.buildActiveTree(ctx, type);

            // 3. 平台已经给出的显式分类字段
            try {
                DefaultCategoryRules.Match explicit =
                        com.example.budgetapp.recognition.ExplicitCategoryRules.match(rawText, type, tree);
                if (explicit != null) {
                    DefaultCategoryRules.Match refined =
                            com.example.budgetapp.recognition.ExplicitCategoryRules.refineWithText(
                                    subject, type, tree, explicit);
                    return new CategoryChoice(refined.category, refined.subCategory);
                }
            } catch (Throwable ignored) {
                // ignore
            }

            // 4. 内置识别数据：先看「商户 + 过滤后的页面主体文本」
            try {
                DefaultCategoryRules.Match builtIn = DefaultCategoryRules.match(ctx, subject, type);
                if (builtIn == null && !merchant.isEmpty()) {
                    builtIn = DefaultCategoryRules.match(ctx, merchant, type);
                }
                if (builtIn != null) return new CategoryChoice(builtIn.category, builtIn.subCategory);
            } catch (Throwable ignored) {
                // ignore
            }

            // 5. 渠道默认分类（仅当用户仍启用该分类）
            if (bill.channel != null && bill.channel.defaultCategory != null
                    && tree.containsKey(bill.channel.defaultCategory)) {
                return new CategoryChoice(bill.channel.defaultCategory, "");
            }
        } else if (bill.channel != null && bill.channel.defaultCategory != null
                && !bill.channel.defaultCategory.isEmpty()) {
            // 无 Context 的纯逻辑调用（单测）保留渠道默认行为
            return new CategoryChoice(bill.channel.defaultCategory, "");
        }

        // 6. 泛化兜底：收入用「其他收入」，其余沿用「其他」
        return new CategoryChoice(type == 1 ? "其他收入" : "其他", "");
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
