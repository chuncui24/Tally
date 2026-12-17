package com.example.budgetapp.budget;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import com.example.budgetapp.database.Transaction;

import org.junit.Test;

import java.time.YearMonth;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

public class BudgetMathTest {

    @Test
    public void spentInMonthOnlyCountsEligibleNetExpense() {
        YearMonth month = YearMonth.of(2026, 12);
        List<Transaction> txs = new ArrayList<>();
        txs.add(expense(month, 5, 100.0, "餐饮", true));
        Transaction reimbursed = expense(month, 6, 100.0, "交通", true);
        reimbursed.reimbursedAmount = 30.0;
        txs.add(reimbursed);
        txs.add(expense(month, 7, 50.0, "购物", true)); // 不计预算
        txs.add(expense(month, 8, 40.0, "资产互转", true));
        txs.add(expense(month, 9, 20.0, "餐饮", false)); // 未结算
        Transaction income = expense(month, 10, 200.0, "工资", true);
        income.type = 1;
        txs.add(income);
        txs.add(expense(month.plusMonths(1), 1, 999.0, "餐饮", true));

        assertEquals(170.0, BudgetMath.spentInMonth(txs, month), 0.0001);
    }

    @Test
    public void spentInMonthRespectsLocalMonthBoundaries() {
        YearMonth month = YearMonth.of(2026, 2);
        ZoneId zone = ZoneId.systemDefault();
        long firstMoment = month.atDay(1).atStartOfDay(zone).toInstant().toEpochMilli();
        long lastMoment = month.plusMonths(1).atDay(1).atStartOfDay(zone).toInstant().toEpochMilli() - 1;
        long nextMonth = month.plusMonths(1).atDay(1).atStartOfDay(zone).toInstant().toEpochMilli();

        Transaction first = new Transaction();
        first.type = 0; first.amount = 10.0; first.category = "餐饮"; first.isSettled = true; first.date = firstMoment;
        Transaction last = new Transaction();
        last.type = 0; last.amount = 20.0; last.category = "餐饮"; last.isSettled = true; last.date = lastMoment;
        Transaction next = new Transaction();
        next.type = 0; next.amount = 40.0; next.category = "餐饮"; next.isSettled = true; next.date = nextMonth;

        assertEquals(30.0, BudgetMath.spentInMonth(Arrays.asList(first, last, next), month), 0.0001);
        assertEquals(0.0, BudgetMath.spentInMonth(null, month), 0.0001);
    }

    @Test
    public void totalsAndDeltasAreConsistent() {
        assertEquals(500.0, BudgetMath.remaining(3000.0, 2500.0), 0.0001);
        assertFalse(BudgetMath.isOverBudget(3000.0, 2500.0));
        assertFalse(BudgetMath.isOverBudget(100.0, 100.0));
        assertTrue(BudgetMath.isOverBudget(100.0, 100.01));
        assertFalse(BudgetMath.isOverBudget(0.0, 50.0));
        assertEquals(200.0, BudgetMath.budgetDelta(3000.0, 2800.0), 0.0001);
        assertEquals(-100.0, BudgetMath.spentDelta(2500.0, 2600.0), 0.0001);
    }

    @Test
    public void carryForwardRequiresNormalEnabledBudgetWithPreviousAmount() {
        assertNotNull(BudgetMath.carryForwardBlockReason(false, false, 3000.0, false));
        assertNotNull(BudgetMath.carryForwardBlockReason(true, true, 3000.0, false));
        assertNotNull(BudgetMath.carryForwardBlockReason(true, false, 3000.0, true));
        assertNotNull(BudgetMath.carryForwardBlockReason(true, false, 0.0, false));
        assertNull(BudgetMath.carryForwardBlockReason(true, false, 3000.0, false));
    }

    @Test
    public void saveAsDefaultRequiresNormalEnabledBudgetWithAmount() {
        assertNotNull(BudgetMath.saveAsDefaultBlockReason(false, false, 3000.0));
        assertNotNull(BudgetMath.saveAsDefaultBlockReason(true, true, 3000.0));
        assertNotNull(BudgetMath.saveAsDefaultBlockReason(true, false, 0.0));
        assertNull(BudgetMath.saveAsDefaultBlockReason(true, false, 3000.0));
    }

    @Test
    public void statsExclusionDoesNotChangeBudgetSemantics() {
        YearMonth month = YearMonth.of(2026, 12);
        Transaction statsExcludedOnly = expense(month, 11, 80.0, "餐饮", true);
        statsExcludedOnly.excludeFromStats = true;
        Transaction budgetExcludedOnly = expense(month, 12, 60.0, "餐饮", true);
        budgetExcludedOnly.excludeFromBudget = true;
        Transaction bothExcluded = expense(month, 13, 40.0, "餐饮", true);
        bothExcluded.excludeFromStats = true;
        bothExcluded.excludeFromBudget = true;

        assertEquals(80.0, BudgetMath.spentInMonth(
                Arrays.asList(statsExcludedOnly, budgetExcludedOnly, bothExcluded), month), 0.0001);
    }

    private Transaction expense(YearMonth month, int day, double amount, String category, boolean settled) {
        long ts = month.atDay(day).atTime(12, 0)
                .atZone(ZoneId.systemDefault()).toInstant().toEpochMilli();
        Transaction t = new Transaction();
        t.date = ts;
        t.type = 0;
        t.amount = amount;
        t.category = category;
        t.isSettled = settled;
        if ("购物".equals(category)) t.excludeFromBudget = true;
        return t;
    }
}
