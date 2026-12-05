package relay

import com.google.gson.JsonObject
import com.google.gson.JsonParser
import com.sun.net.httpserver.HttpServer
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.net.CookieManager
import java.net.InetSocketAddress
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.nio.file.Path

class RelayTest {
    @TempDir lateinit var tmp: Path
    private val planner = loadPlanner()
    private fun skill(name: String) = planner.skills.first { it.name == name }.id
    private val profile get() = Profile("kotlin-api", 36, 20, listOf(
        Experience(skill("TypeScript"), 2), Experience(skill("Git"), 2), Experience(skill("MySQL"), 2)
    ))
    @Test fun `real skill graph all goals are resolved and prerequisite order is stable`() {
        val byId = planner.skills.associateBy(Skill::id)
        for (goal in planner.goals) {
            val plan = planner.plan(profile.copy(goal = goal.id))
            val ids = plan.steps.map(Step::id)
            for ((index, step) in plan.steps.withIndex()) {
                val parent = byId.getValue(step.id).parentId
                if (parent != null && parent in ids) assertTrue(ids.indexOf(parent) < index)
            }
            assertEquals(ids.size, ids.distinct().size)
        }
    }

    @Test fun `Kotlin API starts with a runnable Kotlin exercise even for a blank profile`() {
        for (learner in listOf(profile, profile.copy(known = emptyList()))) {
            val plan = planner.plan(learner, setOf(skill("Android")))
            val next = requireNotNull(plan.next)
            assertEquals(skill("Kotlin"), next.id)
            assertEquals(20, next.minutes)
            assertTrue(next.outcome.contains("NormalizeEmail.kt"))
            assertTrue(next.passCheck!!.contains("-P kotlin-practice test-compile exec:java"))
            assertTrue(next.passCheck.contains("PASS: 8 email normalization cases"))
            assertFalse(plan.steps.any { it.id == skill("Android") })
            assertEquals(1, plan.completedOutsidePlan)
        }
        val knownKotlin = profile.copy(known = profile.known + Experience(skill("Kotlin"), 2))
        assertTrue(planner.plan(knownKotlin).credits.any { it.skill == "Kotlin" })
    }

    @Test fun `transfer shortens exercise but does not grant completion`() {
        val p = planner.plan(profile.copy(goal = "android"))
        val kotlin = p.steps.first { it.name == "Kotlin" }
        assertEquals(40, kotlin.minutes)
        assertTrue(kotlin.transfer!!.contains("TypeScript"))
        assertFalse(kotlin.done)
        assertTrue(p.credits.any { it.skill == "Git" })
        assertEquals(0, p.steps.count { it.name == "Git" })
    }

    @Test fun `progress survives scope changes and is restored on return`() {
        val done = setOf(skill("Kotlin"))
        val away = planner.plan(profile.copy(goal = "ai-engineer"), done)
        assertEquals(1, away.completedOutsidePlan)
        assertTrue(planner.plan(profile, done).steps.first { it.id in done }.done)
    }

    @Test fun `excluding a required parent retains it`() {
        val kotlin = planner.skills.first { it.name == "Kotlin" }
        val parent = requireNotNull(kotlin.parentId)
        val plan = planner.plan(profile.copy(goal = "android", remove = listOf(parent)))
        assertTrue(plan.steps.any { it.id == parent } || plan.credits.any { it.skill == planner.skills.first { s -> s.id == parent }.name })
    }

    @Test fun `HTTP entry validates profile persists progress and leaves it alone on coach outage`() {
        val storage = FileStates(tmp)
        val server = makeServer(InetSocketAddress("127.0.0.1", 0), planner, storage, OpenAiCoach(null))
        val cookies = CookieManager()
        val client = HttpClient.newBuilder().cookieHandler(cookies).build()
        server.start()
        val base = "http://127.0.0.1:${server.address.port}"
        fun req(path: String, body: Any? = null): HttpResponse<String> {
            val b = HttpRequest.newBuilder(URI.create(base + path))
            if(body != null) b.header("Content-Type","application/json").POST(HttpRequest.BodyPublishers.ofString(gson.toJson(body)))
            return client.send(b.build(), HttpResponse.BodyHandlers.ofString())
        }
        fun res(path: String, body: Any? = null): JsonObject {
            val response = req(path, body)
            assertEquals(200, response.statusCode(), response.body())
            return JsonParser.parseString(response.body()).asJsonObject
        }
        try {
            assertTrue(req("/").body().contains("Skill Relay"))
            assertTrue(req("/app.js").body().contains("api/"))
            assertTrue(res("/api/catalog").getAsJsonArray("skills").size() > 70)
            assertEquals(400, req("/api/profile", mapOf("goal" to "kotlin-api", "minutes" to 20)).statusCode())
            assertEquals(400, req("/api/profile", profile.copy(minutes = 2)).statusCode())
            val before = res("/api/profile", profile).getAsJsonObject("plan")
            val next = before.getAsJsonObject("next").get("id").asInt
            val later = before.getAsJsonArray("steps").last().asJsonObject.get("id").asInt
            assertEquals(skill("Kotlin"), next)
            assertEquals(400, req("/api/progress", ProgressChange(later, true)).statusCode())
            val coaching = res("/api/coach", emptyMap<String, String>()).getAsJsonObject("coaching")
            assertEquals("local", coaching.get("source").asString)
            assertEquals(before.getAsJsonObject("next").get("passCheck"), coaching.get("check"))
            assertEquals(before, res("/api/state").getAsJsonObject("plan"))
            val after = res("/api/progress", ProgressChange(next, true)).getAsJsonObject("plan")
            assertNotEquals(next, after.getAsJsonObject("next").get("id").asInt)
            assertEquals(after, res("/api/state").getAsJsonObject("plan"))
            val other = HttpClient.newHttpClient().send(HttpRequest.newBuilder(URI.create("$base/api/state")).build(),
                HttpResponse.BodyHandlers.ofString())
            assertEquals(200, other.statusCode())
            assertFalse(JsonParser.parseString(other.body()).asJsonObject.has("profile"))
            assertEquals(1, java.nio.file.Files.list(tmp).use { it.count().toInt() })
            val uuid = java.util.UUID.fromString(cookies.cookieStore.cookies.first { it.name == "relay" }.value.trim('"'))
            assertTrue(next in FileStates(tmp).get(uuid).done)
        } finally { server.stop(0) }
    }

    @Test fun `HTTP provider contract returns live coaching and falls back honestly on 503 and malformed result`() {
        val fake = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        val mode = java.util.concurrent.atomic.AtomicInteger(0)
        val prompt = java.util.concurrent.atomic.AtomicReference<JsonObject>()
        fake.createContext("/v1/responses") { ex ->
            val request = JsonParser.parseString(ex.requestBody.bufferedReader().readText()).asJsonObject
            prompt.set(request)
            val properties = request.getAsJsonObject("text").getAsJsonObject("format")
                .getAsJsonObject("schema").getAsJsonObject("properties")
            val fixture = if (properties.has("hint")) {
                mapOf("hint" to "Use Kotlin's safe call as you would TypeScript optional chaining.")
            } else {
                mapOf("task" to "Use a sealed result to represent two distinct cases.",
                    "check" to "A unit test covers each case without throwing.")
            }
            val result = when (mode.get()) {
                0 -> gson.toJson(fixture)
                1 -> "{}"
                else -> """{"hint":"Use Kotlin nullable strings here.","check":"Invent a different pass check."}"""
            }
            val output = gson.toJson(mapOf("output" to listOf(
                mapOf("type" to "reasoning"),
                mapOf("type" to "message", "content" to listOf(mapOf("type" to "output_text", "text" to result)))
            ))).toByteArray()
            ex.sendResponseHeaders(if(mode.get()==1) 503 else 200, output.size.toLong())
            ex.responseBody.use { it.write(output) }
        }
        fake.start()
        try {
            val step = requireNotNull(planner.plan(profile).next)
            val coach = OpenAiCoach("test-only-placeholder", endpoint = URI.create("http://127.0.0.1:${fake.address.port}/v1/responses"))
            val live = coach.suggest("Example goal", step, 20)
            assertEquals("live", live.source)
            assertEquals(step.outcome, live.task)
            assertEquals(step.passCheck, live.check)
            assertTrue(live.hint!!.contains("TypeScript"))
            assertFalse(prompt.get().get("store").asBoolean)
            val context = JsonParser.parseString(prompt.get().get("input").asString).asJsonObject
            assertEquals(step.name, context.get("step").asString)
            assertEquals(step.passCheck, context.get("pass_check").asString)
            val genericStep = requireNotNull(planner.plan(profile.copy(goal = "android")).next)
            val generic = coach.suggest("Example goal", genericStep, 20)
            assertEquals("live", generic.source)
            assertEquals("A unit test covers each case without throwing.", generic.check)
            mode.set(1)
            val unavailable = coach.suggest("Example goal", step, 20)
            assertEquals("local", unavailable.source)
            assertEquals(step.passCheck, unavailable.check)
            mode.set(2)
            val invalid = coach.suggest("Example goal", step, 20)
            assertEquals("local", invalid.source)
            assertEquals(step.passCheck, invalid.check)
        } finally { fake.stop(0) }
    }
    @Test fun `local model uses loopback without auth and distinguishes generation from fallback`() {
        val model = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        val incoming = java.util.concurrent.atomic.AtomicReference<JsonObject>()
        val auth = java.util.concurrent.atomic.AtomicReference<String>()
        model.createContext("/v1/chat/completions") { ex ->
            auth.set(ex.requestHeaders.getFirst("Authorization"))
            incoming.set(JsonParser.parseString(ex.requestBody.bufferedReader().readText()).asJsonObject)
            val content = gson.toJson(mapOf("hint" to "Translate TypeScript optional chaining to Kotlin's safe call operator."))
            val body = gson.toJson(mapOf("choices" to listOf(mapOf("message" to mapOf("content" to content))))).toByteArray()
            ex.sendResponseHeaders(200, body.size.toLong())
            ex.responseBody.use { it.write(body) }
        }
        val coach = LocalModelCoach(model.address.port, "fixture")
        model.start()
        val step = requireNotNull(planner.plan(profile).next)
        try {
            val result = coach.suggest("Example goal", step, 20)
            assertEquals("local-model", result.source)
            assertEquals(step.outcome, result.task)
            assertEquals(step.passCheck, result.check)
            assertTrue(result.hint!!.contains("TypeScript"))
            assertNull(auth.get())
            assertEquals("fixture", incoming.get().get("model").asString)
            assertEquals("json_schema", incoming.get().getAsJsonObject("response_format").get("type").asString)
        } finally { model.stop(0) }
        val outage = coach.suggest("Example goal", step, 20)
        assertEquals("local", outage.source)
        assertEquals(step.passCheck, outage.check)
        assertTrue(outage.note!!.contains("unavailable"))
    }
}
