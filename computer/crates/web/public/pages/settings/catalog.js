// Fixed lists for Settings: its pages, what search finds, and the links.
import { extension } from "/lib.js";

/** `terms` are other words people search for. Never put anything from the diary in here. */
const ALL = [
  { id: "profile", title: "Personal info", icon: "user", group: "you",
    rows: ["Name", "Sex", "Birthday", "Height", "Weight", "Body fat", "Goal body fat"], terms: "profile gender age" },
  { id: "goals", title: "Goals and nutrition", icon: "target", group: "you",
    rows: ["Weight goal", "Goal weight", "Weekly change", "Activity level", "Calories", "Protein", "Carbs", "Fat", "Other nutrients", "Formula goals"],
    terms: "macros bmr tdee maintenance kcal lose gain maintain fiber sugar sodium salt vitamins minerals pin lock" },
  { id: "tracking", title: "Tracking", icon: "water", group: "you",
    rows: ["Water tracking", "Daily water goal", "Water amounts", "Fasting tracking", "Default fasting goal", "Workouts"],
    terms: "hydration glass bottle intermittent fast presets" },
  { id: "ai", title: "AI", icon: "ai", group: "computer",
    rows: ["AI models", "Programs on this computer", "Free options", "API keys", "Local models", "Backups", "Speech"],
    terms: "claude code codex opencode gemini openai anthropic groq openrouter ollama lm studio copilot cursor provider key byok microphone dictation transcription" },
  { id: "phone", title: "Phone", icon: "phone", group: "computer",
    rows: ["Connect your phone", "Diary in use", "Move meals to the phone", "Disconnect"], terms: "iphone android link pair code sync tailscale" },
  { id: "apps", title: "AI apps on this computer", icon: "computer", group: "computer",
    rows: ["Add to Claude", "Add to Codex", "Add to OpenCode"], terms: "mcp server plugin desktop agent" },
  { id: "appearance", title: "Appearance and units", icon: "palette", group: "app",
    rows: ["Appearance", "Theme color", "Weight unit", "Height unit", "Water unit", "Energy unit"],
    terms: "dark light gray grey mode kg lb cm feet inches ml oz kcal kj kilojoules" },
  { id: "data", title: "Data", icon: "database", group: "app",
    rows: ["Export", "Import", "Backup", "Restore", "Delete all data"], terms: "json csv markdown download transfer reset erase" },
  { id: "about", title: "About", icon: "info", group: "app",
    rows: ["Version", "Website", "Privacy", "Terms", "Contact", "Source code", "Report a bug", "Request a feature", "Discord", "X", "Instagram", "iPhone app", "Android app"],
    terms: "github star help feedback community legal license email social twitter app store google play" },
  { id: "support", title: "Support Fud AI", icon: "heart", group: "app", rows: ["Ko-fi", "GitHub Sponsors"], terms: "donate tip money free" },
];
// The extension can't reach the phone or programs on this computer.
const NOT_THERE = ["phone", "apps", "Programs on this computer", "Local models"];
export const SECTIONS = extension ? ALL.filter((one) => !NOT_THERE.includes(one.id)).map((one) => ({ ...one, rows: one.rows.filter((row) => !NOT_THERE.includes(row)) })) : ALL;

const fold = (text) => text.toLowerCase().normalize("NFD").replace(/[\u0300-\u036f]/g, "").replace(/-/g, " ");

/** The sections and rows that have every word of the query. */
export function search(query) {
  const words = fold(query).split(/\s+/).filter(Boolean);
  if (!words.length) return [];
  const found = [];
  for (const section of SECTIONS) {
    const title = fold(section.title);
    if (words.every((word) => title.includes(word))) { found.push({ section, row: null }); continue; }
    const rows = section.rows.filter((row) => words.every((word) => `${title} ${fold(row)}`.includes(word)));
    if (rows.length) rows.forEach((row) => found.push({ section, row }));
    else {
      const all = fold([section.title, ...section.rows, section.terms].join(" "));
      if (words.every((word) => all.includes(word))) found.push({ section, row: null });
    }
  }
  return found;
}

export const LINKS = {
  website: "https://www.fud-ai.app",
  privacy: "https://www.fud-ai.app/privacy.html",
  terms: "https://www.fud-ai.app/terms.html",
  contact: "mailto:apoorv@fud-ai.app",
  source: "https://github.com/apoorvdarshan/fud-ai",
  bug: "https://github.com/apoorvdarshan/fud-ai/issues/new?template=bug_report.yml",
  feature: "https://github.com/apoorvdarshan/fud-ai/issues/new?template=feature_request.yml",
  discord: "https://discord.gg/Py4VrFctP3",
  x: "https://x.com/fudaiapp",
  instagram: "https://www.instagram.com/fudaiapp",
  ios: "https://apps.apple.com/app/id6758935726",
  android: "https://play.google.com/store/apps/details?id=com.apoorvdarshan.calorietracker",
  kofi: "https://ko-fi.com/apoorvdarshan",
  sponsors: "https://github.com/sponsors/apoorvdarshan",
};
