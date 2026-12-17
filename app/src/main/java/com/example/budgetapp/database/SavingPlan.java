package com.example.budgetapp.database;

import androidx.room.Entity;
import androidx.room.Index;
import androidx.room.PrimaryKey;

/**
 * 可执行的存钱计划定义。全部金额用最小货币单位的整数（分）保存，避免递增规则累计产生浮点误差。
 */
@Entity(tableName = "saving_plans", indices = {
        @Index("status"),
        @Index("createdAt")
})
public class SavingPlan {
    public static final String RULE_FIXED = "FIXED";
    public static final String RULE_INCREASE = "INCREASE";
    public static final String RULE_DECREASE = "DECREASE";
    public static final String RULE_FLEXIBLE = "FLEXIBLE";

    public static final String FREQ_FLEXIBLE = "FLEXIBLE";
    public static final String FREQ_DAILY = "DAILY";
    public static final String FREQ_WEEKLY = "WEEKLY";
    public static final String FREQ_BIWEEKLY = "BIWEEKLY";
    public static final String FREQ_MONTHLY = "MONTHLY";
    public static final String FREQ_QUARTERLY = "QUARTERLY";
    public static final String FREQ_YEARLY = "YEARLY";

    public static final int STATUS_ACTIVE = 0;
    public static final int STATUS_PAUSED = 1;
    public static final int STATUS_COMPLETED = 2;
    public static final int STATUS_ARCHIVED = 3;

    @PrimaryKey(autoGenerate = true)
    public int id;

    public String name = "";
    /** FIXED / INCREASE / DECREASE / FLEXIBLE。 */
    public String ruleType = RULE_FIXED;
    /** 界面预设标识，仅用于展示；计算只依赖 ruleType/start/step/count/frequency。 */
    public String preset = "FIXED";
    /** FLEXIBLE 时无固定频率。 */
    public String frequency = FREQ_MONTHLY;
    public int periodCount = 0;
    public long startAmountCents = 0L;
    public long stepCents = 0L;
    public long targetCents = 0L;
    public String currencySymbol = "¥";
    /** 本地自然日 00:00 的时间戳。 */
    public long startDate = 0L;
    /** 0 表示只在计划内记一笔进度，不改资产余额。 */
    public int sourceAssetId = 0;
    public int targetAssetId = 0;
    public String note = "";
    public int status = STATUS_ACTIVE;
    public long createdAt = 0L;
    public long updatedAt = 0L;
}
