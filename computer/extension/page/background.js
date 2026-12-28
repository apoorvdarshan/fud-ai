// The toolbar button, and the photos: only this script can answer an address such as /api/photo/….
import { readPhoto, readSmallPhoto } from "/storage.js";

const HOME = chrome.runtime.getURL("index.html");

/** The tab that is open already, else a new one. */
async function open() {
  const tabs = await chrome.runtime.getContexts({ contextTypes: ["TAB"] });
  const here = tabs.find(one => one.documentUrl?.startsWith(HOME));
  if (!here) return chrome.tabs.create({ url: HOME });
  await chrome.tabs.update(here.tabId, { active: true });
  return chrome.windows.update(here.windowId, { focused: true });
}
chrome.action.onClicked.addListener(open);
chrome.runtime.onInstalled.addListener(({ reason }) => { if (reason === "install") open(); });

const kindOf = data => (data[0] === 0xff ? "image/jpeg" : data[0] === 0x89 ? "image/png" : "image/webp");
async function photo(id, isSmall) {
  const data = await (isSmall ? readSmallPhoto(id) : readPhoto(id));
  return data ? new Response(data, { headers: { "Content-Type": kindOf(data), "Cache-Control": "no-store" } }) : new Response(null, { status: 404 });
}
addEventListener("fetch", event => {
  const { origin, pathname, search } = new URL(event.request.url);
  const id = /^\/api\/photo\/([\w-]{1,80})(\.jpg)?$/.exec(pathname)?.[1];
  if (id && origin === location.origin && event.request.method === "GET") event.respondWith(photo(id, search === "?small"));
});
