package com.example.budgetapp.util;

import android.content.Context;
import android.content.SharedPreferences;
import com.example.budgetapp.recognition.RecognitionRulePack;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

public class KeywordManager {

    private static final String PREF_NAME = "app_specific_keywords_prefs";

    // 定义支持的包名常量
    public static final String PKG_WECHAT = "com.tencent.mm";
    public static final String PKG_ALIPAY = "com.eg.android.AlipayGphone";
    public static final String PKG_JINGDONG = "com.jingdong.app.mall";
    public static final String PKG_PINDUODUO = "com.xunmeng.pinduoduo";
    public static final String PKG_DOUYIN = "com.ss.android.ugc.aweme";
    public static final String PKG_TAOBAO = "com.taobao.taobao";
    public static final String PKG_MEITUAN = "com.sankuai.meituan";

    public static final String PKG_UNIONPAY = "com.unionpay"; // 【新增】云闪付包名
    public static final String PKG_MEITUAN_WAIMAI = "com.sankuai.meituan.takeoutnew";
    public static final String PKG_ELEME = "me.ele";
    public static final String PKG_DIGITAL_RMB = "cn.gov.pbc.dcep";

    private static final String KEY_BUILTIN_SEED_VERSION = "builtin_keyword_seed_version";

    // 类型常量
    public static final int TYPE_EXPENSE = 0;
    public static final int TYPE_INCOME = 1;

    /**
     * 获取支持的应用列表
     */
    public static Map<String, String> getSupportedApps() {
        Map<String, String> apps = new HashMap<>();
        apps.put(PKG_WECHAT, "微信");
        apps.put(PKG_ALIPAY, "支付宝");
        apps.put(PKG_TAOBAO, "淘宝");
        apps.put(PKG_JINGDONG, "京东");
        apps.put(PKG_PINDUODUO, "拼多多");
        apps.put(PKG_DOUYIN, "抖音");
        apps.put(PKG_MEITUAN, "美团");
        apps.put(PKG_UNIONPAY, "云闪付");
        apps.put("com.ss.android.ugc.lifeservices", "抖省省");
        apps.put(PKG_MEITUAN_WAIMAI, "美团外卖");
        apps.put(PKG_ELEME, "饿了么");
        apps.put(PKG_DIGITAL_RMB, "数字人民币");
        return apps;
    }

    /**
     * 获取指定应用、指定类型的关键字列表
     */
    public static Set<String> getKeywords(Context context, String packageName, int type) {
        SharedPreferences prefs = context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE);
        String key = "keywords_" + packageName + "_" + type;
        return prefs.getStringSet(key, new HashSet<>());
    }

    /**
     * 添加关键字
     */
    public static void addKeyword(Context context, String packageName, int type, String keyword) {
        Set<String> current = new HashSet<>(getKeywords(context, packageName, type));
        current.add(keyword);
        saveKeywords(context, packageName, type, current);
    }

    /**
     * 删除关键字
     */
    public static void removeKeyword(Context context, String packageName, int type, String keyword) {
        Set<String> current = new HashSet<>(getKeywords(context, packageName, type));
        current.remove(keyword);
        saveKeywords(context, packageName, type, current);
    }

    private static void saveKeywords(Context context, String packageName, int type, Set<String> newKeywords) {
        SharedPreferences prefs = context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE);
        String key = "keywords_" + packageName + "_" + type;
        prefs.edit().putStringSet(key, newKeywords).apply();
    }

    // ================== 新增的方法 (解决编译错误) ==================

    /**
     * 获取所有应用的收入关键字
     * 返回 Map<PackageName, Set<Keywords>>
     */
    public static Map<String, Set<String>> getIncomeKeywords(Context context) {
        Map<String, Set<String>> result = new HashMap<>();
        for (String pkg : getSupportedApps().keySet()) {
            Set<String> keywords = getKeywords(context, pkg, TYPE_INCOME);
            if (!keywords.isEmpty()) {
                result.put(pkg, keywords);
            }
        }
        return result;
    }

    /**
     * 获取所有应用的支出关键字
     * 返回 Map<PackageName, Set<Keywords>>
     */
    public static Map<String, Set<String>> getExpenseKeywords(Context context) {
        Map<String, Set<String>> result = new HashMap<>();
        for (String pkg : getSupportedApps().keySet()) {
            Set<String> keywords = getKeywords(context, pkg, TYPE_EXPENSE);
            if (!keywords.isEmpty()) {
                result.put(pkg, keywords);
            }
        }
        return result;
    }

    /**
     * 删除收入关键字的快捷方法
     */
    public static void removeIncomeKeyword(Context context, String packageName, String keyword) {
        removeKeyword(context, packageName, TYPE_INCOME, keyword);
    }

    /**
     * 删除支出关键字的快捷方法
     */
    public static void removeExpenseKeyword(Context context, String packageName, String keyword) {
        removeKeyword(context, packageName, TYPE_EXPENSE, keyword);
    }

    // ==============================================================

    /**
     * 初始化默认数据
     */
    public static void initDefaults(Context context) {
        SharedPreferences prefs = context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE);
        int installedVersion = prefs.getInt(KEY_BUILTIN_SEED_VERSION, 0);
        if (installedVersion >= RecognitionRulePack.DEFAULT_TRIGGER_SEED_VERSION) return;

        SharedPreferences.Editor editor = prefs.edit();
        for (String pkg : getSupportedApps().keySet()) {
            for (int type : new int[]{TYPE_EXPENSE, TYPE_INCOME}) {
                String key = "keywords_" + pkg + "_" + type;
                // 已经存在的键代表用户使用过/主动清空过，绝不把删除过的默认词重新塞回去。
                if (prefs.contains(key)) continue;
                Set<String> defaults = RecognitionRulePack.getDefaultTriggers(pkg, type);
                if (!defaults.isEmpty()) editor.putStringSet(key, defaults);
            }
        }
        editor.putInt(KEY_BUILTIN_SEED_VERSION, RecognitionRulePack.DEFAULT_TRIGGER_SEED_VERSION);
        editor.apply();
    }
}
