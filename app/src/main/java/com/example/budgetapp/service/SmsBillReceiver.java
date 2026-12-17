package com.example.budgetapp.service;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Bundle;
import android.telephony.SmsMessage;
import android.util.Log;

import com.example.budgetapp.database.AppDatabase;
import com.example.budgetapp.database.Transaction;
import com.example.budgetapp.util.AutoTrackLogManager;
import com.example.budgetapp.util.autotrack.DecisionEngine;
import com.example.budgetapp.util.autotrack.ParsedBill;
import com.example.budgetapp.util.autotrack.SmsBillParser;

/**
 * 银行短信自动记账接收器。
 *
 * <p>规则依据：附件2 base2_report.md R9（SMS_RECEIVED 广播，本地按银行短信规则识别，
 * 符合才整理并通知）、R26（机型权限适配）。规则数据来自 {@code assets/sms_rules.json}
 * （921 条，877 解析 + 44 过滤）。</p>
 *
 * <p>处理链路与无障碍通道保持一致：解析 → 决策（分类/账户映射）→ 重复账单检查 → 落库。</p>
 *
 * <p>与既有功能的关系：本接收器为新增通道，默认关闭，
 * 需用户在设置中开启并授予 READ_SMS/RECEIVE_SMS 权限后才会生效；
 * 不改变现有无障碍自动记账的任何行为。</p>
 */
public class SmsBillReceiver extends BroadcastReceiver {

    private static final String TAG = "SmsBillReceiver";

    /** 重复账单判定用的持久化存储（进程可能被回收，不能只用静态字段）。 */
    private static final String PREF_DEDUP = "sms_bill_dedup_prefs";
    private static final String KEY_LAST_AMOUNT = "last_amount";
    private static final String KEY_LAST_TIME = "last_time";

    @Override
    public void onReceive(Context context, Intent intent) {
        if (context == null || intent == null) return;
        if (!SmsBillParser.isEnabled(context)) return;

        String action = intent.getAction();
        if (!"android.provider.Telephony.SMS_RECEIVED".equals(action)) return;

        String body = extractBody(intent);
        if (body == null || body.isEmpty()) return;

        // 过滤：命中用户配置关键字则不处理。出处：附件2 R9。
        if (SmsBillParser.isFiltered(context, body)) {
            log(context, "短信命中过滤关键字，已跳过");
            return;
        }

        // 银行短信判定：走真实规则引擎（921 条规则，877 解析 + 44 过滤）。
        // 规则出处：apk_analysis/work/base2_report.md 第三节（解密自 assets/s）。
        if (!SmsBillParser.isBankSms(context, body)) return;

        ParsedBill bill = SmsBillParser.parse(context, body);
        if (!bill.isValid()) {
            log(context, "短信解析失败，金额或方向未识别");
            return;
        }

        // 决策：分类映射（渠道默认 → AutoTag 规则 → 用户关键词 → 分类首项）、账户映射。
        // 与无障碍通道共用 DecisionEngine，避免两套逻辑漂移。
        long now = System.currentTimeMillis();
        DecisionEngine.Decision decision = DecisionEngine.decide(context, bill, now);

        // 重复账单检查：金额相同 + 时间相近（1 分钟内）。出处：附件2 B2-13。
        SharedPreferences prefs = context.getSharedPreferences(PREF_DEDUP, Context.MODE_PRIVATE);
        double lastAmount = Double.longBitsToDouble(prefs.getLong(KEY_LAST_AMOUNT,
                Double.doubleToLongBits(-1d)));
        long lastTime = prefs.getLong(KEY_LAST_TIME, 0L);
        if (DecisionEngine.isDuplicate(decision.amount, decision.time, lastAmount, lastTime)) {
            log(context, "短信重复账单已跳过：" + decision.amount);
            return;
        }

        final double amount = decision.amount;
        final int type = decision.type;
        final String category = decision.category;
        final String subCategory = decision.subCategory;
        final String merchant = decision.merchant;
        final String remark = decision.remark;
        final int assetId = decision.assetId;
        final long time = decision.time;

        // 落库：走与无障碍通道相同的写入路径（后台线程）
        AppDatabase.databaseWriteExecutor.execute(() -> {
            try {
                AppDatabase db = AppDatabase.getDatabase(context.getApplicationContext());
                Transaction t = new Transaction();
                t.date = time;
                t.type = type;
                t.category = category;
                t.subCategory = subCategory;
                t.amount = amount;
                t.note = merchant;
                t.remark = remark;
                t.assetId = assetId;
                t.currencySymbol = "¥";
                t.photoPath = null;
                t.targetObject = null;
                db.transactionDao().insert(t);

                // 记录本次账单用于下次重复判定
                prefs.edit()
                        .putLong(KEY_LAST_AMOUNT, Double.doubleToLongBits(amount))
                        .putLong(KEY_LAST_TIME, time)
                        .apply();

                log(context, "短信记账成功：" + amount + " 元 / " + typeLabel(type)
                        + " / " + category + " / " + merchant);
            } catch (Exception e) {
                Log.e(TAG, "SMS bill insert failed", e);
            }
        });
    }

    private static String typeLabel(int type) {
        switch (type) {
            case 1:
                return "收入";
            case 2:
                return "转账";
            default:
                return "支出";
        }
    }

    /** 从短信广播中拼接正文（支持多段长短信）。 */
    private String extractBody(Intent intent) {
        try {
            Bundle bundle = intent.getExtras();
            if (bundle == null) return null;
            Object[] pdus = (Object[]) bundle.get("pdus");
            if (pdus == null || pdus.length == 0) return null;

            StringBuilder sb = new StringBuilder();
            String format = bundle.getString("format");
            for (Object pdu : pdus) {
                SmsMessage msg = format != null
                        ? SmsMessage.createFromPdu((byte[]) pdu, format)
                        : SmsMessage.createFromPdu((byte[]) pdu);
                if (msg == null) continue;
                String body = msg.getMessageBody();
                if (body != null) sb.append(body);
            }
            return sb.toString();
        } catch (Exception e) {
            Log.e(TAG, "extract sms body failed", e);
            return null;
        }
    }

    private void log(Context ctx, String msg) {
        try {
            if (AutoTrackLogManager.isLogEnabled(ctx)) {
                AutoTrackLogManager.addLog("sms", msg);
            }
        } catch (Exception ignored) {
            // 日志失败不影响主流程
        }
    }
}
