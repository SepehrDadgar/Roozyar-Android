package com.sepehr.timebox.calendar

import android.icu.util.Calendar
import android.icu.util.ULocale
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/** Jalali date backed by Android ICU's Persian calendar implementation. */
data class JalaliDate(val year: Int, val month: Int, val day: Int) {
    companion object {
        private val locale = ULocale("en_US@calendar=persian")
        private val monthNames = listOf(
            "Farvardin", "Ordibehesht", "Khordad", "Tir", "Mordad", "Shahrivar",
            "Mehr", "Aban", "Azar", "Dey", "Bahman", "Esfand"
        )
        private val weekdayNames = listOf("Sat", "Sun", "Mon", "Tue", "Wed", "Thu", "Fri")

        fun from(date: LocalDate, zone: ZoneId = ZoneId.systemDefault()): JalaliDate {
            val calendar = Calendar.getInstance(locale)
            calendar.timeInMillis = date.atStartOfDay(zone).toInstant().toEpochMilli()
            return JalaliDate(
                calendar.get(Calendar.YEAR),
                calendar.get(Calendar.MONTH) + 1,
                calendar.get(Calendar.DAY_OF_MONTH)
            )
        }

        fun today(): JalaliDate = from(LocalDate.now())
        fun monthName(month: Int): String = monthNames[(month - 1).coerceIn(0, 11)]
        fun weekdayName(index: Int): String = weekdayNames[index.coerceIn(0, 6)]
    }

    fun toLocalDate(zone: ZoneId = ZoneId.systemDefault()): LocalDate {
        val calendar = Calendar.getInstance(locale)
        calendar.clear()
        calendar.set(Calendar.YEAR, year)
        calendar.set(Calendar.MONTH, month - 1)
        calendar.set(Calendar.DAY_OF_MONTH, day)
        calendar.set(Calendar.HOUR_OF_DAY, 12)
        calendar.set(Calendar.MINUTE, 0)
        calendar.set(Calendar.SECOND, 0)
        return Instant.ofEpochMilli(calendar.timeInMillis).atZone(zone).toLocalDate()
    }

    fun monthLength(): Int {
        val calendar = Calendar.getInstance(locale)
        calendar.clear()
        calendar.set(Calendar.YEAR, year)
        calendar.set(Calendar.MONTH, month - 1)
        calendar.set(Calendar.DAY_OF_MONTH, 1)
        return calendar.getActualMaximum(Calendar.DAY_OF_MONTH)
    }

    fun monthTitle(): String = "${monthName(month)} $year"
    fun format(): String = "$day ${monthName(month)} $year"

    fun plusMonths(amount: Int): JalaliDate {
        val total = year.toLong() * 12L + (month - 1) + amount
        val newYear = Math.floorDiv(total, 12L).toInt()
        val newMonth = Math.floorMod(total, 12L).toInt() + 1
        val candidate = JalaliDate(newYear, newMonth, 1)
        return candidate.copy(day = day.coerceAtMost(candidate.monthLength()))
    }

    fun plusDays(amount: Long): JalaliDate = from(toLocalDate().plusDays(amount))
}

fun LocalDate.toJalaliEpochDay(): Long = toEpochDay()
fun Long.toLocalDateFromEpochDay(): LocalDate = LocalDate.ofEpochDay(this)

/** Index 0 is Saturday, matching the Persian calendar week. */
fun LocalDate.saturdayBasedDayIndex(): Int = (dayOfWeek.value + 1) % 7
