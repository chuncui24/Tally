package com.example.budgetapp.widget;

import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.view.View;
import android.widget.RemoteViews;

import com.example.budgetapp.R;
import com.example.budgetapp.database.AppDatabase;
import com.example.budgetapp.database.EntryTemplate;
import com.example.budgetapp.miuix.MiuixEntryTemplateManagerActivity;
import com.example.budgetapp.miuix.MiuixTemplateRecordActivity;

import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * 只负责把最多 3 个常用模板带到桌面。点击后打开已预填的确认页，不在后台静默入账。
 */
public class EntryTemplateWidget extends AppWidgetProvider {
    public static final String ACTION_REFRESH = "com.example.budgetapp.action.REFRESH_ENTRY_TEMPLATE_WIDGET";

    @Override
    public void onUpdate(Context context, AppWidgetManager manager, int[] appWidgetIds) {
        final PendingResult pending = goAsync();
        final Context appContext = context.getApplicationContext();
        ExecutorService executor = Executors.newSingleThreadExecutor();
        executor.execute(() -> {
            try {
                List<EntryTemplate> templates =
                        AppDatabase.getDatabase(appContext).entryTemplateDao().getActiveTemplatesSync();
                for (int widgetId : appWidgetIds) {
                    render(appContext, manager, widgetId, templates);
                }
            } catch (Throwable ignored) {
                // 桌面组件失败不能影响记账主流程；下次更新会自愈。
            } finally {
                pending.finish();
                executor.shutdown();
            }
        });
    }

    @Override
    public void onReceive(Context context, Intent intent) {
        super.onReceive(context, intent);
        if (ACTION_REFRESH.equals(intent.getAction())) {
            refreshAllWidgets(context);
        }
    }

    private static void render(Context context, AppWidgetManager manager, int widgetId,
                               List<EntryTemplate> templates) {
        RemoteViews views = new RemoteViews(context.getPackageName(), R.layout.widget_entry_templates);
        int flags = PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE;
        int[] rowIds = {R.id.widget_template_row_1, R.id.widget_template_row_2, R.id.widget_template_row_3};

        for (int i = 0; i < rowIds.length; i++) {
            int rowId = rowIds[i];
            if (templates != null && i < templates.size()) {
                EntryTemplate t = templates.get(i);
                views.setViewVisibility(rowId, View.VISIBLE);
                views.setTextViewText(rowId, describe(t));
                Intent pick = new Intent(context, MiuixTemplateRecordActivity.class)
                        .putExtra("extra_template_id", t.id)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
                PendingIntent pi = PendingIntent.getActivity(context, widgetId * 10 + i, pick, flags);
                views.setOnClickPendingIntent(rowId, pi);
            } else if (i == 0) {
                views.setViewVisibility(rowId, View.VISIBLE);
                views.setTextViewText(rowId, "＋ 还没有模板 · 点此创建");
                views.setOnClickPendingIntent(rowId, managerIntent(context, widgetId, 9, flags));
            } else {
                views.setViewVisibility(rowId, View.GONE);
            }
        }
        views.setOnClickPendingIntent(R.id.widget_template_manage,
                managerIntent(context, widgetId, 9, flags));
        manager.updateAppWidget(widgetId, views);
    }

    private static PendingIntent managerIntent(Context context, int widgetId, int slot, int flags) {
        Intent manage = new Intent(context, MiuixEntryTemplateManagerActivity.class)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        return PendingIntent.getActivity(context, widgetId * 10 + slot, manage, flags);
    }

    private static String describe(EntryTemplate t) {
        String kind = t.type == 0 ? "支出" : "收入";
        String amount = t.amount > 0.0001
                ? String.format(Locale.CHINA, "%s%.2f", t.currencySymbol == null ? "¥" : t.currencySymbol, t.amount)
                : "每次输入";
        return t.name + "  ·  " + (t.category == null ? "" : t.category) + " · " + amount;
    }

    /** 模板保存、归档或使用后调用，通知所有已放置的组件刷新。 */
    public static void refreshAllWidgets(Context context) {
        try {
            Context app = context.getApplicationContext();
            AppWidgetManager manager = AppWidgetManager.getInstance(app);
            ComponentName name = new ComponentName(app, EntryTemplateWidget.class);
            int[] ids = manager.getAppWidgetIds(name);
            if (ids == null || ids.length == 0) return;
            Intent update = new Intent(AppWidgetManager.ACTION_APPWIDGET_UPDATE)
                    .setComponent(name)
                    .putExtra(AppWidgetManager.EXTRA_APPWIDGET_IDS, ids);
            app.sendBroadcast(update);
        } catch (Throwable ignored) {
        }
    }
}
