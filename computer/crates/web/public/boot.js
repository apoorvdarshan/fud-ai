// Before the first paint: the look of last time, so the page never flashes. Nothing private is kept.
(function () {
  try {
    var saved = JSON.parse(localStorage.getItem("look") || "null") || {};
    var root = document.documentElement;
    var look = saved.look || "dark";
    if (look === "system") look = matchMedia("(prefers-color-scheme: light)").matches ? "light" : "dark";
    root.dataset.look = look;
    for (var name in saved.vars || {}) root.style.setProperty(name, saved.vars[name]);
  } catch (error) { /* the defaults in app.css */ }
})();
