package ng.verifier.engine

import ng.verifier.engine.TestFixtures.NOW
import ng.verifier.engine.TestFixtures.doc
import ng.verifier.engine.TestFixtures.goodLines
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class VerifierEngineTest {

    private val rules = RuleParser.parse(TestFixtures.RULES_TEXT)
    private val engine = VerifierEngine(rules)
    private val context = SaleContext(1_500_000L, "Adamu Garba")

    private fun check(r: VerificationResult, id: String): CheckResult = r.checks.first { it.id == id }

    @Test
    fun goodItemWithMatchingSaleIsConsistent() {
        val r = engine.verify(doc(*goodLines()), context, NOW)
        assertEquals(Verdict.CONSISTENT, r.verdict)
        assertEquals("ExamplePay", r.providerName)
        assertEquals("0.0.1-test", r.ruleSetVersion)
        assertTrue(r.checks.none { it.outcome == Outcome.FAIL })
    }

    @Test
    fun goodItemWithoutAnySaleDetailsIsStillCheckedOnItsOwn() {
        val r = engine.verify(doc(*goodLines()), SaleContext(), NOW)
        assertEquals(Verdict.CONSISTENT, r.verdict)
        assertEquals(Outcome.NOT_RUN, check(r, "context.amount").outcome)
    }

    @Test
    fun differentAmountIsInconsistent() {
        val r = engine.verify(doc(*goodLines(amount = "₦5,000.00")), context, NOW)
        assertEquals(Verdict.INCONSISTENT, r.verdict)
        assertEquals(Outcome.FAIL, check(r, "context.amount").outcome)
        assertTrue(r.reason.contains("amount"))
    }

    @Test
    fun timeInTheFutureIsInconsistent() {
        val r = engine.verify(doc(*goodLines(time = "Dec 4th, 2026 16:45:00")), context, NOW)
        assertEquals(Verdict.INCONSISTENT, r.verdict)
        assertEquals(Outcome.FAIL, check(r, "context.time.future").outcome)
    }

    @Test
    fun oldTimeIsOnlyOneSoftFailure() {
        val r = engine.verify(doc(*goodLines(time = "Dec 3rd, 2026 09:00:00")), context, NOW)
        assertEquals(Outcome.FAIL, check(r, "context.time.age").outcome)
        assertEquals(Verdict.CONSISTENT, r.verdict)
    }

    @Test
    fun oldTimeAndMissingLabelsTogetherReachTheSoftLimit() {
        val lines = arrayOf(
            "ExamplePay", "Transaction Details", "Successful", "Recipient ADAMU GARBA",
            "Amount ₦15,000.00", "Date Dec 3rd, 2026 09:00:00", "Filler line one", "Filler line two"
        )
        val r = engine.verify(doc(*lines), context, NOW)
        assertEquals(Verdict.INCONSISTENT, r.verdict)
        assertTrue(r.checks.count { it.outcome == Outcome.FAIL && !it.hard } >= 2)
    }

    @Test
    fun pendingStatusIsInconsistent() {
        val lines = goodLines().map { if (it == "Successful") "Pending" else it }.toTypedArray()
        val r = engine.verify(doc(*lines), context, NOW)
        assertEquals(Verdict.INCONSISTENT, r.verdict)
        assertEquals(Outcome.FAIL, check(r, "rule.status.bad").outcome)
    }

    @Test
    fun wrongThousandsGroupingIsInconsistent() {
        val r = engine.verify(doc(*goodLines(amount = "₦1,50,000.00")), SaleContext(), NOW)
        assertEquals(Verdict.INCONSISTENT, r.verdict)
        assertEquals(Outcome.FAIL, check(r, "rule.amount.format").outcome)
    }

    @Test
    fun missingRequiredLabelIsInconsistent() {
        val lines = goodLines().filter { !it.startsWith("Recipient") }.toTypedArray()
        val r = engine.verify(doc(*lines), SaleContext(), NOW)
        assertEquals(Verdict.INCONSISTENT, r.verdict)
        assertEquals(Outcome.FAIL, check(r, "rule.labels.hard").outcome)
    }

    @Test
    fun missingLabelsAreNotHeldAgainstAnItemThatWasBarelyRead() {
        val lines = arrayOf("ExamplePay", "Successful", "Amount ₦15,000.00")
        val r = engine.verify(doc(*lines), SaleContext(), NOW)
        assertEquals(Outcome.NOT_RUN, check(r, "rule.labels.hard").outcome)
        assertNotEquals(Verdict.INCONSISTENT, r.verdict)
    }

    @Test
    fun badReferenceIsASoftFailureForThisProvider() {
        val lines = goodLines().map { if (it.startsWith("Reference")) "Reference 12AB" else it }.toTypedArray()
        val r = engine.verify(doc(*lines), context, NOW)
        assertEquals(Outcome.FAIL, check(r, "rule.reference").outcome)
        assertEquals(Verdict.CONSISTENT, r.verdict)
    }

    @Test
    fun unknownProviderIsUnableToCheck() {
        val lines = goodLines().map { if (it == "ExamplePay") "SomethingElse" else it }.toTypedArray()
        val r = engine.verify(doc(*lines), context, NOW)
        assertEquals(Verdict.UNABLE, r.verdict)
        assertTrue(r.checks.isEmpty())
    }

    @Test
    fun lowConfidenceTextIsUnableToCheck() {
        val r = engine.verify(doc(*goodLines(), confidence = 0.3f), context, NOW)
        assertEquals(Verdict.UNABLE, r.verdict)
    }

    @Test
    fun tooFewChecksIsUnableToCheck() {
        val lines = arrayOf("ExamplePay logo", "hello world again")
        val r = engine.verify(doc(*lines), SaleContext(), NOW)
        assertEquals(Verdict.UNABLE, r.verdict)
    }

    @Test
    fun anAmbiguousProviderIsUnableToCheck() {
        val lines = arrayOf("ExamplePay and OtherPay", "Successful transfer done", "Amount ₦1,000.00")
        val r = engine.verify(doc(*lines), SaleContext(), NOW)
        assertEquals(Verdict.UNABLE, r.verdict)
    }

    @Test
    fun layoutAnchorsInPlacePass() {
        val blocks = listOf(
            TextBlock("ExamplePay", 0.30f, 0.00f, 0.70f, 0.04f, 0.95f),
            TextBlock("Transaction Details", 0.30f, 0.05f, 0.70f, 0.10f, 0.95f),
            TextBlock("Successful", 0.30f, 0.12f, 0.70f, 0.16f, 0.95f),
            TextBlock("Recipient ADAMU GARBA", 0.05f, 0.30f, 0.55f, 0.35f, 0.95f),
            TextBlock("Amount ₦15,000.00", 0.05f, 0.40f, 0.55f, 0.45f, 0.95f),
            TextBlock("Reference 20261204142510", 0.05f, 0.70f, 0.55f, 0.75f, 0.95f),
            TextBlock("Date Dec 4th, 2026 14:25:10", 0.05f, 0.90f, 0.55f, 0.95f, 0.95f)
        )
        val r = engine.verify(OcrDocument(blocks), context, NOW)
        assertEquals(Outcome.PASS, check(r, "layout.anchors").outcome)
        assertEquals(Verdict.CONSISTENT, r.verdict)
    }

    @Test
    fun layoutAnchorsOutOfPlaceFailSoftly() {
        val blocks = listOf(
            TextBlock("ExamplePay", 0.30f, 0.00f, 0.70f, 0.04f, 0.95f),
            TextBlock("Reference 20261204142510", 0.05f, 0.05f, 0.55f, 0.10f, 0.95f),
            TextBlock("Successful", 0.30f, 0.12f, 0.70f, 0.16f, 0.95f),
            TextBlock("Recipient ADAMU GARBA", 0.05f, 0.90f, 0.55f, 0.95f, 0.95f),
            TextBlock("Amount ₦15,000.00", 0.05f, 0.40f, 0.55f, 0.45f, 0.95f),
            TextBlock("Transaction Details", 0.30f, 0.70f, 0.70f, 0.75f, 0.95f),
            TextBlock("Date Dec 4th, 2026 14:25:10", 0.05f, 0.30f, 0.55f, 0.35f, 0.95f)
        )
        val r = engine.verify(OcrDocument(blocks), context, NOW)
        assertEquals(Outcome.FAIL, check(r, "layout.anchors").outcome)
        assertEquals(false, check(r, "layout.anchors").hard)
    }

    @Test
    fun alertTextIsChecked() {
        val good = OcrDocument.fromAlertText("ExamplePay Credit Alert: Amt: NGN 15,000.00 from IBRAHIM MUSA. Successful")
        val r = engine.verify(good, SaleContext(1_500_000L, null), NOW)
        assertEquals(Outcome.PASS, check(r, "alert.required").outcome)
        assertEquals(Outcome.PASS, check(r, "alert.pattern").outcome)
        assertEquals(Verdict.CONSISTENT, r.verdict)
        assertTrue(r.checks.none { it.id.startsWith("layout") })
    }

    @Test
    fun alertWithWrongAmountIsInconsistent() {
        val alert = OcrDocument.fromAlertText("ExamplePay Credit Alert: Amt: NGN 5,000.00 from IBRAHIM MUSA. Successful")
        val r = engine.verify(alert, SaleContext(1_500_000L, null), NOW)
        assertEquals(Verdict.INCONSISTENT, r.verdict)
    }

    @Test
    fun switchedOffProvidersAreNeverUsed() {
        val off = RuleParser.parse(TestFixtures.RULES_TEXT.replace("id = examplepay", "id = examplepay\n        enabled = false"))
        val r = VerifierEngine(off).verify(doc(*goodLines()), context, NOW)
        assertEquals(Verdict.UNABLE, r.verdict)
    }

    @Test
    fun noResultEverClaimsSafety() {
        val all = listOf(
            engine.verify(doc(*goodLines()), context, NOW),
            engine.verify(doc(*goodLines(amount = "₦1,000.00")), context, NOW),
            engine.verify(doc("nothing useful here at all"), context, NOW)
        )
        for (r in all) {
            assertTrue(r.verdict in listOf(Verdict.CONSISTENT, Verdict.INCONSISTENT, Verdict.UNABLE))
            assertTrue(!r.reason.lowercase().contains("safe"))
        }
    }
}
