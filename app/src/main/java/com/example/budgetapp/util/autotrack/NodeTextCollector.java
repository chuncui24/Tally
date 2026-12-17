package com.example.budgetapp.util.autotrack;

import android.content.Context;
import android.view.accessibility.AccessibilityNodeInfo;

import java.util.ArrayList;
import java.util.List;

/**
 * 无障碍节点树文本采集。
 *
 * <p>把 {@link AccessibilityNodeInfo} 树展开为按阅读顺序排列的文本行列表，
 * 供解析层使用。采集时同时保留 contentDescription，因为大量支付页面的
 * 关键信息只出现在 desc 中（出处：附件4 各 action 解析器均读取节点文本与描述）。</p>
 */
public final class NodeTextCollector {

    /** 单次采集的最大节点数，防止超大页面拖慢主线程。 */
    private static final int MAX_NODES = 400;
    /** 单行最大长度，过滤广告类超长文本。 */
    private static final int MAX_LINE_LEN = 200;

    private NodeTextCollector() {
    }

    /**
     * 采集整棵树的文本行。
     */
    public static List<String> collect(AccessibilityNodeInfo root) {
        List<String> lines = new ArrayList<>();
        if (root == null) return lines;
        collectInto(root, lines, 0);
        return lines;
    }

    private static void collectInto(AccessibilityNodeInfo node, List<String> out, int depth) {
        if (node == null || out.size() >= MAX_NODES || depth > 40) return;

        CharSequence text = node.getText();
        if (text != null) {
            addLine(out, text.toString());
        }
        CharSequence desc = node.getContentDescription();
        if (desc != null) {
            addLine(out, desc.toString());
        }

        int count = node.getChildCount();
        for (int i = 0; i < count; i++) {
            AccessibilityNodeInfo child = node.getChild(i);
            if (child == null) continue;
            try {
                collectInto(child, out, depth + 1);
            } finally {
                // 回收子节点，避免泄漏（API 33 起 recycle 已废弃，这里做兼容处理）
                if (android.os.Build.VERSION.SDK_INT < 33) {
                    try {
                        child.recycle();
                    } catch (Exception ignored) {
                        // 忽略
                    }
                }
            }
            if (out.size() >= MAX_NODES) return;
        }
    }

    private static void addLine(List<String> out, String raw) {
        if (raw == null) return;
        String s = raw.trim();
        if (s.isEmpty() || s.length() > MAX_LINE_LEN) return;
        if (out.contains(s)) return;
        out.add(s);
    }

    /**
     * 采集并拼接为单段文本（行间用 \n 分隔）。
     */
    public static String collectAsText(AccessibilityNodeInfo root) {
        List<String> lines = collect(root);
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < lines.size(); i++) {
            if (i > 0) sb.append('\n');
            sb.append(lines.get(i));
        }
        return sb.toString();
    }

    /**
     * 采集结果按行清洗（OCR 文本与节点文本共用同一套清洗规则）。
     * 出处：附件4 R3.1，节点文本同样存在噪声符号。
     */
    public static String collectCleaned(Context ctx, AccessibilityNodeInfo root) {
        List<String> lines = collect(root);
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < lines.size(); i++) {
            String cleaned = OcrLineCleaner.cleanLine(lines.get(i));
            if (cleaned.isEmpty()) continue;
            if (sb.length() > 0) sb.append('\n');
            sb.append(cleaned);
        }
        return sb.toString();
    }
}
