package com.example.budgetapp.assets;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;

import com.example.budgetapp.BackupManager;
import com.example.budgetapp.database.AppDatabase;
import com.example.budgetapp.database.AssetAccount;
import com.example.budgetapp.database.AssetSnapshot;
import com.example.budgetapp.database.AssetSnapshotDao;

import java.time.Instant;
import java.time.ZoneId;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;

/**
 * 记录资产账户的真实每日快照，不修改账户余额，不倒推历史，也不做币种折算。
 *
 * <p>快照按 accountId + snapshotDay 唯一。同一自然日重录时先让当日旧行失活，再逐账户
 * upsert，因此重复调用不会累积当日行；其它日期的行不会被触碰。</p>
 */
public final class AssetSnapshotManager {
    public static final String SOURCE_AUTO = "AUTO";
    public static final String SOURCE_MANUAL = "MANUAL";
    public static final String PREFS_NAME = "app_prefs";
    public static final String KEY_LAST_AUTO_CAPTURE_MS = "asset_snapshot_last_auto_capture_ms";
    public static final long AUTO_CAPTURE_INTERVAL_MS = 15L * 60L * 1000L;

    private static final String TAG = "AssetSnapshotManager";
    private static final String DEFAULT_CURRENCY_SYMBOL = "¥";

    /** 串行化“是否到期”的判定，避免同一页面 onResume 与 LaunchedEffect 并发重复触发。 */
    private static final AtomicBoolean AUTO_CAPTURE_IN_FLIGHT = new AtomicBoolean(false);

    private AssetSnapshotManager() {
    }

    /**
     * 异步记录当日快照；成功或失败的结果都会切回主线程回调。callback 可为 null。
     */
    public static void captureNow(Context context, String source, Consumer<Result> callback) {
        final String normalizedSource = normalizeSource(source);
        final long requestedAt = System.currentTimeMillis();
        if (context == null) {
            deliverOnMain(callback, Result.failure("", normalizedSource, requestedAt, 0, "Context is null"));
            return;
        }

        final Context appContext;
        try {
            Context candidate = context.getApplicationContext();
            appContext = candidate != null ? candidate : context;
        } catch (RuntimeException error) {
            Log.e(TAG, "Unable to resolve context for asset snapshot", error);
            deliverOnMain(callback, Result.failure("", normalizedSource, requestedAt, 0, messageOf(error)));
            return;
        }

        try {
            AppDatabase.databaseWriteExecutor.execute(() -> {
                Result result;
                try {
                    result = captureNowBlocking(appContext, normalizedSource);
                } catch (Exception error) {
                    Log.e(TAG, "Asset snapshot capture failed", error);
                    long failedAt = System.currentTimeMillis();
                    result = Result.failure(
                            snapshotDayFor(failedAt, ZoneId.systemDefault()),
                            normalizedSource,
                            failedAt,
                            0,
                            messageOf(error)
                    );
                }
                deliverOnMain(callback, result);
            });
        } catch (RuntimeException error) {
            Log.e(TAG, "Unable to schedule asset snapshot capture", error);
            deliverOnMain(callback, Result.failure("", normalizedSource, requestedAt, 0, messageOf(error)));
        }
    }

    /**
     * 异步自动采样：同一本地自然日约 15 分钟内不重复写库；跨过本地日期边界会立即补记。
     * 自动采样失败只写日志，绝不向调用方抛异常。
     */
    public static void captureIfDue(Context context) {
        if (context == null) return;

        boolean inFlightClaimed = false;
        try {
            Context candidate = context.getApplicationContext();
            final Context appContext = candidate != null ? candidate : context;
            final SharedPreferences prefs = appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
            final ZoneId zone = ZoneId.systemDefault();
            final long now = System.currentTimeMillis();
            final long last = prefs.getLong(KEY_LAST_AUTO_CAPTURE_MS, 0L);
            if (!isAutoCaptureDue(now, last, AUTO_CAPTURE_INTERVAL_MS, zone)) return;

            if (!AUTO_CAPTURE_IN_FLIGHT.compareAndSet(false, true)) return;
            inFlightClaimed = true;

            // 拿到 in-flight 标记后再读一次，防止另一条自动采样刚好完成并刷新了时间戳。
            final long checkNow = System.currentTimeMillis();
            final long latest = prefs.getLong(KEY_LAST_AUTO_CAPTURE_MS, 0L);
            if (!isAutoCaptureDue(checkNow, latest, AUTO_CAPTURE_INTERVAL_MS, zone)) {
                AUTO_CAPTURE_IN_FLIGHT.set(false);
                inFlightClaimed = false;
                return;
            }

            AppDatabase.databaseWriteExecutor.execute(() -> {
                try {
                    Result result = captureNowBlocking(appContext, SOURCE_AUTO);
                    if (result.success) {
                        prefs.edit()
                                .putLong(KEY_LAST_AUTO_CAPTURE_MS, result.capturedAt)
                                .apply();
                        // 每日首次真实快照进入云备份；同日节流刷新不重复触发上传。
                        boolean firstOfLocalDay = last <= 0L
                                || !isSameLocalDay(last, result.capturedAt, zone);
                        if (firstOfLocalDay) {
                            try {
                                BackupManager.triggerAutoUploadIfEnabled(appContext);
                            } catch (Throwable ignored) {
                            }
                        }
                    } else {
                        Log.w(TAG, "Automatic asset snapshot was not captured: " + result.errorMessage);
                    }
                } catch (Exception error) {
                    Log.w(TAG, "Automatic asset snapshot failed", error);
                } finally {
                    AUTO_CAPTURE_IN_FLIGHT.set(false);
                }
            });
            // 后台任务已接管 in-flight 标记，由它的 finally 释放。
            inFlightClaimed = false;
        } catch (RuntimeException error) {
            if (inFlightClaimed) AUTO_CAPTURE_IN_FLIGHT.set(false);
            try {
                Log.w(TAG, "Unable to check or schedule automatic asset snapshot", error);
            } catch (RuntimeException ignored) {
                // 自动采样路径以不打扰页面为最高优先级。
            }
        }
    }

    /**
     * 返回账户计入净资产的带符号贡献：仅计入项参与；资产/借出/理财为正，其它（负债/分期）为负。
     */
    public static double netContributionFor(AssetAccount account) {
        if (account == null) return 0.0;
        return netContributionFor(account.type, balanceForSnapshot(account), account.isIncludedInTotal);
    }

    /**
     * 纯计算重载：balance 已按账户类型解析（分期应传入剩余待还）。便于不依赖 Android 的单元测试。
     */
    public static double netContributionFor(int type, double balance, boolean included) {
        if (!included) return 0.0;
        boolean isPositiveAsset = type == 0 || type == 2 || type == 3;
        return isPositiveAsset ? balance : -balance;
    }

    /**
     * 解析快照余额：分期使用 AssetAccount.getRemainingAmount()（剩余期数 × 每期金额），其余用 amount。
     */
    public static double balanceForSnapshot(AssetAccount account) {
        if (account == null) return 0.0;
        if (account.type == 4) {
            return balanceForSnapshot(account.type, account.amount, account.getRemainingAmount());
        }
        return balanceForSnapshot(account.type, account.amount, 0.0);
    }

    /** 纯计算重载：type 为 4 时只采用 remainingAmount，不采用账户表面的 amount。 */
    public static double balanceForSnapshot(int type, double amount, double remainingAmount) {
        return type == 4 ? remainingAmount : amount;
    }

    /** ISO 本地自然日 yyyy-MM-dd；zone 为 null 时采用设备当前时区。 */
    public static String snapshotDayFor(long timestampMs, ZoneId zone) {
        ZoneId effectiveZone = zone != null ? zone : ZoneId.systemDefault();
        return Instant.ofEpochMilli(timestampMs).atZone(effectiveZone).toLocalDate().toString();
    }

    /**
     * 自动采样是否到期：从未采样、跨本地自然日、到达间隔或时钟回拨时到期。
     */
    public static boolean isAutoCaptureDue(long nowMs, long lastAutoCaptureMs, long intervalMs, ZoneId zone) {
        if (lastAutoCaptureMs <= 0L) return true;
        if (lastAutoCaptureMs > nowMs) return true;
        if (nowMs - lastAutoCaptureMs >= intervalMs) return true;
        return !snapshotDayFor(nowMs, zone).equals(snapshotDayFor(lastAutoCaptureMs, zone));
    }

    /** 来源只落库 AUTO / MANUAL；大小写与空白会被归一，未知值按 AUTO 处理。 */
    public static String normalizeSource(String source) {
        if (source == null) return SOURCE_AUTO;
        String normalized = source.trim();
        return SOURCE_MANUAL.equalsIgnoreCase(normalized) ? SOURCE_MANUAL : SOURCE_AUTO;
    }

    /**
     * 纯映射，供管理器与 JUnit 复用。id 保持 0，由 Room 的 REPLACE 依据 (accountId, snapshotDay)
     * 唯一索引覆盖当日旧行，避免误覆盖其它日期。
     */
    static AssetSnapshot buildSnapshot(AssetAccount account, String snapshotDay, long capturedAt, String source) {
        AssetSnapshot snapshot = new AssetSnapshot();
        snapshot.id = 0L;
        snapshot.accountId = account.id;
        snapshot.accountName = account.name != null ? account.name : "";
        snapshot.accountType = account.type;
        snapshot.snapshotDay = snapshotDay;
        snapshot.currencySymbol = normalizeCurrencySymbol(account.currencySymbol);
        snapshot.balance = balanceForSnapshot(account);
        snapshot.netContribution = netContributionFor(account.type, snapshot.balance, account.isIncludedInTotal);
        snapshot.included = account.isIncludedInTotal;
        snapshot.active = true;
        snapshot.capturedAt = capturedAt;
        snapshot.source = normalizeSource(source);
        return snapshot;
    }

    /** 原币种符号只做空白归一与缺失兜底，不换算、不替换成默认币种。 */
    static String normalizeCurrencySymbol(String currencySymbol) {
        if (currencySymbol == null) return DEFAULT_CURRENCY_SYMBOL;
        String trimmed = currencySymbol.trim();
        return trimmed.isEmpty() ? DEFAULT_CURRENCY_SYMBOL : trimmed;
    }

    /**
     * 唯一写库入口：在同一事务里先 deactivateDay(today)，再读取账户并逐账户 upsert。
     * 读取放在 deactivate 之后，确保空账户列表也会提交“当日失活”，而历史日期保持原样。
     */
    private static Result captureNowBlocking(Context appContext, String source) {
        final long capturedAt = System.currentTimeMillis();
        final String snapshotDay = snapshotDayFor(capturedAt, ZoneId.systemDefault());
        final String normalizedSource = normalizeSource(source);
        final AppDatabase database = AppDatabase.getDatabase(appContext);
        final AssetSnapshotDao snapshotDao = database.assetSnapshotDao();
        final int[] accountCount = new int[1];

        database.runInTransaction(() -> {
            snapshotDao.deactivateDay(snapshotDay);
            List<AssetAccount> accounts = database.assetAccountDao().getAllAssetsSync();
            if (accounts == null || accounts.isEmpty()) return;
            for (AssetAccount account : accounts) {
                if (account == null) continue;
                AssetSnapshot snapshot = buildSnapshot(account, snapshotDay, capturedAt, normalizedSource);
                snapshotDao.upsert(snapshot);
                accountCount[0]++;
            }
        });

        if (SOURCE_MANUAL.equals(normalizedSource)) {
            try {
                BackupManager.triggerAutoUploadIfEnabled(appContext);
            } catch (Throwable ignored) {
            }
        }

        return Result.success(snapshotDay, normalizedSource, capturedAt, accountCount[0]);
    }

    private static boolean isSameLocalDay(long firstMs, long secondMs, ZoneId zone) {
        return snapshotDayFor(firstMs, zone).equals(snapshotDayFor(secondMs, zone));
    }

    private static void deliverOnMain(Consumer<Result> callback, Result result) {
        if (callback == null) return;
        new Handler(Looper.getMainLooper()).post(() -> {
            try {
                callback.accept(result);
            } catch (RuntimeException error) {
                Log.e(TAG, "Asset snapshot callback failed", error);
            }
        });
    }

    private static String messageOf(Throwable error) {
        if (error == null) return "";
        String message = error.getMessage();
        return message == null || message.trim().isEmpty()
                ? error.getClass().getSimpleName()
                : message;
    }

    /** 捕获结果；success 为 true 时 accountCount 是本次写入的账户快照数（可为 0）。 */
    public static final class Result {
        public final boolean success;
        public final String snapshotDay;
        public final String source;
        public final long capturedAt;
        public final int accountCount;
        public final String errorMessage;

        private Result(
                boolean success,
                String snapshotDay,
                String source,
                long capturedAt,
                int accountCount,
                String errorMessage
        ) {
            this.success = success;
            this.snapshotDay = snapshotDay;
            this.source = source;
            this.capturedAt = capturedAt;
            this.accountCount = accountCount;
            this.errorMessage = errorMessage;
        }

        private static Result success(String snapshotDay, String source, long capturedAt, int accountCount) {
            return new Result(true, snapshotDay, source, capturedAt, accountCount, "");
        }

        private static Result failure(
                String snapshotDay,
                String source,
                long capturedAt,
                int accountCount,
                String errorMessage
        ) {
            return new Result(false, snapshotDay, source, capturedAt, accountCount, errorMessage != null ? errorMessage : "");
        }
    }
}
