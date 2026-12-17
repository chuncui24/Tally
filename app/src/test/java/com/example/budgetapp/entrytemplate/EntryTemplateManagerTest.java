package com.example.budgetapp.entrytemplate;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import com.example.budgetapp.database.EntryTemplate;
import com.example.budgetapp.database.Transaction;

import org.junit.Test;

public class EntryTemplateManagerTest {
    private EntryTemplate valid() {
        EntryTemplate t = new EntryTemplate();
        t.id = 7;
        t.name = "早餐";
        t.type = 0;
        t.amount = 12.5;
        t.category = "餐饮";
        t.subCategory = "早餐";
        t.tags = "通勤，早餐, 早餐";
        t.excludeFromBudget = true;
        return t;
    }

    @Test public void validatesRequiredFields() {
        assertNull(EntryTemplateManager.validateForSave(valid()));
        EntryTemplate t = valid();
        t.name = "   ";
        assertNotNull(EntryTemplateManager.validateForSave(t));
        t = valid();
        t.category = "";
        assertNotNull(EntryTemplateManager.validateForSave(t));
        t = valid();
        t.amount = -1;
        assertNotNull(EntryTemplateManager.validateForSave(t));
    }

    @Test public void fixedAmountMayBeZeroMeaningAskAtRuntime() {
        EntryTemplate t = valid();
        t.amount = 0;
        assertNull(EntryTemplateManager.validateForSave(t));
    }

    @Test public void normalizesAndDeduplicatesTags() {
        assertEquals("通勤,早餐", EntryTemplateManager.normalizeTags("通勤，早餐, 早餐,#通勤"));
        assertEquals("", EntryTemplateManager.normalizeTags(" , ， # "));
    }

    @Test public void buildsIndependentTransactionFromTemplate() {
        EntryTemplate t = valid();
        Transaction tx = EntryTemplateManager.buildTransaction(
                t, 15.0, 3, 1700000000000L, 9L, "¥", "楼下包子铺", "加一杯豆浆 #早餐");
        assertTrue(tx.amount == 15.0);
        assertEquals(0, tx.type);
        assertEquals("餐饮", tx.category);
        assertEquals("早餐", tx.subCategory);
        assertEquals(3, tx.assetId);
        assertEquals(9L, tx.ledgerId);
        assertEquals("¥", tx.currencySymbol);
        assertEquals("楼下包子铺 · 加一杯豆浆 #早餐", tx.remark);
        assertTrue("内部 note 应为时间戳，避免触发旧版账户名匹配", tx.note.matches("\\d{2}-\\d{2} \\d{2}:\\d{2}"));
        assertFalse("模板名不能直接成为旧版还款匹配 note", tx.note.equals(t.name));
        assertEquals("通勤,早餐", tx.tags);
        assertTrue(tx.excludeFromBudget);
        assertTrue(tx.isSettled);
        assertTrue(tx.id == 0);
        assertEquals(7, t.id);
    }

    @Test public void incomeIgnoresExpenseOnlyBudgetFlag() {
        EntryTemplate t = valid();
        t.type = 1;
        Transaction tx = EntryTemplateManager.buildTransaction(
                t, 100.0, 0, 1700000000000L, 1L, "¥", "", "");
        assertFalse(tx.excludeFromBudget);
        assertEquals(1, tx.type);
        assertEquals("", tx.remark);
    }

    @Test(expected = IllegalArgumentException.class)
    public void refusesZeroPosting() {
        EntryTemplate t = valid();
        EntryTemplateManager.buildTransaction(t, 0.0, 0, 1L, 1L, "¥", "", "");
    }
}
