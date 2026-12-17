package com.example.budgetapp.reimbursement;

import com.example.budgetapp.database.ReimbursementClaimAllocation;
import com.example.budgetapp.database.Transaction;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Pure integer-cent / BigDecimal math for whole-claim payouts and revocation.
 *
 * <p>Money is planned in integer cents (HALF_UP from the double fields stored on transactions) and
 * written back with BigDecimal arithmetic so repeated payouts / revocations do not accumulate
 * binary floating point drift. The manager persists the returned drafts in one Room transaction.</p>
 */
public final class ReimbursementPayoutCalculator {

    /** Tolerance used when deciding a bill is fully reimbursed / a residual is zero. */
    public static final BigDecimal FULL_TOLERANCE = new BigDecimal("0.005");

    public static final String REVOKE_MISMATCH_MESSAGE =
            "关联账单已被单笔撤销/修改，无法自动撤销本次整单到账";
    public static final String REVOKE_MISSING_ALLOCATIONS_MESSAGE =
            "到账记录缺少分摊明细，无法撤销";

    private ReimbursementPayoutCalculator() {
    }

    /** Asset types that can receive a reimbursement payout (asset / liability / lent). */
    public static boolean isSupportedAssetType(int assetType) {
        return assetType == 0 || assetType == 1 || assetType == 2;
    }

    /** Converts a yuan amount to integer cents with HALF_UP rounding. */
    public static long toCentsHalfUp(double yuan) {
        if (Double.isNaN(yuan) || Double.isInfinite(yuan)) {
            return 0L;
        }
        if (yuan == 0.0) {
            return 0L;
        }
        return BigDecimal.valueOf(yuan)
                .movePointRight(2)
                .setScale(0, RoundingMode.HALF_UP)
                .longValueExact();
    }

    public static double fromCents(long cents) {
        return BigDecimal.valueOf(cents, 2).doubleValue();
    }

    /** Remaining reimbursable amount of a bill in integer cents (never negative). */
    public static long remainingCents(double amount, double reimbursedAmount) {
        double remaining = Math.max(0.0, amount - Math.max(0.0, reimbursedAmount));
        return toCentsHalfUp(remaining);
    }

    public static long remainingCents(Transaction tx) {
        if (tx == null || tx.type != 0) {
            return 0L;
        }
        return remainingCents(tx.amount, tx.reimbursedAmount);
    }

    /**
     * Total distributable amount in cents: the sum of each linked bill's remaining amount rounded
     * HALF_UP to cents. Rounding per bill guarantees this equals the sum of per-bill allocations.
     */
    public static long totalDistributableCents(List<Transaction> txs) {
        long total = 0L;
        if (txs == null) {
            return 0L;
        }
        for (Transaction tx : txs) {
            total = Math.addExact(total, remainingCents(tx));
        }
        return total;
    }

    /**
     * Plans a FIFO allocation over linked bills ordered by date ASC, id ASC.
     *
     * @throws IllegalArgumentException when the requested amount is not positive or exceeds the
     *                                  total distributable amount
     */
    public static List<AllocationDraft> planFifo(List<Transaction> txs, long amountCents) {
        if (amountCents <= 0L) {
            throw new IllegalArgumentException("到账金额必须大于0");
        }
        List<Transaction> sorted = new ArrayList<>();
        if (txs != null) {
            for (Transaction tx : txs) {
                if (tx != null && tx.type == 0) {
                    sorted.add(tx);
                }
            }
        }
        sorted.sort(Comparator
                .comparingLong((Transaction tx) -> tx.date)
                .thenComparingInt(tx -> tx.id));

        long total = totalDistributableCents(sorted);
        if (amountCents > total) {
            throw new IllegalArgumentException("到账金额超过当前待收总额");
        }

        long left = amountCents;
        List<AllocationDraft> drafts = new ArrayList<>();
        for (Transaction tx : sorted) {
            if (left <= 0L) {
                break;
            }
            long remaining = remainingCents(tx);
            if (remaining <= 0L) {
                continue;
            }
            long delta = Math.min(remaining, left);
            BigDecimal base = BigDecimal.valueOf(Math.max(0.0, tx.reimbursedAmount));
            BigDecimal after = base.add(BigDecimal.valueOf(delta, 2));
            BigDecimal gap = BigDecimal.valueOf(tx.amount).subtract(after);
            boolean fullyReimbursed = gap.compareTo(FULL_TOLERANCE) <= 0;
            double newReimbursed = fullyReimbursed ? tx.amount : after.doubleValue();
            drafts.add(new AllocationDraft(tx.id, delta, newReimbursed, fullyReimbursed));
            left -= delta;
        }
        if (left != 0L) {
            throw new IllegalStateException("待收金额发生变化，请重试");
        }
        return drafts;
    }

    /**
     * Validates and plans the reversal of one payout.
     *
     * <p>Every allocation row is aggregated per bill (our own payouts always have one row per
     * bill, but aggregating also protects manually edited / legacy rows). Each referenced bill must
     * still exist and its current reimbursedAmount + epsilon must cover this payout's allocation;
     * otherwise the whole batch is rejected without touching anything. Deductions use BigDecimal
     * and never go below zero. A bill is only marked "cleared" (amount -> 0) when the remainder is
     * within 0.005; any larger remainder stays partially reimbursed in PENDING state.</p>
     */
    public static ReversalPlan planReversal(List<ReimbursementClaimAllocation> allocations,
                                            Map<Integer, Transaction> transactionsById) {
        if (allocations == null || allocations.isEmpty()) {
            return ReversalPlan.failure(REVOKE_MISSING_ALLOCATIONS_MESSAGE);
        }
        Map<Integer, Long> allocatedByTx = new LinkedHashMap<>();
        for (ReimbursementClaimAllocation allocation : allocations) {
            if (allocation == null || allocation.amountCents <= 0L) {
                return ReversalPlan.failure(REVOKE_MISMATCH_MESSAGE);
            }
            long previous = allocatedByTx.getOrDefault(allocation.transactionId, 0L);
            allocatedByTx.put(allocation.transactionId,
                    Math.addExact(previous, allocation.amountCents));
        }

        List<ReversalLine> lines = new ArrayList<>();
        for (Map.Entry<Integer, Long> entry : allocatedByTx.entrySet()) {
            Transaction tx = transactionsById == null ? null : transactionsById.get(entry.getKey());
            if (tx == null) {
                return ReversalPlan.failure(REVOKE_MISMATCH_MESSAGE);
            }
            BigDecimal reimbursed = BigDecimal.valueOf(Math.max(0.0, tx.reimbursedAmount));
            BigDecimal allocated = BigDecimal.valueOf(entry.getValue(), 2);
            if (reimbursed.add(FULL_TOLERANCE).compareTo(allocated) < 0) {
                return ReversalPlan.failure(REVOKE_MISMATCH_MESSAGE);
            }
            BigDecimal after = reimbursed.subtract(allocated);
            if (after.signum() < 0) {
                after = BigDecimal.ZERO;
            }
            boolean cleared = after.compareTo(FULL_TOLERANCE) <= 0;
            double newReimbursed = cleared ? 0.0 : after.doubleValue();
            lines.add(new ReversalLine(entry.getKey(), entry.getValue(), newReimbursed, cleared));
        }
        return ReversalPlan.success(lines);
    }

    /**
     * Mirrors FinanceViewModel.applyReimbursement for the receiving payout:
     * type 0 += amount, type 1/2 -= amount (floored at 0), type 3/4 untouched.
     */
    public static double assetBalanceAfterReceive(int assetType, double currentBalance,
                                                  long amountCents) {
        BigDecimal balance = BigDecimal.valueOf(currentBalance);
        BigDecimal amount = BigDecimal.valueOf(amountCents, 2);
        if (assetType == 0) {
            return balance.add(amount).doubleValue();
        }
        if (assetType == 1 || assetType == 2) {
            BigDecimal after = balance.subtract(amount);
            if (after.signum() < 0) {
                after = BigDecimal.ZERO;
            }
            return after.doubleValue();
        }
        return currentBalance;
    }

    /**
     * Mirrors FinanceViewModel.revokeReimbursement: type 0 -= payout amount (negative balances are
     * allowed, like the legacy single-bill revoke), type 1/2 += payout amount, type 3/4 untouched.
     */
    public static double assetBalanceAfterRevoke(int assetType, double currentBalance,
                                                 long payoutAmountCents) {
        BigDecimal balance = BigDecimal.valueOf(currentBalance);
        BigDecimal amount = BigDecimal.valueOf(payoutAmountCents, 2);
        if (assetType == 0) {
            return balance.subtract(amount).doubleValue();
        }
        if (assetType == 1 || assetType == 2) {
            return balance.add(amount).doubleValue();
        }
        return currentBalance;
    }

    /** One planned FIFO allocation to a bill. */
    public static final class AllocationDraft {
        public final int transactionId;
        public final long deltaCents;
        public final double newReimbursedAmount;
        public final boolean fullyReimbursed;

        private AllocationDraft(int transactionId, long deltaCents,
                                double newReimbursedAmount, boolean fullyReimbursed) {
            this.transactionId = transactionId;
            this.deltaCents = deltaCents;
            this.newReimbursedAmount = newReimbursedAmount;
            this.fullyReimbursed = fullyReimbursed;
        }
    }

    /** One bill's planned deduction when a payout is revoked. */
    public static final class ReversalLine {
        public final int transactionId;
        public final long allocatedCents;
        public final double newReimbursedAmount;
        /** True when the remainder is within 0.005 and the bill should be reset to zero. */
        public final boolean cleared;

        private ReversalLine(int transactionId, long allocatedCents,
                             double newReimbursedAmount, boolean cleared) {
            this.transactionId = transactionId;
            this.allocatedCents = allocatedCents;
            this.newReimbursedAmount = newReimbursedAmount;
            this.cleared = cleared;
        }
    }

    /** Result of validating + planning a payout reversal. */
    public static final class ReversalPlan {
        public final boolean ok;
        public final String error;
        public final List<ReversalLine> lines;

        private ReversalPlan(boolean ok, String error, List<ReversalLine> lines) {
            this.ok = ok;
            this.error = error;
            this.lines = lines;
        }

        static ReversalPlan failure(String error) {
            return new ReversalPlan(false, error, Collections.emptyList());
        }

        static ReversalPlan success(List<ReversalLine> lines) {
            return new ReversalPlan(true, "", Collections.unmodifiableList(new ArrayList<>(lines)));
        }
    }
}
