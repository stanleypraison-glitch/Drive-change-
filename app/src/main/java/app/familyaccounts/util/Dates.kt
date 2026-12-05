package app.familyaccounts.util

import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.util.Locale

object Dates {
    private val monthFmt = DateTimeFormatter.ofPattern("MMMM yyyy", Locale.ENGLISH)
    private val dayFmt = DateTimeFormatter.ofPattern("EEE, d MMM", Locale.ENGLISH)
    private val dayYearFmt = DateTimeFormatter.ofPattern("EEE, d MMM yyyy", Locale.ENGLISH)
    private val shortFmt = DateTimeFormatter.ofPattern("d MMM yyyy", Locale.ENGLISH)

    fun monthLabel(month: YearMonth): String = month.format(monthFmt)

    /** First and last day of the month as yyyy-MM-dd, for range queries. */
    fun range(month: YearMonth): Pair<String, String> = month.atDay(1).toString() to month.atEndOfMonth().toString()

    fun dayLabel(date: LocalDate): String {
        val today = LocalDate.now()
        return when (date) {
            today -> "Today"
            today.minusDays(1) -> "Yesterday"
            else -> if (date.year == today.year) date.format(dayFmt) else date.format(dayYearFmt)
        }
    }

    fun short(date: LocalDate): String = date.format(shortFmt)

    fun parse(text: String): LocalDate = LocalDate.parse(text)
}
