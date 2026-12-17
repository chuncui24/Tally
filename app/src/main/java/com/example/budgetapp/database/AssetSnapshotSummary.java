package com.example.budgetapp.database;

/** 资产快照按自然日 + 币种聚合后的趋势点。 */
public class AssetSnapshotSummary {
    public String snapshotDay;
    public String currencySymbol;
    public double totalAssets;
    public double totalLiabilities;
    public double netWorth;
}
