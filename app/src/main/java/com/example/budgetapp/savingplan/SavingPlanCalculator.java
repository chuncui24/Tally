package com.example.budgetapp.savingplan;

import com.example.budgetapp.database.SavingPlan;

import java.time.DateTimeException;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Set;

/**
 * Pure-Java rules for structured saving plans.
 *
 * <p>All money values are integer cents. Fixed schedules are 1-based: period index 1 falls on
 * {@code startDate}, index 2 on the next period boundary, and so on. Monthly / quarterly / yearly
 * boundaries are calculated from the original start date, so a Jan-31 plan due in February never
 * drifts permanently to the 28th in later months.</p>
 *
 * <p>This class deliberately has no Android / Room dependencies beyond using the schema-neutral
 * {@link SavingPlan} value object for preset drafts. Callers persist only through
 * {@link SavingPlanManager}.</p>
 */
public final class SavingPlanCalculator {

    public static final int MIN_PERIOD_COUNT = 1;
    public static final int MAX_PERIOD_COUNT = 1000;
    public static final String DEFAULT_CURRENCY = "¥";

    public static final String PRESET_FIXED = "FIXED";
    public static final String PRESET_365_INCREASE = "INCREASE_365";
    public static final String PRESET_52_WEEK_INCREASE = "INCREASE_52W";
    public static final String PRESET_52_WEEK_DECREASE = "DECREASE_52W";
    public static final String PRESET_12_DEPOSIT = "DEPOSIT_12";
    public static final String PRESET_36_DEPOSIT = "DEPOSIT_36";
    public static final String PRESET_FLEXIBLE = "FLEXIBLE";

    private static final List<Preset> PRESETS;

    static {
        List<Preset> list = new ArrayList<>();
        list.add(fixedPreset(PRESET_FIXED, "固定金额", "每月固定存一笔，可自行调整金额与期数",
                SavingPlan.RULE_FIXED, SavingPlan.FREQ_MONTHLY, 12, 10_000L, 0L));
        list.add(fixedPreset(PRESET_365_INCREASE, "365天递增", "第1天存¥1，之后每天多存¥1，共365天",
                SavingPlan.RULE_INCREASE, SavingPlan.FREQ_DAILY, 365, 100L, 100L));
        list.add(fixedPreset(PRESET_52_WEEK_INCREASE, "52周递增", "第1周存¥10，之后每周多存¥10，共52周",
                SavingPlan.RULE_INCREASE, SavingPlan.FREQ_WEEKLY, 52, 1_000L, 1_000L));
        list.add(fixedPreset(PRESET_52_WEEK_DECREASE, "52周逆向递减", "第1周存¥520，之后每周少存¥10，最后一周存¥10",
                SavingPlan.RULE_DECREASE, SavingPlan.FREQ_WEEKLY, 52, 52_000L, 1_000L));
        list.add(fixedPreset(PRESET_12_DEPOSIT, "12存单", "每月存一笔，连续12个月，可自行调整每期金额",
                SavingPlan.RULE_FIXED, SavingPlan.FREQ_MONTHLY, 12, 100_000L, 0L));
        list.add(fixedPreset(PRESET_36_DEPOSIT, "36存单", "每月存一笔，连续36个月，可自行调整每期金额",
                SavingPlan.RULE_FIXED, SavingPlan.FREQ_MONTHLY, 36, 100_000L, 0L));
        list.add(new Preset(PRESET_FLEXIBLE, "灵活目标", "不设固定期数与日期，按目标金额自由存取",
                SavingPlan.RULE_FLEXIBLE, SavingPlan.FREQ_FLEXIBLE, 0, 0L, 0L, 1_000_000L));
        PRESETS = Collections.unmodifiableList(list);
    }

    private SavingPlanCalculator() {
    }

    // ---------------------------------------------------------------------------------------------
    // Rules, validation and amounts
    // ---------------------------------------------------------------------------------------------

    public static boolean isSupportedRule(String ruleType) {
        if (ruleType == null) return false;
        switch (ruleType) {
            case SavingPlan.RULE_FIXED:
            case SavingPlan.RULE_INCREASE:
            case SavingPlan.RULE_DECREASE:
            case SavingPlan.RULE_FLEXIBLE:
                return true;
            default:
                return false;
        }
    }

    public static boolean isFlexible(String ruleType) {
        return SavingPlan.RULE_FLEXIBLE.equals(ruleType);
    }

    public static boolean isFixedFrequency(String frequency) {
        if (frequency == null) return false;
        switch (frequency) {
            case SavingPlan.FREQ_DAILY:
            case SavingPlan.FREQ_WEEKLY:
            case SavingPlan.FREQ_BIWEEKLY:
            case SavingPlan.FREQ_MONTHLY:
            case SavingPlan.FREQ_QUARTERLY:
            case SavingPlan.FREQ_YEARLY:
                return true;
            default:
                return false;
        }
    }

    /**
     * Validates a complete schedule shape. FLEXIBLE plans must use frequency FLEXIBLE, zero periods,
     * zero step and a non-negative (normally zero) starting amount. Target is validated separately
     * because fixed plans derive it from the schedule while flexible plans carry a user target.
     *
     * @throws IllegalArgumentException with a user-readable Chinese reason when invalid
     */
    public static void validateSchedule(String ruleType, String frequency, int periodCount,
                                        long startAmountCents, long stepCents) {
        if (!isSupportedRule(ruleType)) {
            throw new IllegalArgumentException("不支持的存钱规则类型");
        }
        if (SavingPlan.RULE_FLEXIBLE.equals(ruleType)) {
            if (!SavingPlan.FREQ_FLEXIBLE.equals(frequency)) {
                throw new IllegalArgumentException("灵活目标不能设置固定存取频率");
            }
            if (periodCount != 0) {
                throw new IllegalArgumentException("灵活目标不设固定期数，期数必须为 0");
            }
            if (startAmountCents < 0L) {
                throw new IllegalArgumentException("起始金额不能为负数");
            }
            if (stepCents != 0L) {
                throw new IllegalArgumentException("灵活目标不设递增或递减步长，步长必须为 0");
            }
            return;
        }

        if (!isFixedFrequency(frequency)) {
            throw new IllegalArgumentException("固定计划必须选择有效的存取频率");
        }
        validateFixedShape(ruleType, periodCount, startAmountCents, stepCents);
    }

    /**
     * Returns a fixed schedule's total target cents. Never overflows: every period amount and every
     * addition uses checked arithmetic and invalid plans are rejected.
     */
    public static long calculateTotalCents(String ruleType, String frequency, int periodCount,
                                           long startAmountCents, long stepCents) {
        validateSchedule(ruleType, frequency, periodCount, startAmountCents, stepCents);
        if (SavingPlan.RULE_FLEXIBLE.equals(ruleType)) {
            throw new IllegalArgumentException("灵活目标没有固定期数，不能计算固定期数总额");
        }
        return sumFixedPeriods(ruleType, periodCount, startAmountCents, stepCents);
    }

    /**
     * Resolves the persisted target: fixed schedules always derive it from their periods, flexible
     * plans use the explicitly requested target (which must be greater than zero).
     */
    public static long resolveTargetCents(String ruleType, String frequency, int periodCount,
                                          long startAmountCents, long stepCents, long requestedTargetCents) {
        validateSchedule(ruleType, frequency, periodCount, startAmountCents, stepCents);
        if (SavingPlan.RULE_FLEXIBLE.equals(ruleType)) {
            validateTarget(requestedTargetCents);
            return requestedTargetCents;
        }
        return sumFixedPeriods(ruleType, periodCount, startAmountCents, stepCents);
    }

    public static void validateTarget(long targetCents) {
        if (targetCents <= 0L) {
            throw new IllegalArgumentException("目标金额必须大于 0");
        }
    }

    /**
     * Amount due for a 1-based period of a fixed / increasing / decreasing schedule.
     */
    public static long periodAmountCents(String ruleType, int periodCount,
                                         long startAmountCents, long stepCents, int periodIndex) {
        if (!isSupportedRule(ruleType)) {
            throw new IllegalArgumentException("不支持的存钱规则类型");
        }
        if (SavingPlan.RULE_FLEXIBLE.equals(ruleType)) {
            throw new IllegalArgumentException("灵活目标没有固定期数，也没有固定期次金额");
        }
        validateFixedShape(ruleType, periodCount, startAmountCents, stepCents);
        if (periodIndex < 1 || periodIndex > periodCount) {
            throw new IllegalArgumentException("期数索引超出范围（应为 1-" + periodCount + "）");
        }
        return fixedPeriodAmount(ruleType, startAmountCents, stepCents, periodIndex);
    }

    private static void validateFixedShape(String ruleType, int periodCount,
                                           long startAmountCents, long stepCents) {
        if (periodCount < MIN_PERIOD_COUNT || periodCount > MAX_PERIOD_COUNT) {
            throw new IllegalArgumentException("期数必须在 1-1000 之间");
        }
        if (startAmountCents <= 0L) {
            throw new IllegalArgumentException("起始金额必须大于 0");
        }
        if (stepCents < 0L) {
            throw new IllegalArgumentException("递增或递减步长不能为负数");
        }
        // Also verifies the final DECREASE period is non-negative and that the total fits in long.
        sumFixedPeriods(ruleType, periodCount, startAmountCents, stepCents);
    }

    private static long sumFixedPeriods(String ruleType, int periodCount,
                                        long startAmountCents, long stepCents) {
        long sum = 0L;
        try {
            for (int i = 1; i <= periodCount; i++) {
                long amount = fixedPeriodAmount(ruleType, startAmountCents, stepCents, i);
                if (amount < 0L) {
                    throw new IllegalArgumentException("递减计划的最后一期金额不能为负，请减小步长或增加起始金额");
                }
                sum = Math.addExact(sum, amount);
            }
        } catch (ArithmeticException e) {
            throw new IllegalArgumentException("计划金额过大，超出可计算范围", e);
        }
        return sum;
    }

    private static long fixedPeriodAmount(String ruleType, long startAmountCents, long stepCents, int periodIndex) {
        long offset = periodIndex - 1L;
        try {
            switch (ruleType) {
                case SavingPlan.RULE_FIXED:
                    return startAmountCents;
                case SavingPlan.RULE_INCREASE:
                    return Math.addExact(startAmountCents, Math.multiplyExact(stepCents, offset));
                case SavingPlan.RULE_DECREASE:
                    return Math.subtractExact(startAmountCents, Math.multiplyExact(stepCents, offset));
                default:
                    throw new IllegalArgumentException("不支持的存钱规则类型");
            }
        } catch (ArithmeticException e) {
            throw new IllegalArgumentException("计划金额过大，超出可计算范围", e);
        }
    }

    // ---------------------------------------------------------------------------------------------
    // Dates and overdue state
    // ---------------------------------------------------------------------------------------------

    /**
     * Due date of a 1-based period, returned as local start-of-day epoch millis in the device's
     * current time zone. Month/quarter/year advances are applied to the original date, keeping
     * month-end semantics without cumulative drift (Jan 31 + 1 month = Feb 28/29, + 2 months = Mar 31).
     */
    public static long nextDueDate(long startDateMillis, String frequency, int periodIndex) {
        if (!isFixedFrequency(frequency)) {
            throw new IllegalArgumentException("无效的固定频率");
        }
        if (periodIndex < 1) {
            throw new IllegalArgumentException("期数索引必须大于等于 1");
        }
        try {
            ZoneId zone = ZoneId.systemDefault();
            LocalDate start = Instant.ofEpochMilli(startDateMillis).atZone(zone).toLocalDate();
            long offset = periodIndex - 1L;
            LocalDate due;
            switch (frequency) {
                case SavingPlan.FREQ_DAILY:
                    due = start.plusDays(offset);
                    break;
                case SavingPlan.FREQ_WEEKLY:
                    due = start.plusWeeks(offset);
                    break;
                case SavingPlan.FREQ_BIWEEKLY:
                    due = start.plusWeeks(offset * 2L);
                    break;
                case SavingPlan.FREQ_MONTHLY:
                    due = start.plusMonths(offset);
                    break;
                case SavingPlan.FREQ_QUARTERLY:
                    due = start.plusMonths(offset * 3L);
                    break;
                case SavingPlan.FREQ_YEARLY:
                    due = start.plusYears(offset);
                    break;
                default:
                    throw new IllegalArgumentException("无效的固定频率");
            }
            return due.atStartOfDay(zone).toInstant().toEpochMilli();
        } catch (DateTimeException | ArithmeticException e) {
            throw new IllegalArgumentException("日期超出可计算范围", e);
        }
    }

    /**
     * A period becomes overdue only after its local due date has completely passed: on the due day
     * itself (at any time of day) it is still due today, not overdue. Time zones and DST are handled
     * using the local calendar date rather than a fixed 24-hour millisecond assumption.
     */
    public static boolean isOverdue(long dueDateMillis, long nowMillis) {
        ZoneId zone = ZoneId.systemDefault();
        LocalDate dueDate = Instant.ofEpochMilli(dueDateMillis).atZone(zone).toLocalDate();
        LocalDate today = Instant.ofEpochMilli(nowMillis).atZone(zone).toLocalDate();
        return dueDate.isBefore(today);
    }

    /** Start of the local calendar day containing {@code epochMillis}. */
    public static long startOfLocalDay(long epochMillis) {
        ZoneId zone = ZoneId.systemDefault();
        return Instant.ofEpochMilli(epochMillis).atZone(zone).toLocalDate()
                .atStartOfDay(zone).toInstant().toEpochMilli();
    }

    /** Start of today's local calendar day for the given current-time instant. */
    public static long startOfTodayMillis(long nowMillis) {
        return startOfLocalDay(nowMillis);
    }

    /**
     * Finds the earliest uncompleted period (completedPeriods contains 1-based deposit period
     * indices), returning its amount, due date and overdue state. Returns null for FLEXIBLE plans or
     * when every fixed period has already been completed. The result does not consider plan status
     * or whether the monetary target was already reached; UI applies those business states.
     */
    public static NextInstallment nextInstallment(String ruleType, String frequency, int periodCount,
                                                   long startAmountCents, long stepCents, long startDateMillis,
                                                   Set<Integer> completedPeriods, long nowMillis) {
        if (SavingPlan.RULE_FLEXIBLE.equals(ruleType)) {
            return null;
        }
        validateSchedule(ruleType, frequency, periodCount, startAmountCents, stepCents);
        for (int i = 1; i <= periodCount; i++) {
            if (completedPeriods == null || !completedPeriods.contains(i)) {
                long amount = fixedPeriodAmount(ruleType, startAmountCents, stepCents, i);
                long dueDate = nextDueDate(startDateMillis, frequency, i);
                return new NextInstallment(i, amount, dueDate, isOverdue(dueDate, nowMillis));
            }
        }
        return null;
    }

    // ---------------------------------------------------------------------------------------------
    // Labels and presets
    // ---------------------------------------------------------------------------------------------

    public static String ruleLabel(String ruleType) {
        if (ruleType == null) return "未知规则";
        switch (ruleType) {
            case SavingPlan.RULE_FIXED:
                return "固定金额";
            case SavingPlan.RULE_INCREASE:
                return "递增存钱";
            case SavingPlan.RULE_DECREASE:
                return "递减存钱";
            case SavingPlan.RULE_FLEXIBLE:
                return "灵活目标";
            default:
                return "未知规则";
        }
    }

    public static String frequencyLabel(String frequency) {
        if (frequency == null) return "未知频率";
        switch (frequency) {
            case SavingPlan.FREQ_DAILY:
                return "每天";
            case SavingPlan.FREQ_WEEKLY:
                return "每周";
            case SavingPlan.FREQ_BIWEEKLY:
                return "每两周";
            case SavingPlan.FREQ_MONTHLY:
                return "每月";
            case SavingPlan.FREQ_QUARTERLY:
                return "每季度";
            case SavingPlan.FREQ_YEARLY:
                return "每年";
            case SavingPlan.FREQ_FLEXIBLE:
                return "灵活";
            default:
                return "未知频率";
        }
    }

    public static String describeRule(String ruleType, String frequency, int periodCount) {
        if (!isSupportedRule(ruleType)) return "未知规则";
        if (SavingPlan.RULE_FLEXIBLE.equals(ruleType)) {
            return ruleLabel(ruleType) + " · 不设固定期数";
        }
        return ruleLabel(ruleType) + " · " + frequencyLabel(frequency) + " · " + periodCount + "期";
    }

    /** Immutable parameter presets. Every item is only a starting draft and remains editable. */
    public static List<Preset> presets() {
        return PRESETS;
    }

    /** Returns the preset with the supplied id, or null when unknown. */
    public static Preset findPreset(String presetId) {
        if (presetId == null) return null;
        for (Preset preset : PRESETS) {
            if (preset.id.equals(presetId)) return preset;
        }
        return null;
    }

    /** Builds an unsaved draft from a preset. Unknown ids are rejected. */
    public static SavingPlan buildDraft(String presetId, long startDateMillis, String currencySymbol) {
        Preset preset = findPreset(presetId);
        if (preset == null) {
            throw new IllegalArgumentException("未知的计划预设：" + presetId);
        }
        return preset.toDraft(startDateMillis, currencySymbol);
    }

    public static String normalizeCurrencySymbol(String symbol) {
        if (symbol == null) return DEFAULT_CURRENCY;
        String trimmed = symbol.trim();
        return trimmed.isEmpty() ? DEFAULT_CURRENCY : trimmed;
    }

    private static Preset fixedPreset(String id, String title, String description, String ruleType,
                                      String frequency, int periodCount, long startCents, long stepCents) {
        long target = calculateTotalCents(ruleType, frequency, periodCount, startCents, stepCents);
        return new Preset(id, title, description, ruleType, frequency, periodCount, startCents, stepCents, target);
    }

    // ---------------------------------------------------------------------------------------------
    // Value objects
    // ---------------------------------------------------------------------------------------------

    public static final class NextInstallment {
        public final int periodIndex;
        public final long amountCents;
        public final long dueDateMillis;
        public final boolean overdue;

        public NextInstallment(int periodIndex, long amountCents, long dueDateMillis, boolean overdue) {
            this.periodIndex = periodIndex;
            this.amountCents = amountCents;
            this.dueDateMillis = dueDateMillis;
            this.overdue = overdue;
        }
    }

    public static final class Preset {
        public final String id;
        public final String title;
        public final String description;
        public final String ruleType;
        public final String frequency;
        public final int periodCount;
        public final long startAmountCents;
        public final long stepCents;
        /** Derived sum for fixed schedules; suggested editable target for a flexible plan. */
        public final long targetCents;

        private Preset(String id, String title, String description, String ruleType, String frequency,
                       int periodCount, long startAmountCents, long stepCents, long targetCents) {
            this.id = id;
            this.title = title;
            this.description = description;
            this.ruleType = ruleType;
            this.frequency = frequency;
            this.periodCount = periodCount;
            this.startAmountCents = startAmountCents;
            this.stepCents = stepCents;
            this.targetCents = targetCents;
        }

        public SavingPlan toDraft(long startDateMillis, String currencySymbol) {
            SavingPlan plan = new SavingPlan();
            plan.name = title;
            plan.ruleType = ruleType;
            plan.preset = id;
            plan.frequency = frequency;
            plan.periodCount = periodCount;
            plan.startAmountCents = startAmountCents;
            plan.stepCents = stepCents;
            plan.targetCents = targetCents;
            plan.currencySymbol = normalizeCurrencySymbol(currencySymbol);
            if (SavingPlan.RULE_FLEXIBLE.equals(ruleType)) {
                plan.startDate = 0L;
            } else if (startDateMillis > 0L) {
                plan.startDate = startOfLocalDay(startDateMillis);
            } else {
                plan.startDate = startOfTodayMillis(System.currentTimeMillis());
            }
            plan.sourceAssetId = 0;
            plan.targetAssetId = 0;
            plan.note = "";
            plan.status = SavingPlan.STATUS_ACTIVE;
            return plan;
        }
    }
}
