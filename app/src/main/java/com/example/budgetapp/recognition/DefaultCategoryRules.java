package com.example.budgetapp.recognition;

import android.content.Context;

import com.example.budgetapp.util.CategoryManager;
import com.example.budgetapp.util.CategoryPresetDefinitions;
import com.example.budgetapp.util.CategoryRule;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * 内置的确定性“商户文本 → 分类”兜底。
 * 只在用户未配置命中规则、且现有分类是空/泛化兜底时使用；不会覆盖用户规则、有效的向量预测或云端模型给出的明确分类。
 */
public final class DefaultCategoryRules {
    private DefaultCategoryRules() {}

    private static final List<CategoryRule> EXPENSE_RULES =
            Collections.unmodifiableList(CategoryPresetDefinitions.getPresetSynonymRules(0));
    private static final List<CategoryRule> INCOME_RULES =
            Collections.unmodifiableList(CategoryPresetDefinitions.getPresetSynonymRules(1));

    /**
     * 常见品牌/公共缴费机构的确定性细分。只收“品牌本身就能确定品类”的条目：
     * 不收录“美团、京东、淘宝、支付宝”等可能跨餐饮/医疗/购物/旅游的平台大词。
     * 每条目标分类与二级分类都必须存在于对应预设树，见 DefaultCategoryRulesTest。
     */
    private static final List<CategoryRule> BRAND_EXPENSE_RULES = buildBrandExpenseRules();

    /** 只能确定大类、不能可靠确定二级的通用品类词（二级留空，宁空不猜）。 */
    private static final List<CategoryRule> GENERIC_EXPENSE_RULES = buildGenericExpenseRules();

    /** 品牌 + 通用品类规则，统一做目标分类合法性校验与计数。 */
    private static final List<CategoryRule> BUILTIN_EXPENSE_RULES =
            Collections.unmodifiableList(concat(BRAND_EXPENSE_RULES, GENERIC_EXPENSE_RULES));

    /**
     * 规则优先级（数值越大越优先）：
     * 明确品类/动作词(60) > 带上下文子类(45) > 品牌商户(40) > 时段词(35) > 场景词(30) >
     * 容器/渠道词(20) > 通用品类词(10)。同优先级再按关键词长度降序，保证复合词压过短词。
     */
    private static final int PRIORITY_ITEM = 60;
    private static final int PRIORITY_CONTEXT = 45;
    private static final int PRIORITY_BRAND = 40;
    private static final int PRIORITY_TIME = 35;
    private static final int PRIORITY_SCENE = 30;
    private static final int PRIORITY_CONTAINER = 20;
    private static final int PRIORITY_GENERIC = 10;

    /** 只能说明“在哪个容器/渠道消费”，不应压过具体商品词的关键词。 */
    private static final Set<String> CONTAINER_KEYWORDS = Collections.unmodifiableSet(new HashSet<>(Arrays.asList(
            "超市", "便利店", "百货", "日用", "商场", "购物中心", "网购", "拼单", "拼团",
            "快递", "邮寄", "寄件", "邮寄费"
    )));

    private static final List<RankedRule> RANKED_EXPENSE_RULES = buildRankedRules(0);
    private static final List<RankedRule> RANKED_INCOME_RULES = buildRankedRules(1);

    private static final Set<String> GENERIC_NAMES = Collections.unmodifiableSet(new HashSet<>(Arrays.asList(
            "其他", "其它", "其他收入", "其他支出", "其他杂项", "杂项", "未分类", "消费", "日常", "购物", "自定义"
    )));

    public static final class Match {
        public final String category;
        public final String subCategory;
        public final String keyword;
        /** 当命中来自平台给出的显式分类字段时，记录原始字段值；规则命中时为空串。 */
        public final String declared;

        Match(String category, String subCategory, String keyword) {
            this(category, subCategory, keyword, "");
        }

        Match(String category, String subCategory, String keyword, String declared) {
            this.category = category;
            this.subCategory = subCategory == null ? "" : subCategory;
            this.keyword = keyword == null ? "" : keyword;
            this.declared = declared == null ? "" : declared;
        }
    }

    public static int getBuiltinRuleCount(int type) {
        return type == 1 ? INCOME_RULES.size() : EXPENSE_RULES.size() + BUILTIN_EXPENSE_RULES.size();
    }

    public static int getBrandRuleCount() {
        return BUILTIN_EXPENSE_RULES.size();
    }

    public static List<CategoryRule> getBrandRuleSnapshot() {
        return BUILTIN_EXPENSE_RULES;
    }

    /**
     * 纯逻辑入口：tree 为用户当前启用的一级分类及二级分类（未启用二级分类时 value 可为空列表）。
     * 只返回 tree 中确实存在的分类，避免规则把账单写到被用户关闭的预设分类。
     */
    public static Match match(String text, int type, Map<String, List<String>> tree) {
        if (text == null || text.isEmpty() || tree == null || tree.isEmpty()) return null;
        String normalized = text.toLowerCase(Locale.ROOT);
        List<RankedRule> rules = type == 1 ? RANKED_INCOME_RULES : RANKED_EXPENSE_RULES;
        for (RankedRule ranked : rules) {
            CategoryRule rule = ranked.rule;
            String keyword = rule.getKeyword();
            if (keyword == null || keyword.isEmpty() || !normalized.contains(keyword.toLowerCase(Locale.ROOT))) {
                continue;
            }
            String category = rule.getCategory();
            if (!tree.containsKey(category)) continue;
            String ruleSub = rule.getSubCategory() == null ? "" : rule.getSubCategory();
            // 上下文门控与否定词针对规则原本的目标二级判断，再按用户启用树决定是否保留二级。
            if (!CategoryTaxonomy.allowsText(type, category, ruleSub, normalized)) continue;
            String sub = ruleSub;
            List<String> subs = tree.get(category);
            if (!sub.isEmpty() && (subs == null || !subs.contains(sub))) sub = "";
            return new Match(category, sub, keyword);
        }
        return null;
    }

    /** Android 入口：按用户当前启用的一级/二级分类树匹配。 */
    public static Match match(Context context, String text, int type) {
        if (context == null || text == null || text.isEmpty()) return null;
        return match(text, type, buildActiveTree(context, type));
    }

    public static Map<String, List<String>> buildActiveTree(Context context, int type) {
        List<String> parents = type == 1
                ? CategoryManager.getIncomeCategories(context)
                : CategoryManager.getExpenseCategories(context);
        boolean subEnabled = CategoryManager.isSubCategoryEnabled(context);
        Map<String, List<String>> tree = new HashMap<>();
        if (parents == null) return tree;
        for (String parent : parents) {
            if (parent == null || parent.trim().isEmpty() || "自定义".equals(parent)) continue;
            List<String> subs = subEnabled ? CategoryManager.getSubCategories(context, parent) : null;
            tree.put(parent, subs == null ? new ArrayList<>() : new ArrayList<>(subs));
        }
        return tree;
    }

    /** 仅用于判断兜底值是否足够泛化/无效，从而允许内置规则细化；与 match() 的纯逻辑测试解耦。 */
    public static boolean isGenericCategoryName(String category) {
        return category == null || category.trim().isEmpty() || GENERIC_NAMES.contains(category.trim());
    }

    public static boolean isGenericOrInvalid(Context context, int type, String category) {
        if (isGenericCategoryName(category)) return true;
        List<String> parents = type == 1
                ? CategoryManager.getIncomeCategories(context)
                : CategoryManager.getExpenseCategories(context);
        return parents == null || !parents.contains(category);
    }

    private static List<CategoryRule> concat(List<CategoryRule> a, List<CategoryRule> b) {
        List<CategoryRule> out = new ArrayList<>();
        if (a != null) out.addAll(a);
        if (b != null) out.addAll(b);
        return out;
    }

    private static final class RankedRule {
        final CategoryRule rule;
        final int priority;
        final int order;

        RankedRule(CategoryRule rule, int priority, int order) {
            this.rule = rule;
            this.priority = priority;
            this.order = order;
        }
    }

    private static List<RankedRule> buildRankedRules(int type) {
        List<RankedRule> out = new ArrayList<>();
        int order = 0;
        if (type == 1) {
            for (CategoryRule r : INCOME_RULES) out.add(new RankedRule(r, priorityOf(1, r), order++));
        } else {
            for (CategoryRule r : EXPENSE_RULES) out.add(new RankedRule(r, priorityOf(0, r), order++));
            for (CategoryRule r : BRAND_EXPENSE_RULES) out.add(new RankedRule(r, PRIORITY_BRAND, order++));
            for (CategoryRule r : GENERIC_EXPENSE_RULES) out.add(new RankedRule(r, PRIORITY_GENERIC, order++));
        }
        Collections.sort(out, (a, b) -> {
            int c = Integer.compare(b.priority, a.priority);
            if (c != 0) return c;
            c = Integer.compare(keywordLength(b.rule), keywordLength(a.rule));
            if (c != 0) return c;
            return Integer.compare(a.order, b.order);
        });
        return Collections.unmodifiableList(out);
    }

    private static int priorityOf(int type, CategoryRule rule) {
        String keyword = rule.getKeyword() == null ? "" : rule.getKeyword().toLowerCase(Locale.ROOT);
        if (CONTAINER_KEYWORDS.contains(keyword)) return PRIORITY_CONTAINER;
        String category = rule.getCategory() == null ? "" : rule.getCategory();
        String sub = rule.getSubCategory() == null ? "" : rule.getSubCategory();
        if (CategoryTaxonomy.isTimeSub(type, category, sub)) return PRIORITY_TIME;
        if (CategoryTaxonomy.isSceneSub(type, category, sub)) return PRIORITY_SCENE;
        if (CategoryTaxonomy.isContextGated(type, category, sub)) return PRIORITY_CONTEXT;
        return PRIORITY_ITEM;
    }

    private static int keywordLength(CategoryRule rule) {
        return rule == null || rule.getKeyword() == null ? 0 : rule.getKeyword().length();
    }

    private static List<CategoryRule> buildBrandExpenseRules() {
        List<CategoryRule> rules = new ArrayList<>();
        // 咖啡/茶饮连锁
        brand(rules, "餐饮", "咖啡饮品", "星巴克", "星巴克咖啡", "瑞幸", "瑞幸咖啡", "luckin",
                "库迪", "库迪咖啡", "蜜雪冰城", "蜜雪", "喜茶", "奈雪的茶", "奈雪", "霸王茶姬",
                "茶百道", "古茗", "沪上阿姨", "书亦烧仙草", "益禾堂");
        // 快餐品牌只确定大类，不确定午餐/晚餐/外卖，避免按品牌瞎猜二级
        brand(rules, "餐饮", "", "麦当劳", "肯德基", "KFC", "汉堡王", "华莱士", "塔斯汀", "德克士");
        brand(rules, "餐饮", "聚餐", "必胜客", "海底捞", "呷哺呷哺", "凑凑", "西贝莜面村", "外婆家");

        brand(rules, "医疗", "买药保健", "美团买药", "叮当快药", "老百姓大药房", "大参林",
                "益丰大药房", "一心堂", "海王星辰");
        brand(rules, "交通", "打车网约", "滴滴", "滴滴出行", "花小猪", "曹操出行", "T3出行",
                "高德打车", "享道出行");
        brand(rules, "交通", "加油充电", "中国石化", "中石化", "中石油", "中国石油加油站",
                "中国石油销售", "壳牌", "道达尔", "特来电", "星星充电", "小桔充电");
        brand(rules, "交通", "火车高铁", "12306", "铁路12306");
        brand(rules, "交通", "机票船票", "中国国航", "国航", "南方航空", "南航", "东方航空",
                "东航", "海南航空", "海航", "春秋航空", "吉祥航空", "厦门航空");
        brand(rules, "购物", "快递运费", "顺丰", "顺丰速运", "中通快递", "圆通速递", "申通快递",
                "韵达快递", "极兔速递", "菜鸟裹裹", "京东物流", "德邦快递");

        brand(rules, "旅游", "酒店民宿", "携程", "携程旅行", "去哪儿", "去哪儿旅行", "飞猪",
                "同程旅行", "华住会", "汉庭", "全季酒店", "如家", "亚朵", "锦江酒店");
        brand(rules, "娱乐", "电影演出", "万达影城", "CGV影城", "猫眼电影", "淘票票", "大麦网");
        brand(rules, "娱乐", "影音会员", "网易云音乐", "QQ音乐", "酷狗音乐", "哔哩哔哩",
                "哔哩哔哩大会员", "爱奇艺", "腾讯视频", "优酷", "芒果TV", "喜马拉雅");
        brand(rules, "娱乐", "游戏充值", "王者荣耀", "和平精英", "原神", "崩坏星穹铁道",
                "英雄联盟", "米哈游");

        brand(rules, "居家", "水电燃气", "国家电网", "网上国网", "南方电网", "中国南方电网");
        brand(rules, "通讯", "手机话费", "中国移动", "中国联通", "中国电信");
        brand(rules, "数码", "软件订阅", "WPS", "WPS Office", "Notion");
        brand(rules, "数码", "云盘服务", "百度网盘", "夸克网盘", "阿里云盘", "腾讯微云", "iCloud", "腾讯云");
        brand(rules, "数码", "AI 工具", "ChatGPT", "Claude", "OpenAI", "通义千问", "文心一言", "Kimi");
        // ==================== 扩充：常见品牌 / 连锁 / 机构（按预设树高置信细分） ====================
        brand(rules, "餐饮", "咖啡饮品", "CoCo都可", "茶颜悦色", "茶话弄", "Manner", "M Stand", "幸运咖", "挪瓦咖啡", "贡茶", "乐乐茶", "七分甜", "甜啦啦", "爷爷不泡茶", "阿水大杯茶", "茶理宜世");
        brand(rules, "餐饮", "外卖", "美团外卖", "饿了么");
        brand(rules, "餐饮", "早餐", "巴比馒头", "永和大王", "桃园眷村", "庆丰包子铺");
        brand(rules, "餐饮", "聚餐", "太二酸菜鱼", "九毛九", "绿茶餐厅", "费大厨", "炊烟小炒黄牛肉", "小龙坎", "大龙燚", "蜀大侠", "楠火锅", "巴奴毛肚火锅", "左庭右院", "捞王", "哥老官", "探鱼", "木屋烧烤", "丰茂烤串", "很久以前羊肉串");
        brand(rules, "餐饮", "零食水果", "零食很忙", "赵一鸣零食", "零食有鸣", "好想来", "良品铺子", "三只松鼠", "百草味", "来伊份", "鲜丰水果", "百果园", "洪九果品");
        brand(rules, "餐饮", "买菜生鲜", "叮咚买菜", "朴朴超市", "钱大妈", "谊品生鲜", "生鲜传奇");
        brand(rules, "餐饮", "烟酒茶", "中国烟草", "烟草专卖", "1919酒类直供", "华致酒行", "茅台", "五粮液", "泸州老窖", "洋河", "汾酒", "剑南春", "习酒", "郎酒", "八马茶业", "天福茗茶", "小罐茶", "竹叶青", "中茶", "大益茶");
        brand(rules, "交通", "公交地铁", "亿通行", "Metro大都会", "广州地铁", "深圳地铁", "上海地铁", "北京地铁", "成都地铁", "杭州地铁", "武汉地铁", "南京地铁", "西安地铁", "重庆轨道交通", "苏州轨道交通");
        brand(rules, "交通", "打车网约", "首汽约车", "神州专车", "嘀嗒出行", "如祺出行", "阳光出行", "万顺叫车", "哈啰顺风车");
        brand(rules, "交通", "共享单车", "哈啰单车", "美团单车", "青桔单车", "滴滴青桔", "小蓝单车", "永安行");
        brand(rules, "交通", "加油充电", "中化石油", "中国海油", "中海油", "延长石油", "云快充", "蔚来能源", "极氪能源", "理想充电", "小鹏超充");
        brand(rules, "交通", "停车过路", "中国ETC服务", "粤通卡", "苏通卡", "鲁通卡", "沪通卡", "捷顺停车", "停简单", "科拓停车", "蜜蜂停车", "智慧停车");
        brand(rules, "交通", "火车高铁", "智行火车票", "携程火车票", "同程火车票", "飞猪火车票");
        brand(rules, "交通", "机票船票", "四川航空", "深圳航空", "山东航空", "天津航空", "首都航空", "西部航空", "祥鹏航空", "成都航空", "华夏航空", "长龙航空", "青岛航空", "昆明航空", "西藏航空", "河北航空", "中远海运客运", "渤海轮渡");
        brand(rules, "交通", "车辆保养", "途虎养车", "途虎养车工场店", "天猫养车", "京东养车", "驰加", "车享家", "小拇指", "华胜", "博世车联");
        brand(rules, "交通", "违章罚款", "交管12123");
        brand(rules, "购物", "日用百货", "沃尔玛", "家乐福", "永辉超市", "大润发", "华润万家", "盒马鲜生", "山姆会员店", "开市客", "Costco", "麦德龙", "联华超市", "世纪联华", "步步高超市", "家家悦", "红旗连锁", "罗森", "7-Eleven", "7-11", "便利蜂", "美宜佳", "十足便利店", "天福便利店", "见福便利店");
        brand(rules, "购物", "美妆护肤", "丝芙兰", "Sephora", "调色师", "THE COLORIST", "完美日记", "花西子", "薇诺娜", "珀莱雅", "欧莱雅", "兰蔻", "雅诗兰黛", "资生堂", "SK-II", "海蓝之谜", "迪奥", "香奈儿", "YSL", "圣罗兰", "阿玛尼", "纪梵希", "倩碧", "科颜氏", "娇韵诗", "雪花秀", "肌肤之钥", "CPB", "黛珂", "IPSA", "欧舒丹", "理肤泉", "雅漾", "修丽可", "玉泽", "润百颜", "夸迪", "韩束", "自然堂", "百雀羚", "相宜本草", "欧诗漫", "丸美", "林清轩", "毛戈平", "橘朵", "卡姿兰", "美宝莲", "安热沙", "蜜丝婷", "3CE", "悦诗风吟", "芳珂", "芙丽芳丝");
        brand(rules, "购物", "家居用品", "宜家", "IKEA", "无印良品", "MUJI", "名创优品", "MINISO", "红星美凯龙", "居然之家", "富森美家居", "曲美家居", "林氏家居", "全友家居", "顾家家居", "喜临门", "梦百合", "慕思", "芝华仕", "源氏木语");
        brand(rules, "购物", "个护清洁", "蓝月亮", "立白", "雕牌", "碧浪", "汰渍", "威露士", "滴露", "舒肤佳", "多芬", "力士", "海飞丝", "飘柔", "潘婷", "沙宣", "清扬", "施华蔻", "阿道夫", "蜂花", "拉芳", "滋源", "云南白药", "佳洁士", "高露洁", "舒适达", "狮王", "参半", "usmile", "素士");
        brand(rules, "购物", "箱包配饰", "新秀丽", "Samsonite", "途明", "TUMI", "美旅", "外交官", "蔻驰", "COACH", "Michael Kors", "MCM", "北极狐", "Fjallraven", "90分", "地平线8号", "卡拉羊", "路易威登", "古驰", "普拉达");
        brand(rules, "购物", "快递运费", "邮政快递", "EMS", "中国邮政速递", "宅急送", "优速快递", "壹米滴答", "安能物流", "百世快递", "跨越速运", "菜鸟驿站", "丰巢", "兔喜生活", "妈妈驿站");
        brand(rules, "服饰", "上衣外套", "优衣库", "UNIQLO", "ZARA", "H&M", "GAP", "太平鸟", "森马", "美特斯邦威", "波司登", "鸭鸭", "雪中飞", "雅戈尔", "海澜之家", "七匹狼", "九牧王", "利郎", "劲霸", "柒牌", "罗蒙", "报喜鸟", "恒源祥", "南极人", "班尼路", "佐丹奴", "真维斯", "以纯", "拉夏贝尔", "茵曼", "韩都衣舍", "江南布衣", "欧时力", "乐町", "伊芙丽", "哥弟", "朗姿", "歌力思");
        brand(rules, "服饰", "鞋靴", "百丽", "Belle", "Tata", "天美意", "森达", "达芙妮", "红蜻蜓", "奥康", "康奈", "意尔康", "卓诗尼", "千百度", "哈森", "Crocs", "匡威", "Converse", "范斯", "Vans");
        brand(rules, "服饰", "内衣袜子", "安莉芳", "曼妮芬", "都市丽人", "蕉内", "NEIWAI", "维多利亚的秘密", "华歌尔", "黛安芬", "芬狄诗", "歌瑞尔", "婷美", "浪莎", "梦娜", "猫人", "三枪", "舒雅", "蝶安芬");
        brand(rules, "服饰", "配饰帽子", "周大福", "周生生", "六福珠宝", "周大生", "老凤祥", "中国黄金", "菜百", "潮宏基", "明牌珠宝", "潘多拉", "Pandora", "施华洛世奇", "Swarovski", "蒂芙尼", "Tiffany", "卡地亚", "Cartier", "宝格丽", "Bvlgari", "雷朋", "Ray-Ban", "暴龙", "木九十", "JINS", "LOHO");
        brand(rules, "服饰", "洗衣干洗", "福奈特", "象王洗衣", "布兰奇", "荣昌洗衣", "e袋洗", "泰洁洗衣", "正章洗衣", "洁丰干洗", "赛维洗衣", "浣洗");
        brand(rules, "居家", "房租房贷", "贝壳找房", "链家", "泊寓", "冠寓", "魔方公寓");
        brand(rules, "居家", "物业费", "万科物业", "碧桂园服务", "绿城服务", "保利物业", "招商积余", "中海物业", "华润万象生活", "龙湖智创生活", "金地物业", "雅生活", "世茂服务", "融创服务", "新城悦服务", "长城物业");
        brand(rules, "居家", "水电燃气", "深圳供电", "广东电网", "广西电网", "云南电网", "贵州电网", "海南电网", "中国燃气", "华润燃气", "港华燃气", "新奥燃气", "昆仑燃气", "深圳燃气", "北京燃气", "上海燃气", "广州燃气", "成都燃气");
        brand(rules, "居家", "宽带固话", "长城宽带", "鹏博士", "珠江数码", "广电网络", "歌华有线", "东方有线", "天威视讯", "中国广电");
        brand(rules, "居家", "家政保洁", "天鹅到家", "58到家", "好慷在家", "轻喜到家", "京东家政", "阿姨帮", "e家政");
        brand(rules, "居家", "维修安装", "鲁班到家", "啄木鸟维修", "万师傅", "苏宁帮客", "国美管家");
        brand(rules, "居家", "家具家电", "苏宁易购", "国美电器", "京东家电", "海尔", "格力", "奥克斯", "海信", "创维", "康佳", "TCL", "长虹", "容声", "小天鹅", "方太", "老板电器", "华帝", "万和", "万家乐", "林内", "能率", "A.O.史密斯", "西门子家电", "戴森", "Dyson", "科沃斯", "石头科技", "云鲸", "追觅", "添可", "九阳", "苏泊尔", "小熊电器", "摩飞", "北鼎", "象印", "虎牌", "膳魔师");
        brand(rules, "居家", "装修建材", "东方雨虹", "三棵树", "立邦", "多乐士", "兔宝宝", "莫干山", "千年舟", "圣象地板", "大自然地板", "马可波罗瓷砖", "东鹏瓷砖", "蒙娜丽莎", "箭牌卫浴", "九牧", "恒洁", "惠达", "科勒", "TOTO", "欧派", "索菲亚", "尚品宅配", "志邦家居", "金牌厨柜", "好莱客", "土巴兔", "齐家网");
        brand(rules, "娱乐", "电影演出", "横店影视", "博纳国际影城", "金逸影城", "中影国际影城", "幸福蓝海国际影城", "寰映影城", "百老汇影城", "保利国际影城", "星轶影城", "卢米埃影城");
        brand(rules, "娱乐", "游戏充值", "腾讯游戏", "网易游戏", "崩坏3", "绝区零", "金铲铲之战", "无畏契约", "第五人格", "蛋仔派对", "梦幻西游", "逆水寒", "阴阳师", "明日方舟", "碧蓝航线", "恋与制作人", "光与夜之恋", "三国杀", "欢乐斗地主", "开心消消乐", "部落冲突", "皇室战争", "荒野乱斗", "使命召唤", "穿越火线", "地下城与勇士", "魔兽世界", "炉石传说", "守望先锋", "Epic Games", "PlayStation", "Nintendo", "Switch", "Xbox");
        brand(rules, "娱乐", "影音会员", "搜狐视频", "咪咕视频", "央视频", "酷我音乐", "汽水音乐", "蜻蜓FM", "猫耳FM", "樊登读书", "微信读书", "七猫小说", "番茄小说", "起点读书", "晋江文学城", "QQ阅读", "掌阅", "Netflix", "YouTube Premium", "Spotify", "Apple Music", "Disney+");
        brand(rules, "娱乐", "动漫周边", "泡泡玛特", "POP MART", "52TOYS", "酷乐潮玩", "卡游", "集卡社", "漫库", "万代", "Bandai", "世嘉", "SEGA", "Good Smile", "手办", "盲盒", "一番赏", "三丽鸥", "Sanrio", "宝可梦", "Pokemon");
        brand(rules, "娱乐", "足疗按摩", "郑远元", "富侨足道", "金色印象", "水善汇", "浅深", "曲水兰亭");
        brand(rules, "娱乐", "休闲玩乐", "大玩家", "汤姆熊", "天空之城", "蹦床", "攀岩", "卡丁车", "电玩城");
        brand(rules, "医疗", "挂号诊费", "微医", "好大夫在线", "丁香医生", "京东健康", "阿里健康", "平安好医生", "春雨医生");
        brand(rules, "医疗", "买药保健", "国大药房", "桐君阁", "同仁堂", "胡庆余堂", "雷允上", "片仔癀", "东阿阿胶", "九芝堂", "马应龙", "太极集团", "华润三九", "以岭药业", "汤臣倍健", "Swisse", "钙尔奇", "善存", "养生堂", "健之佳", "漱玉平民", "养天和", "京东大药房", "阿里健康大药房");
        brand(rules, "医疗", "体检疫苗", "美年大健康", "爱康国宾", "慈铭体检", "瑞慈体检", "京东健康体检", "阿里健康体检");
        brand(rules, "医疗", "牙科眼科", "通策医疗", "瑞尔齿科", "拜博口腔", "佳美口腔", "德伦口腔", "牙博士", "美奥口腔", "爱尔眼科", "普瑞眼科", "华厦眼科", "何氏眼科", "希玛眼科");
        brand(rules, "医疗", "医疗器械", "鱼跃", "三诺", "欧姆龙", "可孚", "稳健医疗", "振德医疗", "强生", "罗氏", "雅培");
        brand(rules, "教育", "书籍资料", "当当", "新华书店", "文轩网", "博库网", "中图网", "孔夫子旧书网", "多抓鱼", "漫游鲸", "京东图书");
        brand(rules, "教育", "网课培训", "学而思", "新东方", "好未来", "猿辅导", "作业帮", "高途", "网易云课堂", "腾讯课堂", "中国大学MOOC", "慕课网", "极客时间", "中公教育", "华图教育", "高顿教育", "东奥会计在线", "中华会计网校", "斯尔教育", "环球网校", "Coursera", "Udemy", "多邻国", "Duolingo", "流利说", "百词斩", "墨墨背单词");
        brand(rules, "教育", "考试报名", "学信网", "研招网", "中国教育考试网", "教育部考试中心", "雅思", "托福", "普通话水平测试");
        brand(rules, "教育", "文具耗材", "得力", "英雄钢笔", "斑马", "百乐", "国誉", "KOKUYO", "三年二班");
        brand(rules, "教育", "知识付费", "知乎", "樊登", "壹心理", "简单心理", "知识星球", "小报童");
        brand(rules, "数码", "手机电脑", "Apple", "华为", "荣耀", "OPPO", "vivo", "realme", "iQOO", "Redmi", "魅族", "努比亚", "红魔", "戴尔", "惠普", "华硕", "宏碁", "神舟", "机械革命", "微软", "Surface", "华为商城", "小米商城", "小米之家", "小米手机", "小米官网", "小米有品", "苹果官网", "苹果手机", "iPhone", "iPad", "MacBook", "三星手机", "三星电子", "三星商城");
        brand(rules, "数码", "配件外设", "罗技", "Logitech", "雷蛇", "赛睿", "Cherry", "达尔优", "黑爵", "绿联", "倍思", "安克", "Anker", "图拉斯", "闪极", "摩米士", "紫米", "品胜", "漫步者", "Edifier", "森海塞尔", "铁三角", "拜亚动力", "Bose", "JBL", "Beats");
        brand(rules, "数码", "软件订阅", "Microsoft 365", "Office 365", "Adobe", "Photoshop", "Lightroom", "Premiere", "Final Cut Pro", "Logic Pro", "JetBrains", "IntelliJ", "PyCharm", "GitHub", "GitLab", "Docker", "Figma", "Sketch", "Canva", "可画", "剪映", "醒图", "美图秀秀", "扫描全能王", "迅雷", "腾讯会议", "钉钉", "飞书", "Zoom", "Slack", "1Password", "印象笔记", "Evernote", "有道云笔记", "滴答清单", "Todoist", "XMind", "亿图图示");
        brand(rules, "数码", "云盘服务", "百度云", "天翼云盘", "移动云盘", "和彩云", "123云盘", "115网盘", "坚果云", "OneDrive", "Google Drive", "Dropbox", "阿里云", "华为云", "金山云", "Cloudflare", "Vercel", "Amazon Web Services");
        brand(rules, "数码", "AI 工具", "DeepSeek", "深度求索", "腾讯元宝", "智谱清言", "ChatGLM", "讯飞星火", "豆包AI", "百川智能", "MiniMax", "海螺AI", "秘塔", "Perplexity", "Gemini", "Copilot", "GitHub Copilot", "Cursor", "Windsurf", "Midjourney", "Runway", "Suno", "即梦", "可灵", "通义听悟", "讯飞听见", "OpenRouter", "Grok", "xAI", "Mistral", "Ollama", "Hugging Face");
        brand(rules, "数码", "维修贴膜", "闪修侠", "极客修", "嗨维修", "京东维修", "苹果售后", "天才吧", "小米售后", "华为售后", "换屏", "贴膜");
        brand(rules, "数码", "摄影器材", "大疆", "DJI", "影石", "Insta360", "GoPro", "佳能", "Canon", "尼康", "Nikon", "富士相机", "富士胶片", "Fujifilm", "徕卡", "Leica", "哈苏", "Hasselblad", "适马", "Sigma", "腾龙", "Tamron", "曼富图", "思锐", "智云");
        brand(rules, "通讯", "手机话费", "中国移动通信", "中国联合网络通信", "中国电信股份有限公司", "10086", "10010", "10000");
        brand(rules, "通讯", "国际漫游", "无忧行", "亿点连接", "Airalo", "环球漫游", "漫游超人");
        brand(rules, "运动", "健身房", "超级猩猩", "SuperMonkey", "Keep健身", "乐刻运动", "乐刻健身", "威尔仕健身", "一兆韦德", "金吉鸟健身", "中田健身", "健萌", "舒适堡", "浩沙健身");
        brand(rules, "运动", "游泳瑜伽", "梵音瑜伽", "每日瑜伽", "桔子瑜伽", "悠季瑜伽", "卡莫瑜伽");
        brand(rules, "运动", "运动装备", "迪卡侬", "Decathlon", "安踏", "李宁", "特步", "361度", "匹克", "鸿星尔克", "耐克", "Nike", "阿迪达斯", "Adidas", "新百伦", "New Balance", "斯凯奇", "Skechers", "亚瑟士", "Asics", "美津浓", "彪马", "Puma", "安德玛", "Under Armour", "滔搏", "滔搏运动", "胜道体育");
        brand(rules, "运动", "户外徒步", "探路者", "凯乐石", "KAILAS", "北面户外", "The North Face", "始祖鸟", "Arc'teryx", "哥伦比亚户外", "Columbia Sportswear", "骆驼", "狼爪", "Jack Wolfskin", "猛犸象", "Mammut", "牧高笛", "挪客", "Naturehike", "火枫");
        brand(rules, "旅游", "酒店民宿", "锦江之星", "7天酒店", "维也纳酒店", "维也纳国际酒店", "桔子酒店", "桔子水晶", "如家酒店", "华住", "首旅如家", "格林豪泰", "速8", "布丁酒店", "城市便捷酒店", "东呈", "宜必思", "ibis", "希尔顿", "Hilton", "万豪", "Marriott", "喜来登", "Sheraton", "洲际", "皇冠假日", "凯悦", "香格里拉", "四季酒店", "丽思卡尔顿", "瑞吉", "温德姆", "华美达", "丽枫", "喆啡", "希岸", "尚客优", "海友酒店", "花间堂", "开元名都", "君澜", "途家", "小猪民宿", "爱彼迎", "Airbnb");
        brand(rules, "旅游", "景点门票", "故宫博物院", "颐和园", "天坛公园", "八达岭长城", "慕田峪长城", "黄山风景区", "泰山风景区", "华山风景区", "峨眉山风景区", "九寨沟", "张家界国家森林公园", "桂林漓江", "杭州西湖", "乌镇", "西塘", "周庄", "古北水镇", "宋城", "长隆欢乐世界", "长隆野生动物世界", "上海迪士尼", "北京环球影城", "珠海长隆海洋王国", "迪士尼乐园", "环球影城", "长隆", "方特", "海昌海洋公园", "欢乐谷", "拈花湾", "灵山胜境", "普陀山", "五台山", "武当山", "少林寺", "秦始皇兵马俑", "大唐不夜城", "布达拉宫", "莫高窟");
        brand(rules, "旅游", "跟团导游", "途牛", "凯撒旅游", "众信旅游", "中青旅", "春秋旅游", "广之旅", "岭南旅游", "康辉旅游");
        brand(rules, "旅游", "当地交通", "神州租车", "一嗨租车", "悟空租车", "大方租车", "联动云租车", "GoFun出行", "租租车", "携程租车", "八达通", "西瓜卡", "Suica", "ICOCA");
        brand(rules, "旅游", "特产伴手", "稻香村", "全聚德", "广州酒家", "知味观", "楼外楼", "五芳斋", "杏花楼", "沈大成", "邵万生", "第一食品");
        brand(rules, "人情", "婚礼份子", "婚礼纪", "中国婚博会");
        brand(rules, "人情", "节日礼物", "花加", "野兽派", "THE BEAST", "roseonly", "诺誓");
        brand(rules, "宠物", "宠粮零食", "皇家宠物食品", "皇家猫粮", "皇家狗粮", "Orijen", "爱肯拿", "Acana", "伯纳天纯", "比瑞吉", "麦富迪", "疯狂小狗", "耐威克", "卫仕", "红狗", "玛氏", "宝路", "伟嘉", "希宝", "顽皮宠物食品", "中宠", "佩蒂", "爵宴", "爱立方", "帕特", "蓝氏", "诚实一口", "鲜朗", "高爷家");
        brand(rules, "宠物", "猫砂用品", "小佩", "PETKIT", "皮蛋猫砂", "铂钻", "里兜", "洁客", "霍曼");
        brand(rules, "宠物", "宠物医疗", "瑞鹏宠物医院", "瑞鹏", "新瑞鹏", "瑞派宠物医院", "瑞派", "芭比堂", "美联众合", "宠爱国际", "安安宠医", "宠颐生", "海正动保", "硕腾", "宠物手术");
        brand(rules, "宠物", "洗澡美容", "派多格", "宠物家", "宠知道", "萌宠部落");
        brand(rules, "宠物", "寄养绝育", "宠托邦", "萌宠寄养");
        brand(rules, "宠物", "玩具窝垫", "尾巴生活", "Furrytail", "未卡", "Vetreska", "有陪宠物", "鸟语花香");
        brand(rules, "育儿", "奶粉辅食", "爱他美", "Aptamil", "诺优能", "Nutrilon", "美赞臣", "惠氏", "启赋", "美素佳儿", "Friso", "a2奶粉", "飞鹤", "星飞帆", "君乐宝", "合生元", "贝因美", "完达山", "雀巢", "嘉宝", "Gerber", "亨氏", "Heinz", "小皮", "Little Freddie", "英氏", "禾泱泱", "秋田满满", "宝宝馋了", "窝小芽");
        brand(rules, "育儿", "纸尿裤", "帮宝适", "Pampers", "好奇纸尿裤", "Huggies", "花王", "Merries", "尤妮佳", "Moony", "妮飘", "雀氏", "安儿乐", "好孩子母婴", "巴布豆", "露安适", "Lelch");
        brand(rules, "育儿", "童装玩具", "巴拉巴拉", "Balabala", "安踏儿童", "李宁YOUNG", "童泰", "丽婴房", "小猪班纳", "安奈儿", "水孩儿", "马拉丁", "乐高", "LEGO", "布鲁可", "奥迪双钻", "巧虎", "小天才", "读书郎", "火火兔", "牛听听", "凯叔讲故事", "洪恩", "编程猫", "核桃编程", "少儿编程", "孩子王", "爱婴室", "步步高家教机");
        brand(rules, "育儿", "早教托育", "金宝贝", "Gymboree", "美吉姆", "红黄蓝", "亲亲袋鼠", "东方爱婴", "积木宝贝", "七田真", "悦宝园", "蕃茄田艺术", "杨梅红", "艾涂图");
        brand(rules, "育儿", "母婴用品", "贝亲", "Pigeon", "美德乐", "Medela", "新安怡", "布朗博士", "满趣健", "可优比", "爱果乐", "凯儿得乐", "全棉时代", "Purcotton", "十月结晶", "子初", "良良", "开丽", "嫚熙", "婧麒", "小白熊", "波咯咯", "贝瑞克", "兰思诺", "Lansinoh");
        brand(rules, "育儿", "儿童医疗", "北京儿童医院", "儿研所", "首都儿科研究所", "儿童医院", "唯儿诺", "育学园", "崔玉涛育学园", "丁香诊所", "卓正医疗", "和睦家", "嘉会医疗", "睿宝儿科", "小苹果儿科");
        brand(rules, "丽人", "理发造型", "星客多", "优剪", "快剪", "永琪", "东田造型", "丝域养发", "博士园", "章光101");
        brand(rules, "丽人", "美甲美睫", "河狸家", "美甲帮");
        brand(rules, "丽人", "美容护理", "克丽缇娜", "自然美", "樊文花", "思妍丽", "美丽田园", "奈瑞儿", "妍丽", "芳香世家", "植物医生");
        brand(rules, "丽人", "医美项目", "美莱", "伊美尔", "艺星", "华韩", "米兰柏羽", "晶肤医美", "鹏爱医美", "曙光医美", "薇琳医美", "连天美", "保妥适", "乔雅登");
        brand(rules, "丽人", "SPA 养生", "极乐汤", "水裹", "汤连得", "良子健身", "良子足道", "鹤祥宫");
        brand(rules, "办公", "办公用品", "京东办公");
        brand(rules, "办公", "打印复印", "柯尼卡美能达", "富士胶片商业创新", "理光", "奔图", "爱普生", "Epson");
        brand(rules, "办公", "行业工具", "阿里1688", "义乌购", "京东工业", "震坤行", "工品汇", "怡合达", "米思米", "MISUMI");
        brand(rules, "金融", "商业保险", "中国人寿", "中国平安", "太平洋保险", "太平洋人寿", "太平人寿", "泰康人寿", "泰康保险", "新华保险", "中国人保", "人民保险", "人保财险", "阳光保险", "阳光人寿", "大地保险", "天安财险", "中华联合", "华泰保险", "众安保险", "众安", "蚂蚁保", "微保", "水滴保", "轻松保", "慧择", "小雨伞", "明亚保险经纪", "大童保险", "友邦保险", "AIA", "保诚", "宏利", "安盛", "AXA", "安联", "Allianz", "美亚保险", "史带", "苏黎世", "利宝", "安达保险", "东京海上");
        brand(rules, "金融", "", "东方财富", "同花顺", "雪球", "招商证券", "中信证券", "华泰证券", "国泰君安", "海通证券", "广发证券", "银河证券", "中金财富", "平安证券", "中信建投", "兴业证券", "国信证券", "申万宏源", "长江证券", "财通证券", "东吴证券", "方正证券", "光大证券", "中泰证券", "国金证券", "浙商证券", "华西证券", "国元证券", "南京证券", "东北证券", "西部证券", "富途", "老虎证券", "盈透证券", "长桥证券");
        brand(rules, "金融", "分期息费", "分期乐", "安逸花", "招联金融", "马上消费金融", "中邮消费金融", "兴业消费金融", "捷信");
        brand(rules, "公益", "慈善捐款", "腾讯公益", "支付宝公益", "蚂蚁公益", "水滴筹", "轻松筹", "爱心筹", "联合国儿童基金会", "壹基金", "中国扶贫基金会", "中国乡村发展基金会", "红十字会", "中国红十字会", "中华慈善总会", "嫣然天使基金", "韩红爱心慈善基金会", "阿拉善SEE", "大自然保护协会", "世界自然基金会", "WWF", "无国界医生", "救助儿童会", "腾讯基金会");
        brand(rules, "公益", "助学帮扶", "春蕾计划", "免费午餐", "担当者行动", "为中国而教", "美丽中国", "杉树公益", "拾回珍珠计划");
        brand(rules, "公益", "祈福香火", "灵隐寺", "雍和宫", "白云观", "城隍庙", "南普陀寺", "鸡鸣寺", "栖霞寺", "寒山寺", "法门寺", "大慈恩寺");
        brand(rules, "公益", "志愿物资", "志愿服务", "义工联", "青年志愿者");
        // 精确化后的品牌关键词（避免把普通生活词当作品牌）
        brand(rules, "购物", "日用百货", "全家便利店", "物美超市", "物美便利");
        brand(rules, "餐饮", "咖啡饮品", "一点点奶茶", "1点点");
        brand(rules, "服饰", "内衣袜子", "Aimer爱慕");
        brand(rules, "服饰", "鞋靴", "ST&SAT星期六");
        brand(rules, "居家", "房租房贷", "自如租房", "自如客");
        brand(rules, "娱乐", "影音会员", "荔枝播客", "荔枝FM", "得到App", "得到会员");
        brand(rules, "教育", "网课培训", "粉笔教育", "粉笔App", "扇贝单词", "扇贝阅读");
        brand(rules, "教育", "文具耗材", "晨光文具", "M&G晨光", "齐心办公", "齐心文具", "真彩文具", "白雪文具", "派克笔", "广博文具");
        brand(rules, "教育", "知识付费", "在行App", "在行一点");
        brand(rules, "数码", "手机电脑", "一加手机", "OnePlus", "联想电脑", "联想商城", "Lenovo", "Apple Store", "荣耀手机", "荣耀商城");
        brand(rules, "数码", "配件外设", "Cherry键盘", "樱桃键盘");
        brand(rules, "数码", "维修贴膜", "Genius Bar", "Apple授权服务商");
        brand(rules, "数码", "AI 工具", "字节豆包", "豆包AI");
        brand(rules, "宠物", "宠粮零食", "渴望猫粮", "渴望狗粮");
        brand(rules, "育儿", "奶粉辅食", "牛栏奶粉", "Cow & Gate");
        brand(rules, "人情", "节日礼物", "花点时间鲜花", "花点时间花店");
        brand(rules, "服饰", "上衣外套", "红豆男装", "红豆居家");
        brand(rules, "购物", "个护清洁", "超能洗衣液", "奥妙洗衣液", "奥妙洗洁精");
        brand(rules, "居家", "房租房贷", "自如寓");
        return Collections.unmodifiableList(rules);
    }

    /**
     * 通用品类词（无法确定二级时只落到一级，宁空不猜）。
     * 这些词本身只能说明大类，不能可靠判断具体时段/用途，因此二级留空；
     * 若文本里同时出现更具体的二级关键词（如「牛肉面」「早餐面包」），由更高优先级规则命中。
     */
    private static List<CategoryRule> buildGenericExpenseRules() {
        List<CategoryRule> rules = new ArrayList<>();
        general(rules, "餐饮", "", "饭店", "餐厅", "餐馆", "快餐", "小吃", "面馆", "酒楼", "炒菜",
                "盒饭", "盖浇饭", "炒饭", "面条", "拉面", "牛肉面", "麻辣烫", "米线", "米粉", "桂林米粉",
                "螺蛳粉", "酸辣粉", "河粉", "肠粉", "凉皮", "凉粉", "汉堡", "披萨", "炸鸡", "面包",
                "餐费", "工作餐");
        general(rules, "购物", "", "商场", "购物中心");
        general(rules, "交通", "", "车费", "面包车");
        general(rules, "医疗", "", "医药费", "医疗费");
        general(rules, "数码", "", "数码");
        general(rules, "服饰", "", "服饰");
        general(rules, "运动", "", "运动");
        general(rules, "旅游", "", "旅游", "旅行");
        general(rules, "娱乐", "", "娱乐");
        return Collections.unmodifiableList(rules);
    }

    private static void general(List<CategoryRule> out, String category, String subCategory, String... keywords) {
        brand(out, category, subCategory, keywords);
    }

    private static void brand(List<CategoryRule> out, String category, String subCategory, String... keywords) {
        for (String keyword : keywords) {
            if (keyword != null && !keyword.trim().isEmpty()) {
                out.add(new CategoryRule(keyword.trim(), category, subCategory, 0));
            }
        }
    }
}
