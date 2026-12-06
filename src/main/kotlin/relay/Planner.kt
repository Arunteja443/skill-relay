package relay

import com.google.gson.annotations.SerializedName

data class Skill(val id: Int, val name: String, @SerializedName("parent_id") val parentId: Int?)
data class Experience(val id: Int, val level: Int)
data class Profile(val goal: String, val months: Int, val minutes: Int, val known: List<Experience>,
                   val add: List<Int> = emptyList(), val remove: List<Int> = emptyList())
data class Goal(val id: String, val label: String, val required: List<String>)
data class Credit(val skill: String, val reason: String)
data class Step(val id: Int, val name: String, val minutes: Int, val outcome: String, val transfer: String?, val done: Boolean,
                val passCheck: String? = null, val exerciseFile: String? = null, val checkCommand: String? = null,
                val checkExpected: String? = null, val prerequisite: String? = null, val blockedBy: String? = null,
                @Transient val coachingHint: String? = null) {
    val linkedPractice = exerciseFile == KOTLIN_EXERCISE_FILE && checkCommand != null
}
data class Plan(val steps: List<Step>, val credits: List<Credit>, val next: Step?, val minutesLeft: Int,
                val estimatedSessions: Int, val completedOutsidePlan: Int, val completedOutside: List<String>,
                val scopeNotes: List<String>)

internal const val KOTLIN_EXERCISE_FILE = "src/test/kotlin/relay/exercise/NormalizeEmail.kt"
private const val KOTLIN_CHECK_COMMAND = "./mvnw -q -P kotlin-practice test-compile exec:java"
private const val KOTLIN_CHECK_EXPECTED = "PASS: 8 email normalization cases."
private val kotlinApiExercise = Exercise(
    "Implement normalizeEmail. Trim and lowercase the input. Return null for missing or blank input, " +
        "whitespace inside the address, or anything without exactly one @ and text on both sides.",
    "Run $KOTLIN_CHECK_COMMAND from the project root. Expect $KOTLIN_CHECK_EXPECTED",
    "Start with raw?.trim(). It trims a non-null Kotlin string and returns null for a null input."
)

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
    private val foundations = mapOf(
        "API" to listOf("REST API"),
        "SQL" to listOf("MySQL", "SQLite", "MSSQL", "PostgreSQL")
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
        fun parent(id: Int) = byId.getValue(id).parentId.takeUnless { id == kotlinApiEntry }
        val ordered = linkedSetOf<Int>()
        val visiting = mutableSetOf<Int>()
        fun add(id: Int) {
            if (id in ordered) return
            check(visiting.add(id)) { "Cyclic taxonomy" }
            parent(id)?.let(::add)
            visiting.remove(id)
            ordered.add(id)
        }
        input.forEach(::add)
        fun workingSkill(names: List<String>) = names.firstOrNull { name ->
            byName[name]?.id?.let { (levels[it] ?: 0) >= 2 } == true
        }
        val credits = buildMap {
            for (id in ordered) {
                val name = byId.getValue(id).name
                val level = levels[id]
                val foundation = if (level == null) workingSkill(foundations[name].orEmpty()) else null
                when {
                    level != null && level >= 2 -> put(id, Credit(name, "Marked working or advanced in your profile."))
                    foundation != null -> put(id, Credit(name, "Your working $foundation experience covers the $name basics."))
                }
            }
        }
        val readySkills = done + credits.keys
        val steps = (ordered - credits.keys).map { id ->
            val name = byId.getValue(id).name
            val starter = id == kotlinApiEntry
            val exercise = if (starter) kotlinApiExercise else exercises[name] ?: openPractice(name)
            val prior = workingSkill(transfers[name].orEmpty())
            val minutes = when {
                starter -> 20
                levels[id] == 1 -> 30
                prior != null -> 40
                else -> 60
            }
            val transfer = prior?.let {
                when {
                    starter && it == "TypeScript" -> "TypeScript's optional chaining carries over to Kotlin's safe calls."
                    starter -> "Apply your $it validation experience while practising Kotlin's nullable strings."
                    name == "PostgreSQL" -> "Reuse your $it SQL knowledge. Focus on PostgreSQL's conflict handling."
                    else -> "Reuse your $it experience to get started. Use the exercise to check the target skill."
                }
            }
            Step(id, name, minutes, exercise.task, transfer, id in done, exercise.passCheck,
                exerciseFile = KOTLIN_EXERCISE_FILE.takeIf { starter },
                checkCommand = KOTLIN_CHECK_COMMAND.takeIf { starter },
                checkExpected = KOTLIN_CHECK_EXPECTED.takeIf { starter },
                prerequisite = parent(id)?.let { byId.getValue(it).name },
                blockedBy = generateSequence(parent(id), ::parent)
                    .lastOrNull { it !in readySkills }?.let { byId.getValue(it).name },
                coachingHint = exercise.hint)
        }
        val outside = (done - ordered).mapNotNull { byId[it]?.name }.sorted()
        val scopeNotes = (ordered intersect profile.remove.toSet()).mapNotNull { id ->
            val dependent = ordered.firstOrNull { parent(it) == id } ?: return@mapNotNull null
            "${byId.getValue(id).name} stays because ${byId.getValue(dependent).name} depends on it."
        }
        val remaining = steps.filterNot(Step::done).sumOf(Step::minutes)
        return Plan(steps, credits.values.toList(), steps.firstOrNull { !it.done }, remaining,
            (remaining + profile.minutes - 1) / profile.minutes, outside.size, outside, scopeNotes)
    }
}
