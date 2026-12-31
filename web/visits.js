"use strict";

// The copyright year in the footer follows the calendar. The year in the HTML is the fallback.
for (const year of document.querySelectorAll("[data-year]")) year.textContent = String(new Date().getFullYear());

// Visitor count in the footer, from the counter at visits.apoorvdarshan.com.
// A browser adds at most one visit a day (it keeps the day in localStorage) and
// otherwise only reads the count, and only on the live site. On any failure the
// footer simply shows no count.
{
  const API = "https://visits.apoorvdarshan.com/v1/fud-ai";
  const KEY = "visit-day";
  // The counter accepts visits only from these hosts; local copies, previews and forks stay quiet.
  const HOSTS = ["www.fud-ai.app", "fud-ai.app"];
  // Every page shares the footer, so the label follows the page's language.
  const labels = { en: ["en-US", "visitor", "visitors"], pt: ["pt-BR", "visitante", "visitantes"] };
  const [locale, one, many] = labels[document.documentElement.lang.slice(0, 2).toLowerCase()] ?? labels.en;
  const formatVisits = (n) => `${new Intl.NumberFormat(locale).format(n)} ${n === 1 ? one : many}`;

  const loadVisits = (onCount) => {
    if (location.protocol !== "https:" || !HOSTS.includes(location.hostname)) return;
    const today = new Date().toISOString().slice(0, 10);
    let counted;
    try {
      counted = localStorage.getItem(KEY) === today;
    } catch {
      counted = true; // Storage is blocked: only read, so this browser can't inflate the count.
    }
    fetch(API, { method: counted ? "GET" : "POST", headers: { Accept: "application/json" } })
      .then((response) => (response.ok ? response.json() : null))
      .then((data) => {
        if (!data || !Number.isSafeInteger(data.visits) || data.visits <= 0) return;
        try {
          localStorage.setItem(KEY, today);
        } catch {
          // The count still shows; this browser just isn't remembered.
        }
        onCount(data.visits);
      })
      .catch(() => {});
  };

  loadVisits((n) => {
    const box = document.getElementById("visits");
    if (!box) return;
    box.lang = locale; // The footer is marked English even on the Portuguese page.
    box.textContent = formatVisits(n);
    box.hidden = false;
  });
}
