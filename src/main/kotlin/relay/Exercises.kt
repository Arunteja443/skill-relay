package relay

internal data class Exercise(val task: String, val passCheck: String, val hint: String)

internal fun openPractice(skill: String) = Exercise(
    task = "Build one small example that demonstrates $skill. Write down the expected result for a normal case and an edge case before running it.",
    passCheck = "Run both cases. Compare each result with what you wrote down and keep the output, test result, or observation for both cases.",
    hint = "Pick a single feature of $skill. Choose one input or starting state where it should work and one limit or error case you can observe."
)

internal val exercises: Map<String, Exercise> = mapOf(
    "AI" to Exercise(
        task = "Try a model on three fictional support messages. Give it the labels billing, shipping, and other, and write down the expected label for each message before you run it.",
        passCheck = "Compare all three predictions with your expected labels and record which message, if any, needs human review.",
        hint = "Include one ambiguous message so you can see when the classification needs a human decision."
    ),
    "API" to Exercise(
        task = "Create a small HTTP server with a GET /health endpoint that returns a JSON object containing status set to ok.",
        passCheck = "GET /health returns HTTP 200 with status equal to ok, and GET /missing returns HTTP 404.",
        hint = "Handle one exact path and method first, then add the default response for unknown paths."
    ),
    "Android" to Exercise(
        task = "Build one screen with a counter and a button that increments it. Keep the count when the screen rotates.",
        passCheck = "Tap the button three times, rotate the device, and verify the count stays at 3. Tap again and verify it reaches 4.",
        hint = "Keep the counter in saveable state so recreating the screen does not reset it."
    ),
    "Automation Testing" to Exercise(
        task = "Add an automated regression test for a blank profile name in your practice API, covering both the HTTP response and the stored data.",
        passCheck = "The test confirms a blank name returns HTTP 400 and creates no record. Temporarily disable validation to verify that the test fails, then restore it.",
        hint = "Use a fresh store for each test run so earlier requests cannot affect the result."
    ),
    "Docker" to Exercise(
        task = "Write a Dockerfile for a small HTTP service with a /health endpoint. Build an image and start a container with the service port mapped to the host.",
        passCheck = "Request /health through the mapped host port and get HTTP 200. Remove the container, start a fresh one from the same image, and repeat the request.",
        hint = "Have the practice service listen on all interfaces inside the container and publish its port only to your host's loopback address."
    ),
    "Git" to Exercise(
        task = "Create a scratch repository with a baseline README commit. Create a topic branch, edit the README, and make a second commit on that branch.",
        passCheck = "Compare the branches. The topic branch contains exactly one additional commit, and only it contains the README edit.",
        hint = "Record the baseline branch name, then use it as the start of the commit comparison."
    ),
    "JavaScript" to Exercise(
        task = "Write a JavaScript function that takes an array of search results and returns only the results whose score is at least 0.5.",
        passCheck = "Add assertions showing that scores of 0.4, 0.5, and 0.8 keep the last two results in order. Assert that an empty array returns an empty array.",
        hint = "Use Array.filter and test the exact threshold to catch an accidental strict inequality."
    ),
    "Kotlin" to Exercise(
        task = "Write a Kotlin function that takes a nullable display name, trims it, and returns Guest for missing or blank input.",
        passCheck = "Run assertions that null and a whitespace-only string return Guest, and that an Ada value with spaces around it returns Ada.",
        hint = "Use a safe call to trim the nullable string, then handle an empty result with a default value."
    ),
    "Linux" to Exercise(
        task = "Make a local practice.log with one INFO line and two ERROR lines. Write a shell command that counts lines beginning with ERROR.",
        passCheck = "The command prints 2. Append an INFO line containing the word ERROR in its message and verify the count stays at 2.",
        hint = "Anchor the pattern at the start of the line so it matches the log level field."
    ),
    "OpenAI API" to Exercise(
        task = "Make one model request with fictional input and read one field from the result. Add a local response for a timeout or unusable output, then simulate both failures in your client test.",
        passCheck = "A valid response displays the requested field. A simulated timeout or malformed response displays your local fallback without discarding the original input.",
        hint = "Keep the HTTP call behind a small interface so you can test both failures without making a network request."
    ),
    "PostgreSQL" to Exercise(
        task = "Create a progress table with profile_id and skill_id columns. Give the pair a unique constraint and make repeated completion inserts safe to retry.",
        passCheck = "Insert the same profile and skill twice and verify only one row exists for that pair. Insert that skill for a second profile and verify both profiles now have a row.",
        hint = "Use the two-column key as the conflict target so a repeated insert cannot affect another profile."
    ),
    "Prompt Engineering" to Exercise(
        task = "Prompt a model to return one JSON field named label with a value of billing, shipping, or other. Try the messages I was charged twice, Where is my parcel?, and Hello.",
        passCheck = "All three responses parse as JSON with exactly one label field and produce billing, shipping, and other in that order.",
        hint = "State the allowed labels and how to handle a message that fits none of the categories."
    ),
    "QA" to Exercise(
        task = "Write a reproducible test case for submitting a blank profile name, including starting state, the exact input, and the expected result. Run it once and record what happened.",
        passCheck = "A reviewer can repeat the case from your notes and check for either a validation message or HTTP 400, with no profile created.",
        hint = "Include both the visible response and the expected state of the profile list after the attempt."
    ),
    "RAG" to Exercise(
        task = "Create two fictional policy notes. Retrieve a relevant note for a question, then answer from that note and identify which note you used.",
        passCheck = "A supported question cites the correct note. An unrelated question reports that the notes do not contain the answer and cites no source.",
        hint = "Start with keyword retrieval and skip answer generation when neither note matches."
    ),
    "REST API" to Exercise(
        task = "Implement POST /profiles for a JSON request containing a name. Save valid names in an in-memory store and reject blank names.",
        passCheck = "A valid name returns HTTP 201 and adds one record. A blank name returns HTTP 400 and leaves the record count unchanged.",
        hint = "Validate the parsed name before any write so the error path leaves the store alone."
    ),
    "SQL" to Exercise(
        task = "Create a practice step table and add three rows with IDs 1, 2, and 3. Mark only row 2 complete and write a query for the remaining IDs.",
        passCheck = "The query returns exactly 1 and 3 in ascending order and excludes the completed row.",
        hint = "Filter for incomplete rows with WHERE, then use ORDER BY to make the result deterministic."
    ),
    "TypeScript" to Exercise(
        task = "In result.ts, define a discriminated union for a search request that either succeeded with an array of results or failed with an error message.",
        passCheck = "Run tsc --strict --noEmit result.ts. Valid success and error values compile, and an assertion marked with @ts-expect-error confirms that a success without results is rejected.",
        hint = "Give each variant a different literal status so TypeScript can narrow it before you access its fields."
    )
)
