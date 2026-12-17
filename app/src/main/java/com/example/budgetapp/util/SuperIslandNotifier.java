package com.example.budgetapp.util;

import android.Manifest;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.ContentResolver;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.drawable.Icon;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;

import androidx.core.content.ContextCompat;

import com.example.budgetapp.MainActivity;
import com.example.budgetapp.R;
import com.example.budgetapp.database.Transaction;

import org.json.JSONObject;

import java.lang.reflect.Method;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * 记账成功后的提醒通知。
 * 在 HyperOS 3+ 且本应用已获得焦点通知权限时，以「小米超级岛」形式展示；
 * 其余情况降级为普通通知。
 */
public final class SuperIslandNotifier {

    private static final String PREFS_NAME = "app_prefs";
    private static final String KEY_ENABLED = "super_island_reminder_enabled";
    private static final String CHANNEL_ID = "record_reminder";
    private static final int NOTIFICATION_ID = 0x7A11;
    private static final String PIC_KEY = "miui.focus.pic_logo";
    private static final String ACTION_KEY = "miui.focus.action_open";
    private static final String ISLAND_URI = "content://miui.statusbar.notification.public";

    private static final ExecutorService EXECUTOR = Executors.newSingleThreadExecutor();

    private SuperIslandNotifier() {
    }

    public static boolean isEnabled(Context context) {
        if (context == null) return false;
        return context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .getBoolean(KEY_ENABLED, true);
    }

    public static void setEnabled(Context context, boolean enabled) {
        if (context == null) return;
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit().putBoolean(KEY_ENABLED, enabled).apply();
    }

    /** 记账成功后调用；内部切到后台线程做能力探测与发送。 */
    public static void notifyRecordSaved(Context context, Transaction transaction) {
        if (context == null || transaction == null) return;
        final Context app = context.getApplicationContext();
        if (!isEnabled(app)) return;
        EXECUTOR.execute(() -> post(app, transaction));
    }

    private static void post(Context context, Transaction transaction) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
                && ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED) {
            return;
        }
        NotificationManager manager = (NotificationManager) context.getSystemService(Context.NOTIFICATION_SERVICE);
        if (manager == null) return;

        NotificationChannel channel = new NotificationChannel(
                CHANNEL_ID, "记账提醒", NotificationManager.IMPORTANCE_DEFAULT);
        channel.setDescription("记账成功后的提醒通知");
        manager.createNotificationChannel(channel);

        String typeLabel = typeLabel(transaction.type);
        String amountText = amountText(transaction);
        String categoryText = categoryText(transaction);
        String title = "已记账 · " + typeLabel;
        String content = categoryText.isEmpty() ? amountText : amountText + " · " + categoryText;

        Intent openIntent = new Intent(context, MainActivity.class)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        PendingIntent contentIntent = PendingIntent.getActivity(
                context, 0, openIntent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);

        Notification.Builder builder = new Notification.Builder(context, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_app_logo)
                .setContentTitle(title)
                .setContentText(content)
                .setAutoCancel(true)
                .setContentIntent(contentIntent)
                .setTimeoutAfter(60_000L);

        if (canShowIsland(context)) {
            attachIslandParams(context, builder, contentIntent, typeLabel, amountText, categoryText, title, content);
        }

        manager.notify(NOTIFICATION_ID, builder.build());
    }

    private static void attachIslandParams(Context context,
                                           Notification.Builder builder,
                                           PendingIntent contentIntent,
                                           String typeLabel,
                                           String amountText,
                                           String categoryText,
                                           String title,
                                           String content) {
        try {
            JSONObject textInfo = new JSONObject()
                    .put("frontTitle", typeLabel)
                    .put("title", amountText)
                    .put("content", categoryText)
                    .put("useHighLight", false);

            JSONObject logoPic = new JSONObject()
                    .put("type", 1)
                    .put("pic", PIC_KEY);

            JSONObject bigIslandArea = new JSONObject()
                    .put("imageTextInfoLeft", new JSONObject()
                            .put("type", 1)
                            .put("picInfo", logoPic)
                            .put("textInfo", textInfo))
                    .put("picInfo", logoPic);

            JSONObject paramIsland = new JSONObject()
                    .put("islandProperty", 1)
                    .put("bigIslandArea", bigIslandArea)
                    .put("smallIslandArea", new JSONObject().put("picInfo", logoPic));

            JSONObject paramV2 = new JSONObject()
                    .put("protocol", 1)
                    .put("business", "ledger")
                    .put("enableFloat", true)
                    .put("updatable", false)
                    .put("timeout", 1)
                    .put("ticker", title)
                    .put("aodTitle", title)
                    .put("param_island", paramIsland)
                    .put("baseInfo", new JSONObject()
                            .put("title", title)
                            .put("content", content)
                            .put("colorTitle", "#006EFF")
                            .put("type", 2))
                    .put("hintInfo", new JSONObject()
                            .put("type", 1)
                            .put("title", content)
                            .put("actionInfo", new JSONObject().put("action", ACTION_KEY)));

            Bundle pics = new Bundle();
            pics.putParcelable(PIC_KEY, Icon.createWithResource(context, R.mipmap.ic_launcher));

            Bundle actions = new Bundle();
            actions.putParcelable(ACTION_KEY, new Notification.Action
                    .Builder(Icon.createWithResource(context, R.drawable.ic_app_logo), "查看", contentIntent)
                    .build());

            Bundle extras = new Bundle();
            extras.putString("miui.focus.param",
                    new JSONObject().put("param_v2", paramV2).toString());
            extras.putBundle("miui.focus.pics", pics);
            extras.putBundle("miui.focus.actions", actions);
            builder.addExtras(extras);
        } catch (Exception ignored) {
            // 岛参数构建失败时退回普通通知
        }
    }

    // =========================================================================
    // 能力探测
    // =========================================================================

    private static boolean canShowIsland(Context context) {
        return isIslandSupported() && focusProtocolVersion(context) >= 3 && hasFocusPermission(context);
    }

    private static boolean isIslandSupported() {
        try {
            Class<?> clazz = Class.forName("android.os.SystemProperties");
            Method method = clazz.getDeclaredMethod("getBoolean", String.class, boolean.class);
            Object value = method.invoke(null, "persist.sys.feature.island", false);
            return value instanceof Boolean && (Boolean) value;
        } catch (Exception e) {
            return false;
        }
    }

    private static int focusProtocolVersion(Context context) {
        try {
            return Settings.System.getInt(context.getContentResolver(), "notification_focus_protocol", 0);
        } catch (Exception e) {
            return 0;
        }
    }

    private static boolean hasFocusPermission(Context context) {
        try {
            ContentResolver resolver = context.getContentResolver();
            Bundle extras = new Bundle();
            extras.putString("package", context.getPackageName());
            Bundle result = resolver.call(Uri.parse(ISLAND_URI), "canShowFocus", null, extras);
            return result != null && result.getBoolean("canShowFocus", false);
        } catch (Exception e) {
            return false;
        }
    }

    // =========================================================================
    // 文案
    // =========================================================================

    private static String typeLabel(int type) {
        switch (type) {
            case 1:
                return "收入";
            case 2:
                return "转账";
            case 3:
                return "负债";
            case 4:
                return "借出";
            default:
                return "支出";
        }
    }

    private static String amountText(Transaction transaction) {
        String symbol = transaction.currencySymbol;
        if (symbol == null || symbol.isEmpty()) symbol = "¥";
        return symbol + String.format(Locale.getDefault(), "%.2f", transaction.amount);
    }

    private static String categoryText(Transaction transaction) {
        String category = transaction.category == null ? "" : transaction.category;
        String sub = transaction.subCategory == null ? "" : transaction.subCategory;
        if (category.isEmpty()) return sub;
        if (sub.isEmpty()) return category;
        return category + " · " + sub;
    }
}
