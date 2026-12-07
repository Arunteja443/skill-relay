"use strict";
const byId = id => document.getElementById(id);
let letters = [], index = 0, humanScore = 0, botScore = 0, stamped = false;
function loadLetter() {
  stamped = false;
  const item = letters[index];
  byId("tally").textContent = "Envelope " + (index + 1) + " of " + letters.length;
  byId("letter").hidden = false;
  byId("address").textContent = item.input.slice(1, -1);
  byId("letter").classList.remove("stamped");
  byId("mark").hidden = byId("next").hidden = true;
  byId("actions").hidden = false;
  byId("result").replaceChildren();
  if (index) byId("reject").focus();
}
function stamp(deliver) {
  if (stamped || !letters.length) return;
  stamped = true;
  const item = letters[index];
  const shouldDeliver = item.expected !== "null";
  const botDelivered = item.actual !== "null";
  const correct = deliver === shouldDeliver;
  humanScore += Number(correct);
  botScore += Number(item.passed);
  const mark = byId("mark");
  mark.textContent = deliver ? "Deliver" : "Return";
  mark.dataset.delivery = String(deliver);
  mark.hidden = false;
  byId("letter").classList.add("stamped");
  byId("actions").hidden = true;
  const title = document.createElement("strong");
  title.textContent = correct ? "Good call." : "That one got past you.";
  const explanation = document.createElement("p");
  const why = item.label === "Two separators" ? "Two @ signs. Dot only checked whether one existed."
    : shouldDeliver ? "The spaces come off and the address has one separator." : "There’s no @ to separate the two parts.";
  explanation.textContent = "Dot stamped “" + (botDelivered ? "Deliver" : "Return") + "”. " + why;
  byId("result").replaceChildren(title, explanation);
  byId("quip").textContent = item.label === "Two separators" ? "“I saw an @. Counting felt excessive.”"
    : shouldDeliver ? "“Another envelope. My lifelong training pays off.”" : "“No @? Even I have standards.”";
  const final = index === letters.length - 1;
  byId("tally").textContent = "You " + humanScore + " · Dot " + botScore + " / " + (index + 1);
  if (final) {
    title.textContent = humanScore > botScore ? "You beat the mailbot." : humanScore === botScore ? "A draw. Dot demands a recount." : "Dot wins this shift.";
    byId("repair").hidden = false;
    byId("repair").focus();
  } else {
    byId("next").textContent = "Open next envelope →";
    byId("next").hidden = false;
    byId("next").focus();
  }
}
async function start() {
  byId("retry").hidden = true;
  try {
    const state = await fetch("/api/state");
    if (!state.ok) throw Error();
    if ((await state.json()).profile && !new URLSearchParams(location.search).has("play")) {
      location.replace("/workspace");
      return;
    }
    const response = await fetch("/api/warmup",{method:"POST",headers:{"Content-Type":"application/json"},
      body:JSON.stringify({round:"separator",option:"contains",useModel:false})});
    if (!response.ok) throw Error();
    const checks = (await response.json()).checks;
    letters = ["Spaces and capitals", "No separator", "Two separators"].map(label => {
      const item = checks.find(check => check.label === label);
      if (!item) throw Error();
      return item;
    });
    loadLetter();
  } catch {
    byId("tally").textContent = "Sorting desk offline";
    byId("result").textContent = "Couldn’t load the Kotlin checks. Try reopening the mailbag.";
    byId("retry").hidden = false;
  }
}
byId("accept").onclick = () => stamp(true);
byId("reject").onclick = () => stamp(false);
byId("next").onclick = () => { if (stamped && index + 1 < letters.length) { index++; loadLetter(); } };
byId("retry").onclick = start;
start();
