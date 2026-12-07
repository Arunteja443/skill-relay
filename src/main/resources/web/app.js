"use strict";

const $ = id => document.getElementById(id);
const levelNames = {1: "Introduced", 2: "Working", 3: "Advanced"};
const scopeDrafts = new Map();
let catalog, saved, known = new Map(), touched = false;
let ready = false, mutating = false, coachRequest, practiceWatch;
function showRoutePoint(index) {
  const plan = saved?.plan;
  const step = plan?.steps[index];
  if (!step) return;
  const status = step.done ? "Completed" : step.id === plan.next?.id ? "Up next" : step.blockedBy ? "Blocked" : "Later";
  $("route-summary").replaceChildren(element("strong", step.name), element("span", status + " · " + step.minutes + " min"));
  if (step.blockedBy) $("route-summary").append(element("span", "Finish " + step.blockedBy + " first."));
  [...$("route-points").children].forEach((button, point) => button.setAttribute("aria-pressed", String(point === index)));
}

function renderRoute(plan) {
  $("route-points").replaceChildren(...plan.steps.map((step, index) => {
    const button = element("button", step.name, "secondary");
    button.type = "button";
    button.addEventListener("click", () => showRoutePoint(index));
    return button;
  }));
  const nextIndex = plan.steps.findIndex(step => step.id === plan.next?.id);
  showRoutePoint(nextIndex >= 0 ? nextIndex : plan.steps.length - 1);
}

function element(tag, value, className) {
  const node = document.createElement(tag);
  if (value != null) node.textContent = value;
  if (className) node.className = className;
  return node;
}

async function call(path, body, signal) {
  const options = {signal};
  if (body !== undefined) {
    options.method = "POST";
    options.headers = {"Content-Type": "application/json"};
    options.body = JSON.stringify(body);
  }
  const response = await fetch("/api/" + path, options);
  const result = await response.json();
  if (!response.ok) {
    const error = new Error(result.error || "Could not complete the request.");
    error.status = response.status;
    throw error;
  }
  return result;
}

function feedback(id, message, error = false) {
  $(id).textContent = message;
  $(id).classList.toggle("error", error);
}

function goalName(id) {
  return catalog.goals.find(goal => goal.id === id)?.label ?? id;
}

function skillName(id) {
  return catalog.skills.find(skill => skill.id === id)?.name ?? "Unknown skill";
}

function savedScope(goal, snapshot = saved) {
  return snapshot?.scopes?.[goal] ?? (snapshot?.profile?.goal === goal ? snapshot.profile : {});
}

function scopeDraft(source) {
  return {add: new Set(source?.add ?? []), remove: new Set(source?.remove ?? [])};
}

function activeScope() {
  const goal = $("goal").value;
  if (!scopeDrafts.has(goal)) scopeDrafts.set(goal, scopeDraft(savedScope(goal)));
  return scopeDrafts.get(goal);
}

function sameIds(ids, previous = []) {
  return ids.size === previous.length && previous.every(id => ids.has(id));
}

function sameScope(draft, original) {
  return sameIds(draft.add, original.add) && sameIds(draft.remove, original.remove);
}

function activeDraftChanged() {
  const currentGoal = $("goal").value;
  const profile = saved?.profile;
  if (!profile) return touched;
  return currentGoal !== profile.goal ||
    Number($("months").value) !== profile.months ||
    Number($("minutes").value) !== profile.minutes ||
    known.size !== profile.known.length ||
    profile.known.some(skill => known.get(skill.id) !== skill.level) ||
    !sameScope(activeScope(), savedScope(currentGoal));
}

function updateDraftStatus() {
  const currentGoal = $("goal").value;
  const otherScopes = [...scopeDrafts].filter(([goal, draft]) =>
    goal !== currentGoal && !sameScope(draft, savedScope(goal))).length;
  const messages = [];
  if (activeDraftChanged()) messages.push(saved?.profile ? "Save your edits to update the displayed plan." : "Save your profile to build the plan.");
  if (otherScopes) messages.push("Unsaved scope edits are kept here for " + otherScopes + " other goal" + (otherScopes === 1 ? "." : "s."));
  $("draft-status").textContent = messages.join(" ");
  $("draft-status").hidden = !messages.length;
}

function dirty() {
  touched = true;
  feedback("profile-status", "");
  updateDraftStatus();
}

function token(label, remove, focusTarget) {
  const item = element("li");
  const button = element("button", label + " ×", "secondary");
  button.type = "button";
  button.setAttribute("aria-label", "Remove " + label);
  button.addEventListener("click", () => {
    if (mutating) return;
    remove();
    renderDraftLists();
    dirty();
    $(focusTarget).focus();
  });
  item.append(button);
  return item;
}

function renderDraftLists() {
  const draft = activeScope();
  updateSkillActions();
  $("known-list").replaceChildren(...[...known].map(([id, level]) =>
    token(skillName(id) + " · " + levelNames[level], () => known.delete(id), "known-skill")));
  $("scope-list").replaceChildren(
    ...[...draft.add].map(id => token("Include " + skillName(id), () => draft.add.delete(id), "scope-skill")),
    ...[...draft.remove].map(id => token("Exclude " + skillName(id), () => draft.remove.delete(id), "scope-skill"))
  );
}

function updateSkillActions() {
  const current = $("known-skill").value;
  $("mark-known").textContent = known.has(Number(current)) ? "Update skill" : "Add skill";
  $("mark-known").disabled = !current;
  $("scope-add").disabled = !$("scope-skill").value;
  $("scope-remove").disabled = !$("scope-skill").value;
}

function fillProfile(profile) {
  if (!profile) return;
  $("goal").value = profile.goal;
  $("months").value = profile.months;
  $("minutes").value = profile.minutes;
  known = new Map(profile.known.map(skill => [skill.id, skill.level]));
}

function mergeEdits(previous, draft, latest) {
  const merged = new Map(latest);
  for (const id of new Set([...previous.keys(), ...draft.keys()])) {
    if (previous.get(id) === draft.get(id)) continue;
    if (draft.has(id)) merged.set(id, draft.get(id));
    else merged.delete(id);
  }
  return merged;
}

function refreshPlan(snapshot) {
  const skillLevels = profile => new Map(profile.known.map(skill => [skill.id, skill.level]));
  const scopeChoices = scope => new Map([
    ...Array.from(scope.add ?? [], id => [id, "add"]),
    ...Array.from(scope.remove ?? [], id => [id, "remove"])
  ]);
  if (snapshot.profile) {
    const previous = saved.profile ?? {goal: catalog.goals[0].id, months: Number($("months").defaultValue),
      minutes: Number($("minutes").defaultValue), known: []};
    if ($("goal").value === previous.goal) $("goal").value = snapshot.profile.goal;
    for (const field of ["months", "minutes"]) {
      if ($(field).value === String(previous[field])) $(field).value = snapshot.profile[field];
    }
    known = mergeEdits(skillLevels(previous), known, skillLevels(snapshot.profile));
  }

  for (const [goal, draft] of scopeDrafts) {
    const choices = mergeEdits(scopeChoices(savedScope(goal)), scopeChoices(draft), scopeChoices(savedScope(goal, snapshot)));
    const rebased = scopeDraft();
    for (const [id, kind] of choices) rebased[kind].add(id);
    scopeDrafts.set(goal, rebased);
  }
  render(snapshot);
}

function formBody() {
  const draft = activeScope();
  return {
    goal: $("goal").value,
    expectedRevision: saved.revision,
    months: Number($("months").value),
    minutes: Number($("minutes").value),
    known: [...known].map(([id, level]) => ({id, level})),
    add: [...draft.add],
    remove: [...draft.remove]
  };
}

function syncControls() {
  $("profile-controls").disabled = !ready || mutating;
  $("example").disabled = !ready || mutating;
  $("example").textContent = mutating && !saved?.profile ? "Building plan…" : "Start my plan";
  $("save").textContent = mutating ? "Please wait…" : "Save learning plan";
  $("coach").disabled = mutating || !!coachRequest;
  for (const id of ["failed-report", "failed-approach", "failed-submit"]) {
    $(id).disabled = mutating || !!coachRequest;
  }
  document.querySelectorAll("[data-progress]").forEach(button => {
    button.disabled = mutating;
  });
}

function clearCoaching() {
  coachRequest?.abort();
  coachRequest = undefined;
  $("coaching").replaceChildren();
  $("failed-advice").replaceChildren();
}

async function mutate(statusId, operation) {
  if (!ready || mutating) return;
  mutating = true;
  clearCoaching();
  feedback(statusId, "");
  syncControls();
  try {
    await operation();
  } catch (error) {
    if (error.status === 409) {
      try {
        refreshPlan(await call("state"));
        feedback("plan-status", error.message + " The saved plan has been refreshed.", true);
        focusPlan("plan-title");
      } catch {
        feedback(statusId, error.message + " Could not refresh the saved plan. Reload to retry.", true);
      }
    } else {
      feedback(statusId, error.message, true);
    }
  } finally {
    mutating = false;
    syncControls();
  }
}

function focusPlan(id) {
  const target = $(id);
  target.focus();
  if (window.matchMedia("(max-width: 805px)").matches) target.scrollIntoView({block: "start"});
}

function progressButton(step, undo = false) {
  const button = element("button", undo ? "Undo completion" : "Mark complete", undo ? "secondary" : undefined);
  button.type = "button";
  button.dataset.progress = "";
  button.setAttribute("aria-label", (undo ? "Undo completion: " : "Mark complete: ") + step.name);
  button.addEventListener("click", () => mutate("plan-status", async () => {
    const snapshot = await call("progress", {id: step.id, done: !undo,
      expectedGoal: saved.profile.goal, expectedRevision: saved.revision});
    render(snapshot);
    feedback("plan-status", undo ? step.name + " reopened." : step.name + " marked complete.");
    focusPlan("next-title");
  }));
  return button;
}

function copyCommand(code, button, status, detail = "") {
  return async () => {
    button.focus();
    try {
      await navigator.clipboard.writeText(code.textContent);
      status.textContent = "Command copied." + detail;
    } catch {
      const selection = window.getSelection();
      if (selection) {
        const range = document.createRange();
        range.selectNodeContents(code);
        selection.removeAllRanges();
        selection.addRange(range);
      }
      status.textContent = "Select and copy the command to run it." + detail;
    }
  };
}

function stopWatchingPractice() {
  clearTimeout(practiceWatch?.timer);
  practiceWatch = undefined;
}

function watchPractice(step, expiresInSeconds, status) {
  stopWatchingPractice();
  const watch = {until: performance.now() + expiresInSeconds * 1000};
  const baseline = saved;
  practiceWatch = watch;
  async function poll() {
    if (practiceWatch !== watch) return;
    if (!mutating) {
      try {
        const snapshot = await call("state");
        if (practiceWatch !== watch) return;
        if (!mutating && snapshot.revision !== baseline.revision) {
          const completed = snapshot.revision === baseline.revision + 1 && snapshot.profile?.goal === baseline.profile.goal &&
            snapshot.plan?.steps.some(item => item.id === step.id && item.done);
          const hadPracticeFocus = $("next").contains(document.activeElement);
          refreshPlan(snapshot);
          if (completed) $("next").classList.add("check-advanced");
          feedback("plan-status", completed ? "Kotlin check passed. Your plan advanced."
            : "Your saved plan changed. Get a fresh command if you still need to run the check.");
          if (hadPracticeFocus) focusPlan("next-title");
          return;
        }
      } catch {
        if (practiceWatch === watch) status.textContent = "Could not refresh progress. Retrying while this link is valid.";
      }
    }
    if (practiceWatch !== watch) return;
    if (performance.now() >= watch.until) {
      stopWatchingPractice();
      status.textContent = "This command expired. Link a fresh command to record a pass.";
    } else watch.timer = setTimeout(poll, 1500);
  }
  watch.timer = setTimeout(poll, 1500);
}

function passCheck(step) {
  const section = element("div", null, "pass-check");
  section.append(element("h3", "Pass check"));
  if (!step.checkCommand) {
    section.append(element("p", step.passCheck));
    return section;
  }
  const actions = element("div", null, "check-actions");
  const details = element("details", null, "check-details");
  const commandLabel = element("summary", step.linkedPractice ? "View or copy standalone command" : "View command");
  details.append(commandLabel);
  section.append(element("p", "Run the command from the project root.", "command-instructions"));
  const line = element("div", null, "command");
  const code = element("code", step.checkCommand);
  const button = element("button", "Copy command", "secondary");
  button.type = "button";
  const status = element("p", "", "feedback");
  status.setAttribute("role", "status");
  button.addEventListener("click", copyCommand(code, button, status));
  line.append(code, button);
  details.append(line);
  if (step.linkedPractice) {
    addPracticeLink(actions, step, details, code, commandLabel, status);
    actions.append(element("p", "A passing linked check advances your plan.", "command-instructions"));
    section.append(actions);
  } else details.open = true;
  section.append(details);
  if (step.checkExpected) {
    const expected = element("p", null, "expected");
    expected.append(element("span", "Expected output"), element("code", step.checkExpected));
    section.append(expected);
  }
  section.append(status);
  return section;
}

function addPracticeLink(section, step, details, code, commandLabel, status) {
  const link = element("button", "Copy linked check", "practice-button");
  link.type = "button";
  link.dataset.progress = "";
  let requesting = false;
  link.addEventListener("click", async () => {
    if (mutating || requesting) return;
    const baseline = saved;
    requesting = true;
    link.setAttribute("aria-disabled", "true");
    try {
      const result = await call("practice/link", {expectedRevision: baseline.revision});
      if (!link.isConnected || mutating || saved !== baseline) return;
      code.textContent = result.command;
      commandLabel.textContent = "View linked command";
      details.open = true;
      watchPractice(step, result.expiresInSeconds, status);
      await copyCommand(code, link, status, " The linked command records a pass for 15 minutes.")();
    } catch (error) {
      if (link.isConnected && !mutating) status.textContent = error.message;
    } finally {
      requesting = false;
      link.removeAttribute("aria-disabled");
    }
  });
  section.append(link);
}

function renderFeatured(step) {
  const card = $("next");
  const heading = element("h2", step ? step.name : "You're caught up");
  heading.id = "next-title";
  heading.tabIndex = -1;
  if (!step) {
    card.replaceChildren(heading, element("p", "All exercises in this plan are complete or credited."));
    return;
  }
  const meta = element("div", null, "featured-meta");
  meta.append(element("span", "Next step"), element("span", step.minutes + " min"));
  card.replaceChildren(meta, heading, element("p", step.outcome));
  if (step.exerciseFile) {
    const path = element("p", "Edit ", "path");
    const file = element("code");
    const parts = step.exerciseFile.split("/");
    parts.forEach((part, index) => {
      file.append(part);
      if (index < parts.length - 1) file.append("/", element("wbr"));
    });
    path.append(file);
    card.append(path);
  }
  if (step.transfer) card.append(element("p", step.transfer, "transfer"));
  if (step.passCheck || step.checkCommand) card.append(passCheck(step));
  if (!step.linkedPractice) {
    const actions = element("div", null, "featured-actions");
    actions.append(progressButton(step));
    card.append(actions);
  }
}

function renderRoadmap(plan) {
  $("steps").replaceChildren(...plan.steps.map(step => {
    const current = step.id === plan.next?.id;
    const entry = element("li");
    entry.classList.add(current ? "current" : step.blockedBy ? "blocked" : step.done ? "done" : "upcoming");
    if (current) entry.setAttribute("aria-current", "step");
    const header = element("div", null, "step-header");
    const status = step.done ? (step.blockedBy ? "Completion kept · Blocked" : "Completed") : current ? "In focus · " + step.minutes + " min"
      : step.blockedBy ? "Blocked · " + step.minutes + " min" : step.minutes + " min";
    header.append(element("strong", step.name), element("span", status, step.blockedBy ? "blocked" : step.done ? "done" : current ? "active" : ""));
    entry.append(header);
    if (!current) {
      if (!step.done) entry.append(element("p", step.outcome, "muted"));
      if (step.blockedBy) {
        const reason = "Finish " + step.blockedBy + (step.done ? " before continuing from this step." : " first.");
        entry.append(element("p", reason, "muted"));
      } else if (!step.done && step.prerequisite) {
        entry.append(element("p", "Builds on " + step.prerequisite + ".", "muted"));
      }
    }
    if (step.done) entry.append(progressButton(step, true));
    return entry;
  }));
  $("empty-steps").hidden = !!plan.steps.length;
}

function renderPlanNotes(plan, scope) {
  const visible = new Set([...plan.steps.map(step => step.name), ...plan.credits.map(credit => credit.skill)]);
  const included = (scope.add ?? []).map(skillName).filter(name => visible.has(name));
  const excluded = (scope.remove ?? []).map(skillName).filter(name => !visible.has(name));
  const notes = [];
  if (included.length) notes.push("Included for this goal: " + included.join(", ") + ".");
  if (excluded.length) notes.push("Excluded for this goal: " + excluded.join(", ") + ".");
  notes.push(...(plan.scopeNotes ?? []));
  const carried = plan.completedOutside ?? [];
  $("scope-notes").replaceChildren(...notes.map(note => element("li", note)));
  $("completed-outside").hidden = !carried.length && !plan.completedOutsidePlan;
  $("completed-outside").textContent = carried.length
    ? "Previous completions kept: " + carried.join(", ") + "."
    : plan.completedOutsidePlan ? plan.completedOutsidePlan + " earlier completions kept outside this plan." : "";
  $("plan-notes").hidden = !notes.length && $("completed-outside").hidden;
}

function render(snapshot) {
  for (const [goal, draft] of scopeDrafts) {
    if (sameScope(draft, savedScope(goal))) scopeDrafts.set(goal, scopeDraft(savedScope(goal, snapshot)));
  }
  saved = snapshot;
  stopWatchingPractice();
  clearCoaching();
  const plan = snapshot.plan;
  $("workspace").hidden = !plan;
  $("plan-view").hidden = !plan;
  $("plan-content").hidden = !plan;
  $("skill-route").hidden = !plan?.steps.length;
  $("profile-link").hidden = !plan;
  $("plan-link").textContent = plan ? "Learning plan" : "Warm-up";
  if (plan) cancelWarmupRequest();
  updateLaunchLinks(!!plan);
  $("next").classList.remove("check-advanced");
  $("welcome").hidden = !!plan;
  $("workspace").classList.toggle("has-plan", !!plan);
  $("profile-overview").hidden = !snapshot.profile;
  $("plan-progress").hidden = !plan?.steps.length;

  if (plan) {
    const done = plan.steps.filter(step => step.done).length;
    const total = plan.steps.length;
    const progress = $("plan-progress");
    const sessions = plan.estimatedSessions;
    $("plan-title").textContent = goalName(snapshot.profile.goal);
    const skills = snapshot.profile.known.length;
    $("profile-overview").textContent = snapshot.profile.minutes + " min per session · " + skills +
      (skills === 1 ? " skill added" : " skills added");
    $("plan-meta").textContent = done + " of " + total + " steps complete" +
      (plan.minutesLeft ? " · " + plan.minutesLeft + " min left · about " + sessions + " session" + (sessions === 1 ? "" : "s") : "");
    progress.max = Math.max(total, 1);
    progress.value = done;
    renderFeatured(plan.next);
    $("coach-panel").hidden = !plan.next;
    $("coach").textContent = plan.next?.passCheck ? "Get a coaching hint" : "Tailor this exercise";
    $("failed-check-panel").hidden = !plan.next?.linkedPractice;
    $("failed-approach-fields").hidden = !catalog.failedCheckModel;
    if (!plan.next?.linkedPractice) {
      $("failed-check-panel").open = false;
      $("failed-check-form").reset();
    }
    renderPlanNotes(plan, savedScope(snapshot.profile.goal));
    $("credits-panel").hidden = !plan.credits.length;
    $("credits").replaceChildren(...plan.credits.map(credit => {
      const item = element("li");
      item.append(element("strong", credit.skill), element("span", credit.reason));
      return item;
    }));
    renderRoadmap(plan);
    renderRoute(plan);
  } else {
    $("plan-title").textContent = "Build on what you know.";
    $("plan-meta").textContent = "Choose a goal, get credit for skills you bring, and practise the next skill on your path.";
  }
  renderDraftLists();
  updateDraftStatus();
  syncControls();
}

function saveProfile(statusId = "profile-status") {
  if (!ready || mutating) return;
  const body = formBody();
  void mutate(statusId, async () => {
    const snapshot = await call("profile", body);
    if (snapshot.revision !== saved.revision) {
      const firstPlan = !saved.profile;
      scopeDrafts.set(body.goal, scopeDraft(savedScope(body.goal, snapshot)));
      render(snapshot);
      if (firstPlan) $("profile-editor").open = false;
    } else updateDraftStatus();
    feedback("profile-status", "Learning plan saved.");
    if (statusId === "launch-status") $("next-title").classList.add("launch-enter");
    focusPlan("plan-title");
  });
}

$("profile-form").addEventListener("submit", event => {
  event.preventDefault();
  saveProfile();
});

$("goal").addEventListener("change", () => {
  if (!ready || mutating) return;
  renderDraftLists();
  dirty();
});

for (const id of ["months", "minutes"]) {
  $(id).addEventListener("input", () => { if (ready && !mutating) dirty(); });
}

$("mark-known").addEventListener("click", () => {
  if (!ready || mutating) return;
  known.set(Number($("known-skill").value), Number($("level").value));
  renderDraftLists();
  dirty();
});

$("known-skill").addEventListener("change", () => {
  if (ready) updateSkillActions();
});
$("scope-skill").addEventListener("change", updateSkillActions);

for (const [button, add] of [["scope-add", true], ["scope-remove", false]]) {
  $(button).addEventListener("click", () => {
    if (!ready || mutating) return;
    const draft = activeScope();
    const id = Number($("scope-skill").value);
    const selected = add ? draft.add : draft.remove;
    const deselected = add ? draft.remove : draft.add;
    selected.add(id);
    deselected.delete(id);
    renderDraftLists();
    dirty();
  });
}

$("example").addEventListener("click", () => {
  if (!ready || mutating) return;
  const skills = [...launchSkills].map(id => ({id, level: 2}));
  fillProfile({goal: launchGoal, months: 0, minutes: 20, known: skills});
  renderDraftLists();
  dirty();
  saveProfile("launch-status");
});

function renderCoaching(response, step) {
  const card = element("div", null, "coaching-card");
  const local = response.source === "local";
  const title = {
    live: "Live model coaching",
    "local-model": "Local model coaching",
    local: "Built-in exercise"
  }[response.source] ?? "Coaching";
  card.append(element("strong", title));
  if (response.hint) card.append(element("p", response.hint));
  if (!step.passCheck) {
    if (response.task) card.append(element("p", response.task));
    if (response.check) card.append(element("p", "Pass check: " + response.check));
  } else if (local) {
    card.append(element("p", "You can continue with the pass check above.", "muted"));
  }
  if (response.note) card.append(element("p", response.note, "muted"));
  $("coaching").replaceChildren(card);
}

$("coach").addEventListener("click", async () => {
  const step = saved?.plan?.next;
  if (!step || mutating || coachRequest) return;
  const request = new AbortController();
  coachRequest = request;
  syncControls();
  $("coaching").replaceChildren(element("p", "Preparing coaching…", "feedback"));
  try {
    const result = await call("coach", {}, request.signal);
    if (coachRequest !== request) return;
    if (result.stepId === step.id) renderCoaching(result.coaching, step);
    else $("coaching").replaceChildren(element("p", "The saved step changed. Reload to continue with the current plan.", "feedback"));
  } catch (error) {
    if (coachRequest === request) $("coaching").replaceChildren(element("p", error.message, "feedback error"));
  } finally {
    if (coachRequest === request) {
      coachRequest = undefined;
      syncControls();
    }
  }
});

function showFailedAdvice(advice) {
  const card = element("div", null, "coaching-card check-results");
  const facts = element("dl", null, "check-facts");
  for (const [label, value] of [["Input", advice.input], ["Expected", advice.expected], ["Actual", advice.actual]]) {
    const fact = element("div", null, "check-fact");
    const definition = element("dd");
    definition.append(element("code", value));
    fact.append(element("dt", label), definition);
    facts.append(fact);
  }
  card.append(element("h4", "From the pasted check report"), facts);
  const builtIn = element("div", null, "advice-block");
  builtIn.append(element("strong", "Built-in hint"), element("p", advice.builtIn));
  card.append(builtIn);
  if (advice.probe) {
    const model = element("div", null, "advice-block model-advice");
    model.append(element("strong", "Model-selected debugging step"), element("p", advice.probe.hint));
    if (advice.note) model.append(element("p", advice.note, "muted"));
    card.append(model);
  } else if (advice.note) {
    card.append(element("p", advice.note, "muted"));
  }
  $("failed-advice").replaceChildren(card);
}

$("failed-check-form").addEventListener("submit", async event => {
  event.preventDefault();
  const step = saved?.plan?.next;
  if (!step?.linkedPractice || mutating || coachRequest) return;
  const request = new AbortController();
  const report = $("failed-report").value.trim();
  const approach = $("failed-approach").value.trim();
  const body = {report, stepId: step.id};
  let showedBuiltIn = false;
  coachRequest = request;
  syncControls();
  $("failed-advice").replaceChildren(element("p", "Reading the failed check…", "feedback"));
  try {
    const initial = await call("check-coach", {...body, useModel: false}, request.signal);
    if (coachRequest !== request) return;
    showFailedAdvice(initial.advice);
    showedBuiltIn = true;
    if (catalog.failedCheckModel && approach) {
      $("failed-advice").append(element("p", "Checking your note with the local model…", "feedback"));
      const response = await call("check-coach", {...body, approach}, request.signal);
      if (coachRequest === request) showFailedAdvice(response.advice);
    }
  } catch (error) {
    if (coachRequest !== request) return;
    const message = element("p", error.message, "feedback error");
    if (showedBuiltIn) {
      $("failed-advice").querySelector(".feedback")?.remove();
      $("failed-advice").append(message);
    } else $("failed-advice").replaceChildren(message);
  } finally {
    if (coachRequest === request) {
      coachRequest = undefined;
      syncControls();
    }
  }
});

let roundIndex = 0, optionId, warmupResult, warmupRequest, previousRun;
let launchGoal = "kotlin-api";
const launchSkills = new Set();

function updateLaunchLinks(hasPlan) {
  const heading = hasPlan ? "#plan-title" : $("warmup").hidden ? "#launch-title" : "#welcome-title";
  for (const id of ["skip-content", "workspace-home", "plan-link"]) $(id).href = heading;
  if (!hasPlan) $("plan-link").textContent = $("warmup").hidden ? "Choose a goal" : "Warm-up";
}

function setTraceStatus(label, tone = "") {
  $("trace-status").textContent = label;
  $("trace-status").dataset.tone = tone;
}

function inspectTraceStep(step, before, button) {
  for (const item of $("trace-events").children) {
    const current = item.firstElementChild;
    current.setAttribute("aria-pressed", String(current === button));
  }
  const label = before === step.value ? "Value carried forward" : "Value at " + step.label;
  const content = [element("span", label)];
  if (before !== step.value) content.push(element("code", before, "trace-before"), element("span", "→"));
  content.push(element("code", step.value));
  $("trace-inspector").replaceChildren(...content);
}

function showTraceCase(index, animate = false) {
  const check = warmupResult.checks[index];
  setTraceStatus(check.passed ? "Case passed" : "Value mismatch", check.passed ? "pass" : "fail");
  $("round-input").textContent = check.input;
  $("round-target").textContent = check.expected;
  $("trace-empty").hidden = true;
  $("trace-inspector").hidden = false;

  [...$("trace-cases").children].forEach((button, current) => button.setAttribute("aria-pressed", String(current === index)));
  const steps = [...check.events, {label: "Returned", value: check.actual}];
  const valueBefore = current => steps[current - 1]?.value ?? check.input;
  const items = steps.map((step, current) => {
    const item = element("li");
    const button = element("button", null, "trace-node");
    button.type = "button";
    if (current === steps.length - 1) button.dataset.tone = check.passed ? "pass" : "fail";
    button.append(element("span", step.label), element("code", step.value));
    button.addEventListener("click", () => inspectTraceStep(step, valueBefore(current), button));
    item.append(button);
    return item;
  });
  const list = $("trace-events");
  list.classList.toggle("trace-animate", animate);
  list.replaceChildren(...items);
  inspectTraceStep(steps.at(-1), valueBefore(steps.length - 1), items.at(-1).firstElementChild);

  const previous = previousRun?.checks[index];
  $("trace-previous").hidden = !previous || previous.actual === check.actual;
  if (!$("trace-previous").hidden) {
    $("trace-previous").replaceChildren(element("span", "Previous return"), element("code", previous.actual),
      element("span", "→"), element("code", check.actual));
  }
}

function renderTrace() {
  $("trace-jump").hidden = !warmupResult;
  if (!warmupResult) {
    const {example} = catalog.warmup[roundIndex];
    $("round-input").textContent = example.input;
    $("round-target").textContent = example.expected;
    $("trace-events").replaceChildren();
    $("trace-cases").hidden = true;
    $("trace-empty").hidden = false;
    $("trace-inspector").hidden = true;
    $("trace-previous").hidden = true;
    return;
  }
  $("trace-cases").replaceChildren(...warmupResult.checks.map((check, index) => {
    const button = element("button", (check.passed ? "✓ " : "× ") + check.label, "trace-case");
    button.type = "button";
    button.dataset.tone = check.passed ? "pass" : "fail";
    button.addEventListener("click", () => showTraceCase(index));
    return button;
  }));
  $("trace-cases").hidden = false;
  const failure = warmupResult.checks.findIndex(check => !check.passed);
  showTraceCase(Math.max(0, failure), true);
}

function cancelWarmupRequest() {
  warmupRequest?.abort();
  warmupRequest = undefined;
}

function drawWarmupResult() {
  const round = catalog.warmup[roundIndex];
  const passed = warmupResult && !warmupResult.advice;
  const advice = warmupResult?.advice;
  $("warmup-hint").hidden = !advice || !catalog.failedCheckModel;
  $("warmup-hint").setAttribute("aria-disabled", String(!!warmupRequest || !!advice?.probe));
  $("warmup-hint").textContent = advice?.probe ? "Coach hint shown" : "Ask local coach";
  $("next-round").hidden = !passed;
  const final = roundIndex === catalog.warmup.length - 1;
  $("next-round").textContent = final ? (saved?.plan ? "Return to my plan" : "Choose what to build ↗") : "Try the edge case →";
  if (!warmupResult) {
    $("warmup-result").replaceChildren();
    return;
  }
  const panel = element("div", null, passed ? "warmup-feedback passed" : "warmup-feedback failed");
  const count = warmupResult.checks.filter(check => check.passed).length;
  panel.append(element("strong", (passed ? "✓ " : "") + count + "/" + warmupResult.checks.length + " checks passed"));
  if (passed) {
    panel.append(element("p", round.takeaway));
  } else {
    if (warmupResult.checks[0].passed) {
      const evidence = element("p", "Returned ");
      evidence.append(element("code", advice.actual), " for ", element("code", advice.input),
        ". Expected ", element("code", advice.expected), ".");
      panel.append(evidence);
    }
    panel.append(element("p", advice.builtIn));
    if (advice.probe) {
      const hint = element("div", null, "warmup-hint");
      hint.append(element("strong", "Local coach"), element("p", advice.probe.hint));
      if (advice.note) hint.append(element("p", advice.note, "muted"));
      panel.append(hint);
    } else if (advice.note) panel.append(element("p", advice.note, "muted"));
  }
  $("warmup-result").replaceChildren(panel);
}

function showRound(moveFocus = false) {
  const round = catalog.warmup[roundIndex];
  optionId = undefined;
  warmupResult = undefined;
  previousRun = undefined;
  $("round-title").textContent = round.title;
  $("round-count").textContent = (roundIndex + 1) + " / " + catalog.warmup.length;
  $("round-task").textContent = round.task;
  $("round-options").replaceChildren(...round.options.map(option => {
    const button = element("button", null, "code-option");
    button.type = "button";
    button.setAttribute("aria-pressed", "false");
    const play = element("span", "▶", "choice-play");
    play.setAttribute("aria-hidden", "true");
    button.append(play, element("code", option.code));
    button.addEventListener("click", () => {
      if (optionId === option.id && (warmupRequest || warmupResult)) return;
      cancelWarmupRequest();
      optionId = option.id;
      if (warmupResult) previousRun = warmupResult;
      warmupResult = undefined;
      for (const choice of $("round-options").children) choice.setAttribute("aria-pressed", String(choice === button));
      drawWarmupResult();
      renderTrace();
      setTraceStatus("Running checks");
      void runWarmup(false);
    });
    return button;
  }));
  $("warmup-round").hidden = false;
  $("skip-warmup").hidden = false;
  feedback("warmup-status", "");
  drawWarmupResult();
  renderTrace();
  setTraceStatus("Ready");
  if (moveFocus) $("round-title").focus();
}

async function runWarmup(useModel) {
  if (!optionId || warmupRequest || (useModel && (!warmupResult?.advice || warmupResult.advice.probe))) return;
  const request = new AbortController();
  warmupRequest = request;
  const round = catalog.warmup[roundIndex];
  $("warmup-hint").setAttribute("aria-disabled", "true");
  feedback("warmup-status", useModel ? "Asking the local coach…" : "Checking the expression…");
  try {
    const result = await call("warmup", {round: round.id, option: optionId, useModel}, request.signal);
    if (warmupRequest !== request) return;
    warmupResult = result;
    feedback("warmup-status", "");
    if (!useModel) renderTrace();
  } catch (error) {
    if (warmupRequest === request) {
      feedback("warmup-status", error.message + " Try again.", true);
      if (!useModel) setTraceStatus("Check interrupted", "fail");
    }
  } finally {
    if (warmupRequest === request) {
      warmupRequest = undefined;
      drawWarmupResult();
    }
  }
}

function showLaunch(passed) {
  if (saved?.plan) { location.assign("/workspace"); return; }
  cancelWarmupRequest();
  $("warmup").hidden = true;
  $("launch-plan").hidden = false;
  $("launch-label").textContent = passed ? "Kotlin warm-up cleared" : "Your learning path";
  $("launch-handoff").hidden = !passed;
  updateLaunchLinks(false);
  $("launch-title").focus();
}

function updateTransferPreview() {
  const credited = [...launchSkills].map(skillName);
  const transfer = launchGoal === "kotlin-api" && credited.includes("TypeScript");
  const note = $("transfer-preview");
  note.hidden = !transfer;
  note.replaceChildren("You already know ", element("code", "?."), " in TypeScript. You’ll use the same idea for nullable inputs in Kotlin.");
}

function fillLaunchChoices() {
  const descriptions = {
    "kotlin-api": "Kotlin, data and deployment",
    android: "Kotlin and mobile UI",
    "ai-engineer": "Python, models and deployment"
  };
  $("goal-choices").replaceChildren(...catalog.goals.map(goal => {
    const button = element("button", null, "goal-choice");
    button.type = "button";
    button.setAttribute("aria-pressed", String(goal.id === launchGoal));
    button.append(element("strong", goal.label));
    if (descriptions[goal.id]) button.append(element("span", descriptions[goal.id]));
    button.addEventListener("click", () => {
      launchGoal = goal.id;
      updateTransferPreview();
      for (const choice of $("goal-choices").children) choice.setAttribute("aria-pressed", String(choice === button));
    });
    return button;
  }));
  const skills = ["TypeScript", "MySQL", "Git", "REST API"].map(name => catalog.skills.find(skill => skill.name === name));
  $("launch-skills").replaceChildren(...skills.filter(Boolean).map(skill => {
    const button = element("button", skill.name, "secondary");
    button.type = "button";
    button.setAttribute("aria-pressed", "false");
    button.addEventListener("click", () => {
      if (launchSkills.has(skill.id)) launchSkills.delete(skill.id);
      else launchSkills.add(skill.id);
      button.setAttribute("aria-pressed", String(launchSkills.has(skill.id)));
      updateTransferPreview();
    });
    return button;
  }));
}

$("warmup-hint").addEventListener("click", () => runWarmup(true));
$("next-round").addEventListener("click", () => {
  if (!warmupResult || warmupResult.advice) return;
  if (roundIndex + 1 >= catalog.warmup.length) showLaunch(true);
  else {
    roundIndex += 1;
    showRound(true);
  }
});
$("skip-warmup").addEventListener("click", () => showLaunch(false));
$("back-to-warmup").addEventListener("click", () => {
  $("launch-plan").hidden = true;
  $("warmup").hidden = false;
  updateLaunchLinks(false);
  feedback("warmup-status", "");
  drawWarmupResult();

  $("round-title").focus();
});

(async () => {
  try {
    catalog = await call("catalog");
    $("goal").replaceChildren(...catalog.goals.map(goal => new Option(goal.label, goal.id)));
    for (const id of ["known-skill", "scope-skill"]) {
      const placeholder = new Option("Choose a skill", "");
      placeholder.disabled = true;
      $(id).replaceChildren(placeholder, ...catalog.skills.map(skill => new Option(skill.name, skill.id)));
      $(id).value = "";
    }
    const initial = await call("state");
    fillProfile(initial.profile);
    $("profile-editor").open = !initial.profile;
    ready = true;
    const repair = new URLSearchParams(location.search).get("repair") === "mailroom";
    render(initial);
    if (!initial.profile || repair) {
      fillLaunchChoices();
      if (repair) roundIndex = catalog.warmup.findIndex(round => round.id === "separator");
      showRound();
      if (repair) {
        $("workspace").hidden = true;
        $("welcome").hidden = false;
        $("welcome-title").textContent = "Repair Dot’s sorter.";
        if (initial.profile) {
          $("profile-link").hidden = true;
          $("skip-warmup").textContent = "Return to my plan";
          updateLaunchLinks(false);
        }
        const broken = catalog.warmup[roundIndex].options.findIndex(option => option.id === "contains");
        $("round-options").children[broken].click();
      }
    }
    feedback("profile-status", "");
  } catch (error) {
    feedback("warmup-status", "Could not load Skill Relay. Reload to retry. " + error.message, true);
  }
})();
