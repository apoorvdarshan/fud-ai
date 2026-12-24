import { readFileSync } from "node:fs";
import { DatabaseSync } from "node:sqlite";
import { describe, expect, it } from "vitest";

import { handleWeightStudyRequest } from "../weight-study";

type Value = string | number | null;

function setUp(open = true) {
  const db = new DatabaseSync(":memory:");
  db.exec("PRAGMA foreign_keys = ON");
  db.exec(readFileSync("study-migrations/0001_weight_study.sql", "utf8"));
  const prepare = (sql: string) => ({
    bind: (...values: Value[]) => ({
      first: async () => db.prepare(sql).get(...values) ?? null,
      run: async () => db.prepare(sql).run(...values),
    }),
  });
  const env = {
    WEIGHT_STUDY_OPEN: String(open),
    WEIGHT_STUDY_RATE_LIMITER: { limit: async () => ({ success: true }) },
    WEIGHT_STUDY_DB: {
      prepare,
      batch: async (statements: Array<{ run(): Promise<unknown> }>) => {
        for (const statement of statements) await statement.run();
      },
    },
  } as unknown as Env;
  const call = async (method: string, path: string, body?: unknown, token?: string, now = new Date("2026-12-24T10:00:00Z")) => {
    const headers: Record<string, string> = {};
    if (body !== undefined) headers["Content-Type"] = "application/json";
    if (token) headers.Authorization = `Bearer ${token}`;
    const response = await handleWeightStudyRequest(
      new Request(`https://fud-ai.app/api/study/v1${path}`, { method, headers, ...(body === undefined ? {} : { body: JSON.stringify(body) }) }),
      env, now,
    );
    return { status: response.status, body: (await response.json()) as any };
  };
  return { db, env, call };
}

const JOIN = {
  consentVersion: 1, isAdult: true, agreed: true, includesPast: true,
  ageRange: "25-34", sex: "male", heightCm: 175, activity: "moderate",
};

describe("weight study", () => {
  it("collects nothing while it is closed", async () => {
    const { db, call } = setUp(false);
    expect((await call("GET", "/status")).body).toEqual({ open: false, people: 0 });
    expect((await call("POST", "/participants", JOIN)).body.error.code).toBe("closed");
    expect(db.prepare("SELECT * FROM study_participants").all()).toEqual([]);
  });

  it("needs an adult who agreed", async () => {
    const { call } = setUp();
    for (const change of [{ isAdult: false }, { agreed: false }]) {
      expect((await call("POST", "/participants", { ...JOIN, ...change })).status).toBe(400);
    }
    expect((await call("POST", "/participants", { ...JOIN, consentVersion: 2 })).body.error.code).toBe("consent_outdated");
  });

  it("keeps missing values missing, and a day sent again replaces the old one", async () => {
    const { db, call } = setUp();
    const { token } = (await call("POST", "/participants", JOIN)).body;
    expect((await call("PUT", "/days", { days: [{ day: 0, weightKg: 80.2, calories: 2000 }, { day: 1 }] }, token)).body).toEqual({ saved: 2 });
    await call("PUT", "/days", { days: [{ day: 0, weightKg: 80.2, calories: 2100 }] }, token);
    const rows = db.prepare("SELECT day, weight_kg, calories, sodium_mg FROM study_days ORDER BY day").all();
    expect(rows.map((row) => ({ ...row }))).toEqual([
      { day: 0, weight_kg: 80.2, calories: 2100, sodium_mg: null },
      { day: 1, weight_kg: null, calories: null, sodium_mg: null },
    ]);
  });

  it("refuses anything it did not ask for", async () => {
    const { call } = setUp();
    const { token } = (await call("POST", "/participants", JOIN)).body;
    for (const day of [{ day: 0, name: "Pizza" }, { day: 0, weightKg: 5 }, { day: -1 }, { day: 0, calories: 1.5 }]) {
      expect((await call("PUT", "/days", { days: [day] }, token)).status).toBe(400);
    }
    expect((await call("POST", "/participants", { ...JOIN, email: "a@b.c" })).status).toBe(400);
    expect((await call("PUT", "/days", { days: [{ day: 0 }] }, "a".repeat(43))).status).toBe(401);
  });

  it("keeps the days when someone stops, and removes them only when asked", async () => {
    const { db, call } = setUp();
    const { token } = (await call("POST", "/participants", JOIN)).body;
    await call("PUT", "/days", { days: [{ day: 0, calories: 2000 }] }, token);
    expect((await call("GET", "/status")).body.people).toBe(1);

    await call("PATCH", "/participants/me", { sharing: false }, token);
    expect((await call("GET", "/status")).body.people).toBe(0);
    expect((await call("PUT", "/days", { days: [{ day: 1 }] }, token)).body.error.code).toBe("not_sharing");
    expect(db.prepare("SELECT day FROM study_days").all()).toHaveLength(1);

    expect((await call("DELETE", "/participants/me", undefined, token)).body).toEqual({ deleted: true });
    expect((await call("DELETE", "/participants/me", undefined, token)).status).toBe(200);
    expect(db.prepare("SELECT day FROM study_days").all()).toEqual([]);
    expect(db.prepare("SELECT * FROM study_participants").all()).toEqual([]);
  });

  it("stops counting people who went quiet", async () => {
    const { call } = setUp();
    await call("POST", "/participants", JOIN);
    expect((await call("GET", "/status", undefined, undefined, new Date("2027-04-01T00:00:00Z"))).body.people).toBe(0);
  });
});
