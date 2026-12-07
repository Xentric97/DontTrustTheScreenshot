package ng.verifier.app

import androidx.compose.ui.graphics.Color
import ng.verifier.engine.VerificationResult
import ng.verifier.engine.Verdict

/** The words and colours shown for each result (Chapter Three, Table 3.7). No result ever says "safe". */
data class ResultWording(
    val headline: String,
    val body: String,
    val prompt: String,
    val symbol: String,
    val accent: Color,
    val background: Color
)

object Wording {

    private val BLUE_GREY = Color(0xFF455A64)
    private val BLUE_GREY_LIGHT = Color(0xFFECEFF1)
    private val RED = Color(0xFFB71C1C)
    private val RED_LIGHT = Color(0xFFFFEBEE)
    private val AMBER = Color(0xFFE65100)
    private val AMBER_LIGHT = Color(0xFFFFF3E0)

    fun forResult(result: VerificationResult, isAlert: Boolean): ResultWording {
        val who = result.providerName ?: "payment"
        val thing = if (isAlert) "message" else "screen"
        return when (result.verdict) {
            Verdict.CONSISTENT -> ResultWording(
                headline = "This looks like a genuine $who $thing.",
                body = "This does not mean the money has arrived.",
                prompt = "Check your own account before you release goods or cash.",
                symbol = "i",
                accent = BLUE_GREY,
                background = BLUE_GREY_LIGHT
            )
            Verdict.INCONSISTENT -> ResultWording(
                headline = "This does not look like a genuine $who $thing.",
                body = result.reason,
                prompt = "Do not release goods or cash. Check your own account.",
                symbol = "!",
                accent = RED,
                background = RED_LIGHT
            )
            Verdict.UNABLE -> ResultWording(
                headline = "The application could not check this item.",
                body = result.reason,
                prompt = "Check your own account before you release goods or cash.",
                symbol = "?",
                accent = AMBER,
                background = AMBER_LIGHT
            )
        }
    }
}
