package com.example.budgetapp.database;

import androidx.room.Entity;
import androidx.room.Index;
import androidx.room.PrimaryKey;

/** 一次到账如何分摊到具体账单；撤销时据此精确逆向。 */
@Entity(tableName = "reimbursement_claim_allocations", indices = {
        @Index("payoutId"),
        @Index("transactionId")
})
public class ReimbursementClaimAllocation {
    @PrimaryKey(autoGenerate = true)
    public long id;
    public long payoutId;
    public int transactionId;
    public long amountCents;
}
