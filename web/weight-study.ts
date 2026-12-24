/** The opt-in weight study. The contract is in WEIGHT_STUDY_API.md. */

export const WEIGHT_STUDY_PREFIX = "/api/study/v1";

const CONSENT_VERSION = 1;
const MAX_BODY_BYTES = 256 * 1024;
const MAX_DAYS_PER_REQUEST = 200;
const MAX_DAY = 7_300;
const TOKEN_PATTERN = /^[A-Za-z0-9_-]{43}$/;

const AGE_RANGES = ["18-24", "25-34", "35-44", "45-54", "55-64", "65+"];
const SEXES = ["male", "female"];
const ACTIVITIES = ["sedentary", "light", "moderate", "active", "veryActive", "extraActive"];

/** Every field a day may have, with its limits. Anything else is refused, so nothing extra can be stored. */
const DAY_FIELDS: Record<string, { column: string; min: number; max: number; whole?: boolean }> = {
  weightKg: { column: "weight_kg", min: 20, max: 400 },
  weighMinute: { column: "weigh_minute", min: 0, max: 1_439, whole: true },
  calories: { column: "calories", min: 0, max: 30_000, whole: true },
  proteinG: { column: "protein_g", min: 0, max: 3_000 },
  carbsG: { column: "carbs_g", min: 0, max: 5_000 },
  fatG: { column: "fat_g", min: 0, max: 3_000 },
  fiberG: { column: "fiber_g", min: 0, max: 1_000 },
  sodiumMg: { column: "sodium_mg", min: 0, max: 100_000 },
  waterMl: { column: "water_ml", min: 0, max: 30_000, whole: true },
  workoutMinutes: { column: "workout_minutes", min: 0, max: 1_440, whole: true },
  foodLogs: { column: "food_logs", min: 0, max: 1_000, whole: true },
  estimatedLogs: { column: "estimated_logs", min: 0, max: 1_000, whole: true },
};
const COLUMNS = Object.values(DAY_FIELDS).map((field) => field.column);

class StudyError extends Error {
  constructor(readonly status: number, readonly code: string) {
    super(code);
  }
}

export async function handleWeightStudyRequest(request: Request, env: Env, now = new Date()): Promise<Response> {
  try {
    return await route(request, env, now);
  } catch (error) {
    if (error instanceof StudyError) return reply({ error: { code: error.code } }, error.status);
    // Never the request itself: it holds someone's numbers.
    console.error("weight study failed", error instanceof Error ? error.name : "unknown");
    return reply({ error: { code: "unavailable" } }, 503);
  }
}

async function route(request: Request, env: Env, now: Date): Promise<Response> {
  const path = new URL(request.url).pathname.slice(WEIGHT_STUDY_PREFIX.length);
  const isOpen = (env.WEIGHT_STUDY_OPEN as string) === "true";
  const address = request.headers.get("CF-Connecting-IP") ?? "unknown";
  if (!(await env.WEIGHT_STUDY_RATE_LIMITER.limit({ key: address })).success) throw new StudyError(429, "rate_limited");

  if (path === "/status" && request.method === "GET") {
    const row = await env.WEIGHT_STUDY_DB
      .prepare("SELECT COUNT(*) AS people FROM study_participants WHERE sharing = 1 AND seen_period >= ?")
      .bind(period(now) - 1)
      .first<{ people: number }>();
    return reply({ open: isOpen, people: row?.people ?? 0 }, 200, "public, max-age=60");
  }

  if (path === "/participants" && request.method === "POST") {
    if (!isOpen) throw new StudyError(403, "closed");
    return join(await readBody(request), env, now);
  }

  if (path === "/participants/me" && request.method === "DELETE") {
    // Works whether or not the study is open, and again after a lost answer.
    const hash = await sha256(readToken(request));
    await env.WEIGHT_STUDY_DB.batch([
      env.WEIGHT_STUDY_DB
        .prepare("DELETE FROM study_days WHERE participant_id = (SELECT participant_id FROM study_participants WHERE token_hash = ?)")
        .bind(hash),
      env.WEIGHT_STUDY_DB.prepare("DELETE FROM study_participants WHERE token_hash = ?").bind(hash),
    ]);
    return reply({ deleted: true });
  }

  if (path === "/participants/me" && request.method === "PATCH") {
    const id = await participant(request, env);
    const body = record(await readBody(request), ["sharing"]);
    if (typeof body.sharing !== "boolean") throw new StudyError(400, "invalid_request");
    if (body.sharing && !isOpen) throw new StudyError(403, "closed");
    await env.WEIGHT_STUDY_DB
      .prepare("UPDATE study_participants SET sharing = ?, seen_period = ? WHERE participant_id = ?")
      .bind(body.sharing ? 1 : 0, period(now), id)
      .run();
    return reply({ sharing: body.sharing });
  }

  if (path === "/days" && request.method === "PUT") {
    if (!isOpen) throw new StudyError(403, "closed");
    const id = await participant(request, env, true);
    const rows = readDays(await readBody(request));
    const names = COLUMNS.join(", ");
    const values = COLUMNS.map((column) => `json_extract(value, '$.${column}')`).join(", ");
    const updates = COLUMNS.map((column) => `${column} = excluded.${column}`).join(", ");
    await env.WEIGHT_STUDY_DB.batch([
      env.WEIGHT_STUDY_DB
        .prepare(
          `INSERT INTO study_days (participant_id, day, ${names})
           SELECT ?, json_extract(value, '$.day'), ${values} FROM json_each(?) WHERE true
           ON CONFLICT (participant_id, day) DO UPDATE SET ${updates}`,
        )
        .bind(id, JSON.stringify(rows)),
      env.WEIGHT_STUDY_DB
        .prepare("UPDATE study_participants SET seen_period = ? WHERE participant_id = ?")
        .bind(period(now), id),
    ]);
    return reply({ saved: rows.length });
  }

  throw new StudyError(404, "not_found");
}

async function join(value: unknown, env: Env, now: Date): Promise<Response> {
  const body = record(value, ["consentVersion", "isAdult", "agreed", "includesPast", "ageRange", "sex", "heightCm", "activity"]);
  if (body.consentVersion !== CONSENT_VERSION) throw new StudyError(409, "consent_outdated");
  if (body.isAdult !== true || body.agreed !== true) throw new StudyError(400, "consent_required");
  const { includesPast, ageRange, sex, heightCm, activity } = body;
  if (
    typeof includesPast !== "boolean"
    || typeof ageRange !== "string" || !AGE_RANGES.includes(ageRange)
    || typeof sex !== "string" || !SEXES.includes(sex)
    || typeof activity !== "string" || !ACTIVITIES.includes(activity)
    || typeof heightCm !== "number" || !Number.isInteger(heightCm) || heightCm < 100 || heightCm > 250
  ) throw new StudyError(400, "invalid_request");

  const token = base64Url(crypto.getRandomValues(new Uint8Array(32)));
  await env.WEIGHT_STUDY_DB
    .prepare(
      `INSERT INTO study_participants
       (participant_id, token_hash, consent_version, joined_month, includes_past, age_range, sex, height_cm, activity, seen_period)
       VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)`,
    )
    .bind(
      crypto.randomUUID(), await sha256(token), CONSENT_VERSION, now.toISOString().slice(0, 7),
      includesPast ? 1 : 0, ageRange, sex, heightCm, activity, period(now),
    )
    .run();
  return reply({ token }, 201);
}

export function readDays(value: unknown): Array<Record<string, number | null>> {
  const { days } = record(value, ["days"]);
  if (!Array.isArray(days) || days.length === 0 || days.length > MAX_DAYS_PER_REQUEST) throw new StudyError(400, "invalid_days");
  const seen = new Set<number>();
  return days.map((item) => {
    const day = record(item, ["day", ...Object.keys(DAY_FIELDS)]);
    const number = day.day;
    if (typeof number !== "number" || !Number.isInteger(number) || number < 0 || number > MAX_DAY || seen.has(number)) {
      throw new StudyError(400, "invalid_days");
    }
    seen.add(number);
    const row: Record<string, number | null> = { day: number };
    for (const [name, field] of Object.entries(DAY_FIELDS)) {
      const amount = day[name];
      if (amount === undefined || amount === null) {
        row[field.column] = null;
      } else if (
        typeof amount === "number" && Number.isFinite(amount) && amount >= field.min && amount <= field.max
        && (!field.whole || Number.isInteger(amount))
      ) {
        row[field.column] = amount;
      } else {
        throw new StudyError(400, "invalid_days");
      }
    }
    return row;
  });
}

async function participant(request: Request, env: Env, mustBeSharing = false): Promise<string> {
  const row = await env.WEIGHT_STUDY_DB
    .prepare("SELECT participant_id, sharing FROM study_participants WHERE token_hash = ?")
    .bind(await sha256(readToken(request)))
    .first<{ participant_id: string; sharing: number }>();
  if (!row) throw new StudyError(401, "unauthorized");
  if (mustBeSharing && row.sharing !== 1) throw new StudyError(409, "not_sharing");
  return row.participant_id;
}

function readToken(request: Request): string {
  const token = request.headers.get("Authorization")?.replace(/^Bearer /, "") ?? "";
  if (!TOKEN_PATTERN.test(token)) throw new StudyError(401, "unauthorized");
  return token;
}

async function readBody(request: Request): Promise<unknown> {
  if (request.headers.get("Content-Type")?.split(";", 1)[0]?.trim().toLowerCase() !== "application/json") {
    throw new StudyError(415, "invalid_content_type");
  }
  if (Number(request.headers.get("Content-Length")) > MAX_BODY_BYTES) throw new StudyError(413, "too_large");
  const text = await request.text();
  if (text.length > MAX_BODY_BYTES) throw new StudyError(413, "too_large");
  try {
    return JSON.parse(text) as unknown;
  } catch {
    throw new StudyError(400, "invalid_json");
  }
}

function record(value: unknown, allowed: string[]): Record<string, unknown> {
  if (typeof value !== "object" || value === null || Array.isArray(value)) throw new StudyError(400, "invalid_request");
  if (Object.keys(value).some((key) => !allowed.includes(key))) throw new StudyError(400, "unknown_field");
  return value as Record<string, unknown>;
}

const period = (now: Date): number => Math.floor(now.getTime() / 86_400_000 / 28);

async function sha256(value: string): Promise<string> {
  const digest = await crypto.subtle.digest("SHA-256", new TextEncoder().encode(value));
  return [...new Uint8Array(digest)].map((byte) => byte.toString(16).padStart(2, "0")).join("");
}

function base64Url(bytes: Uint8Array): string {
  return btoa(String.fromCharCode(...bytes)).replace(/\+/g, "-").replace(/\//g, "_").replace(/=+$/, "");
}

function reply(body: unknown, status = 200, cache = "no-store"): Response {
  return Response.json(body, { status, headers: { "Cache-Control": cache, "X-Content-Type-Options": "nosniff" } });
}
