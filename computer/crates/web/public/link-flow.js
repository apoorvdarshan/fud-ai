// Connecting the phone, and choosing which diary this computer uses.
//   openSheet("link")                       the whole flow in a window (from the shell, so it survives a change of diary)
//   html`<${LinkFlow} onDone=${() => …} />`  the same inside a page
//   html`<${DiaryChoice} status=${await api.act("link_status")} onDone />`  only the choice, for Settings
import { html, useState, useEffect, useRef, api, attempt, t } from "/lib.js";
import { Card, Button, Icon, IconTile, Field, Notice, Spinner, List, Row, toast } from "/ui.js";

const total = counts => (counts ? counts.total ?? ["foods", "food", "water", "weights", "weight", "fasts", "workouts", "bodyFat", "measurements"].reduce((all, key) => all + (+counts[key] || 0), 0) : 0);

const Option = ({ name, checked, onChange, icon, title, text }) => html`<label class=${`choice ${checked ? "on" : ""}`}><input type="radio" name=${name} checked=${checked} onChange=${onChange} /><${IconTile} icon=${icon} color=${checked ? "accent" : "muted"} size=${44} /><span class="row-text"><b>${title}</b><small>${text}</small></span><span class="choice-dot" aria-hidden="true"></span></label>`;

export function DiaryChoice({ status, onDone, first }) {
  const name = status.phone?.name || status.name || t("your phone");
  const [diary, setDiary] = useState(first ? "phone" : status.diary || "phone"), [step, setStep] = useState("choose"), [busy, setBusy] = useState(false), [result, setResult] = useState(null);
  const own = status.move && !status.move.asked ? total(status.move) : 0;
  const [plan, setPlan] = useState(null);
  const use = async () => {
    setBusy(true);
    const done = await attempt(() => api.act("link_use", { diary, ...(status.phone?.id ? { phone: status.phone.id } : {}) }));
    setBusy(false);
    if (!done) return;
    if (diary === "phone" && own > 0) { setStep("move"); api.act("link_move", {}).then(setPlan, () => setPlan({})); } else onDone?.(diary);
  };
  const move = async yes => {
    if (!yes) { await attempt(() => api.act("link_move", { skip: true })); onDone?.(diary); return; }
    setBusy(true);
    const done = await attempt(() => api.act("link_move", { confirm: true }));
    setBusy(false);
    if (done) setResult(done);
  };
  if (result) return html`<div class="stack-l link-step"><${IconTile} icon=${result.finished === false ? "warning" : "check"} color=${result.finished === false ? "warn" : "food"} size=${64} /><p>${result.message || t("Your entries were added to your phone.")}</p>
    ${result.finished === false && html`<${Button} kind="soft" busy=${busy} onClick=${() => { setResult(null); move(true); }}>${t("Add the rest")}<//>`}<${Button} onClick=${() => onDone?.(diary)}>${t("Done")}<//></div>`;
  if (step === "move") {
    const add = plan?.add ? total(plan.add) : own;
    return html`<div class="stack-l link-step"><${IconTile} icon="move" size=${64} /><h3>${t("Add this computer's entries to your phone?")}</h3>
      <p class="muted">${plan && plan.add && add === 0 ? t("Your phone has all of them already.") : t("There are {n} entries here that your phone doesn't have. They are copied, and this computer keeps its own too.", { n: add })}</p>
      ${plan?.stays?.length > 0 && html`<ul class="stays">${plan.stays.map(text => html`<li key=${text}>${text}</li>`)}</ul>`}
      ${busy && html`<div class="line"><${Spinner} /><span role="status">${t("Adding them. Keep Fud AI open on your phone.")}</span></div>`}
      <div class="link-buttons"><${Button} kind="soft" disabled=${busy} onClick=${() => move(false)}>${t("Leave them here")}<//><${Button} busy=${busy} onClick=${() => (plan?.add && add === 0 ? move(false) : move(true))}>${plan?.add && add === 0 ? t("Done") : t("Add {n} entries", { n: add })}<//></div></div>`;
  }
  return html`<form class="stack-l" onSubmit=${event => { event.preventDefault(); use(); }}>
    <div class="stack" role="radiogroup" aria-label=${t("Which diary to use")}>
      <${Option} name="diary" checked=${diary === "phone"} onChange=${() => setDiary("phone")} icon="phone" title=${t("Use my phone's diary")} text=${t("The same meals, goals and settings here and on {name}.", { name })} />
      <${Option} name="diary" checked=${diary === "computer"} onChange=${() => setDiary("computer")} icon="computer" title=${t("Keep this computer separate")} text=${t("This computer has its own diary. {name} stays as it is.", { name })} /></div>
    <p class="muted small">${t("You can change this any time in Settings. Neither diary is ever deleted by it.")}</p>
    <${Button} type="submit" wide busy=${busy}>${t("Continue")}<//></form>`;
}

export function LinkFlow({ onDone, onLater }) {
  const [step, setStep] = useState("start"), [code, setCode] = useState(null), [problem, setProblem] = useState(null), [address, setAddress] = useState(""), [typing, setTyping] = useState(false), [status, setStatus] = useState(null), [apps, setApps] = useState({});
  const turn = useRef(0);
  useEffect(() => { api.act("link_status").then(now => { setApps(now.getApp || {}); }, () => {}); return () => { turn.current++; }; }, []);
  const start = async () => {
    const mine = ++turn.current;
    setProblem(null); setStep("looking");
    try {
      const begun = await api.act("link_start", address.trim() ? { address: address.trim() } : {});
      if (turn.current !== mine) return;
      setCode(begun.code); setStep("code");
      const done = await api.act("link_finish");
      if (turn.current !== mine) return;
      setStatus(done); setStep("choice");
    } catch (error) { if (turn.current === mine) { setProblem(error.message); setStep("start"); } }
  };
  if (step === "choice") return html`<div class="stack-l"><div class="link-step"><${IconTile} icon="check" color="food" size=${64} /><h3>${t("{name} is connected", { name: status.name || status.phone?.name || t("Your phone") })}</h3><p class="muted">${t("Which diary should this computer use?")}</p></div><${DiaryChoice} first status=${status} onDone=${onDone} /></div>`;
  if (step === "code") return html`<div class="stack-l link-step"><h3>${t("Does your phone show this code?")}</h3><output class="link-code" aria-label=${[...String(code)].join(" ")}>${code}</output>
    <p class="muted">${t("If it is the same, tap Allow on the phone. If it is different, tap Don't Allow.")}</p><div class="line muted"><${Spinner} /><span role="status">${t("Waiting for your phone")}</span></div>
    <${Button} kind="plain" onClick=${() => { turn.current++; setStep("start"); }}>${t("Cancel")}<//></div>`;
  return html`<div class="stack-l">
    <ol class="steps"><li><b>${t("Open Fud AI on your phone")}</b><span>${t("Phone and computer have to be on the same Wi-Fi, or both on Tailscale.")}</span></li><li><b>${t("Go to Settings → Connect to Computer")}</b><span>${t("Leave that page open.")}</span></li><li><b>${t("Find it from here")}</b><span>${t("Both screens then show the same code, and you tap Allow.")}</span></li></ol>
    ${problem && html`<${Notice} kind="bad">${problem}<//>`}
    <form class="stack" onSubmit=${event => { event.preventDefault(); start(); }}>${typing && html`<${Field} label=${t("Address shown on the phone")} placeholder="192.168.1.20" value=${address} onChange=${setAddress} autofocus autocomplete="off" />`}
      <${Button} type="submit" wide icon="phone" busy=${step === "looking"}>${step === "looking" ? t("Looking for your phone") : t("Find my phone")}<//></form>
    <div class="line wrap between">${!typing ? html`<${Button} kind="plain" small onClick=${() => setTyping(true)}>${t("Type its address")}<//>` : html`<span></span>`}${onLater && html`<${Button} kind="plain" small onClick=${onLater}>${t("Not now")}<//>`}</div>
    ${(apps.ios || apps.android) && html`<p class="muted small">${t("No app yet? Get it for")} ${apps.ios && html`<a href=${apps.ios} target="_blank" rel="noreferrer">iPhone</a>`}${apps.ios && apps.android && ` ${t("or")} `}${apps.android && html`<a href=${apps.android} target="_blank" rel="noreferrer">Android</a>`}.</p>`}
  </div>`;
}
