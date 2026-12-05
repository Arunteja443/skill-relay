package relay.exercise

// Replace this starter implementation. Run the check with mvn -q -P kotlin-practice test-compile exec:java.
private fun normalizeEmail(raw: String?): String? = raw

fun main() {
    val cases = listOf(
        "  ADA@Example.com  " to "ada@example.com",
        null to null,
        "  " to null,
        "ada.example.com" to null,
        "ada@@example.com" to null,
        "@example.com" to null,
        "ada@" to null,
        "ada smith@example.com" to null
    )
    for ((input, expected) in cases) {
        val actual = normalizeEmail(input)
        check(actual == expected) { "Input <$input> expected <$expected>, got <$actual>" }
    }
    println("PASS: ${cases.size} email normalization cases.")
}
