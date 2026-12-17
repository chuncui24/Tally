package com.example.budgetapp.batch;

import android.content.Context;
import android.database.Cursor;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;

import com.example.budgetapp.BackupManager;
import com.example.budgetapp.database.AppDatabase;
import com.example.budgetapp.database.AssetAccount;
import com.example.budgetapp.database.AssetAccountDao;
import com.example.budgetapp.database.BigItem;
import com.example.budgetapp.database.LedgerEntity;
import com.example.budgetapp.database.Transaction;
import com.example.budgetapp.database.TransactionDao;
import com.example.budgetapp.vector.VectorLearningQueue;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;

/**
 * 交易多选批量编辑 / 安全批量删除 / 最近一次删除撤销（内存快照 5 分钟）。
 *
 * <p>线程模型：所有数据库读写都在 {@link AppDatabase#databaseWriteExecutor} 上执行，
 * 并在 Room 事务内按 id 重新读取交易；回调通过主线程 Handler 派发。
 * 批量删除与撤销共用同一把进程内锁，保证“最近一次成功删除”的顺序。</p>
 *
 * <p>安全边界：</p>
 * <ul>
 *   <li>applyEdits 只改五类安全字段，不写金额/账户/类型/日期/账本/报销字段，因此不会改变资产余额；</li>
 *   <li>deleteEligible 只删白名单内的简单收支，逐笔校验并跳过复杂账单，资产回退与删除处于同一事务；</li>
 *   <li>undoLastDelete 只保留最近一次成功删除的快照，5 分钟内且原 id 未被占用时整批恢复，否则整批放弃。</li>
 * </ul>
 */
public final class BulkTransactionManager {

    private static final String TAG = "BulkTransactionManager";

    /** 撤销快照有效期：5 分钟。 */
    public static final long UNDO_TTL_MILLIS = 5L * 60L * 1000L;

    private static final Object OPERATION_LOCK = new Object();
    private static DeletedBatch lastDeletedBatch;

    private BulkTransactionManager() {
    }

    /** 主线程回调。 */
    public interface Callback<T> {
        void onComplete(T result);
    }

    // ================= 批量修改 =================

    public static void applyEdits(Context context, int[] ids, BulkEditSpec spec, Callback<BulkEditResult> callback) {
        applyEdits(context, normalizeIds(ids), spec, callback);
    }

    public static void applyEdits(Context context, List<Integer> ids, BulkEditSpec spec,
                                  Callback<BulkEditResult> callback) {
        final Context appContext = context == null ? null : context.getApplicationContext();
        final List<Integer> uniqueIds = normalizeIds(ids);
        final BulkEditSpec editSpec = spec == null ? null : spec.copy();

        try {
            AppDatabase.databaseWriteExecutor.execute(() -> {
                if (appContext == null) {
                    deliver(callback, BulkEditResult.failure(uniqueIds.size(), "应用上下文不可用，未修改任何账单"));
                    return;
                }
                if (uniqueIds.isEmpty()) {
                    deliver(callback, BulkEditResult.empty("未选择任何交易"));
                    return;
                }
                if (editSpec == null) {
                    deliver(callback, BulkEditResult.failure(uniqueIds.size(), "缺少批量修改内容，未修改任何账单"));
                    return;
                }
                String validationError = editSpec.validate();
                if (validationError != null) {
                    deliver(callback, BulkEditResult.failure(uniqueIds.size(), validationError));
                    return;
                }

                final BulkEditResult[] holder = new BulkEditResult[1];
                final List<Transaction> relabelTargets = new ArrayList<>();
                try {
                    AppDatabase db = AppDatabase.getDatabase(appContext);
                    db.runInTransaction(() -> {
                        TransactionDao txDao = db.transactionDao();
                        int success = 0;
                        int skipped = 0;
                        Map<String, Integer> reasons = new LinkedHashMap<>();
                        List<Transaction> pendingRelabels = new ArrayList<>();

                        for (Integer id : uniqueIds) {
                            Transaction tx = txDao.getByIdSync(id);
                            if (tx == null) {
                                skipped++;
                                addReason(reasons, "交易不存在");
                                continue;
                            }
                            if (!tx.isSettled) {
                                skipped++;
                                addReason(reasons, "未结算的预生成账单");
                                continue;
                            }
                            // “正常交易”按安全优先收窄为已结算的收入/支出；转账、负债借入、借出跳过。
                            if (!BulkBalanceRules.isSupportedTransactionType(tx.type)) {
                                skipped++;
                                addReason(reasons, "仅支持已结算的收入/支出交易");
                                continue;
                            }
                            String oldCategory = safe(tx.category);
                            String oldSubCategory = safe(tx.subCategory);
                            editSpec.applyTo(tx);
                            txDao.update(tx);
                            success++;
                            if (!oldCategory.equals(safe(tx.category))
                                    || !oldSubCategory.equals(safe(tx.subCategory))) {
                                pendingRelabels.add(tx);
                            }
                        }

                        holder[0] = new BulkEditResult(success, skipped, 0,
                                buildEditMessage(success, skipped, reasons), reasons);
                        relabelTargets.addAll(pendingRelabels);
                    });
                } catch (Throwable t) {
                    Log.w(TAG, "bulk edit rolled back", t);
                    deliver(callback, BulkEditResult.failure(uniqueIds.size(),
                            "批量修改失败，已回滚，未改动任何账单"));
                    return;
                }

                BulkEditResult result = holder[0];
                if (result == null) {
                    deliver(callback, BulkEditResult.failure(uniqueIds.size(), "批量修改失败，未改动任何账单"));
                    return;
                }
                if (result.successCount > 0) {
                    // 向量学习入队失败不影响主流程。
                    try {
                        VectorLearningQueue queue = VectorLearningQueue.get(appContext);
                        for (Transaction tx : relabelTargets) {
                            try {
                                queue.enqueueRelabel(tx.id, tx.note, tx.type,
                                        tx.category, tx.subCategory, false);
                            } catch (Throwable ignored) {
                            }
                        }
                    } catch (Throwable ignored) {
                    }
                    triggerAutoUploadQuietly(appContext);
                }
                deliver(callback, result);
            });
        } catch (Throwable t) {
            Log.w(TAG, "submit bulk edit failed", t);
            deliver(callback, BulkEditResult.failure(uniqueIds.size(), "批量修改任务提交失败，未改动任何账单"));
        }
    }

    // ================= 安全批量删除 =================

    public static void deleteEligible(Context context, int[] ids, Callback<BulkDeleteResult> callback) {
        deleteEligible(context, normalizeIds(ids), callback);
    }

    public static void deleteEligible(Context context, List<Integer> ids, Callback<BulkDeleteResult> callback) {
        final Context appContext = context == null ? null : context.getApplicationContext();
        final List<Integer> uniqueIds = normalizeIds(ids);

        try {
            AppDatabase.databaseWriteExecutor.execute(() -> {
                if (appContext == null) {
                    deliver(callback, BulkDeleteResult.failure(uniqueIds.size(), "应用上下文不可用，未删除任何账单"));
                    return;
                }
                if (uniqueIds.isEmpty()) {
                    deliver(callback, BulkDeleteResult.empty("未选择任何交易"));
                    return;
                }

                synchronized (OPERATION_LOCK) {
                    final BulkDeleteResult[] holder = new BulkDeleteResult[1];
                    final List<DeletedEntry> deletedEntries = new ArrayList<>();
                    try {
                        AppDatabase db = AppDatabase.getDatabase(appContext);
                        db.runInTransaction(() -> {
                            TransactionDao txDao = db.transactionDao();
                            int deleted = 0;
                            int skipped = 0;
                            Map<String, Integer> reasons = new LinkedHashMap<>();

                            for (Integer id : uniqueIds) {
                                // 事务内按 id 重新读取，绝不信任调用方传入时的旧快照。
                                Transaction tx = txDao.getByIdSync(id);
                                String reason = BulkDeletePolicy.eligibilityReason(tx);
                                if (reason == null) {
                                    reason = contextDeleteSkipReason(db, tx);
                                }
                                if (reason != null) {
                                    skipped++;
                                    addReason(reasons, reason);
                                    continue;
                                }

                                // 先回退资产余额，再删除交易；二者处于同一个 Room 事务。
                                DeletedEntry entry = applyDeleteAssetEffects(db, tx);
                                txDao.delete(tx);
                                deletedEntries.add(entry);
                                deleted++;
                            }

                            holder[0] = new BulkDeleteResult(deleted, skipped, 0,
                                    buildDeleteMessage(deleted, skipped, reasons), reasons, false, 0L);
                        });
                    } catch (Throwable t) {
                        Log.w(TAG, "bulk delete rolled back", t);
                        deliver(callback, BulkDeleteResult.failure(uniqueIds.size(),
                                "批量删除失败，已回滚，未删除或改动任何账单"));
                        return;
                    }

                    BulkDeleteResult result = holder[0];
                    if (result == null) {
                        deliver(callback, BulkDeleteResult.failure(uniqueIds.size(), "批量删除失败，未删除任何账单"));
                        return;
                    }
                    if (result.deletedCount > 0) {
                        long now = System.currentTimeMillis();
                        long expiresAt = now + UNDO_TTL_MILLIS;
                        lastDeletedBatch = new DeletedBatch(expiresAt, new ArrayList<>(deletedEntries));
                        result = result.withUndo(true, expiresAt);
                        triggerAutoUploadQuietly(appContext);
                        try {
                            VectorLearningQueue queue = VectorLearningQueue.get(appContext);
                            for (DeletedEntry entry : deletedEntries) {
                                try {
                                    queue.enqueueDelete(entry.transaction.id);
                                } catch (Throwable ignored) {
                                }
                            }
                        } catch (Throwable ignored) {
                        }
                    }
                    deliver(callback, result);
                }
            });
        } catch (Throwable t) {
            Log.w(TAG, "submit bulk delete failed", t);
            deliver(callback, BulkDeleteResult.failure(uniqueIds.size(), "批量删除任务提交失败，未删除任何账单"));
        }
    }

    // ================= 撤销最近一次成功删除 =================

    public static void undoLastDelete(Context context, Callback<BulkUndoResult> callback) {
        final Context appContext = context == null ? null : context.getApplicationContext();
        try {
            AppDatabase.databaseWriteExecutor.execute(() -> {
                if (appContext == null) {
                    deliver(callback, BulkUndoResult.failure(0, "应用上下文不可用，未恢复任何账单"));
                    return;
                }
                synchronized (OPERATION_LOCK) {
                    DeletedBatch batch = lastDeletedBatch;
                    if (batch == null) {
                        deliver(callback, BulkUndoResult.failure(0, "没有可撤销的删除记录"));
                        return;
                    }
                    int batchSize = batch.entries.size();
                    if (System.currentTimeMillis() > batch.expiresAtMillis) {
                        if (lastDeletedBatch == batch) {
                            lastDeletedBatch = null;
                        }
                        deliver(callback, BulkUndoResult.failure(batchSize,
                                "撤销已过期：仅支持撤销最近一次删除，且需在 5 分钟内操作"));
                        return;
                    }

                    final int[] restored = {0};
                    try {
                        AppDatabase db = AppDatabase.getDatabase(appContext);
                        db.runInTransaction(() -> {
                            AssetAccountDao assetDao = db.assetAccountDao();
                            TransactionDao txDao = db.transactionDao();

                            // 第一遍：整批前置校验。任何 id 冲突或账户状态漂移都会放弃整批，不产生部分恢复。
                            for (DeletedEntry entry : batch.entries) {
                                Transaction tx = entry.transaction;
                                if (tx == null) {
                                    throw new UndoAbortException("撤销数据异常，未恢复任何账单");
                                }
                                if (txDao.getByIdSync(tx.id) != null) {
                                    throw new UndoAbortException("原账单 ID 已被占用，已放弃整批撤销，未恢复任何账单");
                                }
                                if (entry.linkedAssetAdjusted) {
                                    AssetAccount linked = assetDao.getAssetByIdSync(tx.assetId);
                                    if (linked == null || linked.type != entry.linkedAssetType) {
                                        throw new UndoAbortException("关联资产账户状态已变化，已放弃整批撤销，未恢复任何账单");
                                    }
                                }
                                if (entry.noteLinkedAssetId > 0) {
                                    AssetAccount noteAsset = assetDao.getAssetByIdSync(entry.noteLinkedAssetId);
                                    if (noteAsset == null || noteAsset.type != entry.noteLinkedAssetType) {
                                        throw new UndoAbortException("关联负债/借出账户状态已变化，已放弃整批撤销，未恢复任何账单");
                                    }
                                }
                            }

                            // 第二遍：恢复原交易，保留原 id（Room @Insert 对已赋值主键按该 id 插入）。
                            for (DeletedEntry entry : batch.entries) {
                                txDao.insert(copyTransaction(entry.transaction));
                                restored[0]++;
                            }

                            // 第三遍：镜像重新应用资产影响。
                            for (DeletedEntry entry : batch.entries) {
                                Transaction tx = entry.transaction;
                                if (entry.linkedAssetAdjusted) {
                                    AssetAccount linked = assetDao.getAssetByIdSync(tx.assetId);
                                    if (linked == null || linked.type != entry.linkedAssetType) {
                                        throw new UndoAbortException("关联资产账户状态已变化，已放弃整批撤销，未恢复任何账单");
                                    }
                                    linked.amount += BulkBalanceRules.applyDelta(linked.type, tx.type, tx.amount);
                                    assetDao.update(linked);
                                }
                                if (entry.noteLinkedAssetId > 0) {
                                    AssetAccount noteAsset = assetDao.getAssetByIdSync(entry.noteLinkedAssetId);
                                    if (noteAsset == null || noteAsset.type != entry.noteLinkedAssetType) {
                                        throw new UndoAbortException("关联负债/借出账户状态已变化，已放弃整批撤销，未恢复任何账单");
                                    }
                                    noteAsset.amount = BulkBalanceRules.applyNoteLinkedBalance(
                                            noteAsset.amount, tx.amount);
                                    assetDao.update(noteAsset);
                                }
                            }
                        });
                    } catch (UndoAbortException abort) {
                        if (lastDeletedBatch == batch) {
                            lastDeletedBatch = null;
                        }
                        deliver(callback, BulkUndoResult.failure(batchSize, abort.getMessage()));
                        return;
                    } catch (Throwable t) {
                        Log.w(TAG, "undo bulk delete rolled back", t);
                        deliver(callback, BulkUndoResult.failure(batchSize, "撤销失败，已回滚，未恢复任何账单"));
                        return;
                    }

                    if (lastDeletedBatch == batch) {
                        lastDeletedBatch = null;
                    }
                    triggerAutoUploadQuietly(appContext);
                    // 删除时已入队 enqueueDelete；恢复后在同一向量队列追加 relabel，失败不影响主流程。
                    try {
                        VectorLearningQueue queue = VectorLearningQueue.get(appContext);
                        for (DeletedEntry entry : batch.entries) {
                            try {
                                Transaction tx = entry.transaction;
                                queue.enqueueRelabel(tx.id, tx.note, tx.type,
                                        tx.category, tx.subCategory, false);
                            } catch (Throwable ignored) {
                            }
                        }
                    } catch (Throwable ignored) {
                    }
                    deliver(callback, BulkUndoResult.succeeded(restored[0], "已恢复 " + restored[0] + " 笔账单"));
                }
            });
        } catch (Throwable t) {
            Log.w(TAG, "submit undo failed", t);
            deliver(callback, BulkUndoResult.failure(0, "撤销任务提交失败，未恢复任何账单"));
        }
    }

    /** 当前是否存在未过期的最近一次删除快照。 */
    public static boolean hasUndoAvailable() {
        synchronized (OPERATION_LOCK) {
            DeletedBatch batch = lastDeletedBatch;
            if (batch == null) {
                return false;
            }
            if (System.currentTimeMillis() > batch.expiresAtMillis) {
                lastDeletedBatch = null;
                return false;
            }
            return true;
        }
    }

    // ================= 删除关联校验与资产回退 =================

    /**
     * 事务内补充的数据库级白名单校验：大件关联、存钱计划关联、账本有效性与模式、资产账户类型。
     * 任何无法可靠查询的状态都按“不可删除”处理（fail-closed）。
     */
    private static String contextDeleteSkipReason(AppDatabase db, Transaction tx) {
        try {
            BigItem linkedBigItem = db.bigItemDao().getByLinkedTransactionIdSync(tx.id);
            if (linkedBigItem != null) {
                return BulkDeletePolicy.REASON_LINKED_BIG_ITEM;
            }
        } catch (Throwable t) {
            Log.w(TAG, "big item link check failed", t);
            return BulkDeletePolicy.REASON_LINK_CHECK_FAILED;
        }

        String savingPlanReason = savingPlanSkipReason(db, tx.id);
        if (savingPlanReason != null) {
            return savingPlanReason;
        }

        try {
            LedgerEntity ledger = db.ledgerDao().getLedgerByIdSync(tx.ledgerId);
            if (ledger == null) {
                return BulkDeletePolicy.REASON_LEDGER_INVALID;
            }
            if (ledger.isAaMode()) {
                return BulkDeletePolicy.REASON_AA_LEDGER;
            }
        } catch (Throwable t) {
            Log.w(TAG, "ledger check failed", t);
            return BulkDeletePolicy.REASON_LINK_CHECK_FAILED;
        }

        if (tx.assetId != 0) {
            try {
                AssetAccount linkedAsset = db.assetAccountDao().getAssetByIdSync(tx.assetId);
                // 账户已不存在时原逻辑同样不会改动任何余额，可安全跳过资产回退；
                // 账户存在但属于理财(3)/分期(4)等不支持类型时，整笔跳过删除。
                if (linkedAsset != null && !BulkBalanceRules.isSupportedAssetType(linkedAsset.type)) {
                    return BulkDeletePolicy.REASON_UNSUPPORTED_ASSET;
                }
            } catch (Throwable t) {
                Log.w(TAG, "linked asset type check failed", t);
                return BulkDeletePolicy.REASON_LINK_CHECK_FAILED;
            }
        }
        return null;
    }

    private static String savingPlanSkipReason(AppDatabase db, int txId) {
        try (Cursor cursor = db.query(
                "SELECT COUNT(*) FROM saving_plan_entries WHERE transactionId = ?",
                new Object[]{txId})) {
            if (cursor.moveToFirst() && cursor.getInt(0) > 0) {
                return BulkDeletePolicy.REASON_LINKED_SAVING_PLAN;
            }
            return null;
        } catch (Throwable t) {
            Log.w(TAG, "saving plan link check failed", t);
            return BulkDeletePolicy.REASON_LINK_CHECK_FAILED;
        }
    }

    /**
     * 在删除交易的同一事务内回退资产影响，并记录实际改动的账户，供撤销时精确逆向。
     * 镜像 FinanceViewModel：
     * - assetId 直连账户：revertAssetBalance（type 0/1/2，tx 0/1，不 clamp）；
     * - 支出备注精确匹配负债账户名(type=1)：余额 += amount；
     * - 收入备注精确匹配借出账户名(type=2)：余额 += amount。
     */
    private static DeletedEntry applyDeleteAssetEffects(AppDatabase db, Transaction tx) {
        DeletedEntry entry = new DeletedEntry(copyTransaction(tx));
        AssetAccountDao assetDao = db.assetAccountDao();

        if (tx.assetId != 0) {
            AssetAccount linked = assetDao.getAssetByIdSync(tx.assetId);
            if (linked != null) {
                entry.linkedAssetAdjusted = true;
                entry.linkedAssetType = linked.type;
                linked.amount += BulkBalanceRules.revertDelta(linked.type, tx.type, tx.amount);
                assetDao.update(linked);
            }
        }

        if (tx.type == 0 && tx.note != null && !tx.note.isEmpty()) {
            AssetAccount liability = assetDao.getAssetByNameAndType(tx.note, 1);
            if (liability != null) {
                liability.amount = BulkBalanceRules.revertNoteLinkedBalance(liability.amount, tx.amount);
                assetDao.update(liability);
                entry.noteLinkedAssetId = liability.id;
                entry.noteLinkedAssetType = liability.type;
            }
        } else if (tx.type == 1 && tx.note != null && !tx.note.isEmpty()) {
            AssetAccount lent = assetDao.getAssetByNameAndType(tx.note, 2);
            if (lent != null) {
                lent.amount = BulkBalanceRules.revertNoteLinkedBalance(lent.amount, tx.amount);
                assetDao.update(lent);
                entry.noteLinkedAssetId = lent.id;
                entry.noteLinkedAssetType = lent.type;
            }
        }
        return entry;
    }

    // ================= 工具 =================

    private static List<Integer> normalizeIds(int[] ids) {
        LinkedHashSet<Integer> unique = new LinkedHashSet<>();
        if (ids != null) {
            for (int id : ids) {
                unique.add(id);
            }
        }
        return new ArrayList<>(unique);
    }

    private static List<Integer> normalizeIds(List<Integer> ids) {
        LinkedHashSet<Integer> unique = new LinkedHashSet<>();
        if (ids != null) {
            for (Integer id : ids) {
                if (id != null) {
                    unique.add(id);
                }
            }
        }
        return new ArrayList<>(unique);
    }

    private static void addReason(Map<String, Integer> reasons, String reason) {
        Integer old = reasons.get(reason);
        reasons.put(reason, old == null ? 1 : old + 1);
    }

    private static String safe(String value) {
        return value == null ? "" : value;
    }

    private static String summarizeReasons(Map<String, Integer> reasons, int limit) {
        if (reasons == null || reasons.isEmpty()) {
            return "";
        }
        StringBuilder sb = new StringBuilder();
        int count = 0;
        for (Map.Entry<String, Integer> entry : reasons.entrySet()) {
            if (count >= limit) {
                sb.append(" 等");
                break;
            }
            if (count > 0) {
                sb.append("、");
            }
            sb.append(entry.getKey()).append(" ").append(entry.getValue()).append(" 笔");
            count++;
        }
        return sb.toString();
    }

    private static String buildEditMessage(int success, int skipped, Map<String, Integer> reasons) {
        if (success == 0) {
            if (skipped == 0) {
                return "未修改任何交易";
            }
            return "未修改任何交易，跳过 " + skipped + " 笔（" + summarizeReasons(reasons, 3) + "）";
        }
        if (skipped == 0) {
            return "已修改 " + success + " 笔交易";
        }
        return "已修改 " + success + " 笔，跳过 " + skipped + " 笔（" + summarizeReasons(reasons, 3) + "）";
    }

    private static String buildDeleteMessage(int deleted, int skipped, Map<String, Integer> reasons) {
        if (deleted == 0) {
            if (skipped == 0) {
                return "没有可删除的账单";
            }
            return "没有可删除的账单，跳过 " + skipped + " 笔（" + summarizeReasons(reasons, 3) + "）";
        }
        if (skipped == 0) {
            return "已删除 " + deleted + " 笔账单，5 分钟内可撤销";
        }
        return "已删除 " + deleted + " 笔，跳过 " + skipped + " 笔不可删除账单（"
                + summarizeReasons(reasons, 3) + "），5 分钟内可撤销";
    }

    private static void triggerAutoUploadQuietly(Context appContext) {
        try {
            BackupManager.triggerAutoUploadIfEnabled(appContext);
        } catch (Throwable t) {
            Log.w(TAG, "trigger auto upload failed", t);
        }
    }

    private static <T> void deliver(Callback<T> callback, T result) {
        if (callback == null) {
            return;
        }
        new Handler(Looper.getMainLooper()).post(() -> callback.onComplete(result));
    }

    private static Transaction copyTransaction(Transaction src) {
        Transaction copy = new Transaction();
        if (src == null) {
            return copy;
        }
        copy.id = src.id;
        copy.date = src.date;
        copy.type = src.type;
        copy.category = src.category;
        copy.amount = src.amount;
        copy.note = src.note;
        copy.remark = src.remark;
        copy.assetId = src.assetId;
        copy.currencySymbol = src.currencySymbol;
        copy.photoPath = src.photoPath;
        copy.subCategory = src.subCategory;
        copy.targetObject = src.targetObject;
        copy.excludeFromBudget = src.excludeFromBudget;
        copy.excludeFromStats = src.excludeFromStats;
        copy.isSettled = src.isSettled;
        copy.recurringRuleId = src.recurringRuleId;
        copy.scheduledExecuteTime = src.scheduledExecuteTime;
        copy.ledgerId = src.ledgerId;
        copy.reimburseStatus = src.reimburseStatus;
        copy.reimbursedAmount = src.reimbursedAmount;
        copy.reimburseTime = src.reimburseTime;
        copy.reimburseAssetId = src.reimburseAssetId;
        copy.amortizeMonths = src.amortizeMonths;
        copy.tags = src.tags;
        return copy;
    }

    // ================= 内存撤销快照模型 =================

    private static final class DeletedEntry {
        final Transaction transaction;
        boolean linkedAssetAdjusted;
        int linkedAssetType = -1;
        int noteLinkedAssetId = 0;
        int noteLinkedAssetType = -1;

        DeletedEntry(Transaction transaction) {
            this.transaction = transaction;
        }
    }

    private static final class DeletedBatch {
        final long expiresAtMillis;
        final List<DeletedEntry> entries;

        DeletedBatch(long expiresAtMillis, List<DeletedEntry> entries) {
            this.expiresAtMillis = expiresAtMillis;
            this.entries = entries;
        }
    }

    private static final class UndoAbortException extends RuntimeException {
        UndoAbortException(String message) {
            super(message);
        }
    }
}
