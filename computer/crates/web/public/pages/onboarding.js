// The first start: a few questions, the plan, an AI and the phone. The answers stay in this window until the plan is saved.
import { html, useState, useEffect, useRef, api, attempt, extension, t, format, units, openSheet, useAppState, setAppState, appState, parseNumber, dayText } from "/lib.js";
import { Button, IconButton, Icon, IconTile, Field, NumberField, Segmented, Card, Notice, Mascot, Gauge, MacroBar, Tag } from "/ui.js";
import { ACTIVITIES, planFor, ageOn, YOUNGEST, LOWEST_ADVISED, LOWEST_BMI } from "/plan.js";
import { ConnectAi } from "/connect-ai.js";

const KEY = "onboarding";
const saved = () => { try { return JSON.parse(sessionStorage.getItem(KEY)) || {}; } catch { return {}; } };
const american = /^en-(US|LR)$|^my/.test(navigator.language);
const start = { goal: null, sex: null, birthday: "", metric: !american, heightCm: null, weightKg: null, activity: null, goalWeightKg: null, weeklyChangeKg: 0.5, custom: {} };
const LB = 0.45359237;

const Choice = ({ name, checked, onChange, icon, title, text }) => html`<label class=${`choice ${checked ? "on" : ""}`}><input type="radio" name=${name} checked=${checked} onChange=${onChange} />${icon && html`<${IconTile} icon=${icon} color=${checked ? "accent" : "muted"} size=${44} />`}<span class="row-text"><b>${title}</b>${text && html`<small>${text}</small>`}</span><span class="choice-dot" aria-hidden="true"></span></label>`;

export default function Onboarding() {
  const state = useAppState();
  const [a, setA] = useState(() => ({ ...start, ...saved().a })), [step, setStep] = useState(() => saved().step || "welcome"), [busy, setBusy] = useState(false);
  const head = useRef(), set = more => setA(old => ({ ...old, ...more }));
  useEffect(() => { try { sessionStorage.setItem(KEY, JSON.stringify({ a, step })); } catch { /* only for a reload */ } }, [a, step]);
  useEffect(() => { head.current?.focus({ preventScroll: true }); scrollTo(0, 0); }, [step]);

  const age = a.birthday ? ageOn(a.birthday) : null, moving = a.goal !== "maintain";
  const steps = ["welcome", "goal", "about", "size", "activity", ...(moving ? ["pace"] : []), "plan", "ai", ...(extension ? [] : ["phone"])], at = steps.indexOf(step), isLast = at === steps.length - 1;
  const weight = a.metric ? { unit: "kg", from: kg => kg, to: kg => kg } : { unit: "lb", from: kg => kg / LB, to: lb => lb * LB };
  const shown = kg => `${format.number(weight.from(kg), 1)} ${weight.unit}`;
  const wrongTarget = moving && a.goalWeightKg && a.weightKg && (a.goal === "lose" ? a.goalWeightKg >= a.weightKg : a.goalWeightKg <= a.weightKg);
  const formula = a.weightKg && a.heightCm && age && a.sex && a.activity ? planFor({ ...a, age, weeklyChangeKg: moving ? a.weeklyChangeKg : null }) : null;
  const plan = formula && { ...formula, ...a.custom };
  const ok = {
    welcome: true, goal: !!a.goal, about: !!a.sex && age >= YOUNGEST && age <= 120, size: a.heightCm >= 100 && a.heightCm <= 250 && a.weightKg >= 20 && a.weightKg <= 400,
    activity: !!a.activity, pace: !!a.goalWeightKg && !wrongTarget && a.goalWeightKg >= 20 && a.goalWeightKg <= 400, plan: !!plan, ai: true, phone: true,
  }[step];
  const next = () => setStep(steps[Math.min(steps.length - 1, at + 1)]), back = () => setStep(steps[Math.max(0, at - 1)]);
  const finish = async () => {
    setBusy(true);
    const { goal, sex, birthday, heightCm, weightKg, activity } = a, changed = Object.keys(a.custom).length > 0;
    const done = await attempt(() => api.act("onboard", {
      profile: { goal, sex, birthday, heightCm: +heightCm.toFixed(1), weightKg: +weightKg.toFixed(2), activity, goalWeightKg: moving ? +a.goalWeightKg.toFixed(2) : null, weeklyChangeKg: moving ? a.weeklyChangeKg : null },
      goals: changed ? { calories: plan.calories, protein: plan.protein, carbs: plan.carbs, fat: plan.fat } : null,
      units: a.metric ? { weight: "kg", height: "cm", water: "ml" } : { weight: "lb", height: "ftin", water: "oz" },
    }));
    setBusy(false);
    if (done) try { sessionStorage.removeItem(KEY); } catch { /* nothing kept */ }
  };
  const go = event => { event?.preventDefault(); if (!ok || busy) return; if (isLast) finish(); else next(); };

  const inches = a.heightCm ? a.heightCm / 2.54 : null, feet = inches ? Math.floor(Math.round(inches) / 12) : null, rest = inches ? Math.round(inches) % 12 : null;
  const days = moving && ok && step === "pace" ? Math.trunc((Math.abs(a.goalWeightKg - a.weightKg) / a.weeklyChangeKg) * 7) : null;
  const reach = days ? new Date(Date.now() + days * 864e5) : null;
  const bmi = a.goalWeightKg && a.heightCm ? a.goalWeightKg / (a.heightCm / 100) ** 2 : null;
  const paces = [[0.25, t("Slow"), t("Easiest to keep up")], [0.5, t("Steady"), t("A good start for most people")], [1, t("Fast"), t("Hard to keep up for long")]];
  const editPlan = (key, value) => {
    if (value === null) return;
    const now = { calories: plan.calories, protein: plan.protein, carbs: plan.carbs, fat: plan.fat, [key]: Math.round(value) };
    // Carbs take what is left; changing carbs moves the calories.
    if (key === "carbs") now.calories = now.protein * 4 + now.carbs * 4 + now.fat * 9; else now.carbs = Math.max(0, Math.trunc((now.calories - now.protein * 4 - now.fat * 9) / 4));
    set({ custom: now });
  };
  const titles = {
    goal: [t("What do you want to do?"), t("You can change it later.")], about: [t("About you"), t("The formula for calories needs these two.")], size: [t("Height and weight"), t("Your weight of today is the first one in your diary.")],
    activity: [t("How active are you?"), t("Think of a usual week, with work and sport together.")], pace: [a.goal === "gain" ? t("How much do you want to gain?") : t("How much do you want to lose?"), null],
    plan: [t("Your plan"), t("An estimate to start with. After a few weeks of logging, Fud AI learns what you really burn.")], ai: [t("Connect an AI, if you like"), null], phone: [t("Do you have Fud AI on your phone?"), null],
  }[step];

  if (step === "welcome") return html`<main class="welcome-page"><div class="welcome-text"><img src="/img/icon-192.png" width="72" height="72" alt="" /><h1 ref=${head} tabindex="-1">${t("Your calorie diary, on this computer")}</h1>
      <p>${t("Log food by words, photo, voice or barcode. It is free, needs no account, and your diary stays on this computer.")}</p>
      <div class="welcome-buttons"><${Button} onClick=${next}>${t("Start")}<//>${!extension && html`<${Button} kind="soft" icon="phone" onClick=${() => openSheet("link")}>${t("I use Fud AI on my phone")}<//>`}</div>
      <p class="muted small">${t("Takes about two minutes. Nutrition numbers are estimates, not medical advice.")}</p></div>
    <div class="welcome-card" aria-hidden="true"><${Card}><div class="summary"><${Gauge} value=${1149} goal=${1924} /></div><div class="macros"><${MacroBar} label=${t("Protein")} value=${86} goal=${141} /><${MacroBar} label=${t("Carbs")} value=${97} goal=${234} /><${MacroBar} label=${t("Fat")} value=${46} goal=${47} /><${MacroBar} label=${t("Fiber")} value=${11} goal=${30} /></div><//><${Mascot} name="star" size=${92} /></div></main>`;

  return html`<main class="ob"><header class="ob-head"><${IconButton} icon="chevron-left" kind="round" label=${t("Back")} onClick=${back} /><div class="ob-steps" role="progressbar" aria-label=${t("Progress")} aria-valuemin="0" aria-valuemax=${steps.length - 1} aria-valuenow=${at}>${steps.slice(1).map((one, i) => html`<i key=${one} class=${i < at ? "on" : ""}></i>`)}</div><span class="muted small num">${at}/${steps.length - 1}</span></header>
    <form class=${`ob-body ${step}`} onSubmit=${go}><div class="ob-title"><h1 ref=${head} tabindex="-1">${titles[0]}</h1>${titles[1] && html`<p class="muted">${titles[1]}</p>`}</div>
      ${step === "goal" && html`<div class="stack" role="radiogroup" aria-label=${titles[0]}>${[["lose", "trend-down", t("Lose weight"), t("Eat a little less than you burn")], ["maintain", "target", t("Keep my weight"), t("Eat about what you burn")], ["gain", "trend-up", t("Gain weight"), t("Eat a little more than you burn")]].map(([value, icon, title, text]) => html`<${Choice} key=${value} name="goal" checked=${a.goal === value} icon=${icon} title=${title} text=${text} onChange=${() => set({ goal: value, custom: {}, goalWeightKg: a.goal === value ? a.goalWeightKg : null })} />`)}</div>`}
      ${step === "about" && html`<div class="stack-l"><div class="two" role="radiogroup" aria-label=${t("Sex")}>${[["female", t("Female")], ["male", t("Male")]].map(([value, title]) => html`<${Choice} key=${value} name="sex" checked=${a.sex === value} title=${title} onChange=${() => set({ sex: value, custom: {} })} />`)}</div>
        <${Field} type="date" label=${t("Birthday")} value=${a.birthday} max=${dayText(new Date())} onChange=${birthday => set({ birthday, custom: {} })} error=${age !== null && age < YOUNGEST ? t("Fud AI is for people from {n} years.", { n: YOUNGEST }) : age > 120 ? t("Check the year.") : null} hint=${age >= YOUNGEST && age <= 120 ? t("{n} years old", { n: age }) : null} /></div>`}
      ${step === "size" && html`<div class="stack-l"><${Segmented} label=${t("Units")} options=${[{ value: true, label: t("cm and kg") }, { value: false, label: t("feet and pounds") }]} value=${a.metric} onChange=${metric => set({ metric })} />
        ${a.metric ? html`<${NumberField} label=${t("Height")} unit="cm" digits=${0} min=${100} max=${250} value=${a.heightCm} onChange=${heightCm => set({ heightCm, custom: {} })} autofocus />` : html`<div class="cols"><${NumberField} label=${t("Height")} unit="ft" digits=${0} min=${3} max=${8} value=${feet} onChange=${n => n !== null && set({ heightCm: (n * 12 + (rest || 0)) * 2.54, custom: {} })} autofocus /><${NumberField} label=${t("Inches")} unit="in" digits=${0} min=${0} max=${11} value=${rest} onChange=${n => n !== null && set({ heightCm: ((feet || 0) * 12 + n) * 2.54, custom: {} })} /></div>`}
        <${NumberField} key=${weight.unit} label=${t("Weight")} unit=${weight.unit} min=${Math.round(weight.from(20))} max=${Math.round(weight.from(400))} value=${a.weightKg ? weight.from(a.weightKg) : null} onChange=${n => set({ weightKg: n === null ? null : weight.to(n), custom: {} })} /></div>`}
      ${step === "activity" && html`<div class="stack" role="radiogroup" aria-label=${titles[0]}>${ACTIVITIES.map(([value, title, text]) => html`<${Choice} key=${value} name="activity" checked=${a.activity === value} title=${t(title)} text=${t(text)} onChange=${() => set({ activity: value, custom: {} })} />`)}</div>`}
      ${step === "pace" && html`<div class="stack-l"><${NumberField} key=${weight.unit} label=${t("Goal weight")} unit=${weight.unit} value=${a.goalWeightKg ? weight.from(a.goalWeightKg) : null} onChange=${n => set({ goalWeightKg: n === null ? null : weight.to(n) })} autofocus hint=${t("You weigh {now} now.", { now: shown(a.weightKg) })} error=${wrongTarget ? (a.goal === "lose" ? t("To lose weight, the goal has to be below {now}.", { now: shown(a.weightKg) }) : t("To gain weight, the goal has to be above {now}.", { now: shown(a.weightKg) })) : null} />
        <div class="paces" role="radiogroup" aria-label=${t("Pace")}>${paces.map(([value, title, text]) => html`<${Choice} key=${value} name="pace" checked=${a.weeklyChangeKg === value} title=${html`${title}<em>${format.number(weight.from(value), a.metric ? 2 : 1)} ${weight.unit} ${t("a week")}</em>`} text=${text} onChange=${() => set({ weeklyChangeKg: value, custom: {} })} />`)}</div>
        ${reach && html`<p class="ob-reach"><${Icon} name="calendar" size=${19} />${t("At this pace, around {day}.", { day: format.date(reach, "month") })}</p>`}
        ${bmi && bmi < LOWEST_BMI && html`<${Notice} kind="warn">${t("This weight is below the healthy range for adults. Talk to a doctor before you aim for it.")}<//>`}</div>`}
      ${step === "plan" && plan && html`<div class="ob-plan"><${Card}><div class="summary"><${Gauge} value=${plan.calories} goal=${plan.calories} label=${t("Every day")} caption=${t("You burn about {kcal}", { kcal: format.kcal(plan.maintenance) })} size=${236} /></div>
          <div class="cols four">${[["calories", t("Calories"), "kcal", 800, 6000], ["protein", t("Protein"), "g", 0, 500], ["carbs", t("Carbs"), "g", 0, 1000], ["fat", t("Fat"), "g", 0, 400]].map(([key, label, unit, min, max]) => html`<${NumberField} key=${key} label=${label} unit=${unit} digits=${0} min=${min} max=${max} value=${plan[key]} onChange=${value => value !== plan[key] && editPlan(key, value)} />`)}</div>
          ${Object.keys(a.custom).length > 0 && html`<${Button} kind="plain" small icon="undo" onClick=${() => set({ custom: {} })}>${t("Back to the calculated plan")}<//>`}<//>
        ${plan.calories < LOWEST_ADVISED && html`<${Notice} kind="warn">${t("This is under {n} kcal a day. Talk to a doctor first, or choose a slower pace.", { n: format.number(LOWEST_ADVISED) })}<//>`}</div>`}
      ${step === "ai" && (state.ai?.ready ? html`<${Notice} icon="check-circle">${t("{name} is connected.", { name: state.ai.name || state.ai.provider || t("Your AI") })}<//>` : html`<${ConnectAi} onDone=${isLast ? undefined : next} />`)}
      ${step === "phone" && html`<div class="stack-l"><p class="muted">${t("Connect it and this computer can show the phone's diary, so there is only one. Without a phone, everything stays here.")}</p>
        <${Button} kind="soft" icon="phone" wide onClick=${() => openSheet("link")}>${t("Connect my phone")}<//></div>`}
      <div class="ob-next">${isLast ? html`<${Button} type="submit" busy=${busy}>${t("Open my diary")}<//>` : html`<${Button} type="submit" kind=${step === "ai" && !state.ai?.ready ? "soft" : "primary"} disabled=${!ok}>${step === "ai" && !state.ai?.ready ? t("Not now") : t("Continue")}<//>`}</div></form></main>`;
}
