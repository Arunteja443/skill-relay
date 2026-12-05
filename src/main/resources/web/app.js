"use strict";
const $ = id => document.getElementById(id);
let catalog, saved, ready = false;
let known = new Map(), add = new Set(), remove = new Set();
let coachVersion = 0, draftDirty = false;
const levelNames = {1:"Introduced",2:"Working",3:"Advanced"};
const el = (kind, value, className) => {
  const node = document.createElement(kind);
  if (value != null) node.textContent=value;
  if (className) node.className=className;
  return node;
};
async function call(path, body) {
  const res=await fetch("/api/"+path, body === undefined ? {} : {
    method:"POST",headers:{"Content-Type":"application/json"},body:JSON.stringify(body)
  });
  const result=await res.json();
  if(!res.ok) throw new Error(result.error || "Request failed");
  return result;
}
function status(message,error=false) { $("status").textContent=message; $("status").className=error?"error":""; }
function dirty() { draftDirty=true; status("Unsaved edits. Save to update your learning path."); }
function skillName(id) { return catalog.skills.find(s=>s.id===id)?.name ?? "Unknown skill"; }
function option(key,name) { const entry=el("option",name); entry.value=key; return entry; }
function chips() {
  const chip=(label,onRemove)=>{
    const li=el("li"), button=el("button",label+" ×");
    button.type="button"; button.setAttribute("aria-label","Remove "+label);
    button.addEventListener("click",()=>{onRemove();chips();dirty();}); li.append(button); return li;
  };
  $("known-list").replaceChildren(...[...known].map(([id,level])=>chip(skillName(id)+" · "+levelNames[level],()=>known.delete(id))));
  $("scope-list").replaceChildren(...[...add].map(id=>chip("Include "+skillName(id),()=>add.delete(id))),
    ...[...remove].map(id=>chip("Exclude "+skillName(id),()=>remove.delete(id))));
}
function fill(p) {
  if(!p) return;
  $("goal").value=p.goal; $("months").value=p.months; $("minutes").value=p.minutes;
  known=new Map(p.known.map(item=>[item.id,item.level]));
  add=new Set(p.add); remove=new Set(p.remove); chips();
}
function update(snapshot) {
  saved=snapshot; coachVersion++; $("coaching").replaceChildren(); $("coach").disabled=false;
  const p=snapshot.plan;
  $("next").hidden=!p; $("coach-panel").hidden=!p?.next;
  $("gaps-title").hidden=!p; $("credits-title").hidden=!p?.credits?.length;
  $("steps").replaceChildren(); $("credits").replaceChildren();
  if(!p) return;
  const done=p.steps.filter(s=>s.done).length;
  $("plan-meta").textContent=done+" of "+p.steps.length+" complete · "+p.minutesLeft+" min left · about "+
    p.estimatedSessions+" session(s) at your current pace"+(p.completedOutsidePlan?" · "+p.completedOutsidePlan+" earlier completion(s) kept outside this plan":"")+".";
  $("next").replaceChildren(el("strong",p.next?"Next: "+p.next.name:"You're caught up"),
    el("p",p.next?p.next.outcome:"No open steps for this scope. Add a new goal when you're ready."));
  if(p.next?.passCheck) $("next").append(el("p","Pass check: "+p.next.passCheck));
  $("coach").textContent=p.next?.passCheck?"Get a coaching hint":"Tailor the next exercise";
  for(const s of p.steps) {
    const li=el("li"), button=el("button",s.done?"Undo completion":"Mark complete","quiet");
    button.disabled=!s.done && p.next?.id!==s.id;
    button.setAttribute("aria-label",(s.done?"Undo completion: ":"Mark complete: ")+s.name);
    button.onclick=async()=>{
      button.disabled=true;
      try { update(await call("progress",{id:s.id,done:!s.done}));status(s.done?"Step reopened.":"Progress saved.",false);if(draftDirty) dirty(); }
      catch(e){ status(e.message,true);button.disabled=false; }
    };
    li.append(el("strong",s.name+(s.done?" · Done":" · "+s.minutes+" min")),el("p",s.outcome));
    if(s.transfer) li.append(el("p",s.transfer,"muted"));
    li.append(button);$("steps").append(li);
  }
  for(const c of p.credits) $("credits").append(el("li",c.skill+" · "+c.reason));
}
$("profile-form").addEventListener("submit", async e=>{
  e.preventDefault();if(!ready)return;
  $("save").disabled=true;
  try{
    const body={goal:$("goal").value,months:Number($("months").value),minutes:Number($("minutes").value),
      known:[...known].map(([id,level])=>({id,level})),add:[...add],remove:[...remove]};
    update(await call("profile",body));draftDirty=false;status("Profile saved and path updated.");
  } catch(e){status(e.message,true);} finally{$("save").disabled=false;}
});
for(const id of ["goal","months","minutes"]) $(id).addEventListener("change",()=>{if(ready)dirty();});
$("mark-known").onclick=()=>{if(!ready)return;known.set(Number($("known-skill").value),Number($("level").value));chips();dirty();};
for(const id of ["scope-add","scope-remove"]) {
  $(id).onclick=()=>{if(!ready)return;
    const skill=Number($("scope-skill").value), a=id==="scope-add"?add:remove, b=id==="scope-add"?remove:add;
    a.add(skill);b.delete(skill);chips();dirty();
  };
}
$("example").onclick=()=>{ if(!ready)return;
  const sample=["Git","TypeScript","MySQL","REST API"].map(name=>({id:catalog.skills.find(s=>s.name===name).id,level:2}));
  fill({goal:"kotlin-api",months:36,minutes:20,known:sample,add:[],remove:[]});dirty();
};
$("coach").onclick=async()=>{
  if(!saved?.plan?.next)return;
  const token=++coachVersion; $("coach").disabled=true;
  $("coaching").replaceChildren(el("p","Preparing an exercise…"));
  try{
    const result=await call("coach",{});
    if(token!==coachVersion || result.stepId!==saved.plan.next?.id)return;
    const c=result.coaching;
    $("coaching").replaceChildren(el("strong",c.source==="live"?"Live model coaching":c.source==="local-model"?"Local model coaching":"Local exercise"),
      el("p",c.task),el("p","Pass check: "+c.check));
    if(c.hint)$("coaching").append(el("p","Hint: "+c.hint));
    if(c.note)$("coaching").append(el("p",c.note,"muted"));
  }catch(e){if(token===coachVersion)$("coaching").replaceChildren(el("p",e.message,"error"));}
  finally{if(token===coachVersion)$("coach").disabled=false;}
};
(async()=>{
  try{
    catalog=await call("catalog");
    $("goal").replaceChildren(...catalog.goals.map(g=>option(g.id,g.label)));
    for(const id of ["known-skill","scope-skill"]) $(id).replaceChildren(...catalog.skills.map(s=>option(s.id,s.name)));
    const initial=await call("state");fill(initial.profile);update(initial);ready=true;
  }catch(e){status("Could not load Skill Relay. Reload to retry. "+e.message,true);}
})();
