package com.example.budgetapp.database;

import androidx.room.Entity;
import androidx.room.Index;
import androidx.room.PrimaryKey;

/**
 * 某账户在某个本地自然日的余额事实快照。
 * balance 保留账户原币种数值；netContribution 是按现有总资产口径计算的带符号贡献。
 */
@Entity(tableName = "asset_snapshots", indices = {
        @Index(value = {"accountId", "snapshotDay"}, unique = true),
        @Index("snapshotDay"),
        @Index("currencySymbol")
})
public class AssetSnapshot {
    @PrimaryKey(autoGenerate = true)
    public long id;

    public int accountId;
    public String accountName = "";
    /** 与 AssetAccount.type 一致：0资产、1负债、2借出、3理财、4分期。 */
    public int accountType;
    public String snapshotDay = "";
    public String currencySymbol = "¥";
    /** 原始账户的余额/剩余待还，不取绝对值前的符号约定。 */
    public double balance = 0.0;
    /** 计入净资产时带符号：资产/理财/借出为正，负债/分期为负。 */
    public double netContribution = 0.0;
    public boolean included = true;
    /** 同一天账户被删除后标为 false，但历史日期的记录仍保持 true。 */
    public boolean active = true;
    public long capturedAt = 0L;
    /** AUTO / MANUAL。 */
    public String source = "AUTO";
}
