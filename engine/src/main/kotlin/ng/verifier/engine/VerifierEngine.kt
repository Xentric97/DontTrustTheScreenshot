package ng.verifier.engine

/**
 * The rule and template engine (Chapter Three, Section 3.6).
 *
 * It applies the four families of checks and combines them in a fixed order:
 *  1. provider not identified              -> UNABLE
 *  2. any hard check fails                 -> INCONSISTENT
 *  3. soft failures reach the limit        -> INCONSISTENT
 *  4. too few checks could run             -> UNABLE
 *  5. otherwise                            -> CONSISTENT
 *
 * A check that cannot run is NOT_RUN. It is never counted as a failure, so a recognition error cannot by
 * itself make a genuine item look forged. The engine has no Android dependency, so the same code is run
 * over the whole dataset on a computer and inside the application.
 */
class VerifierEngine(
    private val rules: RuleSet,
    private val params: Parameters = Parameters()
) {

    fun verify(doc: OcrDocument, ctx: SaleContext, now: DateTimeParts): VerificationResult {
        val start = System.nanoTime()
        val r = run(doc, ctx, now)
        return r.copy(engineMillis = (System.nanoTime() - start) / 1_000_000L)
    }

    private fun unable(reason: String, provider: String?, checks: List<CheckResult>, readFraction: Float) =
        VerificationResult(Verdict.UNABLE, provider, checks, reason, rules.version, rules.date, readFraction)

    private fun run(doc: OcrDocument, ctx: SaleContext, now: DateTimeParts): VerificationResult {
        val kept = doc.blocks.filter { it.confidence >= params.confidenceCutoff }
        val readFraction = if (doc.blocks.isEmpty()) 0f else kept.size.toFloat() / doc.blocks.size
        val text = kept.joinToString("\n") { it.text }

        if (kept.isEmpty() || text.trim().length < 12) {
            return unable("The picture is too small or too unclear to read.", null, emptyList(), readFraction)
        }

        // Step 1: which provider is this?
        val active = rules.providers.filter { it.enabled }
        if (active.isEmpty()) {
            return unable("No provider rules are switched on in this version of the application.", null, emptyList(), readFraction)
        }
        val scored = active.map { p -> p to p.identify.count { Normaliser.containsFuzzy(text, it) } }
        val best = scored.maxByOrNull { it.second }
        if (best == null || best.second < best.first.identifyMin || best.second == 0) {
            return unable("The application could not tell which provider this screen belongs to.", null, emptyList(), readFraction)
        }
        val tied = scored.count { it.second == best.second && it.second >= it.first.identifyMin }
        if (tied > 1) {
            return unable("This screen looks like it could belong to more than one provider.", null, emptyList(), readFraction)
        }
        val provider = best.first

        // Step 2: apply the checks.
        val checks = ArrayList<CheckResult>()
        checks.addAll(merchantContextChecks(text, ctx, now))
        checks.addAll(sharedProviderChecks(text, provider))
        if (doc.isAlertText) {
            checks.addAll(alertTextChecks(text, provider))
        } else {
            val reliable = kept.size >= params.minBlocksForLabelChecks && readFraction >= params.minReadFraction
            checks.addAll(imageProviderChecks(kept, text, provider, reliable))
            checks.add(layoutCheck(kept, provider))
            checks.add(typographyCheck(kept, provider))
        }

        // Step 3: decide.
        val hardFail = checks.firstOrNull { it.outcome == Outcome.FAIL && it.hard }
        if (hardFail != null) {
            return VerificationResult(Verdict.INCONSISTENT, provider.name, checks, hardFail.plain, rules.version, rules.date, readFraction)
        }
        val softFails = checks.filter { it.outcome == Outcome.FAIL && !it.hard }
        if (softFails.size >= params.softFailLimit) {
            return VerificationResult(Verdict.INCONSISTENT, provider.name, checks, softFails.first().plain, rules.version, rules.date, readFraction)
        }
        val ran = checks.count { it.outcome != Outcome.NOT_RUN }
        if (ran < params.minChecksRun) {
            return unable("Too few checks could be applied to this item.", provider.name, checks, readFraction)
        }
        return VerificationResult(
            Verdict.CONSISTENT, provider.name, checks,
            "No problem was found by the checks that could be applied.",
            rules.version, rules.date, readFraction
        )
    }

    // ---------------------------------------------------------------- merchant-context checks

    private fun merchantContextChecks(text: String, ctx: SaleContext, now: DateTimeParts): List<CheckResult> {
        val out = ArrayList<CheckResult>()
        val fam = Family.MERCHANT_CONTEXT

        val expected = ctx.expectedAmountKobo
        if (expected == null) {
            out.add(CheckResult("context.amount", fam, true, Outcome.NOT_RUN, "No amount entered", ""))
        } else {
            val amounts = Normaliser.findAmounts(text)
            if (amounts.isEmpty()) {
                out.add(CheckResult("context.amount", fam, true, Outcome.NOT_RUN, "No amount could be read", ""))
            } else if (amounts.any { it.kobo == expected }) {
                out.add(CheckResult("context.amount", fam, true, Outcome.PASS, "Amount matches the sale", ""))
            } else {
                out.add(
                    CheckResult(
                        "context.amount", fam, true, Outcome.FAIL,
                        "Amounts read: " + amounts.joinToString { it.raw },
                        "The amount on the screen is different from the amount you entered."
                    )
                )
            }
        }

        val recipient = ctx.expectedRecipient
        if (recipient.isNullOrBlank() || Normaliser.nameTokens(recipient).isEmpty()) {
            out.add(CheckResult("context.recipient", fam, false, Outcome.NOT_RUN, "No recipient entered", ""))
        } else {
            val fraction = Normaliser.nameMatchFraction(recipient, text)
            if (fraction >= params.recipientMatchFraction) {
                out.add(CheckResult("context.recipient", fam, false, Outcome.PASS, "Recipient name found", ""))
            } else {
                out.add(
                    CheckResult(
                        "context.recipient", fam, false, Outcome.FAIL,
                        "Only $fraction of the expected name was found",
                        "The name you entered does not appear on the screen."
                    )
                )
            }
        }

        val shown = DateTimeParser.find(text)
        if (shown == null) {
            out.add(CheckResult("context.time", fam, true, Outcome.NOT_RUN, "No date and time could be read", ""))
        } else {
            val diffMinutes = (now.epochSeconds() - shown.epochSeconds()) / 60L
            if (diffMinutes < -params.futureToleranceMinutes) {
                out.add(
                    CheckResult(
                        "context.time.future", fam, true, Outcome.FAIL,
                        "Item time is $diffMinutes minutes ahead of the phone clock",
                        "The time on the screen is later than the time now."
                    )
                )
            } else {
                out.add(CheckResult("context.time.future", fam, true, Outcome.PASS, "Time is not in the future", ""))
                if (diffMinutes > params.maxAgeMinutes) {
                    out.add(
                        CheckResult(
                            "context.time.age", fam, false, Outcome.FAIL,
                            "Item is $diffMinutes minutes old",
                            "The time on the screen is old. A payment made just now should show a recent time."
                        )
                    )
                } else {
                    out.add(CheckResult("context.time.age", fam, false, Outcome.PASS, "Time is recent", ""))
                }
            }
        }
        return out
    }

    // ---------------------------------------------------------------- provider-rule checks (images and alerts)

    private fun sharedProviderChecks(text: String, p: ProviderRules): List<CheckResult> {
        val out = ArrayList<CheckResult>()
        val fam = Family.PROVIDER_RULE

        val bad = p.badStatusWords.firstOrNull { Normaliser.containsFuzzy(text, it) }
        if (bad != null) {
            out.add(
                CheckResult(
                    "rule.status.bad", fam, true, Outcome.FAIL, "Found wording: $bad",
                    "The screen says the transfer is '$bad', which is not a completed payment."
                )
            )
        } else if (p.badStatusWords.isNotEmpty()) {
            out.add(CheckResult("rule.status.bad", fam, true, Outcome.PASS, "No pending or failed wording", ""))
        } else {
            out.add(CheckResult("rule.status.bad", fam, true, Outcome.NOT_RUN, "No wording listed in the rules", ""))
        }

        if (p.statusWords.isEmpty()) {
            out.add(CheckResult("rule.status.ok", fam, false, Outcome.NOT_RUN, "No wording listed in the rules", ""))
        } else if (p.statusWords.any { Normaliser.containsFuzzy(text, it) }) {
            out.add(CheckResult("rule.status.ok", fam, false, Outcome.PASS, "Completed-transfer wording found", ""))
        } else {
            out.add(
                CheckResult(
                    "rule.status.ok", fam, false, Outcome.FAIL, "None of the expected status words found",
                    "The wording that a completed transfer shows is missing."
                )
            )
        }

        val amounts = Normaliser.findAmounts(text)
        if (amounts.isEmpty()) {
            out.add(CheckResult("rule.amount.format", fam, true, Outcome.NOT_RUN, "No amount could be read", ""))
        } else if (amounts.all { it.groupingValid }) {
            out.add(CheckResult("rule.amount.format", fam, true, Outcome.PASS, "Amounts are written correctly", ""))
        } else {
            val badOne = amounts.first { !it.groupingValid }
            out.add(
                CheckResult(
                    "rule.amount.format", fam, true, Outcome.FAIL, "Odd grouping in ${badOne.raw}",
                    "An amount on the screen is written in a way that real screens do not use."
                )
            )
        }
        return out
    }

    private fun imageProviderChecks(kept: List<TextBlock>, text: String, p: ProviderRules, reliable: Boolean): List<CheckResult> {
        val out = ArrayList<CheckResult>()
        val fam = Family.PROVIDER_RULE

        if (p.labelsHard.isEmpty()) {
            out.add(CheckResult("rule.labels.hard", fam, true, Outcome.NOT_RUN, "No labels listed in the rules", ""))
        } else if (!reliable) {
            out.add(CheckResult("rule.labels.hard", fam, true, Outcome.NOT_RUN, "Too little text was read reliably", ""))
        } else {
            val missing = p.labelsHard.filter { !Normaliser.containsFuzzy(text, it) }
            if (missing.isEmpty()) {
                out.add(CheckResult("rule.labels.hard", fam, true, Outcome.PASS, "All required labels found", ""))
            } else {
                out.add(
                    CheckResult(
                        "rule.labels.hard", fam, true, Outcome.FAIL, "Missing: " + missing.joinToString(),
                        "A part that this provider's screens always show is missing."
                    )
                )
            }
        }

        if (p.labelsSoft.isEmpty()) {
            out.add(CheckResult("rule.labels.soft", fam, false, Outcome.NOT_RUN, "No labels listed in the rules", ""))
        } else if (!reliable) {
            out.add(CheckResult("rule.labels.soft", fam, false, Outcome.NOT_RUN, "Too little text was read reliably", ""))
        } else {
            val missing = p.labelsSoft.filter { !Normaliser.containsFuzzy(text, it) }
            val allowed = maxOf(1, p.labelsSoft.size / 4)
            if (missing.size <= allowed) {
                out.add(CheckResult("rule.labels.soft", fam, false, Outcome.PASS, "Enough labels found", ""))
            } else {
                out.add(
                    CheckResult(
                        "rule.labels.soft", fam, false, Outcome.FAIL, "Missing: " + missing.joinToString(),
                        "Several parts that this provider's screens usually show are missing."
                    )
                )
            }
        }

        out.add(referenceCheck(kept, p))
        out.add(sessionTimeCheck(kept, text, p))
        return out
    }

    /**
     * Bank session numbers are 30 digits: 6 digits for the sending institution, then the date and time as
     * yyMMddHHmmss, then 12 digits. A screen whose date was edited no longer agrees with its own session number.
     * A gap of more than twelve hours is a hard failure; a smaller gap beyond the allowed range is a soft one.
     */
    private fun sessionTimeCheck(kept: List<TextBlock>, text: String, p: ProviderRules): CheckResult {
        val fam = Family.PROVIDER_RULE
        val label = p.sessionLabel
            ?: return CheckResult("rule.session.time", fam, false, Outcome.NOT_RUN, "No session rule", "")
        val shown = DateTimeParser.find(text)
            ?: return CheckResult("rule.session.time", fam, false, Outcome.NOT_RUN, "No date and time could be read", "")
        val joined = valueNextTo(kept, label, 30)
            ?: return CheckResult("rule.session.time", fam, false, Outcome.NOT_RUN, "Session label not read", "")
        val digits = Normaliser.repairDigits(joined.replace(" ", "")).filter { it.isDigit() }
        if (digits.length != 30) {
            return CheckResult("rule.session.time", fam, false, Outcome.NOT_RUN, "Session number is not a 30-digit number", "")
        }
        val yy = digits.substring(6, 8).toInt()
        val mo = digits.substring(8, 10).toInt()
        val dd = digits.substring(10, 12).toInt()
        val hh = digits.substring(12, 14).toInt()
        val mi = digits.substring(14, 16).toInt()
        val ss = digits.substring(16, 18).toInt()
        if (mo !in 1..12 || dd !in 1..31 || hh !in 0..23 || mi !in 0..59 || ss !in 0..59) {
            return CheckResult("rule.session.time", fam, false, Outcome.NOT_RUN, "Session number holds no valid date", "")
        }
        val inId = DateTimeParts(2000 + yy, mo, dd, hh, mi, ss)
        val gap = (shown.epochSeconds() - inId.epochSeconds()) / 60L
        if (gap in p.sessionMinMinutes..p.sessionMaxMinutes) {
            return CheckResult("rule.session.time", fam, false, Outcome.PASS, "Session number agrees with the time shown ($gap min)", "")
        }
        val big = kotlin.math.abs(gap) > 12L * 60L
        return CheckResult(
            "rule.session.time", fam, big, Outcome.FAIL, "Time shown differs from the session number by $gap minutes",
            "The date and time on the screen do not agree with the session number printed on it."
        )
    }

    /**
     * Finds what a label belongs to: the text after it on the same line; otherwise the line to its right on the
     * same row; otherwise the next line. When [wantDigits] is set, lines directly under that value, lined up
     * with it, are added until enough digits are collected (long numbers wrap onto a second line).
     */
    private fun valueNextTo(kept: List<TextBlock>, label: String, wantDigits: Int = 0): String? {
        var index = kept.indexOfFirst { it.text.lowercase().contains(label.lowercase()) }
        if (index < 0) index = kept.indexOfFirst { Normaliser.containsFuzzy(it.text, label) }
        if (index < 0) return null
        val lab = kept[index]
        val at = lab.text.lowercase().indexOf(label.lowercase())
        val after = if (at >= 0) lab.text.substring(at + label.length).trim().trimStart(':', '-', ' ') else ""
        val h = lab.bottom - lab.top
        var first: TextBlock? = null
        var value = after
        if (after.isEmpty()) {
            first = kept.filter { it !== lab && it.left >= lab.right - 2f && it.centreY >= lab.top - 0.3f * h && it.centreY <= lab.bottom + 0.3f * h }
                .minByOrNull { it.left }
            if (first != null) {
                value = first.text
            } else if (index + 1 < kept.size) {
                first = kept[index + 1]
                value = first.text
            }
        } else {
            first = lab
        }
        if (wantDigits > 0 && first != null) {
            var cur: TextBlock = first
            var guard = 0
            while (value.count { it.isDigit() } < wantDigits && guard < 2) {
                val c = cur
                val next = kept.firstOrNull {
                    it !== c && it !== lab && it.top >= c.bottom - 2f && it.top <= c.bottom + 1.2f * (c.bottom - c.top) &&
                        it.left >= lab.right - 2f &&
                        (Math.abs(it.right - c.right) <= 1.5f * h || Math.abs(it.left - c.left) <= 1.5f * h)
                }
                if (next == null) break
                value += next.text
                cur = next
                guard++
            }
        }
        return value
    }

    private fun referenceCheck(kept: List<TextBlock>, p: ProviderRules): CheckResult {
        val fam = Family.PROVIDER_RULE
        val label = p.referenceLabel
        val pattern = p.referenceRegex
        if (label == null || pattern == null) {
            return CheckResult("rule.reference", fam, p.referenceHard, Outcome.NOT_RUN, "No reference rule", "")
        }
        val raw = valueNextTo(kept, label)
            ?: return CheckResult("rule.reference", fam, p.referenceHard, Outcome.NOT_RUN, "Reference label not read", "")
        val value = Normaliser.repairDigits(raw.trim().replace(" ", ""))
        if (value.isEmpty()) {
            return CheckResult("rule.reference", fam, p.referenceHard, Outcome.NOT_RUN, "Reference value not read", "")
        }
        return if (Regex(pattern).matches(value)) {
            CheckResult("rule.reference", fam, p.referenceHard, Outcome.PASS, "Reference has the expected form", "")
        } else {
            CheckResult(
                "rule.reference", fam, p.referenceHard, Outcome.FAIL, "Reference read as: $value",
                "The reference number is not in the form this provider uses."
            )
        }
    }

    // ---------------------------------------------------------------- layout fingerprint

    private fun layoutCheck(kept: List<TextBlock>, p: ProviderRules): CheckResult {
        val fam = Family.LAYOUT_FINGERPRINT
        if (p.anchors.isEmpty()) {
            return CheckResult("layout.anchors", fam, false, Outcome.NOT_RUN, "No layout reference in the rules", "")
        }
        val left = kept.minOf { it.left }
        val top = kept.minOf { it.top }
        val right = kept.maxOf { it.right }
        val bottom = kept.maxOf { it.bottom }
        val w = right - left
        val h = bottom - top
        if (w <= 0f || h <= 0f) {
            return CheckResult("layout.anchors", fam, false, Outcome.NOT_RUN, "Text area has no size", "")
        }
        var found = 0
        var missed = 0
        val tol = params.anchorTolerance
        for (a in p.anchors) {
            val block = kept.firstOrNull { Normaliser.containsFuzzy(it.text, a.label) } ?: continue
            found++
            val nx = (block.centreX - left) / w
            val ny = (block.centreY - top) / h
            val inside = nx >= a.xMin - tol && nx <= a.xMax + tol && ny >= a.yMin - tol && ny <= a.yMax + tol
            if (!inside) missed++
        }
        if (found < params.minAnchorsFound) {
            return CheckResult("layout.anchors", fam, false, Outcome.NOT_RUN, "Only $found layout anchors read", "")
        }
        val fraction = missed.toFloat() / found
        return if (fraction > params.maxAnchorMissFraction) {
            CheckResult(
                "layout.anchors", fam, false, Outcome.FAIL, "$missed of $found anchors out of place",
                "The parts of the screen are not laid out as this provider's screens are."
            )
        } else {
            CheckResult("layout.anchors", fam, false, Outcome.PASS, "$found anchors in place", "")
        }
    }

    // ---------------------------------------------------------------- text-size fingerprint

    private fun lineHeight(b: TextBlock): Float = b.bottom - b.top

    private fun findBlock(kept: List<TextBlock>, label: String): TextBlock? {
        if (label == "@amount") return kept.firstOrNull { Normaliser.findAmounts(it.text).isNotEmpty() }
        return kept.firstOrNull { it.text.lowercase().contains(label.lowercase()) }
            ?: kept.firstOrNull { Normaliser.containsFuzzy(it.text, label) }
    }

    /**
     * Compares the height of lines with each other, such as the amount against a label. Heights are compared as
     * ratios, so the picture may be any size. A line retyped in another font or size breaks the ratio.
     */
    private fun typographyCheck(kept: List<TextBlock>, p: ProviderRules): CheckResult {
        val fam = Family.LAYOUT_FINGERPRINT
        if (p.sizeRatios.isEmpty()) {
            return CheckResult("layout.typography", fam, false, Outcome.NOT_RUN, "No text-size reference in the rules", "")
        }
        var measured = 0
        val bad = ArrayList<String>()
        val notes = ArrayList<String>()
        for (r in p.sizeRatios) {
            val a = findBlock(kept, r.top) ?: continue
            val b = findBlock(kept, r.bottom) ?: continue
            if (a === b) continue
            val ha = lineHeight(a)
            val hb = lineHeight(b)
            if (ha <= 0f || hb <= 0f) continue
            measured++
            val ratio = ha / hb
            val text = "%s/%s = %.2f (expected %.2f to %.2f)".format(r.top, r.bottom, ratio, r.min, r.max)
            notes.add(text)
            if (ratio < r.min || ratio > r.max) bad.add(text)
        }
        if (measured == 0) {
            return CheckResult("layout.typography", fam, false, Outcome.NOT_RUN, "The lines to compare were not read", "")
        }
        return if (bad.isEmpty()) {
            CheckResult("layout.typography", fam, false, Outcome.PASS, notes.joinToString("; "), "")
        } else {
            CheckResult(
                "layout.typography", fam, false, Outcome.FAIL, bad.joinToString("; "),
                "The size of the writing on the screen is not in proportion, as it is on this provider's own screens."
            )
        }
    }

    // ---------------------------------------------------------------- alert-text checks

    private fun alertTextChecks(text: String, p: ProviderRules): List<CheckResult> {
        val out = ArrayList<CheckResult>()
        val fam = Family.ALERT_TEXT

        if (p.alertRequired.isEmpty()) {
            out.add(CheckResult("alert.required", fam, false, Outcome.NOT_RUN, "No alert wording in the rules", ""))
        } else {
            val missing = p.alertRequired.filter { !Normaliser.containsFuzzy(text, it) }
            if (missing.isEmpty()) {
                out.add(CheckResult("alert.required", fam, false, Outcome.PASS, "Expected wording found", ""))
            } else {
                out.add(
                    CheckResult(
                        "alert.required", fam, false, Outcome.FAIL, "Missing: " + missing.joinToString(),
                        "The message does not use the wording this provider's alerts use."
                    )
                )
            }
        }

        val pattern = p.alertRegex
        if (pattern == null) {
            out.add(CheckResult("alert.pattern", fam, false, Outcome.NOT_RUN, "No alert pattern in the rules", ""))
        } else if (Regex(pattern, RegexOption.IGNORE_CASE).containsMatchIn(text)) {
            out.add(CheckResult("alert.pattern", fam, false, Outcome.PASS, "Alert has the expected form", ""))
        } else {
            out.add(
                CheckResult(
                    "alert.pattern", fam, false, Outcome.FAIL, "Pattern not matched",
                    "The message is not laid out the way this provider's alerts are."
                )
            )
        }
        return out
    }
}
