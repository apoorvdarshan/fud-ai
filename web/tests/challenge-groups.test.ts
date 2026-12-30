import { readFileSync } from "node:fs";
import { DatabaseSync } from "node:sqlite";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";

import { cleanupChallengeData, snapshotChallengeRanks } from "../challenge-api";
import { createGroupCode } from "../challenge-groups";
import { ChallengeValidationError, GROUP_CODE_ALPHABET, parseGroupCode, parseGroupName } from "../challenge-validation";
import { ChallengeServer, GROUPS_MIGRATION, OLD_MIGRATIONS, migrate, type Person } from "./challenge-sqlite";

interface Group {
  groupId: string; name: string; code: string; memberCount: number; isOwner: boolean; joinedAt: string; viewerRank: number | null;
}
interface Member { participantId: string; displayName: string; isViewer: boolean; isOwner: boolean; rank: number | null; totalPoints: number }
interface Board { group: Group; weekStart: string; updatedAt: string; members: Member[] }
interface PublicBoard { rankings: { participantId: string; rank: number }[]; totalCount: number; viewer: { rank: number; previousRank?: number | null } | null }

const monday = (date = new Date()) => {
  const day = new Date(date);
  day.setUTCDate(day.getUTCDate() - ((day.getUTCDay() + 6) % 7));
  return day.toISOString().slice(0, 10);
};
const week = monday();
const today = new Date().toISOString().slice(0, 10);

let server: ChallengeServer;
beforeEach(() => { server = new ChallengeServer(); });
afterEach(() => { server.db.close(); vi.restoreAllMocks(); });

async function json<T>(response: Promise<Response>, status = 200): Promise<T> {
  const answer = await response;
  const body = await answer.text();
  expect(answer.status, body).toBe(status);
  return JSON.parse(body) as T;
}
const fails = async (response: Promise<Response>, status: number, code: string) =>
  expect(await json(response, status)).toMatchObject({ error: { code } });

const create = async (person: Person, name = "Family") =>
  (await json<{ group: Group }>(server.request(person, "POST", "groups", { name }), 201)).group;
const join = (person: Person, code: string) => server.request(person, "POST", "groups/join", { code });
const groupsOf = async (person: Person) => (await json<{ groups: Group[] }>(server.request(person, "GET", "groups"))).groups;
const boardOf = (person: Person, group: Group, start = week) =>
  json<Board>(server.request(person, "GET", `groups/${group.groupId}/leaderboard?weekStart=${start}`));
const logDays = (person: Person, days: number, points = true, start = week) =>
  json(server.request(person, "PUT", "weekly-score", {
    weekStart: start, overallPoints: days, activityDays: 0, nutritionDays: 0, consistencyDays: days, hydrationDays: 0, activityKcal: 0,
    ...(points && { points: { activity: 0, nutrition: 10 * days, consistency: 20 * days, hydration: 0 } }),
  }));
const people = (count: number) =>
  Promise.all(Array.from({ length: count }, (_, index) => server.join(`Person ${String(index).padStart(2, "0")}`)));

describe("group names and codes", () => {
  it("accepts names people give their groups", () => {
    for (const name of ["F", "Mum & Dad 💪", "👨‍👩‍👧 Family", "Büro-Team #2", "Support group", "گروه‌ما", "家族", "x".repeat(40)]) {
      expect(parseGroupName({ name }), name).toBe(name);
    }
    expect(parseGroupName({ name: "  The \n Smiths " })).toBe("The Smiths");
  });

  it("refuses empty, long, hidden, linked and unsafe names", () => {
    for (const name of ["", "   ", "x".repeat(41), "a\u0000b", "a\u202Eb", "\u200D", "\u3164", "see www.example.com", "me@example.com",
      "Fud AI", "fuck", "white power", 5, null, undefined]) {
      expect(() => parseGroupName({ name }), JSON.stringify(name)).toThrow(ChallengeValidationError);
    }
    expect(() => parseGroupName({ name: "Ok", extra: 1 })).toThrow(ChallengeValidationError);
  });

  it("reads a code however it is typed", () => {
    for (const code of ["ABCDEFGHJK", "abcde-fghjk", " ABCDE FGHJK\n", "ABCDE–FGHJK"]) expect(parseGroupCode({ code })).toBe("ABCDEFGHJK");
    for (const code of ["", "ABCDEFGHJ", "ABCDEFGHJKM", "ABCDEFGHJ0", "ABCDEFGHJI", "' OR 1=1 --"]) expect(parseGroupCode({ code })).toBeNull();
    expect(() => parseGroupCode({ code: 1 })).toThrow(ChallengeValidationError);
  });

  it("makes codes from the whole alphabet", () => {
    const codes = Array.from({ length: 500 }, createGroupCode);
    expect(codes.every((code) => parseGroupCode({ code }) === code)).toBe(true);
    expect(new Set(codes).size).toBe(500);
    expect(new Set(codes.join("")).size).toBe(GROUP_CODE_ALPHABET.length);
  });
});

describe("groups", () => {
  it("creates, previews, joins and lists a group", async () => {
    const [asha, ben] = await people(2) as [Person, Person];
    const group = await create(asha);
    expect(group).toEqual({
      groupId: expect.stringMatching(/^[0-9a-f-]{36}$/), name: "Family", code: expect.stringMatching(/^[A-Z2-9]{10}$/),
      memberCount: 1, isOwner: true, joinedAt: expect.stringMatching(/Z$/), viewerRank: null,
    });
    const preview = () => json(server.request(ben, "POST", "groups/preview", { code: `${group.code.slice(0, 5)}-${group.code.slice(5).toLowerCase()}` }));
    expect(await preview()).toEqual({ name: "Family", memberCount: 1, alreadyMember: false });

    const first = await json<{ group: Group }>(join(ben, group.code));
    expect(first.group).toMatchObject({ groupId: group.groupId, memberCount: 2, isOwner: false });
    expect(await json(join(ben, group.code))).toEqual(first);
    expect(await preview()).toEqual({ name: "Family", memberCount: 2, alreadyMember: true });

    const second = await create(ben, "Gym");
    expect((await groupsOf(ben)).map(({ groupId, isOwner }) => [groupId, isOwner])).toEqual([[group.groupId, false], [second.groupId, true]]);
    expect(await groupsOf(asha)).toHaveLength(1);
  });

  it("ranks members inside the group, with everyone listed", async () => {
    const [zoe, ben, asha, dev, outsider] = await people(5) as [Person, Person, Person, Person, Person];
    for (const [person, displayName] of [[zoe, "Zoe"], [ben, "Ben"], [asha, "Asha"], [dev, "Dev"]] as const) {
      await json(server.request(person, "PATCH", "profile", { displayName }));
    }
    const group = await create(zoe);
    for (const person of [ben, asha, dev]) await json(join(person, group.code));
    await logDays(outsider, 7);
    await logDays(ben, 3);
    await logDays(dev, 5, false); // An app that only sends day counts: 5 × 20.

    const board = await boardOf(ben, group);
    expect(board).toMatchObject({ weekStart: week, group: { viewerRank: 2, memberCount: 4, isOwner: false } });
    expect(board.members.map((member) => [member.displayName, member.rank, member.totalPoints])).toEqual([
      ["Dev", 1, 100], ["Ben", 2, 90], ["Asha", null, 0], ["Zoe", null, 0],
    ]);
    expect(board.members[1]).toEqual({
      participantId: ben.id, displayName: "Ben", isViewer: true, isOwner: false, rank: 2, totalPoints: 90,
      points: { activity: 0, nutrition: 30, consistency: 60, hydration: 0 },
      days: { activity: 0, nutrition: 0, consistency: 3, hydration: 0 },
    });
    expect(board.members.filter((member) => member.isOwner).map((member) => member.displayName)).toEqual(["Zoe"]);
    expect((await groupsOf(dev))[0]).toMatchObject({ viewerRank: 1 });
    expect((await groupsOf(zoe))[0]).toMatchObject({ viewerRank: null });
  });

  it("breaks ties like the public leaderboard", async () => {
    const crowd = await people(4);
    const group = await create(crowd[0]!);
    for (const person of crowd.slice(1)) await json(join(person, group.code));
    for (const person of [crowd[2]!, crowd[0]!, crowd[3]!, crowd[1]!]) await logDays(person, 2);
    const open = await json<PublicBoard>(server.request(crowd[0]!, "GET", `leaderboard?category=overall&weekStart=${week}&scoring=points`));
    expect((await boardOf(crowd[0]!, group)).members.map(({ participantId, rank }) => ({ participantId, rank })))
      .toEqual(open.rankings.map(({ participantId, rank }) => ({ participantId, rank })));
  });

  it("shows last week on request and checks the week like the public leaderboard", async () => {
    const [asha] = await people(1) as [Person];
    const group = await create(asha);
    const last = monday(new Date(Date.now() - 7 * 86_400_000));
    await logDays(asha, 4, true, last);
    expect(await boardOf(asha, group, last)).toMatchObject({ weekStart: last, group: { viewerRank: null }, members: [{ rank: 1, totalPoints: 120 }] });
    const path = `groups/${group.groupId}/leaderboard`;
    for (const query of ["", "?weekStart=2020-01-06", `?weekStart=${week}&weekStart=${week}`, `?weekStart=${week}&x=1`, "?weekStart=nope"]) {
      await fails(server.request(asha, "GET", path + query), 400, "validation_error");
    }
  });

  it("keeps the group and its changes to members and the owner", async () => {
    const [owner, member, outsider] = await people(3) as [Person, Person, Person];
    const group = await create(owner);
    await json(join(member, group.code));
    const path = `groups/${group.groupId}`;
    for (const [method, action, body] of [["PATCH", "", { name: "New" }], ["DELETE", ""], ["POST", "/code"], ["DELETE", `/members/${owner.id}`]] as const) {
      await fails(server.request(member, method, path + action, body), 403, "not_group_owner");
      await fails(server.request(outsider, method, path + action, body), 404, "group_not_found");
      await fails(server.request(owner, method, `groups/${crypto.randomUUID()}${action}`, body), 404, "group_not_found");
    }
    await fails(server.request(outsider, "GET", `${path}/leaderboard?weekStart=${week}`), 404, "group_not_found");
    await fails(server.request(owner, "DELETE", `${path}/members/${outsider.id}`), 404, "member_not_found");
    await fails(server.request(outsider, "DELETE", `${path}/members/${outsider.id}`), 404, "group_not_found");
    await fails(server.request(null, "GET", "groups"), 401, "unauthorized");
    await fails(server.request(owner, "PUT", "groups"), 405, "method_not_allowed");
    await fails(server.request(owner, "GET", "groups/join"), 405, "method_not_allowed");
    await fails(server.request(owner, "GET", `${path}/other`), 404, "not_found");
    expect((await groupsOf(owner))[0]).toMatchObject({ name: "Family", code: group.code, memberCount: 2 });
  });

  it("renames, replaces the code, removes a member and deletes", async () => {
    const [owner, member, late] = await people(3) as [Person, Person, Person];
    const group = await create(owner);
    await json(join(member, group.code));
    const path = `groups/${group.groupId.toUpperCase()}`; // iPhones write ids in capitals.
    expect(await json(server.request(owner, "PATCH", path, { name: " Home " }))).toMatchObject({ group: { name: "Home", memberCount: 2 } });
    await fails(server.request(owner, "PATCH", path, { name: "" }), 400, "validation_error");

    const { group: renewed } = await json<{ group: Group }>(server.request(owner, "POST", `${path}/code`));
    expect(renewed.code).not.toBe(group.code);
    await fails(join(late, group.code), 404, "invalid_code");
    await fails(server.request(late, "POST", "groups/preview", { code: group.code }), 404, "invalid_code");
    await json(join(late, renewed.code));

    const removed = await server.request(owner, "DELETE", `${path}/members/${member.id.toUpperCase()}`);
    expect([removed.status, await removed.text(), removed.headers.get("Cache-Control")]).toEqual([204, "", "no-store"]);
    expect(await groupsOf(member)).toEqual([]);
    expect((await server.request(owner, "DELETE", path)).status).toBe(204);
    expect(await groupsOf(late)).toEqual([]);
    expect([server.count("challenge_groups"), server.count("challenge_group_members")]).toEqual([0, 0]);
  });

  it("hands the group to whoever joined first, and goes with its last member", async () => {
    const [owner, second, third] = await people(3) as [Person, Person, Person];
    const group = await create(owner);
    await json(join(second, group.code));
    await json(join(third, group.code));
    const leave = (person: Person) => server.request(person, "DELETE", `groups/${group.groupId}/members/${person.id}`);

    expect((await leave(owner)).status).toBe(204);
    expect((await groupsOf(second))[0]).toMatchObject({ isOwner: true, memberCount: 2 });
    expect((await json<{ group: Group }>(join(owner, group.code))).group.isOwner).toBe(false);

    expect((await server.request(second, "DELETE", "profile")).status).toBe(200);
    expect((await boardOf(third, group)).members.find((member) => member.isOwner)?.participantId).toBe(third.id);

    expect((await leave(third)).status).toBe(204);
    expect((await leave(owner)).status).toBe(204);
    expect(server.count("challenge_groups")).toBe(0);
    await fails(join(third, group.code), 404, "invalid_code");
  });

  it("deletes only the groups nobody else is in with a profile", async () => {
    const [owner, member] = await people(2) as [Person, Person];
    const shared = await create(owner, "Shared");
    await create(owner, "Alone");
    await json(join(member, shared.code));
    for (let attempt = 0; attempt < 2; attempt += 1) expect((await server.request(owner, "DELETE", "profile")).status).toBe(200);
    expect(server.count("challenge_groups")).toBe(1);
    expect(await groupsOf(member)).toMatchObject([{ name: "Shared", isOwner: true, memberCount: 1 }]);
  });

  it("does the same for inactive profiles, and counts using groups as activity", async () => {
    const [gone, active] = await people(2) as [Person, Person];
    const shared = await create(gone, "Shared");
    await create(gone, "Alone");
    await json(join(active, shared.code));
    server.db.prepare("UPDATE challenge_participants SET last_active_at = '2020-01-01T00:00:00.000Z'").run();
    await groupsOf(active);
    await cleanupChallengeData(server.env.CHALLENGE_DB);
    expect(server.count("challenge_participants")).toBe(1);
    expect(server.count("challenge_groups")).toBe(1);
    expect(await groupsOf(active)).toMatchObject([{ name: "Shared", isOwner: true, memberCount: 1 }]);
  });
});

describe("limits", () => {
  it("stops at 50 members when everyone joins at once", async () => {
    const crowd = await people(56);
    const group = await create(crowd[0]!);
    const answers = await Promise.all(crowd.slice(1).map((person) => join(person, group.code)));
    expect(answers.filter(({ status }) => status === 200)).toHaveLength(49);
    for (const answer of answers.filter(({ status }) => status !== 200)) await fails(Promise.resolve(answer), 409, "group_full");
    expect(server.count("challenge_group_members")).toBe(50);
    // Someone already in a full group still gets the usual answer.
    expect((await join(crowd[0]!, group.code)).status).toBe(200);
  });

  it("stops at 20 groups when one person creates and joins at once", async () => {
    const [host, eager] = await people(2) as [Person, Person];
    const codes = await Promise.all(Array.from({ length: 15 }, async (_, index) => (await create(host, `Host ${index}`)).code));
    const answers = await Promise.all([
      ...codes.map((code) => join(eager, code)),
      ...Array.from({ length: 15 }, () => server.request(eager, "POST", "groups", { name: "Mine" })),
    ]);
    expect(answers.filter(({ ok }) => ok)).toHaveLength(20);
    for (const answer of answers.filter(({ ok }) => !ok)) await fails(Promise.resolve(answer), 409, "too_many_groups");
    expect(await groupsOf(eager)).toHaveLength(20);
    expect(server.count("challenge_groups", "NOT EXISTS (SELECT 1 FROM challenge_group_members m WHERE m.group_id = challenge_groups.group_id)")).toBe(0);
  });

  it("joins once when the same request arrives several times", async () => {
    const [owner, member] = await people(2) as [Person, Person];
    const group = await create(owner);
    const answers = await Promise.all(Array.from({ length: 5 }, async () => (await join(member, group.code)).json()));
    for (const answer of answers) expect(answer).toEqual(answers[0]);
    expect(server.count("challenge_group_members")).toBe(2);
  });

  it("tries another code when one is taken", async () => {
    const [asha] = await people(1) as [Person];
    const real = crypto.getRandomValues.bind(crypto);
    const same = (times: number) => {
      let left = times;
      vi.spyOn(crypto, "getRandomValues").mockImplementation((array) =>
        left-- > 0 ? (array as unknown as Uint8Array).fill(0) as unknown as typeof array : real(array as never));
    };
    same(1);
    expect((await create(asha, "First")).code).toBe("AAAAAAAAAA");
    same(2);
    const second = await create(asha, "Second");
    expect(second.code).not.toBe("AAAAAAAAAA");
    same(2);
    const { group } = await json<{ group: Group }>(server.request(asha, "POST", `groups/${second.groupId}/code`));
    expect(["AAAAAAAAAA", second.code]).not.toContain(group.code);
    expect(server.count("challenge_groups")).toBe(2);
  });

  it("limits code requests per person more tightly than reads", async () => {
    const [asha, ben] = await people(2) as [Person, Person];
    const group = await create(asha);
    server.limited.length = 0;
    await groupsOf(asha);
    expect(server.limited).toEqual([]);
    await join(asha, group.code);
    await join(ben, group.code);
    expect(new Set(server.limited).size).toBe(2);
    expect(server.limited.every((key) => /^group:[0-9a-f]{64}$/.test(key))).toBe(true);
    server.strictLimitReached = true;
    await fails(join(ben, group.code), 429, "rate_limited");
    await fails(server.request(ben, "POST", "groups/preview", { code: group.code }), 429, "rate_limited");
    expect(await groupsOf(ben)).toHaveLength(1);
  });

  it("logs no code, name, id or token when something breaks", async () => {
    const [asha] = await people(1) as [Person];
    const group = await create(asha, "Secret name");
    const log = vi.spyOn(console, "error").mockImplementation(() => {});
    server.db.exec("DROP TABLE challenge_weekly_scores");
    await fails(server.request(asha, "PATCH", `groups/${group.groupId}`, { name: "Secret name" }), 500, "internal_error");
    await fails(join(asha, group.code), 500, "internal_error");
    const lines = log.mock.calls.flat().join("\n");
    expect(lines).toContain("challenge_api_error");
    for (const secret of [group.code, group.groupId, asha.token, asha.id, "Secret"]) expect(lines).not.toContain(secret);
  });
});

describe("the public leaderboard as a choice", () => {
  const board = (person: Person, query: string) => json<PublicBoard>(server.request(person, "GET", `leaderboard?${query}`));

  it("is in every profile answer, on unless someone says no", async () => {
    const open = await server.join("Open");
    const hidden = await server.join("Hidden", { publicLeaderboard: false });
    expect([open.profile.publicLeaderboard, hidden.profile.publicLeaderboard]).toEqual([true, false]);
    const patch = async (person: Person, body: unknown) =>
      (await json<{ profile: { publicLeaderboard: boolean } }>(server.request(person, "PATCH", "profile", body))).profile;
    expect(await patch(hidden, { displayName: "Still hidden" })).toMatchObject({ displayName: "Still hidden", publicLeaderboard: false });
    expect(await patch(hidden, { publicLeaderboard: true })).toMatchObject({ displayName: "Still hidden", publicLeaderboard: true });
    expect(await patch(hidden, { publicLeaderboard: false })).toMatchObject({ publicLeaderboard: false });
    for (const publicLeaderboard of [null, 1, "false"]) {
      await fails(server.request(open, "PATCH", "profile", { publicLeaderboard }), 400, "validation_error");
    }
  });

  it("leaves someone out of every public ranking and count, but not out of groups", async () => {
    const [first, hidden, last] = await people(3) as [Person, Person, Person];
    await logDays(first, 5); await logDays(hidden, 6); await logDays(last, 1);
    const month = `${today.slice(0, 7)}-01`;
    for (const person of [first, hidden, last]) {
      for (const [period, periodStart] of [["daily", today], ["monthly", month]]) {
        await json(server.request(person, "PUT", "period-score", {
          period, periodStart, acceptedRules: true, activityDays: 0, nutritionDays: 0, consistencyDays: 1, hydrationDays: 0, balancedDays: 0, longestStreak: 0,
        }));
      }
    }
    const group = await create(first);
    await json(join(hidden, group.code));
    await json(server.request(hidden, "PATCH", "profile", { publicLeaderboard: false }));

    const boards = ["overall", "activity", "nutrition", "consistency", "hydration"].flatMap((category) => [
      `category=${category}&weekStart=${week}`,
      `category=${category}&weekStart=${week}&scoring=points`,
      `category=${category}&period=daily&periodStart=${today}`,
      `category=${category}&period=monthly&periodStart=${month}`,
    ]);
    for (const query of boards) {
      const expected = /scoring=points/.test(query) && /activity|hydration/.test(query) ? 0 : 2;
      for (const extra of ["", "&limit=1", "&offset=100"]) {
        const mine = await board(hidden, query + extra);
        expect(mine.viewer, query).toBeNull();
        expect(mine.totalCount, query + extra).toBe(expected);
        expect(mine.rankings.map(({ participantId }) => participantId), query).not.toContain(hidden.id);
      }
      expect((await board(last, query)).viewer?.rank ?? 2, query).toBe(2);
    }
    expect(await board(hidden, `category=overall&weekStart=${week}&scoring=points`)).toMatchObject({ ahead: null, behind: null });
    expect((await boardOf(first, group)).members[0]).toMatchObject({ participantId: hidden.id, rank: 1 });
  });

  it("leaves them out of yesterday's places, before and after the switch", async () => {
    const [first, hidden, last] = await people(3) as [Person, Person, Person];
    await logDays(first, 1); await logDays(hidden, 6); await logDays(last, 5);
    const midnight = new Date(`${today}T00:17:00Z`);
    const previous = async (person: Person) =>
      (await board(person, `category=overall&weekStart=${week}&scoring=points`)).viewer?.previousRank;
    await snapshotChallengeRanks(server.env.CHALLENGE_DB, midnight);
    expect([await previous(first), await previous(hidden)]).toEqual([3, 1]);
    await json(server.request(hidden, "PATCH", "profile", { publicLeaderboard: false }));
    await snapshotChallengeRanks(server.env.CHALLENGE_DB, midnight);
    expect([await previous(first), await previous(last)]).toEqual([2, 1]);
    await json(server.request(hidden, "PATCH", "profile", { publicLeaderboard: true }));
    expect(await previous(hidden)).toBeNull();
  });
});

describe("the migration", () => {
  it("keeps existing people public and works with the Worker from before it", () => {
    const db = new DatabaseSync(":memory:");
    migrate(db, OLD_MIGRATIONS);
    // Word for word what the old Worker sends.
    const signUp = (id: string) => db.prepare(`INSERT INTO challenge_participants (
        participant_id, token_hash, display_name, social_platform, social_handle,
        rules_accepted_at, rules_version, eligibility_accepted_at, eligibility_version,
        created_at, updated_at, last_active_at
      ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)`).run(id, id.repeat(64), "Some name", null, null, "t", "v", "t", "v", "t", "t", "t");
    signUp("a");
    migrate(db, [GROUPS_MIGRATION]);
    signUp("b");
    signUp("c");
    expect(db.prepare("SELECT participant_id FROM challenge_participants WHERE public_leaderboard = 1").all()).toHaveLength(3);

    db.exec(`INSERT INTO challenge_groups VALUES ('g', 'Family', 'ABCDEFGHJK', 't', 't');
      INSERT INTO challenge_group_members (group_id, participant_id, joined_at) VALUES ('g', 'b', 't'), ('g', 'c', 't')`);
    db.prepare("DELETE FROM challenge_participants WHERE token_hash = ?").run("b".repeat(64));
    expect(db.prepare("SELECT participant_id FROM challenge_group_members").all()).toEqual([{ participant_id: "c" }]);
    db.close();
  });

  it("finds memberships with an index", () => {
    const plan = (sql: string) => server.db.prepare(`EXPLAIN QUERY PLAN ${sql}`).all().map((row) => String(row.detail)).join("\n");
    expect(plan("SELECT 1 FROM challenge_group_members WHERE participant_id = 'a'")).toContain("USING COVERING INDEX challenge_group_members_participant_idx");
    expect(plan("SELECT 1 FROM challenge_group_members WHERE group_id = 'g'")).toContain("USING COVERING INDEX");
    expect(plan("SELECT 1 FROM challenge_groups WHERE code = 'x'")).toContain("USING COVERING INDEX");
  });
});

it("opens invite links in the iPhone app", () => {
  const site = JSON.parse(readFileSync(".well-known/apple-app-site-association", "utf8")) as { applinks: { details: { paths: string[] }[] } };
  expect(site.applinks.details[0]?.paths).toEqual(["/add-meal", "/add-meal*", "/join-challenge", "/join-challenge/"]);
});
