/** Days and clock times as text ("2026-12-30", "08:15"), and which day the diary is on. */

/** How many days of the diary there are, up to and with the diary's today. */
export const DAYS_KEPT = 90;
const MINUTE = 60_000;

export function isDay(value: unknown): value is string {
  if (typeof value !== "string" || !/^\d{4}-\d{2}-\d{2}$/.test(value)) return false;
  const date = new Date(`${value}T00:00:00Z`);
  return !Number.isNaN(date.getTime()) && date.toISOString().startsWith(value);
}

export function addDays(day: string, days: number): string {
  return new Date(Date.parse(`${day}T00:00:00Z`) + days * 86_400_000).toISOString().slice(0, 10);
}

/** Days from the first to the last, with both counted. */
export function dayCount(from: string, to: string): number {
  return Math.round((Date.parse(`${to}T00:00:00Z`) - Date.parse(`${from}T00:00:00Z`)) / 86_400_000) + 1;
}

export function utcDay(now: number): string { return new Date(now).toISOString().slice(0, 10); }

export function minutesOf(time: unknown): number | null {
  const match = typeof time === "string" ? /^(\d{2}):(\d{2})$/.exec(time) : null;
  if (!match) return null;
  const hours = Number(match[1]), minutes = Number(match[2]);
  return hours < 24 && minutes < 60 ? hours * 60 + minutes : null;
}

export function clockOf(minutes: number): string {
  return `${String(Math.floor(minutes / 60)).padStart(2, "0")}:${String(minutes % 60).padStart(2, "0")}`;
}

export function knownTimeZone(value: unknown): string {
  try {
    return typeof value === "string" ? new Intl.DateTimeFormat("en", { timeZone: value }).resolvedOptions().timeZone : "UTC";
  } catch {
    return "UTC";
  }
}

function local(now: number, timeZone: string): { day: string; minutes: number } {
  const parts = Object.fromEntries(new Intl.DateTimeFormat("en-u-ca-gregory-nu-latn", {
    timeZone, hourCycle: "h23", year: "numeric", month: "2-digit", day: "2-digit", hour: "2-digit", minute: "2-digit",
  }).formatToParts(now).map(({ type, value }) => [type, value]));
  return { day: `${parts.year}-${parts.month}-${parts.day}`, minutes: Number(parts.hour) * 60 + Number(parts.minute) };
}

export interface Moment {
  /** The day the diary is on. */
  today: string;
  /** What the phone's clock shows. */
  clock: string;
  /** Between midnight and Day Starts At: the calendar is already on the next day. */
  waiting: boolean;
}

/** shared/day-start/README.md, rules 1 to 3. */
export function diaryMoment(now: number, timeZone: string, startMinutes: number): Moment {
  const start = Number.isInteger(startMinutes) && startMinutes > 0 && startMinutes <= 720 && startMinutes % 30 === 0 ? startMinutes : 0;
  const { day, minutes } = local(now, timeZone);
  let waiting = minutes < start;
  // When the clocks go back, a time comes twice and the first one started the day.
  for (let ago = 15; waiting && ago <= 180; ago += 15) {
    const earlier = local(now - ago * MINUTE, timeZone);
    if (earlier.day === day && earlier.minutes >= start) waiting = false;
  }
  return { today: waiting ? addDays(day, -1) : day, clock: clockOf(minutes), waiting };
}

/** The time a food or drink gets: rules 4 and 5. What is logged before the day starts goes at the end of the day before. */
export function loggedTime(moment: Moment, day: string, time: string | undefined): string {
  if (moment.waiting && day === moment.today && (time === undefined || time <= moment.clock)) return "23:59";
  return time ?? moment.clock;
}
