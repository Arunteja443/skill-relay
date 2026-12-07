package relay

import com.google.gson.JsonObject
import com.google.gson.JsonParser
import com.sun.net.httpserver.HttpServer
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import relay.exercise.checkNormalization
import java.net.CookieManager
import java.net.InetSocketAddress
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.nio.file.Path
import java.time.Clock
import java.time.Instant
import java.time.ZoneId
import java.time.ZoneOffset
import java.util.UUID
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit.SECONDS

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
                assertTrue(step.passCheck?.isNotBlank() == true, "Missing a check for ${step.name}")
                assertTrue(step.coachingHint?.isNotBlank() == true, "Missing a hint for ${step.name}")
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
            assertTrue(next.exerciseFile!!.endsWith("NormalizeEmail.kt"))
            assertEquals("./mvnw -q -P kotlin-practice test-compile exec:java", next.checkCommand)
            assertTrue(next.passCheck!!.contains("-P kotlin-practice test-compile exec:java"))
            assertTrue(next.passCheck.contains("PASS: 8 email normalization cases"))
            assertFalse(plan.steps.any { it.id == skill("Android") })
            assertEquals(1, plan.completedOutsidePlan)
            assertEquals(listOf("Android"), plan.completedOutside)
        }
        val knownKotlin = profile.copy(known = profile.known + Experience(skill("Kotlin"), 2))
        assertTrue(planner.plan(knownKotlin).credits.any { it.skill == "Kotlin" })
    }

    @Test fun `foundational credits explain their evidence and respect an explicit starting level`() {
        val learner = profile.copy(known = profile.known + Experience(skill("REST API"), 2))
        val plan = planner.plan(learner)
        assertTrue(plan.credits.first { it.skill == "API" }.reason.contains("REST API"))
        assertTrue(plan.credits.first { it.skill == "SQL" }.reason.contains("MySQL"))
        assertTrue(plan.steps.any { it.name == "PostgreSQL" && !it.done })
        val introduced = learner.copy(known = learner.known + Experience(skill("SQL"), 1))
        assertTrue(planner.plan(introduced).steps.any { it.name == "SQL" })
        assertFalse(planner.plan(introduced).credits.any { it.skill == "SQL" })
    }

    @Test fun `an added skill outside the curated catalog has an evidence check and a local hint`() {
        val extraSkill = planner.skills.first { it.name !in exercises && it.parentId == null }
        val step = planner.plan(profile.copy(add = listOf(extraSkill.id))).steps.first { it.id == extraSkill.id }
        assertTrue(step.outcome.contains(extraSkill.name))
        assertTrue(step.outcome.contains("normal case and an edge case"))
        val local = fallback(step, "Offline fixture.")
        assertEquals(step.passCheck, local.check)
        assertTrue(local.check.contains("Run both cases"))
        assertTrue(local.hint!!.contains(extraSkill.name))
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
        assertEquals(listOf("Kotlin"), away.completedOutside)
        assertTrue(planner.plan(profile, done).steps.first { it.id in done }.done)
        val knownKotlin = profile.copy(known = profile.known + Experience(skill("Kotlin"), 2))
        assertTrue(planner.plan(knownKotlin, done).completedOutside.isEmpty())
    }

    @Test fun `excluding a required parent retains it`() {
        val kotlin = planner.skills.first { it.name == "Kotlin" }
        val parent = requireNotNull(kotlin.parentId)
        val plan = planner.plan(profile.copy(goal = "android", remove = listOf(parent)))
        assertTrue(plan.steps.any { it.id == parent } || plan.credits.any { it.skill == planner.skills.first { s -> s.id == parent }.name })
        assertEquals(listOf("Android stays because Kotlin depends on it."), plan.scopeNotes)
    }

    @Test fun `reopened prerequisites visibly block downstream practice while retaining completions`() {
        val androidPlan = profile.copy(goal = "android")
        val priorKotlinCompletion = setOf(skill("Kotlin"))
        val reopened = planner.plan(androidPlan, priorKotlinCompletion)
        assertEquals("Android", reopened.next?.name)
        val kotlin = reopened.steps.first { it.name == "Kotlin" }
        assertEquals("Android", kotlin.blockedBy)
        assertTrue(kotlin.done)
        val restored = planner.plan(androidPlan, priorKotlinCompletion + skill("Android"))
        assertNull(restored.steps.first { it.name == "Kotlin" }.blockedBy)
        assertTrue(restored.steps.first { it.name == "Kotlin" }.done)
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
        fun edit(profile: Profile, revision: Long) = gson.toJsonTree(profile).asJsonObject.apply {
            addProperty("expectedRevision", revision)
        }
        try {
            assertTrue(req("/").body().contains("Night Mail"))
            assertTrue(req("/workspace").body().contains("Trace the bug"))
            assertEquals(200, req("/mailroom.js").statusCode())
            assertEquals(200, req("/mailroom.css").statusCode())
            assertTrue(req("/app.js").body().contains("api/"))
            assertTrue(res("/api/catalog").getAsJsonArray("skills").size() > 70)
            assertEquals(400, req("/api/profile", mapOf("goal" to "kotlin-api", "minutes" to 20)).statusCode())
            assertEquals(400, req("/api/profile", profile.copy(minutes = 2)).statusCode())
            val empty = res("/api/state")
            val normalization = mapOf("round" to "normalize", "option" to "discard")
            val failedWarmup = res("/api/warmup", normalization)
            assertEquals("local", failedWarmup.getAsJsonObject("advice").get("source").asString)
            val failure = failedWarmup.getAsJsonArray("checks").first().asJsonObject
            assertFalse(failure.get("passed").asBoolean)
            assertEquals("\"ADA@Example.com\"", failure.get("actual").asString)
            val events = failure.getAsJsonArray("events").map { it.asJsonObject }
            assertEquals(listOf("trim()", "lowercase()", "also keeps its receiver"), events.map { it.get("label").asString })
            assertEquals("\"ada@example.com\"", events[1].get("value").asString)
            assertEquals(failure.get("actual"), events.last().get("value"))
            assertEquals("local", res("/api/warmup", normalization + ("useModel" to true))
                .getAsJsonObject("advice").get("source").asString)
            val separator = mapOf("round" to "separator", "option" to "contains")
            val rejected = res("/api/warmup", separator)
            val mail = rejected.getAsJsonArray("checks").map { it.asJsonObject }.associateBy { it.get("label").asString }
            assertTrue(mail.getValue("Spaces and capitals").get("passed").asBoolean)
            assertTrue(mail.getValue("No separator").get("passed").asBoolean)
            val extra = mail.getValue("Two separators")
            assertEquals("null", extra.get("expected").asString)
            assertNotEquals("null", extra.get("actual").asString)
            assertEquals("null", rejected.getAsJsonObject("advice").get("expected").asString)
            assertEquals(400, req("/api/warmup", separator + ("option" to "unrecognized")).statusCode())
            assertEquals(400, req("/api/warmup", normalization + ("useModel" to "true")).statusCode())
            for (spec in listOf(normalization + ("option" to "both"), separator + ("option" to "count"))) {
                val passed = res("/api/warmup", spec)
                assertFalse(passed.has("advice"))
                assertTrue(passed.getAsJsonArray("checks").all { it.asJsonObject.get("passed").asBoolean })
            }
            assertEquals(empty, res("/api/state"))
            val uuidCookie = res("/api/state")
            assertTrue(uuidCookie.getAsJsonObject("scopes").keySet().isEmpty())
            val uuid = java.util.UUID.fromString(cookies.cookieStore.cookies.first { it.name == "relay" }.value.trim('"'))
            val refreshed = req("/api/state").headers().firstValue("Set-Cookie").orElseThrow()
            assertTrue(refreshed.startsWith("relay=$uuid;"))
            assertTrue(refreshed.contains("Max-Age=7776000"))
            val legacy = gson.toJsonTree(State(profile = profile)).asJsonObject
            legacy.remove("revision")
            legacy.getAsJsonObject("profile").remove("add")
            legacy.getAsJsonObject("profile").remove("remove")
            java.nio.file.Files.writeString(tmp.resolve("$uuid.json"), gson.toJson(legacy))
            assertTrue(res("/api/state").getAsJsonObject("profile").getAsJsonArray("remove").isEmpty)
            val scopedProfile = profile.copy(add = listOf(skill("Linux")), remove = listOf(skill("Docker")))
            java.nio.file.Files.writeString(tmp.resolve("$uuid.json"), gson.toJson(State(profile = scopedProfile)))
            val migrated = res("/api/state")
            assertEquals(0, migrated.get("revision").asInt)
            val savedApiScope = migrated.getAsJsonObject("scopes").getAsJsonObject("kotlin-api")
            assertEquals(skill("Linux"), savedApiScope.getAsJsonArray("add").single().asInt)
            val before = migrated.getAsJsonObject("plan")
            val next = before.getAsJsonObject("next").get("id").asInt
            val later = before.getAsJsonArray("steps").last().asJsonObject.get("id").asInt
            assertEquals(skill("Kotlin"), next)
            assertEquals(409, req("/api/progress", ProgressChange(later, true)).statusCode())
            assertEquals(409, req("/api/progress", ProgressChange(next, true, expectedGoal = "android")).statusCode())
            val coaching = res("/api/coach", emptyMap<String, String>()).getAsJsonObject("coaching")
            assertEquals("local", coaching.get("source").asString)
            assertEquals(before.getAsJsonObject("next").get("passCheck"), coaching.get("check"))
            assertTrue(coaching.get("hint").asString.contains("raw?.trim()"))
            assertEquals(before, res("/api/state").getAsJsonObject("plan"))
            val failedCheck = mapOf("report" to "SKILL_RELAY_FAIL v1 extra-at unchanged",
                "approach" to "I used contains('@').", "stepId" to next)
            val diagnosis = res("/api/check-coach", failedCheck)
            assertEquals(before.getAsJsonObject("next").get("passCheck"), diagnosis.get("check"))
            assertEquals("local", diagnosis.getAsJsonObject("advice").get("source").asString)
            assertEquals("null", diagnosis.getAsJsonObject("advice").get("expected").asString)
            assertEquals(400, req("/api/check-coach", mapOf("report" to "paste of an unrelated log")).statusCode())
            assertEquals(409, req("/api/check-coach", failedCheck + ("stepId" to later)).statusCode())
            val preview = res("/api/check-coach", failedCheck + ("useModel" to false))
            assertEquals(diagnosis.getAsJsonObject("advice").get("builtIn"), preview.getAsJsonObject("advice").get("builtIn"))
            assertEquals(before, res("/api/state").getAsJsonObject("plan"))
            assertEquals(409, req("/api/progress", ProgressChange(next, true)).statusCode())
            val stale = res("/api/state")
            val staleLink = res("/api/practice/link", mapOf("expectedRevision" to stale.get("revision").asLong))
            val staleTicket = staleLink.get("command").asString.substringAfter("-Drelay.practice.ticket=").trimEnd('"')
            val updated = res("/api/profile", edit(scopedProfile.copy(add = listOf(skill("Linux"), skill("Bash"))),
                stale.get("revision").asLong))
            assertEquals(409, req("/api/profile", edit(scopedProfile.copy(minutes = 30), stale.get("revision").asLong)).statusCode())
            assertEquals(409, req("/api/profile", scopedProfile).statusCode())
            assertEquals(409, req("/api/practice/pass", mapOf("ticket" to staleTicket)).statusCode())
            assertEquals(updated, res("/api/state"))
            val beforeLink = res("/api/profile", edit(scopedProfile, updated.get("revision").asLong))
            val link = res("/api/practice/link", mapOf("expectedRevision" to beforeLink.get("revision").asLong))
            val ticket = link.get("command").asString.substringAfter("-Drelay.practice.ticket=").trimEnd('"')
            val port = server.address.port.toString()
            assertThrows(IllegalStateException::class.java) { checkNormalization({ it }, port, ticket) }
            assertEquals(beforeLink, res("/api/state"))
            checkNormalization({ raw ->
                raw?.trim()?.lowercase()?.takeIf { value ->
                    val parts = value.split('@')
                    parts.size == 2 && parts.all(String::isNotEmpty) && value.none(Char::isWhitespace)
                }
            }, port, ticket)
            val passed = res("/api/state")
            val after = passed.getAsJsonObject("plan")
            assertNotEquals(next, after.getAsJsonObject("next").get("id").asInt)
            assertEquals(200, req("/api/practice/pass", mapOf("ticket" to ticket)).statusCode())
            assertEquals(passed, res("/api/state"))
            assertEquals(409, req("/api/check-coach", failedCheck).statusCode())
            assertEquals(after, res("/api/state").getAsJsonObject("plan"))
            val away = res("/api/profile", edit(profile.copy(goal = "ai-engineer"), passed.get("revision").asLong))
            assertEquals(409, req("/api/practice/pass", mapOf("ticket" to ticket)).statusCode())
            assertEquals("Kotlin", away.getAsJsonObject("plan").getAsJsonArray("completedOutside").single().asString)
            assertEquals(savedApiScope, away.getAsJsonObject("scopes").getAsJsonObject("kotlin-api"))
            val returned = res("/api/profile", edit(scopedProfile, away.get("revision").asLong))
            assertEquals(after, returned.getAsJsonObject("plan"))
            assertEquals(returned.getAsJsonObject("scopes"), res("/api/state").getAsJsonObject("scopes"))
            val other = HttpClient.newHttpClient().send(HttpRequest.newBuilder(URI.create("$base/api/state")).build(),
                HttpResponse.BodyHandlers.ofString())
            assertEquals(200, other.statusCode())
            assertFalse(JsonParser.parseString(other.body()).asJsonObject.has("profile"))
            assertEquals(1, java.nio.file.Files.list(tmp).use { it.count().toInt() })
            assertTrue(next in FileStates(tmp).get(uuid).done)
        } finally { server.stop(0) }
    }

    @Test fun `practice links expire without recording progress`() {
        val storage = FileStates(tmp)
        val session = UUID.randomUUID()
        val saved = storage.update(session) { it.copy(profile = profile) }
        var now = Instant.EPOCH
        val clock = object : Clock() {
            override fun getZone(): ZoneId = ZoneOffset.UTC
            override fun withZone(zone: ZoneId): Clock = fixed(now, zone)
            override fun instant(): Instant = now
        }
        val runs = PracticeRuns(planner, storage, clock)
        val earlier = runs.link(session, saved.revision, 8080)
        val link = runs.link(session, saved.revision, 8080)
        val replaced = UUID.fromString(earlier.command.substringAfter("-Drelay.practice.ticket=").trimEnd('"'))
        assertThrows(ProgressConflict::class.java) { runs.complete(replaced) }
        now = now.plusSeconds(link.expiresInSeconds)
        val ticket = UUID.fromString(link.command.substringAfter("-Drelay.practice.ticket=").trimEnd('"'))
        assertThrows(ProgressConflict::class.java) { runs.complete(ticket) }
        assertEquals(saved, storage.get(session))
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
            val context = prompt.get().get("input").asString
            assertTrue(context.contains("raw?.trim()"))
            assertTrue(context.contains("TypeScript"))
            val genericStep = step.copy(passCheck = null, coachingHint = null)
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
        assertTrue(outage.hint!!.contains("raw?.trim()"))
        assertTrue(outage.note!!.contains("unavailable"))
    }

    @Test fun `busy coach returns the built-in check without delaying state reads`() {
        val started = CountDownLatch(2)
        val release = CountDownLatch(1)
        val server = makeServer(InetSocketAddress("127.0.0.1", 0), planner, FileStates(tmp), Coach { _, step, _ ->
            started.countDown()
            check(release.await(10, SECONDS))
            fallback(step, "Finished fixture request.")
        })
        server.start()
        val base = "http://127.0.0.1:${server.address.port}"
        val client = HttpClient.newBuilder().cookieHandler(CookieManager()).build()
        fun post(route: String, body: Any) = HttpRequest.newBuilder(URI.create("$base/api/$route"))
            .header("Content-Type", "application/json").POST(HttpRequest.BodyPublishers.ofString(gson.toJson(body))).build()
        val response = HttpResponse.BodyHandlers.ofString()
        try {
            assertEquals(200, client.send(post("profile", profile), response).statusCode())
            val coach = post("coach", emptyMap<String, String>())
            val pending = List(2) { client.sendAsync(coach, response) }
            assertTrue(started.await(5, SECONDS))
            val busy = client.sendAsync(coach, response).get(3, SECONDS)
            assertEquals(200, busy.statusCode())
            val coaching = JsonParser.parseString(busy.body()).asJsonObject.getAsJsonObject("coaching")
            assertEquals("local", coaching.get("source").asString)
            assertTrue(coaching.get("note").asString.contains("busy"))
            assertEquals(planner.plan(profile).next?.passCheck, coaching.get("check").asString)
            val state = HttpRequest.newBuilder(URI.create("$base/api/state")).build()
            assertEquals(200, client.sendAsync(state, response).get(3, SECONDS).statusCode())
            release.countDown()
            pending.forEach { assertEquals(200, it.get(3, SECONDS).statusCode()) }
        } finally {
            release.countDown()
            server.stop(0)
        }
    }
}
