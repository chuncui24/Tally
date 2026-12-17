package com.example.budgetapp.savingplan;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.example.budgetapp.BackupManager;
import com.example.budgetapp.database.AppDatabase;
import com.example.budgetapp.database.AssetAccount;
import com.example.budgetapp.database.AssetAccountDao;
import com.example.budgetapp.database.LedgerEntity;
import com.example.budgetapp.database.SavingPlan;
import com.example.budgetapp.database.SavingPlanDao;
import com.example.budgetapp.database.SavingPlanEntry;
import com.example.budgetapp.database.Transaction;
import com.example.budgetapp.database.TransactionDao;

import java.math.BigDecimal;
import java.util.ArrayDeque;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.Callable;

/**
 * Transactional coordinator for structured saving plans.
 *
 * <p>All callbacks are delivered with a {@link Handler} on the main looper. Database work is
 * serialized across the process through a FIFO drained on {@link AppDatabase#databaseWriteExecutor},
 * so repeated taps cannot race each other. Each mutation opens one Room transaction, re-reads the
 * plan and (for real transfers) both asset accounts, and either commits every change or rolls all of
 * them back. This manager never moves money by itself: only a confirmed entry with
 * {@code useTransfer=true} updates balances.</p>
 *
 * <p>No new tables / DAO methods are required; reads use {@link AppDatabase#savingPlanDao()} and
 * balances use the existing asset DAO inside the transaction.</p>
 */
public final class SavingPlanManager {

    private static final String TAG = "SavingPlanManager";

    private static final int ACTION_PAUSE = 1;
    private static final int ACTION_RESUME = 2;
    private static final int ACTION_ARCHIVE = 3;
    private static final int ACTION_DELETE = 4;

    private static final long DEFAULT_LEDGER_ID = 1L;
    private static final BigDecimal BALANCE_TOLERANCE = new BigDecimal("0.000000001");

    // Process-wide FIFO. A single drain loop is submitted to databaseWriteExecutor at a time, so
    // plan mutations never execute concurrently while still honoring the app's write executor.
    private static final Object QUEUE_LOCK = new Object();
    private static final ArrayDeque<Runnable> PENDING_TASKS = new ArrayDeque<>();
    private static boolean DRAINING = false;

    private static SavingPlanManager sInstance;

    private final Context appContext;
    private final Handler mainHandler;

    public interface Callback {
        void onResult(@NonNull Result result);
    }

    /**
     * Callback payload. {@link #id} is always the affected plan id (the newly inserted id for
     * createPlan). {@link #entryId} and {@link #transactionId} are populated by confirmEntry;
     * {@link #planStatus} is the plan's status after the operation (or ACTIVE after creation).
     */
    public static final class Result {
        public final boolean ok;
        public final String message;
        public final int id;
        public final long entryId;
        public final int transactionId;
        public final int planStatus;

        private Result(boolean ok, String message, int id, long entryId, int transactionId, int planStatus) {
            this.ok = ok;
            this.message = message;
            this.id = id;
            this.entryId = entryId;
            this.transactionId = transactionId;
            this.planStatus = planStatus;
        }

        public static Result failure(String message, int planId) {
            return new Result(false, message, planId, 0L, 0, -1);
        }

        private static Result success(String message, int planId, long entryId, int transactionId, int planStatus) {
            return new Result(true, message, planId, entryId, transactionId, planStatus);
        }

        @NonNull
        @Override
        public String toString() {
            return "Result{ok=" + ok + ", id=" + id + ", entryId=" + entryId
                    + ", transactionId=" + transactionId + ", planStatus=" + planStatus
                    + ", message='" + message + "'}";
        }
    }

    private SavingPlanManager(@NonNull Context context) {
        this.appContext = context.getApplicationContext();
        this.mainHandler = new Handler(Looper.getMainLooper());
    }

    /** Returns a process-wide manager bound to the application context. */
    @NonNull
    public static SavingPlanManager getInstance(@NonNull Context context) {
        synchronized (SavingPlanManager.class) {
            if (sInstance == null) {
                sInstance = new SavingPlanManager(context);
            }
            return sInstance;
        }
    }

    // ---------------------------------------------------------------------------------------------
    // Public operations
    // ---------------------------------------------------------------------------------------------

    /**
     * Validates and inserts a plan. Fixed schedules derive targetCents from their installments
     * (any supplied target is ignored); flexible plans keep the supplied positive target. The plan
     * starts ACTIVE and never triggers an automatic transfer.
     */
    public void createPlan(@Nullable final SavingPlan input, @Nullable final Callback callback) {
        if (input == null) {
            postResult(callback, Result.failure("计划信息不能为空", 0));
            return;
        }
        final SavingPlan snapshot = copyDraft(input);
        enqueue(() -> {
            Result result;
            try {
                final AppDatabase db = AppDatabase.getDatabase(appContext);
                result = db.runInTransaction((Callable<Result>) () -> {
                    long newId = createPlanInTransaction(db, snapshot);
                    return Result.success("存钱计划已创建", (int) newId, 0L, 0, SavingPlan.STATUS_ACTIVE);
                });
            } catch (Throwable t) {
                Log.e(TAG, "createPlan failed", t);
                result = Result.failure(friendlyMessage(t, "创建存钱计划失败，请稍后重试"), 0);
            }
            if (result.ok) triggerAutoUploadQuietly();
            postResult(callback, result);
        });
    }

    /**
     * Confirms one deposit (+1) or withdrawal (-1).
     *
     * <p>For fixed / increasing / decreasing plans a deposit consumes a 1-based periodIndex in
     * 1..periodCount and that period may be deposited only once. A withdrawal never consumes a
     * schedule period, and flexible plans have no periods: both must pass periodIndex = 0. The
     * amount may differ from the scheduled suggestion (for example an extra deposit or partial
     * withdrawal), but it must be strictly positive; withdrawals are additionally capped at the
     * plan's current net saved amount.</p>
     *
     * <p>When {@code useTransfer} is true the plan's configured source and target accounts are
     * re-read and the actual direction is source -> target for a deposit and target -> source for a
     * withdrawal. Both accounts must be type 0 (asset) or 3 (investment), distinct, share the same
     * currency symbol, and the actual source must have sufficient balance. A type=2 "资产互转"
     * transaction excluded from budgets is inserted and linked to the entry. When false, only the
     * progress entry is written; no asset or transaction row changes.</p>
     */
    public void confirmEntry(final int planId, final int periodIndex, final long amountCents,
                             final int direction, final long occurredAt, final boolean useTransfer,
                             final long ledgerId, @Nullable final String note,
                             @Nullable final Callback callback) {
        final String safeNote = note == null ? "" : note.trim();
        enqueue(() -> {
            Result result;
            try {
                final AppDatabase db = AppDatabase.getDatabase(appContext);
                result = db.runInTransaction((Callable<Result>) () ->
                        confirmEntryInTransaction(db, planId, periodIndex, amountCents, direction,
                                occurredAt, useTransfer, ledgerId, safeNote));
            } catch (Throwable t) {
                Log.e(TAG, "confirmEntry failed for plan " + planId, t);
                result = Result.failure(friendlyMessage(t, "存取确认失败，请稍后重试"), planId);
            }
            if (result.ok) triggerAutoUploadQuietly();
            postResult(callback, result);
        });
    }

    public void pausePlan(final int planId, @Nullable final Callback callback) {
        enqueueLifecycle(planId, ACTION_PAUSE, callback);
    }

    public void resumePlan(final int planId, @Nullable final Callback callback) {
        enqueueLifecycle(planId, ACTION_RESUME, callback);
    }

    public void archivePlan(final int planId, @Nullable final Callback callback) {
        enqueueLifecycle(planId, ACTION_ARCHIVE, callback);
    }

    /**
     * Deletes a plan only when it has no confirmed entries. Plans with history are refused here;
     * use {@link #archivePlan(int, Callback)} so the history and linked transfers stay intact.
     */
    public void deletePlan(final int planId, @Nullable final Callback callback) {
        enqueueLifecycle(planId, ACTION_DELETE, callback);
    }

    // ---------------------------------------------------------------------------------------------
    // Create
    // ---------------------------------------------------------------------------------------------

    private long createPlanInTransaction(AppDatabase db, SavingPlan draft) {
        SavingPlan plan = copyDraft(draft);
        String name = safeTrim(plan.name);
        if (name.isEmpty()) {
            throw new PlanOpException("请输入计划名称");
        }

        String ruleType = normalizeToken(plan.ruleType);
        if (!SavingPlanCalculator.isSupportedRule(ruleType)) {
            throw new PlanOpException("不支持的存钱规则类型");
        }
        boolean flexible = SavingPlan.RULE_FLEXIBLE.equals(ruleType);
        long now = System.currentTimeMillis();
        long targetCents;

        if (flexible) {
            plan.ruleType = SavingPlan.RULE_FLEXIBLE;
            plan.frequency = SavingPlan.FREQ_FLEXIBLE;
            plan.periodCount = 0;
            plan.startAmountCents = 0L;
            plan.stepCents = 0L;
            targetCents = plan.targetCents;
            plan.startDate = plan.startDate > 0L ? SavingPlanCalculator.startOfLocalDay(plan.startDate) : 0L;
            try {
                SavingPlanCalculator.resolveTargetCents(plan.ruleType, plan.frequency, plan.periodCount,
                        plan.startAmountCents, plan.stepCents, targetCents);
            } catch (IllegalArgumentException e) {
                throw new PlanOpException(safeMessage(e, "存钱计划参数无效"));
            }
        } else {
            String frequency = normalizeToken(plan.frequency);
            plan.ruleType = ruleType;
            plan.frequency = frequency;
            try {
                targetCents = SavingPlanCalculator.resolveTargetCents(ruleType, frequency,
                        plan.periodCount, plan.startAmountCents, plan.stepCents, plan.targetCents);
            } catch (IllegalArgumentException e) {
                throw new PlanOpException(safeMessage(e, "存钱计划参数无效"));
            }
            plan.startDate = plan.startDate > 0L
                    ? SavingPlanCalculator.startOfLocalDay(plan.startDate)
                    : SavingPlanCalculator.startOfTodayMillis(now);
        }

        int sourceId = plan.sourceAssetId;
        int targetId = plan.targetAssetId;
        if (sourceId < 0 || targetId < 0) {
            throw new PlanOpException("转账账户无效");
        }
        if ((sourceId == 0) != (targetId == 0)) {
            throw new PlanOpException("请同时选择资金来源账户和目标账户，或都留空只记进度");
        }
        if (sourceId > 0 && sourceId == targetId) {
            throw new PlanOpException("资金来源账户和目标账户不能相同");
        }

        plan.id = 0;
        plan.name = name;
        plan.preset = safeTrim(plan.preset).isEmpty() ? ruleType : safeTrim(plan.preset);
        plan.targetCents = targetCents;
        plan.currencySymbol = SavingPlanCalculator.normalizeCurrencySymbol(plan.currencySymbol);
        plan.sourceAssetId = sourceId;
        plan.targetAssetId = targetId;
        plan.note = safeTrim(plan.note);
        plan.status = SavingPlan.STATUS_ACTIVE;
        plan.createdAt = now;
        plan.updatedAt = now;

        long id = db.savingPlanDao().insert(plan);
        if (id <= 0L || id > Integer.MAX_VALUE) {
            throw new PlanOpException("创建存钱计划失败");
        }
        return id;
    }

    // ---------------------------------------------------------------------------------------------
    // Confirm entry
    // ---------------------------------------------------------------------------------------------

    private Result confirmEntryInTransaction(AppDatabase db, int planId, int periodIndex, long amountCents,
                                             int direction, long occurredAt, boolean useTransfer, long ledgerId,
                                             String note) {
        SavingPlanDao planDao = db.savingPlanDao();
        AssetAccountDao assetDao = db.assetAccountDao();
        TransactionDao transactionDao = db.transactionDao();

        SavingPlan plan = planDao.getByIdSync(planId);
        if (plan == null) {
            throw new PlanOpException("存钱计划不存在");
        }
        if (plan.status != SavingPlan.STATUS_ACTIVE) {
            if (plan.status == SavingPlan.STATUS_PAUSED) {
                throw new PlanOpException("计划已暂停，请先继续后再记账");
            }
            if (plan.status == SavingPlan.STATUS_COMPLETED) {
                throw new PlanOpException("计划已完成，不能继续存取");
            }
            if (plan.status == SavingPlan.STATUS_ARCHIVED) {
                throw new PlanOpException("计划已归档，不能继续存取");
            }
            throw new PlanOpException("当前状态的计划不能存取");
        }
        if (direction != 1 && direction != -1) {
            throw new PlanOpException("存取方向无效");
        }
        if (amountCents <= 0L) {
            throw new PlanOpException("金额必须大于 0");
        }
        try {
            SavingPlanCalculator.validateSchedule(plan.ruleType, plan.frequency, plan.periodCount,
                    plan.startAmountCents, plan.stepCents);
        } catch (IllegalArgumentException e) {
            throw new PlanOpException("计划配置无效：" + safeMessage(e, "请重新创建计划"));
        }

        boolean flexible = SavingPlan.RULE_FLEXIBLE.equals(plan.ruleType);
        if (flexible) {
            if (periodIndex != 0) {
                throw new PlanOpException("灵活计划不设固定期数，期数索引应为 0");
            }
        } else if (direction == 1) {
            if (periodIndex < 1 || periodIndex > plan.periodCount) {
                throw new PlanOpException("期数无效（应为 1-" + plan.periodCount + "）");
            }
            if (planDao.getCompletedPeriod(planId, periodIndex) != null) {
                throw new PlanOpException("该期已存入，请勿重复提交");
            }
        } else if (periodIndex != 0) {
            throw new PlanOpException("取出不占用计划期数，期数索引应为 0");
        }

        long now = System.currentTimeMillis();
        long occurred = occurredAt > 0L ? occurredAt : now;
        long dueDate = (!flexible && direction == 1)
                ? SavingPlanCalculator.nextDueDate(plan.startDate, plan.frequency, periodIndex)
                : 0L;

        long savedBefore = planDao.getSavedCentsSync(planId);
        if (direction == -1 && (savedBefore <= 0L || amountCents > savedBefore)) {
            throw new PlanOpException("取出金额不能超过计划已存金额");
        }
        long signedDelta = direction == 1 ? amountCents : -amountCents;
        final long savedAfter;
        try {
            savedAfter = Math.addExact(savedBefore, signedDelta);
        } catch (ArithmeticException e) {
            throw new PlanOpException("金额过大，超出可记录范围");
        }

        int transactionId = 0;
        if (useTransfer) {
            if (plan.sourceAssetId <= 0 || plan.targetAssetId <= 0) {
                throw new PlanOpException("该计划未配置转账账户，请选择只记进度或重新创建带账户的计划");
            }
            AssetAccount planSource = assetDao.getAssetByIdSync(plan.sourceAssetId);
            AssetAccount planTarget = assetDao.getAssetByIdSync(plan.targetAssetId);
            if (planSource == null || planTarget == null) {
                throw new PlanOpException("计划配置的转出或转入账户不存在");
            }
            // Deposits move money from the funding account to the savings account. Withdrawals
            // reverse that direction while still linking the transaction to the real source.
            AssetAccount actualFrom = direction == 1 ? planSource : planTarget;
            AssetAccount actualTo = direction == 1 ? planTarget : planSource;
            validateTransferAccounts(actualFrom, actualTo, amountCents);
            applyAssetTransfer(assetDao, actualFrom, actualTo, amountCents, now);

            long normalLedgerId = resolveNormalLedgerId(db, ledgerId);
            Transaction transaction = buildTransferTransaction(plan, actualFrom, actualTo, amountCents,
                    direction, occurred, normalLedgerId, note);
            long txIdLong = transactionDao.insertAndReturnId(transaction);
            if (txIdLong <= 0L || txIdLong > Integer.MAX_VALUE) {
                throw new PlanOpException("生成资产互转记录失败");
            }
            transactionId = (int) txIdLong;
        }

        SavingPlanEntry entry = new SavingPlanEntry();
        entry.planId = planId;
        entry.periodIndex = periodIndex;
        entry.dueDate = dueDate;
        entry.amountCents = amountCents;
        entry.direction = direction;
        entry.occurredAt = occurred;
        entry.transactionId = transactionId;
        entry.note = note == null ? "" : note;
        entry.createdAt = now;
        long entryId = planDao.insertEntry(entry);
        if (entryId <= 0L) {
            throw new PlanOpException("保存存取记录失败");
        }

        boolean reachedTarget = plan.targetCents > 0L && savedAfter >= plan.targetCents;
        boolean allPeriodsConfirmed = !flexible
                && planDao.getCompletedPeriodCountSync(planId) >= plan.periodCount;
        if (reachedTarget || allPeriodsConfirmed) {
            plan.status = SavingPlan.STATUS_COMPLETED;
        }
        plan.updatedAt = now;
        planDao.update(plan);

        String amountText = normalizeCurrencySymbol(plan.currencySymbol) + formatCents(amountCents);
        String message = (direction == 1 ? "已存入 " : "已取出 ") + amountText;
        if (plan.status == SavingPlan.STATUS_COMPLETED) {
            message += "，计划已完成";
        }
        return Result.success(message, planId, entryId, transactionId, plan.status);
    }

    private static boolean isTransferableAccountType(int type) {
        return type == 0 || type == 3;
    }

    /**
     * 存钱计划的真实转账只属于普通个人账本：总账本是查询哨兵，AA 账本不应出现 type=2 的互转。
     * 调用方传入总账本或 AA 账本时回落到默认普通账本，无效时取第一个普通账本。
     */
    private static long resolveNormalLedgerId(AppDatabase db, long requested) {
        try {
            if (requested > 0L) {
                LedgerEntity requestedLedger = db.ledgerDao().getLedgerByIdSync(requested);
                if (requestedLedger != null && requestedLedger.isNormalMode()) return requestedLedger.id;
            }
            LedgerEntity defaultLedger = db.ledgerDao().getDefaultLedgerSync();
            if (defaultLedger != null && defaultLedger.id > 0L && defaultLedger.isNormalMode()) {
                return defaultLedger.id;
            }
            List<LedgerEntity> all = db.ledgerDao().getAllLedgersSync();
            if (all != null) {
                for (LedgerEntity ledger : all) {
                    if (ledger != null && ledger.isNormalMode()) return ledger.id;
                }
            }
        } catch (Throwable ignored) {
        }
        return DEFAULT_LEDGER_ID;
    }

    private static void validateTransferAccounts(AssetAccount from, AssetAccount to, long amountCents) {
        if (from == null || to == null) {
            throw new PlanOpException("转出或转入账户不存在");
        }
        if (!isTransferableAccountType(from.type) || !isTransferableAccountType(to.type)) {
            throw new PlanOpException("仅支持资产或理财账户之间进行真实转账");
        }
        if (from.id <= 0 || to.id <= 0 || from.id == to.id) {
            throw new PlanOpException("转出账户和转入账户必须不同");
        }
        if (!normalizeCurrencySymbol(from.currencySymbol)
                .equals(normalizeCurrencySymbol(to.currencySymbol))) {
            throw new PlanOpException("转出账户和转入账户的币种必须相同");
        }
        if (!Double.isFinite(from.amount)) {
            throw new PlanOpException("转出账户余额无效");
        }
        BigDecimal balance = BigDecimal.valueOf(from.amount);
        BigDecimal required = BigDecimal.valueOf(amountCents, 2);
        if (balance.signum() < 0 || balance.add(BALANCE_TOLERANCE).compareTo(required) < 0) {
            throw new PlanOpException("转出账户余额不足");
        }
    }

    private static void applyAssetTransfer(AssetAccountDao assetDao, AssetAccount from, AssetAccount to,
                                           long amountCents, long now) {
        BigDecimal amount = BigDecimal.valueOf(amountCents, 2);
        final double fromAfter;
        final double toAfter;
        try {
            if (!Double.isFinite(to.amount)) {
                throw new PlanOpException("转入账户余额无效");
            }
            fromAfter = BigDecimal.valueOf(from.amount).subtract(amount).doubleValue();
            toAfter = BigDecimal.valueOf(to.amount).add(amount).doubleValue();
        } catch (PlanOpException e) {
            throw e;
        } catch (RuntimeException e) {
            throw new PlanOpException("账户余额格式无效");
        }
        if (!Double.isFinite(fromAfter) || !Double.isFinite(toAfter)) {
            throw new PlanOpException("账户余额超出可记录范围");
        }
        from.amount = Math.abs(fromAfter) < 1e-9 ? 0.0 : fromAfter;
        to.amount = Math.abs(toAfter) < 1e-9 ? 0.0 : toAfter;
        from.updateTime = now;
        to.updateTime = now;
        assetDao.update(from);
        assetDao.update(to);
    }

    private static Transaction buildTransferTransaction(SavingPlan plan, AssetAccount from, AssetAccount to,
                                                        long amountCents, int direction, long occurredAt,
                                                        long ledgerId, String note) {
        Transaction transaction = new Transaction();
        transaction.date = occurredAt;
        transaction.type = 2;
        transaction.category = "资产互转";
        transaction.amount = BigDecimal.valueOf(amountCents, 2).doubleValue();
        transaction.assetId = from.id;
        transaction.currencySymbol = normalizeCurrencySymbol(from.currencySymbol);
        transaction.ledgerId = ledgerId > 0L ? ledgerId : DEFAULT_LEDGER_ID;
        transaction.excludeFromBudget = true;

        StringBuilder text = new StringBuilder("存钱计划「")
                .append(safeTrim(plan.name))
                .append("」：")
                .append(safeTrim(from.name))
                .append(" → ")
                .append(safeTrim(to.name));
        if (direction == -1) {
            text.append("（取出）");
        }
        if (note != null && !note.trim().isEmpty()) {
            text.append("；").append(note.trim());
        }
        transaction.note = text.toString();
        transaction.remark = "";
        transaction.subCategory = "";
        transaction.targetObject = "";
        transaction.photoPath = "";
        transaction.tags = "";
        transaction.isSettled = true;
        transaction.recurringRuleId = 0;
        transaction.scheduledExecuteTime = 0L;
        transaction.reimburseStatus = Transaction.REIMBURSE_NONE;
        transaction.reimbursedAmount = 0.0;
        transaction.reimburseTime = 0L;
        transaction.reimburseAssetId = 0;
        transaction.amortizeMonths = 0;
        return transaction;
    }

    // ---------------------------------------------------------------------------------------------
    // Lifecycle
    // ---------------------------------------------------------------------------------------------

    private void enqueueLifecycle(final int planId, final int action, @Nullable final Callback callback) {
        enqueue(() -> {
            Result result;
            try {
                final AppDatabase db = AppDatabase.getDatabase(appContext);
                result = db.runInTransaction((Callable<Result>) () -> lifecycleInTransaction(db, planId, action));
            } catch (Throwable t) {
                Log.e(TAG, "lifecycle action " + action + " failed for plan " + planId, t);
                result = Result.failure(friendlyMessage(t, "操作失败，请稍后重试"), planId);
            }
            if (result.ok) triggerAutoUploadQuietly();
            postResult(callback, result);
        });
    }

    private Result lifecycleInTransaction(AppDatabase db, int planId, int action) {
        SavingPlanDao planDao = db.savingPlanDao();
        SavingPlan plan = planDao.getByIdSync(planId);
        if (plan == null) {
            throw new PlanOpException("存钱计划不存在");
        }
        long now = System.currentTimeMillis();

        switch (action) {
            case ACTION_PAUSE:
                if (plan.status == SavingPlan.STATUS_ACTIVE) {
                    plan.status = SavingPlan.STATUS_PAUSED;
                    plan.updatedAt = now;
                    planDao.update(plan);
                    return Result.success("计划已暂停", planId, 0L, 0, plan.status);
                }
                if (plan.status == SavingPlan.STATUS_PAUSED) {
                    return Result.success("计划已暂停", planId, 0L, 0, plan.status);
                }
                throw new PlanOpException("当前状态的计划不能暂停");
            case ACTION_RESUME:
                if (plan.status == SavingPlan.STATUS_PAUSED) {
                    plan.status = SavingPlan.STATUS_ACTIVE;
                    plan.updatedAt = now;
                    planDao.update(plan);
                    return Result.success("计划已继续", planId, 0L, 0, plan.status);
                }
                if (plan.status == SavingPlan.STATUS_ACTIVE) {
                    return Result.success("计划正在进行中", planId, 0L, 0, plan.status);
                }
                throw new PlanOpException("只有已暂停的计划可以继续");
            case ACTION_ARCHIVE:
                if (plan.status == SavingPlan.STATUS_ARCHIVED) {
                    return Result.success("计划已归档", planId, 0L, 0, plan.status);
                }
                plan.status = SavingPlan.STATUS_ARCHIVED;
                plan.updatedAt = now;
                planDao.update(plan);
                return Result.success("计划已归档", planId, 0L, 0, plan.status);
            case ACTION_DELETE:
                if (planDao.getEntryCountSync(planId) > 0) {
                    throw new PlanOpException("该计划已有存取记录，为保留历史不能删除，请使用归档");
                }
                planDao.delete(plan);
                return Result.success("计划已删除", planId, 0L, 0, plan.status);
            default:
                throw new PlanOpException("不支持的计划操作");
        }
    }

    // ---------------------------------------------------------------------------------------------
    // Queue, callbacks and helpers
    // ---------------------------------------------------------------------------------------------

    private static void enqueue(final Runnable task) {
        boolean shouldStart = false;
        synchronized (QUEUE_LOCK) {
            PENDING_TASKS.addLast(task);
            if (!DRAINING) {
                DRAINING = true;
                shouldStart = true;
            }
        }
        if (shouldStart) {
            try {
                AppDatabase.databaseWriteExecutor.execute(SavingPlanManager::drainQueue);
            } catch (RuntimeException e) {
                synchronized (QUEUE_LOCK) {
                    DRAINING = false;
                }
                Log.e(TAG, "Unable to schedule saving plan task", e);
            }
        }
    }

    private static void drainQueue() {
        while (true) {
            Runnable task;
            synchronized (QUEUE_LOCK) {
                task = PENDING_TASKS.pollFirst();
                if (task == null) {
                    DRAINING = false;
                    return;
                }
            }
            try {
                task.run();
            } catch (Throwable t) {
                // Each task normally catches its own failures; keep draining so one bad task never
                // wedges every later saving-plan operation.
                Log.e(TAG, "Unhandled saving plan task error", t);
            }
        }
    }

    private void postResult(@Nullable final Callback callback, final Result result) {
        if (callback == null) return;
        mainHandler.post(() -> callback.onResult(result));
    }

    private void triggerAutoUploadQuietly() {
        try {
            BackupManager.triggerAutoUploadIfEnabled(appContext);
        } catch (Throwable t) {
            Log.w(TAG, "Auto upload trigger failed", t);
        }
    }

    private static SavingPlan copyDraft(SavingPlan source) {
        SavingPlan copy = new SavingPlan();
        copy.name = source.name;
        copy.ruleType = source.ruleType;
        copy.preset = source.preset;
        copy.frequency = source.frequency;
        copy.periodCount = source.periodCount;
        copy.startAmountCents = source.startAmountCents;
        copy.stepCents = source.stepCents;
        copy.targetCents = source.targetCents;
        copy.currencySymbol = source.currencySymbol;
        copy.startDate = source.startDate;
        copy.sourceAssetId = source.sourceAssetId;
        copy.targetAssetId = source.targetAssetId;
        copy.note = source.note;
        copy.status = source.status;
        return copy;
    }

    private static String normalizeToken(String value) {
        return value == null ? "" : value.trim().toUpperCase(Locale.ROOT);
    }

    private static String safeTrim(String value) {
        return value == null ? "" : value.trim();
    }

    private static String safeMessage(Throwable t, String fallback) {
        String message = t == null ? null : t.getMessage();
        return message == null || message.trim().isEmpty() ? fallback : message;
    }

    private static String friendlyMessage(Throwable t, String fallback) {
        if (t instanceof PlanOpException || t instanceof IllegalArgumentException) {
            return safeMessage(t, fallback);
        }
        if (t instanceof ArithmeticException) {
            return "金额过大，超出可记录范围";
        }
        return fallback;
    }

    private static String normalizeCurrencySymbol(String symbol) {
        return SavingPlanCalculator.normalizeCurrencySymbol(symbol);
    }

    private static String formatCents(long cents) {
        return BigDecimal.valueOf(cents, 2).toPlainString();
    }

    private static final class PlanOpException extends RuntimeException {
        private static final long serialVersionUID = 1L;

        PlanOpException(String message) {
            super(message);
        }
    }
}
