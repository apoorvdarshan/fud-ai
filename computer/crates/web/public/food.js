// Food as the pages use it: amounts that scale together, ingredients, nutrients, and the editor that shows them all.
import { html, useState, useEffect, useRef, api, attempt, t, format, units, parseNumber, openSheet, appState, mealName, MEALS, mealAt, today, addDays } from "/lib.js";
import { Card, Row, List, Button, IconButton, Icon, Field, NumberField, Select, Segmented, Stepper, FoodThumb, Notice, Tag, toast } from "/ui.js";

/** Every nutrient a food can have besides calories and macros: key, name, unit, group. */
export const NUTRIENTS = [
  ["sugar", "Sugar", "g", "Detailed Nutrition"], ["addedSugar", "Added Sugar", "g", "Detailed Nutrition"], ["fiber", "Fiber", "g", "Detailed Nutrition"],
  ["saturatedFat", "Saturated Fat", "g", "Detailed Nutrition"], ["monounsaturatedFat", "Mono Unsat. Fat", "g", "Detailed Nutrition"], ["polyunsaturatedFat", "Poly Unsat. Fat", "g", "Detailed Nutrition"],
  ["transFat", "Trans Fat", "g", "Detailed Nutrition"], ["omega3", "Omega-3", "g", "Detailed Nutrition"], ["cholesterol", "Cholesterol", "mg", "Detailed Nutrition"],
  ["caffeine", "Caffeine", "mg", "Detailed Nutrition"], ["vitaminA", "Vitamin A", "mcg", "Vitamins"], ["thiamin", "Vitamin B1", "mg", "Vitamins"],
  ["riboflavin", "Vitamin B2", "mg", "Vitamins"], ["niacin", "Vitamin B3", "mg", "Vitamins"], ["pantothenicAcid", "Vitamin B5", "mg", "Vitamins"],
  ["vitaminB6", "Vitamin B6", "mg", "Vitamins"], ["vitaminB12", "Vitamin B12", "mcg", "Vitamins"], ["vitaminC", "Vitamin C", "mg", "Vitamins"],
  ["vitaminD", "Vitamin D", "mcg", "Vitamins"], ["vitaminE", "Vitamin E", "mg", "Vitamins"], ["vitaminK", "Vitamin K", "mcg", "Vitamins"],
  ["folate", "Folate", "mcg", "Vitamins"], ["biotin", "Biotin", "mcg", "Vitamins"], ["choline", "Choline", "mg", "Vitamins"],
  ["sodium", "Sodium", "mg", "Minerals"], ["potassium", "Potassium", "mg", "Minerals"], ["calcium", "Calcium", "mg", "Minerals"],
  ["iron", "Iron", "mg", "Minerals"], ["magnesium", "Magnesium", "mg", "Minerals"], ["zinc", "Zinc", "mg", "Minerals"],
  ["phosphorus", "Phosphorus", "mg", "Minerals"], ["selenium", "Selenium", "mcg", "Minerals"], ["copper", "Copper", "mg", "Minerals"],
  ["manganese", "Manganese", "mg", "Minerals"], ["iodine", "Iodine", "mcg", "Minerals"], ["creatine", "Creatine", "g", "Supplements"],
  ["betaAlanine", "Beta-Alanine", "g", "Supplements"], ["lCitrulline", "L-Citrulline", "g", "Supplements"], ["lCarnitine", "L-Carnitine", "g", "Supplements"],
  ["lArginine", "L-Arginine", "g", "Supplements"], ["taurine", "Taurine", "g", "Supplements"], ["betaine", "Betaine", "g", "Supplements"],
  ["hmb", "HMB", "g", "Supplements"],
];
const byKey = Object.fromEntries(NUTRIENTS.map(([key, label, unit, group]) => [key, { key, label: t(label), unit, group }]));
/** Something only a label prints is kept as "label.mcg.Chromium". */
export function nutrientInfo(key) {
  if (byKey[key]) return byKey[key];
  const [, unit, ...name] = key.split(".");
  return key.startsWith("label.") && name.length ? { key, label: name.join("."), unit, group: "Detailed Nutrition" } : { key, label: key, unit: "g", group: "Detailed Nutrition" };
}
const MACROS = ["calories", "protein", "carbs", "fat"];
const num = value => (Number.isFinite(+value) && value !== null && value !== "" ? +value : null);
const times = (value, k) => (num(value) === null ? null : value * k);
const round = (value, digits = 1) => (num(value) === null ? null : +(+value).toFixed(digits));

/** From the diary, the AI, a barcode or the library into one shape. Numbers stay unrounded while editing, so nothing drifts. */
export function readFood(food) {
  const list = Array.isArray(food.nutrients) ? food.nutrients : Object.entries(food.nutrients || {}).map(([key, value]) => ({ key, value }));
  const nutrients = {}, estimated = [];
  for (const { key, value, estimated: guess } of list) if (num(value) !== null) { nutrients[key] = +value; if (guess) estimated.push(key); }
  const serving = food.serving && typeof food.serving === "object" ? { amount: num(food.serving.amount) || 1, unit: food.serving.unit || t("serving"), options: food.serving.options || [] } : null;
  return {
    name: food.name || "", brand: food.brand || null, emoji: food.emoji || null, photo: food.photo || null, grams: num(food.grams),
    serving: serving || (num(food.grams) ? { amount: num(food.grams), unit: "g", options: [] } : { amount: 1, unit: t("serving"), options: [] }),
    calories: num(food.calories) ?? 0, protein: num(food.protein) ?? 0, carbs: num(food.carbs) ?? 0, fat: num(food.fat) ?? 0,
    nutrients, estimated, ingredients: (food.ingredients || []).map(item => ({ ...item })), note: food.note || null, barcode: food.barcode || null,
    allergens: food.allergens || [], confidence: food.confidence || null,
  };
}
export const newFood = () => readFood({ calories: 0 });

/** What is saved: rounded as the phone does. */
export function forSaving(food) {
  const nutrients = Object.fromEntries(Object.entries(food.nutrients).map(([key, value]) => [key, round(value, value < 1 ? 3 : 1)]));
  return {
    name: food.name.trim(), brand: food.brand, emoji: food.emoji, grams: round(food.grams),
    serving: { ...food.serving, amount: round(food.serving.amount, 3) },
    calories: Math.round(food.calories), protein: round(food.protein), carbs: round(food.carbs), fat: round(food.fat), nutrients,
    ingredients: food.ingredients.map(item => ({ ...item, grams: round(item.grams), calories: Math.round(item.calories || 0), protein: round(item.protein), carbs: round(item.carbs), fat: round(item.fat) })),
    note: food.note, ...(food.barcode ? { barcode: food.barcode } : {}), ...(food.allergens.length ? { allergens: food.allergens } : {}),
  };
}

const scaleItem = (item, k) => ({ ...item, grams: times(item.grams, k), calories: times(item.calories, k), protein: times(item.protein, k), carbs: times(item.carbs, k), fat: times(item.fat, k) });
const scaleAll = (nutrients, k) => Object.fromEntries(Object.entries(nutrients).map(([key, value]) => [key, value * k]));
/** The whole food, more or less of it. */
export const scaled = (food, k) => ({ ...scaleItem(food, k), nutrients: scaleAll(food.nutrients, k), serving: { ...food.serving, amount: food.serving.amount * k }, ingredients: food.ingredients.map(item => scaleItem(item, k)) });

export function unitsOf(food) {
  const { serving, grams } = food, list = [];
  if (serving.unit !== "g") list.push({ unit: serving.unit, grams: serving.options.find(one => one.unit === serving.unit)?.grams ?? (grams && serving.amount ? grams / serving.amount : null) });
  for (const one of serving.options) if (one.unit !== "g" && num(one.grams) && !list.some(known => known.unit === one.unit)) list.push(one);
  if (grams || serving.unit === "g") list.push({ unit: "g", grams: 1 });
  return list;
}

/** New ingredients: the totals are their sum, and the other nutrients follow the weight. */
export function withIngredients(food, ingredients) {
  if (!ingredients.length) return { ...food, ingredients };
  const sum = key => ingredients.reduce((all, item) => all + (num(item[key]) || 0), 0);
  const weighed = ingredients.every(item => num(item.grams));
  const before = food.ingredients.reduce((all, item) => all + (num(item.grams) || 0), 0) || food.grams;
  const grams = weighed ? sum("grams") : food.grams;
  const k = weighed && before ? grams / before : food.calories ? sum("calories") / food.calories : 1;
  return {
    ...food, ingredients, grams, calories: sum("calories"), protein: sum("protein"), carbs: sum("carbs"), fat: sum("fat"), nutrients: scaleAll(food.nutrients, k),
    serving: food.serving.unit === "g" ? { ...food.serving, amount: grams } : food.serving,
  };
}

/** "245 g", "2 cups", or nothing when it isn't known. */
export function servingText(item) {
  const { serving, grams } = item;
  if (typeof serving === "string" && serving) return serving;
  const own = serving?.unit && serving.unit !== "g" ? `${format.number(serving.amount, 2)} ${serving.unit}` : null;
  const weight = num(grams) ? format.grams(grams) : null;
  return own && weight ? `${own} · ${weight}` : own || weight || "";
}
export const macroText = item => [["P", item.protein], ["C", item.carbs], ["F", item.fat]].filter(([, value]) => num(value) !== null).map(([letter, value]) => `${letter}\u00a0${format.number(value, value < 10 ? 1 : 0)}g`).join("  ");

// MARK: When

const usualTime = { breakfast: "08:00", lunch: "12:30", dinner: "19:00", snack: "16:00" };
export const clockNow = () => { const now = new Date(); return `${String(now.getHours()).padStart(2, "0")}:${String(now.getMinutes()).padStart(2, "0")}`; };
/** Where new food goes: now on today, else the usual time of the meal. */
export function whenFor({ date, meal, time } = {}) {
  const day = date || today(), at = meal || mealAt();
  return { date: day, meal: at, time: time || (day === today() && (!meal || meal === mealAt()) ? clockNow() : usualTime[at] || clockNow()) };
}
/** With the offset, so nobody has to guess the time zone. */
export const atIso = when => { const at = new Date(`${when.date}T${when.time || clockNow()}`), off = -at.getTimezoneOffset(), two = n => String(Math.floor(Math.abs(n))).padStart(2, "0"); return `${when.date}T${when.time || clockNow()}:00${off < 0 ? "-" : "+"}${two(off / 60)}:${two(off % 60)}`; };
export const LAST_DAY = () => addDays(today(), 14);

export function WhenFields({ when, onChange, compact }) {
  return html`<div class="when">
    <${Segmented} label=${t("Meal")} options=${MEALS.map(key => ({ value: key, label: mealName(key) }))} value=${when.meal} onChange=${meal => onChange({ ...when, meal, time: when.date === today() ? when.time : usualTime[meal] })} />
    ${!compact && html`<div class="cols"><${Field} type="date" label=${t("Day")} value=${when.date} max=${LAST_DAY()} onChange=${date => date && onChange({ ...when, date })} /><${Field} type="time" label=${t("Time")} value=${when.time} onChange=${time => time && onChange({ ...when, time })} /></div>`}
  </div>`;
}

// MARK: The editor

const shownEnergy = kcal => Math.round(units.energy.from(kcal));

function Amount({ food, onChange }) {
  const list = unitsOf(food), unit = list.find(one => one.unit === food.serving.unit) || list[0];
  const amount = food.serving.amount, step = unit.unit === "g" ? 10 : 0.5;
  const setAmount = next => { if (next > 0) onChange(amount > 0 ? scaled(food, next / amount) : { ...food, serving: { ...food.serving, amount: next } }); };
  const setUnit = name => {
    const next = list.find(one => one.unit === name), grams = food.grams || amount * (unit.grams || 0);
    if (next?.grams && grams) onChange({ ...food, serving: { unit: name, amount: grams / next.grams, options: list.filter(one => one.unit !== "g" && one.grams) } });
  };
  return html`<div class="amount">
    <${IconButton} icon="minus" kind="round" label=${t("Less")} disabled=${amount <= step} onClick=${() => setAmount(Math.max(step, Math.ceil(amount / step - 1.001) * step))} />
    <${NumberField} label=${t("Amount")} hideLabel digits=${unit.unit === "g" ? 0 : 2} value=${amount} onChange=${setAmount} />
    <${IconButton} icon="plus" kind="round" label=${t("More")} onClick=${() => setAmount(Math.floor(amount / step + 1.001) * step)} />
    ${list.length > 1 ? html`<${Select} label=${t("Unit")} options=${list.map(one => ({ value: one.unit, label: one.unit === "g" ? t("grams") : one.unit }))} value=${unit.unit} onChange=${setUnit} />` : html`<span class="amount-unit">${unit.unit === "g" ? t("grams") : unit.unit}</span>`}
    ${unit.unit !== "g" && food.grams > 0 && html`<span class="muted small num">${format.grams(food.grams)}</span>`}
  </div>`;
}

const Macros = ({ food, onChange }) => html`<div class="big-numbers">
  <${NumberField} class="kcal" label=${t("Calories")} unit=${units.energy.unit} digits=${0} max=${units.energy.unit === "kJ" ? 41840 : 10000} min=${0} value=${shownEnergy(food.calories)} onChange=${value => value !== null && value !== shownEnergy(food.calories) && onChange({ ...food, calories: units.energy.to(value) })} />
  ${[["protein", t("Protein")], ["carbs", t("Carbs")], ["fat", t("Fat")]].map(([key, label]) => html`<${NumberField} key=${key} label=${label} unit="g" min=${0} max=${1000} value=${round(food[key])} onChange=${value => value !== null && value !== round(food[key]) && onChange({ ...food, [key]: value })} />`)}
</div>`;

function Ingredients({ food, onChange }) {
  const [open, setOpen] = useState(null);
  const set = (index, item) => onChange(withIngredients(food, food.ingredients.map((old, i) => (i === index ? item : old))));
  const weigh = (index, grams) => { const item = food.ingredients[index]; if (grams > 0) set(index, item.grams > 0 ? scaleItem(item, grams / item.grams) : { ...item, grams }); };
  const add = () => { onChange({ ...food, ingredients: [...food.ingredients, { name: "", grams: null, calories: 0, protein: 0, carbs: 0, fat: 0 }] }); setOpen(food.ingredients.length); };
  return html`<${Card} title=${t("Ingredients")} class="ingredients" action=${html`<${Button} kind="plain" small icon="plus" onClick=${add}>${t("Add")}<//>`}>
    ${!food.ingredients.length && html`<p class="muted small">${t("List what is in it, and the totals add up by themselves.")}</p>`}
    ${food.ingredients.map((item, i) => html`<div class="ingredient" key=${i}>
      <button type="button" class="ingredient-name" aria-expanded=${open === i} onClick=${() => setOpen(open === i ? null : i)}><span><b>${item.name || t("New ingredient")}</b><small>${format.kcal(item.calories)} · ${macroText(item)}</small></span></button>
      <${NumberField} label=${t("Grams of {name}", { name: item.name || t("this ingredient") })} hideLabel unit="g" digits=${0} value=${round(item.grams, 0)} onChange=${grams => grams !== round(item.grams, 0) && weigh(i, grams)} />
      <${IconButton} icon="close" size=${16} label=${t("Remove {name}", { name: item.name || t("this ingredient") })} onClick=${() => { setOpen(null); onChange(withIngredients(food, food.ingredients.filter((_, at) => at !== i))); }} />
      ${open === i && html`<div class="ingredient-edit"><${Field} label=${t("Name")} value=${item.name} autofocus onChange=${name => onChange({ ...food, ingredients: food.ingredients.map((old, at) => (at === i ? { ...item, name } : old)) })} />
        <div class="cols four">${MACROS.map(key => html`<${NumberField} key=${key} label=${{ calories: units.energy.unit, protein: t("Protein"), carbs: t("Carbs"), fat: t("Fat") }[key]} digits=${key === "calories" ? 0 : 1} value=${key === "calories" ? shownEnergy(item.calories || 0) : round(item[key])} onChange=${value => { const now = key === "calories" ? shownEnergy(item.calories || 0) : round(item[key]); if (value !== null && value !== now) set(i, { ...item, [key]: key === "calories" ? units.energy.to(value) : value }); }} />`)}</div></div>`}
    </div>`)}
  <//>`;
}

function Nutrients({ food, onChange }) {
  const [all, setAll] = useState(false);
  const known = Object.keys(food.nutrients).filter(key => !NUTRIENTS.some(one => one[0] === key)).concat(NUTRIENTS.map(one => one[0]).filter(key => key in food.nutrients));
  const order = NUTRIENTS.map(one => one[0]).filter(key => known.includes(key)).concat(known.filter(key => !byKey[key]));
  const shown = all ? order : order.slice(0, 6);
  const missing = NUTRIENTS.filter(([key]) => !(key in food.nutrients));
  return html`<${Card} title=${t("Nutrients")} class="nutrients">
    ${!order.length && html`<p class="muted small">${t("None known yet. Add the ones you have, such as from the package.")}</p>`}
    <div class="nutrient-list">${shown.map(key => { const info = nutrientInfo(key); return html`<div class="nutrient" key=${key}><span>${info.label}${food.estimated.includes(key) && html`<small>${t("estimate")}</small>`}</span><${NumberField} label=${info.label} hideLabel unit=${info.unit} digits=${food.nutrients[key] < 1 ? 2 : 1} value=${food.nutrients[key]}
      onChange=${value => { const nutrients = { ...food.nutrients }; if (value === null) delete nutrients[key]; else nutrients[key] = value; if (value !== null) onChange({ ...food, nutrients, estimated: food.estimated.filter(one => one !== key) }); }} />
      <${IconButton} icon="close" size=${14} label=${t("Remove {name}", { name: info.label })} onClick=${() => { const nutrients = { ...food.nutrients }; delete nutrients[key]; onChange({ ...food, nutrients }); }} /></div>`; })}</div>
    <div class="line wrap between nutrient-more">
      ${order.length > 6 ? html`<${Button} kind="plain" small onClick=${() => setAll(!all)}>${all ? t("Show fewer") : t("Show all {n}", { n: order.length })}<//>` : html`<span></span>`}
      ${missing.length > 0 && html`<${Select} label=${t("Add a nutrient")} value="" options=${[{ value: "", label: t("Add a nutrient") }, ...missing.map(([key, label]) => ({ value: key, label }))]} onChange=${key => { if (key) { onChange({ ...food, nutrients: { ...food.nutrients, [key]: 0 } }); setAll(true); } }} />`}
    </div><//>`;
}

/** "Tell the AI what to change." */
function Refine({ food, onChange }) {
  const [text, setText] = useState(""), [busy, setBusy] = useState(false);
  if (!appState().ai?.ready) return html`<button type="button" class="refine-off" onClick=${() => openSheet("connect-ai")}><${Icon} name="ai" size=${19} /><span>${t("Connect an AI to change a food in your own words")}</span><${Icon} name="chevron-right" size=${15} /></button>`;
  const send = async event => {
    event.preventDefault();
    if (!text.trim() || busy) return;
    setBusy(true);
    const answer = await attempt(() => api.ai("refineFood", { food: forSaving(food), instruction: text.trim() }));
    setBusy(false);
    if (!answer?.food) return;
    const next = readFood({ ...answer.food, note: food.note });
    onChange({ ...next, photo: food.photo, emoji: next.emoji || food.emoji });
    setText("");
    toast(t("Changed to {kcal}", { kcal: format.kcal(next.calories) }), { undo: () => onChange(food) });
  };
  return html`<form class="refine" onSubmit=${send}><${Field} label=${t("Tell the AI what to change")} placeholder=${t("Less rice, and it was fried in butter")} value=${text} onChange=${setText} disabled=${busy}
    trailing=${html`<${Button} type="submit" small busy=${busy} disabled=${!text.trim()}>${t("Change")}<//>`} /></form>`;
}

const EMOJI = ["🍳", "🥣", "🍞", "🥐", "🥞", "🥪", "🌯", "🍔", "🍕", "🍟", "🌭", "🍝", "🍜", "🍛", "🍣", "🍚", "🥗", "🍲", "🥩", "🍗", "🐟", "🥔", "🥦", "🥕", "🥑", "🍅", "🌽", "🍎", "🍌", "🍓", "🫐", "🍊", "🍇", "🥜", "🧀", "🥛", "🍫", "🍪", "🍰", "🍦", "☕️", "🍵", "🥤", "🍺", "🍷"];
function Picture({ food, onChange }) {
  const [open, setOpen] = useState(false);
  return html`<div class="picture"><button type="button" class="picture-now" aria-expanded=${open} aria-label=${t("Choose an emoji")} title=${t("Choose an emoji")} onClick=${() => setOpen(!open)}><${FoodThumb} item=${food} size=${64} /></button>
    ${open && html`<div class="emoji-list" role="group" aria-label=${t("Emoji")}>${EMOJI.map(one => html`<button type="button" key=${one} aria-label=${one} onClick=${() => { onChange({ ...food, emoji: one }); setOpen(false); }}>${one}</button>`)}</div>`}</div>`;
}

/** Everything of one food, ready to change. `photo` is a picture that isn't saved yet; `children` go under the numbers. */
export function FoodEditor({ food, onChange, photo, refine = true, autofocus, children }) {
  return html`<div class="editor">
    <div class="stack-l">
      ${(photo || food.photo) && html`<img class="editor-photo" src=${photo || (String(food.photo).includes("/") ? food.photo : `/api/photo/${food.photo}`)} alt=${t("Photo of the food")} onError=${event => { event.currentTarget.hidden = true; }} />`}
      <${Card}><div class="stack-l"><div class="editor-name"><${Picture} food=${{ ...food, photo: null }} onChange=${onChange} /><${Field} label=${food.brand || t("Name")} value=${food.name} onChange=${name => onChange({ ...food, name })} autofocus=${autofocus} placeholder=${t("What it is")} maxlength="120" /></div>
        <${Amount} food=${food} onChange=${onChange} /><${Macros} food=${food} onChange=${onChange} />
        ${food.confidence === "low" && html`<${Notice}>${t("The AI wasn't sure about this one. Check the amount.")}<//>`}</div><//>
      ${refine && html`<${Refine} food=${food} onChange=${onChange} />`}
      ${children}
    </div>
    <div class="stack-l"><${Ingredients} food=${food} onChange=${onChange} /><${Nutrients} food=${food} onChange=${onChange} />
      ${food.allergens.length > 0 && html`<${Card} title=${t("Allergens")}><div class="line wrap">${food.allergens.map(one => html`<${Tag} key=${one} color="warn">${one}<//>`)}</div><//>`}</div>
  </div>`;
}
