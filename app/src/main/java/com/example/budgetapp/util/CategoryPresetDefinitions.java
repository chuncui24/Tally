package com.example.budgetapp.util;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * 标准「预设分类」体系定义（支出 20 类 + 收入 10 类 + 自定义，共 31 个一级分类首字全局唯一）
 * 同时提供无 AI 时的本地确定性同义词映射表与 AI 记账消歧边界提示词。
 */
public final class CategoryPresetDefinitions {

    public static final String CUSTOM_CATEGORY = "自定义";

    private static final LinkedHashMap<String, List<String>> EXPENSE_TREE = new LinkedHashMap<>();
    private static final LinkedHashMap<String, List<String>> INCOME_TREE = new LinkedHashMap<>();

    // 本地兜底同义词字典：key 为小写关键词，value 为 [一级分类, 二级分类]
    private static final Map<String, String[]> EXPENSE_SYNONYMS = new LinkedHashMap<>();
    private static final Map<String, String[]> INCOME_SYNONYMS = new LinkedHashMap<>();

    // 宽泛平台/抓屏噪声词（不送入第 3 层模糊商户重猜，防止误判）
    private static final Set<String> NOISY_OR_BROAD_TEXTS = new HashSet<>(Arrays.asList(
            "京东购物", "淘宝购物", "拼多多购物", "抖省省消费", "千问消费",
            "获得森林能量", "取餐中", "微信支付", "支付宝", "个人转账", "微信转账收款"
    ));

    // 属于宽泛模糊桶的旧一级分类（当二级分类为空且有有效商户文本时，第 3 层可进一步细化）
    private static final Set<String> AMBIGUOUS_EXPENSE_OLD_CATS = new HashSet<>(Arrays.asList(
            "购物", "微信", "支付宝", "其他", "其它", "杂项", "自定义", "日常", "消费"
    ));
    private static final Set<String> AMBIGUOUS_INCOME_OLD_CATS = new HashSet<>(Arrays.asList(
            "收入", "转账", "微信", "支付宝", "其他", "其它", "自定义"
    ));

    static {
        // ==================== 支出 20 大类（首字全唯一） ====================
        EXPENSE_TREE.put("餐饮", Arrays.asList("早餐", "午餐", "晚餐", "夜宵", "外卖", "聚餐", "咖啡饮品", "零食水果", "买菜生鲜", "烟酒茶"));
        EXPENSE_TREE.put("交通", Arrays.asList("公交地铁", "打车网约", "共享单车", "加油充电", "停车过路", "火车高铁", "机票船票", "长途客运", "租车代驾", "车辆保养", "违章罚款"));
        EXPENSE_TREE.put("购物", Arrays.asList("日用百货", "美妆护肤", "家居用品", "个护清洁", "箱包配饰", "网购拼单", "快递运费"));
        EXPENSE_TREE.put("服饰", Arrays.asList("上衣外套", "裤装裙装", "鞋靴", "内衣袜子", "配饰帽子", "洗衣干洗", "裁缝修补"));
        EXPENSE_TREE.put("居家", Arrays.asList("房租房贷", "物业费", "水电燃气", "宽带固话", "家政保洁", "维修安装", "家具家电", "装修建材"));
        EXPENSE_TREE.put("娱乐", Arrays.asList("电影演出", "游戏充值", "桌游密室", "影音会员", "动漫周边", "足疗按摩", "休闲玩乐"));
        EXPENSE_TREE.put("医疗", Arrays.asList("挂号诊费", "买药保健", "体检疫苗", "牙科眼科", "住院手术", "医疗器械"));
        EXPENSE_TREE.put("教育", Arrays.asList("书籍资料", "网课培训", "考试报名", "文具耗材", "学费杂费", "知识付费"));
        EXPENSE_TREE.put("数码", Arrays.asList("手机电脑", "配件外设", "软件订阅", "云盘服务", "AI 工具", "维修贴膜", "摄影器材"));
        EXPENSE_TREE.put("通讯", Arrays.asList("手机话费", "流量包", "国际漫游", "号码月租"));
        EXPENSE_TREE.put("运动", Arrays.asList("健身房", "球类场馆", "游泳瑜伽", "运动装备", "户外徒步", "私教课程"));
        EXPENSE_TREE.put("旅游", Arrays.asList("酒店民宿", "景点门票", "跟团导游", "签证保险", "当地交通", "特产伴手"));
        EXPENSE_TREE.put("人情", Arrays.asList("红包转账", "请客吃饭", "节日礼物", "婚礼份子", "孝敬长辈", "探望慰问"));
        EXPENSE_TREE.put("宠物", Arrays.asList("宠粮零食", "猫砂用品", "宠物医疗", "洗澡美容", "寄养绝育", "玩具窝垫"));
        EXPENSE_TREE.put("育儿", Arrays.asList("奶粉辅食", "纸尿裤", "童装玩具", "早教托育", "母婴用品", "儿童医疗"));
        EXPENSE_TREE.put("丽人", Arrays.asList("理发造型", "美甲美睫", "美容护理", "医美项目", "SPA 养生"));
        EXPENSE_TREE.put("办公", Arrays.asList("办公用品", "打印复印", "差旅垫付", "行业工具", "商务应酬", "邮寄快递"));
        EXPENSE_TREE.put("金融", Arrays.asList("商业保险", "手续费", "利息罚息", "税费代缴", "投资亏损", "分期息费"));
        EXPENSE_TREE.put("公益", Arrays.asList("慈善捐款", "助学帮扶", "祈福香火", "志愿物资"));
        EXPENSE_TREE.put("杂项", Arrays.asList("丢失损耗", "罚款赔付", "临时垫付", "证件办理", "其他支出"));

        // ==================== 收入 10 大类（首字全唯一） ====================
        INCOME_TREE.put("工资", Arrays.asList("基本薪资", "加班费", "津贴补贴", "试用薪资"));
        INCOME_TREE.put("奖金", Arrays.asList("绩效奖金", "年终奖", "项目提成", "全勤奖", "股权激励"));
        INCOME_TREE.put("投资", Arrays.asList("股票收益", "基金分红", "银行利息", "理财收益", "债券国债", "贵金属"));
        INCOME_TREE.put("兼职", Arrays.asList("副业接单", "自媒体创作", "稿费版税", "咨询家教", "跑腿代驾"));
        INCOME_TREE.put("礼金", Arrays.asList("节日红包", "长辈给钱", "婚礼收礼", "生日礼金"));
        INCOME_TREE.put("报销", Arrays.asList("差旅报销", "办公报销", "医保报销", "保险理赔"));
        INCOME_TREE.put("退款", Arrays.asList("网购退款", "退税退费", "押金退还", "退票返款"));
        INCOME_TREE.put("闲置", Arrays.asList("二手转卖", "旧物回收", "数码出清", "闲置出租"));
        INCOME_TREE.put("经营", Arrays.asList("店铺营收", "房租收入", "版权授权", "合伙分红"));
        INCOME_TREE.put("补贴", Arrays.asList("政府补贴", "消费返现", "平台返利", "中奖彩票", "奖学金"));

        // ==================== 支出本地同义词字典 ====================
        putExpSyn("外卖", "餐饮", "外卖");
        putExpSyn("食堂", "餐饮", "午餐");
        putExpSyn("奶茶", "餐饮", "咖啡饮品");
        putExpSyn("咖啡", "餐饮", "咖啡饮品");
        putExpSyn("饮料", "餐饮", "咖啡饮品");
        putExpSyn("零食", "餐饮", "零食水果");
        putExpSyn("水果", "餐饮", "零食水果");
        putExpSyn("买菜", "餐饮", "买菜生鲜");
        putExpSyn("生鲜", "餐饮", "买菜生鲜");
        putExpSyn("早餐", "餐饮", "早餐");
        putExpSyn("午餐", "餐饮", "午餐");
        putExpSyn("晚餐", "餐饮", "晚餐");
        putExpSyn("夜宵", "餐饮", "夜宵");
        putExpSyn("聚餐", "餐饮", "聚餐");
        putExpSyn("餐饮", "餐饮", "");

        putExpSyn("打车", "交通", "打车网约");
        putExpSyn("网约车", "交通", "打车网约");
        putExpSyn("公交", "交通", "公交地铁");
        putExpSyn("公交卡", "交通", "公交地铁");
        putExpSyn("地铁", "交通", "公交地铁");
        putExpSyn("大巴", "交通", "长途客运");
        putExpSyn("长途汽车", "交通", "长途客运");
        putExpSyn("客运", "交通", "长途客运");
        putExpSyn("城际巴士", "交通", "长途客运");
        putExpSyn("高铁", "交通", "火车高铁");
        putExpSyn("火车", "交通", "火车高铁");
        putExpSyn("机票", "交通", "机票船票");
        putExpSyn("加油", "交通", "加油充电");
        putExpSyn("充电", "交通", "加油充电");
        putExpSyn("停车", "交通", "停车过路");
        putExpSyn("交通", "交通", "");

        putExpSyn("日用", "购物", "日用百货");
        putExpSyn("百货", "购物", "日用百货");
        putExpSyn("超市", "购物", "日用百货");
        putExpSyn("快递", "购物", "快递运费");
        putExpSyn("闲鱼", "购物", "网购拼单");
        putExpSyn("购物", "购物", "");

        putExpSyn("衣服", "服饰", "上衣外套");
        putExpSyn("服装", "服饰", "上衣外套");
        putExpSyn("鞋", "服饰", "鞋靴");
        putExpSyn("服饰", "服饰", "");

        putExpSyn("电费", "居家", "水电燃气");
        putExpSyn("水费", "居家", "水电燃气");
        putExpSyn("燃气", "居家", "水电燃气");
        putExpSyn("水电", "居家", "水电燃气");
        putExpSyn("网费", "居家", "宽带固话");
        putExpSyn("宽带", "居家", "宽带固话");
        putExpSyn("房租", "居家", "房租房贷");
        putExpSyn("房贷", "居家", "房租房贷");
        putExpSyn("物业", "居家", "物业费");
        putExpSyn("居家", "居家", "");

        putExpSyn("steam", "娱乐", "游戏充值");
        putExpSyn("游戏", "娱乐", "游戏充值");
        putExpSyn("桌游", "娱乐", "桌游密室");
        putExpSyn("电影", "娱乐", "电影演出");
        putExpSyn("会员", "娱乐", "影音会员");
        putExpSyn("娱乐", "娱乐", "");

        putExpSyn("医疗", "医疗", "");
        putExpSyn("买药", "医疗", "买药保健");
        putExpSyn("看病", "医疗", "挂号诊费");
        putExpSyn("体检", "医疗", "体检疫苗");

        putExpSyn("教育", "教育", "");
        putExpSyn("书籍", "教育", "书籍资料");
        putExpSyn("学费", "教育", "学费杂费");
        putExpSyn("考试", "教育", "考试报名");

        putExpSyn("数码", "数码", "");
        putExpSyn("手机", "数码", "手机电脑");
        putExpSyn("电脑", "数码", "手机电脑");
        putExpSyn("软件", "数码", "软件订阅");

        putExpSyn("话费", "通讯", "手机话费");
        putExpSyn("流量", "通讯", "流量包");
        putExpSyn("通讯", "通讯", "");

        putExpSyn("运动", "运动", "");
        putExpSyn("健身", "运动", "健身房");

        putExpSyn("旅游", "旅游", "");
        putExpSyn("酒店", "旅游", "酒店民宿");
        putExpSyn("民宿", "旅游", "酒店民宿");
        putExpSyn("门票", "旅游", "景点门票");

        putExpSyn("红包", "人情", "红包转账");
        putExpSyn("礼金", "人情", "婚礼份子");
        putExpSyn("送礼", "人情", "节日礼物");
        putExpSyn("人情", "人情", "");

        putExpSyn("宠物", "宠物", "");
        putExpSyn("育儿", "育儿", "");

        putExpSyn("剪发", "丽人", "理发造型");
        putExpSyn("理发", "丽人", "理发造型");
        putExpSyn("美甲", "丽人", "美甲美睫");
        putExpSyn("美容", "丽人", "美容护理");
        putExpSyn("丽人", "丽人", "");

        putExpSyn("办公", "办公", "");
        putExpSyn("打印", "办公", "打印复印");

        putExpSyn("保险", "金融", "商业保险");
        putExpSyn("手续费", "金融", "手续费");
        putExpSyn("金融", "金融", "");

        putExpSyn("公益", "公益", "");
        putExpSyn("捐款", "公益", "慈善捐款");

        putExpSyn("政务", "杂项", "证件办理");
        putExpSyn("证件", "杂项", "证件办理");
        putExpSyn("杂项", "杂项", "");
        putExpSyn("其他", "杂项", "其他支出");
        putExpSyn("微信", "杂项", "其他支出");

        // ==================== 扩充：生活高频词（分类细化兜底） ====================
        putExpSyn("烟酒", "餐饮", "烟酒茶");
        putExpSyn("茶叶", "餐饮", "烟酒茶");
        putExpSyn("白酒", "餐饮", "烟酒茶");
        putExpSyn("红酒", "餐饮", "烟酒茶");
        putExpSyn("啤酒", "餐饮", "烟酒茶");
        putExpSyn("茶业", "餐饮", "烟酒茶");
        putExpSyn("共享单车", "交通", "共享单车");
        putExpSyn("单车", "交通", "共享单车");
        putExpSyn("汽车保养", "交通", "车辆保养");
        putExpSyn("车辆保养", "交通", "车辆保养");
        putExpSyn("洗车", "交通", "车辆保养");
        putExpSyn("汽修", "交通", "车辆保养");
        putExpSyn("修车", "交通", "车辆保养");
        putExpSyn("4S店", "交通", "车辆保养");
        putExpSyn("违章", "交通", "违章罚款");
        putExpSyn("违章罚款", "交通", "违章罚款");
        putExpSyn("罚单", "交通", "违章罚款");
        putExpSyn("美妆", "购物", "美妆护肤");
        putExpSyn("护肤", "购物", "美妆护肤");
        putExpSyn("化妆品", "购物", "美妆护肤");
        putExpSyn("彩妆", "购物", "美妆护肤");
        putExpSyn("口红", "购物", "美妆护肤");
        putExpSyn("面膜", "购物", "美妆护肤");
        putExpSyn("防晒霜", "购物", "美妆护肤");
        putExpSyn("家居", "购物", "家居用品");
        putExpSyn("家居用品", "购物", "家居用品");
        putExpSyn("家纺", "购物", "家居用品");
        putExpSyn("床品", "购物", "家居用品");
        putExpSyn("四件套", "购物", "家居用品");
        putExpSyn("个护", "购物", "个护清洁");
        putExpSyn("洗护", "购物", "个护清洁");
        putExpSyn("洗发水", "购物", "个护清洁");
        putExpSyn("沐浴露", "购物", "个护清洁");
        putExpSyn("牙膏", "购物", "个护清洁");
        putExpSyn("牙刷", "购物", "个护清洁");
        putExpSyn("洗手液", "购物", "个护清洁");
        putExpSyn("洗衣液", "购物", "个护清洁");
        putExpSyn("纸巾", "购物", "个护清洁");
        putExpSyn("抽纸", "购物", "个护清洁");
        putExpSyn("卫生纸", "购物", "个护清洁");
        putExpSyn("箱包", "购物", "箱包配饰");
        putExpSyn("手提包", "购物", "箱包配饰");
        putExpSyn("背包", "购物", "箱包配饰");
        putExpSyn("双肩包", "购物", "箱包配饰");
        putExpSyn("行李箱", "购物", "箱包配饰");
        putExpSyn("拉杆箱", "购物", "箱包配饰");
        putExpSyn("钱包", "购物", "箱包配饰");
        putExpSyn("裤子", "服饰", "裤装裙装");
        putExpSyn("牛仔裤", "服饰", "裤装裙装");
        putExpSyn("西裤", "服饰", "裤装裙装");
        putExpSyn("短裤", "服饰", "裤装裙装");
        putExpSyn("裙子", "服饰", "裤装裙装");
        putExpSyn("连衣裙", "服饰", "裤装裙装");
        putExpSyn("半身裙", "服饰", "裤装裙装");
        putExpSyn("内衣", "服饰", "内衣袜子");
        putExpSyn("文胸", "服饰", "内衣袜子");
        putExpSyn("内裤", "服饰", "内衣袜子");
        putExpSyn("袜子", "服饰", "内衣袜子");
        putExpSyn("帽子", "服饰", "配饰帽子");
        putExpSyn("围巾", "服饰", "配饰帽子");
        putExpSyn("领带", "服饰", "配饰帽子");
        putExpSyn("皮带", "服饰", "配饰帽子");
        putExpSyn("首饰", "服饰", "配饰帽子");
        putExpSyn("项链", "服饰", "配饰帽子");
        putExpSyn("戒指", "服饰", "配饰帽子");
        putExpSyn("耳环", "服饰", "配饰帽子");
        putExpSyn("黄金", "服饰", "配饰帽子");
        putExpSyn("金饰", "服饰", "配饰帽子");
        putExpSyn("珠宝", "服饰", "配饰帽子");
        putExpSyn("干洗", "服饰", "洗衣干洗");
        putExpSyn("洗衣", "服饰", "洗衣干洗");
        putExpSyn("裁缝", "服饰", "裁缝修补");
        putExpSyn("改衣", "服饰", "裁缝修补");
        putExpSyn("织补", "服饰", "裁缝修补");
        putExpSyn("家政", "居家", "家政保洁");
        putExpSyn("保洁", "居家", "家政保洁");
        putExpSyn("钟点工", "居家", "家政保洁");
        putExpSyn("保姆", "居家", "家政保洁");
        putExpSyn("开荒保洁", "居家", "家政保洁");
        putExpSyn("上门维修", "居家", "维修安装");
        putExpSyn("家电维修", "居家", "维修安装");
        putExpSyn("开锁", "居家", "维修安装");
        putExpSyn("管道疏通", "居家", "维修安装");
        putExpSyn("安装", "居家", "维修安装");
        putExpSyn("家具", "居家", "家具家电");
        putExpSyn("家电", "居家", "家具家电");
        putExpSyn("冰箱", "居家", "家具家电");
        putExpSyn("洗衣机", "居家", "家具家电");
        putExpSyn("空调", "居家", "家具家电");
        putExpSyn("热水器", "居家", "家具家电");
        putExpSyn("油烟机", "居家", "家具家电");
        putExpSyn("洗碗机", "居家", "家具家电");
        putExpSyn("净水器", "居家", "家具家电");
        putExpSyn("装修", "居家", "装修建材");
        putExpSyn("建材", "居家", "装修建材");
        putExpSyn("瓷砖", "居家", "装修建材");
        putExpSyn("地板", "居家", "装修建材");
        putExpSyn("涂料", "居家", "装修建材");
        putExpSyn("乳胶漆", "居家", "装修建材");
        putExpSyn("门窗", "居家", "装修建材");
        putExpSyn("橱柜", "居家", "装修建材");
        putExpSyn("全屋定制", "居家", "装修建材");
        putExpSyn("动漫", "娱乐", "动漫周边");
        putExpSyn("手办", "娱乐", "动漫周边");
        putExpSyn("模型", "娱乐", "动漫周边");
        putExpSyn("盲盒", "娱乐", "动漫周边");
        putExpSyn("潮玩", "娱乐", "动漫周边");
        putExpSyn("卡牌", "娱乐", "动漫周边");
        putExpSyn("足疗", "娱乐", "足疗按摩");
        putExpSyn("足浴", "娱乐", "足疗按摩");
        putExpSyn("按摩", "娱乐", "足疗按摩");
        putExpSyn("推拿", "娱乐", "足疗按摩");
        putExpSyn("采耳", "娱乐", "足疗按摩");
        putExpSyn("台球", "娱乐", "休闲玩乐");
        putExpSyn("桌球", "娱乐", "休闲玩乐");
        putExpSyn("保龄球", "娱乐", "休闲玩乐");
        putExpSyn("电玩", "娱乐", "休闲玩乐");
        putExpSyn("游乐场", "娱乐", "休闲玩乐");
        putExpSyn("蹦床", "娱乐", "休闲玩乐");
        putExpSyn("剧本杀", "娱乐", "桌游密室");
        putExpSyn("KTV", "娱乐", "休闲玩乐");
        putExpSyn("牙科", "医疗", "牙科眼科");
        putExpSyn("口腔", "医疗", "牙科眼科");
        putExpSyn("洗牙", "医疗", "牙科眼科");
        putExpSyn("种植牙", "医疗", "牙科眼科");
        putExpSyn("正畸", "医疗", "牙科眼科");
        putExpSyn("眼科", "医疗", "牙科眼科");
        putExpSyn("验光", "医疗", "牙科眼科");
        putExpSyn("配镜", "医疗", "牙科眼科");
        putExpSyn("住院", "医疗", "住院手术");
        putExpSyn("手术", "医疗", "住院手术");
        putExpSyn("住院手术", "医疗", "住院手术");
        putExpSyn("医疗器械", "医疗", "医疗器械");
        putExpSyn("血糖仪", "医疗", "医疗器械");
        putExpSyn("血压计", "医疗", "医疗器械");
        putExpSyn("制氧机", "医疗", "医疗器械");
        putExpSyn("轮椅", "医疗", "医疗器械");
        putExpSyn("助听器", "医疗", "医疗器械");
        putExpSyn("网课", "教育", "网课培训");
        putExpSyn("培训", "教育", "网课培训");
        putExpSyn("辅导", "教育", "网课培训");
        putExpSyn("补习", "教育", "网课培训");
        putExpSyn("在线课程", "教育", "网课培训");
        putExpSyn("训练营", "教育", "网课培训");
        putExpSyn("文具", "教育", "文具耗材");
        putExpSyn("中性笔", "教育", "文具耗材");
        putExpSyn("圆珠笔", "教育", "文具耗材");
        putExpSyn("铅笔", "教育", "文具耗材");
        putExpSyn("橡皮", "教育", "文具耗材");
        putExpSyn("尺子", "教育", "文具耗材");
        putExpSyn("文件夹", "教育", "文具耗材");
        putExpSyn("知识付费", "教育", "知识付费");
        putExpSyn("专栏", "教育", "知识付费");
        putExpSyn("课程订阅", "教育", "知识付费");
        putExpSyn("键盘", "数码", "配件外设");
        putExpSyn("鼠标", "数码", "配件外设");
        putExpSyn("耳机", "数码", "配件外设");
        putExpSyn("音响", "数码", "配件外设");
        putExpSyn("音箱", "数码", "配件外设");
        putExpSyn("充电器", "数码", "配件外设");
        putExpSyn("数据线", "数码", "配件外设");
        putExpSyn("充电宝", "数码", "配件外设");
        putExpSyn("移动电源", "数码", "配件外设");
        putExpSyn("手机壳", "数码", "配件外设");
        putExpSyn("钢化膜", "数码", "配件外设");
        putExpSyn("显示器", "数码", "配件外设");
        putExpSyn("路由器", "数码", "配件外设");
        putExpSyn("网盘", "数码", "云盘服务");
        putExpSyn("云盘", "数码", "云盘服务");
        putExpSyn("云存储", "数码", "云盘服务");
        putExpSyn("大模型", "数码", "AI 工具");
        putExpSyn("人工智能", "数码", "AI 工具");
        putExpSyn("AI工具", "数码", "AI 工具");
        putExpSyn("贴膜", "数码", "维修贴膜");
        putExpSyn("换屏", "数码", "维修贴膜");
        putExpSyn("手机维修", "数码", "维修贴膜");
        putExpSyn("电脑维修", "数码", "维修贴膜");
        putExpSyn("换电池", "数码", "维修贴膜");
        putExpSyn("相机", "数码", "摄影器材");
        putExpSyn("单反", "数码", "摄影器材");
        putExpSyn("微单", "数码", "摄影器材");
        putExpSyn("镜头", "数码", "摄影器材");
        putExpSyn("三脚架", "数码", "摄影器材");
        putExpSyn("稳定器", "数码", "摄影器材");
        putExpSyn("无人机", "数码", "摄影器材");
        putExpSyn("国际漫游", "通讯", "国际漫游");
        putExpSyn("境外流量", "通讯", "国际漫游");
        putExpSyn("境外上网", "通讯", "国际漫游");
        putExpSyn("月租", "通讯", "号码月租");
        putExpSyn("保号", "通讯", "号码月租");
        putExpSyn("号码月租", "通讯", "号码月租");
        putExpSyn("球馆", "运动", "球类场馆");
        putExpSyn("羽毛球馆", "运动", "球类场馆");
        putExpSyn("篮球馆", "运动", "球类场馆");
        putExpSyn("足球场", "运动", "球类场馆");
        putExpSyn("网球场", "运动", "球类场馆");
        putExpSyn("游泳馆", "运动", "游泳瑜伽");
        putExpSyn("游泳", "运动", "游泳瑜伽");
        putExpSyn("瑜伽", "运动", "游泳瑜伽");
        putExpSyn("普拉提", "运动", "游泳瑜伽");
        putExpSyn("运动装备", "运动", "运动装备");
        putExpSyn("运动服", "运动", "运动装备");
        putExpSyn("运动裤", "运动", "运动装备");
        putExpSyn("篮球", "运动", "运动装备");
        putExpSyn("足球", "运动", "运动装备");
        putExpSyn("排球", "运动", "运动装备");
        putExpSyn("篮球场", "运动", "球类场馆");
        putExpSyn("羽毛球拍", "运动", "运动装备");
        putExpSyn("球拍", "运动", "运动装备");
        putExpSyn("帐篷", "运动", "户外徒步");
        putExpSyn("跑鞋", "运动", "运动装备");
        putExpSyn("运动鞋", "运动", "运动装备");
        putExpSyn("球衣", "运动", "运动装备");
        putExpSyn("护具", "运动", "运动装备");
        putExpSyn("徒步", "运动", "户外徒步");
        putExpSyn("登山", "运动", "户外徒步");
        putExpSyn("露营", "运动", "户外徒步");
        putExpSyn("户外", "运动", "户外徒步");
        putExpSyn("爬山", "运动", "户外徒步");
        putExpSyn("私教", "运动", "私教课程");
        putExpSyn("私教课", "运动", "私教课程");
        putExpSyn("拳击", "运动", "私教课程");
        putExpSyn("搏击", "运动", "私教课程");
        putExpSyn("泰拳", "运动", "私教课程");
        putExpSyn("跆拳道", "运动", "私教课程");
        putExpSyn("击剑", "运动", "私教课程");
        putExpSyn("跟团", "旅游", "跟团导游");
        putExpSyn("跟团游", "旅游", "跟团导游");
        putExpSyn("旅行社", "旅游", "跟团导游");
        putExpSyn("导游", "旅游", "跟团导游");
        putExpSyn("签证", "旅游", "签证保险");
        putExpSyn("旅游保险", "旅游", "签证保险");
        putExpSyn("旅行保险", "旅游", "签证保险");
        putExpSyn("租车", "交通", "租车代驾");
        putExpSyn("包车", "旅游", "当地交通");
        putExpSyn("境外打车", "旅游", "当地交通");
        putExpSyn("特产", "旅游", "特产伴手");
        putExpSyn("伴手礼", "旅游", "特产伴手");
        putExpSyn("土特产", "旅游", "特产伴手");
        putExpSyn("请客", "人情", "请客吃饭");
        putExpSyn("请吃饭", "人情", "请客吃饭");
        putExpSyn("请客吃饭", "人情", "请客吃饭");
        putExpSyn("宴请", "人情", "请客吃饭");
        putExpSyn("招待", "人情", "请客吃饭");
        putExpSyn("孝敬", "人情", "孝敬长辈");
        putExpSyn("给爸妈", "人情", "孝敬长辈");
        putExpSyn("给父母", "人情", "孝敬长辈");
        putExpSyn("赡养", "人情", "孝敬长辈");
        putExpSyn("探望", "人情", "探望慰问");
        putExpSyn("慰问", "人情", "探望慰问");
        putExpSyn("探病", "人情", "探望慰问");
        putExpSyn("看望", "人情", "探望慰问");
        putExpSyn("狗粮", "宠物", "宠粮零食");
        putExpSyn("猫粮", "宠物", "宠粮零食");
        putExpSyn("宠粮", "宠物", "宠粮零食");
        putExpSyn("宠物零食", "宠物", "宠粮零食");
        putExpSyn("猫罐头", "宠物", "宠粮零食");
        putExpSyn("狗罐头", "宠物", "宠粮零食");
        putExpSyn("猫砂", "宠物", "猫砂用品");
        putExpSyn("猫砂盆", "宠物", "猫砂用品");
        putExpSyn("宠物尿垫", "宠物", "猫砂用品");
        putExpSyn("宠物医院", "宠物", "宠物医疗");
        putExpSyn("宠物诊所", "宠物", "宠物医疗");
        putExpSyn("宠物医疗", "宠物", "宠物医疗");
        putExpSyn("兽医", "宠物", "宠物医疗");
        putExpSyn("宠物洗澡", "宠物", "洗澡美容");
        putExpSyn("宠物美容", "宠物", "洗澡美容");
        putExpSyn("宠物SPA", "宠物", "洗澡美容");
        putExpSyn("宠物寄养", "宠物", "寄养绝育");
        putExpSyn("宠物绝育", "宠物", "寄养绝育");
        putExpSyn("宠物玩具", "宠物", "玩具窝垫");
        putExpSyn("猫抓板", "宠物", "玩具窝垫");
        putExpSyn("猫爬架", "宠物", "玩具窝垫");
        putExpSyn("猫窝", "宠物", "玩具窝垫");
        putExpSyn("狗窝", "宠物", "玩具窝垫");
        putExpSyn("奶粉", "育儿", "奶粉辅食");
        putExpSyn("婴儿米粉", "育儿", "奶粉辅食");
        putExpSyn("宝宝米粉", "育儿", "奶粉辅食");
        putExpSyn("辅食米粉", "育儿", "奶粉辅食");
        // 旧分类迁移沿用「米粉→奶粉辅食」；账单识别时「米粉」更常指餐饮，
        // getPresetSynonymRules 不导出该键，由 DefaultCategoryRules 的通用品类规则归到「餐饮」。
        putExpSyn("米粉", "育儿", "奶粉辅食");
        putExpSyn("辅食", "育儿", "奶粉辅食");
        putExpSyn("果泥", "育儿", "奶粉辅食");
        putExpSyn("磨牙棒", "育儿", "奶粉辅食");
        putExpSyn("婴儿食品", "育儿", "奶粉辅食");
        putExpSyn("纸尿裤", "育儿", "纸尿裤");
        putExpSyn("尿不湿", "育儿", "纸尿裤");
        putExpSyn("拉拉裤", "育儿", "纸尿裤");
        putExpSyn("童装", "育儿", "童装玩具");
        putExpSyn("玩具", "育儿", "童装玩具");
        putExpSyn("积木", "育儿", "童装玩具");
        putExpSyn("拼图", "育儿", "童装玩具");
        putExpSyn("遥控车", "育儿", "童装玩具");
        putExpSyn("毛绒玩具", "育儿", "童装玩具");
        putExpSyn("儿童玩具", "育儿", "童装玩具");
        putExpSyn("早教", "育儿", "早教托育");
        putExpSyn("托育", "育儿", "早教托育");
        putExpSyn("幼儿园", "育儿", "早教托育");
        putExpSyn("亲子园", "育儿", "早教托育");
        putExpSyn("托班", "育儿", "早教托育");
        putExpSyn("母婴用品", "育儿", "母婴用品");
        putExpSyn("奶瓶", "育儿", "母婴用品");
        putExpSyn("奶嘴", "育儿", "母婴用品");
        putExpSyn("吸奶器", "育儿", "母婴用品");
        putExpSyn("婴儿车", "育儿", "母婴用品");
        putExpSyn("安全座椅", "育儿", "母婴用品");
        putExpSyn("待产包", "育儿", "母婴用品");
        putExpSyn("儿科", "育儿", "儿童医疗");
        putExpSyn("儿童医院", "育儿", "儿童医疗");
        putExpSyn("儿童门诊", "育儿", "儿童医疗");
        putExpSyn("医美", "丽人", "医美项目");
        putExpSyn("整形", "丽人", "医美项目");
        putExpSyn("整容", "丽人", "医美项目");
        putExpSyn("玻尿酸", "丽人", "医美项目");
        putExpSyn("水光针", "丽人", "医美项目");
        putExpSyn("热玛吉", "丽人", "医美项目");
        putExpSyn("光子嫩肤", "丽人", "医美项目");
        putExpSyn("激光脱毛", "丽人", "医美项目");
        putExpSyn("SPA", "丽人", "SPA 养生");
        putExpSyn("水疗", "丽人", "SPA 养生");
        putExpSyn("温泉", "丽人", "SPA 养生");
        putExpSyn("汤泉", "丽人", "SPA 养生");
        putExpSyn("汗蒸", "丽人", "SPA 养生");
        putExpSyn("桑拿", "丽人", "SPA 养生");
        putExpSyn("养生会所", "丽人", "SPA 养生");
        putExpSyn("办公用品", "办公", "办公用品");
        putExpSyn("打印纸", "办公", "办公用品");
        putExpSyn("复印纸", "办公", "办公用品");
        putExpSyn("档案盒", "办公", "办公用品");
        putExpSyn("订书机", "办公", "办公用品");
        putExpSyn("硒鼓", "办公", "办公用品");
        putExpSyn("墨盒", "办公", "办公用品");
        putExpSyn("办公耗材", "办公", "办公用品");
        putExpSyn("差旅", "办公", "差旅垫付");
        putExpSyn("差旅费", "办公", "差旅垫付");
        putExpSyn("出差", "办公", "差旅垫付");
        putExpSyn("行业工具", "办公", "行业工具");
        putExpSyn("五金", "办公", "行业工具");
        putExpSyn("电钻", "办公", "行业工具");
        putExpSyn("扳手", "办公", "行业工具");
        putExpSyn("劳保用品", "办公", "行业工具");
        putExpSyn("商务宴请", "办公", "商务应酬");
        putExpSyn("商务应酬", "办公", "商务应酬");
        putExpSyn("招待费", "办公", "商务应酬");
        putExpSyn("利息", "金融", "利息罚息");
        putExpSyn("罚息", "金融", "利息罚息");
        putExpSyn("逾期利息", "金融", "利息罚息");
        putExpSyn("违约金", "金融", "利息罚息");
        putExpSyn("滞纳金", "金融", "利息罚息");
        putExpSyn("信用卡利息", "金融", "利息罚息");
        putExpSyn("个税", "金融", "税费代缴");
        putExpSyn("社保", "金融", "税费代缴");
        putExpSyn("公积金", "金融", "税费代缴");
        putExpSyn("税款", "金融", "税费代缴");
        putExpSyn("税费", "金融", "税费代缴");
        putExpSyn("增值税", "金融", "税费代缴");
        putExpSyn("契税", "金融", "税费代缴");
        putExpSyn("印花税", "金融", "税费代缴");
        putExpSyn("医保缴费", "金融", "税费代缴");
        putExpSyn("养老保险", "金融", "税费代缴");
        putExpSyn("社保缴费", "金融", "税费代缴");
        putExpSyn("住房公积金", "金融", "税费代缴");
        putExpSyn("投资亏损", "金融", "投资亏损");
        putExpSyn("基金亏损", "金融", "投资亏损");
        putExpSyn("股票亏损", "金融", "投资亏损");
        putExpSyn("理财亏损", "金融", "投资亏损");
        putExpSyn("分期手续费", "金融", "分期息费");
        putExpSyn("分期利息", "金融", "分期息费");
        putExpSyn("分期息费", "金融", "分期息费");
        putExpSyn("信用卡分期", "金融", "分期息费");
        putExpSyn("账单分期", "金融", "分期息费");
        putExpSyn("现金分期", "金融", "分期息费");
        putExpSyn("助学", "公益", "助学帮扶");
        putExpSyn("希望工程", "公益", "助学帮扶");
        putExpSyn("香火", "公益", "祈福香火");
        putExpSyn("功德", "公益", "祈福香火");
        putExpSyn("祈福", "公益", "祈福香火");
        putExpSyn("还愿", "公益", "祈福香火");
        putExpSyn("供灯", "公益", "祈福香火");
        putExpSyn("功德箱", "公益", "祈福香火");
        putExpSyn("志愿", "公益", "志愿物资");
        putExpSyn("志愿者", "公益", "志愿物资");
        putExpSyn("义工", "公益", "志愿物资");
        putExpSyn("志愿物资", "公益", "志愿物资");
        putExpSyn("丢失", "杂项", "丢失损耗");
        putExpSyn("遗失", "杂项", "丢失损耗");
        putExpSyn("损耗", "杂项", "丢失损耗");
        putExpSyn("被盗", "杂项", "丢失损耗");
        putExpSyn("罚款", "杂项", "罚款赔付");
        putExpSyn("赔付", "杂项", "罚款赔付");
        putExpSyn("赔偿", "杂项", "罚款赔付");
        putExpSyn("罚金", "杂项", "罚款赔付");
        putExpSyn("垫付", "杂项", "临时垫付");
        putExpSyn("代付", "杂项", "临时垫付");
        putExpSyn("临时垫付", "杂项", "临时垫付");
        putExpSyn("证件办理", "杂项", "证件办理");
        putExpSyn("办证", "杂项", "证件办理");
        putExpSyn("身份证", "杂项", "证件办理");
        putExpSyn("护照", "杂项", "证件办理");
        putExpSyn("通行证", "杂项", "证件办理");
        putExpSyn("居住证", "杂项", "证件办理");
        putExpSyn("社保卡", "杂项", "证件办理");
        putExpSyn("驾驶证", "杂项", "证件办理");
        putExpSyn("行驶证", "杂项", "证件办理");
        putExpSyn("出生证明", "杂项", "证件办理");
        putExpSyn("公证费", "杂项", "证件办理");

        // ==================== 生活场景与常见词补充（按二级分类细化） ====================
        // 服饰/洗衣：补复合词，避免「洗衣服」「衣服干洗」「洗衣粉」被「衣服」「洗衣」按插入顺序误判。
        putExpSyn("洗衣服", "服饰", "洗衣干洗");
        putExpSyn("衣服干洗", "服饰", "洗衣干洗");
        putExpSyn("洗羽绒服", "服饰", "洗衣干洗");
        putExpSyn("洗鞋", "服饰", "洗衣干洗");
        putExpSyn("改衣服", "服饰", "裁缝修补");
        putExpSyn("补衣服", "服饰", "裁缝修补");
        putExpSyn("羽绒服", "服饰", "上衣外套");
        putExpSyn("演出服", "服饰", "上衣外套");
        putExpSyn("洗衣粉", "购物", "个护清洁");
        putExpSyn("洗衣皂", "购物", "个护清洁");
        putExpSyn("洗衣凝珠", "购物", "个护清洁");
        putExpSyn("餐巾纸", "购物", "个护清洁");
        putExpSyn("面巾纸", "购物", "个护清洁");
        putExpSyn("餐具", "购物", "日用百货");
        putExpSyn("厨具", "购物", "日用百货");
        putExpSyn("餐垫", "购物", "日用百货");
        putExpSyn("野餐垫", "运动", "户外徒步");
        putExpSyn("保险箱", "购物", "家居用品");
        putExpSyn("保险柜", "购物", "家居用品");
        putExpSyn("咖啡机", "居家", "家具家电");
        putExpSyn("咖啡杯", "购物", "日用百货");
        putExpSyn("咖啡壶", "购物", "日用百货");
        putExpSyn("水果刀", "购物", "日用百货");

        // 数码配件：避免「充电线」「手机膜」被「充电」「手机」误判。
        putExpSyn("充电线", "数码", "配件外设");
        putExpSyn("充电头", "数码", "配件外设");
        putExpSyn("手机膜", "数码", "配件外设");
        putExpSyn("手机支架", "数码", "配件外设");
        putExpSyn("手机配件", "数码", "配件外设");
        putExpSyn("手机电池", "数码", "配件外设");
        putExpSyn("手机贴膜", "数码", "维修贴膜");
        putExpSyn("电脑配件", "数码", "配件外设");
        putExpSyn("智能手表", "数码", "配件外设");
        putExpSyn("智能手环", "数码", "配件外设");
        putExpSyn("手环", "数码", "配件外设");
        putExpSyn("移动硬盘", "数码", "配件外设");
        putExpSyn("u盘", "数码", "配件外设");
        // 「手机」是数码/手机电脑，但「手机话费/流量/套餐」属于通讯，需用复合词压过。
        putExpSyn("手机话费", "通讯", "手机话费");
        putExpSyn("手机充值", "通讯", "手机话费");
        putExpSyn("手机费", "通讯", "手机话费");
        putExpSyn("手机套餐", "通讯", "手机话费");
        putExpSyn("手机卡", "通讯", "手机话费");
        putExpSyn("手机流量", "通讯", "流量包");
        // 「电脑」是数码/手机电脑，但电脑包/桌椅/配件不属于手机电脑。
        putExpSyn("电脑包", "购物", "箱包配饰");
        putExpSyn("电脑椅", "居家", "家具家电");
        putExpSyn("电脑桌", "居家", "家具家电");

        // 美妆护肤：离线解析关键词含单字「面/粉」，先由完整词兜底。
        putExpSyn("面霜", "购物", "美妆护肤");
        putExpSyn("粉底液", "购物", "美妆护肤");
        putExpSyn("粉底", "购物", "美妆护肤");
        putExpSyn("粉饼", "购物", "美妆护肤");
        putExpSyn("散粉", "购物", "美妆护肤");
        putExpSyn("乳液", "购物", "美妆护肤");
        putExpSyn("眼霜", "购物", "美妆护肤");
        putExpSyn("爽肤水", "购物", "美妆护肤");

        // 交通：出租车不能被「租车」截胡；过路/加油/保养/车险补齐。
        putExpSyn("出租车", "交通", "打车网约");
        putExpSyn("出租车费", "交通", "打车网约");
        putExpSyn("顺风车", "交通", "打车网约");
        putExpSyn("代驾", "交通", "租车代驾");
        putExpSyn("代驾费", "交通", "租车代驾");
        putExpSyn("过路费", "交通", "停车过路");
        putExpSyn("高速费", "交通", "停车过路");
        putExpSyn("高速通行费", "交通", "停车过路");
        putExpSyn("通行费", "交通", "停车过路");
        putExpSyn("etc", "交通", "停车过路");
        putExpSyn("油费", "交通", "加油充电");
        putExpSyn("汽油费", "交通", "加油充电");
        putExpSyn("补胎", "交通", "车辆保养");
        putExpSyn("轮胎", "交通", "车辆保养");
        putExpSyn("年检", "交通", "车辆保养");
        putExpSyn("交通罚款", "交通", "违章罚款");
        putExpSyn("违章停车", "交通", "违章罚款");
        putExpSyn("动车", "交通", "火车高铁");
        putExpSyn("船票", "交通", "机票船票");
        putExpSyn("轮渡", "交通", "机票船票");
        putExpSyn("车险", "金融", "商业保险");
        putExpSyn("交强险", "金融", "商业保险");
        putExpSyn("保费", "金融", "商业保险");
        putExpSyn("车位费", "交通", "停车过路");
        putExpSyn("卫生院", "医疗", "挂号诊费");
        putExpSyn("垃圾费", "居家", "物业费");
        putExpSyn("垃圾处理费", "居家", "物业费");

        // 医疗健康：药店/医院/挂号/疫苗/牙科/配镜等常见输入。
        putExpSyn("药店", "医疗", "买药保健");
        putExpSyn("药房", "医疗", "买药保健");
        putExpSyn("药费", "医疗", "买药保健");
        putExpSyn("医院", "医疗", "挂号诊费");
        putExpSyn("诊所", "医疗", "挂号诊费");
        putExpSyn("门诊", "医疗", "挂号诊费");
        putExpSyn("急诊", "医疗", "挂号诊费");
        putExpSyn("挂号", "医疗", "挂号诊费");
        putExpSyn("挂号费", "医疗", "挂号诊费");
        putExpSyn("疫苗", "医疗", "体检疫苗");
        putExpSyn("拔牙", "医疗", "牙科眼科");
        putExpSyn("补牙", "医疗", "牙科眼科");
        putExpSyn("看牙", "医疗", "牙科眼科");
        putExpSyn("口腔医院", "医疗", "牙科眼科");
        putExpSyn("眼科医院", "医疗", "牙科眼科");
        putExpSyn("牙科医院", "医疗", "牙科眼科");
        putExpSyn("眼镜店", "医疗", "牙科眼科");
        putExpSyn("配眼镜", "医疗", "牙科眼科");
        putExpSyn("宠物看病", "宠物", "宠物医疗");
        putExpSyn("儿童看病", "育儿", "儿童医疗");

        // 购物与生活服务。
        putExpSyn("便利店", "购物", "日用百货");
        putExpSyn("小卖部", "购物", "日用百货");
        putExpSyn("山姆", "购物", "日用百货");
        putExpSyn("山姆会员商店", "购物", "日用百货");
        putExpSyn("菜市场", "餐饮", "买菜生鲜");
        putExpSyn("农贸市场", "餐饮", "买菜生鲜");
        putExpSyn("网购", "购物", "网购拼单");
        putExpSyn("拼单", "购物", "网购拼单");
        putExpSyn("拼团", "购物", "网购拼单");
        putExpSyn("唯品会", "购物", "网购拼单");
        putExpSyn("得物", "购物", "网购拼单");
        putExpSyn("转转", "购物", "网购拼单");
        putExpSyn("亚马逊", "购物", "网购拼单");
        putExpSyn("天猫国际", "购物", "网购拼单");
        putExpSyn("抖音商城", "购物", "网购拼单");
        putExpSyn("快手小店", "购物", "网购拼单");
        putExpSyn("邮费", "购物", "快递运费");
        putExpSyn("邮寄", "购物", "快递运费");
        putExpSyn("寄件", "购物", "快递运费");
        putExpSyn("邮寄费", "购物", "快递运费");
        // 办公场景的邮寄/招待需带上下文词，避免个人寄件、个人请客被归到办公。
        putExpSyn("办公邮寄", "办公", "邮寄快递");
        putExpSyn("公司寄件", "办公", "邮寄快递");
        putExpSyn("对公寄件", "办公", "邮寄快递");
        putExpSyn("办公寄件", "办公", "邮寄快递");
        putExpSyn("客户招待", "办公", "商务应酬");
        putExpSyn("业务招待", "办公", "商务应酬");

        // 餐饮与生鲜零食。
        putExpSyn("牛奶", "餐饮", "买菜生鲜");
        putExpSyn("酸奶", "餐饮", "买菜生鲜");
        putExpSyn("鸡蛋", "餐饮", "买菜生鲜");
        putExpSyn("蔬菜", "餐饮", "买菜生鲜");
        putExpSyn("大米", "餐饮", "买菜生鲜");
        putExpSyn("面粉", "餐饮", "买菜生鲜");
        putExpSyn("粉条", "餐饮", "买菜生鲜");
        putExpSyn("粉丝", "餐饮", "买菜生鲜");
        putExpSyn("食用油", "餐饮", "买菜生鲜");
        putExpSyn("猪肉", "餐饮", "买菜生鲜");
        putExpSyn("牛肉", "餐饮", "买菜生鲜");
        putExpSyn("羊肉", "餐饮", "买菜生鲜");
        putExpSyn("包子", "餐饮", "早餐");
        putExpSyn("油条", "餐饮", "早餐");
        putExpSyn("豆浆", "餐饮", "早餐");
        putExpSyn("煎饼", "餐饮", "早餐");
        putExpSyn("煎饼果子", "餐饮", "早餐");
        putExpSyn("鸡蛋灌饼", "餐饮", "早餐");
        putExpSyn("蛋糕", "餐饮", "零食水果");
        putExpSyn("牛奶糖", "餐饮", "零食水果");
        putExpSyn("冰淇淋", "餐饮", "零食水果");
        putExpSyn("巧克力", "餐饮", "零食水果");
        putExpSyn("饼干", "餐饮", "零食水果");
        putExpSyn("糖果", "餐饮", "零食水果");
        putExpSyn("鲜花饼", "餐饮", "零食水果");
        putExpSyn("火锅", "餐饮", "聚餐");
        putExpSyn("火锅底料", "餐饮", "买菜生鲜");
        putExpSyn("火锅食材", "餐饮", "买菜生鲜");
        putExpSyn("烧烤", "餐饮", "聚餐");
        putExpSyn("小笼包", "餐饮", "早餐");
        putExpSyn("香烟", "餐饮", "烟酒茶");
        putExpSyn("电子烟", "餐饮", "烟酒茶");
        putExpSyn("美团优选", "餐饮", "买菜生鲜");
        putExpSyn("多多买菜", "餐饮", "买菜生鲜");
        putExpSyn("淘宝买菜", "餐饮", "买菜生鲜");

        // 人情、公益、金融、居家、通讯、丽人。
        putExpSyn("鲜花", "人情", "节日礼物");
        putExpSyn("花店", "人情", "节日礼物");
        putExpSyn("买花", "人情", "节日礼物");
        putExpSyn("礼物", "人情", "节日礼物");
        putExpSyn("份子钱", "人情", "婚礼份子");
        putExpSyn("随礼", "人情", "婚礼份子");
        putExpSyn("随份子", "人情", "婚礼份子");
        putExpSyn("压岁钱", "人情", "红包转账");
        putExpSyn("捐赠", "公益", "慈善捐款");
        putExpSyn("缴税", "金融", "税费代缴");
        putExpSyn("纳税", "金融", "税费代缴");
        putExpSyn("报税", "金融", "税费代缴");
        putExpSyn("租房", "居家", "房租房贷");
        putExpSyn("月供", "居家", "房租房贷");
        putExpSyn("按揭", "居家", "房租房贷");
        putExpSyn("取暖费", "居家", "水电燃气");
        putExpSyn("暖气费", "居家", "水电燃气");
        putExpSyn("通讯费", "通讯", "手机话费");
        putExpSyn("美发", "丽人", "理发造型");
        putExpSyn("染发", "丽人", "理发造型");
        putExpSyn("烫发", "丽人", "理发造型");
        putExpSyn("剪头发", "丽人", "理发造型");
        putExpSyn("剪头", "丽人", "理发造型");
        putExpSyn("美睫", "丽人", "美甲美睫");

        // 教育、娱乐、旅游。
        putExpSyn("书店", "教育", "书籍资料");
        putExpSyn("图书", "教育", "书籍资料");
        putExpSyn("书本", "教育", "书籍资料");
        putExpSyn("教材", "教育", "书籍资料");
        putExpSyn("课本", "教育", "书籍资料");
        putExpSyn("补课", "教育", "网课培训");
        putExpSyn("课程", "教育", "网课培训");
        putExpSyn("驾校", "教育", "网课培训");
        putExpSyn("驾考", "教育", "考试报名");
        putExpSyn("演唱会", "娱乐", "电影演出");
        putExpSyn("话剧", "娱乐", "电影演出");
        putExpSyn("音乐会", "娱乐", "电影演出");
        putExpSyn("演出", "娱乐", "电影演出");
        putExpSyn("演出门票", "娱乐", "电影演出");
        putExpSyn("密室", "娱乐", "桌游密室");
        putExpSyn("密室逃脱", "娱乐", "桌游密室");
        putExpSyn("网吧", "娱乐", "休闲玩乐");
        putExpSyn("网咖", "娱乐", "休闲玩乐");
        putExpSyn("b站", "娱乐", "影音会员");
        putExpSyn("bilibili", "娱乐", "影音会员");
        putExpSyn("视频会员", "娱乐", "影音会员");
        putExpSyn("音乐会员", "娱乐", "影音会员");
        putExpSyn("景点", "旅游", "景点门票");
        putExpSyn("景区", "旅游", "景点门票");

        // ==================== 收入本地同义词字典 ====================
        putIncSyn("工资", "工资", "基本薪资");
        putIncSyn("薪资", "工资", "基本薪资");
        putIncSyn("加班", "工资", "加班费");
        putIncSyn("软件收入", "兼职", "副业接单");
        putIncSyn("奖金", "奖金", "绩效奖金");
        putIncSyn("年终奖", "奖金", "年终奖");
        putIncSyn("投资", "投资", "理财收益");
        putIncSyn("理财", "投资", "理财收益");
        putIncSyn("利息", "投资", "银行利息");
        putIncSyn("兼职", "兼职", "副业接单");
        putIncSyn("副业", "兼职", "副业接单");
        putIncSyn("红包", "礼金", "节日红包");
        putIncSyn("礼金", "礼金", "节日红包");
        putIncSyn("生活费", "礼金", "长辈给钱");
        putIncSyn("报销", "报销", "办公报销");
        putIncSyn("退款", "退款", "网购退款");
        putIncSyn("退税", "退款", "退税退费");
        putIncSyn("闲鱼", "闲置", "二手转卖");
        putIncSyn("闲置", "闲置", "二手转卖");
        putIncSyn("二手", "闲置", "二手转卖");
        putIncSyn("经营", "经营", "店铺营收");
        putIncSyn("房租", "经营", "房租收入");
        putIncSyn("返利", "补贴", "平台返利");
        putIncSyn("返现", "补贴", "消费返现");
        putIncSyn("补贴", "补贴", "政府补贴");
        putIncSyn("转账", "礼金", "节日红包");
        putIncSyn("收入", "工资", "");
        putIncSyn("其他", "补贴", "");
        // ==================== 扩充：收入细分高频词 ====================
        putIncSyn("高温津贴", "工资", "津贴补贴");
        putIncSyn("交通补贴", "工资", "津贴补贴");
        putIncSyn("餐补", "工资", "津贴补贴");
        putIncSyn("住房补贴", "工资", "津贴补贴");
        putIncSyn("话费补贴", "工资", "津贴补贴");
        putIncSyn("岗位津贴", "工资", "津贴补贴");
        putIncSyn("夜班津贴", "工资", "津贴补贴");
        putIncSyn("加班补贴", "工资", "津贴补贴");
        putIncSyn("试用期工资", "工资", "试用薪资");
        putIncSyn("试用薪资", "工资", "试用薪资");
        putIncSyn("提成", "奖金", "项目提成");
        putIncSyn("项目提成", "奖金", "项目提成");
        putIncSyn("销售提成", "奖金", "项目提成");
        putIncSyn("全勤奖", "奖金", "全勤奖");
        putIncSyn("全勤", "奖金", "全勤奖");
        putIncSyn("股权激励", "奖金", "股权激励");
        putIncSyn("期权", "奖金", "股权激励");
        putIncSyn("员工持股", "奖金", "股权激励");
        putIncSyn("股票收益", "投资", "股票收益");
        putIncSyn("股票分红", "投资", "股票收益");
        putIncSyn("股息", "投资", "股票收益");
        putIncSyn("基金分红", "投资", "基金分红");
        putIncSyn("基金收益", "投资", "基金分红");
        putIncSyn("国债", "投资", "债券国债");
        putIncSyn("债券", "投资", "债券国债");
        putIncSyn("债券利息", "投资", "债券国债");
        putIncSyn("国债逆回购", "投资", "债券国债");
        putIncSyn("可转债", "投资", "债券国债");
        putIncSyn("贵金属", "投资", "贵金属");
        putIncSyn("纸黄金", "投资", "贵金属");
        putIncSyn("积存金", "投资", "贵金属");
        putIncSyn("黄金收益", "投资", "贵金属");
        putIncSyn("余额宝", "投资", "理财收益");
        putIncSyn("零钱通", "投资", "理财收益");
        putIncSyn("理财通", "投资", "理财收益");
        putIncSyn("朝朝宝", "投资", "理财收益");
        putIncSyn("天天基金", "投资", "理财收益");
        putIncSyn("蚂蚁财富", "投资", "理财收益");
        putIncSyn("银行理财", "投资", "理财收益");
        putIncSyn("定期存款", "投资", "理财收益");
        putIncSyn("大额存单", "投资", "理财收益");
        putIncSyn("理财收益", "投资", "理财收益");
        putIncSyn("收益发放", "投资", "理财收益");
        putIncSyn("收益到账", "投资", "理财收益");
        putIncSyn("体验金", "投资", "理财收益");
        putIncSyn("自媒体", "兼职", "自媒体创作");
        putIncSyn("自媒体创作", "兼职", "自媒体创作");
        putIncSyn("广告分成", "兼职", "自媒体创作");
        putIncSyn("流量主", "兼职", "自媒体创作");
        putIncSyn("创作收益", "兼职", "自媒体创作");
        putIncSyn("直播打赏", "兼职", "自媒体创作");
        putIncSyn("视频收益", "兼职", "自媒体创作");
        putIncSyn("稿费", "兼职", "稿费版税");
        putIncSyn("稿酬", "兼职", "稿费版税");
        putIncSyn("版税", "兼职", "稿费版税");
        putIncSyn("咨询费", "兼职", "咨询家教");
        putIncSyn("家教", "兼职", "咨询家教");
        putIncSyn("课时费", "兼职", "咨询家教");
        putIncSyn("讲课费", "兼职", "咨询家教");
        putIncSyn("跑腿", "兼职", "跑腿代驾");
        putIncSyn("跑腿费", "兼职", "跑腿代驾");
        putIncSyn("代驾", "兼职", "跑腿代驾");
        putIncSyn("代驾收入", "兼职", "跑腿代驾");
        putIncSyn("闪送", "兼职", "跑腿代驾");
        putIncSyn("结婚礼金", "礼金", "婚礼收礼");
        putIncSyn("婚礼收礼", "礼金", "婚礼收礼");
        putIncSyn("份子钱", "礼金", "婚礼收礼");
        putIncSyn("随份子", "礼金", "婚礼收礼");
        putIncSyn("生日礼金", "礼金", "生日礼金");
        putIncSyn("生日红包", "礼金", "生日礼金");
        putIncSyn("压岁钱", "礼金", "节日红包");
        putIncSyn("过年红包", "礼金", "节日红包");
        putIncSyn("拜年红包", "礼金", "节日红包");
        putIncSyn("差旅报销", "报销", "差旅报销");
        putIncSyn("差旅费报销", "报销", "差旅报销");
        putIncSyn("出差报销", "报销", "差旅报销");
        putIncSyn("医保报销", "报销", "医保报销");
        putIncSyn("医保统筹", "报销", "医保报销");
        putIncSyn("医疗报销", "报销", "医保报销");
        putIncSyn("保险理赔", "报销", "保险理赔");
        putIncSyn("理赔", "报销", "保险理赔");
        putIncSyn("理赔款", "报销", "保险理赔");
        putIncSyn("车险理赔", "报销", "保险理赔");
        putIncSyn("押金", "退款", "押金退还");
        putIncSyn("押金退还", "退款", "押金退还");
        putIncSyn("退押金", "退款", "押金退还");
        putIncSyn("押金退回", "退款", "押金退还");
        putIncSyn("退票", "退款", "退票返款");
        putIncSyn("退票款", "退款", "退票返款");
        putIncSyn("退票返款", "退款", "退票返款");
        putIncSyn("旧物回收", "闲置", "旧物回收");
        putIncSyn("旧衣回收", "闲置", "旧物回收");
        putIncSyn("废品回收", "闲置", "旧物回收");
        putIncSyn("数码出清", "闲置", "数码出清");
        putIncSyn("卖手机", "闲置", "数码出清");
        putIncSyn("二手手机", "闲置", "数码出清");
        putIncSyn("闲置出租", "闲置", "闲置出租");
        putIncSyn("出租收入", "闲置", "闲置出租");
        putIncSyn("版权授权", "经营", "版权授权");
        putIncSyn("版权收入", "经营", "版权授权");
        putIncSyn("版权费", "经营", "版权授权");
        putIncSyn("专利授权", "经营", "版权授权");
        putIncSyn("合伙分红", "经营", "合伙分红");
        putIncSyn("股东分红", "经营", "合伙分红");
        putIncSyn("项目分红", "经营", "合伙分红");
        putIncSyn("中奖", "补贴", "中奖彩票");
        putIncSyn("彩票", "补贴", "中奖彩票");
        putIncSyn("中彩票", "补贴", "中奖彩票");
        putIncSyn("刮刮乐", "补贴", "中奖彩票");
        putIncSyn("抽奖中奖", "补贴", "中奖彩票");
        putIncSyn("奖学金", "补贴", "奖学金");
        putIncSyn("助学金", "补贴", "奖学金");
        putIncSyn("国家奖学金", "补贴", "奖学金");
        putIncSyn("励志奖学金", "补贴", "奖学金");
        // 收入生活场景补充
        putIncSyn("租金", "经营", "房租收入");
        putIncSyn("租金收入", "经营", "房租收入");
        putIncSyn("收租", "经营", "房租收入");
        putIncSyn("分红", "投资", "理财收益");
        putIncSyn("津贴", "工资", "津贴补贴");
        putIncSyn("货款", "经营", "店铺营收");
        putIncSyn("营业额", "经营", "店铺营收");
        putIncSyn("转转", "闲置", "二手转卖");
    }

    private CategoryPresetDefinitions() {
    }

    private static void putExpSyn(String key, String cat, String sub) {
        EXPENSE_SYNONYMS.put(key.toLowerCase(Locale.ROOT), new String[]{cat, sub});
    }

    private static void putIncSyn(String key, String cat, String sub) {
        INCOME_SYNONYMS.put(key.toLowerCase(Locale.ROOT), new String[]{cat, sub});
    }

    public static List<String> getPresetExpenseCategories() {
        List<String> list = new ArrayList<>(EXPENSE_TREE.keySet());
        list.add(CUSTOM_CATEGORY);
        return list;
    }

    public static List<String> getPresetIncomeCategories() {
        List<String> list = new ArrayList<>(INCOME_TREE.keySet());
        list.add(CUSTOM_CATEGORY);
        return list;
    }

    public static Map<String, List<String>> getPresetExpenseTree() {
        return Collections.unmodifiableMap(EXPENSE_TREE);
    }

    public static Map<String, List<String>> getPresetIncomeTree() {
        return Collections.unmodifiableMap(INCOME_TREE);
    }

    public static List<String> getPresetSubCategories(String parentCategory) {
        if (parentCategory == null) return Collections.emptyList();
        List<String> subs = EXPENSE_TREE.get(parentCategory);
        if (subs != null) return new ArrayList<>(subs);
        subs = INCOME_TREE.get(parentCategory);
        if (subs != null) return new ArrayList<>(subs);
        return Collections.emptyList();
    }

    public static boolean isPresetCategoryName(String name) {
        if (name == null) return false;
        return EXPENSE_TREE.containsKey(name) || INCOME_TREE.containsKey(name) || CUSTOM_CATEGORY.equals(name);
    }

    public static boolean isValidPresetCategory(int type, String cat) {
        if (cat == null) return false;
        return type == 1 ? INCOME_TREE.containsKey(cat) : EXPENSE_TREE.containsKey(cat);
    }

    public static boolean isValidPresetSubCategory(int type, String cat, String sub) {
        if (cat == null || sub == null || sub.isEmpty()) return false;
        List<String> subs = type == 1 ? INCOME_TREE.get(cat) : EXPENSE_TREE.get(cat);
        return subs != null && subs.contains(sub);
    }

    public static boolean isNoisyOrBroadText(String cleanText) {
        if (cleanText == null) return true;
        String trimmed = cleanText.trim();
        return trimmed.isEmpty() || NOISY_OR_BROAD_TEXTS.contains(trimmed);
    }

    public static boolean isAmbiguousOldCategory(int type, String oldCategory, String oldSubCategory) {
        if (oldSubCategory != null && !oldSubCategory.trim().isEmpty()) {
            return false;
        }
        String c = oldCategory == null ? "" : oldCategory.trim();
        if (c.isEmpty()) return true;
        return type == 1 ? AMBIGUOUS_INCOME_OLD_CATS.contains(c) : AMBIGUOUS_EXPENSE_OLD_CATS.contains(c);
    }

    /**
     * 使用本地确定性同义词字典尝试映射旧分类组合。
     * 优先匹配更具体的 oldSubCategory，再匹配 oldCategory；若命中则返回 [newCat, newSub]，否则返回 null。
     */
    public static String[] resolveByLocalDictionary(int type, String oldCategory, String oldSubCategory) {
        Map<String, String[]> dict = type == 1 ? INCOME_SYNONYMS : EXPENSE_SYNONYMS;
        String sub = oldSubCategory == null ? "" : oldSubCategory.trim();
        String cat = oldCategory == null ? "" : oldCategory.trim();

        // 1. 优先精确匹配旧二级分类（例如 购物·电费 -> 居家·水电燃气）
        if (!sub.isEmpty()) {
            String[] hit = dict.get(sub.toLowerCase(Locale.ROOT));
            if (hit != null) return new String[]{hit[0], hit[1]};
            for (Map.Entry<String, String[]> e : dict.entrySet()) {
                if (sub.toLowerCase(Locale.ROOT).contains(e.getKey()) && e.getKey().length() >= 2) {
                    return new String[]{e.getValue()[0], e.getValue()[1]};
                }
            }
        }

        // 2. 再匹配旧一级分类
        if (!cat.isEmpty()) {
            String[] hit = dict.get(cat.toLowerCase(Locale.ROOT));
            if (hit != null) return new String[]{hit[0], hit[1]};
            for (Map.Entry<String, String[]> e : dict.entrySet()) {
                if (cat.toLowerCase(Locale.ROOT).contains(e.getKey()) && e.getKey().length() >= 2) {
                    return new String[]{e.getValue()[0], e.getValue()[1]};
                }
            }
        }
        return null;
    }

    /**
     * 将本地同义词字典导出为“关键词 → 一级/二级分类”规则，供规则式分类兜底使用。
     * 排除了跨类型/范围过宽的纯分类名和支付渠道词，结果按关键词长度降序，保证“咖啡饮品”先于“咖啡”。
     * 分类结果是否可用仍由调用方按用户当前启用的分类树二次校验。
     */
    public static List<CategoryRule> getPresetSynonymRules(int type) {
        Map<String, String[]> dict = type == 1 ? INCOME_SYNONYMS : EXPENSE_SYNONYMS;
        Set<String> tooBroad = new HashSet<>(Arrays.asList(
                "微信", "支付宝", "其他", "其它", "收入", "转账", "手续", "会员"
        ));
        // 「米粉」在旧分类迁移里指婴幼儿辅食，但账单文本里更常指餐饮米粉；
        // 不导出为育儿规则，识别侧由 DefaultCategoryRules 的通用品类规则归到「餐饮」。
        Set<String> excludedFromExport = new HashSet<>(Arrays.asList("米粉"));
        List<Map.Entry<String, String[]>> entries = new ArrayList<>(dict.entrySet());
        Collections.sort(entries, (a, b) -> Integer.compare(b.getKey().length(), a.getKey().length()));
        List<CategoryRule> result = new ArrayList<>();
        for (Map.Entry<String, String[]> entry : entries) {
            String keyword = entry.getKey();
            String[] target = entry.getValue();
            if (keyword == null || keyword.length() < 2 || target == null || target.length < 2) continue;
            if (tooBroad.contains(keyword) || excludedFromExport.contains(keyword)
                    || target[0] == null || target[0].isEmpty()) continue;
            // 没有二级分类的同义词只能说明大类本身，不适合用来“从商户名猜分类”。
            if (target[1] == null || target[1].trim().isEmpty()) continue;
            result.add(new CategoryRule(keyword, target[0], target[1], type));
        }
        return result;
    }

    /**
     * 开启「预设分类」后附加到 AI 记账 System Prompt 的极简消歧边界规则。
     */
    public static String buildAiDisambiguationRules() {
        return "\n\n【标准预设分类消歧边界规则】"
                + "\n1. 餐饮 vs 购物：可直接吃喝的食品、外卖、饮品、零食生鲜归「餐饮」；日化洗护、纸巾百货、非食品超市采购归「购物」。"
                + "\n2. 服饰 vs 购物：穿戴在身上的衣服、裤子、鞋袜归「服饰」；美妆护肤、箱包、日用百货归「购物」。"
                + "\n3. 娱乐 vs 数码：视频/音乐/游戏会员与线下玩乐归「娱乐」；软件工具订阅、云盘、服务器、AI 会员与电子硬件归「数码」。"
                + "\n4. 交通 vs 旅游：日常通勤、打车、加油停车归「交通」；明确带有出游、酒店民宿、景区门票属性归「旅游」。"
                + "\n5. 餐饮 vs 人情：日常自吃或普通 AA 归「餐饮」；明确请客送礼、发红包、给长辈生活费归「人情」。"
                + "\n6. 居家 vs 通讯：手机话费与流量包归「通讯」；家庭宽带、水电燃气、房租物业归「居家」。"
                + "\n7. 杂项兜底：仅当无法合理归入前 19 个支出大类时才使用「杂项」。"
                + com.example.budgetapp.recognition.CategoryTaxonomy.buildPromptHints();
    }
}
