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

### D5. Start the Kotlin REST route with a testable exercise
- **When / area:** Day 3 / planning and coaching.
- **Context:** The starter taxonomy groups Kotlin under Android, which put an Android screen first for a server project.
- **Options considered:** Treat every taxonomy parent as a prerequisite, or allow a targeted exception for learning Kotlin on the JVM.
- **Choice:** Start the REST route with a 20-minute email normalizer. Keep one Maven pass check for both the coach and the fallback.
- **Why:** The learner starts with work relevant to the goal and can check their change during a provider outage.
- **Agent's role:** The entrant asked to keep Skill Relay and directed the agent to fix the first exercise and its pass check.
- **Commits:** Use `Decision: D5` when applying this change to the original history.
- **Verification:** Eight application tests passed. The exercise check rejected the starter and passed all eight cases with a completed implementation in a scratch copy. In an HTTP smoke test, local Qwen returned a Kotlin safe-call hint for both fictional profiles. Stopping the model preserved the exercise, pass check, and progress.

### D6. Keep the next exercise, check, and progress in view
- **When / area:** Day 3 / planning and learner interface.
- **Context:** Independent reviews found that the first action was buried, scope changes could carry over to an unrelated goal, and generic checks made later steps hard to finish confidently.
- **Options considered:** Expand plan generation with a model, or improve the graph-based path and give the model a narrow role in coaching each exercise.
- **Choice:** Surface the next task with its check and credited experience. Keep scope per goal, show progress carried forward, and give curated exercises authored checks and hints.
- **Why:** A learner can verify the next action and change direction without relying on a model or losing earlier work.
- **Agent's role:** The entrant asked for refinement, independent agent review loops, and versioned releases. Separate review and implementation passes covered the learner flow, exercises, and release setup.
- **Commits:** Locate with `git log --grep='Decision: D6'`.
- **Verification:** Chromium checks covered desktop and mobile, goal changes, restored scope, clipboard copy, concurrent edits, and stale progress recovery. Local Qwen provided separate Kotlin and PostgreSQL hints, and the plan and check stayed available after model shutdown. Claude Code's review identified the session expiry, custom checks, and conflict recovery issues addressed in this release.

### D7. Pin the build and track release provenance
- **When / area:** Day 3 / build and release.
- **Context:** The downloaded judge packet contains a source snapshot and a text commit listing. A clean machine also needs a Maven installation before it can try the exercise.
- **Options considered:** Keep updating the loose archive, or record the imported snapshot and later changes separately and pin the Maven version.
- **Choice:** Tag the imported packet separately from the versioned refinements and add a Maven Wrapper.
- **Why:** Reviewers can reproduce the build and compare releases. The imported snapshot remains distinguishable from the original contest history.
- **Agent's role:** Reviewed the packet provenance, added the wrapper, and checked a fresh build.
- **Commits:** Locate with `git log --grep='Decision: D7'`.

### D8. Coach on an observed failed check
- **When / area:** Day 3 / Kotlin practice and model evaluation.
- **Context:** The first demo showed the same advice live and offline. A scratch trial with real Kotlin failures showed that free-form model diagnosis could misread even simple evidence.
- **Options considered:** Feed full terminal output to a model, generate free-form advice from a report, or use a bounded report and have the model choose a reviewer-authored diagnostic probe.
- **Choice:** Share one report for the runnable Kotlin exercise. Show the observed result and the built-in hint immediately in the coaching response. An optional loopback model chooses a more specific experiment when it has enough context.
- **Why:** The exercise and check keep working offline, and the effect of the model's decision can be measured against a useful built-in baseline.
- **Agent's role:** The entrant asked for a small prototype, a 12-case comparison with real Qwen, and a release only once the comparison and outage checks pass.
- **Commits:** Locate with `git log --grep='Decision: D8'`.
- **Verification:** Qwen3-4B selected 11 of 12 preferred experiments and matched all four release cases. All 12 offline responses retained the evidence, hint, check and state. Two failing Maven runs and one passing run fed the browser verification. See `evaluation/README.md` and `evaluation/results.json`.

### D9. Protect profile edits with the saved plan revision

- **When / area:** Day 4 / saved learning plan.
- **Context:** Two open tabs could silently replace settings saved by the other tab.
- **Options considered:** Warn users about extra tabs, accept the newest full payload, or check a persisted revision inside the write transaction.
- **Choice:** A stale save returns a conflict. Refresh the saved plan and reapply only the browser's local edits before the learner reviews and retries.
- **Why:** A second tab can keep working without silently discarding changes to the scope or proficiency list.
- **Agent's role:** Reproduced the conflict and implemented the revision check, refresh and regression coverage.
- **Commits:** Locate via `git log --grep='Decision: D9'`.
- **Verification:** Two Chromium tabs preserved scope, skills and session length after a conflicting first save. A later conflict on an existing profile also preserved both edits after review and retry.

### D10. Let a passing local Kotlin check advance the plan

- **When / area:** Day 4 / Kotlin practice and progress.
- **Context:** Learners could mark Kotlin complete even with a failed check on screen.
- **Options considered:** Keep a self-reported checkbox, paste a pass message, or link the learner-run Maven check to the current saved plan.
- **Choice:** Issue a short-lived link for the active Kotlin step and accept the report only for that saved revision. The runner posts the link after all eight fixtures pass.
- **Why:** Learners run the same command with or without Qwen. The server records local exercise evidence without running learner code itself.
- **Agent's role:** Implemented the terminal-to-plan flow and added coverage for failures, stale links and replay.
- **Commits:** Locate via `git log --grep='Decision: D10'`.
- **Verification:** All 16 automated tests passed. A linked Maven failure kept Kotlin active, and a linked pass advanced the browser to PostgreSQL without a reload. After model shutdown, the linked check worked and all 12 coach cases retained their built-in evidence. Qwen had matched 11 of 12 preferred steps and all four release cases. Claude Code reviewed the patch and approved the final follow-up.

### D11. Make the next exercise the center of the workspace

- **When / area:** Post-release local preview / learner interface.
- **Context:** The profile, linked check and coaching actions had similar visual weight. On a narrow screen the profile appeared before the task a returning learner came to do.
- **Options considered:** Add a guided wizard, add a separate coaching workspace, or orient the existing workspace around the next exercise.
- **Choice:** Start with a one-click sample and a custom profile path. Put the active exercise and linked check first. Use a compact profile editor, an ordered roadmap, and separate failed-check facts and guidance.
- **Why:** The learner can see what to practise, how to verify it, and where to get help in the same workspace. Keep the evidence and built-in hint visible while the model is running and after it stops.
- **Research:** [NN/g’s 2026 UX outlook](https://www.nngroup.com/articles/state-of-ux-2026/), [Microsoft’s human–AI guidelines](https://www.microsoft.com/en-us/haxtoolkit/ai-guidelines/), and [USWDS guidance for sequential steps](https://designsystem.digital.gov/components/process-list/).
- **Agent's role:** Researched current patterns, implemented the preview, and checked how the learner flow behaves on desktop and narrow layouts.
- **Commits:** Locate with `git log --grep='Decision: D11'`.
- **Verification:** All 16 Maven tests passed. Chromium covered one-click setup, two-tab conflict recovery, live Qwen, the offline fallback and a linked Kotlin pass that moved focus to the next exercise. At 390px and 320px the workspace had no horizontal overflow and both navigation links stayed usable.

### D12. Open with a playable Kotlin bug

- **When / area:** Post-release local preview / first session.
- **Context:** The sample and profile still asked learners to set up a plan before trying the product.
- **Options considered:** Add an animated introduction, replace the profile form with a wizard, or let the first action run a Kotlin check.
- **Choice:** Run two short code-selection rounds against the existing email fixtures. Show the actual return value, a built-in explanation and optional local coaching. Offer goal and skill choices after the warm-up, with a direct path to goals for learners who want it.
- **Why:** Learners can see how Skill Relay responds to their decisions in the first session. The warm-up uses predefined expressions and never records practice credit. The 20-minute linked exercise still owns Kotlin completion. The 3D scene mirrors check and plan state, can be paused and respects reduced-motion preferences.
- **Research:** [Brilliant’s approach to interactive learning](https://brilliant.org/faq/), [code-selection scaffolding research](https://arxiv.org/abs/2311.18115), and [W3C guidance on pausing motion](https://www.w3.org/WAI/WCAG22/Understanding/pause-stop-hide.html).
- **Agent's role:** Implemented the warm-up, goal handoff and plan visualization. Tested the real coach, stopped-model fallback and linked Kotlin exercise in the browser.
- **Commits:** Locate with `git log --grep='Decision: D12'`.
- **Verification:** The HTTP regression covers wrong expressions, correct expressions, invalid choices, fallback and an unchanged state snapshot. Chromium ran both rounds, compared distinct Qwen hints, checked the stopped-model fallback and verified that the linked pass moved the plan and route to PostgreSQL. The 390px and 320px layouts had no horizontal overflow. Pausing motion held the canvas frame, and a reduced-motion context started paused.

### D13. Show where the code changes its answer

- **When / area:** Post-release local preview / interactive Kotlin debugger.
- **Context:** A first-time browser walkthrough found the orbit occupied prominent space while the useful coaching text was partly below the fold. The warm-up worked but felt like a standard quiz.
- **Options considered:** Recolor the existing scene, keep a compact static output panel, or give learners an execution trace they can inspect.
- **Choice:** Evaluate the supplied Kotlin expressions with instrumented operations. Put the value trace beside the learner’s choices, animate each stage on a new run, and let the learner inspect each stage and fixture. Compare the previous return with the new one when it changes. Use warm paper, dark ink and cobalt, with semantic colors for test outcomes.
- **Why:** Learners can see the exact error: Kotlin computed a lowercase value, then returned the earlier receiver. Carry the same concept into the route by showing the TypeScript safe-call connection when selected and introducing the eight-fixture implementation exercise at the handoff.
- **Agent's role:** Independently exercised the baseline, then implemented and checked the debugger and handoff.
- **Commits:** Locate with `git log --grep='Decision: D13'`.
- **Verification:** The Kotlin suite checks the exact trace order and return value for the discarded-string case. Chromium checks inspection, previous returns, both live Qwen hints, offline help, the real linked Kotlin pass and reduced motion.

### D14. Let learners catch the sorter making a mistake

- First-time learners work a three-envelope shift against Dot, stamp their own decisions and see the verdicts from the existing Kotlin fixtures. The last envelope exposes a concrete separator bug. Following it opens that exact failure in the debugger. Returning profiles can replay from their workspace.
- Scores belong to the shift. Only the linked practice check can award Kotlin progress.
- Dot was created with built-in ImageGen and exported as web/dot.jpg. Prompt: “A handmade stop-motion miniature of a smug little blue postal robot with a crooked peaked postal cap, two expressive mechanical eyes and an enormous vermilion rubber stamp, inspecting an airmail envelope at its tiny sorting desk. Front three-quarter product photograph, warm cream seamless paper background, square composition, tactile painted metal, paper fibers and scuffed edges, dry British visual humor. No text, letters, logos or human characters.”
- The HTTP regression covers both entry points and the Kotlin verdicts used in the shift.
