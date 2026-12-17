package com.example.budgetapp.database;

import androidx.room.Entity;
import androidx.room.Index;
import androidx.room.PrimaryKey;

/**
 * 可复用的手动记账预设。模板只保存“怎么记”，不会自己扣款或自动生成账单。
 * 周期自动入账仍由 RecurringRule 管理，两者故意分开。
 */
@Entity(tableName = "entry_templates", indices = {
        @Index("lastUsedAt"),
        @Index("archived")
})
public class EntryTemplate {
    @PrimaryKey(autoGenerate = true)
    public int id;

    public String name = "";
    /** 0=支出，1=收入。资产互转不在这里做模板，避免与存钱计划/周期任务混用。 */
    public int type = 0;
    /** 0 表示每次记账时再输入金额。 */
    public double amount = 0.0;
    public String category = "";
    public String subCategory = "";
    /** 0 表示不指定账户。 */
    public int assetId = 0;
    public String currencySymbol = "¥";
    /** 逗号分隔的标签名，不含 #。 */
    public String tags = "";
    public String note = "";
    public String remark = "";
    public boolean excludeFromBudget = false;
    public int usageCount = 0;
    public long lastUsedAt = 0L;
    public int sortOrder = 0;
    public long createdAt = 0L;
    public long updatedAt = 0L;
    /** 归档而不是物理删除，历史账单不会引用模板，因此这里只影响选择列表。 */
    public boolean archived = false;
}
