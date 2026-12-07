package ng.verifier.app

import android.app.Application
import android.net.Uri
import android.os.SystemClock
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import ng.verifier.engine.DateTimeParts
import ng.verifier.engine.OcrDocument
import ng.verifier.engine.RuleFormatException
import ng.verifier.engine.RuleSet
import ng.verifier.engine.SaleContext
import ng.verifier.engine.VerificationResult
import ng.verifier.engine.VerifierEngine
import java.util.Calendar

sealed interface UiState {
    object Idle : UiState
    object Working : UiState
    data class Done(
        val result: VerificationResult,
        val isAlert: Boolean,
        val ocrMillis: Long,
        val totalMillis: Long
    ) : UiState
    data class Failed(val message: String) : UiState
}

/**
 * Holds what is on screen. Nothing is written to storage: the picture and the text live in memory only,
 * and the release build writes none of their content to any log.
 */
class VerifyViewModel(application: Application) : AndroidViewModel(application) {

    var state by mutableStateOf<UiState>(UiState.Idle)
        private set

    /** A picture received from the share menu or chosen by the user, waiting to be checked. */
    var pendingUri by mutableStateOf<Uri?>(null)
        private set

    var amountText by mutableStateOf("")
    var recipientText by mutableStateOf("")
    var alertText by mutableStateOf("")

    private val ocr = MlKitOcr()
    private var cachedRules: RuleSet? = null

    val rulesLabel: String
        get() {
            val rules = try {
                loadRules()
            } catch (e: Exception) {
                null
            }
            return if (rules == null) "Rules could not be read" else "Rules ${rules.version}, ${rules.date}"
        }

    private fun loadRules(): RuleSet {
        val existing = cachedRules
        if (existing != null) return existing
        val loaded = RulesLoader.load(getApplication<Application>())
        cachedRules = loaded
        return loaded
    }

    fun receiveSharedImage(uri: Uri) {
        pendingUri = uri
        alertText = ""
        state = UiState.Idle
    }

    fun receiveSharedText(text: String) {
        pendingUri = null
        alertText = text
        state = UiState.Idle
    }

    fun reset() {
        pendingUri = null
        alertText = ""
        state = UiState.Idle
    }

    fun checkImage() {
        val uri = pendingUri ?: return
        execute(isAlert = false) { ocr.read(getApplication<Application>(), uri) }
    }

    fun checkAlert() {
        val text = alertText
        if (text.isBlank()) return
        execute(isAlert = true) { OcrDocument.fromAlertText(text) }
    }

    private fun execute(isAlert: Boolean, read: suspend () -> OcrDocument) {
        viewModelScope.launch {
            state = UiState.Working
            val start = SystemClock.elapsedRealtime()
            try {
                val rules = withContext(Dispatchers.IO) { loadRules() }
                val document = read()
                val afterOcr = SystemClock.elapsedRealtime()
                val context = buildContext()
                val now = nowParts()
                val result = withContext(Dispatchers.Default) {
                    VerifierEngine(rules).verify(document, context, now)
                }
                val end = SystemClock.elapsedRealtime()
                state = UiState.Done(result, isAlert, afterOcr - start, end - start)
            } catch (e: RuleFormatException) {
                state = UiState.Failed("The rule file could not be read. " + (e.message ?: ""))
            } catch (e: Exception) {
                state = UiState.Failed("The picture could not be read. Please share it again.")
            }
        }
    }

    private fun buildContext(): SaleContext {
        val cleaned = amountText.replace(",", "").replace("₦", "").trim()
        val value = cleaned.toDoubleOrNull()
        val kobo = if (value == null || value <= 0.0) null else Math.round(value * 100.0)
        val recipient = recipientText.trim()
        return SaleContext(kobo, if (recipient.isEmpty()) null else recipient)
    }

    private fun nowParts(): DateTimeParts {
        val c = Calendar.getInstance()
        return DateTimeParts(
            c.get(Calendar.YEAR),
            c.get(Calendar.MONTH) + 1,
            c.get(Calendar.DAY_OF_MONTH),
            c.get(Calendar.HOUR_OF_DAY),
            c.get(Calendar.MINUTE),
            c.get(Calendar.SECOND)
        )
    }
}
