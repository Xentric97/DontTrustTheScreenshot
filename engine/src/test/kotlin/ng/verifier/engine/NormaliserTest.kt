package ng.verifier.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NormaliserTest {

    @Test
    fun readsAmountWithNairaSign() {
        val a = Normaliser.findAmounts("Amount ₦15,000.00 paid")
        assertEquals(1, a.size)
        assertEquals(1_500_000L, a[0].kobo)
        assertTrue(a[0].groupingValid)
    }

    @Test
    fun readsAmountWithNgnAndN() {
        assertEquals(150_000L, Normaliser.findAmounts("NGN 1,500").first().kobo)
        assertEquals(150_000L, Normaliser.findAmounts("sent N1,500 today").first().kobo)
    }

    @Test
    fun repairsLookAlikeCharactersInsideNumbers() {
        assertEquals(150_000L, Normaliser.findAmounts("N1,5OO").first().kobo)
        assertEquals("1,500", Normaliser.repairDigits("1,5OO"))
    }

    @Test
    fun leavesWordsAlone() {
        assertEquals("Transfer Complete", Normaliser.repairDigits("Transfer Complete"))
        assertEquals("NOTE", Normaliser.repairDigits("NOTE"))
    }

    @Test
    fun doesNotTreatWordsStartingWithNAsAmounts() {
        assertTrue(Normaliser.findAmounts("Narration 1234").isEmpty())
        assertTrue(Normaliser.findAmounts("NO 12").isEmpty())
    }

    @Test
    fun flagsWrongThousandsGrouping() {
        assertFalse(Normaliser.findAmounts("N1,50,000.00").first().groupingValid)
        assertFalse(Normaliser.findAmounts("N1,5000").first().groupingValid)
        assertTrue(Normaliser.findAmounts("N150000").first().groupingValid)
    }

    @Test
    fun handlesKoboDigits() {
        assertEquals(1_550L, Normaliser.findAmounts("N15.5").first().kobo)
        assertEquals(1_505L, Normaliser.findAmounts("N15.05").first().kobo)
    }

    @Test
    fun fuzzyPhraseMatching() {
        assertTrue(Normaliser.containsFuzzy("Tran5action Details", "Transaction Details"))
        assertTrue(Normaliser.containsFuzzy("RECIPIENT: ADAMU", "recipient"))
        assertFalse(Normaliser.containsFuzzy("Sender only", "recipient"))
    }

    @Test
    fun nameMatching() {
        assertEquals(1f, Normaliser.nameMatchFraction("Adamu Garba", "RECIPIENT ADAMU GARBA"), 0.001f)
        assertEquals(1f, Normaliser.nameMatchFraction("Adamu Garba", "ADAMO GARBA"), 0.001f)
        assertEquals(0f, Normaliser.nameMatchFraction("Adamu Garba", "IBRAHIM MUSA"), 0.001f)
        assertEquals(0.5f, Normaliser.nameMatchFraction("Adamu Garba", "GARBA S."), 0.001f)
    }

    @Test
    fun editDistanceBasics() {
        assertEquals(0, Normaliser.editDistance("abc", "abc"))
        assertEquals(1, Normaliser.editDistance("abc", "abd"))
        assertEquals(3, Normaliser.editDistance("", "abc"))
        assertEquals(1, Normaliser.editDistance("kitten", "sitten"))
    }
}
