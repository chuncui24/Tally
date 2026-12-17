package com.example.budgetapp.recognition;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;

import com.example.budgetapp.util.CategoryPresetDefinitions;

import org.junit.Test;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 分类识别准确率回归：覆盖本轮修复的错分、漏识别样例，以及不能被改错的既有样例。
 */
public class RecognitionAccuracyRegressionTest {

    private Map<String, List<String>> expenseTree() {
        return CategoryPresetDefinitions.getPresetExpenseTree();
    }

    private Map<String, List<String>> incomeTree() {
        return CategoryPresetDefinitions.getPresetIncomeTree();
    }

    private void assertExpense(String text, String category, String subCategory) {
        DefaultCategoryRules.Match m = DefaultCategoryRules.match(text, 0, expenseTree());
        assertNotNull("应识别: " + text, m);
        assertEquals("一级分类错误: " + text + " -> " + m.category + "/" + m.subCategory, category, m.category);
        assertEquals("二级分类错误: " + text + " -> " + m.category + "/" + m.subCategory, subCategory, m.subCategory);
    }

    private void assertIncome(String text, String category, String subCategory) {
        DefaultCategoryRules.Match m = DefaultCategoryRules.match(text, 1, incomeTree());
        assertNotNull("应识别: " + text, m);
        assertEquals("一级分类错误: " + text + " -> " + m.category + "/" + m.subCategory, category, m.category);
        assertEquals("二级分类错误: " + text + " -> " + m.category + "/" + m.subCategory, subCategory, m.subCategory);
    }

    @Test public void fixesPreviouslyMisclassifiedCompoundWords() {
        // 之前被「衣服」「洗衣」「充电」「手机」「租车」「罚款」「保险」等短词截胡的复合词。
        assertExpense("洗衣服", "服饰", "洗衣干洗");
        assertExpense("衣服干洗", "服饰", "洗衣干洗");
        assertExpense("改衣服", "服饰", "裁缝修补");
        assertExpense("洗衣粉", "购物", "个护清洁");
        assertExpense("餐巾纸", "购物", "个护清洁");

        // 「米粉」不能再落入育儿/奶粉辅食；婴儿米粉仍保持育儿。
        assertExpense("米粉", "餐饮", "");
        assertExpense("桂林米粉", "餐饮", "");
        assertExpense("螺蛳粉", "餐饮", "");
        assertExpense("婴儿米粉", "育儿", "奶粉辅食");
        assertExpense("宝宝米粉", "育儿", "奶粉辅食");

        assertExpense("充电线", "数码", "配件外设");
        assertExpense("充电头", "数码", "配件外设");
        assertExpense("手机膜", "数码", "配件外设");
        assertExpense("手机支架", "数码", "配件外设");
        assertExpense("咖啡机", "居家", "家具家电");

        assertExpense("出租车", "交通", "打车网约");
        assertExpense("出租车费", "交通", "打车网约");
        assertExpense("违章停车", "交通", "违章罚款");
        assertExpense("交通罚款", "交通", "违章罚款");

        assertExpense("保险箱", "购物", "家居用品");
    }

    @Test public void newlyRecognizedEverydayExpenses() {
        assertExpense("过路费", "交通", "停车过路");
        assertExpense("高速费", "交通", "停车过路");
        assertExpense("ETC", "交通", "停车过路");
        assertExpense("油费", "交通", "加油充电");
        assertExpense("补胎", "交通", "车辆保养");
        assertExpense("动车票", "交通", "火车高铁");
        assertExpense("船票", "交通", "机票船票");
        assertExpense("代驾", "交通", "打车网约");
        assertExpense("顺风车", "交通", "打车网约");

        assertExpense("小米手环", "数码", "配件外设");
        assertExpense("手机话费", "通讯", "手机话费");
        assertExpense("手机充值", "通讯", "手机话费");
        assertExpense("手机流量", "通讯", "流量包");
        assertExpense("手机贴膜", "数码", "维修贴膜");
        assertExpense("手机配件", "数码", "配件外设");
        assertExpense("电脑包", "购物", "箱包配饰");
        assertExpense("电脑椅", "居家", "家具家电");
        assertExpense("咖啡杯", "购物", "日用百货");
        assertExpense("水果刀", "购物", "日用百货");
        assertExpense("火锅底料", "餐饮", "买菜生鲜");
        assertExpense("剧本杀", "娱乐", "桌游密室");
        assertExpense("驾校", "教育", "网课培训");
        assertExpense("卫生院", "医疗", "挂号诊费");
        assertExpense("垃圾费", "居家", "物业费");
        assertExpense("保费", "金融", "商业保险");
        assertExpense("运动服", "运动", "运动装备");
        assertExpense("帐篷", "运动", "户外徒步");
        assertExpense("篮球", "运动", "运动装备");
        assertExpense("篮球场", "运动", "球类场馆");
        assertExpense("药店", "医疗", "买药保健");
        assertExpense("面巾纸", "购物", "个护清洁");
        assertExpense("野餐垫", "运动", "户外徒步");
        assertExpense("面粉", "餐饮", "买菜生鲜");
        assertExpense("粉饼", "购物", "美妆护肤");
        assertExpense("包子", "餐饮", "早餐");
        assertExpense("鸡蛋灌饼", "餐饮", "早餐");
        assertExpense("牛奶糖", "餐饮", "零食水果");
        assertExpense("药房", "医疗", "买药保健");
        assertExpense("医院", "医疗", "挂号诊费");
        assertExpense("挂号", "医疗", "挂号诊费");
        assertExpense("门诊", "医疗", "挂号诊费");
        assertExpense("疫苗", "医疗", "体检疫苗");
        assertExpense("拔牙", "医疗", "牙科眼科");
        assertExpense("眼镜店", "医疗", "牙科眼科");

        assertExpense("便利店", "购物", "日用百货");
        assertExpense("小卖部", "购物", "日用百货");
        assertExpense("菜市场", "餐饮", "买菜生鲜");
        assertExpense("网购", "购物", "网购拼单");
        assertExpense("拼单", "购物", "网购拼单");
        assertExpense("唯品会", "购物", "网购拼单");
        assertExpense("得物", "购物", "网购拼单");
        assertExpense("转转", "购物", "网购拼单");
        assertExpense("天猫国际", "购物", "网购拼单");
        assertExpense("抖音商城", "购物", "网购拼单");

        assertExpense("火锅", "餐饮", "聚餐");
        assertExpense("烧烤", "餐饮", "聚餐");
        assertExpense("快餐", "餐饮", "");
        assertExpense("饭店", "餐饮", "");
        assertExpense("面包", "餐饮", "");
        assertExpense("蛋糕", "餐饮", "零食水果");
        assertExpense("牛奶", "餐饮", "买菜生鲜");
        assertExpense("香烟", "餐饮", "烟酒茶");
        assertExpense("美团优选", "餐饮", "买菜生鲜");

        assertExpense("鲜花", "人情", "节日礼物");
        assertExpense("礼物", "人情", "节日礼物");
        assertExpense("份子钱", "人情", "婚礼份子");
        assertExpense("随礼", "人情", "婚礼份子");
        assertExpense("压岁钱", "人情", "红包转账");
        assertExpense("捐赠", "公益", "慈善捐款");
        assertExpense("缴税", "金融", "税费代缴");
        assertExpense("租房", "居家", "房租房贷");
        assertExpense("月供", "居家", "房租房贷");
        assertExpense("取暖费", "居家", "水电燃气");
        assertExpense("通讯费", "通讯", "手机话费");
        assertExpense("美发", "丽人", "理发造型");
        assertExpense("剪头发", "丽人", "理发造型");
        assertExpense("美睫", "丽人", "美甲美睫");
        assertExpense("邮费", "购物", "快递运费");

        assertExpense("书店", "教育", "书籍资料");
        assertExpense("图书", "教育", "书籍资料");
        assertExpense("补课", "教育", "网课培训");
        assertExpense("课程", "教育", "网课培训");
        assertExpense("演唱会", "娱乐", "电影演出");
        assertExpense("密室逃脱", "娱乐", "桌游密室");
        assertExpense("网吧", "娱乐", "休闲玩乐");
        assertExpense("景点", "旅游", "景点门票");
        assertExpense("B站", "娱乐", "影音会员");
        assertExpense("视频会员", "娱乐", "影音会员");

        // 只给出一级品类名时也能归到正确大类，二级留空不硬猜。
        assertExpense("数码", "数码", "");
        assertExpense("服饰", "服饰", "");
        assertExpense("运动", "运动", "");
        assertExpense("旅游", "旅游", "");
        assertExpense("旅行", "旅游", "");
        assertExpense("娱乐", "娱乐", "");
    }

    @Test public void newlyRecognizedIncomes() {
        assertIncome("租金", "经营", "房租收入");
        assertIncome("收租", "经营", "房租收入");
        assertIncome("分红", "投资", "理财收益");
        assertIncome("津贴", "工资", "津贴补贴");
        assertIncome("货款", "经营", "店铺营收");
        assertIncome("转转", "闲置", "二手转卖");
    }

    @Test public void preservesExistingCorrectClassifications() {
        assertExpense("瑞幸咖啡 拿铁", "餐饮", "咖啡饮品");
        assertExpense("美团外卖 牛肉面", "餐饮", "外卖");
        assertExpense("地铁通勤", "交通", "公交地铁");
        assertExpense("Steam 充值", "娱乐", "游戏充值");
        assertExpense("海底捞火锅", "餐饮", "聚餐");
        assertExpense("星巴克咖啡(国贸店)", "餐饮", "咖啡饮品");
        assertExpense("京东物流", "购物", "快递运费");
        assertExpense("网上国网", "居家", "水电燃气");
        assertExpense("OpenAI ChatGPT Plus", "数码", "AI 工具");
        assertExpense("七夕红包", "人情", "红包转账");
        assertExpense("哈啰单车骑行", "交通", "共享单车");
        assertExpense("皮蛋猫砂", "宠物", "猫砂用品");
        assertExpense("社保缴费", "金融", "税费代缴");
        assertExpense("学而思网课", "教育", "网课培训");

        assertIncome("七夕红包", "礼金", "节日红包");
        assertIncome("本月工资到账", "工资", "基本薪资");
        assertIncome("余额宝收益发放", "投资", "理财收益");
        assertIncome("保险理赔", "报销", "保险理赔");
        assertIncome("卖手机", "闲置", "数码出清");
    }

    @Test public void longerSpecificRuleWinsAndAmbiguousWordsStayUnclassified() {
        // 复合词/具体场景必须压过通用词。
        assertExpense("鲜花饼", "餐饮", "零食水果");
        assertExpense("演出服", "服饰", "上衣外套");
        assertExpense("演出门票", "娱乐", "电影演出");
        assertExpense("面包车", "交通", "");
        assertExpense("咖啡豆", "餐饮", "咖啡饮品");
        assertExpense("手机壳", "数码", "配件外设");
        assertExpense("手机维修", "数码", "维修贴膜");
        assertExpense("充电宝", "数码", "配件外设");
        assertExpense("充电桩", "交通", "加油充电");
        assertExpense("洗衣液", "购物", "个护清洁");
        assertExpense("宠物医院", "宠物", "宠物医疗");
        assertExpense("口腔医院", "医疗", "牙科眼科");
        assertExpense("儿童医院", "育儿", "儿童医疗");
        assertExpense("洗牙", "医疗", "牙科眼科");
        assertExpense("洗衣", "服饰", "洗衣干洗");

        // 歧义平台/品牌词继续不硬猜。
        assertNull(DefaultCategoryRules.match("苹果", 0, expenseTree()));
        assertNull(DefaultCategoryRules.match("小米", 0, expenseTree()));
        assertNull(DefaultCategoryRules.match("全家", 0, expenseTree()));
        assertNull(DefaultCategoryRules.match("星期六", 0, expenseTree()));
        assertNull(DefaultCategoryRules.match("樱桃", 0, expenseTree()));
        assertNull(DefaultCategoryRules.match("牛栏", 0, expenseTree()));
        assertNull(DefaultCategoryRules.match("美团", 0, expenseTree()));
        assertNull(DefaultCategoryRules.match("京东", 0, expenseTree()));
        assertNull(DefaultCategoryRules.match("淘宝", 0, expenseTree()));
    }

    @Test public void newRulesRespectDisabledTreeAndDisabledSubcategories() {
        Map<String, List<String>> noDigital = new HashMap<>(expenseTree());
        noDigital.remove("数码");
        assertNull(DefaultCategoryRules.match("手机膜", 0, noDigital));

        Map<String, List<String>> noFood = new HashMap<>(expenseTree());
        noFood.remove("餐饮");
        assertNull(DefaultCategoryRules.match("米粉", 0, noFood));

        Map<String, List<String>> noSubs = new HashMap<>();
        for (Map.Entry<String, List<String>> e : expenseTree().entrySet()) {
            noSubs.put(e.getKey(), new ArrayList<>());
        }
        DefaultCategoryRules.Match taxi = DefaultCategoryRules.match("出租车", 0, noSubs);
        assertNotNull(taxi);
        assertEquals("交通", taxi.category);
        assertEquals("", taxi.subCategory);

        DefaultCategoryRules.Match pharmacy = DefaultCategoryRules.match("药店", 0, noSubs);
        assertNotNull(pharmacy);
        assertEquals("医疗", pharmacy.category);
        assertEquals("", pharmacy.subCategory);
    }

    @Test public void explicitPlatformCategoryNamesCoverNewAliases() {
        Map<String, List<String>> exp = expenseTree();
        Map<String, List<String>> inc = incomeTree();

        DefaultCategoryRules.Match food = ExplicitCategoryRules.resolve("食品饮料", 0, exp);
        assertNotNull(food);
        assertEquals("餐饮", food.category);

        DefaultCategoryRules.Match study = ExplicitCategoryRules.resolve("学习培训", 0, exp);
        assertNotNull(study);
        assertEquals("教育", study.category);

        DefaultCategoryRules.Match telecom = ExplicitCategoryRules.resolve("通讯", 0, exp);
        assertNotNull(telecom);
        assertEquals("通讯", telecom.category);
        assertEquals("精确短分类名不能被「通讯缴费」反向包含", "", telecom.subCategory);

        DefaultCategoryRules.Match rent = ExplicitCategoryRules.resolve("房租", 0, exp);
        assertNotNull(rent);
        assertEquals("居家", rent.category);
        assertEquals("房租房贷", rent.subCategory);

        DefaultCategoryRules.Match office = ExplicitCategoryRules.resolve("办公", 0, exp);
        assertNotNull(office);
        assertEquals("办公", office.category);

        DefaultCategoryRules.Match beauty = ExplicitCategoryRules.resolve("美容", 0, exp);
        assertNotNull(beauty);
        assertEquals("丽人", beauty.category);

        DefaultCategoryRules.Match car = ExplicitCategoryRules.resolve("养车", 0, exp);
        assertNotNull(car);
        assertEquals("交通", car.category);
        assertEquals("车辆保养", car.subCategory);

        DefaultCategoryRules.Match rentIncome = ExplicitCategoryRules.resolve("房租收入", 1, inc);
        assertNotNull(rentIncome);
        assertEquals("经营", rentIncome.category);
        assertEquals("房租收入", rentIncome.subCategory);

        DefaultCategoryRules.Match dividend = ExplicitCategoryRules.resolve("分红", 1, inc);
        assertNotNull(dividend);
        assertEquals("投资", dividend.category);
        assertEquals("理财收益", dividend.subCategory);
    }
}
