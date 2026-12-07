package ng.verifier.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Runs the engine with the rule file that ships in the application (app/src/main/assets/rules/providers.rules).
 * The names, numbers and amounts below are invented. Only the wording and order of the labels follow the layouts
 * seen in the development partition, so that a change to the rule file that breaks a genuine layout is caught.
 */
class ProviderRulesTest {

    private val rules: RuleSet = run {
        val candidates = listOf("../app/src/main/assets/rules/providers.rules", "app/src/main/assets/rules/providers.rules")
        val file = candidates.map { File(it) }.first { it.exists() }
        RuleParser.parse(file.readText())
    }
    private val engine = VerifierEngine(rules)
    private val now = DateTimeParts(2026, 12, 4, 21, 0, 0)

    private fun doc(text: String) = TestFixtures.doc(*text.trimIndent().lines().toTypedArray())

    private val palmLike = """
        PalmPay
        ₦8,200.00
        Successful Transaction
        8:14 PM, Dec 04, 2026
        Recipient:
        ADA OKAFOR STORES
        Moniepoint | 0000000001
        Sender:
        TEST SENDER
        PalmPay | 800 *** 0000
        Transaction Info:
        Transaction Type Money Transfer - Bank account
        Transaction ID 033abcde1234
        Enjoy Seamless and Unlimited Free Transfers to All Banks.
    """

    private val moniLike = """
        Moniepoint
        DEBIT
        ₦8,200.00
        Transaction Type
        TRANSFER
        Transaction Status
        Successful
        Beneficiary
        ADA OKAFOR STORES | 0000000002
        Beneficiary Institution
        Union Bank of Nigeria
        Business Name
        TEST SHOP LTD
        Sender Name
        TEST SHOP LTD
        Transaction Date
        Friday, December 4th, 2026 | 8:14 PM
        Session ID
        000000261204201400000000000000
    """

    @Test
    fun palmLikeScreenIsConsistent() {
        val r = engine.verify(doc(palmLike), SaleContext(820000L), now)
        assertEquals(Verdict.CONSISTENT, r.verdict)
        assertEquals("PalmPay", r.providerName)
    }

    @Test
    fun moniLikeScreenIsConsistent() {
        val r = engine.verify(doc(moniLike), SaleContext(820000L), now)
        assertEquals(Verdict.CONSISTENT, r.verdict)
        assertEquals("Moniepoint", r.providerName)
    }

    @Test
    fun differentAmountIsInconsistent() {
        assertEquals(Verdict.INCONSISTENT, engine.verify(doc(palmLike), SaleContext(920000L), now).verdict)
        assertEquals(Verdict.INCONSISTENT, engine.verify(doc(moniLike), SaleContext(920000L), now).verdict)
    }

    @Test
    fun pendingWordingIsInconsistent() {
        val palm = palmLike.replace("Successful Transaction", "Pending Transaction")
        val moni = moniLike.replace("Successful", "Pending")
        assertEquals(Verdict.INCONSISTENT, engine.verify(doc(palm), SaleContext(820000L), now).verdict)
        assertEquals(Verdict.INCONSISTENT, engine.verify(doc(moni), SaleContext(820000L), now).verdict)
    }

    @Test
    fun timeInTheFutureIsInconsistent() {
        val early = DateTimeParts(2026, 12, 4, 19, 0, 0)
        assertEquals(Verdict.INCONSISTENT, engine.verify(doc(palmLike), SaleContext(820000L), early).verdict)
        assertEquals(Verdict.INCONSISTENT, engine.verify(doc(moniLike), SaleContext(820000L), early).verdict)
    }

    @Test
    fun oneProvidersNameInsideAnotherScreenDoesNotConfuseIdentification() {
        // The PalmPay-like screen contains the word Moniepoint (the receiving bank); the other screen is checked the same way.
        val r = engine.verify(doc(palmLike), SaleContext(820000L), now)
        assertEquals("PalmPay", r.providerName)
    }

    @Test
    fun switchedOffProvidersGiveUnable() {
        val opayLike = "OPay\nTransaction Successful\n₦8,200.00\nDec 4th, 2026 20:14:00\nRecipient ADA OKAFOR\nTransaction No 2612041234567890"
        val r = engine.verify(doc(opayLike), SaleContext(820000L), now)
        assertEquals(Verdict.UNABLE, r.verdict)
    }

    @Test
    fun shippedRulesNameThePlannedProviders() {
        val ids = rules.providers.map { it.id }
        assertTrue(ids.containsAll(listOf("opay", "palmpay", "kuda", "moniepoint")))
        assertTrue(rules.providers.first { it.id == "palmpay" }.enabled)
        assertTrue(rules.providers.first { it.id == "moniepoint" }.enabled)
        assertTrue(!rules.providers.first { it.id == "opay" }.enabled)
        assertTrue(!rules.providers.first { it.id == "kuda" }.enabled)
    }
}
