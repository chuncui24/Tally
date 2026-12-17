package com.example.budgetapp.batch;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import com.example.budgetapp.database.Transaction;

import org.junit.Test;

public class BulkEditSpecTest {

    private static Transaction sample() {
        Transaction tx = new Transaction(1_700_000_000_000L, 0, "餐饮", 25.50, "12-17 09:00", "旧备注");
        tx.id = 7;
        tx.assetId = 3;
        tx.ledgerId = 2L;
        tx.currencySymbol = "$";
        tx.photoPath = "photo.jpg";
        tx.subCategory = "旧二级";
        tx.targetObject = "某对象";
        tx.reimburseStatus = Transaction.REIMBURSE_PENDING;
        tx.reimbursedAmount = 5.0;
        tx.reimburseTime = 1234L;
        tx.reimburseAssetId = 9;
        tx.amortizeMonths = 6;
        tx.recurringRuleId = 11;
        tx.scheduledExecuteTime = 99L;
        tx.tags = "旧标签,保留";
        tx.excludeFromBudget = false;
        return tx;
    }

    @Test
    public void noSwitchEnabledIsRejected() {
        BulkEditSpec spec = new BulkEditSpec();
        assertFalse(spec.hasAnyEdit());
        assertNotNull(spec.validate());

        spec.hasTags = true;
        spec.tags = "";
        assertTrue(spec.hasAnyEdit());
        // 清空标签是合法操作，不能要求非空。
        assertNull(spec.validate());
    }

    @Test
    public void categoryRequiresNonBlankValueWhenEnabled() {
        BulkEditSpec spec = new BulkEditSpec();
        spec.hasCategory = true;
        spec.category = "   ";
        assertNotNull(spec.validate());

        spec.category = " 交通 ";
        assertNull(spec.validate());
    }

    @Test
    public void appliesOnlyEnabledFieldsAndPreservesProtectedColumns() {
        Transaction tx = sample();
        BulkEditSpec spec = new BulkEditSpec();
        spec.hasCategory = true;
        spec.category = " 新分类 ";
        spec.hasSubCategory = true;
        spec.subCategory = " 新二级 ";
        spec.hasTags = true;
        spec.tags = "#旅行, 摄影,旅行，美食,, ";
        spec.hasRemark = true;
        spec.remark = " 新备注 ";
        spec.hasExcludeFromBudget = true;
        spec.excludeFromBudget = true;

        assertNull(spec.validate());
        spec.applyTo(tx);

        assertEquals("新分类", tx.category);
        assertEquals("新二级", tx.subCategory);
        assertEquals("旅行,摄影,美食", tx.tags);
        assertEquals("新备注", tx.remark);
        assertTrue(tx.excludeFromBudget);

        // 受保护字段全部保持原样
        assertEquals(7, tx.id);
        assertEquals(1_700_000_000_000L, tx.date);
        assertEquals(0, tx.type);
        assertEquals(25.50, tx.amount, 0.0);
        assertEquals("12-17 09:00", tx.note);
        assertEquals(3, tx.assetId);
        assertEquals("$", tx.currencySymbol);
        assertEquals("photo.jpg", tx.photoPath);
        assertEquals("某对象", tx.targetObject);
        assertEquals(Transaction.REIMBURSE_PENDING, tx.reimburseStatus);
        assertEquals(5.0, tx.reimbursedAmount, 0.0);
        assertEquals(1234L, tx.reimburseTime);
        assertEquals(9, tx.reimburseAssetId);
        assertEquals(6, tx.amortizeMonths);
        assertEquals(11, tx.recurringRuleId);
        assertEquals(99L, tx.scheduledExecuteTime);
        assertEquals(2L, tx.ledgerId);
        assertTrue(tx.isSettled);
    }

    @Test
    public void disabledFieldsKeepOldValuesEvenWithNewValuesFilledIn() {
        Transaction tx = sample();
        BulkEditSpec spec = new BulkEditSpec();
        spec.category = "不应写入的分类";
        spec.subCategory = "不应写入的二级";
        spec.tags = "不应写入的标签";
        spec.remark = "不应写入的备注";
        spec.excludeFromBudget = true;
        // 五个开关全部保持 false
        assertNotNull(spec.validate());

        spec.applyTo(tx);

        assertEquals("餐饮", tx.category);
        assertEquals("旧二级", tx.subCategory);
        assertEquals("旧标签,保留", tx.tags);
        assertEquals("旧备注", tx.remark);
        assertFalse(tx.excludeFromBudget);
    }

    @Test
    public void emptyValuesClearSubCategoryTagsAndRemarkButNotCategory() {
        Transaction tx = sample();
        BulkEditSpec spec = new BulkEditSpec();
        spec.hasSubCategory = true;
        spec.subCategory = "   ";
        spec.hasTags = true;
        spec.tags = " , # , ， ";
        spec.hasRemark = true;
        spec.remark = "";
        assertNull(spec.validate());

        spec.applyTo(tx);

        assertEquals("餐饮", tx.category);
        assertEquals("", tx.subCategory);
        assertEquals("", tx.tags);
        assertEquals("", tx.remark);
    }

    @Test
    public void tagsAreCappedAtFiveAndDeduplicatedInOrder() {
        Transaction tx = sample();
        BulkEditSpec spec = new BulkEditSpec();
        spec.hasTags = true;
        spec.tags = "一,二,三,四,五,六,二,#三";
        spec.applyTo(tx);
        assertEquals("一,二,三,四,五", tx.tags);
    }

    @Test
    public void excludeFromBudgetCanBeSetBackToFalseAndCopyIsIndependent() {
        BulkEditSpec original = new BulkEditSpec();
        original.hasExcludeFromBudget = true;
        original.excludeFromBudget = true;
        BulkEditSpec copy = original.copy();
        original.excludeFromBudget = false;
        copy.hasRemark = true;
        copy.remark = "仅副本";

        Transaction tx = sample();
        tx.excludeFromBudget = true;
        BulkEditSpec onlyFalse = new BulkEditSpec();
        onlyFalse.hasExcludeFromBudget = true;
        onlyFalse.excludeFromBudget = false;
        onlyFalse.applyTo(tx);
        assertFalse(tx.excludeFromBudget);

        Transaction tx2 = sample();
        copy.applyTo(tx2);
        assertEquals("仅副本", tx2.remark);
        assertFalse("原始 Spec 没有启用备注开关，副本改动不能反向影响", original.hasRemark);
        assertFalse(original.excludeFromBudget);
    }
}
