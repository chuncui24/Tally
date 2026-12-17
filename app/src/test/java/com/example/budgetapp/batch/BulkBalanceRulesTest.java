package com.example.budgetapp.batch;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class BulkBalanceRulesTest {

    @Test
    public void supportedTypesMatchBulkWhitelist() {
        assertTrue(BulkBalanceRules.isSupportedAssetType(0));
        assertTrue(BulkBalanceRules.isSupportedAssetType(1));
        assertTrue(BulkBalanceRules.isSupportedAssetType(2));
        assertFalse(BulkBalanceRules.isSupportedAssetType(3));
        assertFalse(BulkBalanceRules.isSupportedAssetType(4));

        assertTrue(BulkBalanceRules.isSupportedTransactionType(0));
        assertTrue(BulkBalanceRules.isSupportedTransactionType(1));
        assertFalse(BulkBalanceRules.isSupportedTransactionType(2));
        assertFalse(BulkBalanceRules.isSupportedTransactionType(3));
        assertFalse(BulkBalanceRules.isSupportedTransactionType(4));
    }

    @Test
    public void applyDeltaMirrorsFinanceViewModelForAllLegacyCombinations() {
        // 普通资产：支出/借出减少，收入/负债借入增加
        assertEquals(-100.0, BulkBalanceRules.applyDelta(0, 0, 100.0), 0.0);
        assertEquals(100.0, BulkBalanceRules.applyDelta(0, 1, 100.0), 0.0);
        assertEquals(100.0, BulkBalanceRules.applyDelta(0, 3, 100.0), 0.0);
        assertEquals(-100.0, BulkBalanceRules.applyDelta(0, 4, 100.0), 0.0);

        // 负债/借出：支出/借出增加，收入/负债借入减少
        for (int assetType : new int[]{1, 2}) {
            assertEquals(100.0, BulkBalanceRules.applyDelta(assetType, 0, 100.0), 0.0);
            assertEquals(-100.0, BulkBalanceRules.applyDelta(assetType, 1, 100.0), 0.0);
            assertEquals(-100.0, BulkBalanceRules.applyDelta(assetType, 3, 100.0), 0.0);
            assertEquals(100.0, BulkBalanceRules.applyDelta(assetType, 4, 100.0), 0.0);
        }

        // 转账不动余额；理财(3)/分期(4)账户不被此函数修改
        assertEquals(0.0, BulkBalanceRules.applyDelta(0, 2, 100.0), 0.0);
        assertEquals(0.0, BulkBalanceRules.applyDelta(1, 2, 100.0), 0.0);
        assertEquals(0.0, BulkBalanceRules.applyDelta(3, 0, 100.0), 0.0);
        assertEquals(0.0, BulkBalanceRules.applyDelta(4, 1, 100.0), 0.0);
        assertEquals(0.0, BulkBalanceRules.applyDelta(-1, 0, 100.0), 0.0);
    }

    @Test
    public void revertDeltaIsOppositeOfApplyDeltaForSupportedBulkCases() {
        for (int assetType = 0; assetType <= 2; assetType++) {
            for (int txType = 0; txType <= 1; txType++) {
                double apply = BulkBalanceRules.applyDelta(assetType, txType, 66.6);
                double revert = BulkBalanceRules.revertDelta(assetType, txType, 66.6);
                assertEquals(-apply, revert, 0.0);
            }
        }
        // 典型场景：普通资产支出 100 → 删除时加回 100
        assertEquals(100.0, BulkBalanceRules.revertDelta(0, 0, 100.0), 0.0);
        // 信用卡支出 100 → 删除时减回 100
        assertEquals(-100.0, BulkBalanceRules.revertDelta(1, 0, 100.0), 0.0);
        // 普通资产收入 50 → 删除时扣回 50
        assertEquals(-50.0, BulkBalanceRules.revertDelta(0, 1, 50.0), 0.0);
        // 不支持的资产类型返回 +0.0，不会意外改余额
        assertEquals(0.0, BulkBalanceRules.revertDelta(3, 0, 100.0), 0.0);
    }

    @Test
    public void noteLinkedBalanceRevertsOnDeleteAndReappliesWithClampOnUndo() {
        // 删除：加回不封顶
        assertEquals(150.0, BulkBalanceRules.revertNoteLinkedBalance(50.0, 100.0), 0.0);
        assertEquals(100.0, BulkBalanceRules.revertNoteLinkedBalance(0.0, 100.0), 0.0);

        // 撤销删除（重新应用）：扣回并 clamp 到 0
        assertEquals(50.0, BulkBalanceRules.applyNoteLinkedBalance(150.0, 100.0), 0.0);
        assertEquals(0.0, BulkBalanceRules.applyNoteLinkedBalance(30.0, 100.0), 0.0);
        assertEquals(0.0, BulkBalanceRules.applyNoteLinkedBalance(100.0, 100.0), 0.0);
        assertEquals(25.0, BulkBalanceRules.applyNoteLinkedBalance(125.0, 100.0), 0.0);
    }

    @Test
    public void deleteThenUndoRoundTripsExactAssetAndNoteLinkedBalances() {
        // 普通资产 1000，支出 200 关联该账户；同时该备注匹配一个负债账户（余额 50）。
        double assetBalance = 1000.0;
        double liabilityBalance = 50.0;
        double amount = 200.0;

        // 删除：revertAssetBalance → +200；备注负债 → +200 (不 clamp)
        double afterDeleteAsset = assetBalance + BulkBalanceRules.revertDelta(0, 0, amount);
        double afterDeleteLiability = BulkBalanceRules.revertNoteLinkedBalance(liabilityBalance, amount);
        assertEquals(1200.0, afterDeleteAsset, 0.0);
        assertEquals(250.0, afterDeleteLiability, 0.0);

        // 撤销：applyAssetBalance → -200；备注负债 → -200 且 clamp 0
        double afterUndoAsset = afterDeleteAsset + BulkBalanceRules.applyDelta(0, 0, amount);
        double afterUndoLiability = BulkBalanceRules.applyNoteLinkedBalance(afterDeleteLiability, amount);
        assertEquals(assetBalance, afterUndoAsset, 0.0);
        assertEquals(liabilityBalance, afterUndoLiability, 0.0);
    }

    @Test
    public void undoClampHandlesLiabilityAlreadyLowerThanAmount() {
        // 删除时负债余额从 10 加回 100 → 110；期间用户又还款使余额降到 30，再撤销删除时 clamp 0。
        double afterDelete = BulkBalanceRules.revertNoteLinkedBalance(10.0, 100.0);
        assertEquals(110.0, afterDelete, 0.0);
        assertEquals(0.0, BulkBalanceRules.applyNoteLinkedBalance(30.0, 100.0), 0.0);
    }
}
