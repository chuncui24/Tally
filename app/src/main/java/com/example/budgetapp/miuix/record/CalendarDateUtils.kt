package com.example.budgetapp.miuix.record

import com.example.budgetapp.database.RenewalItem
import com.nlf.calendar.Solar
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import java.util.concurrent.ConcurrentHashMap

internal object CalendarDateUtils {
    private val lunarCache = ConcurrentHashMap<LocalDate, String>()

    fun getLunarText(date: LocalDate): String {
        lunarCache[date]?.let { return it }
        var netText = ""
        try {
            val solar = Solar.fromYmd(date.year, date.monthValue, date.dayOfMonth)
            val lunar = solar.lunar
            var festival = ""
            if (!lunar.festivals.isNullOrEmpty()) {
                festival = lunar.festivals[0]
            } else if (!solar.festivals.isNullOrEmpty()) {
                festival = solar.festivals[0]
            } else if (!lunar.jieQi.isNullOrEmpty()) {
                festival = lunar.jieQi
            }
            netText = when {
                festival.isNotEmpty() -> festival
                lunar.day == 1 -> "${lunar.monthInChinese}月"
                else -> lunar.dayInChinese
            }
            if (netText.length > 3) {
                netText = netText.substring(0, 3) + "..."
            }
        } catch (_: Exception) {
        }
        lunarCache[date] = netText
        return netText
    }

    fun isRenewalDate(item: RenewalItem, targetDate: LocalDate): Boolean {
        return when (item.period) {
            "Month" -> targetDate.dayOfMonth == item.day
            "Year" -> targetDate.monthValue == item.month && targetDate.dayOfMonth == item.day
            "Custom" -> {
                val startYear = if (item.year > 2000) item.year else targetDate.year
                val startDate = try {
                    LocalDate.of(startYear, item.month, item.day)
                } catch (_: Exception) {
                    return false
                }
                if (targetDate.isBefore(startDate)) return false
                val value = if (item.durationValue > 0) item.durationValue else 1
                when (item.durationUnit) {
                    "Day" -> ChronoUnit.DAYS.between(startDate, targetDate) % value == 0L
                    "Week" -> ChronoUnit.DAYS.between(startDate, targetDate) % (7L * value) == 0L
                    "Month" -> {
                        val diffMonths = (targetDate.year - startDate.year) * 12 +
                            (targetDate.monthValue - startDate.monthValue)
                        diffMonths >= 0 && diffMonths % value == 0 && startDate.plusMonths(diffMonths.toLong()) == targetDate
                    }
                    "Year" -> {
                        val diffYears = targetDate.year - startDate.year
                        diffYears >= 0 && diffYears % value == 0 && startDate.plusYears(diffYears.toLong()) == targetDate
                    }
                    else -> false
                }
            }
            else -> false
        }
    }
}
