package com.example.budgetapp.database;

import androidx.annotation.NonNull;
import androidx.room.Entity;
import androidx.room.Index;
import androidx.room.PrimaryKey;

/**
 * 批次内单条已写入账单的关联与内容指纹。
 * 撤销时只有指纹完全一致的账单才会被删除，任何用户修改都会保留。
 */
@Entity(tableName = "import_batch_items", indices = {
        @Index("batchId"),
        @Index("state"),
        @Index(value = {"transactionId"}, unique = true)
})
public class ImportBatchItem {
    public static final int STATE_PENDING = 0;
    public static final int STATE_UNDONE = 1;
    public static final int STATE_KEPT = 2;

    @PrimaryKey(autoGenerate = true)
    public long id;

    public long batchId;
    public int transactionId;
    /** 导入写入后立刻计算的账单全部持久化字段指纹，用于识别后续用户修改。 */
    @NonNull
    public String rowFingerprint = "";
    public int state = STATE_PENDING;
    public long createdAt = 0L;
}
