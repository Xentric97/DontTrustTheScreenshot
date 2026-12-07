package ng.verifier.engine

/**
 * Fixtures for the unit tests. "ExamplePay" is an invented provider used only to test the engine.
 * Nothing here imitates a real provider's screen, and the documents are lists of text lines, not images.
 */
object TestFixtures {

    val RULES_TEXT = """
        # test rules for an invented provider
        rules_version = 0.0.1-test
        rules_date = 2026-12-04

        [provider]
        id = examplepay
        name = ExamplePay
        identify = examplepay, example pay
        identify_min = 1
        status_words = successful, completed
        bad_status_words = pending, failed, reversed
        labels_hard = transaction details, recipient
        labels_soft = amount, date, reference, sender
        reference_label = Reference
        reference_regex = ^[0-9]{10,16}${'$'}
        reference_hard = false
        anchor = Transaction Details | 0.1 0.9 0.0 0.2
        anchor = Recipient | 0.0 0.6 0.25 0.5
        anchor = Reference | 0.0 0.6 0.6 0.95
        alert_required = credit
        alert_regex = amt[: ]+ngn

        [provider]
        id = otherpay
        name = OtherPay
        identify = otherpay
        status_words = done
    """.trimIndent()

    val NOW = DateTimeParts(2026, 12, 4, 14, 30, 0)

    /** A document whose lines sit in a tidy column; each line has the given confidence. */
    fun doc(vararg lines: String, confidence: Float = 0.95f): OcrDocument {
        val blocks = lines.mapIndexed { i, t ->
            TextBlock(t, 0.1f, i * 0.05f, 0.9f, i * 0.05f + 0.04f, confidence)
        }
        return OcrDocument(blocks)
    }

    /** Lines of a well-formed ExamplePay-style confirmation. */
    fun goodLines(amount: String = "₦15,000.00", time: String = "Dec 4th, 2026 14:25:10"): Array<String> = arrayOf(
        "ExamplePay",
        "Transaction Details",
        "Successful",
        "Amount $amount",
        "Recipient ADAMU GARBA",
        "Sender IBRAHIM MUSA",
        "Date $time",
        "Reference 20261204142510"
    )
}
