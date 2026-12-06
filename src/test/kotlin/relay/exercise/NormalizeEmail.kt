package relay.exercise

import relay.displayCheckValue
import relay.emailCases
import relay.exceptionReport
import relay.failureReport
import relay.gson

// Replace this starter implementation. Run ./mvnw -q -P kotlin-practice test-compile exec:java to check it.
private fun normalizeEmail(raw: String?): String? = raw

fun main() {
    for (case in emailCases) {
        val actual = try {
            normalizeEmail(case.input)
        } catch (exception: Exception) {
            println(case.exceptionReport())
            throw IllegalStateException("The function threw while checking ${case.id}.", exception)
        }
        if (actual != case.expected) {
            println(case.failureReport(actual))
            error("Input ${displayCheckValue(case.input)} expected ${displayCheckValue(case.expected)}, " +
                "got ${gson.toJson(actual?.take(120))}.")
        }
    }
    println("PASS: ${emailCases.size} email normalization cases.")
}
