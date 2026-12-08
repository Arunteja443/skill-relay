# Skill Relay

Skill Relay helps developers carry their skills into an unfamiliar stack. Choose a project goal, record what you know, and get a path that explains what you can skip and gives you something concrete to build next.

**Stack** · Kotlin/JVM 17, Maven, Gson, the JDK HTTP server, and a browser client with no build step. Skill IDs come from the [Proxify starter taxonomy](https://github.com/proxify-hackathons/go-beyond-your-stack-starter/tree/e7d4a6e97c91c90fc458fd1dc63b0005f56b37df).

## Run locally

Install JDK 17 or newer. The wrapper downloads and verifies Maven 3.9.11 on first use. On macOS and Linux, have `unzip` available. On Windows, replace `./mvnw` with `.\mvnw.cmd` in the commands below.

```sh
./mvnw clean test
./mvnw compile exec:java
```

Open [http://127.0.0.1:8080](http://127.0.0.1:8080). Play **Night Mail** to sort three envelopes against Dot. Choose **Repair Dot’s sorter** to trace the Kotlin bug. You can also go straight to **Learning workspace**. Choose a project goal and the skills you already use to build a personal plan. Core planning and the built-in pass checks work without a model or account.

The app listens on loopback. It stores profiles, scope choices and progress in the ignored `data/` directory and associates them with a browser cookie that refreshes with use. Reopen the same address in the same browser within 90 days to resume. Use `PORT` to pick a different port or `RELAY_DATA` to pick a different state directory.

## Work through a plan

1. **Set your goal and starting point.** Choose the project you want to build, record skill levels, and set your session length. Working REST API experience can cover the API foundation. Working MySQL experience can cover SQL basics while PostgreSQL practice stays on the path.
2. **Review the gaps and adjust scope.** Include or exclude skills for the current goal. A prerequisite remains when another in-scope skill still depends on it. The Android goal retains Android practice, while the Kotlin REST API goal starts with Kotlin itself.
3. **Build the next step.** The next-action card puts the task, time estimate and pass check together. Curated project exercises give you a concrete result to verify before marking them complete. Estimates help with planning.
4. **Continue after a goal change.** Each goal keeps its scope choices. Skill completions carry forward by skill ID, and the plan names completed skills outside the current scope so you can see what stayed with you. If another tab saves first, review the refreshed plan and save your remaining edits again.
5. **Ask for coaching.** An optional model can offer a hint for the next exercise. The app keeps the same exercise and check through both a successful model call and a fallback. For skills you add, the check guides you to save evidence for a normal case and an edge case.

### Try the first Kotlin REST API exercise

Open [NormalizeEmail.kt](src/test/kotlin/relay/exercise/NormalizeEmail.kt) and implement `normalizeEmail`. The exercise takes about 20 minutes and practises handling nullable input before building an endpoint.

In Skill Relay, choose **Copy linked check** on the Kotlin exercise. Run the resulting command from the project root within 15 minutes. When all eight cases pass, the runner reports the result to the local app and the plan advances to the next skill. A failed run leaves progress unchanged and prints a report you can paste into the coach. Use the most recent linked command and get a fresh one after a saved plan change or server restart. On Windows, replace `./mvnw` with `.\mvnw.cmd`.

For a standalone run, use the command below. It prints the result in your terminal.

```sh
./mvnw -q -P kotlin-practice test-compile exec:java
```

The starter fails the check until you implement the function. Success prints `PASS: 8 email normalization cases.` The linked result records a run of the eight local fixtures for your learning plan. Keep the command in your session while its link is active.

### Get help with a failed check

While Kotlin is the next step, open **Check failed? Get debugging help**. Paste the single `SKILL_RELAY_FAIL` line printed by the practice runner. Skill Relay shows the fixture input, expected result, observed result, and a built-in hint. The report uses a known case and result category. The terminal displays the actual value locally if it falls outside those categories.

When a loopback model is configured, you can add a short description of what you tried. The model picks a debugging experiment from reviewed options for that case. The built-in hint appears while the model runs and stays available if the model stops. The same Maven command checks your next attempt. See [the failed-check evaluation](evaluation/README.md) for the comparison.

## Optional model coaching

### On this machine

Skill Relay supports a loopback OpenAI-compatible Chat Completions server with JSON schema. The failed-check evaluation uses [llama.cpp](https://github.com/ggml-org/llama.cpp/releases) and [Qwen3-4B Q4_K_M](https://huggingface.co/Qwen/Qwen3-4B-GGUF), whose weights are about 2.5 GB. Use two terminals and substitute the path to your downloaded model. The example enables GPU offload. Use `-ngl 0` for a CPU-only run.

```sh
llama-server -m /path/to/Qwen3-4B-Q4_K_M.gguf --alias Qwen3-4B --host 127.0.0.1 --port 11434 -ngl 99 -c 2048 -np 1 --reasoning off
```

```sh
RELAY_LOCAL_MODEL=Qwen3-4B ./mvnw compile exec:java
```

Use `RELAY_LOCAL_MODEL_PORT` if your model server listens on a different port. Request coaching and look for **Local model coaching**. Stop the model server while Skill Relay remains running, then request coaching again to see the built-in exercise and pass check. Local mode sends no API credential.

### OpenAI Responses API

Set `OPENAI_API_KEY` using your secure credential workflow before starting the app. Optionally set `OPENAI_MODEL` to a model that supports structured outputs. The default is `gpt-4.1-mini`. Provider usage may incur charges.

General coaching receives the next-step context, which can include the goal and an applicable skill transfer. Stored profile records and session cookies stay local. Failed-check coaching uses the built-in hints in hosted mode. The application controls the plan and records progress when the learner acts.

## Release provenance

The local repository starts with a source snapshot imported from the historical judge packet and records subsequent changes from decision D5 onward. The packet records abbreviated hashes for the original pre-import history. The corresponding Git objects were unavailable in this workspace, so the local import has its own history. See the [changelog](CHANGELOG.md), [demo recording plan](DEMO.md), [decision log](.worklog/README.md), and [starter spec](STARTER-SPEC.md).
