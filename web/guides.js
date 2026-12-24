"use strict";

// Filters the guides list as you type.
const finder = document.getElementById("finder");
const input = finder.querySelector("input");
const shelves = [...document.querySelectorAll(".shelf")].map((shelf) => ({
  shelf,
  cards: [...shelf.querySelectorAll(".cards a")].map((card) => ({ card, text: `${card.textContent} ${shelf.querySelector("h2").textContent}`.toLowerCase() })),
}));
finder.hidden = false;

function filter() {
  const words = input.value.toLowerCase().split(/\s+/).filter(Boolean);
  let found = 0;
  for (const { shelf, cards } of shelves) {
    let shown = 0;
    for (const { card, text } of cards) {
      card.hidden = !words.every((word) => text.includes(word));
      if (!card.hidden) shown += 1;
    }
    shelf.hidden = !shown;
    found += shown;
  }
  finder.querySelector("output").textContent = words.length ? `${found} found` : "";
  document.getElementById("no-match").hidden = found > 0;
}
input.addEventListener("input", filter);
filter();
