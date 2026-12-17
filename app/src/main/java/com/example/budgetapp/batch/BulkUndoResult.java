package com.example.budgetapp.batch;

/** 撤销最近一次批量删除的结果。 */
public final class BulkUndoResult {
    public final boolean success;
    public final int restoredCount;
    public final int failedCount;
    public final String message;

    public BulkUndoResult(boolean success, int restoredCount, int failedCount, String message) {
        this.success = success;
        this.restoredCount = restoredCount;
        this.failedCount = failedCount;
        this.message = message == null ? "" : message;
    }

    public static BulkUndoResult succeeded(int restoredCount, String message) {
        return new BulkUndoResult(true, restoredCount, 0, message);
    }

    public static BulkUndoResult failure(int failedCount, String message) {
        return new BulkUndoResult(false, 0, Math.max(0, failedCount), message);
    }
}
