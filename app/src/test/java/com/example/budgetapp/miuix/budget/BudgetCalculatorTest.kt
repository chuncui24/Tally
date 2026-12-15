package com.example.budgetapp.miuix.budget

import com.example.budgetapp.database.Goal
import com.example.budgetapp.database.Transaction
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId

class BudgetCalculatorTest {

    private val zone = ZoneId.of("Asia/Shanghai")

    private fun ts(date: LocalDate): Long =
        date.atStartOfDay(zone).plusHours(10).toInstant().toEpochMilli()

    private fun tx(
        id: Int,
        date: LocalDate,
        type: Int,
        category: String,
        amount: Double,
        excludeFromBudget: Boolean = false
    ): Transaction = Transaction(ts(date), type, category, amount, "", "").apply {
        this.id = id
        this.excludeFromBudget = excludeFromBudget
    }

    @Test
    fun `calculateMonthHeader returns unset when budget is zero`() {
        val summary = BudgetCalculator.calculateMonthHeader(
            transactions = emptyList(),
            monthlyBudget = 0.0,
            today = LocalDate.of(2026, 4, 15),
            zone = zone
        )
        assertFalse(summary.hasBudget)
        assertEquals(0.0, summary.dailyAvailable, 0.001)
    }

    @Test
    fun `calculateMonthHeader filters transfers, income, and excluded transactions`() {
        val today = LocalDate.of(2026, 4, 21) // 10 days remaining in April (21..30)
        val txs = listOf(
            tx(1, LocalDate.of(2026, 4, 5), 0, "餐饮", 300.0),
            tx(2, LocalDate.of(2026, 4, 6), 0, "资产互转", 500.0),
            tx(3, LocalDate.of(2026, 4, 7), 0, "数码", 400.0, excludeFromBudget = true),
            tx(4, LocalDate.of(2026, 4, 8), 1, "工资", 5000.0),
            tx(5, LocalDate.of(2026, 3, 29), 0, "餐饮", 999.0)
        )
        val summary = BudgetCalculator.calculateMonthHeader(txs, 1300.0, today, zone)
        assertTrue(summary.hasBudget)
        assertEquals(300.0, summary.actualExpense, 0.001)
        assertEquals(1000.0, summary.monthRemaining, 0.001)
        assertEquals(100.0, summary.dailyAvailable, 0.001)
    }

    @Test
    fun `calculateMonthHeader clamps dailyAvailable to zero when over budget`() {
        val today = LocalDate.of(2026, 4, 15)
        val txs = listOf(tx(1, LocalDate.of(2026, 4, 2), 0, "购物", 1200.0))
        val summary = BudgetCalculator.calculateMonthHeader(txs, 1000.0, today, zone)
        assertEquals(-200.0, summary.monthRemaining, 0.001)
        assertEquals(0.0, summary.dailyAvailable, 0.001)
    }

    @Test
    fun `calculateCategoryBudgets skips zero limits and excluded transactions`() {
        val today = LocalDate.of(2026, 4, 15)
        val txs = listOf(
            tx(1, LocalDate.of(2026, 4, 1), 0, "餐饮", 120.0),
            tx(2, LocalDate.of(2026, 4, 2), 0, "餐饮", 80.0, excludeFromBudget = true),
            tx(3, LocalDate.of(2026, 4, 3), 0, "交通", 50.0)
        )
        val items = BudgetCalculator.calculateCategoryBudgets(
            transactions = txs,
            expenseCategories = listOf("餐饮", "交通", "娱乐"),
            limitProvider = { cat ->
                when (cat) {
                    "餐饮" -> 500f
                    "交通" -> 0f
                    else -> 200f
                }
            },
            today = today,
            zone = zone
        )
        assertEquals(2, items.size)
        assertEquals("餐饮", items[0].name)
        assertEquals(120.0, items[0].spent, 0.001)
        assertEquals("娱乐", items[1].name)
        assertEquals(0.0, items[1].spent, 0.001)
    }

    @Test
    fun `allocateSurplusToGoals prioritizes priority goal and resets pool before goal creation`() {
        val g1 = Goal("普通目标", 500.0, 0.0, false, ts(LocalDate.of(2026, 4, 1))).apply { id = 1 }
        val g2 = Goal("优先目标", 150.0, 0.0, true, ts(LocalDate.of(2026, 4, 2))).apply { id = 2 }
        // April has 30 days -> 3000 / 30 = 100/day.
        // Days 1..3 (before today = April 4):
        // Day 1: only g1 active -> pool +100 -> g1 gets 100 (pool 0)
        // Day 2: g2 is priority -> pool +100 -> g2 gets 100 (pool 0)
        // Day 3: g2 needs 50 -> pool +100 -> g2 gets 50, g1 gets 50
        val result = BudgetCalculator.allocateSurplusToGoals(
            activeGoals = listOf(g1, g2),
            allTransactions = emptyList(),
            defaultMonthlyBudget = 3000f,
            monthBudgetProvider = { _, _ -> 3000f },
            budgetStartTimeMillis = ts(LocalDate.of(2026, 4, 1)),
            today = LocalDate.of(2026, 4, 4),
            zone = zone
        )
        assertEquals(150.0, result[1] ?: 0.0, 0.001)
        assertEquals(150.0, result[2] ?: 0.0, 0.001)
    }
}
