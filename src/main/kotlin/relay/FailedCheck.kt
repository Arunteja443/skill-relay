package relay

data class DebugProbe(val id: String, val hint: String, @Transient val whenUseful: String)

data class EmailCase(
    val id: String,
    val input: String?,
    val expected: String?,
    val hint: String,
    val probes: List<DebugProbe>
)

val emailCases = listOf(
    EmailCase("normalize", "  ADA@Example.com  ", "ada@example.com",
        "Trim the input and lowercase the resulting string. Compare what your function returns with the expected email.", listOf(
            DebugProbe("immutable-result", "Capture the value returned by lowercase() and inspect it beside the original string. Kotlin strings are immutable.",
                "The call's result is ignored, or the developer assumes lowercase mutates the original value."),
            DebugProbe("return-value", "Compare the computed normalized value with the expression after return. A correct intermediate value can still be discarded.",
                "The intermediate value is already correct, but a different value is returned."),
            DebugProbe("both-parts", "Check the local part and domain separately after normalization. Both parts of this exercise's expected result are lowercase.",
                "The email is normalized in separate pieces or only one part is normalized.")
        )),
    EmailCase("null-input", null, null,
        "Handle null before validating the address. The function should return null for missing input.", listOf(
            DebugProbe("nullable-access", "Find the first dereference of raw. Check whether a safe call can take the null input to your early-return branch.",
                "Null input throws, or the developer forces a non-null reference."),
            DebugProbe("null-default", "Trace what the default expression produces when raw is null. Check whether that substitute value reaches return instead of null.",
                "Null is replaced with an empty or default value that the function returns.")
        )),
    EmailCase("blank", "  ", null,
        "Check the trimmed value for emptiness before returning an address.", listOf(
            DebugProbe("trim-blank", "Compare the string length immediately before and after trim(). Check for emptiness on the trimmed value.",
                "The developer tests blankness before trimming, or is unsure what trim returns."),
            DebugProbe("early-return", "Follow the branch that returns the blank or default value. Verify that the blank-input check runs before that return.",
                "The code returns early or skips validation on the blank branch.")
        )),
    EmailCase("missing-at", "ada.example.com", null,
        "An address needs exactly one @ separator. Reject input without one before checking the two parts.", listOf(
            DebugProbe("index-missing", "Inspect indexOf('@') when the separator is missing. It returns -1, which must be handled before using the index.",
                "The developer uses a separator index to decide where to slice or validate."),
            DebugProbe("split-missing", "Inspect the number of elements from split('@') on this input. With no separator it contains a single part.",
                "The developer uses split and assumes there are two parts.")
        )),
    EmailCase("extra-at", "ada@@example.com", null,
        "Verify that the normalized input has exactly one @ and non-empty text on both sides.", listOf(
            DebugProbe("split-size", "Inspect split('@').size before unpacking the parts. Reading the first two elements alone can hide extra separators.",
                "The developer uses split, unpacking, or destructuring."),
            DebugProbe("count-at", "Compare contains('@') with count { it == '@' } for a valid example and this failure. Only the count distinguishes one separator from two.",
                "The developer uses a Boolean contains or includes check."),
            DebugProbe("whole-match", "Check whether your pattern matches the entire string and whether either side can consume '@'. Test the pattern itself against this exact input.",
                "The developer uses a regular expression or a partial pattern match.")
        )),
    EmailCase("missing-local", "@example.com", null,
        "An @ at the start leaves the local part empty. Verify that both sides contain text.", listOf(
            DebugProbe("check-left", "Inspect the first split part independently from the domain. A valid domain does not make an empty local part valid.",
                "The developer checks only the domain or uses split to obtain the parts."),
            DebugProbe("left-index", "Inspect the separator index for this input. Index 0 means substringBefore('@') is empty.",
                "The developer relies on the separator index or substringBefore.")
        )),
    EmailCase("missing-domain", "ada@", null,
        "An @ at the end leaves the domain empty. Verify that both sides contain text.", listOf(
            DebugProbe("check-right", "Inspect substringAfter('@') for a trailing separator. The separator exists, but the string after it is empty.",
                "The developer works with the extracted domain or uses substringAfter."),
            DebugProbe("right-index", "Compare the separator index with the string's lastIndex. If they are equal, there is no domain to validate.",
                "The developer checks the position of the separator by index.")
        )),
    EmailCase("whitespace", "ada smith@example.com", null,
        "Trim removes whitespace at the edges. Check for whitespace anywhere in the trimmed address as well.", listOf(
            DebugProbe("inspect-trim", "Compare the value before and after trim() for this exact input. The space between 'ada' and 'smith' will still be there.",
                "The developer expects trim alone to remove internal whitespace."),
            DebugProbe("any-whitespace", "Inspect the Boolean from any(Char::isWhitespace) on the trimmed address. A single internal space should make it true.",
                "The developer already has a whitespace predicate and wants to inspect it.")
        ))
)

private const val PREFIX = "SKILL_RELAY_FAIL"
private val reportSpacing = Regex(" +")

data class CheckFailure(val case: EmailCase, val actual: String, val result: String)

fun displayCheckValue(value: String?) = if (value == null) "null" else "\"$value\""

private fun EmailCase.possibleResults(): Map<String, String?> = linkedMapOf(
    "null" to null,
    "unchanged" to input,
    "trimmed" to input?.trim(),
    "lowercased" to input?.lowercase(),
    "trimmed-lowercased" to input?.trim()?.lowercase(),
    "empty" to ""
)

fun EmailCase.failureReport(actual: String?): String {
    require(actual != expected)
    val result = possibleResults().entries.firstOrNull { it.value == actual }?.key ?: "other"
    return "$PREFIX v1 $id $result"
}

fun EmailCase.exceptionReport() = "$PREFIX v1 $id exception"

fun parseFailureReport(report: String): CheckFailure {
    val fields = report.trim().split(reportSpacing)
    require(fields.size == 4 && fields[0] == PREFIX && fields[1] == "v1") {
        "Paste the SKILL_RELAY_FAIL line from the Kotlin practice check."
    }
    val case = requireNotNull(emailCases.firstOrNull { it.id == fields[2] }) { "That practice check is not recognized." }
    val result = fields[3]
    val actual = when (result) {
        "other" -> "Another string (value withheld)"
        "exception" -> "Threw an exception"
        else -> {
            val values = case.possibleResults()
            require(result in values && values[result] != case.expected) { "That report does not describe a failed check." }
            displayCheckValue(values[result])
        }
    }
    return CheckFailure(case, actual, result)
}

data class FailureAdvice(
    val source: String,
    val input: String,
    val expected: String,
    val actual: String,
    val builtIn: String,
    val probe: DebugProbe? = null,
    val note: String? = null
)

fun CheckFailure.advice(note: String? = null, probe: DebugProbe? = null) = FailureAdvice(
    source = if (probe == null) "local" else "local-model",
    input = displayCheckValue(case.input),
    expected = displayCheckValue(case.expected),
    actual = actual,
    builtIn = when {
        case.id == "normalize" && result == "trimmed" ->
            "The outer spaces are gone. Inspect whether the value your function returns has been lowercased."
        case.id == "null-input" && result == "exception" ->
            "The null input threw. Trace where raw is used before your null check or safe call."
        else -> case.hint
    },
    probe = probe,
    note = note
)
