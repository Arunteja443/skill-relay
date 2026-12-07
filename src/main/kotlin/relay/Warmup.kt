package relay

internal data class WarmupOption(
    val id: String,
    val code: String,
    @Transient val approach: String,
    @Transient val evaluate: (String?) -> String?
)

internal data class WarmupRound(
    val id: String,
    val title: String,
    val task: String,
    val options: List<WarmupOption>,
    val takeaway: String,
    @Transient val fixtureIds: List<String>
) {
    val example = emailCases.first { it.id == fixtureIds.first() }.let {
        WarmupExample(displayCheckValue(it.input), displayCheckValue(it.expected))
    }
}

internal data class WarmupExample(val input: String, val expected: String)

private fun normalized(raw: String?) = raw?.trim()?.lowercase()

internal val warmupRounds = listOf(
    WarmupRound(
        "normalize", "Clean up an email", "Pick a Kotlin expression that removes the outer spaces and lowercases the address.",
        listOf(
            WarmupOption("discard", "raw?.trim()?.also { it.lowercase() }",
                "I call lowercase() and keep using the original value, assuming the operation updates it in place.") {
                it?.trim()?.also { trimmed -> trimmed.lowercase() }
            },
            WarmupOption("lowercase", "raw?.lowercase()", "I lowercase the input and return that value.") { it?.lowercase() },
            WarmupOption("both", "raw?.trim()?.lowercase()", "", ::normalized)
        ),
        "Kotlin's safe calls pass the trimmed value to lowercase() and keep null inputs null.",
        listOf("normalize", "null-input")
    ),
    WarmupRound(
        "separator", "Catch the edge case", "Keep the normalized string only when it contains exactly one @. Which check would you use?",
        listOf(
            WarmupOption("contains", "email?.takeIf { '@' in it }", "I use a Boolean contains check for the @ separator.") {
                normalized(it)?.takeIf { email -> '@' in email }
            },
            WarmupOption("count", "email?.takeIf { it.count { c -> c == '@' } == 1 }", "") {
                normalized(it)?.takeIf { email -> email.count { c -> c == '@' } == 1 }
            }
        ),
        "Membership tells you whether a separator exists. A count distinguishes one from two.",
        listOf("extra-at", "normalize", "missing-at", "null-input")
    )
)

internal data class WarmupCheck(val input: String, val expected: String, val actual: String, val passed: Boolean)
internal data class WarmupResult(val checks: List<WarmupCheck>, val advice: FailureAdvice? = null)

internal fun checkWarmup(roundId: String, optionId: String, diagnose: (CheckFailure, String) -> FailureAdvice): WarmupResult {
    val round = requireNotNull(warmupRounds.find { it.id == roundId }) { "Choose a warm-up round." }
    val option = requireNotNull(round.options.find { it.id == optionId }) { "Choose a Kotlin expression for this round." }
    var failure: CheckFailure? = null
    val checks = round.fixtureIds.map { id ->
        val case = emailCases.first { it.id == id }
        val actual = option.evaluate(case.input)
        val passed = actual == case.expected
        if (!passed && failure == null) failure = parseFailureReport(case.failureReport(actual))
        WarmupCheck(displayCheckValue(case.input), displayCheckValue(case.expected), displayCheckValue(actual), passed)
    }
    return WarmupResult(checks, failure?.let { diagnose(it, option.approach) })
}
