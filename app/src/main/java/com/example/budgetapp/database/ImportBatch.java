package com.example.budgetapp.database;

import androidx.annotation.NonNull;
import androidx.room.Entity;
import androidx.room.Index;
import androidx.room.PrimaryKey;

/**
 * 一次“解析确认后写入”的导入批次。
 *
 * <p>批次只描述本地导入历史与撤销状态，不参与备份恢复；覆盖式恢复（WebDAV 整库覆盖）会清空
 * 导入批次，避免旧批次错误地指向被替换后的账单。</p>
 */
@Entity(tableName = "import_batches", indices = {
        @Index("createdAt"),
        @Index("status")
})
public class ImportBatch {
    /** 仍可撤销未修改账单。 */
    public static final int STATUS_ACTIVE = 0;
    /** 已执行过撤销，但仍有被修改/受关联保护的账单保留。 */
    public static final int STATUS_PARTIAL = 1;
    /** 批次内账单均已由本次撤销删除。 */
    public static final int STATUS_UNDONE = 2;

    @PrimaryKey(autoGenerate = true)
    public long id;

    @NonNull
    public String sourceName = "";
    @NonNull
    public String fileName = "";
    @NonNull
    public String fileHash = "";
    public long createdAt = 0L;
    /** 解析出的候选账单总数（未扣除重复）。 */
    public int totalRows = 0;
    /** 实际写入的账单数。 */
    public int insertedCount = 0;
    /** 因重复或无效被跳过的数量。 */
    public int skippedCount = 0;
    /** 已通过本批次撤销删除的累计数量。 */
    public int undoneCount = 0;
    public int status = STATUS_ACTIVE;
    public long undoneAt = 0L;
    @NonNull
    public String summary = "";
}
