package com.example.budgetapp.reimbursement;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.example.budgetapp.BackupManager;
import com.example.budgetapp.database.AppDatabase;
import com.example.budgetapp.database.AssetAccount;
import com.example.budgetapp.database.AssetAccountDao;
import com.example.budgetapp.database.ReimbursementClaim;
import com.example.budgetapp.database.ReimbursementClaimAllocation;
import com.example.budgetapp.database.ReimbursementClaimDao;
import com.example.budgetapp.database.ReimbursementClaimItem;
import com.example.budgetapp.database.ReimbursementClaimPayout;
import com.example.budgetapp.database.Transaction;
import com.example.budgetapp.database.TransactionDao;
import com.example.budgetapp.reimbursement.ReimbursementPayoutCalculator.AllocationDraft;
import com.example.budgetapp.reimbursement.ReimbursementPayoutCalculator.ReversalLine;
import com.example.budgetapp.reimbursement.ReimbursementPayoutCalculator.ReversalPlan;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.Callable;

/**
 * Transactional coordinator for reimbursement claims (报销单): grouping expense bills, receiving
 * whole-claim payouts allocated FIFO across the linked bills, and revoking exactly one payout.
 *
 * <p>Threading: every database read / write runs on {@link AppDatabase#databaseWriteExecutor};
 * every mutation is one Room transaction that re-reads the claim, its items and affected bills.
 * Validation failures return before any write, and unexpected errors abort the Room transaction so
 * nothing is partially persisted. Callbacks are posted to the main looper via a {@link Handler}.
 * The manager never reads the database synchronously on the calling thread.</p>
 *
 * <p>The same operations are exposed both as instance methods (after {@link #getInstance(Context)})
 * and as static convenience overloads that take a Context as their first argument.</p>
 */
public final class ReimbursementClaimManager {

    private static final String TAG = "ReimbursementClaimManager";

    private static volatile ReimbursementClaimManager sInstance;

    private final Context appContext;
    private final Handler mainHandler;

    public interface Callback {
        void onResult(@NonNull Result result);
    }

    /** Background-loaded set of transaction ids that already belong to any claim. */
    public interface ClaimedIdsCallback {
        void onResult(@NonNull Set<Integer> transactionIds);
    }

    /**
     * Callback payload. {@code affectedCount} is the number of bills added / allocated / revoked
     * (or 1 for single-record mutations). For {@link #addTransactions}, {@code counts} maps each
     * skip reason to its count and {@code details} carries one line per skipped bill.
     */
    public static final class Result {
        public final boolean ok;
        public final String message;
        public final int affectedCount;
        public final int claimId;
        public final long payoutId;
        public final int addedCount;
        public final int skippedCount;
        public final Map<String, Integer> counts;
        public final List<String> details;

        private Result(boolean ok, String message, int affectedCount, int claimId, long payoutId,
                       int addedCount, int skippedCount, Map<String, Integer> counts,
                       List<String> details) {
            this.ok = ok;
            this.message = message == null ? "" : message;
            this.affectedCount = affectedCount;
            this.claimId = claimId;
            this.payoutId = payoutId;
            this.addedCount = addedCount;
            this.skippedCount = skippedCount;
            this.counts = Collections.unmodifiableMap(new LinkedHashMap<>(counts));
            this.details = Collections.unmodifiableList(new ArrayList<>(details));
        }

        private static Result failure(String message, int claimId) {
            return new Result(false, message, 0, claimId, 0L, 0, 0,
                    Collections.emptyMap(), Collections.emptyList());
        }

        private static Result failure(String message, int claimId, long payoutId) {
            return new Result(false, message, 0, claimId, payoutId, 0, 0,
                    Collections.emptyMap(), Collections.emptyList());
        }

        private static Result success(String message, int claimId) {
            return new Result(true, message, 1, claimId, 0L, 0, 0,
                    Collections.emptyMap(), Collections.emptyList());
        }

        private static Result payoutSuccess(String message, int claimId, long payoutId,
                                            int allocatedBills) {
            return new Result(true, message, allocatedBills, claimId, payoutId, 0, 0,
                    Collections.emptyMap(), Collections.emptyList());
        }

        private static Result revokedSuccess(String message, int claimId, long payoutId,
                                             int affectedBills) {
            return new Result(true, message, affectedBills, claimId, payoutId, 0, 0,
                    Collections.emptyMap(), Collections.emptyList());
        }

        private static Result addSuccess(String message, int claimId, int added, int skipped,
                                         Map<String, Integer> counts, List<String> details) {
            return new Result(true, message, added, claimId, 0L, added, skipped, counts, details);
        }

        private static Result addFailure(String message, int claimId, int skipped,
                                         Map<String, Integer> counts, List<String> details) {
            return new Result(false, message, 0, claimId, 0L, 0, skipped, counts, details);
        }
    }

    private ReimbursementClaimManager(@NonNull Context context) {
        Context application = context.getApplicationContext();
        this.appContext = application != null ? application : context;
        this.mainHandler = new Handler(Looper.getMainLooper());
    }

    @NonNull
    public static ReimbursementClaimManager getInstance(@NonNull Context context) {
        ReimbursementClaimManager local = sInstance;
        if (local == null) {
            synchronized (ReimbursementClaimManager.class) {
                local = sInstance;
                if (local == null) {
                    local = new ReimbursementClaimManager(context);
                    sInstance = local;
                }
            }
        }
        return local;
    }

    // ---------------------------------------------------------------------------------------------
    // Static convenience overloads (Context first)
    // ---------------------------------------------------------------------------------------------

    public static void create(@NonNull Context context, String title, String payer,
                              String currencySymbol, String note, @Nullable Callback callback) {
        getInstance(context).create(title, payer, currencySymbol, note, callback);
    }

    public static void updateMetadata(@NonNull Context context, int claimId, String title,
                                      String payer, String currencySymbol, String note,
                                      @Nullable Callback callback) {
        getInstance(context).updateMetadata(claimId, title, payer, currencySymbol, note, callback);
    }

    public static void markSubmitted(@NonNull Context context, int claimId, long now,
                                     @Nullable Callback callback) {
        getInstance(context).markSubmitted(claimId, now, callback);
    }

    public static void archiveClaim(@NonNull Context context, int claimId,
                                    @Nullable Callback callback) {
        getInstance(context).archiveClaim(claimId, callback);
    }

    public static void addTransactions(@NonNull Context context, int claimId,
                                       int[] transactionIds, @Nullable Callback callback) {
        getInstance(context).addTransactions(claimId, transactionIds, callback);
    }

    public static void removeTransaction(@NonNull Context context, int claimId, int transactionId,
                                         @Nullable Callback callback) {
        getInstance(context).removeTransaction(claimId, transactionId, callback);
    }

    public static void receivePayout(@NonNull Context context, int claimId, long amountCents,
                                     int assetId, long receivedAt, String note,
                                     @Nullable Callback callback) {
        getInstance(context).receivePayout(claimId, amountCents, assetId, receivedAt, note, callback);
    }

    public static void revokePayout(@NonNull Context context, long payoutId,
                                    @Nullable Callback callback) {
        getInstance(context).revokePayout(payoutId, callback);
    }

    public static void loadClaimedTransactionIds(@NonNull Context context,
                                                 @Nullable ClaimedIdsCallback callback) {
        getInstance(context).loadClaimedTransactionIds(callback);
    }

    // ---------------------------------------------------------------------------------------------
    // Instance operations
    // ---------------------------------------------------------------------------------------------

    /**
     * Creates a draft claim. Title is required and limited to 30 Unicode characters; payer/note are
     * optional; currency defaults to ¥; submittedAt/settledAt start at 0 and archived is false.
     */
    public void create(String title, String payer, String currencySymbol, String note,
                       @Nullable final Callback callback) {
        final String cleanTitle = title == null ? "" : title.trim();
        String error = ReimbursementClaimCalculator.validateTitle(cleanTitle);
        if (error != null) {
            postResult(callback, Result.failure(error, 0));
            return;
        }
        final String finalPayer = ReimbursementClaimCalculator.normalizeText(payer);
        final String finalCurrency = ReimbursementClaimCalculator.normalizeCurrency(currencySymbol);
        final String finalNote = ReimbursementClaimCalculator.normalizeText(note);
        execute(callback, true, db -> {
            long now = System.currentTimeMillis();
            ReimbursementClaim claim = new ReimbursementClaim();
            claim.title = cleanTitle;
            claim.payer = finalPayer;
            claim.currencySymbol = finalCurrency;
            claim.note = finalNote;
            claim.createdAt = now;
            claim.updatedAt = now;
            claim.submittedAt = 0L;
            claim.settledAt = 0L;
            claim.archived = false;
            long id = db.reimbursementClaimDao().insert(claim);
            if (id <= 0L) {
                return Result.failure("创建报销单失败，请稍后重试", 0);
            }
            return Result.success("报销单已创建", (int) id);
        });
    }

    /** Updates title / payer / currencySymbol / note, keeping all lifecycle timestamps intact. */
    public void updateMetadata(int claimId, String title, String payer, String currencySymbol,
                               String note, @Nullable final Callback callback) {
        final String cleanTitle = title == null ? "" : title.trim();
        String error = ReimbursementClaimCalculator.validateTitle(cleanTitle);
        if (error != null) {
            postResult(callback, Result.failure(error, claimId));
            return;
        }
        final String finalPayer = ReimbursementClaimCalculator.normalizeText(payer);
        final String finalCurrency = ReimbursementClaimCalculator.normalizeCurrency(currencySymbol);
        final String finalNote = ReimbursementClaimCalculator.normalizeText(note);
        execute(callback, true, db -> {
            ReimbursementClaimDao dao = db.reimbursementClaimDao();
            ReimbursementClaim claim = dao.getByIdSync(claimId);
            if (claim == null) {
                return Result.failure("报销单不存在", claimId);
            }
            String oldCurrency = ReimbursementClaimCalculator.normalizeCurrency(claim.currencySymbol);
            if (!oldCurrency.equals(finalCurrency) && dao.getItemCountSync(claimId) > 0) {
                return Result.failure("报销单已有账单，不能修改币种；请先移出全部账单或新建报销单", claimId);
            }
            claim.title = cleanTitle;
            claim.payer = finalPayer;
            claim.currencySymbol = finalCurrency;
            claim.note = finalNote;
            claim.updatedAt = System.currentTimeMillis();
            dao.update(claim);
            return Result.success("报销单信息已更新", claimId);
        });
    }

    /** Marks a draft claim as submitted. Non-draft claims are rejected. */
    public void markSubmitted(int claimId, long now, @Nullable final Callback callback) {
        execute(callback, true, db -> {
            ReimbursementClaimDao dao = db.reimbursementClaimDao();
            ReimbursementClaim claim = dao.getByIdSync(claimId);
            if (claim == null) {
                return Result.failure("报销单不存在", claimId);
            }
            if (claim.archived) {
                return Result.failure("已归档的报销单不能标记为已提交", claimId);
            }
            if (claim.submittedAt > 0L) {
                return Result.failure("仅草稿状态的报销单可以标记为已提交", claimId);
            }
            List<ReimbursementClaimItem> items = dao.getItemsSync(claimId);
            Map<Integer, Transaction> txById = loadTransactions(db, items);
            int status = computeStatus(claim, items, txById);
            if (status != ReimbursementClaimCalculator.STATUS_DRAFT) {
                return Result.failure("仅草稿状态的报销单可以标记为已提交", claimId);
            }
            long effectiveNow = now > 0L ? now : System.currentTimeMillis();
            claim.submittedAt = effectiveNow;
            claim.updatedAt = effectiveNow;
            dao.update(claim);
            return Result.success("已标记为已提交", claimId);
        });
    }

    /**
     * Archives a claim. History (items, payouts, allocations, bill reimbursement fields) is kept;
     * this manager intentionally offers no physical delete of claims with history.
     */
    public void archiveClaim(int claimId, @Nullable final Callback callback) {
        execute(callback, true, db -> {
            ReimbursementClaimDao dao = db.reimbursementClaimDao();
            ReimbursementClaim claim = dao.getByIdSync(claimId);
            if (claim == null) {
                return Result.failure("报销单不存在", claimId);
            }
            if (claim.archived) {
                return Result.success("报销单已归档", claimId);
            }
            claim.archived = true;
            claim.updatedAt = System.currentTimeMillis();
            dao.update(claim);
            return Result.success("报销单已归档，历史记录已保留", claimId);
        });
    }

    /**
     * Adds settled expense bills to a draft / submitted / partially received claim. Each bill is
     * validated independently inside one transaction; valid bills are added and invalid ones are
     * reported with skip reasons. If a claim is archived or settled the whole call is rejected.
     */
    public void addTransactions(int claimId, int[] transactionIds,
                                @Nullable final Callback callback) {
        if (transactionIds == null || transactionIds.length == 0) {
            postResult(callback, Result.failure("请选择要添加的账单", claimId));
            return;
        }
        final int[] ids = transactionIds.clone();
        execute(callback, true, db -> addTransactionsInTransaction(db, claimId, ids));
    }

    private Result addTransactionsInTransaction(AppDatabase db, int claimId, int[] ids) {
        ReimbursementClaimDao dao = db.reimbursementClaimDao();
        TransactionDao txDao = db.transactionDao();
        ReimbursementClaim claim = dao.getByIdSync(claimId);
        if (claim == null) {
            return Result.failure("报销单不存在", claimId);
        }
        if (claim.archived) {
            return Result.failure("已归档的报销单不能添加账单", claimId);
        }
        List<ReimbursementClaimItem> existingItems = dao.getItemsSync(claimId);
        Map<Integer, Transaction> existingTx = loadTransactions(db, existingItems);
        int status = computeStatus(claim, existingItems, existingTx);
        if (status == ReimbursementClaimCalculator.STATUS_SETTLED) {
            return Result.failure("已结清的报销单不能追加账单", claimId);
        }
        if (!ReimbursementClaimCalculator.canEditItems(status)) {
            return Result.failure("当前报销单状态不能添加账单", claimId);
        }

        long now = System.currentTimeMillis();
        String claimCurrency = ReimbursementClaimCalculator.normalizeCurrency(claim.currencySymbol);
        int added = 0;
        int skipped = 0;
        Map<String, Integer> reasonCounts = new LinkedHashMap<>();
        List<String> details = new ArrayList<>();

        for (int txId : ids) {
            Transaction tx = txDao.getByIdSync(txId);
            ReimbursementClaimItem existing = tx == null
                    ? null : dao.getItemByTransactionIdSync(txId);
            String reason = ReimbursementClaimCalculator.addSkipReason(
                    tx, existing, claimId, claimCurrency);
            if (reason != null) {
                skipped++;
                Integer previous = reasonCounts.get(reason);
                reasonCounts.put(reason, previous == null ? 1 : previous + 1);
                details.add("账单 #" + txId + "：" + reason);
                continue;
            }

            ReimbursementClaimItem item = new ReimbursementClaimItem();
            item.claimId = claimId;
            item.transactionId = txId;
            item.addedAt = now;
            dao.insertItem(item);
            if (tx.reimburseStatus != Transaction.REIMBURSE_PENDING) {
                // NONE -> PENDING; DONE with remaining money is normalized back to PENDING.
                tx.reimburseStatus = Transaction.REIMBURSE_PENDING;
                txDao.update(tx);
            }
            added++;
        }

        if (added > 0) {
            claim.updatedAt = now;
            dao.update(claim);
        }
        if (added > 0) {
            StringBuilder message = new StringBuilder("已加入 ").append(added).append(" 笔账单");
            if (skipped > 0) {
                message.append("，跳过 ").append(skipped).append(" 笔（")
                        .append(describeReasons(reasonCounts)).append("）");
            }
            return Result.addSuccess(message.toString(), claimId, added, skipped,
                    reasonCounts, details);
        }
        return Result.addFailure("未能加入账单：" + describeReasons(reasonCounts), claimId,
                skipped, reasonCounts, details);
    }

    /**
     * Removes a bill from a claim only when it has no whole-claim payout allocations. Bills already
     * allocated by a payout must first have that payout revoked. Amounts and assets are untouched;
     * a PENDING bill with zero reimbursed amount returns to NONE.
     */
    public void removeTransaction(int claimId, int transactionId,
                                  @Nullable final Callback callback) {
        execute(callback, true, db -> {
            ReimbursementClaimDao dao = db.reimbursementClaimDao();
            ReimbursementClaim claim = dao.getByIdSync(claimId);
            if (claim == null) {
                return Result.failure("报销单不存在", claimId);
            }
            if (claim.archived) {
                return Result.failure("已归档的报销单不能移出账单", claimId);
            }
            ReimbursementClaimItem targetItem = dao.getItemByTransactionIdSync(transactionId);
            if (targetItem == null || targetItem.claimId != claimId) {
                return Result.failure("该账单不在当前报销单中", claimId);
            }
            if (dao.countAllocationsForTransactionSync(transactionId) > 0) {
                return Result.failure("该账单已通过整单到账核销，无法直接移出，请先撤销对应的整单到账",
                        claimId);
            }
            List<ReimbursementClaimItem> items = dao.getItemsSync(claimId);
            Map<Integer, Transaction> txById = loadTransactions(db, items);
            int status = computeStatus(claim, items, txById);
            if (status == ReimbursementClaimCalculator.STATUS_SETTLED) {
                return Result.failure("已结清的报销单不能移出账单", claimId);
            }

            long now = System.currentTimeMillis();
            dao.deleteItem(targetItem);

            Transaction tx = txById.get(transactionId);
            if (tx != null
                    && tx.reimburseStatus == Transaction.REIMBURSE_PENDING
                    && Math.abs(tx.reimbursedAmount) <= ReimbursementClaimCalculator.SETTLE_EPSILON) {
                tx.reimburseStatus = Transaction.REIMBURSE_NONE;
                db.transactionDao().update(tx);
            }

            List<ReimbursementClaimItem> remainingItems = new ArrayList<>();
            for (ReimbursementClaimItem item : items) {
                if (item.transactionId != transactionId) {
                    remainingItems.add(item);
                }
            }
            int statusAfter = computeStatus(claim, remainingItems, txById);
            if (statusAfter == ReimbursementClaimCalculator.STATUS_SETTLED) {
                if (claim.settledAt <= 0L) {
                    claim.settledAt = now;
                }
            } else {
                claim.settledAt = 0L;
            }
            claim.updatedAt = now;
            dao.update(claim);
            return Result.success("已从报销单移出该账单", claimId);
        });
    }

    /**
     * Registers one whole-claim payout. The request is either applied completely or not at all:
     * FIFO allocations (date ASC, id ASC), payout + allocation rows, bill reimbursement fields,
     * asset balance, claim submitted/settled timestamps are all written in one Room transaction.
     * assetId=0 only records the payout; assetId>0 must reference an existing type 0/1/2 account.
     */
    public void receivePayout(int claimId, long amountCents, int assetId, long receivedAt,
                              String note, @Nullable final Callback callback) {
        final String finalNote = ReimbursementClaimCalculator.normalizeText(note);
        execute(callback, true, db -> {
            long now = System.currentTimeMillis();
            long effectiveReceivedAt = receivedAt > 0L ? receivedAt : now;
            if (amountCents <= 0L) {
                return Result.failure("到账金额必须大于0", claimId);
            }
            if (assetId < 0) {
                return Result.failure("入账资产无效", claimId);
            }
            ReimbursementClaimDao dao = db.reimbursementClaimDao();
            TransactionDao txDao = db.transactionDao();
            AssetAccountDao assetDao = db.assetAccountDao();
            ReimbursementClaim claim = dao.getByIdSync(claimId);
            if (claim == null) {
                return Result.failure("报销单不存在", claimId);
            }
            if (claim.archived) {
                return Result.failure("已归档的报销单不能登记到账", claimId);
            }
            List<ReimbursementClaimItem> items = dao.getItemsSync(claimId);
            Map<Integer, Transaction> txById = loadTransactions(db, items);
            List<Transaction> txs = new ArrayList<>();
            for (Transaction tx : txById.values()) {
                if (tx != null) {
                    txs.add(tx);
                }
            }
            long totalCents = ReimbursementPayoutCalculator.totalDistributableCents(txs);
            if (totalCents <= 0L) {
                return Result.failure("当前没有可核销的待收金额", claimId);
            }
            if (amountCents > totalCents) {
                return Result.failure("到账金额超过当前待收总额（最多可登记 "
                        + formatMoney(totalCents, claim.currencySymbol) + "）", claimId);
            }
            AssetAccount asset = null;
            if (assetId > 0) {
                asset = assetDao.getAssetByIdSync(assetId);
                if (asset == null) {
                    return Result.failure("入账资产不存在，无法登记到账", claimId);
                }
                if (!ReimbursementPayoutCalculator.isSupportedAssetType(asset.type)) {
                    return Result.failure("该资产类型不支持报销入账，请选择资产、负债或借出账户，或不关联资产",
                            claimId);
                }
            }

            List<AllocationDraft> drafts;
            try {
                drafts = ReimbursementPayoutCalculator.planFifo(txs, amountCents);
            } catch (IllegalArgumentException | IllegalStateException e) {
                return Result.failure(e.getMessage() == null ? "到账金额无法分摊" : e.getMessage(),
                        claimId);
            }
            if (drafts.isEmpty()) {
                return Result.failure("当前没有可核销的待收金额", claimId);
            }

            // ---- All validations passed; every write below is inside the same Room transaction. ----
            ReimbursementClaimPayout payout = new ReimbursementClaimPayout();
            payout.claimId = claimId;
            payout.amountCents = amountCents;
            payout.assetId = assetId;
            payout.receivedAt = effectiveReceivedAt;
            payout.note = finalNote;
            payout.createdAt = now;
            long payoutId = dao.insertPayout(payout);
            if (payoutId <= 0L) {
                throw new IllegalStateException("插入到账记录失败");
            }

            for (AllocationDraft draft : drafts) {
                Transaction tx = txById.get(draft.transactionId);
                if (tx == null) {
                    throw new IllegalStateException("关联账单不存在");
                }
                tx.reimbursedAmount = draft.newReimbursedAmount;
                tx.reimburseStatus = draft.fullyReimbursed
                        ? Transaction.REIMBURSE_DONE
                        : Transaction.REIMBURSE_PENDING;
                tx.reimburseTime = effectiveReceivedAt;
                tx.reimburseAssetId = assetId;
                txDao.update(tx);

                ReimbursementClaimAllocation allocation = new ReimbursementClaimAllocation();
                allocation.payoutId = payoutId;
                allocation.transactionId = draft.transactionId;
                allocation.amountCents = draft.deltaCents;
                dao.insertAllocation(allocation);
            }

            if (asset != null) {
                asset.amount = ReimbursementPayoutCalculator.assetBalanceAfterReceive(
                        asset.type, asset.amount, amountCents);
                assetDao.update(asset);
            }

            if (claim.submittedAt == 0L) {
                claim.submittedAt = effectiveReceivedAt;
            }
            claim.updatedAt = now;
            boolean allSettled = true;
            for (Transaction tx : txs) {
                if (tx.getRemainingReimbursableAmount()
                        > ReimbursementClaimCalculator.SETTLE_EPSILON) {
                    allSettled = false;
                    break;
                }
            }
            claim.settledAt = allSettled ? effectiveReceivedAt : 0L;
            dao.update(claim);

            return Result.payoutSuccess("到账已登记，已核销 " + drafts.size() + " 笔账单",
                    claimId, payoutId, drafts.size());
        });
    }

    /**
     * Revokes exactly one whole-claim payout created by this manager. All referenced bills must
     * still exist and their reimbursedAmount must cover this payout's allocation, otherwise the
     * entire revocation fails with {@link ReimbursementPayoutCalculator#REVOKE_MISMATCH_MESSAGE}
     * and nothing is modified. Single-bill reimbursements made through FinanceViewModel are never
     * revoked here; they simply remain as residual reimbursement on the bill.
     */
    public void revokePayout(long payoutId, @Nullable final Callback callback) {
        execute(callback, true, db -> {
            long now = System.currentTimeMillis();
            if (payoutId <= 0L) {
                return Result.failure("到账记录不存在或已撤销", 0, payoutId);
            }
            ReimbursementClaimDao dao = db.reimbursementClaimDao();
            ReimbursementClaimPayout payout = dao.getPayoutByIdSync(payoutId);
            if (payout == null) {
                return Result.failure("到账记录不存在或已撤销", 0, payoutId);
            }
            ReimbursementClaim claim = dao.getByIdSync(payout.claimId);
            if (claim == null) {
                return Result.failure("报销单不存在，无法撤销本次到账", payout.claimId, payoutId);
            }
            if (payout.amountCents <= 0L) {
                return Result.failure("到账记录金额异常，无法撤销", payout.claimId, payoutId);
            }
            List<ReimbursementClaimAllocation> allocations = dao.getAllocationsSync(payoutId);
            Map<Integer, Transaction> txById = new LinkedHashMap<>();
            if (allocations != null) {
                for (ReimbursementClaimAllocation allocation : allocations) {
                    if (allocation == null) {
                        continue;
                    }
                    if (!txById.containsKey(allocation.transactionId)) {
                        txById.put(allocation.transactionId,
                                db.transactionDao().getByIdSync(allocation.transactionId));
                    }
                }
            }
            ReversalPlan plan = ReimbursementPayoutCalculator.planReversal(allocations, txById);
            if (!plan.ok) {
                return Result.failure(plan.error, payout.claimId, payoutId);
            }

            // ---- All validations passed; every write below is inside the same Room transaction. ----
            TransactionDao txDao = db.transactionDao();
            for (ReversalLine line : plan.lines) {
                Transaction tx = txById.get(line.transactionId);
                if (tx == null) {
                    throw new IllegalStateException("关联账单不存在");
                }
                tx.reimbursedAmount = line.newReimbursedAmount;
                // A bill with any remaining reimbursement is still pending, never wrongly settled.
                tx.reimburseStatus = Transaction.REIMBURSE_PENDING;
                if (line.cleared) {
                    tx.reimburseTime = 0L;
                    tx.reimburseAssetId = 0;
                }
                txDao.update(tx);
            }

            AssetAccountDao assetDao = db.assetAccountDao();
            if (payout.assetId > 0) {
                AssetAccount asset = assetDao.getAssetByIdSync(payout.assetId);
                if (asset != null && ReimbursementPayoutCalculator.isSupportedAssetType(asset.type)) {
                    asset.amount = ReimbursementPayoutCalculator.assetBalanceAfterRevoke(
                            asset.type, asset.amount, payout.amountCents);
                    assetDao.update(asset);
                }
            }

            dao.deleteAllocationsForPayoutSync(payoutId);
            dao.deletePayout(payout);

            claim.settledAt = 0L;
            claim.updatedAt = now;
            // submittedAt is deliberately left untouched: undoing a payout does not unsend the claim.
            dao.update(claim);

            return Result.revokedSuccess("已撤销本次到账，关联账单与资产余额已回滚",
                    claim.id, payoutId, plan.lines.size());
        });
    }

    /**
     * Background-loads every transaction id currently linked to any claim (active or archived),
     * so the UI can hide bills that cannot be added again. Callback runs on the main looper.
     */
    public void loadClaimedTransactionIds(@Nullable final ClaimedIdsCallback callback) {
        AppDatabase.databaseWriteExecutor.execute(() -> {
            Set<Integer> ids = new HashSet<>();
            try {
                AppDatabase db = AppDatabase.getDatabase(appContext);
                ReimbursementClaimDao dao = db.reimbursementClaimDao();
                List<ReimbursementClaim> claims = dao.getAllClaimsSync();
                for (ReimbursementClaim claim : claims) {
                    for (ReimbursementClaimItem item : dao.getItemsSync(claim.id)) {
                        ids.add(item.transactionId);
                    }
                }
            } catch (Throwable t) {
                Log.e(TAG, "loadClaimedTransactionIds failed", t);
            }
            final Set<Integer> snapshot = Collections.unmodifiableSet(ids);
            if (callback != null) {
                mainHandler.post(() -> callback.onResult(snapshot));
            }
        });
    }

    // ---------------------------------------------------------------------------------------------
    // Internal helpers
    // ---------------------------------------------------------------------------------------------

    private interface TransactionWork {
        Result run(AppDatabase db);
    }

    private void execute(@Nullable final Callback callback, final boolean uploadOnSuccess,
                         final TransactionWork work) {
        AppDatabase.databaseWriteExecutor.execute(() -> {
            Result result;
            try {
                AppDatabase db = AppDatabase.getDatabase(appContext);
                result = db.runInTransaction((Callable<Result>) () -> work.run(db));
            } catch (Throwable t) {
                Log.e(TAG, "reimbursement claim transaction failed, rolled back", t);
                result = Result.failure("操作失败，请稍后重试", 0);
            }
            if (result.ok && uploadOnSuccess) {
                triggerAutoUploadQuietly();
            }
            postResult(callback, result);
        });
    }

    private void postResult(@Nullable Callback callback, @NonNull Result result) {
        if (callback == null) {
            return;
        }
        mainHandler.post(() -> callback.onResult(result));
    }

    private void triggerAutoUploadQuietly() {
        try {
            BackupManager.triggerAutoUploadIfEnabled(appContext);
        } catch (Throwable t) {
            Log.w(TAG, "auto upload trigger failed", t);
        }
    }

    private static Map<Integer, Transaction> loadTransactions(AppDatabase db,
                                                             List<ReimbursementClaimItem> items) {
        Map<Integer, Transaction> txById = new LinkedHashMap<>();
        TransactionDao txDao = db.transactionDao();
        for (ReimbursementClaimItem item : items) {
            if (item == null) {
                continue;
            }
            if (!txById.containsKey(item.transactionId)) {
                txById.put(item.transactionId, txDao.getByIdSync(item.transactionId));
            }
        }
        return txById;
    }

    private static int computeStatus(ReimbursementClaim claim,
                                     List<ReimbursementClaimItem> items,
                                     Map<Integer, Transaction> txById) {
        double reimbursed = 0.0;
        double remaining = 0.0;
        for (ReimbursementClaimItem item : items) {
            Transaction tx = item == null ? null : txById.get(item.transactionId);
            reimbursed += ReimbursementClaimCalculator.reimbursedContribution(tx);
            remaining += ReimbursementClaimCalculator.remainingContribution(tx);
        }
        return ReimbursementClaimCalculator.statusOf(claim, items.size(), reimbursed, remaining);
    }

    private static String describeReasons(Map<String, Integer> reasonCounts) {
        StringBuilder builder = new StringBuilder();
        for (Map.Entry<String, Integer> entry : reasonCounts.entrySet()) {
            if (builder.length() > 0) {
                builder.append("；");
            }
            builder.append(entry.getKey()).append(" ").append(entry.getValue()).append(" 笔");
        }
        return builder.toString();
    }

    private static String formatMoney(long cents, String currencySymbol) {
        return ReimbursementClaimCalculator.normalizeCurrency(currencySymbol)
                + BigDecimal.valueOf(cents, 2).toPlainString();
    }
}
