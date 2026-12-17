package com.example.budgetapp.batch;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

/** 批量删除结果：已删除 / 不可删除跳过 / 失败数量、原因统计与撤销信息。 */
public final class BulkDeleteResult {
    public final int deletedCount;
    public final int skippedCount;
    public final int failedCount;
    public final String message;
    /** 不可删除原因 -> 笔数（保持首次出现顺序，不可变）。 */
    public final Map<String, Integer> skippedReasons;
    /** 本次删除是否留下可在 5 分钟内撤销的内存快照。 */
    public final boolean undoAvailable;
    /** 撤销截止时间（System.currentTimeMillis 基准）；不可撤销时为 0。 */
    public final long undoExpiresAtMillis;

    public BulkDeleteResult(int deletedCount, int skippedCount, int failedCount, String message,
                            Map<String, Integer> skippedReasons,
                            boolean undoAvailable, long undoExpiresAtMillis) {
        this.deletedCount = deletedCount;
        this.skippedCount = skippedCount;
        this.failedCount = failedCount;
        this.message = message == null ? "" : message;
        this.skippedReasons = skippedReasons == null || skippedReasons.isEmpty()
                ? Collections.emptyMap()
                : Collections.unmodifiableMap(new LinkedHashMap<>(skippedReasons));
        this.undoAvailable = undoAvailable;
        this.undoExpiresAtMillis = undoAvailable ? undoExpiresAtMillis : 0L;
    }

    public static BulkDeleteResult empty(String message) {
        return new BulkDeleteResult(0, 0, 0, message, null, false, 0L);
    }

    public static BulkDeleteResult failure(int failedCount, String message) {
        return new BulkDeleteResult(0, 0, Math.max(0, failedCount), message, null, false, 0L);
    }

    public BulkDeleteResult withUndo(boolean available, long expiresAtMillis) {
        return new BulkDeleteResult(deletedCount, skippedCount, failedCount, message,
                skippedReasons, available, expiresAtMillis);
    }

    public boolean isFailed() {
        return failedCount > 0;
    }
}
