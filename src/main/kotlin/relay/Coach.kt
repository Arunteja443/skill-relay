package relay

import com.google.gson.Gson
import com.google.gson.JsonParser
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.time.Duration

data class Coaching(val source: String, val task: String, val check: String, val note: String? = null,
                    val hint: String? = null)
fun interface Coach {
    fun suggest(goal: String, step: Step, minutes: Int): Coaching

    fun diagnose(failure: CheckFailure, approach: String): FailureAdvice =
        failure.advice("Built-in guidance is available for this check. Targeted selection uses a local model.")
}

fun fallback(step: Step, note: String) = Coaching("local", step.outcome,
    step.passCheck ?: "Run your example from a clean start and record the result that demonstrates ${step.name}.",
    note, hint = step.coachingHint)

private const val COACH_INSTRUCTIONS = "You are a programming practice coach. Return a JSON object with two fields: task and check. Give one implementable task and one objective pass check. Use the target skill and fit the session length. Apply transferable skills where useful. Do not claim work is complete. No links, external mutations or personal information. Each field must be a short plain-text sentence."

private fun hintInstructions(step: Step): String {
    return "Return JSON with one string field, hint. Give a short, accurate nudge using the approved technique. " +
        "Explain how to begin the ${step.name} exercise. Where prior experience is supplied, connect that first move to it. " +
        "Keep the task and its pass check intact. Omit full solutions, shell commands, links, and completion claims."
}

private fun coachingFields(step: Step) = if (step.passCheck != null) listOf("hint") else listOf("task", "check")

private fun coachSchema(step: Step): Map<String, Any> {
    val fields = coachingFields(step)
    return mapOf("type" to "object", "properties" to fields.associateWith { mapOf("type" to "string") },
        "required" to fields, "additionalProperties" to false)
}

private fun context(goal: String, step: Step, minutes: Int) = gson.toJson(mapOf(
    "goal" to goal, "step" to step.name, "baseline" to step.outcome,
    "transfer" to step.transfer, "session_minutes" to minutes, "pass_check" to step.passCheck))

private fun hintContext(step: Step, minutes: Int): String =
    "Approved first move: ${step.coachingHint}\n" +
        "Learner background: ${step.transfer ?: "No related experience specified."}\n" +
        "Session length: $minutes minutes. Explain the approved technique in your own words."

private fun parseCoaching(resultText: String, source: String, step: Step, note: String? = null): Coaching {
    val result = JsonParser.parseString(resultText).asJsonObject
    check(result.keySet() == coachingFields(step).toSet())
    fun bounded(name: String): String {
        val item = result.getAsJsonPrimitive(name)
        check(item.isString)
        return item.asString.trim().also { check(it.length in 12..420) }
    }
    val passCheck = step.passCheck
    return if (passCheck != null) Coaching(source, step.outcome, passCheck, note, hint = bounded("hint"))
    else Coaching(source, bounded("task"), bounded("check"), note)
}

private const val DEBUG_INSTRUCTIONS = "You classify short learner notes. Pick the one letter that most specifically matches what the learner says. " +
    "If the note does not say anything about their implementation, pick N. Return only JSON with choice."

internal fun loopbackHttpClient(): HttpClient = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(2))
    .proxy(object : java.net.ProxySelector() {
        override fun select(uri: URI) = listOf(java.net.Proxy.NO_PROXY)
        override fun connectFailed(uri: URI, sa: java.net.SocketAddress, ioe: java.io.IOException) = Unit
    }).build()

class LocalModelCoach(private val port: Int, private val model: String) : Coach {
    init {
        require(port in 1..65535) { "Set a valid RELAY_LOCAL_MODEL_PORT" }
        require(model.isNotBlank()) { "Set a non-empty RELAY_LOCAL_MODEL" }
    }

    private val endpoint = URI.create("http://127.0.0.1:$port/v1/chat/completions")
    private val client = loopbackHttpClient()

    override fun suggest(goal: String, step: Step, minutes: Int): Coaching {
        val localInstructions = if (step.passCheck != null) hintInstructions(step) else {
            COACH_INSTRUCTIONS + " Example for Python: " +
                """{"task":"Write a function that returns the first duplicate in a list of IDs.","check":"Assert [5, 2, 5] returns 5 and [5, 2] returns no duplicate."}""" +
                " Now write different sentences for the stated skill. Do not just repeat the goal or baseline."
        }
        val exercise = if (step.passCheck != null) {
            hintContext(step, minutes)
        } else {
            "Goal: $goal\nTarget skill: ${step.name}\nBaseline: ${step.outcome}\n" +
                "Transferable experience: ${step.transfer ?: "not specified"}\nTime available: $minutes minutes."
        }
        return try {
            val output = complete(localInstructions, exercise, coachSchema(step), 190)
            parseCoaching(output, "local-model", step, "Model: $model · generated on this machine.")
        } catch (failure: InterruptedException) {
            Thread.currentThread().interrupt()
            fallback(step, "Local model interrupted. Showing the built-in exercise.")
        } catch (failure: Exception) {
            fallback(step, "Local model unavailable. Showing the built-in exercise; your plan and progress are unchanged.")
        }
    }

    override fun diagnose(failure: CheckFailure, approach: String): FailureAdvice {
        if (approach.isBlank()) return failure.advice("Add what you tried to get a more targeted experiment.")
        val choices = failure.case.probes.mapIndexed { index, probe -> ('A' + index).toString() to probe }.toMap()
        val schema = mapOf(
            "type" to "object",
            "properties" to mapOf("choice" to mapOf("type" to "string", "enum" to (choices.keys + "N"))),
            "required" to listOf("choice"), "additionalProperties" to false
        )
        val candidates = choices.entries.joinToString("\n") { (key, probe) -> "$key = ${probe.whenUseful}" }
        val input = "Learner note: ${gson.toJson(approach)}\nWhich description best matches the note?\n" +
            "$candidates\nN = The note does not describe a relevant approach."
        return try {
            val result = JsonParser.parseString(complete(DEBUG_INSTRUCTIONS, input, schema, 80, Duration.ofSeconds(10))).asJsonObject
            check(result.keySet() == setOf("choice"))
            val choice = result.getAsJsonPrimitive("choice").also { check(it.isString) }.asString
            if (choice == "N") failure.advice("The model did not select an additional step.")
            else failure.advice("Model: $model · selected on this machine.", choices.getValue(choice))
        } catch (error: InterruptedException) {
            Thread.currentThread().interrupt()
            failure.advice("Local model interrupted. You can continue with the built-in hint.")
        } catch (error: Exception) {
            failure.advice("Local model unavailable or returned an unusable choice. You can continue with the built-in hint.")
        }
    }

    private fun complete(instructions: String, input: String, schema: Map<String, Any>, maxTokens: Int,
                         timeout: Duration = Duration.ofSeconds(45)): String {
        val body = mapOf("model" to model, "max_tokens" to maxTokens, "temperature" to 0,
            "response_format" to mapOf("type" to "json_schema", "json_schema" to
                mapOf("name" to "coaching", "strict" to true, "schema" to schema)),
            "messages" to listOf(mapOf("role" to "system", "content" to instructions),
                mapOf("role" to "user", "content" to input)))
        val request = HttpRequest.newBuilder(endpoint).timeout(timeout)
            .header("Content-Type", "application/json")
            .POST(HttpRequest.BodyPublishers.ofString(gson.toJson(body))).build()
        val response = client.send(request, HttpResponse.BodyHandlers.ofString())
        check(response.statusCode() in 200..299)
        val payload = JsonParser.parseString(response.body()).asJsonObject
        val choice = payload.getAsJsonArray("choices").first().asJsonObject
        check(choice.get("finish_reason")?.takeUnless { it.isJsonNull }?.asString != "length")
        return choice.getAsJsonObject("message").get("content").asString
    }
}

class OpenAiCoach(
    private val key: String?,
    private val model: String = "gpt-4.1-mini",
    private val endpoint: URI = URI.create("https://api.openai.com/v1/responses")
) : Coach {
    private val client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(4)).build()
    private val gson = Gson()
    override fun suggest(goal: String, step: Step, minutes: Int): Coaching {
        if (key.isNullOrBlank()) return fallback(step, "Live coach not configured. Showing the local exercise.")
        val body = mapOf(
            "model" to model, "store" to false, "max_output_tokens" to 300,
            "instructions" to if (step.passCheck != null) hintInstructions(step) else COACH_INSTRUCTIONS,
            "input" to if (step.passCheck != null) hintContext(step, minutes) else context(goal, step, minutes),
            "text" to mapOf("format" to mapOf("type" to "json_schema", "name" to "coaching",
                "strict" to true, "schema" to coachSchema(step))))
        return try {
            val request = HttpRequest.newBuilder(endpoint).timeout(Duration.ofSeconds(10))
                .header("Authorization", "Bearer $key").header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(gson.toJson(body))).build()
            val response = client.send(request, HttpResponse.BodyHandlers.ofString())
            check(response.statusCode() in 200..299)
            val payload = JsonParser.parseString(response.body()).asJsonObject
            val resultText = payload.getAsJsonArray("output").asSequence()
                .map { it.asJsonObject }.filter { it.get("type")?.asString == "message" }
                .flatMap { it.getAsJsonArray("content").asSequence() }.map { it.asJsonObject }
                .first { it.get("type")?.asString == "output_text" }.get("text").asString
            parseCoaching(resultText, "live", step)
        } catch (failure: InterruptedException) {
            Thread.currentThread().interrupt()
            fallback(step, "Live coach interrupted. Showing the local exercise.")
        } catch (failure: Exception) {
            fallback(step, "Live coach unavailable. Showing the local exercise; your plan and progress are unchanged.")
        }
    }
}
