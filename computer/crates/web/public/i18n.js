// All text a person reads goes through t(), so it can be translated later.
// t("Hello {name}", { name }) fills in the names; t("{n} days", { n }) uses "{n} day" from `one` when n is 1.
const one = {
  "{n} days": "{n} day",
  "{n} foods": "{n} food",
  "{n} items": "{n} item",
  "{n} entries": "{n} entry",
  "{n} sets": "{n} set",
  "{n} servings": "{n} serving",
  "{n} photos": "{n} photo",
  "Added {n} foods": "Added {n} food",
  "Planned {n} foods": "Planned {n} food",
  "Copied {n} foods": "Copied {n} food",
  "Add {n} foods": "Add {n} food",
  "Plan {n} foods": "Plan {n} food",
};

let words = {};
export function setWords(translated) { words = translated || {}; }

export function t(text, vars) {
  let out = text;
  if (vars && vars.n === 1 && one[text]) out = one[text];
  out = words[out] || out;
  return vars ? out.replace(/\{(\w+)\}/g, (all, name) => (name in vars ? String(vars[name]) : all)) : out;
}
