# Skill Relay
Skill Relay maps skills you already have to a concrete next step toward a new stack. It gives earned credit for working knowledge and shortens exercises for transferable skills without claiming proficiency in the target.

**Stack:** Kotlin/JVM 17, Maven, Gson, the JDK HTTP server, and a dependency-free web client. The source graph is the official Proxify starter's `skills.json` from commit `e7d4a6e97c91c90fc458fd1dc63b0005f56b37df`. See [challenge requirements](STARTER-SPEC.md).

## Run locally
Prerequisites: JDK 17 or newer and Maven 3.9. No paid coding-agent plan is required by the challenge.
```sh
mvn clean test
mvn compile exec:java
```
Open <http://127.0.0.1:8080>. Load the fictional profile, then select **Save and build plan**. There are no frontend build steps. Local state is kept in the ignored `data/` directory and tied to a browser cookie. Use the same browser and URL on restart. Use `PORT` and `RELAY_DATA` for a different local port or data location. This is a local prototype, not a hosted multi-user service.

### Try the first Kotlin REST API exercise

The first Kotlin step is a 20-minute email normalization exercise. Open [`NormalizeEmail.kt`](src/test/kotlin/relay/exercise/NormalizeEmail.kt) and replace the starter implementation of `normalizeEmail`. Run the check from the project root:

```sh
mvn -q -P kotlin-practice test-compile exec:java
```

The starter fails the check until you implement the function. Success prints `PASS: 8 email normalization cases.` The app shows this check before you request coaching, and the coach and fallback repeat it. Mark the step complete in the app after it passes.

### Optional live coaching
With the service stopped, set `OPENAI_API_KEY` in your terminal using your secure credential workflow, and optionally set `OPENAI_MODEL` to a model supporting Responses API structured outputs (default `gpt-4.1-mini`). Then rerun the service and select **Get a coaching hint** for the starter exercise or **Tailor the next exercise** for later steps. Provider usage may incur charges. The service sends only the goal label, next exercise, immediate skill context, session length and any built-in pass check. It doesn't send cookies or browser profile records. Model output is shown as plain text and can't change the plan or mark anything done. Without a key, on HTTP failure, on timeout, or on unusable structured output, a labelled local exercise is returned. Do not record, publish, or commit credentials.

### Optional on-device coaching (no API key)
You can use a local model server that supports OpenAI-compatible Chat Completions with JSON schema. The app connects only to `127.0.0.1`; it sends no API credential in this mode. Run a model you trust, keep its server on loopback, and do not expose the port.

For the demo configuration, download [llama.cpp build b13004](https://github.com/ggml-org/llama.cpp/releases/tag/b13004) for your platform and the [Qwen2.5-0.5B-Instruct Q4_K_M model](https://huggingface.co/Qwen/Qwen2.5-0.5B-Instruct-GGUF), approximately 0.5 GB. Run these in two terminals, replacing the path to the GGUF file:
```sh
llama-server -m /path/to/qwen2.5-0.5b-instruct-q4_k_m.gguf --alias Qwen2.5-0.5B-Instruct --host 127.0.0.1 --port 11434 -ngl 0 -c 2048 -np 1
```
```sh
RELAY_LOCAL_MODEL=Qwen2.5-0.5B-Instruct mvn compile exec:java
```
If you change the local server's port, set `RELAY_LOCAL_MODEL_PORT` to the same port. Requesting coaching shows **Local model coaching** only on a validated model result. Stop the model server (not Skill Relay) and request coaching again to see the **Local exercise** fallback with the previous progress untouched. This is optional; the deterministic app runs without a model.

## What the five capabilities look like
1. **Skill profile:** choose a role or project goal, set experience and session length, and enter skill levels. Named goal templates keep the MVP scope bounded.
2. **Gap analysis:** prerequisites start from the supplied skill graph. Kotlin is grouped under Android in the taxonomy. The JVM REST API goal starts with Kotlin itself, and the Android goal retains Android practice. Working skills become credits and transferable knowledge shapes practice. Include or exclude goal skills.
3. **Learning path:** a prerequisite-first list provides a concrete exercise and time estimate. Session estimates are planning heuristics, not measured learning times.
4. **Progress:** mark today's step complete and see the next one. Save a changed goal and then return; progress is keyed by skill ID and survives route changes.
5. **Agent feature:** request a hint on the Kotlin starter exercise or a tailored task plus a pass check on later steps. The labelled fallback leaves progress untouched and retains the known check on the starter exercise.

See [demo plan](DEMO.md), [decision log](.worklog/README.md) and [agent config](AGENTS.md).
