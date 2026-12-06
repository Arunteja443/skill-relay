package relay

import java.time.Clock
import java.time.Duration
import java.time.Instant
import java.util.UUID

internal data class PracticeLink(val command: String, val expiresInSeconds: Long)

internal class PracticeRuns(
    private val planner: Planner,
    private val store: FileStates,
    private val clock: Clock = Clock.systemUTC(),
) {
    private data class Run(val session: UUID, val revision: Long, val stepId: Int, val expires: Instant,
                           val recordedRevision: Long? = null)

    private val lifetime = Duration.ofMinutes(15)
    private val runs = mutableMapOf<UUID, Run>()

    @Synchronized fun link(session: UUID, revision: Long, port: Int): PracticeLink {
        val state = store.get(session)
        val step = currentStep(state, revision)
        val command = requireNotNull(step.checkCommand)
        val now = clock.instant()
        runs.values.removeIf { !it.expires.isAfter(now) || it.session == session }
        if (runs.size >= 1024) throw ProgressConflict("The app has too many active check links. Try again later.")
        val ticket = UUID.randomUUID()
        runs[ticket] = Run(session, revision, step.id, now.plus(lifetime))
        return PracticeLink("$command \"-Drelay.practice.port=$port\" \"-Drelay.practice.ticket=$ticket\"", lifetime.seconds)
    }

    @Synchronized fun complete(ticket: UUID) {
        val run = runs[ticket]?.takeIf { it.expires.isAfter(clock.instant()) }
            ?: throw ProgressConflict("This check link is no longer active. Get a new linked command in Skill Relay.")
        if (run.recordedRevision != null) {
            if (store.get(run.session).revision == run.recordedRevision) return
            throw ProgressConflict("The pass was already recorded. Review the current plan in Skill Relay.")
        }
        val saved = store.update(run.session) { state ->
            val step = currentStep(state, run.revision)
            if (step.id != run.stepId) throw ProgressConflict("The Kotlin step changed. Get a new linked command.")
            state.copy(done = state.done + step.id)
        }
        runs[ticket] = run.copy(recordedRevision = saved.revision)
    }

    private fun currentStep(state: State, revision: Long): Step {
        if (state.revision != revision) throw ProgressConflict("The saved plan changed. Get a new linked command.")
        return state.profile?.let { planner.plan(it, state.done).next }
            ?.takeIf(Step::linkedPractice)
            ?: throw ProgressConflict("Open the Kotlin starter exercise to link a practice check.")
    }
}
