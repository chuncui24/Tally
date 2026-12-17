package com.example.budgetapp.recognition;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * 分类体系元数据：为二级分类声明维度、上下文门控与否定词。
 *
 * <p>只描述“怎么用分类”，不改分类名称与层级。规则匹配和向量二级预测共用这里的约束，
 * 避免「保险」被旅游/签证保险截胡、「超市 牛奶」被日用百货压过买菜生鲜等问题。</p>
 */
public final class CategoryTaxonomy {

    public enum Dimension {
        PRODUCT, TIME, SCENE, CHANNEL, SERVICE, RELATION, FALLBACK
    }

    public static final class Meta {
        public final Dimension dimension;
        public final boolean requiresContext;
        public final boolean autoPredict;
        public final List<String> contextKeywords;
        public final List<String> negativeKeywords;

        Meta(Dimension dimension, boolean requiresContext, boolean autoPredict,
             List<String> contextKeywords, List<String> negativeKeywords) {
            this.dimension = dimension == null ? Dimension.PRODUCT : dimension;
            this.requiresContext = requiresContext;
            this.autoPredict = autoPredict;
            this.contextKeywords = contextKeywords == null ? Collections.<String>emptyList() : contextKeywords;
            this.negativeKeywords = negativeKeywords == null ? Collections.<String>emptyList() : negativeKeywords;
        }
    }

    private static final Meta DEFAULT_META = new Meta(
            Dimension.PRODUCT, false, true,
            Collections.<String>emptyList(), Collections.<String>emptyList());

    private static final Map<String, Meta> OVERRIDES = new HashMap<>();

    static {
        // ===== 餐饮：时段 / 场景 / 品类三种维度分开声明 =====
        time(0, "餐饮", "早餐", "午餐", "晚餐", "夜宵");
        scene(0, "餐饮", "外卖", "聚餐");

        // ===== 渠道 / 服务 / 兜底维度 =====
        channel(0, "购物", "网购拼单");
        service(0, "购物", "快递运费");
        service(0, "娱乐", "足疗按摩");
        service(0, "旅游", "跟团导游", "当地交通");
        service(0, "办公", "打印复印", "差旅垫付", "邮寄快递");
        service(0, "医疗", "挂号诊费");
        service(0, "居家", "家政保洁", "维修安装");
        service(0, "数码", "软件订阅", "云盘服务", "维修贴膜");
        fallback(0, "娱乐", "休闲玩乐");
        fallback(0, "杂项", "其他支出");

        // ===== 跨大类子类：必须带上下文词才允许自动命中 =====
        context(0, "旅游", "签证保险",
                ctx("签证", "出境", "旅游", "旅行", "境外", "护照", "申根", "出国"), neg());
        context(0, "旅游", "当地交通",
                ctx("旅游", "旅行", "出游", "景区", "境外", "包车"), neg());
        context(0, "旅游", "特产伴手",
                ctx("特产", "伴手礼", "土特产", "旅游", "旅行", "景区"), neg());
        context(0, "办公", "邮寄快递",
                ctx("办公", "公司", "对公", "文件", "合同", "发票", "样品", "单位"),
                neg("网购", "淘宝", "京东", "拼多多", "退货"));
        context(0, "办公", "商务应酬",
                ctx("商务", "客户", "业务", "招待", "应酬", "对公", "公司"), neg());
        context(0, "办公", "差旅垫付",
                ctx("差旅", "出差", "垫付"), neg());
        context(0, "人情", "请客吃饭",
                ctx("请客", "请吃饭", "宴请", "招待", "聚餐"),
                neg("商务", "客户", "公司", "业务", "对公"));
        context(0, "育儿", "儿童医疗",
                ctx("儿童", "儿科", "宝宝", "孩子", "小儿"), neg());
        context(0, "宠物", "宠物医疗",
                ctx("宠物", "猫", "狗", "犬", "兽医"), neg());

        // ===== 否定词：出现更具体品类时，容器/大类规则让位 =====
        negative(0, "数码", "手机电脑",
                "话费", "流量", "套餐", "充值", "配件", "贴膜", "维修", "手机壳", "手机膜",
                "支架", "电池", "充电线", "充电头", "数据线", "耳机", "键盘", "鼠标",
                "显示器", "路由器", "智能手表", "手环");
        negative(0, "购物", "日用百货",
                "牛奶", "酸奶", "鸡蛋", "蔬菜", "水果", "大米", "面粉", "食用油", "猪肉",
                "牛肉", "羊肉", "买菜", "生鲜", "零食", "咖啡", "奶茶", "香烟", "烟酒",
                "药品", "买药", "药房", "药店", "蛋糕", "面包", "饼干", "巧克力");
    }

    private CategoryTaxonomy() {
    }

    public static Meta metaOf(int type, String parent, String sub) {
        Meta m = OVERRIDES.get(key(type, parent, sub));
        return m == null ? DEFAULT_META : m;
    }

    public static Dimension dimensionOf(int type, String parent, String sub) {
        return metaOf(type, parent, sub).dimension;
    }

    public static boolean isTimeSub(int type, String parent, String sub) {
        return dimensionOf(type, parent, sub) == Dimension.TIME;
    }

    public static boolean isSceneSub(int type, String parent, String sub) {
        return dimensionOf(type, parent, sub) == Dimension.SCENE;
    }

    public static boolean isContextGated(int type, String parent, String sub) {
        return metaOf(type, parent, sub).requiresContext;
    }

    public static boolean isAutoPredictable(int type, String parent, String sub) {
        return metaOf(type, parent, sub).autoPredict;
    }

    /**
     * 文本是否允许命中该二级分类：
     * 1) requiresContext 的子类必须出现任一上下文词；
     * 2) 出现否定词时拒绝该子类，让更具体的品类规则继续匹配。
     */
    public static boolean allowsText(int type, String parent, String sub, String text) {
        Meta m = metaOf(type, parent, sub);
        String t = text == null ? "" : text.toLowerCase(Locale.ROOT);
        if (m.requiresContext && !containsAny(t, m.contextKeywords)) return false;
        if (containsAny(t, m.negativeKeywords)) return false;
        return true;
    }

    /** 生成给 AI 提示词使用的二级边界说明，避免手写规则与元数据脱节。 */
    public static String buildPromptHints() {
        StringBuilder sb = new StringBuilder();
        sb.append("\n8. 餐饮二级优先级：明确场景词（外卖/聚餐）优先于明确品类词（咖啡饮品/零食水果/买菜生鲜/烟酒茶），")
                .append("品类词优先于时段词（早餐/午餐/晚餐/夜宵）；只有餐厅/快餐品牌时归「餐饮」一级，不猜时段。");
        List<Map.Entry<String, Meta>> entries = new ArrayList<>(OVERRIDES.entrySet());
        Collections.sort(entries, new Comparator<Map.Entry<String, Meta>>() {
            @Override
            public int compare(Map.Entry<String, Meta> a, Map.Entry<String, Meta> b) {
                return a.getKey().compareTo(b.getKey());
            }
        });
        for (Map.Entry<String, Meta> e : entries) {
            Meta m = e.getValue();
            if (!m.requiresContext && m.negativeKeywords.isEmpty()) continue;
            String[] parts = e.getKey().split("\\|", 3);
            String path = parts.length == 3 ? parts[1] + "/" + parts[2] : e.getKey();
            if (m.requiresContext) {
                sb.append("\n- ").append(path).append(" 仅在文本包含 [")
                        .append(join(m.contextKeywords)).append("] 之一时使用");
                if (!m.negativeKeywords.isEmpty()) {
                    sb.append("，且不能包含 [").append(join(m.negativeKeywords)).append("]");
                }
                sb.append("。");
            } else if (!m.negativeKeywords.isEmpty()) {
                sb.append("\n- 文本包含 [").append(join(m.negativeKeywords)).append("] 时，不要归入 ")
                        .append(path).append("。");
            }
        }
        return sb.toString();
    }

    private static boolean containsAny(String text, List<String> keywords) {
        for (String k : keywords) {
            if (k != null && !k.isEmpty() && text.contains(k.toLowerCase(Locale.ROOT))) return true;
        }
        return false;
    }

    private static String join(List<String> items) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < items.size(); i++) {
            if (i > 0) sb.append("/");
            sb.append(items.get(i));
        }
        return sb.toString();
    }

    private static String key(int type, String parent, String sub) {
        return type + "|" + (parent == null ? "" : parent.trim()) + "|" + (sub == null ? "" : sub.trim());
    }

    private static List<String> ctx(String... values) {
        return Collections.unmodifiableList(Arrays.asList(values));
    }

    private static List<String> neg(String... values) {
        return Collections.unmodifiableList(Arrays.asList(values));
    }

    private static void time(int type, String parent, String... subs) {
        for (String sub : subs) put(type, parent, sub, Dimension.TIME, false, true, null, null);
    }

    private static void scene(int type, String parent, String... subs) {
        for (String sub : subs) put(type, parent, sub, Dimension.SCENE, false, true, null, null);
    }

    private static void channel(int type, String parent, String... subs) {
        for (String sub : subs) put(type, parent, sub, Dimension.CHANNEL, false, true, null, null);
    }

    private static void service(int type, String parent, String... subs) {
        for (String sub : subs) put(type, parent, sub, Dimension.SERVICE, false, true, null, null);
    }

    private static void fallback(int type, String parent, String... subs) {
        for (String sub : subs) put(type, parent, sub, Dimension.FALLBACK, false, false, null, null);
    }

    private static void context(int type, String parent, String sub, List<String> ctx, List<String> neg) {
        put(type, parent, sub, Dimension.PRODUCT, true, true, ctx, neg);
    }

    private static void negative(int type, String parent, String sub, String... negatives) {
        put(type, parent, sub, Dimension.PRODUCT, false, true, null, neg(negatives));
    }

    private static void put(int type, String parent, String sub, Dimension dim,
                            boolean requiresContext, boolean autoPredict,
                            List<String> ctx, List<String> neg) {
        OVERRIDES.put(key(type, parent, sub),
                new Meta(dim, requiresContext, autoPredict, ctx, neg));
    }
}
