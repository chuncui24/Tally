package com.example.budgetapp.reimbursement;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import com.example.budgetapp.database.ReimbursementClaim;
import com.example.budgetapp.database.ReimbursementClaimItem;
import com.example.budgetapp.database.ReimbursementClaimSummary;
import com.example.budgetapp.database.Transaction;

import org.junit.Test;

/** Pure JVM tests for claim status, labels, validation and summary contribution rules. */
public class ReimbursementClaimCalculatorTest {

    private static Transaction tx(double amount, double reimbursed) {
        Transaction t = new Transaction();
        t.id = 1;
        t.type = 0;
        t.amount = amount;
        t.reimbursedAmount = reimbursed;
        return t;
    }

    @Test
    public void archivedWinsOverEveryOtherState() {
        assertEquals(ReimbursementClaimCalculator.STATUS_ARCHIVED,
                ReimbursementClaimCalculator.statusOf(true, 5, 123L, 100.0, 0.0));
        assertEquals("已归档",
                ReimbursementClaimCalculator.labelFor(ReimbursementClaimCalculator.STATUS_ARCHIVED));
    }

    @Test
    public void settledRequiresItemsAndRemainingWithinTolerance() {
        assertEquals(ReimbursementClaimCalculator.STATUS_SETTLED,
                ReimbursementClaimCalculator.statusOf(false, 1, 0L, 50.0, 0.0));
        assertEquals(ReimbursementClaimCalculator.STATUS_SETTLED,
                ReimbursementClaimCalculator.statusOf(false, 1, 0L, 0.0, 0.005));
        assertEquals(ReimbursementClaimCalculator.STATUS_SETTLED,
                ReimbursementClaimCalculator.statusOf(false, 2, 999L, 30.0, -1.0));
        assertEquals("已结清",
                ReimbursementClaimCalculator.labelFor(ReimbursementClaimCalculator.STATUS_SETTLED));

        // Just above the tolerance is not settled.
        assertTrue(ReimbursementClaimCalculator.statusOf(false, 1, 0L, 50.0, 0.0051)
                != ReimbursementClaimCalculator.STATUS_SETTLED);

        // An empty claim is never settled, even when it was submitted.
        assertEquals(ReimbursementClaimCalculator.STATUS_SUBMITTED,
                ReimbursementClaimCalculator.statusOf(false, 0, 123L, 0.0, 0.0));
        assertEquals(ReimbursementClaimCalculator.STATUS_DRAFT,
                ReimbursementClaimCalculator.statusOf(false, 0, 0L, 0.0, 0.0));
    }

    @Test
    public void submittedStateSplitsIntoPartialAndSubmitted() {
        assertEquals(ReimbursementClaimCalculator.STATUS_PARTIAL,
                ReimbursementClaimCalculator.statusOf(false, 2, 100L, 10.5, 20.0));
        assertEquals("部分到账",
                ReimbursementClaimCalculator.labelFor(ReimbursementClaimCalculator.STATUS_PARTIAL));

        // Reimbursed amount at or below the tolerance is not a partial receipt.
        assertEquals(ReimbursementClaimCalculator.STATUS_SUBMITTED,
                ReimbursementClaimCalculator.statusOf(false, 2, 100L, 0.005, 20.0));
        assertEquals(ReimbursementClaimCalculator.STATUS_SUBMITTED,
                ReimbursementClaimCalculator.statusOf(false, 2, 100L, 0.0, 20.0));
        assertEquals("已提交",
                ReimbursementClaimCalculator.labelFor(ReimbursementClaimCalculator.STATUS_SUBMITTED));
    }

    @Test
    public void draftIsTheFallback() {
        assertEquals(ReimbursementClaimCalculator.STATUS_DRAFT,
                ReimbursementClaimCalculator.statusOf(false, 3, 0L, 0.0, 30.0));
        assertEquals(ReimbursementClaimCalculator.STATUS_DRAFT,
                ReimbursementClaimCalculator.statusOf(false, 3, 0L, 10.0, 20.0));
        assertEquals("草稿",
                ReimbursementClaimCalculator.labelFor(ReimbursementClaimCalculator.STATUS_DRAFT));
    }

    @Test
    public void labelsAndUnknownStatus() {
        assertEquals("草稿", ReimbursementClaimCalculator.labelFor(0));
        assertEquals("已提交", ReimbursementClaimCalculator.labelFor(1));
        assertEquals("部分到账", ReimbursementClaimCalculator.labelFor(2));
        assertEquals("已结清", ReimbursementClaimCalculator.labelFor(3));
        assertEquals("已归档", ReimbursementClaimCalculator.labelFor(4));
        assertEquals("未知", ReimbursementClaimCalculator.labelFor(99));
        assertEquals("未知", ReimbursementClaimCalculator.labelFor(-1));
    }

    @Test
    public void itemEditingAllowedOnlyForActiveUnsettledStatuses() {
        assertTrue(ReimbursementClaimCalculator.canEditItems(ReimbursementClaimCalculator.STATUS_DRAFT));
        assertTrue(ReimbursementClaimCalculator.canEditItems(ReimbursementClaimCalculator.STATUS_SUBMITTED));
        assertTrue(ReimbursementClaimCalculator.canEditItems(ReimbursementClaimCalculator.STATUS_PARTIAL));
        assertFalse(ReimbursementClaimCalculator.canEditItems(ReimbursementClaimCalculator.STATUS_SETTLED));
        assertFalse(ReimbursementClaimCalculator.canEditItems(ReimbursementClaimCalculator.STATUS_ARCHIVED));
    }

    @Test
    public void titleIsRequiredAndLimitedToThirtyCodePoints() {
        assertNotNull(ReimbursementClaimCalculator.validateTitle(null));
        assertNotNull(ReimbursementClaimCalculator.validateTitle(""));
        assertNotNull(ReimbursementClaimCalculator.validateTitle("   \n\t "));
        assertEquals("请输入报销单标题", ReimbursementClaimCalculator.validateTitle("   "));

        assertNull(ReimbursementClaimCalculator.validateTitle("差旅费报销"));
        assertNull(ReimbursementClaimCalculator.validateTitle(" 差旅费报销 "));
        assertNull(ReimbursementClaimCalculator.validateTitle(repeat("报", 30)));
        assertNotNull(ReimbursementClaimCalculator.validateTitle(repeat("报", 31)));
        assertEquals("报销单标题不能超过30个字",
                ReimbursementClaimCalculator.validateTitle(repeat("报", 31)));

        // 30 supplementary-plane emoji are 60 UTF-16 chars but only 30 user-perceived characters.
        String emoji30 = repeat("\uD83D\uDE00", 30);
        assertEquals(60, emoji30.length());
        assertNull(ReimbursementClaimCalculator.validateTitle(emoji30));
        assertNotNull(ReimbursementClaimCalculator.validateTitle(emoji30 + "\uD83D\uDE00"));
    }

    private static String repeat(String value, int times) {
        StringBuilder builder = new StringBuilder();
        for (int i = 0; i < times; i++) {
            builder.append(value);
        }
        return builder.toString();
    }

    @Test
    public void currencyAndTextNormalization() {
        assertEquals("¥", ReimbursementClaimCalculator.normalizeCurrency(null));
        assertEquals("¥", ReimbursementClaimCalculator.normalizeCurrency(""));
        assertEquals("¥", ReimbursementClaimCalculator.normalizeCurrency("   "));
        assertEquals("¥", ReimbursementClaimCalculator.normalizeCurrency(" ¥ "));
        assertEquals("$", ReimbursementClaimCalculator.normalizeCurrency(" $ "));
        assertEquals("USD", ReimbursementClaimCalculator.normalizeCurrency("USD"));

        assertEquals("", ReimbursementClaimCalculator.normalizeText(null));
        assertEquals("公司", ReimbursementClaimCalculator.normalizeText("  公司 "));
        assertEquals("", ReimbursementClaimCalculator.normalizeText("  "));
    }

    @Test
    public void claimAndSummaryOverloadsAgree() {
        ReimbursementClaim claim = new ReimbursementClaim();
        claim.submittedAt = 500L;
        claim.archived = false;

        ReimbursementClaimSummary summary = new ReimbursementClaimSummary();
        summary.submittedAt = 500L;
        summary.itemCount = 2;
        summary.reimbursedAmount = 10.0;
        summary.remainingAmount = 30.0;
        summary.archived = false;

        assertEquals(ReimbursementClaimCalculator.STATUS_PARTIAL,
                ReimbursementClaimCalculator.statusOf(claim, summary));
        assertEquals(ReimbursementClaimCalculator.STATUS_PARTIAL,
                ReimbursementClaimCalculator.statusOf(claim, 2, 10.0, 30.0));
        assertEquals(ReimbursementClaimCalculator.STATUS_PARTIAL,
                ReimbursementClaimCalculator.statusOf(summary));
        assertEquals(ReimbursementClaimCalculator.STATUS_DRAFT,
                ReimbursementClaimCalculator.statusOf((ReimbursementClaim) null, 1, 0.0, 0.0));
        assertEquals(ReimbursementClaimCalculator.STATUS_DRAFT,
                ReimbursementClaimCalculator.statusOf((ReimbursementClaimSummary) null));

        summary.archived = true;
        assertEquals(ReimbursementClaimCalculator.STATUS_ARCHIVED,
                ReimbursementClaimCalculator.statusOf(summary));
        claim.archived = true;
        assertEquals(ReimbursementClaimCalculator.STATUS_ARCHIVED,
                ReimbursementClaimCalculator.statusOf(claim, summary));
    }

    @Test
    public void settlementAndReimbursementToleranceHelpers() {
        assertTrue(ReimbursementClaimCalculator.isSettledAmount(0.005));
        assertTrue(ReimbursementClaimCalculator.isSettledAmount(-0.01));
        assertFalse(ReimbursementClaimCalculator.isSettledAmount(0.0051));
        assertTrue(ReimbursementClaimCalculator.hasReimbursement(0.0051));
        assertFalse(ReimbursementClaimCalculator.hasReimbursement(0.005));
        assertFalse(ReimbursementClaimCalculator.hasReimbursement(0.0));
    }

    @Test
    public void contributionsMirrorSummarySql() {
        assertEquals(0.0, ReimbursementClaimCalculator.reimbursedContribution(null), 0.0);
        assertEquals(0.0, ReimbursementClaimCalculator.remainingContribution(null), 0.0);

        Transaction normal = tx(100.0, 30.0);
        assertEquals(30.0, ReimbursementClaimCalculator.reimbursedContribution(normal), 0.0);
        assertEquals(70.0, ReimbursementClaimCalculator.remainingContribution(normal), 0.0);

        Transaction negative = tx(100.0, -5.0);
        assertEquals(0.0, ReimbursementClaimCalculator.reimbursedContribution(negative), 0.0);
        assertEquals(100.0, ReimbursementClaimCalculator.remainingContribution(negative), 0.0);

        Transaction full = tx(100.0, 100.0);
        assertEquals(100.0, ReimbursementClaimCalculator.reimbursedContribution(full), 0.0);
        assertEquals(0.0, ReimbursementClaimCalculator.remainingContribution(full), 0.0);

        Transaction over = tx(100.0, 120.0);
        assertEquals(100.0, ReimbursementClaimCalculator.reimbursedContribution(over), 0.0);
        assertEquals(0.0, ReimbursementClaimCalculator.remainingContribution(over), 0.0);

        assertEquals(40.0, ReimbursementClaimCalculator.reimbursedContribution(tx(40.0, 40.0)), 0.0);
    }

    private static ReimbursementClaimItem boundItem(int claimId, int transactionId) {
        ReimbursementClaimItem item = new ReimbursementClaimItem();
        item.claimId = claimId;
        item.transactionId = transactionId;
        return item;
    }

    @Test
    public void addSkipReasonForMissingAndAlreadyGroupedBills() {
        Transaction valid = tx(100.0, 0.0);
        assertEquals("账单不存在",
                ReimbursementClaimCalculator.addSkipReason(null, null, 1, "¥"));
        assertEquals("已在本报销单中",
                ReimbursementClaimCalculator.addSkipReason(valid, boundItem(1, 1), 1, "¥"));
        assertEquals("已属于其他报销单",
                ReimbursementClaimCalculator.addSkipReason(valid, boundItem(2, 1), 1, "¥"));
    }

    @Test
    public void addSkipReasonRejectsNonExpenseUnsettledAndFullyReimbursed() {
        assertNull(ReimbursementClaimCalculator.addSkipReason(tx(100.0, 0.0), null, 1, "¥"));
        Transaction income = tx(100.0, 0.0);
        income.type = 1;
        assertEquals("仅支出账单可报销",
                ReimbursementClaimCalculator.addSkipReason(income, null, 1, "¥"));
        Transaction transfer = tx(100.0, 0.0);
        transfer.type = 2;
        assertEquals("仅支出账单可报销",
                ReimbursementClaimCalculator.addSkipReason(transfer, null, 1, "¥"));

        Transaction unsettled = tx(100.0, 0.0);
        unsettled.isSettled = false;
        assertEquals("账单尚未结算",
                ReimbursementClaimCalculator.addSkipReason(unsettled, null, 1, "¥"));

        assertEquals("剩余可报销金额不足",
                ReimbursementClaimCalculator.addSkipReason(tx(100.0, 100.0), null, 1, "¥"));
        // Remaining about 0.005 / 0.006 is above the 0.004 threshold and still addable.
        assertNull(ReimbursementClaimCalculator.addSkipReason(tx(100.0, 99.995), null, 1, "¥"));
        assertNull(ReimbursementClaimCalculator.addSkipReason(tx(100.0, 99.994), null, 1, "¥"));
        // Remaining about 0.003 is below the threshold and rejected.
        assertEquals("剩余可报销金额不足",
                ReimbursementClaimCalculator.addSkipReason(tx(100.0, 99.997), null, 1, "¥"));
    }

    @Test
    public void addSkipReasonEnforcesCurrencyWithYuanFallback() {
        Transaction blankSymbol = tx(50.0, 0.0);
        blankSymbol.currencySymbol = null;
        assertNull(ReimbursementClaimCalculator.addSkipReason(blankSymbol, null, 1, null));
        assertNull(ReimbursementClaimCalculator.addSkipReason(blankSymbol, null, 1, "  "));
        assertNull(ReimbursementClaimCalculator.addSkipReason(blankSymbol, null, 1, " ¥ "));

        Transaction usd = tx(50.0, 0.0);
        usd.currencySymbol = " $ ";
        assertEquals("币种与报销单不一致",
                ReimbursementClaimCalculator.addSkipReason(usd, null, 1, "¥"));
        assertNull(ReimbursementClaimCalculator.addSkipReason(usd, null, 1, "$"));
        assertEquals("币种与报销单不一致",
                ReimbursementClaimCalculator.addSkipReason(usd, null, 1, "USD"));
    }

    @Test
    public void fullyReimbursedButDoneBillWithRemainingIsAddable() {
        Transaction doneWithRemaining = tx(100.0, 30.0);
        doneWithRemaining.reimburseStatus = Transaction.REIMBURSE_DONE;
        assertNull(ReimbursementClaimCalculator.addSkipReason(doneWithRemaining, null, 1, "¥"));
    }
}
