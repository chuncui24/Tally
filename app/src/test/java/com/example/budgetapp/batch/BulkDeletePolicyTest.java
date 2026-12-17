package com.example.budgetapp.batch;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import com.example.budgetapp.database.Transaction;

import org.junit.Test;

public class BulkDeletePolicyTest {

    private static Transaction tx(int type) {
        Transaction tx = new Transaction(1_700_000_000_000L, type, "测试", 100.0, "备注", "");
        tx.id = 1;
        return tx;
    }

    @Test
    public void simpleSettledExpenseAndIncomeAreEligible() {
        assertNull(BulkDeletePolicy.eligibilityReason(tx(0)));
        assertNull(BulkDeletePolicy.eligibilityReason(tx(1)));
        assertTrue(BulkDeletePolicy.isBasicEligible(tx(0)));
    }

    @Test
    public void missingUnsettledOrComplexTypesAreRejected() {
        assertEquals(BulkDeletePolicy.REASON_NOT_FOUND, BulkDeletePolicy.eligibilityReason(null));

        Transaction unsettled = tx(0);
        unsettled.isSettled = false;
        assertEquals(BulkDeletePolicy.REASON_UNSETTLED, BulkDeletePolicy.eligibilityReason(unsettled));

        assertEquals(BulkDeletePolicy.REASON_UNSUPPORTED_TYPE, BulkDeletePolicy.eligibilityReason(tx(2)));
        assertEquals(BulkDeletePolicy.REASON_UNSUPPORTED_TYPE, BulkDeletePolicy.eligibilityReason(tx(3)));
        assertEquals(BulkDeletePolicy.REASON_UNSUPPORTED_TYPE, BulkDeletePolicy.eligibilityReason(tx(4)));
        assertEquals(BulkDeletePolicy.REASON_UNSUPPORTED_TYPE, BulkDeletePolicy.eligibilityReason(tx(9)));
    }

    @Test
    public void completedReimbursementOrAnyOffsetIsRejected() {
        Transaction done = tx(0);
        done.reimburseStatus = Transaction.REIMBURSE_DONE;
        assertEquals(BulkDeletePolicy.REASON_REIMBURSE_DONE, BulkDeletePolicy.eligibilityReason(done));

        Transaction partial = tx(0);
        partial.reimburseStatus = Transaction.REIMBURSE_NONE;
        partial.reimbursedAmount = 0.005;
        assertEquals(BulkDeletePolicy.REASON_REIMBURSED, BulkDeletePolicy.eligibilityReason(partial));

        Transaction pendingWithOffset = tx(0);
        pendingWithOffset.reimburseStatus = Transaction.REIMBURSE_PENDING;
        pendingWithOffset.reimbursedAmount = 10.0;
        assertEquals(BulkDeletePolicy.REASON_REIMBURSED, BulkDeletePolicy.eligibilityReason(pendingWithOffset));

        Transaction unknownStatus = tx(0);
        unknownStatus.reimburseStatus = 99;
        assertEquals(BulkDeletePolicy.REASON_REIMBURSE_UNKNOWN, BulkDeletePolicy.eligibilityReason(unknownStatus));
    }

    @Test
    public void pendingWithNoOffsetAndThresholdBoundaryAreAllowed() {
        Transaction pending = tx(0);
        pending.reimburseStatus = Transaction.REIMBURSE_PENDING;
        pending.reimbursedAmount = 0.0;
        assertNull(BulkDeletePolicy.eligibilityReason(pending));

        Transaction atBoundary = tx(0);
        atBoundary.reimburseStatus = Transaction.REIMBURSE_NONE;
        atBoundary.reimbursedAmount = 0.004;
        assertNull(BulkDeletePolicy.eligibilityReason(atBoundary));

        Transaction negative = tx(0);
        negative.reimbursedAmount = -1.0;
        assertNull(BulkDeletePolicy.eligibilityReason(negative));
    }

    @Test
    public void recurringAndAmortizedBillsAreRejected() {
        Transaction recurring = tx(0);
        recurring.recurringRuleId = 3;
        assertEquals(BulkDeletePolicy.REASON_RECURRING, BulkDeletePolicy.eligibilityReason(recurring));

        Transaction amortized = tx(0);
        amortized.amortizeMonths = 2;
        assertEquals(BulkDeletePolicy.REASON_AMORTIZED, BulkDeletePolicy.eligibilityReason(amortized));

        Transaction notAmortized = tx(0);
        notAmortized.amortizeMonths = 1;
        assertNull(BulkDeletePolicy.eligibilityReason(notAmortized));

        Transaction incomeWithOddAmortizeField = tx(1);
        incomeWithOddAmortizeField.amortizeMonths = 12;
        assertNull(BulkDeletePolicy.eligibilityReason(incomeWithOddAmortizeField));
    }

    @Test
    public void policyDoesNotMutateTransaction() {
        Transaction tx = tx(0);
        tx.reimbursedAmount = 18.0;
        int statusBefore = tx.reimburseStatus;
        boolean settledBefore = tx.isSettled;
        assertEquals(BulkDeletePolicy.REASON_REIMBURSED, BulkDeletePolicy.eligibilityReason(tx));
        assertEquals(statusBefore, tx.reimburseStatus);
        assertEquals(settledBefore, tx.isSettled);
        assertEquals(18.0, tx.reimbursedAmount, 0.0);
        assertTrue(tx.isSettled);
    }
}
