package relay.exercise

import relay.displayCheckValue
import relay.emailCases
import relay.exceptionReport
import relay.failureReport
import relay.gson
import relay.loopbackHttpClient
import java.net.URI
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.time.Duration
import java.util.UUID

internal fun checkNormalization(normalize: (String?) -> String?, linkedPort: String?, linkedTicket: String?) {
    for (case in emailCases) {
        val actual = try {
            normalize(case.input)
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
    recordLinkedPass(linkedPort, linkedTicket)
}

fun main() = checkNormalization(::normalizeEmail, System.getProperty("relay.practice.port"),
    System.getProperty("relay.practice.ticket"))

private fun recordLinkedPass(rawPort: String?, rawTicket: String?) {
    if (rawPort == null && rawTicket == null) return
    val recorded = try {
        val port = requireNotNull(rawPort?.toIntOrNull()?.takeIf { it in 1..65535 })
        val ticket = UUID.fromString(requireNotNull(rawTicket))
        val request = HttpRequest.newBuilder(URI.create("http://127.0.0.1:$port/api/practice/pass"))
            .timeout(Duration.ofSeconds(4))
            .header("Content-Type", "application/json")
            .POST(HttpRequest.BodyPublishers.ofString(gson.toJson(mapOf("ticket" to ticket.toString()))))
            .build()
        loopbackHttpClient().send(request, HttpResponse.BodyHandlers.discarding()).statusCode() == 200
    } catch (_: InterruptedException) {
        Thread.currentThread().interrupt()
        false
    } catch (_: Exception) {
        false
    }
    println(if (recorded) "Skill Relay recorded the pass. Your plan has advanced."
            else "The check passed. Skill Relay could not confirm progress. Check the browser or get a fresh linked command.")
}
