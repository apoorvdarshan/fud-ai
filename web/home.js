"use strict";

// The homepage's example day: tap a food and it goes into the diary, with the app's own math.
const foods = {
  toast: { name: "Egg on toast", image: "egg-toast", kcal: 320, macros: [16, 27, 16, 3] },
  latte: { name: "Latte", image: "latte", kcal: 134, macros: [7, 11, 7, 0] },
  pancakes: { name: "Berry pancakes", image: "pancakes", kcal: 590, macros: [14, 92, 18, 5] },
  ramen: { name: "Ramen", image: "ramen", kcal: 720, macros: [34, 82, 27, 6] },
  apple: { name: "Apple", image: "apple", kcal: 95, macros: [0, 25, 0, 4] },
  yogurt: { name: "Yogurt bowl", image: "yogurt", kcal: 375, macros: [17, 52, 11, 4] },
};
const goal = 1924;
const number = new Intl.NumberFormat("en-US");
const still = matchMedia("(prefers-reduced-motion: reduce)");
const $ = (id) => document.getElementById(id);

const tray = $("tray");
const diary = $("diary");
const eaten = ["toast", "latte"];
let shown = 454;
let counting;

document.documentElement.classList.add("js");
[...tray.children].forEach((button, i) => button.style.setProperty("--i", i));

function row(key, isNew) {
  const food = foods[key];
  const [protein, carbs, fat] = food.macros;
  const item = document.createElement("li");
  if (isNew) item.className = "new";
  item.innerHTML = `<img src="/assets/food/${food.image}.webp" alt=""><div><b>${food.name}</b><span>${protein}P ${carbs}C ${fat}F</span></div><strong>${food.kcal} kcal</strong>`;
  return item;
}

function count(to) {
  cancelAnimationFrame(counting);
  const from = shown;
  const start = performance.now();
  const step = (now) => {
    const t = still.matches ? 1 : Math.min(1, (now - start) / 600);
    shown = Math.round(from + (to - from) * (1 - (1 - t) ** 3));
    $("day-kcal").textContent = number.format(shown);
    if (t < 1) counting = requestAnimationFrame(step);
  };
  counting = requestAnimationFrame(step);
}

function draw(added) {
  const total = eaten.reduce((sum, key) => sum + foods[key].kcal, 0);
  const left = goal - total;
  count(total);
  $("day-left").textContent = left < 0 ? `${number.format(-left)} over ${number.format(goal)}` : `${number.format(left)} left of ${number.format(goal)}`;
  $("gauge-arc").style.strokeDashoffset = 100 - Math.min(100, total / goal * 100);
  [...$("day-macros").children].forEach((macro, i) => {
    const amount = eaten.reduce((sum, key) => sum + foods[key].macros[i], 0);
    macro.querySelector("dd").textContent = `${amount} g`;
    macro.querySelector("i").style.setProperty("--p", `${Math.min(100, amount / macro.dataset.goal * 100)}%`);
  });
  diary.replaceChildren(...(eaten.length ? [...eaten].reverse().map((key) => row(key, key === added)) : [Object.assign(document.createElement("li"), { className: "empty", textContent: "Nothing yet. Tap a food below." })]));
  for (const button of tray.children) button.setAttribute("aria-pressed", String(eaten.includes(button.dataset.food)));
  return left;
}

function say(key, added, left) {
  const { name, kcal, macros } = foods[key];
  const rest = left < 0 ? `That’s ${number.format(-left)} over for today.` : `${number.format(left)} left.`;
  $("day-says").textContent = added ? `${name}, ${kcal} calories, ${macros[0]} g protein. ${rest}` : `Okay, I took ${/^[AE]/.test(name) ? "an" : "a"} ${name.toLowerCase()} off your day. ${rest}`;
}

// The sticker lifts off the tray and lands in the diary.
function fly(image) {
  if (still.matches || !image.animate) return;
  const from = image.getBoundingClientRect();
  const to = diary.getBoundingClientRect();
  if (to.bottom < 0 || to.top > innerHeight) return;
  const copy = image.cloneNode();
  copy.className = "flying";
  Object.assign(copy.style, { left: `${from.left}px`, top: `${from.top}px`, width: `${from.width}px`, height: `${from.height}px` });
  document.body.append(copy);
  const x = to.left + 23 - (from.left + from.width / 2);
  const y = to.top + 30 - (from.top + from.height / 2);
  copy.animate([
    { transform: "none" },
    { transform: `translate(${x * .55}px, ${y * .8 - 50}px) scale(.8) rotate(-9deg)`, offset: .55 },
    { transform: `translate(${x}px, ${y}px) scale(${46 / from.width}) rotate(0deg)` },
  ], { duration: 520, easing: "cubic-bezier(.4, 0, .2, 1)" }).finished.finally(() => copy.remove());
}

tray.addEventListener("click", (event) => {
  const button = event.target.closest("button");
  if (!button) return;
  const key = button.dataset.food;
  const at = eaten.indexOf(key);
  if (at >= 0) eaten.splice(at, 1);
  else {
    eaten.push(key);
    fly(button.querySelector("img"));
  }
  say(key, at < 0, draw(at < 0 ? key : undefined));
  diary.scrollTop = 0;
});
draw();

// The visitor's own store first, and straight there from the header button.
const agent = navigator.userAgent;
const platform = /Android/.test(agent) ? "android" : /iPhone|iPad|iPod/.test(agent) || (navigator.platform === "MacIntel" && navigator.maxTouchPoints > 1) ? "ios" : undefined;
if (platform) {
  const store = document.querySelector(`[data-store="${platform}"]`);
  store.parentElement.prepend(store);
  document.querySelector(".masthead .button").href = store.href;
}

// GitHub stars, from the copy our own worker keeps.
fetch("/star-history.json").then((response) => response.ok ? response.json() : undefined).then((data) => {
  if (!data?.total) return;
  const stars = document.querySelector("[data-stars]");
  stars.textContent = number.format(data.total);
  stars.hidden = false;
}).catch(() => {});
