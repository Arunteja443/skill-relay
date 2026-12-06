# Changelog

## v1.4.0 · Linked Kotlin practice checks

- A passing run of the linked Kotlin exercise advances the saved plan automatically. Failed checks keep the same built-in and optional Qwen guidance.
- Profile saves check the saved revision. After a conflict, the app refreshes the plan and keeps the learner's local edits for review.

## v1.3.0 · Failed-check coaching

- The Kotlin practice runner emits a compact report for the first failed case. The app displays the input, expected and observed results, and a case-specific built-in hint.
- An optional local model interprets the developer's description of their approach and selects a reviewed debugging experiment. The exercise and check remain available when the model stops.
- Added a reproducible HTTP evaluation, with the baseline, release results, and real outage comparison.

## v1.2.0 · Learning flow and release polish

- Put the next task, its time estimate, and its pass check together. Added concrete checks to curated project exercises and an evidence check for custom skills.
- Recognize demonstrated API and SQL foundations. Preserve scope choices per goal and show completed skills by name when they sit outside the current plan.
- Show context-specific model coaching when available and the relevant built-in check when the provider fails.
- Recover the saved plan after a stale progress action, and refresh the local session while the learner uses the app.
- Added the Maven Wrapper pinned to Maven 3.9.11 and refreshed the demo recording plan for this release.

## v1.1.0 · Runnable Kotlin starter

- Start the Kotlin REST API route with a 20-minute email normalization exercise. The Android route still includes Android practice.
- Added an opt-in Maven pass check with eight cases. Both live coaching and fallback show the same command and expected result.
