package ng.verifier.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The text-size check and the session-number check. TestPay is invented; the numbers are made up. */
class FingerprintChecksTest {

    private val rulesText = """
        rules_version = 0.0.1-test
        rules_date = 2026-12-05
        [provider]
        id = testpay
        name = TestPay
        identify = testpay
        status_words = successful
        size_ratio = @amount | transaction type | 1.5 2.5
        session_time = Session ID | -5 65
    """.trimIndent()

    private val engine = VerifierEngine(RuleParser.parse(rulesText))
    private val now = DateTimeParts(2026, 12, 6, 4, 0, 0)

    private fun block(text: String, top: Float, height: Float, left: Float = 10f, right: Float = 400f) =
        TextBlock(text, left, top, right, top + height, 0.95f)

    private fun screen(amountHeight: Float, dateLine: String = "Dec 05, 2026 3:23:13 AM"): OcrDocument = OcrDocument(
        listOf(
            block("TestPay", 0f, 20f),
            block("NGN 5,000.00", 30f, amountHeight),
            block("Successful", 100f, 20f),
            block(dateLine, 130f, 16f),
            block("Transaction Type", 160f, 20f),
            block("Money Transfer", 190f, 20f)
        )
    )

    private fun check(r: VerificationResult, id: String) = r.checks.first { it.id == id }

    @Test
    fun sizeRatioInRangePasses() {
        val r = engine.verify(screen(40f), SaleContext(500000L), now)
        assertEquals(Outcome.PASS, check(r, "layout.typography").outcome)
    }

    @Test
    fun amountInAnotherSizeFailsSoftly() {
        val r = engine.verify(screen(80f), SaleContext(500000L), now)
        val c = check(r, "layout.typography")
        assertEquals(Outcome.FAIL, c.outcome)
        assertFalse(c.hard)
    }

    @Test
    fun sizeCheckIgnoresPictureSize() {
        val big = OcrDocument(screen(40f).blocks.map { it.copy(left = it.left * 3, right = it.right * 3, top = it.top * 3, bottom = it.bottom * 3) })
        assertEquals(Outcome.PASS, check(engine.verify(big, SaleContext(500000L), now), "layout.typography").outcome)
    }

    @Test
    fun missingLabelMeansNotRun() {
        val doc = OcrDocument(screen(40f).blocks.filter { !it.text.startsWith("Transaction") })
        assertEquals(Outcome.NOT_RUN, check(engine.verify(doc, SaleContext(500000L), now), "layout.typography").outcome)
    }

    private fun withSession(session: String, dateLine: String): OcrDocument {
        val base = screen(40f, dateLine).blocks
        val row = 220f
        return OcrDocument(
            base + listOf(
                TextBlock("Session ID", 10f, row, 120f, row + 20f, 0.95f),
                TextBlock(session.take(15), 200f, row, 400f, row + 20f, 0.95f),
                TextBlock(session.drop(15), 200f, row + 24f, 400f, row + 44f, 0.95f)
            )
        )
    }

    @Test
    fun sessionNumberThatWrapsAndAgreesPasses() {
        val r = engine.verify(withSession("100033261205022318010340228451", "Dec 05, 2026 3:23:13 AM"), SaleContext(500000L), now)
        assertEquals(Outcome.PASS, check(r, "rule.session.time").outcome)
    }

    @Test
    fun editedDateBreaksAgreementHard() {
        val r = engine.verify(withSession("100033261205022318010340228451", "Dec 06, 2026 3:23:13 AM"), SaleContext(500000L), now)
        val c = check(r, "rule.session.time")
        assertEquals(Outcome.FAIL, c.outcome)
        assertTrue(c.hard)
        assertEquals(Verdict.INCONSISTENT, r.verdict)
    }

    @Test
    fun smallGapIsOnlySoft() {
        val r = engine.verify(withSession("100033261205022318010340228451", "Dec 05, 2026 9:23:13 AM"), SaleContext(500000L), now)
        val c = check(r, "rule.session.time")
        assertEquals(Outcome.FAIL, c.outcome)
        assertFalse(c.hard)
    }

    @Test
    fun numberOfAnotherShapeIsNotRun() {
        val r = engine.verify(withSession("TRF2MPT1hp6i2127844378868957", "Dec 05, 2026 3:23:13 AM"), SaleContext(500000L), now)
        assertEquals(Outcome.NOT_RUN, check(r, "rule.session.time").outcome)
    }

    @Test(expected = RuleFormatException::class)
    fun badSizeRatioRuleIsRejected() {
        RuleParser.parse("[provider]\nid = a\nname = A\nsize_ratio = @amount | label | 3 1")
    }

    @Test(expected = RuleFormatException::class)
    fun badSessionRuleIsRejected() {
        RuleParser.parse("[provider]\nid = a\nname = A\nsession_time = Session ID | x y")
    }
}
