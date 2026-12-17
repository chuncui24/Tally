package com.example.budgetapp.budget;

import com.example.budgetapp.database.Transaction;

import java.time.YearMonth;
import java.time.ZoneId;
import java.util.List;

/**
 * 预算统计的纯计算口径：与 BudgetFragment 一致，
 * 只统计已生效的支出（type=0）、排除“资产互转”和 excludeFromBudget，金额使用报销后的净额。
 */
public final class BudgetMath {
    private BudgetMath() {
    }

    public static double spentInMonth(List<Transaction> transactions, YearMonth month) {
        if (transactions == null || month == null) return 0.0;
        ZoneId zone = ZoneId.systemDefault();
        long start = month.atDay(1).atStartOfDay(zone).toInstant().toEpochMilli();
        long end = month.plusMonths(1).atDay(1).atStartOfDay(zone).toInstant().toEpochMilli();
        double spent = 0.0;
        for (Transaction t : transactions) {
            if (t == null) continue;
            if (t.type != 0) continue;
            if (!t.isSettled) continue;
            if (t.excludeFromBudget) continue;
            if ("资产互转".equals(t.category)) continue;
            if (t.date < start || t.date >= end) continue;
            spent += t.getEffectiveAmount();
        }
        return spent;
    }

    public static double remaining(double budget, double spent) {
        return budget - spent;
    }

    public static boolean isOverBudget(double budget, double spent) {
        return budget > 0.0 && spent > budget + 0.0000001;
    }

    /** 预算变化：正数表示增加，负数表示减少。 */
    public static double budgetDelta(double currentBudget, double previousBudget) {
        return currentBudget - previousBudget;
    }

    /** 支出变化：正数表示花得更多，负数表示花得更少。 */
    public static double spentDelta(double currentSpent, double previousSpent) {
        return currentSpent - previousSpent;
    }

    /**
     * 按月沿用上月预算的纯条件判断；返回 null 表示可以沿用，否则返回给用户的原因。
     */
    public static String carryForwardBlockReason(boolean budgetEnabled, boolean detailedBudget,
                                                  double previousBudget, boolean targetBeforeStartMonth) {
        if (!budgetEnabled) return "请先在预算管理中启用预算模块";
        if (detailedBudget) return "当前为详细分类预算（按分类全局生效），暂不支持按月沿用";
        if (targetBeforeStartMonth) return "所选月份早于预算启用月份";
        if (previousBudget <= 0.0) return "上月没有可沿用的预算";
        return null;
    }

    /** 设为默认月预算的纯条件判断；返回 null 表示可以设置。 */
    public static String saveAsDefaultBlockReason(boolean budgetEnabled, boolean detailedBudget, double monthBudget) {
        if (!budgetEnabled) return "请先在预算管理中启用预算模块";
        if (detailedBudget) return "详细分类预算的默认值请在预算管理设置中调整";
        if (monthBudget <= 0.0) return "所选月份没有可设为默认的预算";
        return null;
    }
}
