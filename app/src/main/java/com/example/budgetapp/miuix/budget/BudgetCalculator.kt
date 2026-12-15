package com.example.budgetapp.miuix.budget

import com.example.budgetapp.database.Goal
import com.example.budgetapp.database.Transaction
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlin.math.max
import kotlin.math.min

data class BudgetHeaderSummary(
    val monthlyBudget: Double,
    val actualExpense: Double,
    val monthRemaining: Double,
    val dailyAvailable: Double,
    val hasBudget: Boolean
)

data class CategoryBudgetItem(
    val name: String,
    val limit: Float,
    val spent: Double
)

object BudgetCalculator {

    fun calculateMonthHeader(
        transactions: List<Transaction>,
        monthlyBudget: Double,
        today: LocalDate,
        zone: ZoneId = ZoneId.systemDefault()
    ): BudgetHeaderSummary {
        if (monthlyBudget <= 0.0) {
            return BudgetHeaderSummary(
                monthlyBudget = 0.0,
                actualExpense = 0.0,
                monthRemaining = 0.0,
                dailyAvailable = 0.0,
                hasBudget = false
            )
        }
        val startOfMonth = today.withDayOfMonth(1).atStartOfDay(zone).toInstant().toEpochMilli()
        val endOfMonth = today.withDayOfMonth(today.lengthOfMonth())
            .plusDays(1)
            .atStartOfDay(zone)
            .toInstant()
            .toEpochMilli() - 1L

        var actualExpense = 0.0
        for (t in transactions) {
            val isTransfer = t.category == "资产互转"
            if (t.date in startOfMonth..endOfMonth && t.type == 0 && !isTransfer && !t.excludeFromBudget) {
                actualExpense += t.amount
            }
        }
        val monthRemaining = monthlyBudget - actualExpense
        val remainingDays = (today.lengthOfMonth() - today.dayOfMonth + 1).coerceAtLeast(1)
        val dailyAvailable = if (monthRemaining > 0.0) monthRemaining / remainingDays else 0.0

        return BudgetHeaderSummary(
            monthlyBudget = monthlyBudget,
            actualExpense = actualExpense,
            monthRemaining = monthRemaining,
            dailyAvailable = max(0.0, dailyAvailable),
            hasBudget = true
        )
    }

    fun calculateCategoryBudgets(
        transactions: List<Transaction>,
        expenseCategories: List<String>,
        limitProvider: (String) -> Float,
        today: LocalDate,
        zone: ZoneId = ZoneId.systemDefault()
    ): List<CategoryBudgetItem> {
        val startOfMonth = today.withDayOfMonth(1).atStartOfDay(zone).toInstant().toEpochMilli()
        val endOfMonth = today.withDayOfMonth(today.lengthOfMonth())
            .plusDays(1)
            .atStartOfDay(zone)
            .toInstant()
            .toEpochMilli() - 1L

        val spentByCategory = HashMap<String, Double>()
        for (t in transactions) {
            if (t.type == 0 && t.date in startOfMonth..endOfMonth && !t.excludeFromBudget && t.category != null) {
                spentByCategory[t.category] = (spentByCategory[t.category] ?: 0.0) + t.amount
            }
        }

        val result = ArrayList<CategoryBudgetItem>()
        for (cat in expenseCategories) {
            val limit = limitProvider(cat)
            if (limit > 0f) {
                result.add(
                    CategoryBudgetItem(
                        name = cat,
                        limit = limit,
                        spent = spentByCategory[cat] ?: 0.0
                    )
                )
            }
        }
        return result
    }

    fun allocateSurplusToGoals(
        activeGoals: List<Goal>,
        allTransactions: List<Transaction>,
        defaultMonthlyBudget: Float,
        monthBudgetProvider: (year: Int, month: Int) -> Float,
        budgetStartTimeMillis: Long?,
        today: LocalDate,
        zone: ZoneId = ZoneId.systemDefault()
    ): Map<Int, Double> {
        val allocation = HashMap<Int, Double>()
        val unfinished = activeGoals.filter { !it.isFinished }
        if (unfinished.isEmpty()) return allocation
        for (g in unfinished) {
            allocation[g.id] = 0.0
        }

        val sortedGoals = unfinished.sortedWith(
            compareByDescending<Goal> { it.isPriority }
                .thenBy { it.createdAt }
        )

        var earliestGoal = Long.MAX_VALUE
        for (g in unfinished) {
            if (g.createdAt < earliestGoal) earliestGoal = g.createdAt
        }
        val startTs = budgetStartTimeMillis ?: earliestGoal
        var start = Instant.ofEpochMilli(startTs).atZone(zone).toLocalDate().withDayOfMonth(1)
        if (!start.isBefore(today)) return allocation

        val dailyExpenses = HashMap<LocalDate, Double>()
        for (t in allTransactions) {
            if (t.type == 0 && t.category != "资产互转" && !t.excludeFromBudget) {
                val d = Instant.ofEpochMilli(t.date).atZone(zone).toLocalDate()
                dailyExpenses[d] = (dailyExpenses[d] ?: 0.0) + t.amount
            }
        }

        val goalCreateDates = sortedGoals.associate { g ->
            g.id to Instant.ofEpochMilli(g.createdAt).atZone(zone).toLocalDate()
        }

        var pool = 0.0
        var d = start
        while (d.isBefore(today)) {
            val monthBudget = monthBudgetProvider(d.year, d.monthValue).let {
                if (it > 0f) it else defaultMonthlyBudget
            }
            val dailyBudget = if (monthBudget > 0f) monthBudget.toDouble() / d.lengthOfMonth() else 0.0
            val expenseToday = dailyExpenses[d] ?: 0.0

            val hasActiveGoal = sortedGoals.any { g ->
                val createDate = goalCreateDates[g.id] ?: LocalDate.MAX
                !d.isBefore(createDate)
            }

            if (hasActiveGoal) {
                pool += (dailyBudget - expenseToday)
                if (pool > 0.0) {
                    for (g in sortedGoals) {
                        val createDate = goalCreateDates[g.id] ?: LocalDate.MAX
                        if (d.isBefore(createDate)) continue
                        val allocated = allocation[g.id] ?: 0.0
                        val needed = g.targetAmount - g.savedAmount - allocated
                        if (needed > 0.0) {
                            val take = min(pool, needed)
                            allocation[g.id] = allocated + take
                            pool -= take
                        }
                        if (pool <= 0.0) break
                    }
                }
            } else {
                pool = 0.0
            }

            d = d.plusDays(1)
        }
        return allocation
    }
}
