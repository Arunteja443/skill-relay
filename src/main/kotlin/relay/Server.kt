package relay

import com.google.gson.Gson
import com.google.gson.JsonArray
import com.google.gson.JsonParseException
import com.google.gson.JsonParser
import com.google.gson.reflect.TypeToken
import com.sun.net.httpserver.HttpExchange
import com.sun.net.httpserver.HttpServer
import java.net.InetSocketAddress
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption
import java.util.UUID
import java.util.concurrent.Executors
import java.util.concurrent.Semaphore

data class SavedScope(val add: List<Int>, val remove: List<Int>)
data class State(val profile: Profile? = null, val done: Set<Int> = emptySet(),
                 val scopes: Map<String, SavedScope>? = null, val revision: Long = 0)
data class ProgressChange(val id: Int, val done: Boolean, val expectedGoal: String? = null,
                          val expectedRevision: Long? = null)

private const val SESSION_IDLE_SECONDS = 90 * 24 * 60 * 60
internal class ProgressConflict(message: String) : RuntimeException(message)

private fun State.savedScopes(): Map<String, SavedScope> {
    val current = profile ?: return scopes.orEmpty()
    return scopes.orEmpty() + (current.goal to SavedScope(current.add, current.remove))
}

val gson = Gson()
fun loadPlanner(): Planner {
    val graph = object {}.javaClass.getResourceAsStream("/skills.json")!!.bufferedReader().use {
        gson.fromJson<List<Skill>>(it, object : TypeToken<List<Skill>>() {}.type)
    }
    return Planner(graph.sortedBy(Skill::name))
}

class FileStates(private val directory: Path) {
    @Synchronized fun get(id: UUID): State {
        val target = directory.resolve("$id.json")
        if (!Files.exists(target)) return State()
        val saved = Files.newBufferedReader(target).use { JsonParser.parseReader(it).asJsonObject }
        val profile = saved.get("profile")?.takeUnless { it.isJsonNull }?.asJsonObject
        if (profile != null) {
            for (field in listOf("add", "remove")) {
                if (profile.get(field)?.isJsonNull != false) profile.add(field, JsonArray())
            }
        }
        return gson.fromJson(saved, State::class.java)
    }

    @Synchronized fun update(id: UUID, change: (State) -> State): State {
        val before = get(id)
        val changed = change(before)
        if (changed == before) return before
        val state = changed.copy(revision = before.revision + 1)
        Files.createDirectories(directory)
        val temp = Files.createTempFile(directory, "pending-", ".tmp")
        try {
            Files.writeString(temp, gson.toJson(state))
            val target = directory.resolve("$id.json")
            try {
                Files.move(temp, target, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
            } catch (_: java.nio.file.AtomicMoveNotSupportedException) {
                Files.move(temp, target, StandardCopyOption.REPLACE_EXISTING)
            }
        } finally { Files.deleteIfExists(temp) }
        return state
    }
}

fun makeServer(address: InetSocketAddress, planner: Planner, store: FileStates, coach: Coach): HttpServer {
    val server = HttpServer.create(address, 0)
    val coachingSlots = Semaphore(2)
    val practiceRuns = PracticeRuns(planner, store)
    fun <T> coachWhenReady(onBusy: () -> T, operation: () -> T): T {
        if (!coachingSlots.tryAcquire()) return onBusy()
        try {
            return operation()
        } finally {
            coachingSlots.release()
        }
    }
    server.executor = Executors.newFixedThreadPool(8) { r -> Thread(r, "relay-request").apply { isDaemon = true } }
    server.createContext("/") { ex ->
        fun reply(status: Int, value: ByteArray, type: String) {
            ex.responseHeaders.set("Content-Type", type)
            ex.responseHeaders.set("X-Content-Type-Options", "nosniff")
            ex.responseHeaders.set("Content-Security-Policy", "default-src 'self'; frame-ancestors 'none'; base-uri 'none'; form-action 'self'")
            ex.responseHeaders.set("Referrer-Policy", "no-referrer")
            ex.responseHeaders.set("Cache-Control", "no-store")
            ex.sendResponseHeaders(status, value.size.toLong())
            ex.responseBody.use { it.write(value) }
        }
        fun json(status: Int, body: Any) = reply(status, gson.toJson(body).toByteArray(), "application/json; charset=UTF-8")
        fun error(status: Int, message: String) = json(status, mapOf("error" to message))
        fun readBody(): String {
            require(ex.requestHeaders.getFirst("Content-Type")?.substringBefore(';')?.trim() == "application/json") { "Use application/json" }
            return ex.requestBody.readNBytes(32769).also { require(it.size <= 32768) { "Request too large" } }.decodeToString()
        }
        fun profileBody(input: com.google.gson.JsonObject): Profile {
            fun int(name: String, from: com.google.gson.JsonObject = input) =
                from.getAsJsonPrimitive(name)?.takeIf { it.isNumber }?.asString?.toIntOrNull()
                    ?: throw IllegalArgumentException("Invalid $name")
            fun ids(name: String) = input.getAsJsonArray(name)?.map {
                it.asJsonPrimitive.takeIf { p -> p.isNumber }?.asString?.toIntOrNull()
                    ?: throw IllegalArgumentException("Invalid $name")
            }.orEmpty()
            val known = input.getAsJsonArray("known")?.map {
                val item = it.asJsonObject
                Experience(int("id", item), int("level", item))
            }.orEmpty()
            return Profile(input.getAsJsonPrimitive("goal")?.takeIf { it.isString }?.asString.orEmpty(),
                int("months"), int("minutes"), known, ids("add"), ids("remove"))
        }
        fun revision(input: com.google.gson.JsonObject): Long? = input.get("expectedRevision")?.let {
            require(it.isJsonPrimitive && it.asJsonPrimitive.isNumber) { "Invalid plan revision" }
            requireNotNull(it.asString.toLongOrNull()?.takeIf { number -> number >= 0 }) { "Invalid plan revision" }
        }
        fun snapshot(state: State) = mapOf("profile" to state.profile,
            "plan" to state.profile?.let { planner.plan(it, state.done) }, "scopes" to state.savedScopes(),
            "revision" to state.revision)
        try {
            val path = ex.requestURI.path
            val method = ex.requestMethod
            val boundPort = server.address.port
            val allowedHosts = setOf("127.0.0.1:$boundPort", "localhost:$boundPort")
            if (ex.requestHeaders.getFirst("Host") !in allowedHosts) {
                error(403, "Use the local app address")
            } else if (path == "/api/catalog" && method == "GET") {
                json(200, mapOf("skills" to planner.skills, "goals" to planner.goals,
                    "failedCheckModel" to (coach is LocalModelCoach), "warmup" to warmupRounds))
            } else if (path == "/api/warmup" && method == "POST") {
                val input = JsonParser.parseString(readBody()).asJsonObject
                fun choice(name: String) = requireNotNull(input.getAsJsonPrimitive(name)?.takeIf { it.isString }) {
                    "Choose a warm-up round and expression."
                }.asString
                val useModel = input.get("useModel")?.let {
                    require(it.isJsonPrimitive && it.asJsonPrimitive.isBoolean) { "Choose whether to use the model." }
                    it.asBoolean
                } ?: false
                val result = checkWarmup(choice("round"), choice("option")) { failure, approach ->
                    if (!useModel) failure.advice()
                    else coachWhenReady({ failure.advice("The coach is busy. Here is the built-in hint.") }) {
                        coach.diagnose(failure, approach)
                    }
                }
                json(200, result)
            } else if (path == "/api/practice/pass" && method == "POST") {
                val input = JsonParser.parseString(readBody()).asJsonObject
                val token = requireNotNull(input.getAsJsonPrimitive("ticket")?.takeIf { it.isString }?.asString) {
                    "Use the linked command from Skill Relay."
                }
                practiceRuns.complete(UUID.fromString(token))
                json(200, mapOf("recorded" to true))
            } else if (path.startsWith("/api/")) {
                val session = ex.requestHeaders["Cookie"].orEmpty().flatMap { it.split(';') }.map(String::trim)
                    .firstOrNull { it.startsWith("relay=") }?.substringAfter("=")?.let {
                        runCatching { UUID.fromString(it.trim('"')) }.getOrNull()
                    } ?: UUID.randomUUID()
                ex.responseHeaders.add("Set-Cookie", "relay=$session; HttpOnly; SameSite=Strict; Path=/; Max-Age=$SESSION_IDLE_SECONDS")
                when (path to method) {
                    "/api/state" to "GET" -> json(200, snapshot(store.get(session)))
                    "/api/profile" to "POST" -> {
                        val input = JsonParser.parseString(readBody()).asJsonObject
                        val profile = profileBody(input)
                        val expectedRevision = revision(input)
                        planner.plan(profile)
                        json(200, snapshot(store.update(session) { state ->
                            if (expectedRevision == null && state.profile != null) {
                                throw ProgressConflict("Reload Skill Relay to save with the current plan revision.")
                            }
                            if (expectedRevision != null && expectedRevision != state.revision) {
                                throw ProgressConflict("The saved plan changed. Review your edits before saving again.")
                            }
                            state.copy(profile = profile, scopes = state.savedScopes() +
                                (profile.goal to SavedScope(profile.add, profile.remove)))
                        }))
                    }
                    "/api/practice/link" to "POST" -> {
                        val input = JsonParser.parseString(readBody()).asJsonObject
                        val expectedRevision = requireNotNull(revision(input)) { "Choose the current saved plan." }
                        json(200, practiceRuns.link(session, expectedRevision, boundPort))
                    }
                    "/api/progress" to "POST" -> {
                        val raw = com.google.gson.JsonParser.parseString(readBody()).asJsonObject
                        require(raw.getAsJsonPrimitive("done")?.isBoolean == true &&
                            raw.getAsJsonPrimitive("id")?.let { it.isNumber && it.asString.toIntOrNull() != null } == true) { "Choose a step and progress state" }
                        val change = gson.fromJson(raw, ProgressChange::class.java).copy(expectedRevision = revision(raw))
                        json(200, snapshot(store.update(session) { state ->
                            val profile = state.profile ?: throw ProgressConflict("Save a profile before recording progress.")
                            if (change.expectedGoal != null && change.expectedGoal != profile.goal) {
                                throw ProgressConflict("The saved goal changed. Review the current plan before recording progress.")
                            }
                            if (change.expectedRevision != null && change.expectedRevision != state.revision) {
                                throw ProgressConflict("The saved plan changed. Review it before recording progress.")
                            }
                            val current = planner.plan(profile, state.done)
                            val step = current.steps.find { it.id == change.id }
                                ?: throw ProgressConflict("That step is outside the saved plan.")
                            if (change.done && !step.done && current.next?.id != step.id) {
                                throw ProgressConflict("Complete the current next step before this one.")
                            }
                            if (change.done && !step.done && step.linkedPractice) {
                                throw ProgressConflict("Run the linked Kotlin check to complete this step.")
                            }
                            state.copy(done = if (change.done) state.done + change.id else state.done - change.id)
                        }))
                    }
                    "/api/coach" to "POST" -> {
                        readBody()
                        val state = store.get(session)
                        val profile = requireNotNull(state.profile) { "Save a profile first" }
                        val step = requireNotNull(planner.plan(profile, state.done).next) { "No incomplete step" }
                        val result = coachWhenReady({
                            fallback(step, "The coach is busy. Here is the built-in exercise and hint.")
                        }) {
                            coach.suggest(planner.goals.first { it.id == profile.goal }.label, step, profile.minutes)
                        }
                        json(200, mapOf("stepId" to step.id, "coaching" to result))
                    }
                    "/api/check-coach" to "POST" -> {
                        val input = JsonParser.parseString(readBody()).asJsonObject
                        fun text(name: String, limit: Int): String? = input.get(name)?.let { value ->
                            require(value.isJsonPrimitive && value.asJsonPrimitive.isString && value.asString.length <= limit) {
                                "Use one short line for the $name."
                            }
                            value.asString.also { require(it.none(Char::isISOControl)) { "Use one line for the $name." } }
                        }
                        val failure = parseFailureReport(requireNotNull(text("report", 100)) { "Paste a failed check report." })
                        val approach = text("approach", 200)?.trim().orEmpty()
                        val stepId = requireNotNull(input.getAsJsonPrimitive("stepId")?.takeIf { it.isNumber }
                            ?.asString?.toIntOrNull()) { "Choose the Kotlin starter step." }
                        val useModel = input.get("useModel")?.let {
                            require(it.isJsonPrimitive && it.asJsonPrimitive.isBoolean) { "Choose whether to use the model." }
                            it.asBoolean
                        } ?: true
                        val state = store.get(session)
                        val profile = requireNotNull(state.profile) { "Save a profile first." }
                        val step = planner.plan(profile, state.done).next
                            ?.takeIf { it.id == stepId && it.linkedPractice }
                            ?: throw ProgressConflict("Open the Kotlin starter exercise to coach a failed check.")
                        val result = if (!useModel) failure.advice() else coachWhenReady({
                            failure.advice("The coach is busy. Here is the built-in hint.")
                        }) {
                            coach.diagnose(failure, approach)
                        }
                        json(200, mapOf("stepId" to step.id, "check" to step.passCheck, "advice" to result))
                    }
                    else -> error(404, "Not found")
                }
            } else if (method == "GET") {
                val assets = mapOf("/" to ("mailroom.html" to "text/html"), "/workspace" to ("index.html" to "text/html"),
                    "/mailroom.css" to ("mailroom.css" to "text/css"), "/mailroom.js" to ("mailroom.js" to "text/javascript"),
                    "/dot.jpg" to ("dot.jpg" to "image/jpeg"), "/app.js" to ("app.js" to "text/javascript"),
                    "/style.css" to ("style.css" to "text/css"))
                val asset = assets[path]
                if (asset == null) error(404, "Not found") else {
                    val bytes = object {}.javaClass.getResourceAsStream("/web/${asset.first}")!!.use { it.readAllBytes() }
                    reply(200, bytes, if (asset.second.startsWith("text/")) "${asset.second}; charset=UTF-8" else asset.second)
                }
            } else error(405, "Method not allowed")
        } catch (e: ProgressConflict) { error(409, e.message ?: "The saved plan changed")
        } catch (e: IllegalArgumentException) { error(400, e.message ?: "Invalid input")
        } catch (_: JsonParseException) { error(400, "Invalid JSON")
        } catch (_: IllegalStateException) { error(400, "Invalid input")
        } catch (_: ClassCastException) { error(400, "Invalid input")
        } catch (_: Exception) { error(500, "Could not complete request")
        } finally { ex.close() }
    }
    return server
}
fun main() {
    val port = System.getenv("PORT")?.toIntOrNull() ?: 8080
    val root = Path.of(System.getenv("RELAY_DATA") ?: "data")
    val localModel = System.getenv("RELAY_LOCAL_MODEL")
    val coach = if (!localModel.isNullOrBlank()) {
        val rawPort = System.getenv("RELAY_LOCAL_MODEL_PORT") ?: "11434"
        LocalModelCoach(requireNotNull(rawPort.toIntOrNull()) { "Set a valid RELAY_LOCAL_MODEL_PORT" }, localModel)
    } else {
        OpenAiCoach(System.getenv("OPENAI_API_KEY"), System.getenv("OPENAI_MODEL") ?: "gpt-4.1-mini")
    }
    val server = makeServer(InetSocketAddress("127.0.0.1", port), loadPlanner(), FileStates(root), coach)
    server.start()
    println("Skill Relay: http://127.0.0.1:${server.address.port}")
}
