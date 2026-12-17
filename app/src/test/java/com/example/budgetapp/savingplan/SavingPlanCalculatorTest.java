package com.example.budgetapp.savingplan;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import com.example.budgetapp.database.SavingPlan;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.TimeZone;

/**
 * Pure JVM tests for the saving-plan math and calendar rules (no Android / Room runtime needed).
 */
public class SavingPlanCalculatorTest {

    private TimeZone originalTimeZone;

    @Before
    public void setUpTimeZone() {
        originalTimeZone = TimeZone.getDefault();
        TimeZone.setDefault(TimeZone.getTimeZone("Asia/Shanghai"));
    }

    @After
    public void restoreTimeZone() {
        TimeZone.setDefault(originalTimeZone);
    }

    // ---------------------------------------------------------------------------------------------
    // Amounts and validation
    // ---------------------------------------------------------------------------------------------

    @Test
    public void fixedScheduleCalculatesEveryPeriodAndTotal() {
        assertEquals(120_000L, SavingPlanCalculator.calculateTotalCents(
                SavingPlan.RULE_FIXED, SavingPlan.FREQ_MONTHLY, 12, 10_000L, 0L));
        assertEquals(10_000L, SavingPlanCalculator.periodAmountCents(
                SavingPlan.RULE_FIXED, 12, 10_000L, 0L, 1));
        assertEquals(10_000L, SavingPlanCalculator.periodAmountCents(
                SavingPlan.RULE_FIXED, 12, 10_000L, 0L, 12));
    }

    @Test
    public void increasing365PresetMatchesClassicChallenge() {
        long total = SavingPlanCalculator.calculateTotalCents(
                SavingPlan.RULE_INCREASE, SavingPlan.FREQ_DAILY, 365, 100L, 100L);
        assertEquals(6_679_500L, total);
        assertEquals(100L, SavingPlanCalculator.periodAmountCents(
                SavingPlan.RULE_INCREASE, 365, 100L, 100L, 1));
        assertEquals(36_500L, SavingPlanCalculator.periodAmountCents(
                SavingPlan.RULE_INCREASE, 365, 100L, 100L, 365));
    }

    @Test
    public void decreasingScheduleValidatesLastPeriodAndTotal() {
        assertEquals(1_378_000L, SavingPlanCalculator.calculateTotalCents(
                SavingPlan.RULE_DECREASE, SavingPlan.FREQ_WEEKLY, 52, 52_000L, 1_000L));
        assertEquals(52_000L, SavingPlanCalculator.periodAmountCents(
                SavingPlan.RULE_DECREASE, 52, 52_000L, 1_000L, 1));
        assertEquals(1_000L, SavingPlanCalculator.periodAmountCents(
                SavingPlan.RULE_DECREASE, 52, 52_000L, 1_000L, 52));
    }

    @Test
    public void decreasingScheduleAllowsZeroFinalPeriod() {
        // Requirement: DECREASE installments must be >= 0 (not > 0).
        assertEquals(0L, SavingPlanCalculator.periodAmountCents(
                SavingPlan.RULE_DECREASE, 2, 100L, 100L, 2));
        assertEquals(100L, SavingPlanCalculator.calculateTotalCents(
                SavingPlan.RULE_DECREASE, SavingPlan.FREQ_DAILY, 2, 100L, 100L));
    }

    @Test
    public void decreasingScheduleWithNegativeLastPeriodIsRejected() {
        assertInvalid(() -> SavingPlanCalculator.calculateTotalCents(
                SavingPlan.RULE_DECREASE, SavingPlan.FREQ_WEEKLY, 4, 100L, 40L));
        assertInvalid(() -> SavingPlanCalculator.periodAmountCents(
                SavingPlan.RULE_DECREASE, 4, 100L, 40L, 1));
        assertInvalid(() -> SavingPlanCalculator.validateSchedule(
                SavingPlan.RULE_DECREASE, SavingPlan.FREQ_WEEKLY, 4, 100L, 40L));
    }

    @Test
    public void periodCountBoundsAreOneToOneThousand() {
        assertEquals(1L, SavingPlanCalculator.calculateTotalCents(
                SavingPlan.RULE_FIXED, SavingPlan.FREQ_DAILY, 1, 1L, 0L));
        assertEquals(1_000L, SavingPlanCalculator.calculateTotalCents(
                SavingPlan.RULE_FIXED, SavingPlan.FREQ_DAILY, 1_000, 1L, 0L));
        assertInvalid(() -> SavingPlanCalculator.calculateTotalCents(
                SavingPlan.RULE_FIXED, SavingPlan.FREQ_DAILY, 0, 1L, 0L));
        assertInvalid(() -> SavingPlanCalculator.calculateTotalCents(
                SavingPlan.RULE_FIXED, SavingPlan.FREQ_DAILY, 1_001, 1L, 0L));
        assertInvalid(() -> SavingPlanCalculator.periodAmountCents(
                SavingPlan.RULE_FIXED, 12, 100L, 0L, 0));
        assertInvalid(() -> SavingPlanCalculator.periodAmountCents(
                SavingPlan.RULE_FIXED, 12, 100L, 0L, 13));
    }

    @Test
    public void invalidStartsStepsAndFrequenciesAreRejected() {
        assertInvalid(() -> SavingPlanCalculator.calculateTotalCents(
                SavingPlan.RULE_FIXED, SavingPlan.FREQ_MONTHLY, 12, 0L, 0L));
        assertInvalid(() -> SavingPlanCalculator.calculateTotalCents(
                SavingPlan.RULE_INCREASE, SavingPlan.FREQ_MONTHLY, 12, 100L, -1L));
        assertInvalid(() -> SavingPlanCalculator.calculateTotalCents(
                SavingPlan.RULE_FIXED, SavingPlan.FREQ_FLEXIBLE, 12, 100L, 0L));
        assertInvalid(() -> SavingPlanCalculator.calculateTotalCents(
                SavingPlan.RULE_FIXED, "SOMETIMES", 12, 100L, 0L));
        assertInvalid(() -> SavingPlanCalculator.calculateTotalCents(
                "UNKNOWN", SavingPlan.FREQ_MONTHLY, 12, 100L, 0L));
    }

    @Test
    public void flexibleRuleDisallowsFixedPeriodsAndFrequency() {
        SavingPlanCalculator.validateSchedule(
                SavingPlan.RULE_FLEXIBLE, SavingPlan.FREQ_FLEXIBLE, 0, 0L, 0L);
        assertEquals(50_000L, SavingPlanCalculator.resolveTargetCents(
                SavingPlan.RULE_FLEXIBLE, SavingPlan.FREQ_FLEXIBLE, 0, 0L, 0L, 50_000L));

        assertInvalid(() -> SavingPlanCalculator.validateSchedule(
                SavingPlan.RULE_FLEXIBLE, SavingPlan.FREQ_MONTHLY, 0, 0L, 0L));
        assertInvalid(() -> SavingPlanCalculator.validateSchedule(
                SavingPlan.RULE_FLEXIBLE, SavingPlan.FREQ_FLEXIBLE, 12, 0L, 0L));
        assertInvalid(() -> SavingPlanCalculator.validateSchedule(
                SavingPlan.RULE_FLEXIBLE, SavingPlan.FREQ_FLEXIBLE, 0, 0L, 100L));
        assertInvalid(() -> SavingPlanCalculator.periodAmountCents(
                SavingPlan.RULE_FLEXIBLE, 0, 0L, 0L, 1));
        assertInvalid(() -> SavingPlanCalculator.calculateTotalCents(
                SavingPlan.RULE_FLEXIBLE, SavingPlan.FREQ_FLEXIBLE, 0, 0L, 0L));
        assertInvalid(() -> SavingPlanCalculator.resolveTargetCents(
                SavingPlan.RULE_FLEXIBLE, SavingPlan.FREQ_FLEXIBLE, 0, 0L, 0L, 0L));
    }

    @Test
    public void derivedTargetIgnoresRequestedValueForFixedPlans() {
        assertEquals(120_000L, SavingPlanCalculator.resolveTargetCents(
                SavingPlan.RULE_FIXED, SavingPlan.FREQ_MONTHLY, 12, 10_000L, 0L, 1L));
        assertEquals(1_378_000L, SavingPlanCalculator.resolveTargetCents(
                SavingPlan.RULE_INCREASE, SavingPlan.FREQ_WEEKLY, 52, 1_000L, 1_000L, 999_999_999L));
    }

    @Test
    public void overflowIsRejectedByCheckedArithmetic() {
        assertInvalid(() -> SavingPlanCalculator.calculateTotalCents(
                SavingPlan.RULE_FIXED, SavingPlan.FREQ_DAILY, 2, Long.MAX_VALUE / 2L + 1L, 0L));
        assertInvalid(() -> SavingPlanCalculator.calculateTotalCents(
                SavingPlan.RULE_INCREASE, SavingPlan.FREQ_DAILY, 2, Long.MAX_VALUE - 5L, 10L));
        assertInvalid(() -> SavingPlanCalculator.calculateTotalCents(
                SavingPlan.RULE_INCREASE, SavingPlan.FREQ_DAILY, 2, 1L, Long.MAX_VALUE));
        assertInvalid(() -> SavingPlanCalculator.calculateTotalCents(
                SavingPlan.RULE_DECREASE, SavingPlan.FREQ_DAILY, 2, 1L, Long.MAX_VALUE));
        // The largest safe fixed total is still accepted exactly.
        assertEquals(Long.MAX_VALUE, SavingPlanCalculator.calculateTotalCents(
                SavingPlan.RULE_FIXED, SavingPlan.FREQ_DAILY, 1, Long.MAX_VALUE, 0L));
    }

    // ---------------------------------------------------------------------------------------------
    // Calendar rules
    // ---------------------------------------------------------------------------------------------

    @Test
    public void monthlyDueDatesKeepOriginalMonthEndWithoutDrift() {
        long jan31 = localMidnight(2024, 1, 31);
        assertEquals(jan31, SavingPlanCalculator.nextDueDate(
                jan31, SavingPlan.FREQ_MONTHLY, 1));
        assertEquals(localMidnight(2024, 2, 29), SavingPlanCalculator.nextDueDate(
                jan31, SavingPlan.FREQ_MONTHLY, 2));
        assertEquals(localMidnight(2024, 3, 31), SavingPlanCalculator.nextDueDate(
                jan31, SavingPlan.FREQ_MONTHLY, 3));
        assertEquals(localMidnight(2024, 4, 30), SavingPlanCalculator.nextDueDate(
                jan31, SavingPlan.FREQ_MONTHLY, 4));
        assertEquals(localMidnight(2025, 1, 31), SavingPlanCalculator.nextDueDate(
                jan31, SavingPlan.FREQ_MONTHLY, 13));
    }

    @Test
    public void nonLeapMonthEndAndYearlyDueDates() {
        long jan31 = localMidnight(2023, 1, 31);
        assertEquals(localMidnight(2023, 2, 28), SavingPlanCalculator.nextDueDate(
                jan31, SavingPlan.FREQ_MONTHLY, 2));
        assertEquals(localMidnight(2023, 3, 31), SavingPlanCalculator.nextDueDate(
                jan31, SavingPlan.FREQ_MONTHLY, 3));
        assertEquals(localMidnight(2024, 1, 31), SavingPlanCalculator.nextDueDate(
                jan31, SavingPlan.FREQ_YEARLY, 2));
        assertEquals(localMidnight(2025, 1, 31), SavingPlanCalculator.nextDueDate(
                jan31, SavingPlan.FREQ_YEARLY, 3));
    }

    @Test
    public void quarterlyDueDatesUseOriginalDay() {
        long jan31 = localMidnight(2024, 1, 31);
        assertEquals(localMidnight(2024, 4, 30), SavingPlanCalculator.nextDueDate(
                jan31, SavingPlan.FREQ_QUARTERLY, 2));
        assertEquals(localMidnight(2024, 7, 31), SavingPlanCalculator.nextDueDate(
                jan31, SavingPlan.FREQ_QUARTERLY, 3));
        assertEquals(localMidnight(2025, 1, 31), SavingPlanCalculator.nextDueDate(
                jan31, SavingPlan.FREQ_QUARTERLY, 5));
    }

    @Test
    public void dailyWeeklyAndBiweeklyDueDates() {
        long start = localMidnight(2026, 1, 1);
        assertEquals(localMidnight(2026, 1, 3), SavingPlanCalculator.nextDueDate(
                start, SavingPlan.FREQ_DAILY, 3));
        assertEquals(localMidnight(2026, 1, 15), SavingPlanCalculator.nextDueDate(
                start, SavingPlan.FREQ_WEEKLY, 3));
        assertEquals(localMidnight(2026, 1, 29), SavingPlanCalculator.nextDueDate(
                start, SavingPlan.FREQ_BIWEEKLY, 3));
    }

    @Test
    public void nextDueDateRejectsInvalidFrequencyAndIndex() {
        long start = localMidnight(2026, 1, 1);
        assertInvalid(() -> SavingPlanCalculator.nextDueDate(start, SavingPlan.FREQ_FLEXIBLE, 1));
        assertInvalid(() -> SavingPlanCalculator.nextDueDate(start, "HOURLY", 1));
        assertInvalid(() -> SavingPlanCalculator.nextDueDate(start, SavingPlan.FREQ_MONTHLY, 0));
    }

    @Test
    public void overdueComparesLocalCalendarDatesNotTimeOfDay() {
        long due = localMidnight(2026, 12, 17);
        long sameDayLate = ZonedDateTime.of(2026, 12, 17, 23, 59, 59, 0, ZoneId.systemDefault())
                .toInstant().toEpochMilli();
        long nextDayStart = localMidnight(2026, 12, 18);
        long previousDayEnd = ZonedDateTime.of(2026, 12, 16, 23, 59, 59, 0, ZoneId.systemDefault())
                .toInstant().toEpochMilli();

        assertFalse(SavingPlanCalculator.isOverdue(due, sameDayLate));
        assertTrue(SavingPlanCalculator.isOverdue(due, nextDayStart));
        assertFalse(SavingPlanCalculator.isOverdue(due, previousDayEnd));
    }

    @Test
    public void startOfLocalDayDropsTimeOfDay() {
        ZoneId zone = ZoneId.systemDefault();
        long evening = ZonedDateTime.of(2026, 12, 17, 22, 15, 30, 0, zone)
                .toInstant().toEpochMilli();
        assertEquals(localMidnight(2026, 12, 17), SavingPlanCalculator.startOfLocalDay(evening));
        assertEquals(localMidnight(2026, 12, 17), SavingPlanCalculator.startOfTodayMillis(evening));
    }

    // ---------------------------------------------------------------------------------------------
    // Next installment and presets
    // ---------------------------------------------------------------------------------------------

    @Test
    public void nextInstallmentFindsEarliestUncompletedPeriod() {
        long start = localMidnight(2026, 12, 15);
        long nowOverdue = ZonedDateTime.of(2026, 12, 17, 10, 0, 0, 0, ZoneId.systemDefault())
                .toInstant().toEpochMilli();

        SavingPlanCalculator.NextInstallment first = SavingPlanCalculator.nextInstallment(
                SavingPlan.RULE_INCREASE, SavingPlan.FREQ_DAILY, 3, 100L, 100L, start,
                new HashSet<>(Collections.singletonList(2)), nowOverdue);
        assertNotNull(first);
        assertEquals(1, first.periodIndex);
        assertEquals(100L, first.amountCents);
        assertEquals(localMidnight(2026, 12, 15), first.dueDateMillis);
        assertTrue(first.overdue);

        SavingPlanCalculator.NextInstallment third = SavingPlanCalculator.nextInstallment(
                SavingPlan.RULE_INCREASE, SavingPlan.FREQ_DAILY, 3, 100L, 100L, start,
                new HashSet<>(Arrays.asList(1, 2)), nowOverdue);
        assertNotNull(third);
        assertEquals(3, third.periodIndex);
        assertEquals(300L, third.amountCents);
        assertEquals(localMidnight(2026, 12, 17), third.dueDateMillis);
        assertFalse("Due today is not overdue yet", third.overdue);

        long tomorrow = ZonedDateTime.of(2026, 12, 18, 0, 0, 0, 0, ZoneId.systemDefault())
                .toInstant().toEpochMilli();
        SavingPlanCalculator.NextInstallment overdueThird = SavingPlanCalculator.nextInstallment(
                SavingPlan.RULE_INCREASE, SavingPlan.FREQ_DAILY, 3, 100L, 100L, start,
                new HashSet<>(Arrays.asList(1, 2)), tomorrow);
        assertNotNull(overdueThird);
        assertTrue(overdueThird.overdue);
    }

    @Test
    public void nextInstallmentReturnsNullWhenCompleteOrFlexible() {
        Set<Integer> all = new HashSet<>(Arrays.asList(1, 2, 3));
        assertNull(SavingPlanCalculator.nextInstallment(
                SavingPlan.RULE_FIXED, SavingPlan.FREQ_DAILY, 3, 100L, 0L,
                localMidnight(2026, 12, 15), all, System.currentTimeMillis()));
        assertNull(SavingPlanCalculator.nextInstallment(
                SavingPlan.RULE_FLEXIBLE, SavingPlan.FREQ_FLEXIBLE, 0, 0L, 0L, 0L,
                Collections.emptySet(), System.currentTimeMillis()));
    }

    @Test
    public void presetsProvideEditableParameterStartingPoints() {
        List<SavingPlanCalculator.Preset> presets = SavingPlanCalculator.presets();
        assertEquals(7, presets.size());

        SavingPlanCalculator.Preset fixed = SavingPlanCalculator.findPreset(SavingPlanCalculator.PRESET_FIXED);
        assertNotNull(fixed);
        assertEquals(SavingPlan.RULE_FIXED, fixed.ruleType);
        assertEquals(SavingPlan.FREQ_MONTHLY, fixed.frequency);
        assertEquals(12, fixed.periodCount);
        assertEquals(120_000L, fixed.targetCents);

        SavingPlanCalculator.Preset day365 = SavingPlanCalculator.findPreset(SavingPlanCalculator.PRESET_365_INCREASE);
        assertNotNull(day365);
        assertEquals(SavingPlan.RULE_INCREASE, day365.ruleType);
        assertEquals(SavingPlan.FREQ_DAILY, day365.frequency);
        assertEquals(365, day365.periodCount);
        assertEquals(100L, day365.startAmountCents);
        assertEquals(100L, day365.stepCents);
        assertEquals(6_679_500L, day365.targetCents);

        SavingPlanCalculator.Preset weekUp = SavingPlanCalculator.findPreset(SavingPlanCalculator.PRESET_52_WEEK_INCREASE);
        SavingPlanCalculator.Preset weekDown = SavingPlanCalculator.findPreset(SavingPlanCalculator.PRESET_52_WEEK_DECREASE);
        assertNotNull(weekUp);
        assertNotNull(weekDown);
        assertEquals(52, weekUp.periodCount);
        assertEquals(SavingPlan.RULE_INCREASE, weekUp.ruleType);
        assertEquals(52, weekDown.periodCount);
        assertEquals(SavingPlan.RULE_DECREASE, weekDown.ruleType);
        assertEquals(1_378_000L, weekUp.targetCents);
        assertEquals(weekUp.targetCents, weekDown.targetCents);

        SavingPlanCalculator.Preset twelve = SavingPlanCalculator.findPreset(SavingPlanCalculator.PRESET_12_DEPOSIT);
        SavingPlanCalculator.Preset thirtySix = SavingPlanCalculator.findPreset(SavingPlanCalculator.PRESET_36_DEPOSIT);
        assertNotNull(twelve);
        assertNotNull(thirtySix);
        assertEquals(12, twelve.periodCount);
        assertEquals(36, thirtySix.periodCount);
        assertEquals(12 * 100_000L, twelve.targetCents);
        assertEquals(36 * 100_000L, thirtySix.targetCents);

        SavingPlanCalculator.Preset flexible = SavingPlanCalculator.findPreset(SavingPlanCalculator.PRESET_FLEXIBLE);
        assertNotNull(flexible);
        assertEquals(SavingPlan.RULE_FLEXIBLE, flexible.ruleType);
        assertEquals(SavingPlan.FREQ_FLEXIBLE, flexible.frequency);
        assertEquals(0, flexible.periodCount);
        assertTrue(flexible.targetCents > 0L);
        assertNull(SavingPlanCalculator.findPreset("MISSING"));
    }

    @Test
    public void buildDraftUsesNormalizedStartDateAndPresetParameters() {
        long now = System.currentTimeMillis();
        SavingPlan day365 = SavingPlanCalculator.buildDraft(
                SavingPlanCalculator.PRESET_365_INCREASE, now, " ");
        assertEquals("365天递增", day365.name);
        assertEquals(SavingPlan.RULE_INCREASE, day365.ruleType);
        assertEquals(365, day365.periodCount);
        assertEquals(6_679_500L, day365.targetCents);
        assertEquals("¥", day365.currencySymbol);
        assertEquals(SavingPlanCalculator.startOfLocalDay(now), day365.startDate);
        assertEquals(SavingPlan.STATUS_ACTIVE, day365.status);

        SavingPlan flexible = SavingPlanCalculator.buildDraft(
                SavingPlanCalculator.PRESET_FLEXIBLE, now, "$");
        assertEquals(SavingPlan.RULE_FLEXIBLE, flexible.ruleType);
        assertEquals(SavingPlan.FREQ_FLEXIBLE, flexible.frequency);
        assertEquals(0, flexible.periodCount);
        assertEquals(0L, flexible.startDate);
        assertEquals("$", flexible.currencySymbol);

        assertInvalid(() -> SavingPlanCalculator.buildDraft("MISSING", now, "¥"));
    }

    @Test
    public void labelsDescribeRulesForTheUi() {
        assertEquals("固定金额 · 每月 · 12期", SavingPlanCalculator.describeRule(
                SavingPlan.RULE_FIXED, SavingPlan.FREQ_MONTHLY, 12));
        assertEquals("递增存钱 · 每天 · 365期", SavingPlanCalculator.describeRule(
                SavingPlan.RULE_INCREASE, SavingPlan.FREQ_DAILY, 365));
        assertEquals("递减存钱 · 每周 · 52期", SavingPlanCalculator.describeRule(
                SavingPlan.RULE_DECREASE, SavingPlan.FREQ_WEEKLY, 52));
        assertEquals("灵活目标 · 不设固定期数", SavingPlanCalculator.describeRule(
                SavingPlan.RULE_FLEXIBLE, SavingPlan.FREQ_FLEXIBLE, 0));
        assertEquals("每两周", SavingPlanCalculator.frequencyLabel(SavingPlan.FREQ_BIWEEKLY));
        assertEquals("每季度", SavingPlanCalculator.frequencyLabel(SavingPlan.FREQ_QUARTERLY));
        assertEquals("每年", SavingPlanCalculator.frequencyLabel(SavingPlan.FREQ_YEARLY));
    }

    // ---------------------------------------------------------------------------------------------
    // Helpers
    // ---------------------------------------------------------------------------------------------

    private static long localMidnight(int year, int month, int day) {
        return LocalDate.of(year, month, day).atStartOfDay(ZoneId.systemDefault())
                .toInstant().toEpochMilli();
    }

    private static void assertInvalid(Runnable action) {
        try {
            action.run();
            fail("Expected IllegalArgumentException");
        } catch (IllegalArgumentException expected) {
            // Expected validation failure.
        }
    }
}
