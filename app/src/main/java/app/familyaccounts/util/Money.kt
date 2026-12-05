package app.familyaccounts.util

import java.math.BigDecimal
import java.math.RoundingMode

/** Amounts are stored as whole paise (Long) so sums never drift. */
object Money {
    /** 1234550 -> "₹12,345.50"; 1500000 -> "₹15,000"; 12345600 -> "₹1,23,456" (Indian grouping). */
    fun format(minor: Long, signed: Boolean = false): String {
        val abs = kotlin.math.abs(minor)
        val rupees = groupIndian((abs / 100).toString())
        val paise = abs % 100
        val text = "₹" + rupees + if (paise != 0L) "." + paise.toString().padStart(2, '0') else ""
        return when {
            minor < 0 -> "−$text"
            signed && minor > 0 -> "+$text"
            else -> text
        }
    }

    /** "12345678" -> "1,23,45,678": the last three digits, then pairs. */
    private fun groupIndian(digits: String): String {
        if (digits.length <= 3) return digits
        val head = digits.dropLast(3)
        val pairs = head.reversed().chunked(2).joinToString(",").reversed()
        return pairs + "," + digits.takeLast(3)
    }

    /** "1,250.5" -> 125050. Null when empty, negative, not a number, or more than 2 decimals. */
    fun parse(text: String): Long? {
        val clean = text.replace(",", "").replace("₹", "").trim()
        if (clean.isEmpty()) return null
        val value = clean.toBigDecimalOrNull() ?: return null
        if (value.signum() < 0 || value.scale() > 2) return null
        return runCatching { value.movePointRight(2).setScale(0, RoundingMode.UNNECESSARY).longValueExact() }
            .getOrNull()
            ?.takeIf { it <= 99_999_999_999_99L }
    }

    /** 125050 -> "1250.50", for putting an amount back into a text field. */
    fun toInput(minor: Long): String =
        if (minor % 100 == 0L) (minor / 100).toString() else BigDecimal.valueOf(minor, 2).toPlainString()
}
