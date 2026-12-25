// Home: the day in the middle, and on wide windows what else belongs to it beside it.
import { html, useState, useEffect, useRef, api, attempt, t, format, useView, useAppState, navigate, openSheet, useWide, today, addDays, dayOf, dayText, mealName, mealAt, MEALS } from "/lib.js";
import { Page, Card, List, Row, Button, IconButton, Icon, IconTile, Gauge, MacroBar, Ring, BarChart, FoodThumb, Menu, Empty, Skeleton, Notice, Tag, SlantBar } from "/ui.js";
import { foodMenu, heart, copyFoods } from "/food-sheet.js";
import { macroText, servingText, LAST_DAY } from "/food.js";
import { logWater, presetsOf, settingOf } from "/day-sheets.js";

const go = date => navigate(date === today() ? "/" : `/home/${date}`);
const isDay = text => /^\d{4}-\d\d-\d\d$/.test(text || "");
const MEAL_COLOR = { breakfast: "food", lunch: "burn", dinner: "fast", snack: "accent" };

function DayHead({ date, week }) {
  const pick = useRef(), last = LAST_DAY();
  const name = format.date(date, "relative"), plain = [-1, 0, 1].some(n => addDays(today(), n) === date);
  return html`<header class="day-head"><div class="day-title"><h1>${plain ? name : format.date(date, "long")}</h1>
      <span class="day-pick"><${IconButton} icon="calendar" kind="accent" size=${24} label=${t("Choose a day")} onClick=${() => { try { pick.current.showPicker(); } catch { pick.current.focus(); } }} /><input ref=${pick} type="date" tabindex="-1" aria-hidden="true" value=${date} max=${last} onChange=${event => event.currentTarget.value && go(event.currentTarget.value)} /></span>
      ${plain && html`<span class="muted day-date">${format.date(date, "long")}</span>`}
      <span class="day-move">${date !== today() && html`<${Button} kind="soft" small onClick=${() => go(today())}>${t("Today")}<//>`}<${IconButton} icon="chevron-left" label=${t("Day before")} onClick=${() => go(addDays(date, -1))} /><${IconButton} icon="chevron-right" label=${t("Day after")} disabled=${date >= last} onClick=${() => go(addDays(date, 1))} /></span></div>
    <div class="week" role="group" aria-label=${t("Week")}>${week.map(day => { const part = day.goal > 0 ? Math.min(1, (day.calories || 0) / day.goal) : 0, off = day.date > last; return html`<button type="button" key=${day.date} disabled=${off} class=${[day.date === date && "on", day.date === today() && "today", day.date > today() && "later"].filter(Boolean).join(" ")} aria-current=${day.date === date ? "date" : undefined} aria-label=${`${format.date(day.date, "long")}${day.logged ? `, ${format.kcal(day.calories)}` : ""}`} onClick=${() => go(day.date)}>
      <span>${format.date(day.date, "weekday").slice(0, 1)}</span><b>${dayOf(day.date).getDate()}</b><i class=${day.logged ? "has" : ""}><i style=${{ width: `${part * 100}%` }}></i></i></button>`; })}</div></header>`;
}

function Summary({ data, date, wide, two }) {
  const { calories, macros, water, weight } = data;
  const names = [["protein", t("Protein")], ["carbs", t("Carbs")], ["fat", t("Fat")], ["fiber", t("Fiber")]];
  const facts = html`<div class="facts">
    ${calories.maintenance > 0 && html`<div><${Icon} name="gauge" size=${17} /><b>${format.kcal(calories.maintenance, { unit: false })}</b><span>${t("Maintenance")}</span></div>`}
    ${calories.balanceKind && calories.eaten > 0 && html`<div><${Icon} name=${calories.balanceKind === "deficit" ? "trend-down" : "trend-up"} size=${17} /><b>${format.kcal(Math.abs(calories.balance), { unit: false })}</b><span>${calories.balanceKind === "deficit" ? t("Deficit") : t("Surplus")}</span></div>`}
    <button type="button" class="fact-weight" onClick=${() => openSheet("weight", { date })}><${Icon} name="weight" size=${18} />${weight ? html`<b>${format.weight(weight.kg)}</b><span>${format.date(weight.date, "short")}</span>` : html`<span>${t("Log weight")}</span>`}<${Icon} name="chevron-right" size=${13} /></button></div>`;
  return html`<${Card} class="summary-card" label=${t("The day in numbers")}><div class="summary"><${Gauge} value=${calories.eaten || 0} goal=${calories.goal} size=${wide ? 212 : 178} label=${data.isFuture ? t("Planned") : t("Calories")} />${facts}</div>
    <div class="macros">${names.filter(([key]) => macros?.[key]).map(([key, label]) => html`<${MacroBar} key=${key} label=${label} value=${macros[key].eaten} goal=${macros[key].goal} />`)}
      ${water && !two && html`<${MacroBar} label=${t("Water")} wide color="water" unit=${format.water(1).split(" ")[1]} value=${water.ml} goal=${water.goal} show=${ml => format.water(ml, { unit: false })} onClick=${() => openSheet("water", { date })} />`}</div>
    <button type="button" class="more-link" onClick=${() => openSheet("nutrition", { date })}><span>${t("All nutrients")}</span><${Icon} name="chevron-right" size=${15} /></button><//>`;
}

function Item({ item }) {
  if (item.type === "water") return html`<${Row} class="food-row" thumb=${html`<${FoodThumb} item=${item} />`} title=${t("Water")} subtitle=${html`<b>${format.water(item.ml)}</b> · ${format.time(item.at || item.time)}`} trailing=${html`<${Menu} label=${t("More for this water")} items=${[{ label: t("Delete"), icon: "trash", danger: true, onClick: () => attempt(() => api.call("delete_entry", { kind: "water", entry_id: item.id }), { done: t("Deleted"), undo: true }) }]} />`} />`;
  if (item.type === "fast") return html`<${Row} class="food-row" thumb=${html`<${FoodThumb} item=${item} />`} title=${t("{time} fast", { time: format.duration(item.minutes) })} subtitle=${`${t("Ended")} ${format.time(item.at || item.time)}${item.goalHours ? ` · ${t("goal {n} h", { n: item.goalHours })}` : ""}`} chevron=${false} onClick=${() => openSheet("fast", { id: item.id })} />`;
  return html`<${Row} class=${`food-row ${item.planned ? "planned" : ""}`} thumb=${html`<${FoodThumb} item=${item} />`} title=${item.name} chevron=${false}
    subtitle=${html`<span class="food-line"><b class="accent">${format.kcal(item.calories)}</b>${servingText({ grams: item.grams, serving: item.grams ? null : item.serving }) && html`<span>${servingText({ grams: item.grams, serving: item.grams ? null : item.serving })}</span>`}<span class="food-macros">${macroText(item)}</span></span>`}
    onClick=${() => openSheet("food", { id: item.id })}
    trailing=${html`${item.waiting && html`<${Tag} icon="clock" color="warn">${t("Waits for phone")}<//>`}<${IconButton} class="food-heart" icon=${item.favorite ? "health" : "heart"} pressed=${!!item.favorite} size=${19} label=${item.favorite ? t("Remove {name} from favorites", { name: item.name }) : t("Add {name} to favorites", { name: item.name })} onClick=${() => heart(item, !item.favorite)} /><span class="food-time">${format.time(item.at || item.time)}</span><${Menu} label=${t("More for {name}", { name: item.name })} items=${foodMenu(item)} />`} />`;
}

function Meal({ meal, date }) {
  const { totals } = meal, foods = meal.items.filter(item => item.type === "food" || !item.type), ids = foods.map(item => item.id);
  return html`<section class="meal" aria-label=${meal.title || mealName(meal.key)}><div class="meal-head"><${IconTile} icon=${meal.key in MEAL_COLOR ? meal.key : "fork"} color=${MEAL_COLOR[meal.key] || "food"} size=${44} />
    <div class="grow"><h2>${t(meal.title || mealName(meal.key))}</h2>${foods.length > 0 && html`<p><b class="accent">${format.kcal(totals.calories)}</b><span class="muted">${[["P", totals.protein], ["C", totals.carbs], ["F", totals.fat]].map(([letter, n]) => `${format.number(n)}${letter}`).join(" · ")}</span></p>`}</div>
    <${IconButton} icon="plus" size=${21} label=${t("Add to {meal}", { meal: mealName(meal.key) })} onClick=${() => openSheet("add", { date, meal: meal.key })} />
    ${ids.length > 0 && html`<${Menu} label=${t("More for {name}", { name: mealName(meal.key) })} items=${[date !== today() && { label: t("Copy all to today"), icon: "plus", onClick: () => copyFoods(ids, { date: today(), meal: meal.key }) }, { label: t("Copy all to…"), icon: "copy", onClick: () => openSheet("copy", { ids, meal: meal.key }) }, { label: t("Move all to…"), icon: "move", onClick: () => openSheet("copy", { ids, move: true, meal: meal.key }) }]} />`}</div>
    <${List}>${meal.items.map(item => html`<${Item} key=${item.id} item=${item} />`)}<//></section>`;
}

const FastCard = ({ fast }) => html`<${Card} class="fast-now" onClick=${() => openSheet("fast")}><div class="line"><${Ring} size=${62} width=${7} color="fast" value=${fast.elapsedMinutes} goal=${fast.goalHours * 60}><${Icon} name="fast" size=${22} /><//><span class="row-text"><b>${t("Fasting for {time}", { time: format.duration(fast.elapsedMinutes) })}</b><small class="muted">${fast.elapsedMinutes >= fast.goalHours * 60 ? t("Goal reached") : t("{time} until {n} hours", { time: format.duration(fast.goalHours * 60 - fast.elapsedMinutes), n: fast.goalHours })}</small></span><${Icon} name="chevron-right" size=${15} class="row-arrow" /></div><//>`;

function Beside({ data, date, features }) {
  const { data: settings } = useView("settings", {}), next = addDays(today(), 1), { data: tomorrow } = useView("home", { date: next }), wide = useWide(1100);
  const { water } = data, planned = (tomorrow?.meals || []).flatMap(meal => meal.items.map(item => ({ ...item, meal: meal.key }))).filter(item => item.type === "food");
  const known = data.week.filter(day => day.logged && day.date < today()), average = known.length ? known.reduce((all, day) => all + day.calories, 0) / known.length : null;
  return html`
    ${water && !data.isFuture && html`<${Card} title=${t("Water")} value=${html`<span class="water-value">${format.water(water.ml)}</span>`}><${SlantBar} color="water" count=${18} height=${9} value=${water.ml} goal=${water.goal} /><p class="muted small under">${water.left > 0 ? t("{amount} left of {goal}", { amount: format.water(water.left), goal: format.water(water.goal) }) : t("Goal of {goal} reached", { goal: format.water(water.goal) })}</p>
      <div class="presets">${presetsOf(settings).slice(0, 3).map(ml => html`<${Button} key=${ml} small kind="soft" class="water" onClick=${() => logWater(ml, date)}>+${format.water(ml, { unit: false })}<//>`)}<${IconButton} icon="more" kind="round" label=${t("Another amount")} onClick=${() => openSheet("water", { date })} /></div><//>`}
    ${features.fasting !== false && data.isToday && (data.fast?.active ? wide && html`<${FastCard} fast=${data.fast} />` : html`<${Card}><div class="line"><${IconTile} icon="fast" color="fast" size=${40} /><span class="row-text grow"><b>${t("Not fasting")}</b><small class="muted">${t("Goal {n} hours", { n: (settingOf(settings, "fasting_goal_minutes") || 960) / 60 })}</small></span><${Button} small kind="soft" class="fast" onClick=${() => openSheet("fast")}>${t("Start")}<//></div><//>`)}
    <${Card} title=${t("This week")} value=${average ? t("{kcal} a day", { kcal: format.kcal(average) }) : null}><${BarChart} label=${t("Calories")} height=${148} goal=${data.calories.goal} selected=${date} format=${n => format.kcal(n, { unit: false })} bars=${data.week.map(day => ({ date: day.date, label: format.date(day.date, "weekday"), value: day.date > today() ? null : day.logged ? day.calories : null, color: day.goal > 0 && day.calories > day.goal ? "burn" : "accent" }))} onSelect=${bar => bar.date <= LAST_DAY() && go(bar.date)} />
      ${data.streak > 1 && html`<p class="muted small under">${t("{n} days in a row with food logged", { n: data.streak })}</p>`}<//>
    ${data.isToday && html`<${Card} title=${t("Tomorrow")} action=${html`<${Button} kind="plain" small icon="plus" onClick=${() => openSheet("add", { date: next })}>${t("Plan")}<//>`}>
      ${planned.length ? html`<div class="plan-list">${planned.slice(0, 5).map(item => html`<button type="button" key=${item.id} onClick=${() => openSheet("food", { id: item.id })}><${FoodThumb} item=${item} size=${36} /><span class="row-text"><b>${item.name}</b><small class="muted">${mealName(item.meal)} · ${format.kcal(item.calories)}</small></span></button>`)}</div>` : html`<p class="muted small">${t("Nothing planned. Food can be planned up to 14 days ahead.")}</p>`}<//>`}`;
}

/** The field on wide windows: words go straight to the AI, the buttons to the rest. */
function Composer({ date, ai }) {
  const [text, setText] = useState("");
  const add = mode => openSheet("add", { mode, date });
  return html`<form class="composer" onSubmit=${event => { event.preventDefault(); openSheet("add", { text, date, go: ai && !!text.trim() }); setText(""); }}>
    <input type="text" aria-label=${t("What did you eat?")} placeholder=${ai ? t("What did you eat?") : t("Search or add food")} value=${text} onInput=${event => setText(event.currentTarget.value)} autocomplete="off" />
    <${IconButton} icon="barcode" label=${t("Barcode")} onClick=${() => add("barcode")} /><${IconButton} icon="camera" label=${t("Camera")} onClick=${() => (ai ? add("camera") : openSheet("connect-ai"))} /><${IconButton} icon="mic" label=${t("Voice")} onClick=${() => (ai ? add("voice") : openSheet("connect-ai"))} />
    <button type="submit" class="composer-add" aria-label=${t("Add food")} title=${t("Add food")}><${Icon} name=${text.trim() ? "send" : "plus"} size=${22} /></button></form>`;
}
const Floating = ({ date, ai }) => html`<div class="floating"><button type="button" class="small-add" aria-label=${t("Camera")} onClick=${() => openSheet(...(ai ? ["add", { mode: "camera", date }] : ["connect-ai"]))}><${Icon} name="camera" size=${23} /></button><button type="button" class="small-add" aria-label=${t("Voice")} onClick=${() => openSheet(...(ai ? ["add", { mode: "voice", date }] : ["connect-ai"]))}><${Icon} name="mic" size=${23} /></button><button type="button" class="big-add" aria-label=${t("Add food")} onClick=${() => openSheet("add", { date })}><${Icon} name="plus" size=${30} /></button></div>`;

export default function HomePage({ route }) {
  const state = useAppState(), date = isDay(route?.parts[1]) ? route.parts[1] : today(), ai = !!state.ai?.ready, wide = useWide(900), two = useWide(1100);
  const { data, error, reload } = useView("home", { date }, { keep: true });
  useEffect(() => {
    const keys = event => {
      if (event.defaultPrevented || event.metaKey || event.ctrlKey || event.altKey || event.shiftKey || document.querySelector("dialog[open]") || /^(INPUT|TEXTAREA|SELECT)$/.test(event.target.tagName) || event.target.closest?.("[role=menu]")) return;
      const step = { ArrowLeft: -1, ArrowRight: 1 }[event.key];
      if (step && (step < 0 || date < LAST_DAY())) { event.preventDefault(); go(addDays(date, step)); }
    };
    addEventListener("keydown", keys);
    return () => removeEventListener("keydown", keys);
  }, [date]);
  // A running fast counts on.
  useEffect(() => { if (!data?.fast?.active) return; const every = setInterval(reload, 60_000); return () => clearInterval(every); }, [data?.fast?.active, date]);
  if (!data) return html`<${Page} title=${format.date(date, "relative")}>${error ? html`<${Card}><${Empty} icon="warning" color="warn" title=${t("This day didn't open")} text=${error.message} action=${html`<${Button} kind="soft" onClick=${reload}>${t("Try again")}<//>`} /><//>` : html`<${Card}><${Skeleton} height=${220} /><//><${Card}><${Skeleton} lines=${4} /><//>`}<//>`;
  const filled = (data.meals || []).filter(meal => meal.items.length), empty = MEALS.filter(key => !filled.some(meal => meal.key === key));
  return html`<${Page} class="home" heading=${html`<${DayHead} date=${date} week=${data.week || []} />`} aside=${html`<${Beside} data=${data} date=${date} features=${state.features || {}} />`}>
    ${data.fast?.active && data.isToday && !two && html`<${FastCard} fast=${data.fast} />`}
    <${Summary} data=${data} date=${date} wide=${wide} two=${two} />
    ${filled.length ? filled.map(meal => html`<${Meal} key=${meal.key} meal=${meal} date=${date} />`) : html`<${Card}><${Empty} mascot="croissant" title=${data.isFuture ? t("Nothing planned") : t("No food logged")} text=${data.isFuture ? t("Plan a meal and it waits here for the day.") : ai ? t("Say it, photograph it or pick something you ate before.") : t("Search for it, scan a barcode or enter it by hand. With an AI, words and photos work too.")} action=${(wide || !ai) && html`<div class="line wrap center-line">${wide && html`<${Button} icon="plus" onClick=${() => openSheet("add", { date })}>${data.isFuture ? t("Plan food") : t("Add food")}<//>`}${!ai && html`<${Button} kind="soft" icon="ai" onClick=${() => openSheet("connect-ai")}>${t("Connect an AI")}<//>`}</div>`} /><//>`}
    ${filled.length > 0 && empty.length > 0 && html`<div class="empty-meals">${empty.map(key => html`<button type="button" key=${key} onClick=${() => openSheet("add", { date, meal: key })}><${IconTile} icon=${key} color=${MEAL_COLOR[key]} size=${34} /><span>${mealName(key)}</span><${Icon} name="plus" size=${17} /></button>`)}</div>`}
    ${wide ? html`<${Composer} date=${date} ai=${ai} />` : html`<${Floating} date=${date} ai=${ai} />`}<//>`;
}
