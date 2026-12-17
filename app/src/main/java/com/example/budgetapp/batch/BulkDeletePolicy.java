package com.example.budgetapp.batch;

import com.example.budgetapp.database.Transaction;

/**
 * 批量删除白名单（安全优先）。本类只做仅依赖 Transaction 字段的判定；
 * 需要查询数据库的关联校验（大件、存钱计划、账本模式、资产类型）由
 * {@link BulkTransactionManager} 在同一个 Room 事务内补充。
 *
 * <p>关键规则：</p>
 * <ul>
 *   <li>只处理已结算、已生效的真实交易；</li>
 *   <li>只允许收入(1) / 支出(0)，拒绝转账(2)、负债借入(3)、借出(4)等复杂交易；</li>
 *   <li>发生过报销/退款抵扣（reimbursedAmount &gt; 0.004）或流程已完成(REIMBURSE_DONE)的跳过；</li>
 *   <li>周期记账生成的账单(recurringRuleId &gt; 0)与按月摊销支出跳过；</li>
 *   <li>待报销(PENDING)但尚未发生任何抵扣金额的支出，资产未受报销影响，可按白名单删除。</li>
 * </ul>
 */
public final class BulkDeletePolicy {

    public static final double REIMBURSE_EPSILON = 0.004;

    public static final String REASON_NOT_FOUND = "交易不存在";
    public static final String REASON_UNSETTLED = "未结算的预生成账单";
    public static final String REASON_UNSUPPORTED_TYPE = "仅支持收入/支出账单";
    public static final String REASON_REIMBURSE_DONE = "报销/退款流程已完成";
    public static final String REASON_REIMBURSED = "已发生报销/退款抵扣";
    public static final String REASON_REIMBURSE_UNKNOWN = "报销状态异常";
    public static final String REASON_RECURRING = "周期记账生成的账单";
    public static final String REASON_AMORTIZED = "已开启按月摊销";

    // 需要 Manager 在事务内查询数据库后才能确定的原因
    public static final String REASON_LINKED_BIG_ITEM = "已关联大件";
    public static final String REASON_LINKED_SAVING_PLAN = "已关联存钱计划";
    public static final String REASON_LINK_CHECK_FAILED = "无法确认关联状态";
    public static final String REASON_LEDGER_INVALID = "所属账本无效";
    public static final String REASON_AA_LEDGER = "AA 账本账单";
    public static final String REASON_UNSUPPORTED_ASSET = "关联理财/分期账户";

    private BulkDeletePolicy() {
    }

    /**
     * 仅根据交易自身字段判断是否属于可批删的简单收支。
     *
     * @return null 表示通过本层白名单；否则返回不可删除原因。
     */
    public static String eligibilityReason(Transaction tx) {
        if (tx == null) {
            return REASON_NOT_FOUND;
        }
        if (!tx.isSettled) {
            return REASON_UNSETTLED;
        }
        if (!BulkBalanceRules.isSupportedTransactionType(tx.type)) {
            return REASON_UNSUPPORTED_TYPE;
        }
        if (tx.reimburseStatus == Transaction.REIMBURSE_DONE) {
            return REASON_REIMBURSE_DONE;
        }
        if (tx.reimbursedAmount > REIMBURSE_EPSILON) {
            return REASON_REIMBURSED;
        }
        if (tx.reimburseStatus != Transaction.REIMBURSE_NONE
                && tx.reimburseStatus != Transaction.REIMBURSE_PENDING) {
            return REASON_REIMBURSE_UNKNOWN;
        }
        if (tx.recurringRuleId > 0) {
            return REASON_RECURRING;
        }
        if (tx.type == 0 && tx.amortizeMonths >= 2) {
            return REASON_AMORTIZED;
        }
        return null;
    }

    public static boolean isBasicEligible(Transaction tx) {
        return eligibilityReason(tx) == null;
    }
}
