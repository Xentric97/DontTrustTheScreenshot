package ng.verifier.engine

/** The three results the application can give (Chapter Three, Section 3.6.5). There is no "safe" result. */
enum class Verdict { CONSISTENT, INCONSISTENT, UNABLE }

/** What a single check found. NOT_RUN means the check could not be applied, which is never counted as a failure. */
enum class Outcome { PASS, FAIL, NOT_RUN }

/** The four families of checks named in Chapters One to Three. */
enum class Family { MERCHANT_CONTEXT, PROVIDER_RULE, LAYOUT_FINGERPRINT, ALERT_TEXT }

/** One line of recognised text with its position (any unit) and confidence from 0 to 1. */
data class TextBlock(
    val text: String,
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float,
    val confidence: Float
) {
    val centreX: Float get() = (left + right) / 2f
    val centreY: Float get() = (top + bottom) / 2f
}

/** Everything the engine knows about the item: recognised lines, or the text of a credit alert. */
data class OcrDocument(
    val blocks: List<TextBlock>,
    val isAlertText: Boolean = false
) {
    val fullText: String get() = blocks.joinToString("\n") { it.text }

    companion object {
        fun fromAlertText(text: String): OcrDocument =
            OcrDocument(listOf(TextBlock(text, 0f, 0f, 1f, 1f, 1f)), true)
    }
}

/** What the merchant chose to enter about the sale. Both fields are optional. */
data class SaleContext(
    val expectedAmountKobo: Long? = null,
    val expectedRecipient: String? = null
)

/** A date and time as read from the item or from the phone clock. No time zone: both are local time. */
data class DateTimeParts(
    val year: Int,
    val month: Int,
    val day: Int,
    val hour: Int,
    val minute: Int,
    val second: Int = 0
) {
    fun epochSeconds(): Long {
        val days = daysFromCivil(year, month, day)
        return days * 86400L + hour * 3600L + minute * 60L + second
    }

    private fun daysFromCivil(y0: Int, m: Int, d: Int): Long {
        val y = if (m <= 2) y0 - 1 else y0
        val era = (if (y >= 0) y else y - 399) / 400
        val yoe = y - era * 400
        val mp = if (m > 2) m - 3 else m + 9
        val doy = (153 * mp + 2) / 5 + d - 1
        val doe = yoe * 365 + yoe / 4 - yoe / 100 + doy
        return era.toLong() * 146097L + doe - 719468L
    }
}

/** Decision parameters. The values here are starting points and are fixed on the development partition (Section 3.6.5). */
data class Parameters(
    val confidenceCutoff: Float = 0.60f,
    val minReadFraction: Float = 0.60f,
    val minBlocksForLabelChecks: Int = 5,
    val softFailLimit: Int = 2,
    val minChecksRun: Int = 3,
    val futureToleranceMinutes: Int = 5,
    val maxAgeMinutes: Int = 180,
    val anchorTolerance: Float = 0.08f,
    val minAnchorsFound: Int = 3,
    val maxAnchorMissFraction: Float = 0.25f,
    val recipientMatchFraction: Float = 0.5f
)

data class CheckResult(
    val id: String,
    val family: Family,
    val hard: Boolean,
    val outcome: Outcome,
    /** Short note for the team and for Chapter Four. */
    val detail: String,
    /** One plain sentence for the merchant, used when the check fails. */
    val plain: String
)

data class VerificationResult(
    val verdict: Verdict,
    val providerName: String?,
    val checks: List<CheckResult>,
    /** One plain sentence naming what looked wrong or why the item could not be checked. */
    val reason: String,
    val ruleSetVersion: String,
    val ruleSetDate: String,
    val readFraction: Float,
    val engineMillis: Long = 0L
)
