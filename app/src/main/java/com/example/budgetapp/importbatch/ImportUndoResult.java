package com.example.budgetapp.importbatch;

/** 按导入批次撤销的结果。 */
public class ImportUndoResult {
    public final boolean success;
    public final int undoneCount;
    public final int keptCount;
    public final String message;

    public ImportUndoResult(boolean success, int undoneCount, int keptCount, String message) {
        this.success = success;
        this.undoneCount = undoneCount;
        this.keptCount = keptCount;
        this.message = message == null ? "" : message;
    }

    public static ImportUndoResult failure(String message) {
        return new ImportUndoResult(false, 0, 0, message);
    }
}
