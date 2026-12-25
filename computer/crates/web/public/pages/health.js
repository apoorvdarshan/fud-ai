// Health: health age, diet quality and their trends. Both are estimates from what the person logs.
import { html, useState, useView, useAppState, t, format, units, navigate, openSheet } from "/lib.js";
import { Page, Card, Button, Empty, IconTile, LineChart, Sheet, Segmented, SlantBar } from "/ui.js";
import { AwayNote, OnPhone, Waiting, usesPhone } from "/pages/progress/parts.js";

const FACTORS = () => ({
  weight: [t("Weight"), "weight", "body"], activity: [t("Activity"), "run", "burn"],
  diet: [t("Diet quality"), "fork", "food"], water: [t("Water"), "water", "water"],
});
const PARTS = () => ({
  fiber: [t("Fiber"), t("15 points: full at 14 g per 1,000 kcal.")],
  fatQuality: [t("Fat quality"), t("15 points: full when unsaturated fat is at least 2.5 times saturated fat.")],
  micronutrients: [t("Vitamins and minerals"), t("20 points: how close 12 vitamins and minerals come to their Daily Values. Needs at least 4 of them.")],
  protein: [t("Protein"), t("10 points: full at 15% of calories or more.")],
  omega3: [t("Omega-3"), t("5 points: full at 0.8 g per 1,000 kcal.")],
  addedSugar: [t("Added sugar"), t("15 points: full at 6.5% of calories or less, none at 26% or more.")],
  saturatedFat: [t("Saturated fat"), t("10 points: full at 8% of calories or less, none at 16% or more.")],
  sodium: [t("Sodium"), t("10 points: full at 1,100 mg per 1,000 kcal or less, none at 2,000 mg or more.")],
});
const num = (value) => (value === null || value === undefined || !Number.isFinite(+value) ? null : +value);
const signed = (years) => `${years > 0.04 ? "+" : years < -0.04 ? "−" : ""}${Math.abs(years).toFixed(1)}`;
const keyOf = (item) => item.key || item.id || item.name || item.factor || item.component;
const grade = (score) => (score >= 80 ? t("Excellent") : score >= 60 ? t("Good") : score >= 40 ? t("Fair") : t("Needs work"));
const How = ({ onClick }) => html`<div><${Button} kind="plain" small icon="info" class="hl-how" onClick=${onClick}>${t("How this is calculated")}<//></div>`;

function HealthAge({ data, onHow }) {
  const age = data.healthAge;
  const years = num(age.years), delta = num(age.delta) ?? 0, own = num(age.realAge ?? age.actual ?? age.age) ?? (years === null ? null : Math.round(years - delta));
  const names = FACTORS();
  const rounded = Math.round(years);
  return html`<${Card} title=${t("Health age")}><div class="stack-l">
    <div class="hl-head"><strong class="hl-big num">${rounded}</strong><div>
      ${own !== null && html`<p class="muted">${t("Your age: {n}", { n: own })}</p>`}
      <p><b>${own === null || rounded === own ? t("Matches your age") : rounded < own ? t("Younger than your age") : t("Older than your age")}</b></p></div></div>
    <div class="hl-factors">${(age.factors || []).map((factor) => {
      const [title, icon, color] = names[keyOf(factor)] || [factor.label || factor.title || keyOf(factor), "ruler", "body"];
      const value = num(factor.years), missing = factor.missing || factor.known === false || value === null;
      const reason = typeof factor.reason === "string" ? factor.reason : factor.text || factor.subtitle || factor.detail;
      return html`<div class="hl-factor" key=${keyOf(factor)}><${IconTile} icon=${icon} color=${color} size=${42} />
        <div class="grow"><p class="row-title">${title}</p>${reason && html`<p class="muted small">${reason}</p>`}</div>
        <span class=${missing ? "hl-years muted" : "hl-years"}>${missing ? "–" : signed(value)}<span class="visually-hidden"> ${missing ? t("not known yet") : t("years")}</span></span></div>`;
    })}</div>
    ${num(age.sinceStart ?? age.sinceStartYears) !== null && html`<div><p><b>${t("Since you started: {n}", { n: signed(num(age.sinceStart ?? age.sinceStartYears)) })}</b></p><p class="muted small">${t("from your weight change")}</p></div>`}
    <p class="muted small">${t("An estimate from what you log, based on population studies. It is not a medical assessment.")}</p>
    <${How} onClick=${onHow} />
  </div><//>`;
}

function DietQuality({ data, onHow }) {
  const main = data.dietQuality, names = PARTS();
  const month = main.month || data.dietQuality28, week = main.week;
  const [days28, setDays28] = useState(main.days === 28);
  const both = month && num(month.score) !== null && (week ? num(week.score) !== null : true);
  const diet = both ? (days28 ? month : week || main) : main;
  const parts = (diet.parts || []).map((part) => {
    const most = num(part.max), raw = num(part.score ?? part.value);
    // Points out of the most there are, or already a share of 1.
    const share = raw === null ? null : Math.min(1, most ? raw / most : part.points ? raw / 100 : raw);
    return { key: keyOf(part), label: part.label || part.title || names[keyOf(part)]?.[0] || keyOf(part), text: part.text || part.detail, share, points: most ?? num(part.points) };
  });
  const known = parts.filter((part) => part.share !== null);
  const furthest = [...known].sort((a, b) => (b.points || 1) * (1 - b.share) - (a.points || 1) * (1 - a.share))[0];
  const score = Math.round(diet.score), days = num(diet.scoredDays ?? diet.days);
  return html`<${Card} title=${t("Diet quality")}><div class="stack-l">
    <div class="hl-head"><strong class="hl-big num">${score}</strong><div><p><b>${grade(score)}</b></p>
      <p class="muted">${days === null ? t("out of 100") : t("out of 100, from {n} scored days", { n: days })}</p></div></div>
    ${both && html`<${Segmented} label=${t("Period")} value=${days28} onChange=${setDays28} options=${[{ value: false, label: t("7 days") }, { value: true, label: t("28 days") }]} />`}
    ${parts.length > 0 && html`<div class="hl-parts">${parts.map((part) => html`<div class="hl-part" key=${part.key}>
      <span>${part.label}${part.text && html` <small class="muted">${part.text}</small>`}</span><b class="num">${part.share === null ? "–" : `${Math.round(part.share * 100)}%`}</b>
      <${SlantBar} value=${part.share ?? 0} goal=${1} count=${20} color="food" /></div>`)}</div>`}
    ${furthest && furthest.share < 0.95 && html`<p>${t("Most to gain from: {name}", { name: furthest.label })}</p>`}
    <p class="muted small">${t("Compares the nutrients in what you logged with general dietary guidelines. It is not a medical assessment.")}</p>
    <${How} onClick=${onHow} />
  </div><//>`;
}

function Trends({ trends, half }) {
  // Rows with a date and a score each, or a list of named trends.
  const list = trends[0]?.date ? [{ key: "dietQuality", points: trends.map((row) => ({ date: row.date, value: row.dietQuality })) }] : trends;
  const shown = list.map((trend) => ({ ...trend, points: (trend.points || trend.days || []).map((point) => ({ date: point.date, y: num(point.y ?? point.value ?? point.score ?? point.years) })).filter((point) => point.y !== null) })).filter((trend) => trend.points.length > 1);
  if (!shown.length) return null;
  const names = { healthAge: t("Health age"), dietQuality: t("Diet quality"), ...Object.fromEntries(Object.entries(FACTORS()).map(([key, value]) => [key, value[0]])), ...Object.fromEntries(Object.entries(PARTS()).map(([key, value]) => [key, value[0]])) };
  return shown.filter((_, i) => i % 2 === half).map((trend) => {
    const title = trend.title || trend.label || names[keyOf(trend)] || keyOf(trend);
    const kg = trend.unit === "kg", show = (n) => (kg ? format.weight(n) : format.number(n, 1));
    const last = trend.points[trend.points.length - 1].y, change = last - trend.points[0].y;
    const quality = keyOf(trend) === "dietQuality";
    return html`<${Card} key=${title} title=${t("{name} over time", { name: title })} value=${show(last)}><div class="stack">
      <${LineChart} label=${title} legend=${false} height=${210} range=${quality ? [0, 100] : undefined} series=${[{ label: title, color: quality ? "food" : "accent", area: true, dots: trend.points.length < 15, points: kg ? trend.points.map((point) => ({ ...point, y: units.weight.from(point.y) })) : trend.points }]} />
      <p class="muted small">${Math.abs(change) < 0.05 ? t("No change since {date}.", { date: format.date(trend.points[0].date) }) : t("{n} since {date}.", { n: `${change > 0 ? "+" : "−"}${show(Math.abs(change))}`, date: format.date(trend.points[0].date) })}</p>
    </div><//>`;
  });
}

function HowSheet({ kind, onClose }) {
  const names = PARTS();
  const age = [
    t("Health age starts from your age and adds or takes away years for four factors: weight, activity, diet quality and water. Together they move it at most 8 years down or 12 years up, and it never goes below 18."),
    t("Weight uses your BMI from your latest weigh-in and your height. When your BMI is 25 or more and you have logged body fat, body fat is used instead if it gives fewer years."),
    t("Activity uses your workout minutes or your daily steps over the last 28 days, whichever counts for more. Without either, the activity level in your profile is used. Logs that show less movement than your activity level add at most 1 year to it, because few people log every bit of movement."),
    t("Diet quality uses your diet quality score over the last 28 days once at least 5 days are scored. A score of 50 changes nothing, 100 takes off 3 years and 0 adds 3."),
    t("Water compares your average intake on days you logged water with your daily goal, once at least 7 days have water. It moves the estimate by half a year at most."),
    t("Since you started shows how much of the estimate your weight change since your first weigh-in explains."),
    t("The years are rounded readings of large population studies on body weight, activity, steps and eating patterns. They describe groups of people, not you, and leave out much else, such as sleep and family history."),
  ];
  return html`<${Sheet} title=${t("How this is calculated")} onClose=${onClose}>${kind === "age" ? age.map((text, i) => html`<p key=${i} class=${i === age.length - 1 ? "muted" : ""}>${text}</p>`) : html`
    <p>${t("Each day with at least 500 kcal logged gets a score from 0 to 100. It looks at how much of each nutrient there is per calorie, so a day that is only partly logged isn't punished for the missing food.")}</p>
    <dl class="hl-guide">${Object.entries(names).map(([key, [title, text]]) => html`<div key=${key}><dt>${title}</dt><dd class="muted">${text}</dd></div>`)}</dl>
    <p>${t("The score is the average of your scored days and needs at least 3 of them. Nutrients that too few of your foods list are left out.")}</p>
    <p class="muted">${t("The lines come from general dietary guidelines and US Daily Values. A guideline for everyone is not advice for you.")}</p>`}<//>`;
}

function Locked({ data }) {
  const state = useAppState();
  const code = String(data.reason || "");
  if (code === "under18") return html`<${Card}><${Empty} icon="user" title=${t("For people of 18 and older")} text=${data.message || t("Health age and the diet quality score are for people of 18 and older.")} /><//>`;
  if (usesPhone(state)) return html`<${Card}><${OnPhone} what=${code.includes(" ") ? code : null} /><//>`;
  return html`<${Card}><${Empty} icon="heart" title=${data.message || (code.includes(" ") ? code : t("Not enough logged yet"))} text=${t("Health age and diet quality are worked out from what you log.")} action=${html`<${Button} icon="plus" onClick=${() => openSheet("add")}>${t("Log food")}<//>`} /><//>`;
}

/** One of the two numbers when it isn't there: switched off, on the phone only, or something is missing. */
function NoAge({ off }) {
  const phone = usesPhone(useAppState());
  if (off) return html`<${Card} title=${t("Health age")}><${Empty} icon="heart" title=${t("Health age is turned off")} action=${html`<${Button} kind="soft" onClick=${() => navigate("/settings/tracking")}>${t("Open settings")}<//>`} /><//>`;
  return html`<${Card} title=${t("Health age")}>${phone ? html`<${OnPhone} />` : html`<${Empty} icon="heart" title=${t("Your height, weight and birthday are needed")} text=${t("Food, workouts and water make it more exact.")} action=${html`<${Button} onClick=${() => navigate("/settings/profile")}>${t("Open personal info")}<//>`} />`}<//>`;
}
function NoDiet({ diet, off }) {
  const phone = usesPhone(useAppState());
  const scored = num(diet?.month?.scoredDays ?? diet?.scoredDays) ?? 0;
  if (off) return html`<${Card} title=${t("Diet quality")}><${Empty} icon="fork" color="food" title=${t("Diet quality is turned off")} action=${html`<${Button} kind="soft" onClick=${() => navigate("/settings/tracking")}>${t("Open settings")}<//>`} /><//>`;
  return html`<${Card} title=${t("Diet quality")}>${phone && !diet ? html`<${OnPhone} />` : html`<div class="stack-l"><${Empty} icon="fork" color="food" title=${t("Log at least 3 days with nutrition detail to see your diet quality")} text=${t("Foods from a photo, a label or your own words bring the detail. Calories alone don't.")} action=${html`<${Button} icon="plus" onClick=${() => openSheet("add")}>${t("Log food")}<//>`} />
    <div class="hl-part"><span>${t("Days with enough detail")}</span><b class="num">${Math.min(3, scored)}/3</b><${SlantBar} value=${scored} goal=${3} count=${3} color="food" /></div></div>`}<//>`;
}

export default function HealthPage() {
  const view = useView("health", {}, { keep: true });
  const settings = useView("settings", {}, { keep: true });
  const values = Object.fromEntries((settings.data?.groups || []).flatMap((group) => group.settings || group.items || []).map((one) => [one.key, one.value]));
  const [how, setHow] = useState(null);
  const { data } = view;
  const content = () => {
    if (data.available === false && !data.healthAge && !data.dietQuality) return html`<${Locked} data=${data} />`;
    return html`<div class="hl-cols">
      <div class="stack-l">${data.healthAge ? html`<${HealthAge} data=${data} onHow=${() => setHow("age")} />` : html`<${NoAge} off=${values.show_health_age === false} />`}<${Trends} half=${0} trends=${data.trends || []} /></div>
      <div class="stack-l">${num(data.dietQuality?.score) !== null ? html`<${DietQuality} data=${data} onHow=${() => setHow("diet")} />` : html`<${NoDiet} diet=${data.dietQuality} off=${values.show_diet_quality === false} />`}<${Trends} half=${1} trends=${data.trends || []} /></div>
    </div>`;
  };
  return html`<${Page} wide title=${t("Health")} class="hl">
    <${AwayNote} updatedAt=${data?.updatedAt} />
    ${data ? content() : html`<${Waiting} view=${view} />`}
    ${how && html`<${HowSheet} kind=${how} onClose=${() => setHow(null)} />`}
  <//>`;
}
