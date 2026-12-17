package com.example.budgetapp.importbatch;

import android.content.Context;
import android.database.Cursor;
import android.net.Uri;
import android.provider.OpenableColumns;
import android.util.Log;

import com.example.budgetapp.BackupManager;
import com.example.budgetapp.batch.BulkBalanceRules;
import com.example.budgetapp.batch.BulkDeletePolicy;
import com.example.budgetapp.database.AppDatabase;
import com.example.budgetapp.database.AssetAccount;
import com.example.budgetapp.database.BigItem;
import com.example.budgetapp.database.ImportBatch;
import com.example.budgetapp.database.ImportBatchDao;
import com.example.budgetapp.database.ImportBatchItem;
import com.example.budgetapp.database.LedgerEntity;
import com.example.budgetapp.database.Transaction;
import com.example.budgetapp.database.TransactionDao;
import com.example.budgetapp.vector.VectorLearningQueue;
import com.example.budgetapp.widget.WidgetUtils;

import java.io.InputStream;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.List;

/**
 * 导入批次管理：解析阶段只做预演，确认写入时在导入事务内记录批次和账单指纹；
 * 撤销仅删除本批次写入且之后未被修改、未受关联保护的账单。
 *
 * <p>重要口径：Tally 的导入写入路径（{@link BackupManager#importBackupDataToDb}）只创建账户与账单，
 * 不修改任何账户余额；因此撤销只删除账单本身，绝不再反向加减资产，避免破坏余额。</p>
 */
public final class ImportBatchManager {
    private static final String TAG = "ImportBatchManager";
    private static final Object OPERATION_LOCK = new Object();

    private ImportBatchManager() {
    }

    /** 调用方提供的导入来源元数据；为空时导入保持原行为，不记录批次。 */
    public static final class SourceInfo {
        public final String sourceName;
        public final String fileName;
        public final String fileHash;
        public final int totalRows;
        public final String summary;

        public SourceInfo(String sourceName, String fileName, String fileHash, int totalRows, String summary) {
            this.sourceName = sourceName == null ? "" : sourceName;
            this.fileName = fileName == null ? "" : fileName;
            this.fileHash = fileHash == null ? "" : fileHash;
            this.totalRows = totalRows;
            this.summary = summary == null ? "" : summary;
        }
    }

    public static String sha256OfUri(Context context, Uri uri) {
        if (context == null || uri == null) return "";
        try (InputStream input = context.getContentResolver().openInputStream(uri)) {
            if (input == null) return "";
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] buffer = new byte[32 * 1024];
            int read;
            while ((read = input.read(buffer)) >= 0) {
                if (read > 0) digest.update(buffer, 0, read);
            }
            byte[] hash = digest.digest();
            StringBuilder out = new StringBuilder(hash.length * 2);
            for (byte b : hash) {
                out.append(Character.forDigit((b >> 4) & 0xF, 16));
                out.append(Character.forDigit(b & 0xF, 16));
            }
            return out.toString();
        } catch (Throwable t) {
            Log.w(TAG, "hash import source failed", t);
            return "";
        }
    }

    public static String displayName(Context context, Uri uri) {
        if (context == null || uri == null) return "";
        try (Cursor cursor = context.getContentResolver().query(
                uri, new String[]{OpenableColumns.DISPLAY_NAME}, null, null, null)) {
            if (cursor != null && cursor.moveToFirst()) {
                String name = cursor.getString(0);
                if (name != null && !name.isEmpty()) return name;
            }
        } catch (Throwable ignored) {
        }
        String last = uri.getLastPathSegment();
        return last == null ? "" : last;
    }

    /**
     * 在后台线程同步执行按批次撤销。调用方负责切回主线程提示结果。
     */
    public static ImportUndoResult undoBatchSync(Context context, long batchId) {
        if (context == null) return ImportUndoResult.failure("应用上下文不可用");
        final Context appContext = context.getApplicationContext();
        final AppDatabase db = AppDatabase.getDatabase(appContext);

        synchronized (OPERATION_LOCK) {
            final ImportUndoResult[] holder = new ImportUndoResult[1];
            final List<Integer> deletedIds = new ArrayList<>();
            try {
                db.runInTransaction(() -> {
                    ImportBatchDao batchDao = db.importBatchDao();
                    ImportBatch batch = batchDao.getByIdSync(batchId);
                    if (batch == null) {
                        holder[0] = ImportUndoResult.failure("导入批次不存在");
                        return;
                    }
                    if (batch.status != ImportBatch.STATUS_ACTIVE) {
                        holder[0] = ImportUndoResult.failure("该批次已处理过，没有可撤销的账单");
                        return;
                    }
                    List<ImportBatchItem> items = batchDao.getPendingItemsSync(batchId);
                    if (items == null) items = new ArrayList<>();

                    int undone = 0;
                    int kept = 0;
                    TransactionDao txDao = db.transactionDao();
                    for (ImportBatchItem item : items) {
                        Transaction tx = txDao.getByIdSync(item.transactionId);
                        if (tx == null) {
                            batchDao.updateItemState(item.id, ImportBatchItem.STATE_KEPT);
                            kept++;
                            continue;
                        }
                        String currentFingerprint = ImportBatchFingerprint.transactionFingerprint(tx);
                        if (item.rowFingerprint == null || !item.rowFingerprint.equals(currentFingerprint)) {
                            batchDao.updateItemState(item.id, ImportBatchItem.STATE_KEPT);
                            kept++;
                            continue;
                        }
                        if (undoSkipReason(db, tx) != null) {
                            batchDao.updateItemState(item.id, ImportBatchItem.STATE_KEPT);
                            kept++;
                            continue;
                        }
                        // 导入写入未改动余额，撤销也只删除账单，不再次回退资产。
                        txDao.delete(tx);
                        batchDao.updateItemState(item.id, ImportBatchItem.STATE_UNDONE);
                        deletedIds.add(tx.id);
                        undone++;
                    }

                    int pending = batchDao.countByState(batchId, ImportBatchItem.STATE_PENDING);
                    int undoneTotal = batchDao.countByState(batchId, ImportBatchItem.STATE_UNDONE);
                    batch.undoneCount = undoneTotal;
                    batch.status = pending > 0 ? ImportBatch.STATUS_ACTIVE
                            : (undoneTotal == batch.insertedCount ? ImportBatch.STATUS_UNDONE : ImportBatch.STATUS_PARTIAL);
                    if (undone > 0) batch.undoneAt = System.currentTimeMillis();
                    batchDao.update(batch);

                    String message;
                    if (undone > 0 && kept > 0) {
                        message = "已撤销 " + undone + " 条导入账单，保留 " + kept + " 条已修改、已删除或受关联保护的账单";
                    } else if (undone > 0) {
                        message = "已撤销 " + undone + " 条导入账单";
                    } else {
                        message = "没有可撤销的账单：" + kept + " 条已修改、已删除或受关联保护";
                    }
                    holder[0] = new ImportUndoResult(undone > 0, undone, kept, message);
                });
            } catch (Throwable t) {
                Log.w(TAG, "undo import batch rolled back", t);
                return ImportUndoResult.failure("撤销失败，已回滚，未删除任何账单");
            }

            ImportUndoResult result = holder[0];
            if (result == null) return ImportUndoResult.failure("撤销失败，未删除任何账单");
            if (result.undoneCount > 0) {
                try {
                    BackupManager.triggerAutoUploadIfEnabled(appContext);
                } catch (Throwable ignored) {
                }
                try {
                    WidgetUtils.updateAllWidgets(appContext);
                } catch (Throwable ignored) {
                }
                try {
                    VectorLearningQueue queue = VectorLearningQueue.get(appContext);
                    for (Integer id : deletedIds) {
                        try {
                            queue.enqueueDelete(id);
                        } catch (Throwable ignored) {
                        }
                    }
                } catch (Throwable ignored) {
                }
            }
            return result;
        }
    }

    /**
     * 事务内白名单：只撤销普通、已结算收支，且无报销、周期、摊销、大件、存钱计划等关联。
     * 任何查询异常按不可撤销（fail-closed）处理。
     */
    private static String undoSkipReason(AppDatabase db, Transaction tx) {
        String methodReason = BulkDeletePolicy.eligibilityReason(tx);
        if (methodReason != null) return methodReason;
        try {
            BigItem bigItem = db.bigItemDao().getByLinkedTransactionIdSync(tx.id);
            if (bigItem != null) return BulkDeletePolicy.REASON_LINKED_BIG_ITEM;
        } catch (Throwable t) {
            return BulkDeletePolicy.REASON_LINK_CHECK_FAILED;
        }
        if (hasReference(db, "saving_plan_entries", tx.id)) {
            return BulkDeletePolicy.REASON_LINKED_SAVING_PLAN;
        }
        if (hasReference(db, "reimbursement_claim_items", tx.id)
                || hasReference(db, "reimbursement_claim_allocations", tx.id)) {
            return "已关联报销单";
        }
        try {
            LedgerEntity ledger = db.ledgerDao().getLedgerByIdSync(tx.ledgerId);
            if (ledger == null) return BulkDeletePolicy.REASON_LEDGER_INVALID;
            if (ledger.isAaMode()) return BulkDeletePolicy.REASON_AA_LEDGER;
        } catch (Throwable t) {
            return BulkDeletePolicy.REASON_LINK_CHECK_FAILED;
        }
        if (tx.assetId != 0) {
            try {
                AssetAccount asset = db.assetAccountDao().getAssetByIdSync(tx.assetId);
                if (asset != null && !BulkBalanceRules.isSupportedAssetType(asset.type)) {
                    return BulkDeletePolicy.REASON_UNSUPPORTED_ASSET;
                }
            } catch (Throwable t) {
                return BulkDeletePolicy.REASON_LINK_CHECK_FAILED;
            }
        }
        return null;
    }

    private static boolean hasReference(AppDatabase db, String table, int transactionId) {
        try (Cursor cursor = db.query("SELECT COUNT(*) FROM " + table + " WHERE transactionId = ?",
                new Object[]{transactionId})) {
            return cursor.moveToFirst() && cursor.getInt(0) > 0;
        } catch (Throwable t) {
            return true; // fail-closed
        }
    }
}
