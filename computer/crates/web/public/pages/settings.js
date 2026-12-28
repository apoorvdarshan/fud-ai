// Settings: the list of sections with search, and the open section beside it.
import { html, useEffect, useRef, useState, useAppState, useWide, navigate, extension, t } from "/lib.js";
import { Card, Empty, Field, IconButton, List, Row } from "/ui.js";
import { SECTIONS, search } from "/pages/settings/catalog.js";
import { GoalsSection, ProfileSection, TrackingSection } from "/pages/settings/person.js";
import { AISection } from "/pages/settings/ai.js";
import { AboutSection, AppearanceSection, AppsSection, DataSection, PhoneSection, SupportSection } from "/pages/settings/rest.js";
import { AwayNote, phoneName } from "/pages/progress/parts.js";

const VIEWS = { profile: ProfileSection, goals: GoalsSection, tracking: TrackingSection, ai: AISection, phone: PhoneSection, apps: AppsSection, appearance: AppearanceSection, data: DataSection, about: AboutSection, support: SupportSection };
const COLORS = { profile: "accent", goals: "accent", tracking: "water", ai: "accent", phone: "food", apps: "body", appearance: "fast", data: "body", about: "muted", support: "accent" };
const GROUPS = () => [["you", t("You")], ["computer", extension ? t("AI") : t("AI and phone")], ["app", t("App")]];

function Menu({ current, onPick }) {
  const state = useAppState();
  const [query, setQuery] = useState("");
  const found = search(query);
  const said = {
    phone: state.phone ? (state.diary === "phone" ? t("{phone}'s diary is open", { phone: phoneName(state) }) : t("{phone} is connected", { phone: phoneName(state) })) : null,
    ai: state.ai?.ready ? null : t("Not connected yet"),
  };
  const go = (id) => { setQuery(""); onPick(id); };
  const row = (section, title, subtitle, key) => html`<${Row} key=${key} icon=${section.icon} color=${COLORS[section.id]} title=${title} subtitle=${subtitle} class=${current === section.id && !query ? "st-current" : ""} chevron=${current === null || !!query} onClick=${() => go(section.id)} />`;
  return html`<nav class="stack-l st-menu" aria-label=${t("Settings")}>
    <form role="search" class="st-search" onSubmit=${(event) => { event.preventDefault(); if (found[0]) go(found[0].section.id); }}><${Field} type="search" hideLabel label=${t("Search settings")} placeholder=${t("Search settings")} value=${query} onChange=${setQuery} /></form>
    ${query.trim() ? (found.length ? html`<${List} label=${t("Found")}>${found.slice(0, 12).map(({ section, row: name }, i) => row(section, t(name || section.title), name ? t(section.title) : null, i))}<//>` : html`<${Card}><${Empty} icon="search" title=${t("Nothing found")} text=${t("Try another word, such as water or key.")} /><//>`)
      : GROUPS().map(([group, title]) => html`<${List} key=${group} label=${title}>${SECTIONS.filter((one) => one.group === group).map((one) => row(one, t(one.title), said[one.id], one.id))}<//>`)}
  </nav>`;
}

export default function SettingsPage({ route }) {
  const wide = useWide(1000);
  const asked = SECTIONS.find((one) => one.id === route?.parts?.[1])?.id || null;
  const id = asked || (wide ? "profile" : null);
  const section = SECTIONS.find((one) => one.id === id);
  const head = useRef(), before = useRef(id);
  useEffect(() => { if (before.current !== id) { before.current = id; window.scrollTo(0, 0); head.current?.focus({ preventScroll: true }); } }, [id]);
  const pick = (next) => navigate(`/settings/${next}`);
  const View = id && VIEWS[id];
  return html`<div class=${wide ? "page wide st st-two" : "page st"}>
    ${(wide || !id) && html`<div class="st-side"><header class="page-head"><h1 tabindex="-1">${t("Settings")}</h1></header><${Menu} current=${wide ? id : null} onPick=${pick} /></div>`}
    ${View && html`<div class="st-body stack-l" key=${id}><header class="page-head"><div class="line">${!wide && html`<${IconButton} icon="arrow-left" kind="round" label=${t("All settings")} onClick=${() => navigate("/settings")} />`}<h1 ref=${head} tabindex="-1">${t(section.title)}</h1></div></header>
      <${AwayNote} /><${View} /></div>`}
  </div>`;
}
