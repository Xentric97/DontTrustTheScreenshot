package ng.verifier.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Formats met on real confirmation screens during the first round of data collection (Chapter Four, Section 4.10).
 * The strings below are invented; only the way the date, time and amount are written is taken from real screens.
 */
class RealFormatsTest {

    private val expected = DateTimeParts(2026, 12, 2, 22, 33, 0)

    @Test
    fun timeBeforeDate() {
        assertEquals(expected, DateTimeParser.find("10:33 PM, Dec 02, 2026"))
    }

    @Test
    fun dateThenTimeWithSeconds() {
        assertEquals(DateTimeParts(2026, 12, 5, 3, 23, 13), DateTimeParser.find("Dec 05, 2026 3:23:13 AM"))
    }

    @Test
    fun pipeBetweenDateAndTime() {
        assertEquals(DateTimeParts(2026, 12, 3, 13, 26, 0), DateTimeParser.find("Thursday, December 3rd, 2026 | 1:26 PM"))
        assertEquals(DateTimeParts(2026, 12, 4, 16, 12, 0), DateTimeParser.find("04/12/2026 | 04:12PM"))
    }

    @Test
    fun commaWithoutSpaceBeforeTheYear() {
        assertEquals(DateTimeParts(2023, 3, 22, 15, 8, 0), DateTimeParser.find("Mar 22,2023,15:08"))
    }

    @Test
    fun hashAndPlainFiguresAreAmounts() {
        assertEquals(1260000L, Normaliser.findAmounts("##12,600.00").first().kobo)
        assertEquals(1500000L, Normaliser.findAmounts("DEBIT\n15,000.00").first().kobo)
        assertTrue(Normaliser.findAmounts("Transaction ID 033abc123456").isEmpty())
    }

    @Test
    fun signedAmountsAreStillPreferred() {
        val found = Normaliser.findAmounts("NGN 15,000.00 and a balance of 2,000.00")
        assertEquals(1, found.size)
        assertEquals(1500000L, found.first().kobo)
    }
}
