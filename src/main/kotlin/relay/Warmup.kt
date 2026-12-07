package relay

internal data class WarmupEvent(val label: String, val value: String)

internal class WarmupTrace {
    val events = mutableListOf<WarmupEvent>()

    fun <T> record(label: String, value: T): T {
        events += WarmupEvent(label, if (value is String) displayCheckValue(value) else value.toString())
        return value
    }
}

internal data class WarmupOption(
    val id: String,
    val code: String,
    @Transient val approach: String,
    @Transient val evaluate: WarmupTrace.(String?) -> String?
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

private fun WarmupTrace.trim(raw: String?) = raw?.let { record("trim()", it.trim()) }
private fun WarmupTrace.lowercase(text: String?) = text?.let { record("lowercase()", it.lowercase()) }
private fun WarmupTrace.normalized(raw: String?) = lowercase(trim(raw))

internal val warmupRounds = listOf(
    WarmupRound(
        "normalize", "Clean up an email", "Remove the outer spaces and lowercase the address. Tap an expression to run it.",
        listOf(
            WarmupOption("discard", "raw?.trim()?.also { it.lowercase() }",
                "I call lowercase() and keep using the original value, assuming the operation updates it in place.") { raw ->
                trim(raw)?.also {
                    lowercase(it)
                    record("also keeps its receiver", it)
                }
            },
            WarmupOption("lowercase", "raw?.lowercase()", "I lowercase the input and return that value.") { lowercase(it) },
            WarmupOption("both", "raw?.trim()?.lowercase()", "") { normalized(it) }
        ),
        "Kotlin’s safe calls pass the trimmed value to lowercase() and keep null inputs null.",
        listOf("normalize", "null-input")
    ),
    WarmupRound(
        "separator", "Catch the edge case", "Keep an address only when it contains exactly one @. Tap a check to see what it accepts.",
        listOf(
            WarmupOption("contains", "email?.takeIf { '@' in it }", "I use a Boolean contains check for the @ separator.") {
                record("Normalized email", it?.trim()?.lowercase())?.takeIf { email -> record("Contains @?", '@' in email) }
            },
            WarmupOption("count", "email?.takeIf { it.count { c -> c == '@' } == 1 }", "") {
                record("Normalized email", it?.trim()?.lowercase())?.takeIf { email ->
                    val count = record("Count @", email.count { c -> c == '@' })
                    record("Exactly one?", count == 1)
                }
            }
        ),
        "Membership tells you whether a separator exists. A count distinguishes one from two.",
        listOf("extra-at", "normalize", "missing-at", "null-input")
    )
)

internal data class WarmupCheck(
    val label: String, val input: String, val expected: String, val actual: String, val passed: Boolean,
    val events: List<WarmupEvent>
)
internal data class WarmupResult(val checks: List<WarmupCheck>, val advice: FailureAdvice? = null)

private val fixtureLabels = mapOf(
    "normalize" to "Spaces and capitals", "null-input" to "Missing input",
    "extra-at" to "Two separators", "missing-at" to "No separator"
)

internal fun checkWarmup(roundId: String, optionId: String, diagnose: (CheckFailure, String) -> FailureAdvice): WarmupResult {
    val round = requireNotNull(warmupRounds.find { it.id == roundId }) { "Choose a warm-up round." }
    val option = requireNotNull(round.options.find { it.id == optionId }) { "Choose a Kotlin expression for this round." }
    var failure: CheckFailure? = null
    val checks = round.fixtureIds.map { id ->
        val case = emailCases.first { it.id == id }
        val trace = WarmupTrace()
        val actual = option.evaluate(trace, case.input)
        val passed = actual == case.expected
        if (!passed && failure == null) failure = parseFailureReport(case.failureReport(actual))
        WarmupCheck(fixtureLabels.getValue(id), displayCheckValue(case.input), displayCheckValue(case.expected),
            displayCheckValue(actual), passed, trace.events)
    }
    return WarmupResult(checks, failure?.let { diagnose(it, option.approach) })
}
