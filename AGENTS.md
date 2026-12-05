# Skill Relay agent guide
- Use idiomatic Kotlin for domain and service code. Keep the browser a lightweight client.
- Preserve stable skill IDs and deterministic prerequisite order. The model may coach; it must not award progress, reorder prerequisites, or overwrite a learner's profile.
- New behavior needs a regression test, including failure behavior for external calls. Run `mvn clean test` and smoke-test the HTTP entry point.
- Keep user inputs fictional in demo or logs. Never commit secrets, personal details, proprietary transcripts, client data, or private workspace paths. Export only a reviewed project-specific log.
- Add each design decision before or with its implementation and use a Decision trailer, per .worklog. Do not squash/rebase.
