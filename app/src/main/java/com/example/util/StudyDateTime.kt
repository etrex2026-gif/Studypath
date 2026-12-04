package com.example.util

import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.GregorianCalendar
import java.util.Locale
import java.util.TimeZone

enum class StudyWeekday(val dayIndexMondayFirst: Int, val shortLabel: String, val displayName: String) {
    MONDAY(0, "Mon", "Monday"),
    TUESDAY(1, "Tue", "Tuesday"),
    WEDNESDAY(2, "Wed", "Wednesday"),
    THURSDAY(3, "Thu", "Thursday"),
    FRIDAY(4, "Fri", "Friday"),
    SATURDAY(5, "Sat", "Saturday"),
    SUNDAY(6, "Sun", "Sunday");

    companion object {
        fun fromString(value: String?): StudyWeekday? =
            entries.firstOrNull { it.name.equals(value?.trim(), ignoreCase = true) }

        fun fromCalendarDayOfWeek(calDay: Int): StudyWeekday = when (calDay) {
            Calendar.MONDAY -> MONDAY
            Calendar.TUESDAY -> TUESDAY
            Calendar.WEDNESDAY -> WEDNESDAY
            Calendar.THURSDAY -> THURSDAY
            Calendar.FRIDAY -> FRIDAY
            Calendar.SATURDAY -> SATURDAY
            Calendar.SUNDAY -> SUNDAY
            else -> MONDAY
        }
    }
}

/**
 * Timezone-neutral calendar date (YYYY-MM-DD) calculated in the device's local timezone.
 * Compatible with Android API 24+ without desugaring dependencies.
 */
data class StudyDate(val year: Int, val month: Int, val day: Int) : Comparable<StudyDate> {
    init {
        require(month in 1..12) { "Invalid month: $month" }
        require(day in 1..daysInMonth(year, month)) { "Invalid day $day for $year-$month" }
    }

    override fun compareTo(other: StudyDate): Int {
        if (year != other.year) return year.compareTo(other.year)
        if (month != other.month) return month.compareTo(other.month)
        return day.compareTo(other.day)
    }

    fun toIsoString(): String = String.format(Locale.US, "%04d-%02d-%02d", year, month, day)

    val weekday: StudyWeekday
        get() {
            val cal = toLocalCalendar(0, 0)
            return StudyWeekday.fromCalendarDayOfWeek(cal.get(Calendar.DAY_OF_WEEK))
        }

    fun plusDays(days: Int): StudyDate {
        val cal = toLocalCalendar(12, 0)
        cal.add(Calendar.DAY_OF_MONTH, days)
        return StudyDate(
            cal.get(Calendar.YEAR),
            cal.get(Calendar.MONTH) + 1,
            cal.get(Calendar.DAY_OF_MONTH),
        )
    }

    /**
     * Exact calendar day difference (other - this) using civil epoch day numbers
     * so DST transitions never introduce off-by-one errors.
     */
    fun daysUntil(other: StudyDate): Long = other.toEpochDay() - this.toEpochDay()

    fun mondayOfWeek(): StudyDate = plusDays(-weekday.dayIndexMondayFirst)

    fun weekDatesMondayToSunday(): List<StudyDate> {
        val mon = mondayOfWeek()
        return (0..6).map { mon.plusDays(it) }
    }

    fun toLocalCalendar(hour: Int, minute: Int): Calendar {
        return GregorianCalendar(TimeZone.getDefault()).apply {
            set(Calendar.YEAR, year)
            set(Calendar.MONTH, month - 1)
            set(Calendar.DAY_OF_MONTH, day)
            set(Calendar.HOUR_OF_DAY, hour)
            set(Calendar.MINUTE, minute)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
    }

    fun formatFriendly(): String {
        val monthName = MONTH_SHORT[month - 1]
        return "${weekday.displayName}, $monthName $day, $year"
    }

    fun formatShort(): String = "${MONTH_SHORT[month - 1]} $day"

    /** Howard Hinnant civil-from-days / days-from-civil epoch day calculation. */
    fun toEpochDay(): Long {
        var y = year.toLong()
        val m = month.toLong()
        val d = day.toLong()
        y -= if (m <= 2) 1 else 0
        val era = (if (y >= 0) y else y - 399) / 400
        val yoe = y - era * 400
        val doy = (153 * (m + (if (m > 2) -3 else 9)) + 2) / 5 + d - 1
        val doe = yoe * 365 + yoe / 4 - yoe / 100 + doy
        return era * 146097 + doe - 719468
    }

    companion object {
        private val MONTH_SHORT = listOf(
            "Jan", "Feb", "Mar", "Apr", "May", "Jun",
            "Jul", "Aug", "Sep", "Oct", "Nov", "Dec"
        )

        fun today(): StudyDate {
            val cal = Calendar.getInstance(TimeZone.getDefault())
            return StudyDate(
                cal.get(Calendar.YEAR),
                cal.get(Calendar.MONTH) + 1,
                cal.get(Calendar.DAY_OF_MONTH),
            )
        }

        fun parseOrNull(iso: String?): StudyDate? {
            if (iso.isNullOrBlank()) return null
            val parts = iso.trim().split('-')
            if (parts.size != 3) return null
            if (parts[0].length != 4 || parts[1].length != 2 || parts[2].length != 2) return null
            val y = parts[0].toIntOrNull() ?: return null
            val m = parts[1].toIntOrNull() ?: return null
            val d = parts[2].toIntOrNull() ?: return null
            return try {
                StudyDate(y, m, d)
            } catch (_: IllegalArgumentException) {
                null
            }
        }

        fun daysInMonth(year: Int, month: Int): Int = when (month) {
            1, 3, 5, 7, 8, 10, 12 -> 31
            4, 6, 9, 11 -> 30
            2 -> if ((year % 4 == 0 && year % 100 != 0) || (year % 400 == 0)) 29 else 28
            else -> 30
        }
    }
}

data class StudyTime(val hour: Int, val minute: Int) : Comparable<StudyTime> {
    init {
        require(hour in 0..23) { "Invalid hour: $hour" }
        require(minute in 0..59) { "Invalid minute: $minute" }
    }

    val totalMinutes: Int get() = hour * 60 + minute

    override fun compareTo(other: StudyTime): Int = totalMinutes.compareTo(other.totalMinutes)

    fun toIsoString(): String = String.format(Locale.US, "%02d:%02d", hour, minute)

    fun format12Hour(): String {
        val period = if (hour < 12) "AM" else "PM"
        val h12 = when {
            hour == 0 -> 12
            hour > 12 -> hour - 12
            else -> hour
        }
        return String.format(Locale.US, "%d:%02d %s", h12, minute, period)
    }

    companion object {
        fun now(): StudyTime {
            val cal = Calendar.getInstance(TimeZone.getDefault())
            return StudyTime(cal.get(Calendar.HOUR_OF_DAY), cal.get(Calendar.MINUTE))
        }

        fun parseOrNull(hhmm: String?): StudyTime? {
            if (hhmm.isNullOrBlank()) return null
            val parts = hhmm.trim().split(':')
            if (parts.size != 2) return null
            val h = parts[0].toIntOrNull() ?: return null
            val m = parts[1].toIntOrNull() ?: return null
            return try {
                StudyTime(h, m)
            } catch (_: IllegalArgumentException) {
                null
            }
        }
    }
}

object StudyClock {
    fun nowIsoUtc(): String {
        val sdf = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US).apply {
            timeZone = TimeZone.getTimeZone("UTC")
        }
        return sdf.format(Date())
    }

    fun backupTimestamp(): String {
        val sdf = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).apply {
            timeZone = TimeZone.getDefault()
        }
        return sdf.format(Date())
    }
}
