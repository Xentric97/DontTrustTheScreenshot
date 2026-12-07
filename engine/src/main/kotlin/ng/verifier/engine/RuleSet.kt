package ng.verifier.engine

/** Where a labelled element is expected to sit, as fractions of the box that surrounds all recognised text. */
data class Anchor(
    val label: String,
    val xMin: Float,
    val xMax: Float,
    val yMin: Float,
    val yMax: Float
)

/**
 * Text-size fingerprint: how tall the line with [top] is compared with the line with [bottom], as a ratio.
 * [top] may be "@amount", meaning the first line that holds an amount. A genuine screen keeps this ratio
 * whatever the phone, because the size of the amount and of a label are set together by the provider.
 */
data class SizeRatio(
    val top: String,
    val bottom: String,
    val min: Float,
    val max: Float
)

/** Everything the engine knows about one provider. It is read from a rule file, never written into the code. */
data class ProviderRules(
    val id: String,
    val name: String,
    /** Rules are only used when this is true. New providers start switched off until their rules are written and tested. */
    val enabled: Boolean,
    /** Words that identify the provider on its screens. */
    val identify: List<String>,
    val identifyMin: Int,
    /** Wording that a completed transfer shows. */
    val statusWords: List<String>,
    /** Wording that shows the transfer is not complete, such as pending or failed. */
    val badStatusWords: List<String>,
    /** Labels whose absence is rare in genuine items. */
    val labelsHard: List<String>,
    /** Labels whose absence is occasionally seen in genuine items. */
    val labelsSoft: List<String>,
    val referenceLabel: String?,
    val referenceRegex: String?,
    val referenceHard: Boolean,
    val anchors: List<Anchor>,
    val alertRequired: List<String>,
    val alertRegex: String?,
    val sizeRatios: List<SizeRatio> = emptyList(),
    /** Label in front of the 30-digit session number, whose digits 7 to 18 are the date and time (yyMMddHHmmss). */
    val sessionLabel: String? = null,
    /** Allowed gap in minutes: time shown on the screen minus time inside the session number. */
    val sessionMinMinutes: Int = -5,
    val sessionMaxMinutes: Int = 65
)

data class RuleSet(
    val version: String,
    val date: String,
    val providers: List<ProviderRules>
)
