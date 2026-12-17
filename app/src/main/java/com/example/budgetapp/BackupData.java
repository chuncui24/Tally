package com.example.budgetapp;

import com.example.budgetapp.database.AssetAccount;
import com.example.budgetapp.database.AssetSnapshot;
import com.example.budgetapp.database.BigItem;
import com.example.budgetapp.database.EntryTemplate;
import com.example.budgetapp.database.Goal;
import com.example.budgetapp.database.LedgerEntity;
import com.example.budgetapp.database.LedgerMemberEntity;
import com.example.budgetapp.database.SplitExpenseEntity;
import com.example.budgetapp.database.Transaction;
import com.example.budgetapp.database.RenewalItem;
import com.example.budgetapp.database.RecurringRule;
import com.example.budgetapp.database.ReimbursementClaim;
import com.example.budgetapp.database.ReimbursementClaimAllocation;
import com.example.budgetapp.database.ReimbursementClaimItem;
import com.example.budgetapp.database.ReimbursementClaimPayout;
import com.example.budgetapp.database.SavingPlan;
import com.example.budgetapp.database.SavingPlanEntry;

import java.util.List;
import java.util.Map;
import java.util.Set;

public class BackupData {
    public int version = 10; // v10：报销单分组/到账/分摊；老备份缺省字段为 null
    public long createTime;

    public List<LedgerEntity> ledgers; // 【新增】多账本列表（老版本备份为 null）
    public List<LedgerMemberEntity> aaMembers; // 【新增】AA 账本成员列表
    public List<SplitExpenseEntity> aaExpenses; // 【新增】AA 分摊账单列表
    public List<AssetAccount> assets;
    public List<String> expenseCategories;
    public List<String> incomeCategories;
    public Map<String, List<String>> subCategoryMap;
    public List<Goal> goals;
    public List<BigItem> bigItems; // 【新增】我的大件列表
    public List<RecurringRule> recurringRules; // 【新增】周期记账规则
    public List<EntryTemplate> entryTemplates;
    public List<SavingPlan> savingPlans;
    public List<SavingPlanEntry> savingPlanEntries;
    public List<AssetSnapshot> assetSnapshots;
    public List<ReimbursementClaim> reimbursementClaims;
    public List<ReimbursementClaimItem> reimbursementClaimItems;
    public List<ReimbursementClaimPayout> reimbursementClaimPayouts;
    public List<ReimbursementClaimAllocation> reimbursementClaimAllocations;

    public AssistantConfigData assistantConfig;
    public List<String> autoAssetRules;
    public List<RenewalItem> renewalList;

    // 【修复】记录数据类型，防止导入后 SharedPreferences 抛出 ClassCastException
    public Map<String, PrefItem> appPreferences;

    public List<Transaction> records;

    public BackupData() {}

    public BackupData(List<Transaction> records, List<AssetAccount> assets, List<Goal> goals) {
        this.createTime = System.currentTimeMillis();
        this.records = records;
        this.assets = assets;
        this.goals = goals;
    }

    // 保留旧的 2 个参数的构造方法（供微信、支付宝等外部账单导入使用）
    public BackupData(List<Transaction> records, List<AssetAccount> assets) {
        this.records = records;
        this.assets = assets;
    }
    public static class AssistantConfigData {
        public boolean enableAutoTrack;
        public boolean enableRefund;
        public boolean enableAssets;
        public int defaultAssetId;
        public Set<String> expenseKeywords;
        public Set<String> incomeKeywords;
        public float weekdayRate;
        public float holidayRate;
        public float monthlyBaseSalary;
    }

    // 【新增】用来包裹配置类型和值的静态类
    public static class PrefItem {
        public String type;
        public String value;
        public PrefItem() {}
        public PrefItem(String type, String value) {
            this.type = type;
            this.value = value;
        }
    }
}
