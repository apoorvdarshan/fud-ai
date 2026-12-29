"use strict";

// The visitor's own system first: its button, and its steps.
const agent = navigator.userAgent;
const system = /CrOS/.test(agent) ? "chrome" : /Windows/.test(agent) ? "windows" : /Linux/.test(agent) && !/Android/.test(agent) ? "linux" : "mac";
for (const part of document.querySelectorAll(`[data-system="${system}"]`)) {
  const other = part.parentElement.querySelector(":scope > [data-system]");
  if (other !== part) other.before(part);
}
