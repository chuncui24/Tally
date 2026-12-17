package com.example.budgetapp.miuix.record

import com.example.budgetapp.database.Transaction
import org.junit.Assert.assertEquals
import org.junit.Test

class RecordCalendarTotalsStatsTest {
    @Test
    fun statsExcludedStillCountsTowardBudgetButNotIncomeOrExpense() {
        val totals = RecordCalendarTotals()

        totals.add(expense(100.0, excludeFromStats = true, excludeFromBudget = false), 0.0)
        assertEquals(0.0, totals.expense, 0.0001)
        assertEquals(100.0, totals.budgetExpense, 0.0001)

        totals.add(Transaction().apply {
            type = 1
            category = "工资"
            amount = 200.0
            isSettled = true
            excludeFromStats = true
        }, 0.0)
        assertEquals(0.0, totals.income, 0.0001)

        totals.add(expense(50.0, excludeFromStats = true, excludeFromBudget = true), 0.0)
        assertEquals(0.0, totals.expense, 0.0001)
        assertEquals(100.0, totals.budgetExpense, 0.0001)

        totals.add(expense(30.0, excludeFromStats = false, excludeFromBudget = false), 0.0)
        assertEquals(30.0, totals.expense, 0.0001)
        assertEquals(130.0, totals.budgetExpense, 0.0001)
    }

    @Test
    fun statsExcludedOvertimeIsIgnoredInTotals() {
        val totals = RecordCalendarTotals()
        totals.add(Transaction().apply {
            type = 1
            category = "加班"
            amount = 300.0
            isSettled = true
            excludeFromStats = true
        }, 2.0)
        assertEquals(0.0, totals.overtimePay, 0.0001)
        assertEquals(0.0, totals.overtimeHours, 0.0001)
    }

    private fun expense(amount: Double, excludeFromStats: Boolean, excludeFromBudget: Boolean) =
        Transaction().apply {
            type = 0
            category = "餐饮"
            this.amount = amount
            isSettled = true
            this.excludeFromStats = excludeFromStats
            this.excludeFromBudget = excludeFromBudget
        }
}
