package com.example.budgetapp.database;

import androidx.room.Entity;
import androidx.room.Index;
import androidx.room.PrimaryKey;

/** 已确认的存钱/取钱事实记录。direction=1 表示存入，-1 表示取出。 */
@Entity(tableName = "saving_plan_entries", indices = {
        @Index("planId"),
        @Index("occurredAt"),
        @Index("transactionId")
})
public class SavingPlanEntry {
    @PrimaryKey(autoGenerate = true)
    public long id;

    public int planId;
    /** 固定/递增计划为期数（从 1 开始）；灵活计划为 0。 */
    public int periodIndex = 0;
    public long dueDate = 0L;
    public long amountCents = 0L;
    public int direction = 1;
    public long occurredAt = 0L;
    /** 真实转账生成的 transactions.id；只记进度时为 0。 */
    public int transactionId = 0;
    public String note = "";
    public long createdAt = 0L;
}
