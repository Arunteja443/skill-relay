# Work log
Adapted from the official starter template. All entries are about the build, not personal data.

| | |
|---|---|
| Stack | Kotlin/JVM 17, Maven; small HTML/CSS/JS client |
| Interface | Local browser and JSON API |
| Coding agent | ChatGPT coding assistant in the owner's session; generated prototype after the owner approved starting |
| Runtime LLM | OpenAI Responses or a loopback Chat Completions server; deterministic fallback |
| Extensions | Transfer-credit explanations and catch-up view |

## Decisions

### D1. Make the graph the source of truth
- **When / area:** Day 1 / architecture and data.
- **Context:** A generated plan can omit prerequisites or discard earlier progress when changed.
- **Options considered:** Model-generated entire path; deterministic graph with explicit transfer credits.
- **Choice:** Use the supplied taxonomy, curated goals and prerequisite expansion. Credit adjacent experience without granting completion. Store progress by stable skill ID.
- **Why:** Results remain explainable and usable without a model; trade-off is a curated goal list.
- **Agent's role:** Implement and verify this design; the owner asked to proceed after the stack and fallback approach were proposed.
- **Commits:** Locate via `git log --grep='Decision: D1'`.

### D2. Make coaching optional and visible
- **When / area:** Day 1 / runtime agent and failure handling.
- **Context:** A live provider may be unavailable during normal use or review.
- **Options considered:** Require the model on every plan; request coaching only on demand.
- **Choice:** A bounded call for one exercise and one way to check it, with a clearly labelled local alternative.
- **Why:** Keeps user data and progress separate from text generation and keeps the plan useful without a model.
- **Agent's role:** Implemented the boundary, timeout and local fallback; D4 records a separate real local-model trial; hosted inference remains untested.
- **Commits:** First implementation: `a171241`; use the Decision trailer to list follow-ups.
- **Looking back:** Next add an observed, consented real-model run with fictional data.

### D3. Demo the catch-up loop, not a chatbot
- **When / area:** Day 1 / interface and verification.
- **Context:** A learner needs to see what transfers, what changed, and what to practice next.
- **Options considered:** CLI only; full SPA; small web client over the Kotlin API.
- **Choice:** Web client with a fictional sample, stable checkboxes for scope and a separate optional coach.
- **Why:** One screen can demonstrate all five capabilities and a catch-up case without browser build tools.
- **Agent's role:** Built the interface and negative-path tests. The owner must verify unfamiliar stack, run it personally, and record their own screen.
- **Commits:** First implementation: `4b37222`; use the Decision trailer to list follow-ups.
- **Looking back:** Use the starter's evaluation video limit to prevent visual polish from hiding missing behavior.
- **Verification note:** The first HTTP run exposed quoted cookie handling with a cookie-aware client. The parser was updated and the integration test includes independent sessions.


### D4. Verify one real response and one actual failure without credentials
- **Context:** A simulated response verifies parsing, but not actual inference or the user-visible failure.
- **Options considered:** Hosted API with a privately supplied credential, or opt-in inference on the same machine.
- **Choice:** Add an optional loopback-only model client. Keep the hosted path and distinguish generated local coaching from the built-in fallback.
- **Why:** The exercise can be generated and demonstrated without credentials or external inference, while the planner remains independent. A local runtime and weights are optional dependencies.
- **Agent's role:** Implemented and tested the new client with synthetic inputs; this is not a claim about the entrant's personal decisions or testing.
- **Commits:** Locate via `git log --grep='Decision: D4'`.
- **Verification:** Seven automated tests passed. A real Qwen2.5-0.5B-Instruct Q4_K_M response via llama.cpp b13004 generated a Kotlin REST API exercise with explicit HTTP 400 and 200 checks from the fictional profile. This did not use a hosted key. The hosted API success and error fixtures use a simulated upstream.
