package com.example.budgetapp.database;

import androidx.room.Entity;
import androidx.room.Index;
import androidx.room.PrimaryKey;

/** 账单与报销单的关联。一张账单最多属于一张报销单。 */
@Entity(tableName = "reimbursement_claim_items", indices = {
        @Index("claimId"),
        @Index(value = {"transactionId"}, unique = true)
})
public class ReimbursementClaimItem {
    @PrimaryKey(autoGenerate = true)
    public long id;
    public int claimId;
    public int transactionId;
    public long addedAt = 0L;
}
