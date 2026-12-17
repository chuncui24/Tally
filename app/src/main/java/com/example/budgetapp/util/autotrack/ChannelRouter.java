package com.example.budgetapp.util.autotrack;

import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;

import java.util.ArrayList;
import java.util.List;

/**
 * 渠道路由：根据无障碍事件或节点树的包名 / Activity 类名，选出候选渠道规则。
 *
 * <p>路由优先级（依据汇总报告第二节各渠道「包名/Activity 门控」与附件4 action/c 的匹配语义）：</p>
 * <ol>
 *   <li>Activity 精确命中该渠道门控列表 → 该渠道优先</li>
 *   <li>仅包名命中 → 使用该包名注册的第一个渠道</li>
 *   <li>均未命中 → 返回 null，交由调用方走通用解析</li>
 * </ol>
 */
public final class ChannelRouter {

    private ChannelRouter() {
    }

    /**
     * 解析事件所属渠道。
     *
     * @param packageName 前台包名
     * @param className   前台窗口类名，可为 null
     * @return 命中的渠道规则，未命中返回 null
     */
    public static ChannelRule route(String packageName, String className) {
        List<ChannelRule> candidates = ChannelRegistry.forPackage(packageName);
        if (candidates.isEmpty()) return null;
        if (candidates.size() == 1) return candidates.get(0);

        // 多候选（同一包名注册了多个渠道，如京东商城/京东金融同属 jd 前缀）时按 Activity 门控择一
        if (className != null && !className.isEmpty()) {
            for (ChannelRule rule : candidates) {
                if (rule.matchesActivity(className)) return rule;
            }
        }
        return candidates.get(0);
    }

    /** 从无障碍事件取包名与类名后路由。 */
    public static ChannelRule route(AccessibilityEvent event) {
        if (event == null) return null;
        String pkg = event.getPackageName() != null ? event.getPackageName().toString() : null;
        String cls = event.getClassName() != null ? event.getClassName().toString() : null;
        return route(pkg, cls);
    }

    /**
     * 从根节点反查前台 Activity 类名并路由。
     *
     * <p>AccessibilityNodeInfo 本身不直接暴露 Activity 名，这里用根节点的
     * windowId 无法取得类名，因此退化为「包名 + 已知门控列表」的宽松匹配：
     * 只要包名命中且渠道只有一个候选即返回；多候选时返回第一个，
     * 由解析层通过页面文本进一步区分。</p>
     */
    public static ChannelRule routeFromRoot(AccessibilityNodeInfo root) {
        if (root == null) return null;
        String pkg = root.getPackageName() != null ? root.getPackageName().toString() : null;
        return route(pkg, null);
    }

    /** 判断包名是否属于已注册渠道。 */
    public static boolean isSupported(String packageName) {
        return ChannelRegistry.isRegisteredPackage(packageName);
    }

    /** 已注册渠道的展示名列表，供设置页与日志使用。 */
    public static List<String> supportedDisplayNames() {
        List<String> names = new ArrayList<>();
        for (String pkg : ChannelRegistry.allPackages()) {
            for (ChannelRule r : ChannelRegistry.forPackage(pkg)) {
                if (!names.contains(r.displayName)) names.add(r.displayName);
            }
        }
        return names;
    }
}
