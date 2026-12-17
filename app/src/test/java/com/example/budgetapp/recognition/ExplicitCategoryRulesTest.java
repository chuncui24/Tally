package com.example.budgetapp.recognition;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import com.example.budgetapp.util.CategoryPresetDefinitions;

import org.junit.Test;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 平台显式分类字段（微信「账单分类」等）的提取、映射与启用树校验。
 */
public class ExplicitCategoryRulesTest {

    private Map<String, List<String>> expenseTree() {
        return CategoryPresetDefinitions.getPresetExpenseTree();
    }

    private Map<String, List<String>> incomeTree() {
        return CategoryPresetDefinitions.getPresetIncomeTree();
    }

    @Test public void extractsDeclaredCategoryFromSameLine() {
        assertEquals("投资理财", ExplicitCategoryRules.extractDeclared("交易成功\n账单分类 投资理财\n标签 请选择\n计入收支"));
        assertEquals("餐饮美食", ExplicitCategoryRules.extractDeclared("账单分类：餐饮美食"));
        assertEquals("交通出行", ExplicitCategoryRules.extractDeclared("交易分类: 交通出行"));
        // OCR 把标签和值黏成一行、没有分隔符时也要能取到
        assertEquals("投资理财", ExplicitCategoryRules.extractDeclared("交易成功\n账单分类投资理财\n计入收支"));
        // OCR 把同一行左侧噪声和字段名粘在一起
        assertEquals("投资理财", ExplicitCategoryRules.extractDeclared("我的消费图鉴 账单分类 投资理财"));
    }

    @Test public void extractsDeclaredCategoryWhenLabelAndValueSplitAcrossLines() {
        String raw = "交易成功\n账单分类\n投资理财\n标签\n请选择\n计入收支";
        assertEquals("投资理财", ExplicitCategoryRules.extractDeclared(raw));
    }

    @Test public void ignoresCategoryWordInsideOrdinaryUiCopy() {
        assertEquals("", ExplicitCategoryRules.extractDeclared("使用记账本，查看自定义分类、标签统计"));
        assertEquals("", ExplicitCategoryRules.extractDeclared("我的消费图鉴\n请选择\n更多"));
        // 只有「分类」后面的下一行是标签/按钮时不能误取
        assertEquals("", ExplicitCategoryRules.extractDeclared("分类\n标签 请选择"));
    }

    @Test public void declaredCategoryIgnoresPlaceholderValues() {
        assertEquals("", ExplicitCategoryRules.extractDeclared("账单分类 请选择"));
        assertEquals("", ExplicitCategoryRules.extractDeclared("账单分类：修改"));
    }

    @Test public void mapsWechatInvestmentToIncomeInvestmentSubcategory() {
        DefaultCategoryRules.Match m = ExplicitCategoryRules.resolve("投资理财", 1, incomeTree());
        assertNotNull(m);
        assertEquals("投资", m.category);
        assertEquals("理财收益", m.subCategory);
        assertEquals("投资理财", m.declared);
    }

    @Test public void mapsWechatCategoryNamesToExpenseSubcategories() {
        DefaultCategoryRules.Match food = ExplicitCategoryRules.resolve("餐饮美食", 0, expenseTree());
        assertEquals("餐饮", food.category);
        assertEquals("", food.subCategory);

        DefaultCategoryRules.Match shopping = ExplicitCategoryRules.resolve("日用百货", 0, expenseTree());
        assertEquals("购物", shopping.category);
        assertEquals("日用百货", shopping.subCategory);

        DefaultCategoryRules.Match car = ExplicitCategoryRules.resolve("爱车养车", 0, expenseTree());
        assertEquals("交通", car.category);
        assertEquals("车辆保养", car.subCategory);

        DefaultCategoryRules.Match charity = ExplicitCategoryRules.resolve("公益捐赠", 0, expenseTree());
        assertEquals("公益", charity.category);
        assertEquals("慈善捐款", charity.subCategory);
    }

    @Test public void resolvesHongbaoAndRewardByIncomeType() {
        DefaultCategoryRules.Match income = ExplicitCategoryRules.resolve("转账红包", 1, incomeTree());
        assertEquals("礼金", income.category);
        assertEquals("节日红包", income.subCategory);

        DefaultCategoryRules.Match expense = ExplicitCategoryRules.resolve("转账红包", 0, expenseTree());
        assertEquals("人情", expense.category);
        assertEquals("红包转账", expense.subCategory);

        DefaultCategoryRules.Match salary = ExplicitCategoryRules.resolve("工资薪酬", 1, incomeTree());
        assertEquals("工资", salary.category);
    }

    @Test public void investmentExpenseFallsBackToFinanceNotIncome() {
        DefaultCategoryRules.Match expense = ExplicitCategoryRules.resolve("投资理财", 0, expenseTree());
        assertNotNull(expense);
        assertEquals("金融", expense.category);
        assertEquals("", expense.subCategory);
    }

    @Test public void respectsDisabledCategoryOrSubcategory() {
        Map<String, List<String>> noInvestment = new HashMap<>(incomeTree());
        noInvestment.remove("投资");
        assertNull(ExplicitCategoryRules.resolve("投资理财", 1, noInvestment));

        Map<String, List<String>> customOnly = new HashMap<>();
        customOnly.put("自家分类", new ArrayList<>());
        assertNull(ExplicitCategoryRules.resolve("餐饮美食", 0, customOnly));

        Map<String, List<String>> noSubs = new HashMap<>();
        for (Map.Entry<String, List<String>> e : incomeTree().entrySet()) {
            noSubs.put(e.getKey(), new ArrayList<>());
        }
        DefaultCategoryRules.Match m = ExplicitCategoryRules.resolve("投资理财", 1, noSubs);
        assertNotNull(m);
        assertEquals("投资", m.category);
        assertEquals("", m.subCategory);
    }

    @Test public void genericOrUnknownDeclaredValuesDoNotOverrideBuiltInRules() {
        assertNull(ExplicitCategoryRules.resolve("其他", 0, expenseTree()));
        assertNull(ExplicitCategoryRules.resolve("未分类", 1, incomeTree()));
        assertNull(ExplicitCategoryRules.resolve("神秘新分类", 0, expenseTree()));
    }

    @Test public void matchUsesDeclaredFieldInRawText() {
        String raw = "交易成功\n付款方式 红包\n商品说明 体验金奖励发放\n账单分类 投资理财\n计入收支";
        DefaultCategoryRules.Match m = ExplicitCategoryRules.match(raw, 1, incomeTree());
        assertNotNull(m);
        assertEquals("投资", m.category);
        assertEquals("理财收益", m.subCategory);
        assertTrue(ExplicitCategoryRules.extractDeclared(raw).contains("投资理财"));
    }
}
