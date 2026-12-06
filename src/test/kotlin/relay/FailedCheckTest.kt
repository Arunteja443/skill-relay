package relay

import com.google.gson.JsonParser
import com.sun.net.httpserver.HttpServer
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test
import java.net.InetSocketAddress
import java.util.concurrent.atomic.AtomicReference

class FailedCheckTest {
    @Test fun `reports round trip with known evidence or a withheld value`() {
        val normalize = emailCases.first { it.id == "normalize" }
        val trimmed = parseFailureReport(normalize.failureReport("ADA@Example.com"))
        assertEquals("\"ADA@Example.com\"", trimmed.actual)
        assertEquals("\"ada@example.com\"", trimmed.advice().expected)
        assertTrue(trimmed.advice().builtIn.contains("The outer spaces are gone"))
        val withheld = normalize.failureReport("arbitrary learner output")
        assertFalse(withheld.contains("arbitrary"))
        assertEquals("Another string (value withheld)", parseFailureReport(withheld).actual)
        val nullable = emailCases.first { it.id == "null-input" }
        assertEquals("Threw an exception", parseFailureReport(nullable.exceptionReport()).actual)
    }

    @Test fun `unknown reports and passing observations do not produce advice`() {
        for (bad in listOf("some log", "SKILL_RELAY_FAIL v2 extra-at unchanged", "SKILL_RELAY_FAIL v1 extra-at spurious",
            "SKILL_RELAY_FAIL v1 extra-at null", "SKILL_RELAY_FAIL v1 normalize trimmed-lowercased",
            "SKILL_RELAY_FAIL v1 extra-at unchanged\nmore output")) {
            assertThrows(IllegalArgumentException::class.java) { parseFailureReport(bad) }
        }
    }

    @Test fun `model selects an allowed probe and invalid replies and outages retain a case hint`() {
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        val response = AtomicReference("""{"choice":"A"}""")
        val finishReason = AtomicReference("\"stop\"")
        val request = AtomicReference("")
        server.createContext("/v1/chat/completions") { exchange ->
            request.set(exchange.requestBody.bufferedReader().use { it.readText() })
            val reply = """{"choices":[{"finish_reason":${finishReason.get()},"message":{"content":${gson.toJson(response.get())}}}]}""".toByteArray()
            exchange.sendResponseHeaders(200, reply.size.toLong())
            exchange.responseBody.use { it.write(reply) }
        }
        val coach = LocalModelCoach(server.address.port, "fixture")
        val failure = parseFailureReport("SKILL_RELAY_FAIL v1 extra-at unchanged")
        server.start()
        try {
            val live = coach.diagnose(failure, "I unpack the split into two parts.")
            assertEquals("local-model", live.source)
            assertEquals("split-size", live.probe?.id)
            assertEquals(failure.case.hint, live.builtIn)
            val messages = JsonParser.parseString(request.get()).asJsonObject.getAsJsonArray("messages")
            val context = messages.last().asJsonObject.get("content").asString
            assertFalse(context.contains("ada@@example.com"))
            assertTrue(context.contains("I unpack the split"))
            assertTrue(context.contains("developer uses split"))
            finishReason.set("null")
            assertEquals("split-size", coach.diagnose(failure, "split").probe?.id)
            finishReason.set("\"length\"")
            assertNull(coach.diagnose(failure, "split").probe)
            finishReason.set("\"stop\"")
            response.set("""{"choice":"N"}""")
            assertEquals("local", coach.diagnose(failure, "I don't know").source)
            response.set("""{"choice":"Z"}""")
            assertEquals("local", coach.diagnose(failure, "split").source)
            response.set("""{"choice":"A""")
            assertNull(coach.diagnose(failure, "split").probe)
            assertTrue(coach.diagnose(failure, "").note!!.contains("what you tried"))
        } finally {
            server.stop(0)
        }
        val offline = coach.diagnose(failure, "I unpack the split into two parts.")
        assertEquals("local", offline.source)
        assertEquals(failure.case.hint, offline.builtIn)
        assertEquals("\"ada@@example.com\"", offline.actual)
    }
}
