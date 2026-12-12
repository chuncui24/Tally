package com.example.budgetapp.ui;

/**
 * 保存自动记账确认弹窗在“最小化到底部边缘”与“再次呼出”之间的草稿状态。
 */
public class AutoTrackConfirmState {
    public boolean active = false;
    public String amountText = "";
    public int type = 0; // 0支出, 1收入, 3负债, 4借出
    public String category = "";
    public String subCategory = null;
    public String customCategory = "";
    public String note = "";
    public String remark = "";
    public String targetObject = "";
    public int matchedAssetId = 0;
    public int selectedAssetId = -1; // -1 表示尚未手动选择，使用 matched/default
    public String currencySymbol = "¥";
    public String photoPath = null;
    public long transactionTime = 0L;
    public boolean excludeFromBudget = false;
    public boolean isReimbursable = false;

    private static AutoTrackConfirmState instance;

    public static synchronized AutoTrackConfirmState getInstance() {
        if (instance == null) {
            instance = new AutoTrackConfirmState();
        }
        return instance;
    }

    public synchronized void reset(double amount, int type, String category, String note,
                                   int matchedAssetId, String initialSymbol, long transactionTime) {
        this.active = true;
        this.amountText = String.valueOf(amount);
        this.type = type;
        this.category = category != null ? category : "";
        this.subCategory = null;
        this.customCategory = "";
        this.note = note != null ? note : "";
        this.remark = "";
        this.targetObject = "";
        this.matchedAssetId = matchedAssetId;
        this.selectedAssetId = -1;
        this.currencySymbol = initialSymbol != null ? initialSymbol : "¥";
        this.photoPath = null;
        this.transactionTime = transactionTime;
        this.excludeFromBudget = false;
        this.isReimbursable = false;
    }

    public synchronized void clear() {
        this.active = false;
        this.photoPath = null;
        this.subCategory = null;
        this.selectedAssetId = -1;
    }
}
