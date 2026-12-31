// Runs in the page before its own scripts, with what `app.rs` passes in.
(desktop, isCheck) => {
  window.fudDesktop = desktop;
  const say = (message) => window.ipc.postMessage(JSON.stringify(message));
  desktop.startUpdate = () => say({ update: "start" });
  desktop.stopUpdate = () => say({ update: "stop" });

  // The window takes the page's colour and look. The page writes its look here before it draws.
  const tell = () => {
    if (document.body) say({ look: { background: getComputedStyle(document.body).backgroundColor, look: document.documentElement.dataset.look } });
  };
  new MutationObserver(tell).observe(document, { subtree: true, attributeFilter: ["data-look"] });
  addEventListener("DOMContentLoaded", tell);

  if (!isCheck) return;
  let last = "";
  const hear = (page) => { if (page !== last) { last = page; say({ page }); } };
  addEventListener("error", (event) => hear(`error: ${event.message || event.target?.src || event.target?.href}`), true);
  addEventListener("unhandledrejection", (event) => hear(`error: ${event.reason}`));
  const timer = setInterval(() => {
    const app = document.getElementById("app"), text = app?.innerText.trim().replace(/\s+/g, " ").slice(0, 300) || "";
    // `.alone` is a page that waits, or says why it can't open.
    if (text.length > 40 && !app.querySelector(".alone")) { clearInterval(timer); say({ drawn: text }); } else hear(text);
  }, 100);
}
