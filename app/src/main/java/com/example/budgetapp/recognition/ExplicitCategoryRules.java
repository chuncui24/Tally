package com.example.budgetapp.recognition;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * 截图 / 账单页里「平台已经给出的分类字段」解析。
 *
 * <p>微信、支付宝等账单详情会直接给出「账单分类：投资理财」「交易分类 餐饮美食」等字段。
 * 这是平台侧已经确认过的分类，比从商户名猜分类可靠得多，因此在分类优先级中排在
 * 用户规则之后、内置品牌/同义词规则之前。</p>
 *
 * <p>本类只做纯逻辑解析与映射，不依赖 Android，便于 JVM 单测。映射目标一律以调用方传入的
 * 用户当前启用分类树（{@code tree}）为准：用户关闭或删除了对应分类时不会越权写入。</p>
 */
public final class ExplicitCategoryRules {

    private ExplicitCategoryRules() {}

    private static final String[] DECLARED_LABELS = {
            "账单分类", "交易分类", "消费分类", "支付分类", "消费类别", "交易类别", "账单类别", "分类"
    };

    private static final class Mapping {
        final String keyword;
        final int type; // -1 表示收支通用
        final String category;
        final String subCategory;

        Mapping(String keyword, int type, String category, String subCategory) {
            this.keyword = keyword;
            this.type = type;
            this.category = category;
            this.subCategory = subCategory;
        }
    }

    private static final List<Mapping> MAPPINGS = Collections.unmodifiableList(Arrays.asList(
            // ===== 支出：平台分类名 → Tally 预设分类 =====
            new Mapping("餐饮美食", 0, "餐饮", ""),
            new Mapping("美食餐饮", 0, "餐饮", ""),
            new Mapping("交通出行", 0, "交通", ""),
            new Mapping("日用百货", 0, "购物", "日用百货"),
            new Mapping("购物消费", 0, "购物", ""),
            new Mapping("网上购物", 0, "购物", "网购拼单"),
            new Mapping("服饰装扮", 0, "服饰", ""),
            new Mapping("服饰鞋包", 0, "服饰", ""),
            new Mapping("数码电器", 0, "数码", ""),
            new Mapping("数码电子", 0, "数码", ""),
            new Mapping("美容美发", 0, "丽人", ""),
            new Mapping("美容护肤", 0, "购物", "美妆护肤"),
            new Mapping("医疗健康", 0, "医疗", ""),
            new Mapping("教育培训", 0, "教育", ""),
            new Mapping("文化休闲", 0, "娱乐", ""),
            new Mapping("休闲娱乐", 0, "娱乐", ""),
            new Mapping("运动户外", 0, "运动", ""),
            new Mapping("旅游度假", 0, "旅游", ""),
            new Mapping("旅游出行", 0, "旅游", ""),
            new Mapping("住房物业", 0, "居家", ""),
            new Mapping("生活缴费", 0, "居家", ""),
            new Mapping("生活服务", 0, "居家", ""),
            new Mapping("爱车养车", 0, "交通", "车辆保养"),
            new Mapping("宠物", 0, "宠物", ""),
            new Mapping("母婴", 0, "育儿", ""),
            new Mapping("服饰", 0, "服饰", ""),
            new Mapping("公益捐赠", 0, "公益", "慈善捐款"),
            new Mapping("转账红包", 0, "人情", "红包转账"),
            new Mapping("微信红包", 0, "人情", "红包转账"),
            new Mapping("发红包", 0, "人情", "红包转账"),
            new Mapping("金融理财", 0, "金融", ""),
            new Mapping("投资理财", 0, "金融", ""),
            new Mapping("保险", 0, "金融", "商业保险"),
            new Mapping("手续费", 0, "金融", "手续费"),
            new Mapping("交通违章", 0, "交通", "违章罚款"),
            new Mapping("充值缴费", 0, "居家", ""),
            new Mapping("住房", 0, "居家", ""),
            new Mapping("日用", 0, "购物", "日用百货"),
            new Mapping("餐饮", 0, "餐饮", ""),
            new Mapping("交通", 0, "交通", ""),
            new Mapping("购物", 0, "购物", ""),
            new Mapping("医疗", 0, "医疗", ""),
            new Mapping("教育", 0, "教育", ""),
            new Mapping("娱乐", 0, "娱乐", ""),
            new Mapping("运动", 0, "运动", ""),
            new Mapping("旅游", 0, "旅游", ""),
            new Mapping("居家", 0, "居家", ""),
            new Mapping("数码", 0, "数码", ""),
            new Mapping("食品饮料", 0, "餐饮", ""),
            new Mapping("食品酒水", 0, "餐饮", ""),
            new Mapping("酒水饮料", 0, "餐饮", ""),
            new Mapping("美容", 0, "丽人", ""),
            new Mapping("学习培训", 0, "教育", ""),
            new Mapping("培训", 0, "教育", ""),
            new Mapping("通讯", 0, "通讯", ""),
            new Mapping("通讯缴费", 0, "通讯", "手机话费"),
            new Mapping("话费", 0, "通讯", "手机话费"),
            new Mapping("房租", 0, "居家", "房租房贷"),
            new Mapping("房贷", 0, "居家", "房租房贷"),
            new Mapping("物业", 0, "居家", "物业费"),
            new Mapping("办公", 0, "办公", ""),
            new Mapping("养车", 0, "交通", "车辆保养"),
            new Mapping("汽车服务", 0, "交通", "车辆保养"),

            // ===== 收入：平台分类名 → Tally 预设分类 =====
            new Mapping("投资理财", 1, "投资", "理财收益"),
            new Mapping("金融理财", 1, "投资", "理财收益"),
            new Mapping("理财收益", 1, "投资", "理财收益"),
            new Mapping("投资理财收益", 1, "投资", "理财收益"),
            new Mapping("基金理财", 1, "投资", "基金分红"),
            new Mapping("股票收益", 1, "投资", "股票收益"),
            new Mapping("转账红包", 1, "礼金", "节日红包"),
            new Mapping("微信红包", 1, "礼金", "节日红包"),
            new Mapping("红包", 1, "礼金", "节日红包"),
            new Mapping("礼金", 1, "礼金", "节日红包"),
            new Mapping("保险理赔", 1, "报销", "保险理赔"),
            new Mapping("工资薪酬", 1, "工资", ""),
            new Mapping("工资", 1, "工资", ""),
            new Mapping("薪资", 1, "工资", ""),
            new Mapping("奖金", 1, "奖金", ""),
            new Mapping("兼职", 1, "兼职", ""),
            new Mapping("报销", 1, "报销", ""),
            new Mapping("退款", 1, "退款", ""),
            new Mapping("闲置", 1, "闲置", ""),
            new Mapping("经营", 1, "经营", ""),
            new Mapping("补贴", 1, "补贴", ""),
            new Mapping("房租收入", 1, "经营", "房租收入"),
            new Mapping("租金收入", 1, "经营", "房租收入"),
            new Mapping("租金", 1, "经营", "房租收入"),
            new Mapping("分红", 1, "投资", "理财收益"),
            new Mapping("货款", 1, "经营", "店铺营收"),
            new Mapping("收入", 1, "", ""),
            new Mapping("其他收入", 1, "", ""),
            new Mapping("其他", -1, "", ""),
            new Mapping("未分类", -1, "", "")
    ));

    private static final List<String> IGNORED_VALUES = Arrays.asList(
            "", "请选择", "选择", "修改", "更多", "无", "暂无", "未知", "未分类", "其他", "其它", "其他支出", "其他收入"
    );

    /** 从 OCR / 节点文本中提取平台给出的分类值；未找到返回空串。 */
    public static String extractDeclared(String rawText) {
        if (rawText == null || rawText.trim().isEmpty()) return "";
        String normalized = rawText.replace('\r', '\n').replace('：', ':').replace('\u00A0', ' ');
        String[] lines = normalized.split("\n");
        for (int i = 0; i < lines.length; i++) {
            String line = cleanupLine(lines[i]);
            if (line.isEmpty()) continue;
            for (String label : DECLARED_LABELS) {
                int labelAt = line.indexOf(label);
                if (labelAt < 0) continue;
                // 裸「分类」只有在行首时才算字段标签；四字以上字段名允许被 OCR 粘在噪声行后面。
                if (labelAt > 0 && label.length() < 4) continue;
                String rest = line.substring(labelAt + label.length());
                if (rest.isEmpty()) {
                    // 标签与值分属两行：取下一行第一个非空值，但不跨过其他标签/按钮行。
                    for (int j = i + 1; j < lines.length && j <= i + 2; j++) {
                        String next = cleanupLine(lines[j]);
                        if (next.isEmpty()) continue;
                        if (isFieldLabelLine(next) || next.length() > 24) break;
                        if (!isIgnoredValue(next)) return next;
                        break;
                    }
                    continue;
                }
                char first = rest.charAt(0);
                if (first != ':' && first != ' ' && first != '\t' && first != '　') {
                    // OCR 可能把标签和值黏在一起（如「账单分类投资理财」）。
                    String attached = cleanupValue(rest);
                    if (attached.length() >= 2 && attached.length() <= 24 && !isIgnoredValue(attached)) {
                        return attached;
                    }
                    continue;
                }
                String value = cleanupValue(rest);
                if (!value.isEmpty() && !isIgnoredValue(value)) return value;
            }
        }
        return "";
    }

    /** 结合平台分类字段与当前启用的分类树，返回可写入的分类；无命中返回 null。 */
    public static DefaultCategoryRules.Match match(String rawText, int type, Map<String, List<String>> tree) {
        String declared = extractDeclared(rawText);
        if (declared.isEmpty()) return null;
        return resolve(declared, type, tree);
    }

    /**
     * 平台显式分类只给出一级（如「餐饮美食」→ 餐饮/""）时，用文本/内置规则在同一一级下补全二级。
     * 跨一级时保持平台显式分类优先，避免粗粒度平台分类截断更具体的商户证据。
     */
    public static DefaultCategoryRules.Match refineWithText(String text, int type,
                                                            Map<String, List<String>> tree,
                                                            DefaultCategoryRules.Match explicit) {
        if (explicit == null || tree == null || text == null || text.trim().isEmpty()) return explicit;
        if (explicit.subCategory != null && !explicit.subCategory.isEmpty()) return explicit;
        DefaultCategoryRules.Match builtIn = DefaultCategoryRules.match(text, type, tree);
        if (builtIn != null && explicit.category.equals(builtIn.category)
                && builtIn.subCategory != null && !builtIn.subCategory.isEmpty()) {
            return new DefaultCategoryRules.Match(explicit.category, builtIn.subCategory,
                    builtIn.keyword, explicit.declared);
        }
        return explicit;
    }

    /** 把已提取的平台分类值解析为用户当前分类树中的分类。 */
    public static DefaultCategoryRules.Match resolve(String declared, int type, Map<String, List<String>> tree) {
        if (declared == null || tree == null || tree.isEmpty()) return null;
        String value = declared.trim().replace("：", "").replace(" ", "").replace("\u3000", "");
        if (isIgnoredValue(value)) return null;
        int normalizedType = type == 1 ? 1 : 0;

        // 1. 平台分类名映射（长关键词优先，避免「保险理赔」被「保险」截胡）。
        //    先做精确匹配：平台直接给出「通讯」「交通」「保险」这类短分类名时，
        //    不能被更长的「通讯缴费」「交通违章」「保险理赔」反向包含抢先命中。
        List<Mapping> ordered = new ArrayList<>(MAPPINGS);
        Collections.sort(ordered, (a, b) -> Integer.compare(b.keyword.length(), a.keyword.length()));
        for (Mapping m : ordered) {
            if (m.type != -1 && m.type != normalizedType) continue;
            if (!value.equals(m.keyword)) continue;
            if (m.category.isEmpty()) return null;
            return buildMatch(tree, m.category, m.subCategory, value, m.keyword);
        }
        for (Mapping m : ordered) {
            if (m.type != -1 && m.type != normalizedType) continue;
            if (!value.contains(m.keyword) && !(m.keyword.length() >= 2 && m.keyword.contains(value))) continue;
            if (m.category.isEmpty()) return null;
            return buildMatch(tree, m.category, m.subCategory, value, m.keyword);
        }

        // 2. 平台直接给出 Tally 分类名 / 二级分类名。
        List<String> parents = new ArrayList<>(tree.keySet());
        Collections.sort(parents, (a, b) -> Integer.compare(b.length(), a.length()));
        for (String parent : parents) {
            List<String> subs = tree.get(parent);
            if (subs != null) {
                for (String sub : subs) {
                    if (sub != null && sub.length() >= 2 && (value.contains(sub) || sub.contains(value))) {
                        return buildMatch(tree, parent, sub, value, sub);
                    }
                }
            }
        }
        for (String parent : parents) {
            if (parent != null && parent.length() >= 2 && (value.contains(parent) || parent.contains(value))) {
                return buildMatch(tree, parent, "", value, parent);
            }
        }
        return null;
    }

    private static DefaultCategoryRules.Match buildMatch(Map<String, List<String>> tree,
                                                         String category, String sub,
                                                         String declared, String keyword) {
        if (category == null || category.isEmpty() || !tree.containsKey(category)) return null;
        String safeSub = sub == null ? "" : sub;
        List<String> subs = tree.get(category);
        if (!safeSub.isEmpty() && (subs == null || !subs.contains(safeSub))) safeSub = "";
        return new DefaultCategoryRules.Match(category, safeSub, keyword, declared);
    }

    private static boolean isIgnoredValue(String value) {
        if (value == null) return true;
        String v = value.replace(" ", "").replace("\u3000", "").trim();
        return v.isEmpty() || IGNORED_VALUES.contains(v) || v.startsWith("请选择") || v.startsWith("选择");
    }

    private static boolean isFieldLabelLine(String line) {
        for (String label : DECLARED_LABELS) {
            if (line.startsWith(label)) return true;
        }
        for (String label : new String[]{"标签", "付款方式", "支付方式", "交易时间", "创建时间", "订单时间", "商品说明", "商品名称", "收款方", "金额", "实付", "订单金额", "优惠"}) {
            if (line.startsWith(label)) return true;
        }
        return false;
    }

    private static String cleanupLine(String raw) {
        if (raw == null) return "";
        String line = raw.trim().replaceFirst("^[·•\\-—>＞›»\\s]+", "").trim();
        if (line.length() > 1 && line.endsWith(":")) line = line.substring(0, line.length() - 1).trim();
        return line;
    }

    private static String cleanupValue(String raw) {
        if (raw == null) return "";
        String value = raw.trim();
        while (value.startsWith(":") || value.startsWith(" ") || value.startsWith("\t") || value.startsWith("　")) {
            value = value.substring(1).trim();
        }
        value = value.replaceFirst("[\\s>＞›»。．.;；,，]+$", "").trim();
        if (value.length() > 24) return "";
        return value;
    }
}
