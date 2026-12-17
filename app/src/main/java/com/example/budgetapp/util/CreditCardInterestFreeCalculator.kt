package com.example.budgetapp.util

import com.example.budgetapp.database.AssetAccount
import java.time.LocalDate
import java.time.YearMonth
import java.time.temporal.ChronoUnit

/**
 * 信用卡 / 花呗 / 白条“今天消费，免息多少天”的纯日期计算。
 *
 * 口径：
 * - 今天未过本月账单日（含账单日当天）：计入本期账单，到期日为“本期账单日 + 还款规则”；
 * - 今天已过本月账单日：计入下一期账单，到期日为“下一期账单日 + 还款规则”；
 * - 账单日或还款日落在小月时自动对齐当月最后一天；
 * - 只计算银行账单周期内的免息天数，不包含各银行可能不同的宽限期。
 */
object CreditCardInterestFreeCalculator {
    data class CardFreePeriod(
        @JvmField val account: AssetAccount,
        @JvmField val statementDate: LocalDate,
        @JvmField val dueDate: LocalDate,
        @JvmField val freeDays: Int,
        @JvmField val nextStatement: Boolean
    )

    @JvmStatic
    fun calculate(accounts: List<AssetAccount>?, today: LocalDate = LocalDate.now()): List<CardFreePeriod> {
        if (accounts == null) return emptyList()
        return accounts.mapNotNull { account ->
            if (account == null || account.type != 1 || !account.hasCreditBillingConfig()) {
                null
            } else {
                calculateOne(account, today)
            }
        }
    }

    @JvmStatic
    fun calculateOne(account: AssetAccount, today: LocalDate): CardFreePeriod {
        val billDay = account.billingDay.coerceIn(1, 31)
        val thisYm = YearMonth.from(today)
        val thisMonthBill = thisYm.atDay(billDay.coerceAtMost(thisYm.lengthOfMonth()))
        val nextStatement = today.isAfter(thisMonthBill)
        val statementDate = if (nextStatement) {
            val nextYm = thisYm.plusMonths(1)
            nextYm.atDay(billDay.coerceAtMost(nextYm.lengthOfMonth()))
        } else {
            thisMonthBill
        }
        val dueDate = CreditCardBillingHelper.computeRepaymentDateForBill(
            statementDate, account.repaymentDayType, account.repaymentDayValue
        )
        val freeDays = ChronoUnit.DAYS.between(today, dueDate).toInt().coerceAtLeast(0)
        return CardFreePeriod(account, statementDate, dueDate, freeDays, nextStatement)
    }

    @JvmStatic
    fun longest(periods: List<CardFreePeriod>?): CardFreePeriod? {
        if (periods.isNullOrEmpty()) return null
        var best: CardFreePeriod? = null
        for (period in periods) {
            if (best == null || period.freeDays > best.freeDays) best = period
        }
        return best
    }
}
