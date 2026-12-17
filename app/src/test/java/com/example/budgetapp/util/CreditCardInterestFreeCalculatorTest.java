package com.example.budgetapp.util;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import com.example.budgetapp.database.AssetAccount;

import org.junit.Test;

import java.time.LocalDate;
import java.util.Arrays;
import java.util.Collections;

public class CreditCardInterestFreeCalculatorTest {

    @Test
    public void beforeBillDayUsesCurrentStatement() {
        AssetAccount card = card(1, "招行信用卡", 10, 0, 25);
        LocalDate today = LocalDate.of(2026, 12, 5);

        CreditCardInterestFreeCalculator.CardFreePeriod period =
                CreditCardInterestFreeCalculator.calculateOne(card, today);

        assertFalse(period.nextStatement);
        assertEquals(LocalDate.of(2026, 12, 10), period.statementDate);
        assertEquals(LocalDate.of(2026, 12, 25), period.dueDate);
        assertEquals(20, period.freeDays);
    }

    @Test
    public void afterBillDayUsesNextStatement() {
        AssetAccount card = card(1, "招行信用卡", 10, 0, 25);
        LocalDate today = LocalDate.of(2026, 12, 15);

        CreditCardInterestFreeCalculator.CardFreePeriod period =
                CreditCardInterestFreeCalculator.calculateOne(card, today);

        assertTrue(period.nextStatement);
        assertEquals(LocalDate.of(2027, 1, 10), period.statementDate);
        assertEquals(LocalDate.of(2027, 1, 25), period.dueDate);
        assertEquals(41, period.freeDays);
    }

    @Test
    public void billDayItselfCountsAsCurrentStatementConservatively() {
        AssetAccount card = card(1, "招行信用卡", 10, 0, 25);
        CreditCardInterestFreeCalculator.CardFreePeriod period =
                CreditCardInterestFreeCalculator.calculateOne(card, LocalDate.of(2026, 12, 10));

        assertFalse(period.nextStatement);
        assertEquals(LocalDate.of(2026, 12, 10), period.statementDate);
        assertEquals(LocalDate.of(2026, 12, 25), period.dueDate);
        assertEquals(15, period.freeDays);
    }

    @Test
    public void repaymentDaysAfterBillModeWorks() {
        AssetAccount card = card(2, "花呗", 5, 1, 20);

        CreditCardInterestFreeCalculator.CardFreePeriod before =
                CreditCardInterestFreeCalculator.calculateOne(card, LocalDate.of(2026, 12, 3));
        assertEquals(LocalDate.of(2026, 12, 5), before.statementDate);
        assertEquals(LocalDate.of(2026, 12, 25), before.dueDate);
        assertEquals(22, before.freeDays);

        CreditCardInterestFreeCalculator.CardFreePeriod after =
                CreditCardInterestFreeCalculator.calculateOne(card, LocalDate.of(2026, 12, 6));
        assertEquals(LocalDate.of(2027, 1, 5), after.statementDate);
        assertEquals(LocalDate.of(2027, 1, 25), after.dueDate);
        assertEquals(50, after.freeDays);
    }

    @Test
    public void billingDayAtMonthEndClampsToShortMonth() {
        AssetAccount card = card(3, "月末卡", 31, 0, 10);

        CreditCardInterestFreeCalculator.CardFreePeriod period =
                CreditCardInterestFreeCalculator.calculateOne(card, LocalDate.of(2026, 2, 10));

        assertFalse(period.nextStatement);
        assertEquals(LocalDate.of(2026, 2, 28), period.statementDate);
        assertEquals(LocalDate.of(2026, 3, 10), period.dueDate);
        assertEquals(28, period.freeDays);
    }

    @Test
    public void onlyConfiguredLiabilityAccountsAreIncludedAndLongestWins() {
        AssetAccount configured = card(10, "A卡", 10, 0, 25);
        AssetAccount longer = card(11, "B卡", 1, 1, 25);
        AssetAccount assetAccount = card(12, "借记卡", 10, 0, 25);
        assetAccount.type = 0;
        AssetAccount unconfigured = card(13, "未配置卡", 10, 0, 0);

        java.util.List<CreditCardInterestFreeCalculator.CardFreePeriod> periods =
                CreditCardInterestFreeCalculator.calculate(
                        Arrays.asList(configured, longer, assetAccount, unconfigured),
                        LocalDate.of(2026, 12, 5));

        assertEquals(2, periods.size());
        CreditCardInterestFreeCalculator.CardFreePeriod best =
                CreditCardInterestFreeCalculator.longest(periods);
        assertNotNull(best);
        assertEquals("B卡", best.account.name);
        assertEquals(52, best.freeDays);
        assertEquals(11, best.account.id);
    }

    @Test
    public void emptyInputsReturnSafeDefaults() {
        assertTrue(CreditCardInterestFreeCalculator.calculate(null, LocalDate.now()).isEmpty());
        assertTrue(CreditCardInterestFreeCalculator.calculate(Collections.emptyList(), LocalDate.now()).isEmpty());
        assertEquals(null, CreditCardInterestFreeCalculator.longest(null));
    }

    private AssetAccount card(int id, String name, int billingDay, int repayType, int repayValue) {
        AssetAccount account = new AssetAccount(name, 0.0, 1);
        account.id = id;
        account.billingDay = billingDay;
        account.repaymentDayType = repayType;
        account.repaymentDayValue = repayValue;
        return account;
    }
}
