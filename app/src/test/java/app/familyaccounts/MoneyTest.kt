package app.familyaccounts

import app.familyaccounts.util.Money
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class MoneyTest {
    @Test
    fun parsesRupeesIntoPaise() {
        assertEquals(125050L, Money.parse("1250.50"))
        assertEquals(125050L, Money.parse("1,250.5"))
        assertEquals(100L, Money.parse("1"))
        assertEquals(5L, Money.parse("0.05"))
        assertEquals(0L, Money.parse("0"))
    }

    @Test
    fun rejectsBadInput() {
        assertNull(Money.parse(""))
        assertNull(Money.parse("abc"))
        assertNull(Money.parse("-5"))
        assertNull(Money.parse("1.234"))
        assertNull(Money.parse("1.2.3"))
    }

    @Test
    fun formatsWithIndianGrouping() {
        assertEquals("₹1,23,456", Money.format(12345600))
        assertEquals("₹1,250.50", Money.format(125050))
        assertEquals("−₹500", Money.format(-50000))
        assertEquals("+₹500", Money.format(50000, signed = true))
        assertEquals("₹0", Money.format(0))
        assertEquals("₹0.05", Money.format(5))
        assertEquals("₹999", Money.format(99900))
        assertEquals("₹1,000", Money.format(100000))
        assertEquals("₹10,00,000", Money.format(100000000))
        assertEquals("₹1,23,45,678.90", Money.format(1234567890))
    }

    @Test
    fun roundTripsForEditing() {
        assertEquals("1250.50", Money.toInput(125050))
        assertEquals("1250", Money.toInput(125000))
        assertEquals(125050L, Money.parse(Money.toInput(125050)))
    }
}
