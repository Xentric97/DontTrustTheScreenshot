package ng.verifier.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class DateTimeParserTest {

    private val expected = DateTimeParts(2026, 12, 4, 14, 5, 33)

    @Test
    fun monthNameFirst() {
        assertEquals(expected, DateTimeParser.find("Date Dec 4th, 2026 14:05:33"))
        assertEquals(expected, DateTimeParser.find("December 4, 2026 at 2:05:33 PM"))
    }

    @Test
    fun dayFirstWithMonthName() {
        assertEquals(expected, DateTimeParser.find("4 Dec 2026 14:05:33"))
        assertEquals(expected, DateTimeParser.find("04th December, 2026, 14:05:33"))
    }

    @Test
    fun numericDayFirst() {
        assertEquals(expected, DateTimeParser.find("04/12/2026 14:05:33"))
    }

    @Test
    fun isoStyle() {
        assertEquals(expected, DateTimeParser.find("2026-12-04 14:05:33"))
    }

    @Test
    fun dateAndTimeOnSeparateLines() {
        assertEquals(DateTimeParts(2026, 12, 4, 14, 5, 0), DateTimeParser.find("Dec 4th, 2026\n14:05"))
    }

    @Test
    fun noDateGivesNull() {
        assertNull(DateTimeParser.find("Amount N1,500 Successful"))
        assertNull(DateTimeParser.find("Foo 45th, 2026 99:99"))
    }

    @Test
    fun epochDifferenceIsInSeconds() {
        val a = DateTimeParts(2026, 12, 4, 14, 0, 0)
        val b = DateTimeParts(2026, 12, 4, 14, 30, 0)
        assertEquals(1800L, b.epochSeconds() - a.epochSeconds())
        val c = DateTimeParts(2026, 12, 5, 0, 0, 0)
        assertEquals(86400L, c.epochSeconds() - DateTimeParts(2026, 12, 4, 0, 0, 0).epochSeconds())
        assertNotNull(DateTimeParser.find("1/2/2026 09:00"))
    }
}
