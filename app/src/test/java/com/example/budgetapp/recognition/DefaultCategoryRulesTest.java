package com.example.budgetapp.recognition;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import com.example.budgetapp.util.CategoryPresetDefinitions;

import org.junit.Test;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public class DefaultCategoryRulesTest {
    private Map<String, List<String>> expenseTree() {
        return CategoryPresetDefinitions.getPresetExpenseTree();
    }

    private Map<String, List<String>> incomeTree() {
        return CategoryPresetDefinitions.getPresetIncomeTree();
    }

    @Test public void builtinRuleCountsAreSubstantial() {
        // 识别数据不再只是空架子：预设同义词 + 1600+ 条高置信品牌/机构/通用品类规则，
        // 收入侧 139+ 条，并全部通过下面的目标分类合法性校验。
        int expenseSynonyms = CategoryPresetDefinitions.getPresetSynonymRules(0).size();
        assertTrue(expenseSynonyms >= 467);
        assertTrue(DefaultCategoryRules.getBrandRuleCount() >= 1600);
        assertEquals(expenseSynonyms + DefaultCategoryRules.getBrandRuleCount(),
                DefaultCategoryRules.getBuiltinRuleCount(0));
        assertTrue(DefaultCategoryRules.getBuiltinRuleCount(1) >= 139);
        assertEquals(CategoryPresetDefinitions.getPresetSynonymRules(1).size(),
                DefaultCategoryRules.getBuiltinRuleCount(1));
    }

    @Test public void everyBrandRuleTargetsAValidPresetCategory() {
        Map<String, List<String>> tree = expenseTree();
        for (com.example.budgetapp.util.CategoryRule rule : DefaultCategoryRules.getBrandRuleSnapshot()) {
            assertTrue("bad parent for " + rule.getKeyword() + ": " + rule.getCategory(),
                    CategoryPresetDefinitions.isValidPresetCategory(0, rule.getCategory()));
            if (rule.getSubCategory() != null && !rule.getSubCategory().isEmpty()) {
                assertTrue("bad sub for " + rule.getKeyword() + ": " + rule.getSubCategory(),
                        tree.get(rule.getCategory()).contains(rule.getSubCategory()));
            }
        }
    }

    @Test public void classifiesCommonMerchantsIntoPresetSubcategories() {
        DefaultCategoryRules.Match coffee = DefaultCategoryRules.match("瑞幸咖啡 拿铁", 0, expenseTree());
        assertNotNull(coffee);
        assertEquals("餐饮", coffee.category);
        assertEquals("咖啡饮品", coffee.subCategory);

        DefaultCategoryRules.Match takeout = DefaultCategoryRules.match("美团外卖 牛肉面", 0, expenseTree());
        assertEquals("餐饮", takeout.category);
        assertEquals("外卖", takeout.subCategory);

        DefaultCategoryRules.Match metro = DefaultCategoryRules.match("地铁通勤", 0, expenseTree());
        assertEquals("交通", metro.category);
        assertEquals("公交地铁", metro.subCategory);

        DefaultCategoryRules.Match game = DefaultCategoryRules.match("Steam 充值", 0, expenseTree());
        assertEquals("娱乐", game.category);
        assertEquals("游戏充值", game.subCategory);
    }

    @Test public void usesTypeToDisambiguateSameKeyword() {
        DefaultCategoryRules.Match exp = DefaultCategoryRules.match("七夕红包", 0, expenseTree());
        DefaultCategoryRules.Match inc = DefaultCategoryRules.match("七夕红包", 1, incomeTree());
        assertEquals("人情", exp.category);
        assertEquals("红包转账", exp.subCategory);
        assertEquals("礼金", inc.category);
        assertEquals("节日红包", inc.subCategory);
    }

    @Test public void incomeSalaryUsesIncomeTree() {
        DefaultCategoryRules.Match salary = DefaultCategoryRules.match("本月工资到账", 1, incomeTree());
        assertEquals("工资", salary.category);
        assertEquals("基本薪资", salary.subCategory);
        assertNull(DefaultCategoryRules.match("本月工资到账", 1, expenseTree()));
    }

    @Test public void respectsDisabledCategoriesAndCustomOnlyTrees() {
        Map<String, List<String>> customOnly = new HashMap<>();
        customOnly.put("自家分类", new ArrayList<>());
        assertNull(DefaultCategoryRules.match("瑞幸咖啡", 0, customOnly));

        Map<String, List<String>> noCoffeeParent = new HashMap<>(expenseTree());
        noCoffeeParent.remove("餐饮");
        assertNull(DefaultCategoryRules.match("瑞幸咖啡", 0, noCoffeeParent));
    }

    @Test public void disabledSubcategoriesFallBackToParent() {
        Map<String, List<String>> noSubs = new HashMap<>();
        for (Map.Entry<String, List<String>> e : expenseTree().entrySet()) {
            noSubs.put(e.getKey(), new ArrayList<>());
        }
        DefaultCategoryRules.Match coffee = DefaultCategoryRules.match("咖啡", 0, noSubs);
        assertNotNull(coffee);
        assertEquals("餐饮", coffee.category);
        assertEquals("", coffee.subCategory);
    }

    @Test public void genericDetectionOnlyMarksFallbackLikeNames() {
        assertTrue(DefaultCategoryRules.isGenericCategoryName("购物"));
        assertTrue(DefaultCategoryRules.isGenericCategoryName("其他"));
        assertTrue(DefaultCategoryRules.isGenericCategoryName(""));
        assertTrue(DefaultCategoryRules.isGenericCategoryName(null));
        assertFalse(DefaultCategoryRules.isGenericCategoryName("餐饮"));
        assertFalse(DefaultCategoryRules.isGenericCategoryName("医疗"));
    }

    @Test public void brandRulesRefineWellKnownMerchants() {
        DefaultCategoryRules.Match coffee = DefaultCategoryRules.match("星巴克咖啡(国贸店)", 0, expenseTree());
        assertEquals("餐饮", coffee.category);
        assertEquals("咖啡饮品", coffee.subCategory);

        DefaultCategoryRules.Match fastFood = DefaultCategoryRules.match("麦当劳(中关村店)", 0, expenseTree());
        assertEquals("餐饮", fastFood.category);
        assertEquals("", fastFood.subCategory);

        DefaultCategoryRules.Match fuel = DefaultCategoryRules.match("中国石化易捷便利店", 0, expenseTree());
        assertEquals("交通", fuel.category);
        assertEquals("加油充电", fuel.subCategory);

        DefaultCategoryRules.Match hotel = DefaultCategoryRules.match("携程旅行网", 0, expenseTree());
        assertEquals("旅游", hotel.category);
        assertEquals("酒店民宿", hotel.subCategory);

        DefaultCategoryRules.Match game = DefaultCategoryRules.match("米哈游 原神", 0, expenseTree());
        assertEquals("娱乐", game.category);
        assertEquals("游戏充值", game.subCategory);

        DefaultCategoryRules.Match utility = DefaultCategoryRules.match("网上国网", 0, expenseTree());
        assertEquals("居家", utility.category);
        assertEquals("水电燃气", utility.subCategory);

        DefaultCategoryRules.Match ai = DefaultCategoryRules.match("OpenAI ChatGPT Plus", 0, expenseTree());
        assertEquals("数码", ai.category);
        assertEquals("AI 工具", ai.subCategory);
    }

    @Test public void ambiguousPlatformAndInstitutionNamesAreNotForcedIntoOneCategory() {
        assertNull(DefaultCategoryRules.match("美团", 0, expenseTree()));
        assertNull(DefaultCategoryRules.match("京东", 0, expenseTree()));
        assertNull(DefaultCategoryRules.match("淘宝", 0, expenseTree()));
        DefaultCategoryRules.Match university = DefaultCategoryRules.match("中国石油大学学费", 0, expenseTree());
        assertNotNull(university);
        assertEquals("教育", university.category);
        DefaultCategoryRules.Match courier = DefaultCategoryRules.match("京东物流", 0, expenseTree());
        assertEquals("快递运费", courier.subCategory);
    }

    @Test public void expandedLifeRuleDataReachesPreviouslyUncoveredSubcategories() {
        assertEquals("餐饮", DefaultCategoryRules.match("海底捞火锅", 0, expenseTree()).category);
        assertEquals("聚餐", DefaultCategoryRules.match("海底捞火锅", 0, expenseTree()).subCategory);
        assertEquals("共享单车", DefaultCategoryRules.match("哈啰单车骑行", 0, expenseTree()).subCategory);
        assertEquals("猫砂用品", DefaultCategoryRules.match("皮蛋猫砂", 0, expenseTree()).subCategory);
        assertEquals("医美项目", DefaultCategoryRules.match("华韩医美 玻尿酸", 0, expenseTree()).subCategory);
        assertEquals("税费代缴", DefaultCategoryRules.match("社保缴费", 0, expenseTree()).subCategory);
        assertEquals("动漫周边", DefaultCategoryRules.match("泡泡玛特盲盒", 0, expenseTree()).subCategory);
        assertEquals("理财收益", DefaultCategoryRules.match("余额宝收益发放", 1, incomeTree()).subCategory);
        assertEquals("网课培训", DefaultCategoryRules.match("学而思网课", 0, expenseTree()).subCategory);
        assertEquals("宠物医疗", DefaultCategoryRules.match("瑞鹏宠物医院", 0, expenseTree()).subCategory);
    }

    @Test public void expandedRulesDoNotTurnAmbiguousFoodOrPlatformWordsIntoBrands() {
        // 这些词本身不是高置信品牌/品类，不能被扩表误收。
        assertNull(DefaultCategoryRules.match("苹果", 0, expenseTree()));
        assertNull(DefaultCategoryRules.match("小米", 0, expenseTree()));
        assertNull(DefaultCategoryRules.match("全家", 0, expenseTree()));
        assertNull(DefaultCategoryRules.match("星期六", 0, expenseTree()));
        assertNull(DefaultCategoryRules.match("樱桃", 0, expenseTree()));
        assertNull(DefaultCategoryRules.match("牛栏", 0, expenseTree()));
        assertNull(DefaultCategoryRules.match("美团", 0, expenseTree()));
    }
}
