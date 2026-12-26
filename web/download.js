"use strict";

// The visitor's own system first: its button, and its steps.
const system = /Windows/.test(navigator.userAgent) ? "windows" : "mac";
for (const part of document.querySelectorAll(`[data-system="${system}"]`)) {
  const other = part.parentElement.querySelector(":scope > [data-system]");
  if (other !== part) other.before(part);
}
