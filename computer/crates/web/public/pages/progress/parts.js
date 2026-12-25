// Small pieces Progress, Health, Coach, Workouts and Settings share: what a page shows while it
// loads, when the phone is away, and when the open diary can't answer something.
import { html, t, format, navigate, today, dayText, useAppState } from "/lib.js";
import { Button, Card, Empty, Notice, Skeleton } from "/ui.js";

export const phoneName = (state) => state.phone?.name || t("Your phone");
export const usesPhone = (state) => state.diary === "phone";
export const phoneAway = (state) => usesPhone(state) && state.phone?.connected === false;

/** "9:12 AM" today, else "Dec 24, 9:12 AM". Null when unknown. */
export function moment(at) {
  const date = at ? new Date(at) : null;
  if (!date || Number.isNaN(+date)) return null;
  return dayText(date) === today() ? format.time(date) : `${format.date(date)}, ${format.time(date)}`;
}

/** Above a page that shows what the phone sent last. */
export function AwayNote({ updatedAt }) {
  const state = useAppState();
  if (!phoneAway(state)) return null;
  const at = moment(updatedAt ?? state.phone?.updatedAt ?? state.updatedAt);
  return html`<${Notice} icon="phone">${at ? t("{phone} is away. This is from {time}.", { phone: phoneName(state), time: at }) : t("{phone} is away.", { phone: phoneName(state) })} ${t("Open Fud AI on it to catch up.")}<//>`;
}

/** What to show instead of a page's content, or null when there is content. */
export function Waiting({ view, height = 260 }) {
  const state = useAppState();
  if (view.data) return null;
  if (!view.error) return html`<div class="stack-l"><${Skeleton} height=${height} /><${Skeleton} height=${height / 2} /></div>`;
  const away = phoneAway(state) || ["phone_unreachable", "unreachable", "phone_away", "not_connected"].includes(view.error.code);
  if (away) return html`<${Card}><${Empty} icon="phone" title=${t("{phone} is away", { phone: phoneName(state) })}
    text=${t("Your diary is on the phone. Open Fud AI on it, on the same Wi-Fi as this computer, and this page fills in.")}
    action=${html`<div class="line wrap"><${Button} onClick=${view.reload}>${t("Try again")}<//><${Button} kind="soft" onClick=${() => navigate("/settings/phone")}>${t("Phone settings")}<//></div>`} /><//>`;
  if (usesPhone(state) && view.error.code === "unsupported") return html`<${Card}><${OnPhone} /><//>`;
  return html`<${Card}><${Empty} icon="warning" color="burn" title=${t("This page couldn't load")} text=${view.error.message} action=${html`<${Button} onClick=${view.reload}>${t("Try again")}<//>`} /><//>`;
}

/** For one part the phone doesn't send. */
export const OnPhone = ({ what }) => {
  const state = useAppState();
  return html`<${Empty} icon="phone" title=${what || t("See this on your phone")} text=${t("{phone} doesn't send this to the computer. It is in Fud AI on the phone.", { phone: phoneName(state) })} />`;
};
