package ng.verifier.engine

/** Finds the first date and time written on an item. Day comes before month in numeric dates, as in Nigeria. */
object DateTimeParser {

    private val ISO = Regex("(\\d{4})-(\\d{1,2})-(\\d{1,2})[ T|]+(\\d{1,2}):(\\d{2})(?::(\\d{2}))?\\s*([AP]M)?", RegexOption.IGNORE_CASE)
    private val DMY_NUMERIC = Regex("(\\d{1,2})[/.](\\d{1,2})[/.](\\d{4})[\\s,|]+(?:at\\s+)?(\\d{1,2}):(\\d{2})(?::(\\d{2}))?\\s*([AP]M)?", RegexOption.IGNORE_CASE)
    private val MONTH_FIRST = Regex("([A-Za-z]{3,9})\\.?\\s+(\\d{1,2})(?:st|nd|rd|th)?(?:,\\s*|\\s+)(\\d{4})[\\s,|]+(?:at\\s+)?(\\d{1,2}):(\\d{2})(?::(\\d{2}))?\\s*([AP]M)?", RegexOption.IGNORE_CASE)
    private val DAY_FIRST = Regex("(\\d{1,2})(?:st|nd|rd|th)?\\s+([A-Za-z]{3,9})\\.?,?\\s+(\\d{4})[\\s,|]+(?:at\\s+)?(\\d{1,2}):(\\d{2})(?::(\\d{2}))?\\s*([AP]M)?", RegexOption.IGNORE_CASE)

    private val TIME_FIRST = Regex("(\\d{1,2}):(\\d{2})(?::(\\d{2}))?\\s*([AP]M)?[\\s,|]+([A-Za-z]{3,9})\\.?\\s+(\\d{1,2})(?:st|nd|rd|th)?,?\\s+(\\d{4})", RegexOption.IGNORE_CASE)

    private val MONTHS = listOf("jan", "feb", "mar", "apr", "may", "jun", "jul", "aug", "sep", "oct", "nov", "dec")

    fun find(text: String): DateTimeParts? {
        ISO.find(text)?.let { m ->
            build(m.groupValues[1], m.groupValues[2], m.groupValues[3], m.groupValues[4], m.groupValues[5], m.groupValues[6], m.groupValues[7])?.let { return it }
        }
        DMY_NUMERIC.find(text)?.let { m ->
            build(m.groupValues[3], m.groupValues[2], m.groupValues[1], m.groupValues[4], m.groupValues[5], m.groupValues[6], m.groupValues[7])?.let { return it }
        }
        MONTH_FIRST.find(text)?.let { m ->
            val month = monthNumber(m.groupValues[1])
            if (month != null) {
                build(m.groupValues[3], month.toString(), m.groupValues[2], m.groupValues[4], m.groupValues[5], m.groupValues[6], m.groupValues[7])?.let { return it }
            }
        }
        DAY_FIRST.find(text)?.let { m ->
            val month = monthNumber(m.groupValues[2])
            if (month != null) {
                build(m.groupValues[3], month.toString(), m.groupValues[1], m.groupValues[4], m.groupValues[5], m.groupValues[6], m.groupValues[7])?.let { return it }
            }
        }
        TIME_FIRST.find(text)?.let { m ->
            val month = monthNumber(m.groupValues[5])
            if (month != null) {
                build(m.groupValues[7], month.toString(), m.groupValues[6], m.groupValues[1], m.groupValues[2], m.groupValues[3], m.groupValues[4])?.let { return it }
            }
        }
        return null
    }

    private fun monthNumber(word: String): Int? {
        val key = word.lowercase().take(3)
        val i = MONTHS.indexOf(key)
        return if (i >= 0) i + 1 else null
    }

    private fun build(y: String, mo: String, d: String, h: String, mi: String, s: String, ampm: String): DateTimeParts? {
        val year = y.toIntOrNull() ?: return null
        val month = mo.toIntOrNull() ?: return null
        val day = d.toIntOrNull() ?: return null
        var hour = h.toIntOrNull() ?: return null
        val minute = mi.toIntOrNull() ?: return null
        val second = if (s.isEmpty()) 0 else (s.toIntOrNull() ?: return null)
        if (ampm.isNotEmpty()) {
            if (hour < 1 || hour > 12) return null
            val pm = ampm.uppercase() == "PM"
            hour = hour % 12 + (if (pm) 12 else 0)
        }
        if (year < 2000 || year > 2100) return null
        if (month !in 1..12 || day !in 1..31 || hour !in 0..23 || minute !in 0..59 || second !in 0..59) return null
        return DateTimeParts(year, month, day, hour, minute, second)
    }
}
