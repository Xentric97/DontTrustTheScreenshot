package ng.verifier.engine

class RuleFormatException(message: String) : Exception(message)

/**
 * Reads the plain-text rule file. Format:
 *
 *   rules_version = 0.1.0
 *   rules_date = 2026-12-04
 *   [provider]
 *   id = example
 *   name = Example
 *   identify = word one, word two
 *   ... (see assets/rules/providers.rules for every key)
 *
 * Lines starting with # are comments.
 */
object RuleParser {

    private class Builder {
        var id = ""
        var name = ""
        var enabled = true
        var identify: List<String> = emptyList()
        var identifyMin = 1
        var statusWords: List<String> = emptyList()
        var badStatusWords: List<String> = emptyList()
        var labelsHard: List<String> = emptyList()
        var labelsSoft: List<String> = emptyList()
        var referenceLabel: String? = null
        var referenceRegex: String? = null
        var referenceHard = false
        val anchors = ArrayList<Anchor>()
        var alertRequired: List<String> = emptyList()
        var alertRegex: String? = null
        val sizeRatios = ArrayList<SizeRatio>()
        var sessionLabel: String? = null
        var sessionMin = -5
        var sessionMax = 65

        fun build(): ProviderRules {
            if (id.isEmpty()) throw RuleFormatException("A [provider] section has no id")
            if (name.isEmpty()) throw RuleFormatException("Provider $id has no name")
            referenceRegex?.let {
                try {
                    Regex(it)
                } catch (e: Exception) {
                    throw RuleFormatException("Provider $id: reference_regex is not a valid pattern")
                }
            }
            alertRegex?.let {
                try {
                    Regex(it)
                } catch (e: Exception) {
                    throw RuleFormatException("Provider $id: alert_regex is not a valid pattern")
                }
            }
            return ProviderRules(
                id, name, enabled, identify, identifyMin, statusWords, badStatusWords,
                labelsHard, labelsSoft, referenceLabel, referenceRegex, referenceHard,
                anchors.toList(), alertRequired, alertRegex,
                sizeRatios.toList(), sessionLabel, sessionMin, sessionMax
            )
        }
    }

    fun parse(source: String): RuleSet {
        var version = "unversioned"
        var date = "undated"
        val builders = ArrayList<Builder>()
        var current: Builder? = null
        var lineNo = 0

        for (raw in source.lines()) {
            lineNo++
            val line = raw.trim()
            if (line.isEmpty() || line.startsWith("#")) continue
            if (line.equals("[provider]", ignoreCase = true)) {
                val b = Builder()
                builders.add(b)
                current = b
                continue
            }
            val eq = line.indexOf('=')
            if (eq <= 0) throw RuleFormatException("Line $lineNo: expected key = value")
            val key = line.substring(0, eq).trim().lowercase()
            val value = line.substring(eq + 1).trim()
            val b = current
            if (b == null) {
                when (key) {
                    "rules_version" -> version = value
                    "rules_date" -> date = value
                    else -> throw RuleFormatException("Line $lineNo: '$key' must come after a [provider] line")
                }
                continue
            }
            when (key) {
                "id" -> b.id = value
                "name" -> b.name = value
                "enabled" -> b.enabled = value.equals("true", ignoreCase = true)
                "identify" -> b.identify = list(value)
                "identify_min" -> b.identifyMin = value.toIntOrNull()
                    ?: throw RuleFormatException("Line $lineNo: identify_min must be a whole number")
                "status_words" -> b.statusWords = list(value)
                "bad_status_words" -> b.badStatusWords = list(value)
                "labels_hard" -> b.labelsHard = list(value)
                "labels_soft" -> b.labelsSoft = list(value)
                "reference_label" -> b.referenceLabel = value.ifEmpty { null }
                "reference_regex" -> b.referenceRegex = value.ifEmpty { null }
                "reference_hard" -> b.referenceHard = value.equals("true", ignoreCase = true)
                "anchor" -> b.anchors.add(parseAnchor(value, lineNo))
                "size_ratio" -> b.sizeRatios.add(parseSizeRatio(value, lineNo))
                "session_time" -> {
                    val parts = value.split('|')
                    val nums = if (parts.size == 2) parts[1].trim().split(Regex("\\s+")).map { it.toIntOrNull() } else emptyList()
                    if (parts.size != 2 || nums.size != 2 || nums.any { it == null } || parts[0].isBlank()) {
                        throw RuleFormatException("Line $lineNo: session_time must look like  label | minMinutes maxMinutes")
                    }
                    b.sessionLabel = parts[0].trim()
                    b.sessionMin = nums[0]!!
                    b.sessionMax = nums[1]!!
                }
                "alert_required" -> b.alertRequired = list(value)
                "alert_regex" -> b.alertRegex = value.ifEmpty { null }
                "notes" -> { /* free text for the team, ignored */ }
                else -> throw RuleFormatException("Line $lineNo: unknown key '$key'")
            }
        }
        return RuleSet(version, date, builders.map { it.build() })
    }

    private fun list(value: String): List<String> =
        value.split(',').map { it.trim() }.filter { it.isNotEmpty() }

    private fun parseSizeRatio(value: String, lineNo: Int): SizeRatio {
        val parts = value.split('|')
        if (parts.size != 3) throw RuleFormatException("Line $lineNo: size_ratio must look like  top label | bottom label | min max")
        val nums = parts[2].trim().split(Regex("\\s+")).map { it.toFloatOrNull() }
        if (nums.size != 2 || nums.any { it == null } || nums[0]!! <= 0f || nums[1]!! < nums[0]!!) {
            throw RuleFormatException("Line $lineNo: size_ratio needs two positive numbers, the smaller first")
        }
        return SizeRatio(parts[0].trim(), parts[1].trim(), nums[0]!!, nums[1]!!)
    }

    private fun parseAnchor(value: String, lineNo: Int): Anchor {
        val parts = value.split('|')
        if (parts.size != 2) throw RuleFormatException("Line $lineNo: anchor must look like  label | xMin xMax yMin yMax")
        val nums = parts[1].trim().split(Regex("\\s+")).map { it.toFloatOrNull() }
        if (nums.size != 4 || nums.any { it == null }) {
            throw RuleFormatException("Line $lineNo: anchor needs four numbers between 0 and 1")
        }
        return Anchor(parts[0].trim(), nums[0]!!, nums[1]!!, nums[2]!!, nums[3]!!)
    }
}
