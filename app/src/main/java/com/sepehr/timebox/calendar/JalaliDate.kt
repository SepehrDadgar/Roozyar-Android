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
            "فروردین", "اردیبهشت", "خرداد", "تیر", "مرداد", "شهریور",
            "مهر", "آبان", "آذر", "دی", "بهمن", "اسفند"
        )
        // Index 0 is Saturday (شنبه), matching the Persian week.
        private val weekdayNames = listOf("شنبه", "یکشنبه", "دوشنبه", "سه\u200cشنبه", "چهارشنبه", "پنجشنبه", "جمعه")
        private val weekdayShortNames = listOf("ش", "ی", "د", "س", "چ", "پ", "ج")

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
        /** One-letter weekday for narrow columns (month grid, 7-day week). */
        fun weekdayShort(index: Int): String = weekdayShortNames[index.coerceIn(0, 6)]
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

    fun monthTitle(): String = "${monthName(month)}${ltrMark()} $year"
    fun format(): String = "$day ${monthName(month)}${ltrMark()} $year"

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

/** In left-to-right layouts this keeps "23 آذر 1405" in reading order. Right-to-left layouts already do, and the mark would swallow the space. */
private fun ltrMark(): String = if (java.util.Locale.getDefault().language == "fa") "" else "\u200E"
