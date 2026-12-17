package com.example.budgetapp.database;

/** 报销单列表聚合投影：总额/已抵扣/待收均来自关联账单，不另行累计避免双记账。 */
public class ReimbursementClaimSummary {
    public int id;
    public String title;
    public String payer;
    public String currencySymbol;
    public String note;
    public long submittedAt;
    public long settledAt;
    public boolean archived;
    public long createdAt;
    public long updatedAt;
    public int itemCount;
    public double totalAmount;
    public double reimbursedAmount;
    public double remainingAmount;
}
