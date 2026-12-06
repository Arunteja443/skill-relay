# Failed-check coach evaluation

The benchmark exercises the real HTTP flow for the active Kotlin starter exercise. A fixed set of 12 fictional reports combines the eight exercise cases with different developer approaches. The release cases test fresh phrasing and abstention after prompt tuning. The fixtures specify the preferred experiment before the model runs. The earlier holdout set became a development set after it exposed a tendency to guess on vague notes.

Compare the selected step with the expected experiment and the case-specific built-in hint in each row. A result earns credit when its experiment matches what the learner described. The model selects an ID from reviewed experiments, so its contribution is choosing what to investigate. For example, splitting and checking `contains('@')` can lead to the same incorrect output and need different debugging experiments.

The release bar is at least 10 of 12 preferred selections, at least three of four on the release cases including abstention, plus unchanged evidence and built-in advice for all 12 after actual model shutdown. The two demonstration failures must also come from the runnable Maven check and be verified through the browser. Measuring learning gains requires a study with developers.

Run the app with a loopback model, then invoke the evaluator against its address:

```sh
python3 evaluation/evaluate_failed_checks.py http://127.0.0.1:8080
python3 evaluation/evaluate_failed_checks.py http://127.0.0.1:8080 --cases evaluation/failed-check-release-cases.json
```

The evaluator uses its own fictional learner profile and session. Stop the model and rerun the first command to compare the built-in advice. It verifies the exercise pass check and saved state on each run.

## Release results

Qwen3-4B Q4_K_M on llama.cpp build 11429 matched **11 of 12** preferred experiments and **4 of 4** release cases. A model-free comparison that always used the first experiment would match **7 of 12**. The case-specific built-in hints remained available throughout. On the one primary miss, Qwen abstained on a null exception, so the learner still received the built-in note about tracing `raw` before its null check.

| Failure | What the developer tried | What Qwen selected |
|---|---|---|
| Uppercase remains after trim | Called `lowercase()` and continued using the same value | Capture the returned value and compare it with the original immutable string. |
| Uppercase remains after trim | Got the right intermediate value and returned the old one | Compare that value with the expression after `return`. |
| Two `@` separators pass | Split the string and used the first two parts | Inspect the size before unpacking. |
| Two `@` separators pass | Used `contains('@')` as validation | Compare the Boolean result with the actual separator count. |
| Two `@` separators pass | Used a partial regular expression match | Check full-string matching and what each side of the pattern can consume. |

The first attempt with Qwen2.5-Coder-1.5B reached 9 of 12. A second prompt reached 7 of 12. The first Qwen3-4B prompt reached 10 of 12 and guessed on an uncertain note. The release prompt classifies only the developer's note against the reviewed choices for that case. On the final run, all 12 stopped-model calls returned the same input, expected and observed results, and built-in hints. The evaluator also checked the pass command and saved state.

[Per-case responses and timings](results.json)
