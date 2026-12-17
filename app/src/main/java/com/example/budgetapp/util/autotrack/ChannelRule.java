package com.example.budgetapp.util.autotrack;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * 单个支付渠道的识别规则模型。
 *
 * <p>字段来源均为四个 APK 反编译报告中标「已确认」的原文，逐字抄录，不做改写。
 * 对应报告位置见各字段注释中的「出处」标注。</p>
 *
 * <p>规则来源汇总：</p>
 * <ul>
 *   <li>附件1 iCost：{@code apk_analysis/work/base1_report.md}</li>
 *   <li>附件2 小星记账：{@code apk_analysis/work/base2_report.md}</li>
 *   <li>附件3 Sprouts：{@code apk_analysis/work/base3_report.md}</li>
 *   <li>附件4 一木记账：{@code apk_analysis/work/base4_report.md}</li>
 * </ul>
 */
public final class ChannelRule {

    /** 渠道唯一标识，用于日志与调试。 */
    public final String id;
    /** 展示名称，同时作为自动记账的商户名默认值（出处：附件4 各 action 类 t()/u() 返回值）。 */
    public final String displayName;
    /** 渠道对应的记账分类默认值，可为 null 表示交由决策层推断。 */
    public final String defaultCategory;
    /** 命中该渠道即视为收入（收款/退款到账）的状态词，可为空。 */
    public final Set<String> incomeStates;
    /** 命中该渠道即视为支出的状态词，可为空。 */
    public final Set<String> expenseStates;
    /** 页面/字段标签，用于「标签→值」配对提取。 */
    public final Set<String> fieldLabels;
    /** 页面门控 Activity 类名（精确匹配），出处：各渠道 s()/u()/t() 方法原串。 */
    public final Set<String> activities;
    /** 渠道账户名，用于账户映射（如 零钱/零钱通/余额宝）。 */
    public final Set<String> accountWords;

    private ChannelRule(Builder b) {
        this.id = b.id;
        this.displayName = b.displayName;
        this.defaultCategory = b.defaultCategory;
        this.incomeStates = Collections.unmodifiableSet(b.incomeStates);
        this.expenseStates = Collections.unmodifiableSet(b.expenseStates);
        this.fieldLabels = Collections.unmodifiableSet(b.fieldLabels);
        this.activities = Collections.unmodifiableSet(b.activities);
        this.accountWords = Collections.unmodifiableSet(b.accountWords);
    }

    /**
     * 判断给定页面类名是否命中该渠道的门控列表。
     * 采用「类名包含」而非完全相等，因为部分 App 会带包名前缀变化。
     */
    public boolean matchesActivity(String className) {
        if (className == null || className.isEmpty() || activities.isEmpty()) return false;
        for (String a : activities) {
            if (a == null || a.isEmpty()) continue;
            if (className.equals(a) || className.contains(a) || a.contains(className)) return true;
        }
        return false;
    }

    /** 判断文本是否命中任一收入状态词。 */
    public boolean isIncomeState(String text) {
        return containsAny(incomeStates, text);
    }

    /** 判断文本是否命中任一支出状态词。 */
    public boolean isExpenseState(String text) {
        return containsAny(expenseStates, text);
    }

    static boolean containsAny(Set<String> set, String text) {
        if (set == null || set.isEmpty() || text == null || text.isEmpty()) return false;
        for (String s : set) {
            if (s != null && !s.isEmpty() && text.contains(s)) return true;
        }
        return false;
    }

    public static final class Builder {
        private final String id;
        private final String displayName;
        private String defaultCategory;
        private final Set<String> incomeStates = new LinkedHashSet<>();
        private final Set<String> expenseStates = new LinkedHashSet<>();
        private final Set<String> fieldLabels = new LinkedHashSet<>();
        private final Set<String> activities = new LinkedHashSet<>();
        private final Set<String> accountWords = new LinkedHashSet<>();

        public Builder(String id, String displayName) {
            this.id = id;
            this.displayName = displayName;
        }

        public Builder category(String c) {
            this.defaultCategory = c;
            return this;
        }

        public Builder income(String... words) {
            addAll(incomeStates, words);
            return this;
        }

        public Builder expense(String... words) {
            addAll(expenseStates, words);
            return this;
        }

        public Builder labels(String... words) {
            addAll(fieldLabels, words);
            return this;
        }

        public Builder activities(String... words) {
            addAll(activities, words);
            return this;
        }

        public Builder accounts(String... words) {
            addAll(accountWords, words);
            return this;
        }

        /** 批量追加，忽略 null 与空串。 */
        public Builder addIncome(List<String> words) {
            if (words != null) incomeStates.addAll(words);
            return this;
        }

        public Builder addExpense(List<String> words) {
            if (words != null) expenseStates.addAll(words);
            return this;
        }

        public Builder addLabels(List<String> words) {
            if (words != null) fieldLabels.addAll(words);
            return this;
        }

        public Builder addActivities(List<String> words) {
            if (words != null) activities.addAll(words);
            return this;
        }

        private static void addAll(Set<String> target, String[] words) {
            if (words == null) return;
            for (String w : words) {
                if (w != null && !w.isEmpty()) target.add(w);
            }
        }

        public ChannelRule build() {
            return new ChannelRule(this);
        }
    }

    /** 便捷构造空列表，避免调用方 null 判断。 */
    public static List<String> list(String... items) {
        List<String> out = new ArrayList<>();
        if (items == null) return out;
        for (String s : items) {
            if (s != null && !s.isEmpty()) out.add(s);
        }
        return out;
    }
}
