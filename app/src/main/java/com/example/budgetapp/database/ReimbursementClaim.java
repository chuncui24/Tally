package com.example.budgetapp.database;

import androidx.room.Entity;
import androidx.room.Index;
import androidx.room.PrimaryKey;

/**
 * 报销单：把多张待报销/部分已报销账单组织为一次向公司、保险或他人提交的报销。
 * 单笔账单仍由 Transaction.reimbursedAmount 记账，报销单不重复保存收支金额。
 */
@Entity(tableName = "reimbursement_claims", indices = {
        @Index("archived"),
        @Index("createdAt")
})
public class ReimbursementClaim {
    @PrimaryKey(autoGenerate = true)
    public int id;
    public String title = "";
    /** 报销对象，如公司、保险公司、项目组；仅作展示。 */
    public String payer = "";
    public String currencySymbol = "¥";
    public String note = "";
    /** 0 表示仍是草稿；>0 表示已提交时间。 */
    public long submittedAt = 0L;
    /** 所有关联账单抵扣完成后写入，撤销/追加后清零。 */
    public long settledAt = 0L;
    public boolean archived = false;
    public long createdAt = 0L;
    public long updatedAt = 0L;
}
