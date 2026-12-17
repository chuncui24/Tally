package com.example.budgetapp.database;

import androidx.room.Entity;
import androidx.room.Index;
import androidx.room.PrimaryKey;

/** 报销单上的一次到账（可多次、部分到账）。金额为最小货币单位整数。 */
@Entity(tableName = "reimbursement_claim_payouts", indices = {
        @Index("claimId"),
        @Index("receivedAt")
})
public class ReimbursementClaimPayout {
    @PrimaryKey(autoGenerate = true)
    public long id;
    public int claimId;
    public long amountCents;
    /** 0 表示只做核销记录，不更新资产账户。 */
    public int assetId = 0;
    public long receivedAt = 0L;
    public String note = "";
    public long createdAt = 0L;
}
