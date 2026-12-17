package com.example.budgetapp.reimbursement;

import com.example.budgetapp.database.ReimbursementClaim;
import com.example.budgetapp.database.ReimbursementClaimItem;
import com.example.budgetapp.database.ReimbursementClaimSummary;
import com.example.budgetapp.database.Transaction;

/**
 * Pure rules for reimbursement claims: status, labels, text/currency normalization and the
 * per-bill contributions used by the SQL summary projection. No Android or Room types are touched
 * here, so every rule is directly testable on the JVM.
 */
public final class ReimbursementClaimCalculator {

    public static final double SETTLE_EPSILON = 0.005;
    public static final double REIMBURSABLE_EPSILON = 0.004;
    public static final String DEFAULT_CURRENCY = "¥";
    public static final int MAX_TITLE_CODE_POINTS = 30;

    public static final int STATUS_DRAFT = 0;
    public static final int STATUS_SUBMITTED = 1;
    public static final int STATUS_PARTIAL = 2;
    public static final int STATUS_SETTLED = 3;
    public static final int STATUS_ARCHIVED = 4;

    private ReimbursementClaimCalculator() {
    }

    /**
     * Priority: archived > settled (has items and nothing left) > partial > submitted > draft.
     */
    public static int statusOf(boolean archived, int itemCount, long submittedAt,
                               double reimbursedAmount, double remainingAmount) {
        if (archived) {
            return STATUS_ARCHIVED;
        }
        if (itemCount > 0 && remainingAmount <= SETTLE_EPSILON) {
            return STATUS_SETTLED;
        }
        if (submittedAt > 0L && reimbursedAmount > SETTLE_EPSILON) {
            return STATUS_PARTIAL;
        }
        if (submittedAt > 0L) {
            return STATUS_SUBMITTED;
        }
        return STATUS_DRAFT;
    }

    public static int statusOf(ReimbursementClaim claim, int itemCount,
                               double reimbursedAmount, double remainingAmount) {
        if (claim == null) {
            return STATUS_DRAFT;
        }
        return statusOf(claim.archived, itemCount, claim.submittedAt, reimbursedAmount, remainingAmount);
    }

    public static int statusOf(ReimbursementClaim claim, ReimbursementClaimSummary summary) {
        if (claim == null && summary == null) {
            return STATUS_DRAFT;
        }
        boolean archived = claim != null ? claim.archived : summary.archived;
        long submittedAt = claim != null ? claim.submittedAt : summary.submittedAt;
        int itemCount = summary != null ? summary.itemCount : 0;
        double reimbursed = summary != null ? summary.reimbursedAmount : 0.0;
        double remaining = summary != null ? summary.remainingAmount : 0.0;
        return statusOf(archived, itemCount, submittedAt, reimbursed, remaining);
    }

    public static int statusOf(ReimbursementClaimSummary summary) {
        if (summary == null) {
            return STATUS_DRAFT;
        }
        return statusOf(summary.archived, summary.itemCount, summary.submittedAt,
                summary.reimbursedAmount, summary.remainingAmount);
    }

    public static String labelFor(int status) {
        switch (status) {
            case STATUS_ARCHIVED:
                return "已归档";
            case STATUS_SETTLED:
                return "已结清";
            case STATUS_PARTIAL:
                return "部分到账";
            case STATUS_SUBMITTED:
                return "已提交";
            case STATUS_DRAFT:
                return "草稿";
            default:
                return "未知";
        }
    }

    /** Only draft / submitted / partially received claims accept new bills. */
    public static boolean canEditItems(int status) {
        return status == STATUS_DRAFT || status == STATUS_SUBMITTED || status == STATUS_PARTIAL;
    }

    public static boolean isSettledAmount(double remainingAmount) {
        return remainingAmount <= SETTLE_EPSILON;
    }

    public static boolean hasReimbursement(double reimbursedAmount) {
        return reimbursedAmount > SETTLE_EPSILON;
    }

    /**
     * @return null when the title is valid, otherwise a user-facing Chinese error message.
     * The 30-character limit counts Unicode code points (an emoji counts as one character).
     */
    public static String validateTitle(String rawTitle) {
        String title = rawTitle == null ? "" : rawTitle.trim();
        if (title.isEmpty()) {
            return "请输入报销单标题";
        }
        int length = title.codePointCount(0, title.length());
        if (length > MAX_TITLE_CODE_POINTS) {
            return "报销单标题不能超过" + MAX_TITLE_CODE_POINTS + "个字";
        }
        return null;
    }

    /** Null / blank currency symbols default to ¥, matching the legacy reimbursement screens. */
    public static String normalizeCurrency(String rawSymbol) {
        if (rawSymbol == null) {
            return DEFAULT_CURRENCY;
        }
        String trimmed = rawSymbol.trim();
        return trimmed.isEmpty() ? DEFAULT_CURRENCY : trimmed;
    }

    public static String normalizeText(String raw) {
        return raw == null ? "" : raw.trim();
    }

    /**
     * Mirrors the SQL "已到账" contribution of one transaction: negative values count as zero,
     * values above the bill amount are capped at the bill amount, missing bills contribute zero.
     */
    public static double reimbursedContribution(Transaction tx) {
        if (tx == null || tx.reimbursedAmount <= 0.0) {
            return 0.0;
        }
        if (tx.reimbursedAmount >= tx.amount) {
            return tx.amount;
        }
        return tx.reimbursedAmount;
    }

    /**
     * Mirrors the SQL "待收" contribution of one transaction.
     */
    public static double remainingContribution(Transaction tx) {
        if (tx == null) {
            return 0.0;
        }
        if (tx.reimbursedAmount >= tx.amount) {
            return 0.0;
        }
        return tx.amount - Math.max(0.0, tx.reimbursedAmount);
    }

    /**
     * Pure eligibility rule for adding one bill to a claim.
     *
     * @param tx                transaction re-read inside the transaction, may be null
     * @param existingItem      claim_items row currently bound to the transaction, if any
     * @param claimId           target claim id
     * @param claimCurrency     target claim currency symbol (nullable, defaults to ¥)
     * @return null when the bill may be added, otherwise the Chinese skip reason
     */
    public static String addSkipReason(Transaction tx, ReimbursementClaimItem existingItem,
                                       int claimId, String claimCurrency) {
        if (tx == null) {
            return "账单不存在";
        }
        if (existingItem != null) {
            return existingItem.claimId == claimId ? "已在本报销单中" : "已属于其他报销单";
        }
        if (tx.type != 0) {
            return "仅支出账单可报销";
        }
        if (!tx.isSettled) {
            return "账单尚未结算";
        }
        if (tx.getRemainingReimbursableAmount() <= REIMBURSABLE_EPSILON) {
            return "剩余可报销金额不足";
        }
        if (!normalizeCurrency(tx.currencySymbol).equals(normalizeCurrency(claimCurrency))) {
            return "币种与报销单不一致";
        }
        return null;
    }
}
