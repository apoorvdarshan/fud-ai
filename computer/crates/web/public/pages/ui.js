// #/ui: every part of ui.js in one place, to look at while making a page.
import { html, useState, THEMES, applyLook, appState, t } from "/lib.js";
import { icons } from "/icons.js";
import * as ui from "/ui.js";
const { Page, Card, Section, List, Row, Stats, Button, IconButton, Icon, IconTile, Segmented, Chip, Toggle, Select, Field, NumberField, Stepper, Menu, Sheet, confirm, toast, Gauge, SlantBar, MacroBar, Ring, LineChart, BarChart, Empty, Skeleton, FoodThumb, Tag, Kbd, Notice, Spinner, Mascot } = ui;

const days = n => Array.from({ length: n }, (_, i) => { const d = new Date(); d.setDate(d.getDate() - (n - 1 - i)); return `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, "0")}-${String(d.getDate()).padStart(2, "0")}`; });

export default function UiPage() {
  const [range, setRange] = useState("1M"), [on, setOn] = useState(true), [sheet, setSheet] = useState(false), [name, setName] = useState("Greek yogurt"), [kg, setKg] = useState(77.4), [count, setCount] = useState(2), [unit, setUnit] = useState("g");
  const month = days(30), weight = month.map((date, i) => ({ date, y: 80 - i * 0.05 + Math.sin(i * 2.1) * 0.35 }));
  return html`<${Page} title="Parts" wide actions=${html`<${Select} label="Theme" value=${appState().theme.color} options=${Object.entries(THEMES).map(([value, [label]]) => ({ value, label }))} onChange=${color => applyLook({ ...appState().theme, start: null, end: null, color })} /><${Segmented} label="Look" options=${["dark", "darkGray", "light"]} value=${document.documentElement.dataset.look} onChange=${appearance => { applyLook({ ...appState().theme, appearance }); setRange(range + " "); }} />`}
    aside=${html`<${Card} title="Card" value="1,924"><p class="muted">A second column on wide windows.</p><//>
      <${Card} selected onClick=${() => {}}><h3>Picked</h3><p class="muted">A card that is a choice.</p><//>
      <${Card}><${Empty} icon="calendar" title="No diary entries" text="Add what you ate to see it here." action=${html`<${Button} kind="soft">Add food<//>`} /><//>
      <${Card}><${Empty} mascot="jam" title="Nothing planned" /><//>
      <${Card} title="Loading"><${Skeleton} /><//>`}>
    <${Card}><div class="summary"><${Gauge} value=${1149} goal=${1924} /></div>
      <div class="macros"><${MacroBar} label="Protein" value=${86} goal=${141} /><${MacroBar} label="Carbs" value=${97} goal=${234} /><${MacroBar} label="Fat" value=${52} goal=${47} /><${MacroBar} label="Fiber" value=${11} goal=${30} /><${MacroBar} label="Water" value=${1750} goal=${2500} unit="ml" color="water" wide /></div><//>
    <${Card} title="Weight" action=${html`<${Button} kind="plain" small icon="plus-circle">Log weight<//>`}><${Stats} items=${[{ label: "Current", value: "78.4 kg" }, { label: "Goal", value: "72 kg" }, { label: "Change", value: "−0.3 kg" }, { label: "Average", value: "78.6 kg" }]} />
      <${LineChart} label="Weight" goal=${77} series=${[{ label: "Trend", points: weight.map((p, i) => ({ date: p.date, y: 80 - i * 0.05 })), area: true }, { label: "Weigh-ins", points: weight, faint: true, dots: true, line: false }]} /><//>
    <${Card} title="Calories"><${BarChart} label="Eaten" goal=${1924} bars=${month.map((date, i) => ({ date, value: i % 9 === 4 ? null : 1500 + ((i * 271) % 700), color: 1500 + ((i * 271) % 700) > 1924 ? "burn" : "accent" }))} /><//>
    <${Section} title="Rows" action=${html`<${Menu} items=${[{ label: "Copy", icon: "copy", onClick: () => toast("Copied") }, "-", { label: "Delete", icon: "trash", danger: true, onClick: () => toast("Deleted", { undo: () => {} }) }]} />`}>
      <${List}><${Row} icon="weight" color="body" title="Weight History" subtitle="68 entries" onClick=${() => {}} /><${Row} thumb=${html`<${FoodThumb} item=${{ emoji: "🍜" }} />`} title="Chicken Ramen" subtitle="620 g" value="598 kcal" /><${Row} icon="bell" color="burn" title="Reminders" trailing=${html`<${Toggle} label="Reminders" value=${on} onChange=${setOn} />`} /><${Row} icon="target" title="Weight unit" trailing=${html`<${Select} label="Weight unit" value=${unit} options=${["g", { value: "oz", label: "Ounces" }]} onChange=${setUnit} />`} /><${Row} icon="trash" danger title="Delete everything" onClick=${() => {}} /><//><//>
    <${Card} title="Controls"><div class="stack"><div class="line wrap"><${Button}>Save<//><${Button} kind="soft" icon="plus">Add<//><${Button} kind="plain">Cancel<//><${Button} kind="danger" icon="trash">Delete<//><${Button} busy>Saving<//><${Button} disabled>Save<//></div>
      <${Segmented} label="Range" options=${["1W", "1M", "3M", "1Y", "All"]} value=${range.trim()} onChange=${setRange} /><${Segmented} accent label="Page" options=${[{ value: "a", label: "Progress", icon: "chart" }, { value: "b", label: "Health", icon: "heart" }]} value="a" onChange=${() => {}} />
      <div class="chips"><${Chip} selected icon="weight">Weight<//><${Chip} icon="percent" color="body">Body Fat<//></div>
      <div class="line wrap"><${Stepper} label="Servings" value=${count} min=${0.5} step=${0.5} onChange=${setCount} /><${Tag} icon="check-circle">Ready<//><${Tag} icon="warning" color="warn">Waiting<//><${Kbd}>N<//><${Spinner} label="Loading" /></div>
      <div class="cols"><${Field} label="Name" value=${name} onChange=${setName} /><${NumberField} label="Weight" unit="kg" value=${kg} min=${20} max=${400} onChange=${setKg} /></div>
      <${Notice}>Numbers are estimates.<//><${Notice} kind="bad">That key didn't work. Copy it again.<//>
      <div class="line wrap"><${Button} kind="soft" onClick=${() => setSheet(true)}>Open a sheet<//><${Button} kind="soft" onClick=${async () => toast((await confirm({ title: "Delete this food?", text: "It leaves your diary. Saved foods stay.", danger: true })) ? "Deleted" : "Kept")}>Ask<//><${Button} kind="soft" onClick=${() => toast("Couldn't reach your phone.", { bad: true })}>Toast<//></div></div><//>
    <${Card} title="Pictures"><div class="line wrap">${["accent", "food", "water", "fast", "body", "burn"].map((color, i) => html`<${IconTile} key=${color} color=${color} icon=${["fork", "leaf", "water", "fast", "weight", "flame"][i]} />`)}<${Ring} value=${7} goal=${10}>7<//><div class="grow"><${SlantBar} value=${8} goal=${16} count=${16} color="fast" /></div>${["star", "teddy", "cherry", "croissant", "brulee"].map(m => html`<${Mascot} key=${m} name=${m} size=${56} />`)}</div><//>
    <${Card} title="Icons"><div class="icon-sheet">${Object.keys(icons).map(key => html`<span key=${key}><${Icon} name=${key} size=${24} />${key}</span>`)}</div><//>
    <${Sheet} open=${sheet} title=${t("A sheet")} onClose=${() => setSheet(false)} footer=${html`<${Button} kind="soft" onClick=${() => setSheet(false)}>Cancel<//><${Button} onClick=${() => { toast("Saved"); setSheet(false); }}>Save<//>`}><${Card}><${NumberField} label="Amount" unit="ml" value=${250} onChange=${() => {}} /><//><//>
  <//>`;
}
