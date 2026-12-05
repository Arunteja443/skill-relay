package relay

import com.google.gson.annotations.SerializedName

data class Skill(val id: Int, val name: String, @SerializedName("parent_id") val parentId: Int?)
data class Experience(val id: Int, val level: Int)
data class Profile(val goal: String, val months: Int, val minutes: Int, val known: List<Experience>,
                   val add: List<Int> = emptyList(), val remove: List<Int> = emptyList())
data class Goal(val id: String, val label: String, val required: List<String>)
data class Credit(val skill: String, val reason: String)
data class Step(val id: Int, val name: String, val minutes: Int, val outcome: String, val transfer: String?, val done: Boolean,
                val passCheck: String? = null)
data class Plan(val steps: List<Step>, val credits: List<Credit>, val next: Step?, val minutesLeft: Int,
                val estimatedSessions: Int, val completedOutsidePlan: Int)

class Planner(val skills: List<Skill>) {
    val goals = listOf(
        Goal("kotlin-api", "Build a Kotlin REST API", listOf("Kotlin", "Git", "REST API", "PostgreSQL", "Automation Testing", "Docker")),
        Goal("android", "Ship a small Android app", listOf("Git", "Kotlin", "Android", "REST API", "Automation Testing")),
        Goal("ai-engineer", "Build an LLM-powered service", listOf("Git", "TypeScript", "REST API", "Prompt Engineering", "OpenAI API", "RAG"))
    )
    private val byId = skills.associateBy(Skill::id)
    private val byName = skills.associateBy(Skill::name)
    private val transfers = mapOf(
        "Kotlin" to listOf("Java", "C#", "TypeScript"),
        "PostgreSQL" to listOf("MySQL", "SQLite", "MSSQL"),
        "Android" to listOf("iOS", "Flutter", "React Native"),
        "Automation Testing" to listOf("Jest", "Playwright", "Cypress")
    )
    private val exercises = mapOf(
        "Kotlin" to "Write a null-safe profile parser; test missing and malformed fields.",
        "REST API" to "Implement a create endpoint and prove its invalid-input response with an integration test.",
        "PostgreSQL" to "Create a progress table and verify unique skill IDs with a repeated write.",
        "Docker" to "Build and start your service from a clean container; check it can restart.",
        "Android" to "Build one screen and verify UI state persists after rotation.",
        "Automation Testing" to "Write a test that fails before your fix, then passes from a clean setup.",
        "OpenAI API" to "Make one model call and exercise timeout and invalid-output fallback."
    )
    fun plan(profile: Profile, done: Set<Int> = emptySet()): Plan {
        val goal = requireNotNull(goals.find { it.id == profile.goal }) { "Choose a supported goal" }
        require(profile.months in 0..600 && profile.minutes in 10..180) { "Use 0–600 months and 10–180 minutes per session" }
        require(profile.known.size <= skills.size && profile.known.all { it.id in byId && it.level in 1..3 } &&
                profile.known.distinctBy(Experience::id).size == profile.known.size) { "Invalid skill profile" }
        require((profile.add + profile.remove).all(byId::containsKey)) { "Unknown skill" }
        val levels = profile.known.associate { it.id to it.level }
        val input = (goal.required.map { byName.getValue(it).id } + profile.add).distinct() - profile.remove.toSet()
        // Kotlin is grouped under Android in the taxonomy, but JVM API practice starts with Kotlin itself.
        val kotlinApiEntry = if (goal.id == "kotlin-api") byName.getValue("Kotlin").id else null
        val ordered = linkedSetOf<Int>()
        val visiting = mutableSetOf<Int>()
        fun add(id: Int) {
            if (id in ordered) return
            check(visiting.add(id)) { "Cyclic taxonomy" }
            if (id != kotlinApiEntry) byId.getValue(id).parentId?.let(::add)
            visiting.remove(id)
            ordered.add(id)
        }
        input.forEach(::add)
        val credits = mutableListOf<Credit>()
        val steps = ordered.mapNotNull { id ->
            val skill = byId.getValue(id)
            val level = levels[id] ?: 0
            if (level >= 2) {
                credits.add(Credit(skill.name, "Already marked working or advanced."))
                null
            } else {
                val prior = transfers[skill.name].orEmpty().firstOrNull { name ->
                    byName[name]?.id?.let { (levels[it] ?: 0) >= 2 } == true
                }
                if (id == kotlinApiEntry) {
                    Step(id, skill.name, 20,
                        "In src/test/kotlin/relay/exercise/NormalizeEmail.kt, implement normalizeEmail. " +
                            "Trim and lowercase the input. Return null for missing or blank input, whitespace inside the address, " +
                            "or anything without exactly one @ and text on both sides.",
                        prior?.let {
                            if (it == "TypeScript") "TypeScript's optional chaining carries over to Kotlin's safe calls."
                            else "Apply your $it experience with input validation and practise Kotlin's nullable strings."
                        },
                        id in done,
                        "Run mvn -q -P kotlin-practice test-compile exec:java from the project root. Expect PASS: 8 email normalization cases.")
                } else {
                    val minutes = when { level == 1 -> 30; prior != null -> 40; else -> 60 }
                    Step(id, skill.name, minutes, exercises[skill.name] ?: "Build a tiny example with ${skill.name} and record how you checked it.",
                        prior?.let { "$it transfers. Skip general repetition, but prove the target skill with the exercise." }, id in done)
                }
            }
        }
        val remaining = steps.filterNot(Step::done).sumOf(Step::minutes)
        return Plan(steps, credits, steps.firstOrNull { !it.done }, remaining,
            (remaining + profile.minutes - 1) / profile.minutes, done.count { id -> steps.none { it.id == id } })
    }
}
