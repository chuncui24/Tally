package com.example.budgetapp.budget;

import android.content.Context;
import android.content.SharedPreferences;

import com.example.budgetapp.database.Transaction;
import com.example.budgetapp.util.MonthlyBudget;

import java.time.Instant;
import java.time.YearMonth;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;

/**
 * 预算对比与年度视图的只读计算，以及两个显式用户动作：
 * 1) 沿用上月预算：把上月生效预算写入所选月份的独立预算（仅总额模式）；
 * 2) 设为默认月预算：把所选月份预算写入 monthly_budget，未单独设置预算的月份跟随变化。
 */
public final class BudgetReport {
    private static final String PREFS = "app_prefs";

    private BudgetReport() {
    }

    public static final class MonthData {
        public final int year;
        public final int month;
        public final double budget;
        public final double spent;

        public MonthData(int year, int month, double budget, double spent) {
            this.year = year;
            this.month = month;
            this.budget = budget;
            this.spent = spent;
        }

        public double getRemaining() {
            return BudgetMath.remaining(budget, spent);
        }

        public boolean isOverBudget() {
            return BudgetMath.isOverBudget(budget, spent);
        }
    }

    public static boolean isEnabled(Context context) {
        return context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .getBoolean("is_budget_enabled", false);
    }

    public static boolean isDetailed(Context context) {
        return context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .getBoolean("is_detailed_budget_enabled", false);
    }

    public static MonthData month(Context context, List<Transaction> transactions, YearMonth month) {
        double budget = MonthlyBudget.resolve(context, month);
        double spent = BudgetMath.spentInMonth(transactions, month);
        return new MonthData(month.getYear(), month.getMonthValue(), budget, spent);
    }

    public static List<MonthData> year(Context context, List<Transaction> transactions, int year) {
        List<MonthData> result = new ArrayList<>(12);
        for (int m = 1; m <= 12; m++) {
            result.add(month(context, transactions, YearMonth.of(year, m)));
        }
        return result;
    }

    public static String carryForwardBlockReason(Context context, YearMonth target) {
        SharedPreferences prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        boolean enabled = prefs.getBoolean("is_budget_enabled", false);
        boolean detailed = prefs.getBoolean("is_detailed_budget_enabled", false);
        YearMonth previous = target.minusMonths(1);
        double previousBudget = enabled && !detailed ? MonthlyBudget.resolve(context, previous) : 0.0;
        boolean beforeStart = false;
        long startTime = prefs.getLong("budget_start_time", 0L);
        if (startTime > 0L) {
            YearMonth startMonth = YearMonth.from(Instant.ofEpochMilli(startTime).atZone(ZoneId.systemDefault()));
            beforeStart = target.isBefore(startMonth);
        }
        return BudgetMath.carryForwardBlockReason(enabled, detailed, previousBudget, beforeStart);
    }

    /** 仅在条件允许时写入所选月份独立预算；调用前应使用 carryForwardBlockReason 提示用户。 */
    public static boolean carryForwardFromPreviousMonth(Context context, YearMonth target) {
        SharedPreferences prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        if (carryForwardBlockReason(context, target) != null) return false;
        double previousBudget = MonthlyBudget.resolve(context, target.minusMonths(1));
        if (previousBudget <= 0.0) return false;
        prefs.edit().putFloat("budget_" + target.getYear() + "_" + target.getMonthValue(),
                (float) previousBudget).apply();
        return true;
    }

    public static String saveAsDefaultBlockReason(Context context, YearMonth month) {
        SharedPreferences prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        double monthBudget = prefs.getBoolean("is_budget_enabled", false) ? MonthlyBudget.resolve(context, month) : 0.0;
        return BudgetMath.saveAsDefaultBlockReason(
                prefs.getBoolean("is_budget_enabled", false),
                prefs.getBoolean("is_detailed_budget_enabled", false),
                monthBudget);
    }

    /** 把所选月份预算写入默认月预算；已单独设置预算的月份不受影响。 */
    public static boolean saveAsDefaultBudget(Context context, YearMonth month) {
        if (saveAsDefaultBlockReason(context, month) != null) return false;
        double monthBudget = MonthlyBudget.resolve(context, month);
        if (monthBudget <= 0.0) return false;
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .edit().putFloat("monthly_budget", (float) monthBudget).apply();
        return true;
    }
}
