package com.example.budgetapp.batch;

/**
 * 批量删除 / 撤销时使用的资产余额纯计算规则，严格镜像 FinanceViewModel 的
 * applyAssetBalance、revertAssetBalance 与备注关联负债/借出账户的加减规则。
 *
 * <p>放在独立类中是为了能用普通 JVM 单元测试逐条锁定余额方向与 clamp 行为。</p>
 */
public final class BulkBalanceRules {

    private BulkBalanceRules() {
    }

    /** 批量操作只允许直接改动普通资产(0)、负债(1)、借出(2)账户。 */
    public static boolean isSupportedAssetType(int assetType) {
        return assetType == 0 || assetType == 1 || assetType == 2;
    }

    /** 批量删除 / 撤销只处理已结算的收入(1)与支出(0)。 */
    public static boolean isSupportedTransactionType(int transactionType) {
        return transactionType == 0 || transactionType == 1;
    }

    /**
     * 账单“生效/重新应用”时，assetId 直连账户的余额增量。
     * 镜像 FinanceViewModel.applyAssetBalance：
     * - 普通资产(type 0)：支出/借出减少，收入/负债借入增加；
     * - 负债(type 1)与借出(type 2)：支出/借出增加，收入/负债借入减少；
     * - 理财(3)、分期(4)、转账(2)以及未知类型：不动余额，返回 0。
     */
    public static double applyDelta(int assetType, int transactionType, double amount) {
        switch (assetType) {
            case 0:
                if (transactionType == 0 || transactionType == 4) return -amount;
                if (transactionType == 1 || transactionType == 3) return amount;
                return 0.0;
            case 1:
            case 2:
                if (transactionType == 0 || transactionType == 4) return amount;
                if (transactionType == 1 || transactionType == 3) return -amount;
                return 0.0;
            default:
                return 0.0;
        }
    }

    /**
     * 账单“撤回/删除”时，assetId 直连账户的余额增量。
     * 镜像 FinanceViewModel.revertAssetBalance，恰好是 applyDelta 的相反数。
     */
    public static double revertDelta(int assetType, int transactionType, double amount) {
        double delta = applyDelta(assetType, transactionType, amount);
        return delta == 0.0 ? 0.0 : -delta;
    }

    /**
     * 应用“备注精确匹配负债/借出账户名”的影响（新增账单或撤销删除时重新应用）：
     * 余额减少 amount，并 clamp 到不小于 0。镜像 applyAssetBalance 分支中的
     * amount -= tx.amount; if (amount <= 0) amount = 0。
     */
    public static double applyNoteLinkedBalance(double balance, double amount) {
        return Math.max(0.0, balance - amount);
    }

    /**
     * 回退“备注精确匹配负债/借出账户名”的影响（删除账单时）：
     * 余额加回 amount，不设上限。镜像 updateTransactionWithAssetSync 撤回旧账单时的 amount += tx.amount。
     */
    public static double revertNoteLinkedBalance(double balance, double amount) {
        return balance + amount;
    }
}
