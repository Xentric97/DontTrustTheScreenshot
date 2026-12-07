package ng.verifier.engine

/** Tolerant reading helpers. Recognition engines confuse look-alike characters, so nothing here demands exact text. */
object Normaliser {

    data class AmountMatch(val raw: String, val kobo: Long, val groupingValid: Boolean)

    private val AMOUNT = Regex("(?<![A-Za-z])(?:₦|NGN|N|#)\\s?([0-9][0-9OolI|,.]*)")
    private val STANDALONE = Regex("(?<![0-9A-Za-z.,])([0-9][0-9,]*\\.[0-9]{2})(?![0-9])")
    private val INT_PART = Regex("[0-9][0-9,]*")
    private val GROUPED = Regex("[0-9]{1,3}(,[0-9]{3})+")
    private val PLAIN = Regex("[0-9]+")
    private val NOT_ALNUM = Regex("[^a-z0-9]+")
    private val NOT_LETTER = Regex("[^A-Z ]")

    /**
     * Replaces letters that look like digits (O, o, l, I, |) but only in tokens that are mostly digits,
     * so ordinary words are left alone.
     */
    fun repairDigits(s: String): String {
        val alnum = s.filter { it.isLetterOrDigit() || it == '|' }
        if (alnum.isEmpty()) return s
        val digits = alnum.count { it.isDigit() }
        if (digits == 0 || digits * 2 < alnum.length) return s
        val sb = StringBuilder(s.length)
        for (c in s) {
            when (c) {
                'O', 'o' -> sb.append('0')
                'l', 'I', '|' -> sb.append('1')
                else -> sb.append(c)
            }
        }
        return sb.toString()
    }

    /** Finds every naira amount written with a naira sign, NGN, N or # in front of it. If there is none, it accepts figures written like 15,000.00. */
    fun findAmounts(text: String): List<AmountMatch> {
        val out = ArrayList<AmountMatch>()
        for (m in AMOUNT.findAll(text)) {
            val token = repairDigits(m.groupValues[1].trimEnd(',', '.'))
            val parsed = parseAmountToken(token) ?: continue
            out.add(AmountMatch(token, parsed.first, parsed.second))
        }
        if (out.isEmpty()) {
            // Recognition often drops the naira sign. Fall back to figures written like 15,000.00.
            for (m in STANDALONE.findAll(text)) {
                val token = m.groupValues[1]
                val parsed = parseAmountToken(token) ?: continue
                out.add(AmountMatch(token, parsed.first, parsed.second))
            }
        }
        return out
    }

    private fun parseAmountToken(token: String): Pair<Long, Boolean>? {
        val dot = token.lastIndexOf('.')
        val hasFraction = dot >= 0 && (token.length - dot - 1) in 1..2
        val intPart = if (hasFraction) token.substring(0, dot) else token
        val fracPart = if (hasFraction) token.substring(dot + 1) else ""
        if (!INT_PART.matches(intPart)) return null
        val digitsOnly = intPart.replace(",", "")
        if (digitsOnly.length > 12) return null
        val valid = GROUPED.matches(intPart) || PLAIN.matches(intPart)
        val frac = if (fracPart.isEmpty()) 0L else fracPart.padEnd(2, '0').toLong()
        return Pair(digitsOnly.toLong() * 100L + frac, valid)
    }

    fun editDistance(a: String, b: String): Int {
        if (a == b) return 0
        if (a.isEmpty()) return b.length
        if (b.isEmpty()) return a.length
        var prev = IntArray(b.length + 1) { it }
        var cur = IntArray(b.length + 1)
        for (i in 1..a.length) {
            cur[0] = i
            for (j in 1..b.length) {
                val cost = if (a[i - 1] == b[j - 1]) 0 else 1
                cur[j] = minOf(prev[j] + 1, cur[j - 1] + 1, prev[j - 1] + cost)
            }
            val tmp = prev
            prev = cur
            cur = tmp
        }
        return prev[b.length]
    }

    /** Lower case, letters and digits only, single spaces. */
    fun squash(s: String): String = s.lowercase().replace(NOT_ALNUM, " ").trim()

    /** True if the phrase appears in the text, allowing about one wrong character in eight. */
    fun containsFuzzy(haystack: String, needle: String): Boolean {
        val h = squash(haystack)
        val n = squash(needle)
        if (n.isEmpty()) return false
        if (h.contains(n)) return true
        val tol = n.length / 8
        if (tol == 0 || h.length + tol < n.length) return false
        var i = 0
        while (i < h.length) {
            val w = h.substring(i, minOf(h.length, i + n.length))
            if (editDistance(w, n) <= tol) return true
            i++
        }
        return false
    }

    fun nameTokens(s: String): List<String> =
        s.uppercase().replace(NOT_LETTER, " ").split(' ').filter { it.length >= 2 }

    /** Share of the expected name parts that appear in the text, allowing one wrong letter in longer parts. */
    fun nameMatchFraction(expected: String, text: String): Float {
        val wanted = nameTokens(expected)
        if (wanted.isEmpty()) return 1f
        val have = nameTokens(text)
        var hits = 0
        for (w in wanted) {
            val tol = if (w.length >= 5) 1 else 0
            if (have.any { editDistance(w, it) <= tol }) hits++
        }
        return hits.toFloat() / wanted.size
    }
}
