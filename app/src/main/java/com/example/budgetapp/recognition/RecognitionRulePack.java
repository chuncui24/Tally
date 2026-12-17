package com.example.budgetapp.recognition;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * 可审计的默认识别规则包。
 *
 * <p>规则来源是“可观察行为”的重新实现，而不是复制竞品代码：
 * - 支持包与页面触发词参考钱迹 4.5.6 的公开资源/可读规则逻辑，并补齐 Tally 已存在的平台分支；
 * - OCR 按钮/券后噪声词参考钱迹对账单文本的过滤范围，重新整理为只过滤“整行噪声”，不删除商户名中的子串；
 * - 银行别名参考钱迹资产匹配中的全称/简称映射，作为 Tally 数据库模糊匹配前的规范化。</p>
 */
public final class RecognitionRulePack {

    private RecognitionRulePack() {}

    public static final int DEFAULT_TRIGGER_SEED_VERSION = 1;

    public static final String PKG_WECHAT = "com.tencent.mm";
    public static final String PKG_ALIPAY = "com.eg.android.AlipayGphone";
    public static final String PKG_JD = "com.jingdong.app.mall";
    public static final String PKG_PINDUODUO = "com.xunmeng.pinduoduo";
    public static final String PKG_DOUYIN = "com.ss.android.ugc.aweme";
    public static final String PKG_TAOBAO = "com.taobao.taobao";
    public static final String PKG_MEITUAN = "com.sankuai.meituan";
    public static final String PKG_MEITUAN_WAIMAI = "com.sankuai.meituan.takeoutnew";
    public static final String PKG_UNIONPAY = "com.unionpay";
    public static final String PKG_DOUSHENGSHENG = "com.ss.android.ugc.lifeservices";
    public static final String PKG_ELEME = "me.ele";
    public static final String PKG_DIGITAL_RMB = "cn.gov.pbc.dcep";

    private static final int EXPENSE = 0;
    private static final int INCOME = 1;

    private static final Map<String, Set<String>> EXPENSE_TRIGGERS = new LinkedHashMap<>();
    private static final Map<String, Set<String>> INCOME_TRIGGERS = new LinkedHashMap<>();

    /**
     * 仅收录足够强的支付/收款结果短语，避免“付款方式”“确认付款”等确认页按钮误触发。
     * 平台专属页面优先由 SelectToSpeakService 的处理器消费，这里只作为通用兜底。
     */
    static {
        addPair(PKG_WECHAT,
                set("支付成功", "付款成功", "支付完成"),
                set("收款成功", "已收款", "已收钱", "收款到账", "转账-来自", "经营收款-来自",
                        "微信红包-来自", "二维码收款-", "已存入零钱", "退款到账", "退款成功"));

        addPair(PKG_ALIPAY,
                set("支付成功", "付款成功", "交易成功", "支付完成", "付款完成"),
                set("收款成功", "已收款", "收款到账", "到账提醒", "退款成功", "退款到账"));

        addPair(PKG_UNIONPAY,
                set("支付成功", "付款成功", "交易成功", "消费成功"),
                set("收款成功", "到账提醒", "退款成功"));

        Set<String> shopExpense = set("支付成功", "付款成功", "支付完成", "订单支付成功");
        Set<String> shopIncome = set("退款成功", "退款到账", "已退款");
        addPair(PKG_JD, shopExpense, shopIncome);
        addPair(PKG_PINDUODUO, shopExpense, shopIncome);
        addPair(PKG_DOUYIN, shopExpense, shopIncome);
        addPair(PKG_TAOBAO, shopExpense, shopIncome);
        addPair(PKG_MEITUAN, shopExpense, shopIncome);
        addPair(PKG_MEITUAN_WAIMAI, shopExpense, shopIncome);
        addPair(PKG_DOUSHENGSHENG, shopExpense, shopIncome);
        addPair(PKG_ELEME, shopExpense, shopIncome);
        addPair(PKG_DIGITAL_RMB,
                set("支付成功", "付款成功", "交易完成"),
                set("收款成功", "到账提醒", "退款成功"));
    }

    private static void addPair(String pkg, Set<String> expense, Set<String> income) {
        EXPENSE_TRIGGERS.put(pkg, Collections.unmodifiableSet(expense));
        INCOME_TRIGGERS.put(pkg, Collections.unmodifiableSet(income));
    }

    private static Set<String> set(String... values) {
        return new LinkedHashSet<>(Arrays.asList(values));
    }

    /** 返回默认触发短语副本；未知包或非法类型返回空集，不会放宽成“任意文本”。 */
    public static Set<String> getDefaultTriggers(String packageName, int type) {
        if (type != EXPENSE && type != INCOME) return new LinkedHashSet<>();
        Map<String, Set<String>> source = type == INCOME ? INCOME_TRIGGERS : EXPENSE_TRIGGERS;
        Set<String> found = packageName == null ? null : source.get(packageName);
        return found == null ? new LinkedHashSet<>() : new LinkedHashSet<>(found);
    }

    public static Set<String> getSupportedDefaultPackages() {
        return Collections.unmodifiableSet(EXPENSE_TRIGGERS.keySet());
    }

    // ======================= OCR 商户行噪声 =======================

    /**
     * 只做“整行等于噪声词”过滤。不会因为商户名包含“会员”“详情”等子串就把整行删除。
     * 这些是支付/电商页面按钮、营销入口与券文案，通常不是交易对方。
     */
    private static final Set<String> OCR_UI_NOISE_LINES = Collections.unmodifiableSet(new LinkedHashSet<>(Arrays.asList(
            "收起", "展开", "收起更多", "展开更多", "返回", "返回商家", "返回聊天", "关闭", "完成", "更多", "设置",
            "回首页", "首页", "全部账单", "账单详情", "更多信息", "账单管理", "账单分类", "请选择", "查看往来记录",
            "对此订单有疑问", "对订单有疑惑", "账单服务", "交易服务", "管理扣费服务", "管理自动扣款", "关联记录",
            "查看关联记录", "公众号", "商家电话", "商家小程序", "发起群收款", "复制", "查看订单", "查看拼单拼团详情",
            "分享", "分享商品", "保存图片", "下载", "再来一单", "再买一单", "申请退款", "申请开票", "催发货",
            "详情", "修改", "查看", "交易快照", "服务保障", "运费险", "只卖好货", "联系商家", "联系商家服务顾问",
            "联系小程序客服", "客服中心", "客服", "帮助", "帮助中心", "常见问题", "投诉", "举报", "删除订单",
            "取消订单", "申请售后", "申请电子回单", "申请电子凭证", "开发票", "进入小程序", "前往小程序", "去看看",
            "去查看", "查看详情", "去领取", "立即领取", "去设置", "去申请", "去分期", "知道了", "我知道了", "屏蔽",
            "确定", "取消", "拒绝", "领取", "立即同步", "邀请好友拼单", "直接免拼", "再次拼单", "追加评价", "写评价",
            "致电商家", "送朋友", "加购物车", "展开更多", "查看收益明细", "查看提现到账进度", "更多功能按钮",
            "为您推荐", "为你推荐", "猜你喜欢", "推荐服务", "更多服务", "广告", "领券", "优惠活动", "凑单", "会员",
            "开通会员", "商品推荐", "视频号", "服务号", "订阅号消息", "活动规则", "立即抽奖", "谢谢参与", "查看全部",
            "快速解决问题", "商品降价怎么办", "什么时候发货", "取消订单多久完成", "订单详情", "店铺客服",
            "联系客服", "使用须知", "使用说明", "有效日期", "使用时间", "适用规则", "查看更多", "付款码", "付款条码",
            "付款二维码", "分期付款", "摇一摇", "点击领取优惠", "收款小账本", "更多设置", "支付奖励", "支付有礼",
            "本服务由财付通提供", "本服务由财付通和微众银行提供", "退款", "退款详情", "加载中", "加载中...",
            "正在加载", "公告", "展开全部", "收起全部", "全部", "暂无数据", "网络错误", "重新加载", "消息", "发现", "服务",
            // 微信「账单管理」区块等页面开关/入口文案，容易被 OCR 当成独立行。整行过滤，不影响真实商户。
            "计入收支", "不计入收支", "我的消费图鉴", "使用记账本", "使用记账本，查看自定义分类、标签统计",
            "查看自定义分类", "查看自定义分类、标签统计", "标签统计", "标签", "标签 请选择", "已选择"
    )));

    private static final List<Pattern> PROMO_LINE_PATTERNS = Collections.unmodifiableList(Arrays.asList(
            Pattern.compile("^立即领取\\s*\\d+\\s*积分$"),
            Pattern.compile("^已过期，下单后.*$"),
            Pattern.compile("^券后[¥￥].*$"),
            Pattern.compile("^直降[¥￥].*$"),
            Pattern.compile("^\\d+(?:\\.\\d+)?京豆$"),
            Pattern.compile("^限时领\\d+京豆$"),
            Pattern.compile("^(?:已)?抢光\\s*\\d+次?$")
    ));

    /** 是否为整行 UI 噪声或促销券文案；只用于过滤候选商户名，不用于金额行。 */
    public static boolean isOcrUiNoise(String rawLine) {
        if (rawLine == null) return true;
        String line = rawLine.trim()
                .replace('：', ':')
                .replace("：", ":")
                .replaceFirst("^[·•\\-—>＞›»\\s]+", "")
                .replaceFirst("[\\s>＞›»。．.!！]+$", "")
                .trim();
        if (line.isEmpty()) return true;
        if (line.length() > 1 && line.endsWith(":")) line = line.substring(0, line.length() - 1).trim();
        if (OCR_UI_NOISE_LINES.contains(line)) return true;
        for (Pattern p : PROMO_LINE_PATTERNS) {
            if (p.matcher(line).matches()) return true;
        }
        return false;
    }

    public static boolean isPromotionalLine(String rawLine) {
        if (rawLine == null) return false;
        String line = rawLine.trim();
        for (Pattern p : PROMO_LINE_PATTERNS) {
            if (p.matcher(line).matches()) return true;
        }
        return false;
    }

    /**
     * 构造用于「猜分类」的文本：保留商户/商品说明等主体信息，剔除付款方式、账单分类字段、
     * 时间、标签、优惠金额与页面开关等非主体行，避免「付款方式 红包」把消费误判成人情红包。
     */
    private static final String[] NON_SUBJECT_LINE_PREFIXES = {
            "付款方式", "支付方式", "交易方式", "创建时间", "支付时间", "交易时间", "到账时间", "订单时间",
            "标签", "账单分类", "交易分类", "消费分类", "计入收支", "不计入收支", "请选择", "更多",
            "使用记账本", "查看自定义分类", "标签统计", "我的消费图鉴", "优惠", "原价", "已省", "立减",
            "折扣", "实付", "应付", "合计", "总计", "订单金额", "商品金额", "余额", "可用额度", "积分",
            "满减", "代金券", "红包抵扣", "找零", "¥", "￥", "-¥", "+¥", "−¥"
    };

    public static String buildCategorySignalText(String rawText) {
        if (rawText == null) return "";
        StringBuilder sb = new StringBuilder();
        for (String rawLine : rawText.replace('\r', '\n').split("\n")) {
            String line = rawLine.trim();
            if (line.isEmpty()) continue;
            boolean drop = false;
            for (String prefix : NON_SUBJECT_LINE_PREFIXES) {
                if (line.startsWith(prefix)) {
                    drop = true;
                    break;
                }
            }
            if (drop) continue;
            if (sb.length() > 0) sb.append('\n');
            sb.append(line);
        }
        return sb.toString();
    }
    public static int getOcrNoiseLineCount() {
        return OCR_UI_NOISE_LINES.size();
    }

    // ======================= 银行 / 支付方式别名 =======================

    private static final Map<String, String> BANK_ALIAS_TO_CANONICAL = new LinkedHashMap<>();
    private static final List<String> BANK_CANONICALS = new ArrayList<>();

    static {
        bank("中国农业银行", "农业银行", "农行");
        bank("中国建设银行", "建设银行", "建行");
        bank("中国工商银行", "工商银行", "工行");
        bank("中国银行", "中行");
        bank("交通银行", "交行");
        bank("招商银行", "招行");
        bank("浦发银行", "浦发");
        bank("民生银行", "民生");
        bank("兴业银行", "兴业");
        bank("光大银行", "光大");
        bank("广发银行", "广发");
        bank("平安银行", "平安");
        bank("中国邮政储蓄银行", "中国邮政储蓄", "邮政储蓄银行", "邮储银行", "邮政储蓄", "邮储");
        bank("中信银行", "中信");
        bank("华夏银行", "华夏");
    }

    private static void bank(String canonical, String... aliases) {
        BANK_CANONICALS.add(canonical);
        BANK_ALIAS_TO_CANONICAL.put(canonical, canonical);
        for (String alias : aliases) BANK_ALIAS_TO_CANONICAL.put(alias, canonical);
    }

    private static final List<String> BANK_CONTEXT_HINTS = Arrays.asList(
            "银行", "储蓄", "信用", "账户", "卡", "钱包", "支付"
    );

    /**
     * 将“招行 / 招商银行储蓄卡(4260) / 农行信用卡”统一成完整银行名，便于与资产账户名双向匹配。
     * 没有银行上下文的普通商户名（例如“平安保险”）原样返回，避免把保险公司当银行卡。
     */
    public static String canonicalizeBankText(String raw) {
        if (raw == null) return "";
        String text = raw.trim();
        if (text.isEmpty()) return "";
        // 先保护已经完整的银行全称，防止“农业银行”被再次替换成“中国中国农业银行”。
        List<String> placeholders = new ArrayList<>();
        String working = text;
        for (int i = 0; i < BANK_CANONICALS.size(); i++) {
            String canonical = BANK_CANONICALS.get(i);
            if (working.contains(canonical)) {
                String token = "\u0001B" + i + "\u0001";
                working = working.replace(canonical, token);
                placeholders.add(token);
            }
        }

        boolean hasBankContext = false;
        for (String hint : BANK_CONTEXT_HINTS) {
            if (text.contains(hint)) {
                hasBankContext = true;
                break;
            }
        }

        // 整行就是一个简称时，不需要额外上下文。
        boolean exactAlias = BANK_ALIAS_TO_CANONICAL.containsKey(text);
        if (hasBankContext || exactAlias) {
            List<Map.Entry<String, String>> aliases = new ArrayList<>(BANK_ALIAS_TO_CANONICAL.entrySet());
            aliases.sort(new Comparator<Map.Entry<String, String>>() {
                @Override
                public int compare(Map.Entry<String, String> a, Map.Entry<String, String> b) {
                    return Integer.compare(b.getKey().length(), a.getKey().length());
                }
            });
            for (Map.Entry<String, String> e : aliases) {
                String alias = e.getKey();
                if (alias.equals(e.getValue()) || working.contains(alias.toLowerCase(Locale.ROOT))) {
                    // 中文别名大小写无关；working 保留原字符，转小写替换仅对英文别名有意义，本表均为中文。
                    int canonicalIndex = BANK_CANONICALS.indexOf(e.getValue());
                    // 新替换出的全称同样先占位，避免“邮政储蓄银行”被后续短别名再次替换。
                    working = working.replace(alias, "\u0002B" + canonicalIndex + "\u0002");
                }
            }
        }
        for (int i = 0; i < BANK_CANONICALS.size(); i++) {
            working = working.replace("\u0001B" + i + "\u0001", BANK_CANONICALS.get(i));
            working = working.replace("\u0002B" + i + "\u0002", BANK_CANONICALS.get(i));
        }
        return working;
    }

    public static Map<String, String> getBankAliasSnapshot() {
        return Collections.unmodifiableMap(new LinkedHashMap<>(BANK_ALIAS_TO_CANONICAL));
    }

    public static List<String> getAllDefaultTriggerKeywords(int type) {
        Map<String, Set<String>> source = type == INCOME ? INCOME_TRIGGERS : EXPENSE_TRIGGERS;
        List<String> all = new ArrayList<>();
        for (Set<String> set : source.values()) all.addAll(set);
        return all;
    }
}
