package com.example.budgetapp.miuix.stats

import com.example.budgetapp.database.Transaction
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId

class StatsAggregatorTest {

    private val zone = ZoneId.of("Asia/Shanghai")

    private fun ts(date: LocalDate, hour: Int = 12): Long =
        date.atTime(hour, 0).atZone(zone).toInstant().toEpochMilli()

    private fun tx(
        id: Int,
        date: LocalDate,
        hour: Int,
        type: Int,
        category: String,
        amount: Double,
        note: String = "",
        remark: String = ""
    ): Transaction = Transaction(ts(date, hour), type, category, amount, note, remark).apply {
        this.id = id
    }

    @Test
    fun `aggregate excludes transfers and overtime from normal income and merges small pie slices`() {
        val period = LocalDate.of(2026, 4, 15)
        val txs = listOf(
            tx(1, LocalDate.of(2026, 4, 1), 9, 0, "餐饮", 960.0, remark = "04-01 09:00 麦当劳"),
            tx(2, LocalDate.of(2026, 4, 2), 13, 0, "零食", 40.0, remark = "04-02 13:00 麦当劳"),
            tx(3, LocalDate.of(2026, 4, 3), 18, 2, "资产互转", 500.0, note = "微信 -> 支付宝"),
            tx(4, LocalDate.of(2026, 4, 4), 20, 1, "工资", 8000.0),
            tx(5, LocalDate.of(2026, 4, 5), 21, 1, "加班", 300.0, note = "时长: 3.0 小时")
        )
        val prevTxs = listOf(
            tx(10, LocalDate.of(2026, 3, 10), 12, 0, "餐饮", 500.0)
        )

        val snap = StatsAggregator.aggregate(
            mode = 1,
            periodDate = period,
            transactions = txs,
            prevTransactions = prevTxs,
            hideOvertime = false,
            monthlyBaseSalary = 5000f,
            today = LocalDate.of(2026, 4, 20),
            zone = zone
        )

        assertEquals(1000.0, snap.totalExpense, 0.001)
        assertEquals(8000.0, snap.totalIncome, 0.001)
        assertNotNull(snap.overview)
        assertEquals(100.0, snap.overview!!.expenseMomPct ?: 0.0, 0.001)

        // 零食 40 / 1000 = 4% < 5% -> merged into 其他
        assertEquals(2, snap.expensePieSlices.size)
        assertTrue(snap.expensePieSlices.any { it.label == "其他" && it.isOther })

        // Frequent places strips timestamp
        assertEquals(1, snap.frequentPlaces.size)
        assertEquals("麦当劳", snap.frequentPlaces[0].name)
        assertEquals(2, snap.frequentPlaces[0].visits)

        // Overtime parsed & added to base salary
        assertNotNull(snap.overtime)
        assertEquals(3.0, snap.overtime!!.totalHours, 0.001)
        assertEquals(0.0, snap.overtime!!.weekdayHours, 0.001)
        assertEquals(3.0, snap.overtime!!.holidayHours, 0.001) // 2026-04-05 is Sunday
        assertEquals(5300.0, snap.overtime!!.estimatedMonthlySalary ?: 0.0, 0.001)
    }

    @Test
    fun `aggregate hides overtime when hideOvertime is true`() {
        val period = LocalDate.of(2026, 4, 15)
        val txs = listOf(
            tx(1, LocalDate.of(2026, 4, 6), 20, 1, "加班", 200.0, note = "时长: 2.0 小时")
        )
        val snap = StatsAggregator.aggregate(
            mode = 1,
            periodDate = period,
            transactions = txs,
            prevTransactions = null,
            hideOvertime = true,
            monthlyBaseSalary = 5000f,
            today = LocalDate.of(2026, 4, 20),
            zone = zone
        )
        assertNull(snap.overtime)
    }
}
