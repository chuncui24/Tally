package com.example.budgetapp.batch;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

/** 批量修改结果：成功 / 跳过 / 失败数量、消息与跳过原因统计。 */
public final class BulkEditResult {
    public final int successCount;
    public final int skippedCount;
    public final int failedCount;
    public final String message;
    /** 跳过原因 -> 笔数（保持首次出现顺序，不可变）。 */
    public final Map<String, Integer> skippedReasons;

    public BulkEditResult(int successCount, int skippedCount, int failedCount,
                          String message, Map<String, Integer> skippedReasons) {
        this.successCount = successCount;
        this.skippedCount = skippedCount;
        this.failedCount = failedCount;
        this.message = message == null ? "" : message;
        this.skippedReasons = skippedReasons == null || skippedReasons.isEmpty()
                ? Collections.emptyMap()
                : Collections.unmodifiableMap(new LinkedHashMap<>(skippedReasons));
    }

    public static BulkEditResult empty(String message) {
        return new BulkEditResult(0, 0, 0, message, null);
    }

    public static BulkEditResult failure(int failedCount, String message) {
        return new BulkEditResult(0, 0, Math.max(0, failedCount), message, null);
    }

    public boolean isFailed() {
        return failedCount > 0;
    }
}
