import { readFileSync } from "node:fs";
import { DatabaseSync } from "node:sqlite";
import { afterEach, beforeEach, describe, expect, it } from "vitest";

import { handleChallengeRequest, snapshotChallengeRanks } from "../challenge-api";
import { parseLeaderboardQuery, parseWeeklyScoreInput } from "../challenge-validation";

type SQLValue = string | number;
interface Row {
  rank: number; participantId: string; score: number; totalPoints: number; previousRank: number | null;
  points: Record<string, number>;
}
interface Board { rankings: Row[]; totalCount: number; viewer: Row | null; ahead: Row | null; behind: Row | null; scoring?: string }

const monday = new Date();
monday.setUTCDate(monday.getUTCDate() - ((monday.getUTCDay() + 6) % 7));
const week = monday.toISOString().slice(0, 10);

function body(days: { activity?: number; nutrition?: number; consistency?: number; hydration?: number }, points?: unknown) {
  const { activity = 0, nutrition = 0, consistency = 0, hydration = 0 } = days;
  return {
    weekStart: week, overallPoints: activity + nutrition + consistency + hydration, activityDays: activity,
    nutritionDays: nutrition, consistencyDays: consistency, hydrationDays: hydration, activityKcal: 0,
    ...(points !== undefined && { points }),
  };
}

describe("shared examples", () => {
  const { days } = JSON.parse(readFileSync("../shared/challenge/examples.json", "utf8")) as {
    days: { name: string; total: number; workout: boolean; foodsLogged: number;
      points: { activity: number; nutrition: number; consistency: number; hydration: number } }[];
  };

  it("are all scores the server accepts", () => {
    for (const day of days) {
      const input = parseWeeklyScoreInput(
        body({ activity: Number(day.workout), consistency: Number(day.foodsLogged > 0) }, day.points),
      );
      expect(Object.values(input.points ?? {}).reduce((sum, value) => sum + value, 0), day.name).toBe(day.total);
      expect(day.total).toBeLessThanOrEqual(100);
    }
  });
});

describe("points in a weekly score", () => {
  it("must agree with the days they come from", () => {
    const days = { activity: 2, consistency: 3 };
    const points = { activity: 50, nutrition: 90, consistency: 60, hydration: 12 };
    expect(parseWeeklyScoreInput(body(days, points)).points).toEqual(points);
    expect(parseWeeklyScoreInput(body(days)).points).toBeUndefined();
    for (const wrong of [
      { ...points, activity: 75 }, { ...points, consistency: 40 }, { ...points, nutrition: 121 }, { ...points, hydration: 106 },
      { ...points, hydration: 1.5 }, { ...points, extra: 1 }, { activity: 50 }, null, [],
    ]) {
      expect(() => parseWeeklyScoreInput(body(days, wrong)), JSON.stringify(wrong)).toThrow();
    }
  });

  it("can only be asked for on the weekly board", () => {
    const query = (extra: string) => parseLeaderboardQuery(new URL(`https://fud-ai.app/x?category=overall&${extra}`));
    expect(query(`weekStart=${week}`).scoring).toBe("days");
    expect(query(`weekStart=${week}&scoring=points`).scoring).toBe("points");
    expect(() => query(`weekStart=${week}&scoring=other`)).toThrow();
    expect(() => query(`period=daily&periodStart=${new Date().toISOString().slice(0, 10)}&scoring=points`)).toThrow();
  });
});

describe("points leaderboard", () => {
  let db: DatabaseSync;
  let viewerId: string;
  let env: Env;

  beforeEach(() => {
    db = new DatabaseSync(":memory:");
    for (const file of ["0001_weekly_challenge", "0007_challenge_periods", "0009_challenge_points", "0011_challenge_groups"]) {
      db.exec(readFileSync(`migrations/${file}.sql`, "utf8"));
    }
    const insert = db.prepare("INSERT INTO challenge_participants VALUES (?, ?, ?, NULL, NULL, 'x', 't', 'x', 't', 'x', 'x', 'x', 1)");
    for (const [index, name] of ["ada", "ben", "cleo", "dev", "eve", "idle"].entries()) {
      insert.run(name, String(index).padStart(64, "0"), `Name ${name}`);
    }
    const prepare = (sql: string) => ({
      bind: (...bindings: SQLValue[]) => ({
        first: async () => ({ participant_id: viewerId, public_leaderboard: 1 }),
        run: async () => db.prepare(sql).run(...bindings),
        all: () => {
          if (/^\s*(WITH|SELECT)/i.test(sql)) return { results: db.prepare(sql).all(...bindings) };
          db.prepare(sql).run(...bindings);
          return { results: [] };
        },
      }),
    });
    const session = { prepare, batch: async (queries: { all: () => unknown }[]) => queries.map((query) => query.all()) };
    const limiter = { limit: async () => ({ success: true }) };
    env = {
      CHALLENGE_DB: { ...session, withSession: () => session },
      CHALLENGE_API_RATE_LIMITER: limiter, CHALLENGE_CREATE_RATE_LIMITER: limiter,
    } as unknown as Env;
  });
  afterEach(() => db.close());

  async function request(as: string, path: string, method = "GET", json?: unknown): Promise<Response> {
    viewerId = as;
    return handleChallengeRequest(new Request(`https://fud-ai.app/api/challenge/v1/${path}`, {
      method, headers: { Authorization: `Bearer ${"a".repeat(43)}`, "Content-Type": "application/json" },
      ...(json !== undefined && { body: JSON.stringify(json) }),
    }), env);
  }
  const put = async (as: string, json: unknown) => expect((await request(as, "weekly-score", "PUT", json)).status).toBe(200);
  const board = async (as: string, category = "overall", extra = "") =>
    (await request(as, `leaderboard?category=${category}&weekStart=${week}&limit=20&scoring=points${extra}`)).json() as Promise<Board>;

  async function fill() {
    await put("ada", body({ activity: 1, consistency: 5 }, { activity: 25, nutrition: 160, consistency: 100, hydration: 0 }));
    await put("ben", body({ nutrition: 4, consistency: 5 })); // older app: 4 × 28 + 5 × 20 = 212
    await put("cleo", body({ consistency: 6, hydration: 1 }, { activity: 0, nutrition: 100, consistency: 120, hydration: 30 }));
    await put("dev", body({}, { activity: 0, nutrition: 0, consistency: 0, hydration: 0 }));
  }

  it("ranks by points, counts day counts from older apps, and leaves out people without points", async () => {
    await fill();
    const data = await board("cleo");
    expect(data.rankings.map((row) => [row.rank, row.participantId, row.score])).toEqual([
      [1, "ada", 285], [2, "cleo", 250], [3, "ben", 212],
    ]);
    expect(data).toMatchObject({
      scoring: "points", totalCount: 3, viewer: { rank: 2, totalPoints: 250, points: { hydration: 30 } },
      ahead: { participantId: "ada" }, behind: { participantId: "ben" },
    });
  });

  it("gives no place to someone without points, and finds the neighbours off the page", async () => {
    await fill();
    expect(await board("dev")).toMatchObject({ totalCount: 3, viewer: null, ahead: null, behind: null });
    expect(await board("ben", "overall", "&offset=20")).toMatchObject({
      rankings: [], totalCount: 3, viewer: { rank: 3 }, ahead: { rank: 2 }, behind: null,
    });
  });

  it("ranks a category by its own points and lists only people who have some", async () => {
    await fill();
    const water = await board("ada", "hydration");
    expect(water.rankings.map((row) => [row.participantId, row.score])).toEqual([["cleo", 30]]);
    expect(water.viewer).toBeNull();
  });

  it("breaks ties by days logged, then by who got there first", async () => {
    await put("ada", body({ consistency: 2, activity: 2 }, { activity: 50, nutrition: 0, consistency: 40, hydration: 0 }));
    await put("ben", body({ consistency: 3 }, { activity: 0, nutrition: 30, consistency: 60, hydration: 0 }));
    await put("cleo", body({ consistency: 3 }, { activity: 0, nutrition: 30, consistency: 60, hydration: 0 }));
    db.prepare("UPDATE challenge_weekly_scores SET points_updated_at = '2020-01-01' WHERE participant_id = 'cleo'").run();
    const order = async () => (await board("ada")).rankings.map((row) => row.participantId);
    expect(await order()).toEqual(["cleo", "ben", "ada"]);
    // Saving the same points again keeps the time they were reached.
    await put("cleo", body({ consistency: 3 }, { activity: 0, nutrition: 30, consistency: 60, hydration: 0 }));
    expect(await order()).toEqual(["cleo", "ben", "ada"]);
  });

  it("goes back to day counts when an older app writes the week again", async () => {
    await fill();
    await put("ada", body({ consistency: 1 }));
    expect((await board("ada")).viewer).toMatchObject({ rank: 3, totalPoints: 20 });
  });

  it("remembers yesterday's places once a day", async () => {
    await fill();
    const midnight = new Date(`${new Date().toISOString().slice(0, 10)}T00:17:00Z`);
    await snapshotChallengeRanks(env.CHALLENGE_DB, new Date(midnight.getTime() + 5 * 3_600_000));
    expect((await board("ben")).viewer?.previousRank).toBeNull();
    await snapshotChallengeRanks(env.CHALLENGE_DB, midnight);
    await put("ben", body({ consistency: 7, nutrition: 7 }));
    expect((await board("ben")).viewer).toMatchObject({ rank: 1, previousRank: 3 });
    expect((await board("ben", "nutrition")).viewer).toMatchObject({ previousRank: null });
  });

  it("leaves the board older apps read as it was", async () => {
    await fill();
    const old = await (await request("ada", `leaderboard?category=overall&weekStart=${week}&limit=20`)).json() as Board;
    expect(old.totalCount).toBe(6);
    expect(old.scoring).toBeUndefined();
    expect(old.rankings[0]).toMatchObject({ participantId: "ben", score: 9 });
    expect(old.rankings[0]).not.toHaveProperty("points");
  });
});
