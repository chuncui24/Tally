package com.example.budgetapp.reimbursement;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import com.example.budgetapp.database.ReimbursementClaimAllocation;
import com.example.budgetapp.database.Transaction;
import com.example.budgetapp.reimbursement.ReimbursementPayoutCalculator.AllocationDraft;
import com.example.budgetapp.reimbursement.ReimbursementPayoutCalculator.ReversalLine;
import com.example.budgetapp.reimbursement.ReimbursementPayoutCalculator.ReversalPlan;

import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Pure JVM tests for FIFO payout planning, reversal validation and asset mirror math. */
public class ReimbursementPayoutCalculatorTest {

    private static final double EPS = 1e-9;

    private static Transaction expense(int id, long date, double amount, double reimbursed) {
        Transaction tx = new Transaction();
        tx.id = id;
        tx.date = date;
        tx.type = 0;
        tx.amount = amount;
        tx.reimbursedAmount = reimbursed;
        tx.isSettled = true;
        return tx;
    }

    private static ReimbursementClaimAllocation allocation(long payoutId, int txId, long cents) {
        ReimbursementClaimAllocation allocation = new ReimbursementClaimAllocation();
        allocation.payoutId = payoutId;
        allocation.transactionId = txId;
        allocation.amountCents = cents;
        return allocation;
    }

    private static Map<Integer, Transaction> mapOf(Transaction... txs) {
        Map<Integer, Transaction> map = new HashMap<>();
        for (Transaction tx : txs) {
            map.put(tx.id, tx);
        }
        return map;
    }

    private static ReversalLine lineFor(ReversalPlan plan, int transactionId) {
        for (ReversalLine line : plan.lines) {
            if (line.transactionId == transactionId) {
                return line;
            }
        }
        throw new AssertionError("missing reversal line for transaction " + transactionId);
    }

    // ---------------------------------------------------------------------------------------------
    // cents conversion & totals
    // ---------------------------------------------------------------------------------------------

    @Test
    public void yuanToCentsRoundsHalfUp() {
        assertEquals(100L, ReimbursementPayoutCalculator.toCentsHalfUp(1.0));
        assertEquals(1L, ReimbursementPayoutCalculator.toCentsHalfUp(0.005));
        assertEquals(0L, ReimbursementPayoutCalculator.toCentsHalfUp(0.004));
        assertEquals(101L, ReimbursementPayoutCalculator.toCentsHalfUp(1.005));
        assertEquals(100L, ReimbursementPayoutCalculator.toCentsHalfUp(1.004));
        assertEquals(1235L, ReimbursementPayoutCalculator.toCentsHalfUp(12.345));
        assertEquals(1234L, ReimbursementPayoutCalculator.toCentsHalfUp(12.344));
        assertEquals(30L, ReimbursementPayoutCalculator.toCentsHalfUp(0.1 + 0.2));
        assertEquals(0L, ReimbursementPayoutCalculator.toCentsHalfUp(0.0));
        assertEquals(0L, ReimbursementPayoutCalculator.toCentsHalfUp(Double.NaN));
        assertEquals(0L, ReimbursementPayoutCalculator.toCentsHalfUp(Double.POSITIVE_INFINITY));
        assertEquals(12.34, ReimbursementPayoutCalculator.fromCents(1234L), 0.0);
    }

    @Test
    public void remainingCentsNeverNegativeAndIgnoresNonExpense() {
        assertEquals(7000L, ReimbursementPayoutCalculator.remainingCents(100.0, 30.0));
        assertEquals(10000L, ReimbursementPayoutCalculator.remainingCents(100.0, -5.0));
        assertEquals(0L, ReimbursementPayoutCalculator.remainingCents(100.0, 100.0));
        assertEquals(0L, ReimbursementPayoutCalculator.remainingCents(100.0, 150.0));
        assertEquals(0L, ReimbursementPayoutCalculator.remainingCents(-10.0, 0.0));
        // 10.005 yuan = 1000.5 cents -> 1001 cents HALF_UP.
        assertEquals(1001L, ReimbursementPayoutCalculator.remainingCents(10.005, 0.0));

        Transaction income = expense(1, 1L, 100.0, 0.0);
        income.type = 1;
        assertEquals(0L, ReimbursementPayoutCalculator.remainingCents(income));
        assertEquals(0L, ReimbursementPayoutCalculator.remainingCents((Transaction) null));
    }

    @Test
    public void totalDistributableSumsPerBillRoundedRemainders() {
        Transaction full = expense(4, 1L, 20.0, 20.0);
        Transaction income = expense(5, 1L, 100.0, 0.0);
        income.type = 1;
        List<Transaction> txs = Arrays.asList(
                expense(1, 100L, 100.0, 30.0),   // 7000
                expense(2, 200L, 40.0, 0.0),     // 4000
                expense(3, 300L, 30.0, 10.0),    // 2000
                full,                            // 0
                income,                          // 0 (not expense)
                null                            // 0
        );
        assertEquals(13000L, ReimbursementPayoutCalculator.totalDistributableCents(txs));
        assertEquals(0L, ReimbursementPayoutCalculator.totalDistributableCents(null));
        assertEquals(0L, ReimbursementPayoutCalculator.totalDistributableCents(
                Collections.<Transaction>emptyList()));
    }

    // ---------------------------------------------------------------------------------------------
    // FIFO payout planning
    // ---------------------------------------------------------------------------------------------

    @Test
    public void fifoSortsByDateThenIdAndPartiallyAllocatesLastBill() {
        Transaction a = expense(5, 100L, 100.0, 30.0); // 70 remaining, 3rd by (date,id)
        Transaction b = expense(9, 50L, 40.0, 0.0);    // 40 remaining, 1st
        Transaction c = expense(2, 100L, 20.0, 0.0);   // 20 remaining, 2nd (same date as A, smaller id)
        List<Transaction> txs = Arrays.asList(a, c, b);

        List<AllocationDraft> drafts = ReimbursementPayoutCalculator.planFifo(txs, 8000L);
        assertEquals(3, drafts.size());
        assertEquals(9, drafts.get(0).transactionId);
        assertEquals(4000L, drafts.get(0).deltaCents);
        assertEquals(40.0, drafts.get(0).newReimbursedAmount, 0.0);
        assertTrue(drafts.get(0).fullyReimbursed);

        assertEquals(2, drafts.get(1).transactionId);
        assertEquals(2000L, drafts.get(1).deltaCents);
        assertEquals(20.0, drafts.get(1).newReimbursedAmount, 0.0);
        assertTrue(drafts.get(1).fullyReimbursed);

        assertEquals(5, drafts.get(2).transactionId);
        assertEquals(2000L, drafts.get(2).deltaCents);
        assertEquals(50.0, drafts.get(2).newReimbursedAmount, 0.0);
        assertFalse(drafts.get(2).fullyReimbursed);

        // Pure planning: input transactions were not mutated.
        assertEquals(30.0, a.reimbursedAmount, 0.0);
        assertEquals(0.0, b.reimbursedAmount, 0.0);
        assertEquals(0.0, c.reimbursedAmount, 0.0);
    }

    @Test
    public void fifoWithFullAmountSnapsEveryBillToExactAmount() {
        Transaction a = expense(5, 100L, 100.0, 30.0);
        Transaction b = expense(9, 50L, 40.0, 0.0);
        Transaction c = expense(2, 100L, 20.0, 0.0);

        List<AllocationDraft> drafts =
                ReimbursementPayoutCalculator.planFifo(Arrays.asList(a, b, c), 13000L);
        assertEquals(3, drafts.size());
        assertEquals(4000L, drafts.get(0).deltaCents);
        assertEquals(2000L, drafts.get(1).deltaCents);
        assertEquals(7000L, drafts.get(2).deltaCents);
        assertEquals(100.0, drafts.get(2).newReimbursedAmount, 0.0);
        assertTrue(drafts.get(2).fullyReimbursed);
        for (AllocationDraft draft : drafts) {
            assertTrue(draft.fullyReimbursed);
        }
    }

    @Test
    public void fifoSkipsBillsWithNothingLeftAndUsesBigDecimalForDriftFreeSums() {
        Transaction done = expense(1, 10L, 50.0, 50.0);
        Transaction over = expense(2, 20L, 50.0, 60.0);
        Transaction tenCents = expense(3, 30L, 1.0, 0.1); // 0.90 remaining
        List<AllocationDraft> drafts = ReimbursementPayoutCalculator.planFifo(
                Arrays.asList(done, over, tenCents), 20L);
        assertEquals(1, drafts.size());
        assertEquals(3, drafts.get(0).transactionId);
        assertEquals(20L, drafts.get(0).deltaCents);
        assertEquals(0.3, drafts.get(0).newReimbursedAmount, 0.0);
        assertFalse(drafts.get(0).fullyReimbursed);
    }

    @Test
    public void fifoSnapsToFullWhenRoundedCentsLeaveAtMostHalfCentTolerance() {
        // 0.014 yuan remaining rounds to 1 cent; adding 0.01 leaves 0.004 <= 0.005 -> full.
        Transaction tiny = expense(1, 10L, 0.014, 0.0);
        assertEquals(1L, ReimbursementPayoutCalculator.remainingCents(tiny));
        List<AllocationDraft> drafts =
                ReimbursementPayoutCalculator.planFifo(Collections.singletonList(tiny), 1L);
        assertEquals(1, drafts.size());
        assertEquals(1L, drafts.get(0).deltaCents);
        assertEquals(0.014, drafts.get(0).newReimbursedAmount, 0.0);
        assertTrue(drafts.get(0).fullyReimbursed);

        // 99.994 + 0.01 = 100.004, gap 0.004 within tolerance -> snap to bill amount.
        Transaction nearFull = expense(2, 20L, 100.0, 99.994);
        drafts = ReimbursementPayoutCalculator.planFifo(Collections.singletonList(nearFull), 1L);
        assertEquals(1, drafts.size());
        assertEquals(100.0, drafts.get(0).newReimbursedAmount, 0.0);
        assertTrue(drafts.get(0).fullyReimbursed);
    }

    @Test
    public void fifoRejectsNonPositiveAndOverdrawWithoutPartialPlan() {
        List<Transaction> txs = Collections.singletonList(expense(1, 10L, 10.0, 0.0));
        for (long bad : new long[]{0L, -1L, -100L}) {
            try {
                ReimbursementPayoutCalculator.planFifo(txs, bad);
                fail("expected IllegalArgumentException for amount " + bad);
            } catch (IllegalArgumentException expected) {
                assertEquals("到账金额必须大于0", expected.getMessage());
            }
        }
        try {
            ReimbursementPayoutCalculator.planFifo(txs, 1001L);
            fail("expected IllegalArgumentException for overdraw");
        } catch (IllegalArgumentException expected) {
            assertEquals("到账金额超过当前待收总额", expected.getMessage());
        }
        // No transactions at all cannot receive money.
        try {
            ReimbursementPayoutCalculator.planFifo(Collections.<Transaction>emptyList(), 1L);
            fail("expected IllegalArgumentException for empty claim");
        } catch (IllegalArgumentException expected) {
            assertEquals("到账金额超过当前待收总额", expected.getMessage());
        }
    }

    // ---------------------------------------------------------------------------------------------
    // Reversal planning
    // ---------------------------------------------------------------------------------------------

    @Test
    public void reversalDeductsExactAllocationsAndLeavesResidualReimbursement() {
        Transaction a = expense(1, 10L, 100.0, 100.0);
        Transaction b = expense(2, 20L, 40.0, 40.0);
        Transaction c = expense(3, 30L, 50.0, 15.0);
        List<ReimbursementClaimAllocation> allocations = Arrays.asList(
                allocation(7L, 1, 7000L), allocation(7L, 2, 4000L), allocation(7L, 3, 1000L));

        ReversalPlan plan = ReimbursementPayoutCalculator.planReversal(
                allocations, mapOf(a, b, c));
        assertTrue(plan.ok);
        assertEquals("", plan.error);
        assertEquals(3, plan.lines.size());

        ReversalLine lineA = lineFor(plan, 1);
        assertEquals(7000L, lineA.allocatedCents);
        assertEquals(30.0, lineA.newReimbursedAmount, 0.0);
        assertFalse(lineA.cleared); // keeps 30.0 as remaining receipt, not cleared

        ReversalLine lineB = lineFor(plan, 2);
        assertEquals(0.0, lineB.newReimbursedAmount, 0.0);
        assertTrue(lineB.cleared);

        ReversalLine lineC = lineFor(plan, 3);
        assertEquals(5.0, lineC.newReimbursedAmount, 0.0);
        assertFalse(lineC.cleared);

        // Pure planning leaves the source transactions untouched; manager applies the lines.
        assertEquals(100.0, a.reimbursedAmount, 0.0);
        assertEquals(40.0, b.reimbursedAmount, 0.0);
        assertEquals(15.0, c.reimbursedAmount, 0.0);
    }

    @Test
    public void reversalUsesBigDecimalForDriftFreeSubtraction() {
        Transaction tx = expense(1, 10L, 1.0, 0.3);
        ReversalPlan plan = ReimbursementPayoutCalculator.planReversal(
                Collections.singletonList(allocation(1L, 1, 10L)), mapOf(tx));
        assertTrue(plan.ok);
        assertEquals(0.2, plan.lines.get(0).newReimbursedAmount, 0.0);
        assertFalse(plan.lines.get(0).cleared);
    }

    @Test
    public void reversalClearsOnlyWhenRemainderIsWithinTolerance() {
        // 10.005 - 10.00 = 0.005 -> cleared, reset to 0.
        Transaction atBoundary = expense(1, 10L, 100.0, 10.005);
        ReversalPlan plan = ReimbursementPayoutCalculator.planReversal(
                Collections.singletonList(allocation(1L, 1, 1000L)), mapOf(atBoundary));
        assertTrue(plan.ok);
        assertTrue(plan.lines.get(0).cleared);
        assertEquals(0.0, plan.lines.get(0).newReimbursedAmount, 0.0);

        // 10.006 - 10.00 = 0.006 -> NOT cleared; stays pending with a small positive amount.
        Transaction aboveBoundary = expense(2, 10L, 100.0, 10.006);
        plan = ReimbursementPayoutCalculator.planReversal(
                Collections.singletonList(allocation(1L, 2, 1000L)), mapOf(aboveBoundary));
        assertTrue(plan.ok);
        assertFalse(plan.lines.get(0).cleared);
        assertEquals(0.006, plan.lines.get(0).newReimbursedAmount, 1e-12);
    }

    @Test
    public void reversalAcceptsTinyFloatResidualAndClampsAtZero() {
        // 9.996 + epsilon(0.005) >= 10.00 passes; subtraction is clamped to zero.
        Transaction tx = expense(1, 10L, 100.0, 9.996);
        ReversalPlan plan = ReimbursementPayoutCalculator.planReversal(
                Collections.singletonList(allocation(1L, 1, 1000L)), mapOf(tx));
        assertTrue(plan.ok);
        assertTrue(plan.lines.get(0).cleared);
        assertEquals(0.0, plan.lines.get(0).newReimbursedAmount, 0.0);
    }

    @Test
    public void reversalFailsForMissingOrUnderfundedBillWithExactMessage() {
        // Missing bill.
        ReversalPlan missing = ReimbursementPayoutCalculator.planReversal(
                Collections.singletonList(allocation(1L, 99, 1000L)), mapOf(expense(1, 10L, 100.0, 100.0)));
        assertFalse(missing.ok);
        assertEquals(ReimbursementPayoutCalculator.REVOKE_MISMATCH_MESSAGE, missing.error);
        assertTrue(missing.lines.isEmpty());

        // Bill was fully revoked by the single-bill screen: reimbursed 0, allocation 1.00.
        ReversalPlan singleRevoked = ReimbursementPayoutCalculator.planReversal(
                Collections.singletonList(allocation(1L, 1, 100L)), mapOf(expense(1, 10L, 100.0, 0.0)));
        assertFalse(singleRevoked.ok);
        assertEquals("关联账单已被单笔撤销/修改，无法自动撤销本次整单到账", singleRevoked.error);

        // Bill was reduced below our allocation: 9.99 + 0.005 < 10.00.
        ReversalPlan modified = ReimbursementPayoutCalculator.planReversal(
                Collections.singletonList(allocation(1L, 1, 1000L)), mapOf(expense(1, 10L, 100.0, 9.99)));
        assertFalse(modified.ok);
        assertEquals(ReimbursementPayoutCalculator.REVOKE_MISMATCH_MESSAGE, modified.error);

        // A failing bill poisons the whole batch, even if an earlier bill would be valid.
        ReversalPlan batch = ReimbursementPayoutCalculator.planReversal(
                Arrays.asList(allocation(1L, 1, 1000L), allocation(1L, 2, 1000L)),
                mapOf(expense(1, 10L, 100.0, 100.0), expense(2, 20L, 100.0, 0.0)));
        assertFalse(batch.ok);
        assertEquals(ReimbursementPayoutCalculator.REVOKE_MISMATCH_MESSAGE, batch.error);
    }

    @Test
    public void reversalAggregatesDuplicateRowsPerBillBeforeValidation() {
        // 4.00 + 5.00 = 9.00 <= 10.00: one line deducting 9.00, leaving 1.00.
        Transaction okTx = expense(1, 10L, 100.0, 10.0);
        ReversalPlan okPlan = ReimbursementPayoutCalculator.planReversal(
                Arrays.asList(allocation(1L, 1, 400L), allocation(1L, 1, 500L)), mapOf(okTx));
        assertTrue(okPlan.ok);
        assertEquals(1, okPlan.lines.size());
        assertEquals(900L, okPlan.lines.get(0).allocatedCents);
        assertEquals(1.0, okPlan.lines.get(0).newReimbursedAmount, 0.0);

        // 6.00 + 5.00 = 11.00 > 10.00: fails even though each row alone fits.
        Transaction badTx = expense(1, 10L, 100.0, 10.0);
        ReversalPlan badPlan = ReimbursementPayoutCalculator.planReversal(
                Arrays.asList(allocation(1L, 1, 600L), allocation(1L, 1, 500L)), mapOf(badTx));
        assertFalse(badPlan.ok);
        assertEquals(ReimbursementPayoutCalculator.REVOKE_MISMATCH_MESSAGE, badPlan.error);
    }

    @Test
    public void reversalRejectsMissingOrNonPositiveAllocations() {
        Map<Integer, Transaction> txs = mapOf(expense(1, 10L, 100.0, 100.0));
        ReversalPlan empty = ReimbursementPayoutCalculator.planReversal(
                Collections.<ReimbursementClaimAllocation>emptyList(), txs);
        assertFalse(empty.ok);
        assertEquals("到账记录缺少分摊明细，无法撤销", empty.error);

        ReversalPlan nullList = ReimbursementPayoutCalculator.planReversal(null, txs);
        assertFalse(nullList.ok);
        assertEquals("到账记录缺少分摊明细，无法撤销", nullList.error);

        List<ReimbursementClaimAllocation> withNull = new ArrayList<>();
        withNull.add(allocation(1L, 1, 100L));
        withNull.add(null);
        ReversalPlan nullRow = ReimbursementPayoutCalculator.planReversal(withNull, txs);
        assertFalse(nullRow.ok);
        assertEquals(ReimbursementPayoutCalculator.REVOKE_MISMATCH_MESSAGE, nullRow.error);

        ReversalPlan zero = ReimbursementPayoutCalculator.planReversal(
                Collections.singletonList(allocation(1L, 1, 0L)), txs);
        assertFalse(zero.ok);
        assertEquals(ReimbursementPayoutCalculator.REVOKE_MISMATCH_MESSAGE, zero.error);
    }

    // ---------------------------------------------------------------------------------------------
    // Asset mirror rules
    // ---------------------------------------------------------------------------------------------

    @Test
    public void assetTypeSupport() {
        assertTrue(ReimbursementPayoutCalculator.isSupportedAssetType(0));
        assertTrue(ReimbursementPayoutCalculator.isSupportedAssetType(1));
        assertTrue(ReimbursementPayoutCalculator.isSupportedAssetType(2));
        assertFalse(ReimbursementPayoutCalculator.isSupportedAssetType(3));
        assertFalse(ReimbursementPayoutCalculator.isSupportedAssetType(4));
        assertFalse(ReimbursementPayoutCalculator.isSupportedAssetType(-1));
    }

    @Test
    public void receiveIncreasesAssetDecreasesLiabilityWithFloorAndIgnoresOtherTypes() {
        assertEquals(112.34, ReimbursementPayoutCalculator.assetBalanceAfterReceive(0, 100.0, 1234L), EPS);
        assertEquals(0.0, ReimbursementPayoutCalculator.assetBalanceAfterReceive(1, 5.0, 800L), 0.0);
        assertEquals(14.45, ReimbursementPayoutCalculator.assetBalanceAfterReceive(2, 20.0, 555L), EPS);
        assertEquals(2.0, ReimbursementPayoutCalculator.assetBalanceAfterReceive(1, 3.0, 100L), 0.0);
        assertEquals(7.77, ReimbursementPayoutCalculator.assetBalanceAfterReceive(3, 7.77, 800L), 0.0);
        assertEquals(8.88, ReimbursementPayoutCalculator.assetBalanceAfterReceive(4, 8.88, 800L), 0.0);
    }

    @Test
    public void revokeSubtractsFromAssetAllowsNegativeAndRestoresLiabilityAndLent() {
        assertEquals(-2.34, ReimbursementPayoutCalculator.assetBalanceAfterRevoke(0, 10.0, 1234L), EPS);
        assertEquals(12.34, ReimbursementPayoutCalculator.assetBalanceAfterRevoke(1, 0.0, 1234L), EPS);
        assertEquals(112.34, ReimbursementPayoutCalculator.assetBalanceAfterRevoke(2, 100.0, 1234L), EPS);
        assertEquals(7.77, ReimbursementPayoutCalculator.assetBalanceAfterRevoke(3, 7.77, 1234L), 0.0);
        assertEquals(8.88, ReimbursementPayoutCalculator.assetBalanceAfterRevoke(4, 8.88, 1234L), 0.0);
    }
}
