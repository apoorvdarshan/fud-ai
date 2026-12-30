import {
  ChallengeApiError,
  POINTS_ORDER,
  TOTAL_POINTS,
  WEEKLY_POINTS_COLUMNS,
  methodNotAllowed,
  startOfUtcWeek,
  type ChallengeDatabase,
  type ParticipantRecord,
} from "./challenge-common";
import {
  GROUP_CODE_ALPHABET,
  GROUP_CODE_LENGTH,
  parseGroupCode,
  parseGroupLeaderboardWeek,
  parseGroupName,
} from "./challenge-validation";

// Private groups; the contract is shared/challenge/GROUPS.md.

export const MAX_GROUP_MEMBERS = 50;
export const MAX_GROUPS_PER_PERSON = 20;
const CODE_ATTEMPTS = 5;

export interface GroupRequest {
  method: string;
  /** The path after `/groups`, without the leading slash. */
  path: string;
  url: URL;
  database: ChallengeDatabase;
  authenticate(): Promise<ParticipantRecord>;
  readBody(): Promise<unknown>;
}

export interface GroupResult {
  status: number;
  /** Missing for 204. */
  body?: Record<string, unknown>;
}

interface GroupRow {
  group_id: string;
  name: string;
  code: string;
  joined_at: string;
  participant_id: string;
  display_name: string;
  member_count: number;
  is_owner: number;
  place: number;
  activity_days: number;
  nutrition_days: number;
  consistency_days: number;
  hydration_days: number;
  activity_points: number;
  nutrition_points: number;
  consistency_points: number;
  hydration_points: number;
  total_points: number;
}

interface GroupState {
  is_owner: number;
  target_is_member: number;
}

export async function handleGroupRequest(request: GroupRequest): Promise<GroupResult> {
  const { method, path } = request;
  if (path === "") {
    if (method === "GET") return listGroups(request);
    if (method === "POST") return createGroup(request);
    throw methodNotAllowed("GET, POST");
  }
  if (path === "preview" || path === "join") {
    if (method !== "POST") throw methodNotAllowed("POST");
    return path === "join" ? joinGroup(request) : previewGroup(request);
  }

  const [id = "", action, memberId, ...rest] = path.split("/");
  const groupId = id.toLowerCase();
  if (action === undefined) {
    if (method === "PATCH") return renameGroup(request, groupId);
    if (method === "DELETE") return deleteGroup(request, groupId);
    throw methodNotAllowed("PATCH, DELETE");
  }
  if (action === "code" && memberId === undefined) {
    if (method !== "POST") throw methodNotAllowed("POST");
    return replaceCode(request, groupId);
  }
  if (action === "leaderboard" && memberId === undefined) {
    if (method !== "GET") throw methodNotAllowed("GET");
    return groupLeaderboard(request, groupId);
  }
  if (action === "members" && memberId !== undefined && rest.length === 0) {
    if (method !== "DELETE") throw methodNotAllowed("DELETE");
    return removeMember(request, groupId, memberId.toLowerCase());
  }
  throw new ChallengeApiError(404, "not_found", "Challenge API route not found.");
}

async function listGroups({ authenticate, database }: GroupRequest): Promise<GroupResult> {
  const { participant_id: viewer } = await authenticate();
  const [result] = await database.batch([
    ownRows(database, viewer),
    markActive(database, viewer),
  ]);
  return { status: 200, body: { groups: (result.results as unknown as GroupRow[]).map(groupResponse) } };
}

async function createGroup({ authenticate, readBody, database }: GroupRequest): Promise<GroupResult> {
  const { participant_id: viewer } = await authenticate();
  const name = parseGroupName(await readBody());
  const groupId = crypto.randomUUID();
  const now = new Date().toISOString();

  for (let attempt = 0; attempt < CODE_ATTEMPTS; attempt += 1) {
    // A batch is one transaction, so the limit holds and no group is left without its owner.
    const [, , mine, count] = await database.batch([
      database.prepare(
        `INSERT INTO challenge_groups (group_id, name, code, created_at, updated_at)
         SELECT ?, ?, ?, ?, ?
         WHERE (SELECT COUNT(*) FROM challenge_group_members WHERE participant_id = ?) < ${MAX_GROUPS_PER_PERSON}
         ON CONFLICT(code) DO NOTHING`,
      ).bind(groupId, name, createGroupCode(), now, now, viewer),
      database.prepare(
        `INSERT INTO challenge_group_members (group_id, participant_id, joined_at)
         SELECT group_id, ?, ? FROM challenge_groups WHERE group_id = ?`,
      ).bind(viewer, now, groupId),
      ownRows(database, viewer, groupId),
      database.prepare("SELECT COUNT(*) AS total FROM challenge_group_members WHERE participant_id = ?").bind(viewer),
      markActive(database, viewer),
    ]);
    const group = mine.results[0] as unknown as GroupRow | undefined;
    if (group) return { status: 201, body: { group: groupResponse(group) } };
    if (Number((count.results[0] as { total: number }).total) >= MAX_GROUPS_PER_PERSON) throw tooManyGroups();
  }
  throw noFreeCode();
}

async function previewGroup({ authenticate, readBody, database }: GroupRequest): Promise<GroupResult> {
  const { participant_id: viewer } = await authenticate();
  const code = requireCode(await readBody());
  const group = await database.prepare(
    `SELECT g.name, COUNT(*) AS member_count, MAX(m.participant_id = ?) AS already_member
     FROM challenge_groups g INNER JOIN challenge_group_members m ON m.group_id = g.group_id
     WHERE g.code = ? GROUP BY g.group_id`,
  ).bind(viewer, code).first<{ name: string; member_count: number; already_member: number }>();
  if (!group) throw invalidCode();
  return {
    status: 200,
    body: { name: group.name, memberCount: group.member_count, alreadyMember: Boolean(group.already_member) },
  };
}

async function joinGroup({ authenticate, readBody, database }: GroupRequest): Promise<GroupResult> {
  const { participant_id: viewer } = await authenticate();
  const code = requireCode(await readBody());
  const [, state] = await database.batch([
    // One statement checks and inserts, so people joining at the same moment can't pass a limit.
    // A group whose last member is gone can't be joined.
    database.prepare(
      `INSERT INTO challenge_group_members (group_id, participant_id, joined_at)
       SELECT g.group_id, ?, ? FROM challenge_groups g
       WHERE g.code = ?
         AND (SELECT COUNT(*) FROM challenge_group_members WHERE group_id = g.group_id)
           BETWEEN 1 AND ${MAX_GROUP_MEMBERS - 1}
         AND (SELECT COUNT(*) FROM challenge_group_members WHERE participant_id = ?) < ${MAX_GROUPS_PER_PERSON}
       ON CONFLICT(group_id, participant_id) DO NOTHING`,
    ).bind(viewer, new Date().toISOString(), code, viewer),
    database.prepare(
      `SELECT g.group_id, COUNT(*) AS member_count, MAX(m.participant_id = ?) AS is_member
       FROM challenge_groups g INNER JOIN challenge_group_members m ON m.group_id = g.group_id
       WHERE g.code = ? GROUP BY g.group_id`,
    ).bind(viewer, code),
    markActive(database, viewer),
  ]);
  const group = state.results[0] as { group_id: string; member_count: number; is_member: number } | undefined;
  if (!group) throw invalidCode();
  if (!group.is_member) {
    if (group.member_count >= MAX_GROUP_MEMBERS) {
      throw new ChallengeApiError(409, "group_full", `This group already has ${MAX_GROUP_MEMBERS} members.`);
    }
    throw tooManyGroups();
  }
  return { status: 200, body: { group: await loadGroup(database, viewer, group.group_id) } };
}

async function renameGroup({ authenticate, readBody, database }: GroupRequest, groupId: string): Promise<GroupResult> {
  const { participant_id: viewer } = await authenticate();
  const name = parseGroupName(await readBody());
  const [state, , mine] = await database.batch([
    groupState(database, groupId, viewer),
    database.prepare(`UPDATE challenge_groups SET name = ?, updated_at = ? WHERE group_id = ? AND ${OWNED_BY}`)
      .bind(name, new Date().toISOString(), groupId, viewer),
    ownRows(database, viewer, groupId),
    markActive(database, viewer),
  ]);
  requireOwner(state);
  return { status: 200, body: { group: groupResponse(mine.results[0] as unknown as GroupRow) } };
}

async function deleteGroup({ authenticate, database }: GroupRequest, groupId: string): Promise<GroupResult> {
  const { participant_id: viewer } = await authenticate();
  const [state] = await database.batch([
    groupState(database, groupId, viewer),
    database.prepare(`DELETE FROM challenge_groups WHERE group_id = ? AND ${OWNED_BY}`).bind(groupId, viewer),
    markActive(database, viewer),
  ]);
  requireOwner(state);
  return { status: 204 };
}

async function replaceCode({ authenticate, database }: GroupRequest, groupId: string): Promise<GroupResult> {
  const { participant_id: viewer } = await authenticate();
  for (let attempt = 0; attempt < CODE_ATTEMPTS; attempt += 1) {
    const code = createGroupCode();
    const [state, , mine] = await database.batch([
      groupState(database, groupId, viewer),
      // OR IGNORE: a code another group has leaves the old one in place, and the loop tries again.
      database.prepare(`UPDATE OR IGNORE challenge_groups SET code = ?, updated_at = ? WHERE group_id = ? AND ${OWNED_BY}`)
        .bind(code, new Date().toISOString(), groupId, viewer),
      ownRows(database, viewer, groupId),
      markActive(database, viewer),
    ]);
    requireOwner(state);
    const group = mine.results[0] as unknown as GroupRow;
    if (group.code === code) return { status: 200, body: { group: groupResponse(group) } };
  }
  throw noFreeCode();
}

async function removeMember(
  { authenticate, database }: GroupRequest,
  groupId: string,
  memberId: string,
): Promise<GroupResult> {
  const { participant_id: viewer } = await authenticate();
  const [state] = await database.batch([
    groupState(database, groupId, viewer, memberId),
    database.prepare(
      `DELETE FROM challenge_group_members
       WHERE group_id = ? AND participant_id = ? AND (participant_id = ? OR ${OWNED_BY})`,
    ).bind(groupId, memberId, viewer, viewer),
    database.prepare(
      `DELETE FROM challenge_groups WHERE group_id = ?
         AND NOT EXISTS (SELECT 1 FROM challenge_group_members m WHERE m.group_id = challenge_groups.group_id)`,
    ).bind(groupId),
    markActive(database, viewer),
  ]);
  if (memberId === viewer) requireMember(state);
  else if (!requireOwner(state).target_is_member) {
    throw new ChallengeApiError(404, "member_not_found", "This person isn't in the group.");
  }
  return { status: 204 };
}

async function groupLeaderboard(
  { authenticate, url, database }: GroupRequest,
  groupId: string,
): Promise<GroupResult> {
  const { participant_id: viewer } = await authenticate();
  const weekStart = parseGroupLeaderboardWeek(url);
  const [mine, board] = await database.batch([
    ownRows(database, viewer, groupId),
    database.prepare(`${groupBoards(true)} SELECT * FROM board ORDER BY place`).bind(weekStart, viewer, groupId),
    markActive(database, viewer),
  ]);
  const group = mine.results[0] as unknown as GroupRow | undefined;
  if (!group) throw groupNotFound();

  const rows = board.results as unknown as GroupRow[];
  const members = [
    ...rows.filter((row) => row.total_points > 0),
    ...rows.filter((row) => row.total_points === 0)
      .sort((a, b) => a.display_name.localeCompare(b.display_name, "en")),
  ];
  return {
    status: 200,
    body: {
      group: groupResponse(group),
      weekStart,
      updatedAt: new Date().toISOString(),
      members: members.map((row) => ({
        participantId: row.participant_id,
        displayName: row.display_name,
        isViewer: row.participant_id === viewer,
        isOwner: Boolean(row.is_owner),
        rank: rankOf(row),
        totalPoints: row.total_points,
        points: {
          activity: row.activity_points,
          nutrition: row.nutrition_points,
          consistency: row.consistency_points,
          hydration: row.hydration_points,
        },
        days: {
          activity: row.activity_days,
          nutrition: row.nutrition_days,
          consistency: row.consistency_days,
          hydration: row.hydration_days,
        },
      })),
    },
  };
}

/**
 * Removes groups that nobody is in. Members leave with their profile through the foreign key,
 * which also hands their groups over. Costs a read of every group, so only the hourly cleanup uses it.
 */
export function deleteEmptyGroups(database: D1Database): D1PreparedStatement {
  return database.prepare(
    `DELETE FROM challenge_groups WHERE NOT EXISTS (
       SELECT 1 FROM challenge_group_members m WHERE m.group_id = challenge_groups.group_id
     )`,
  );
}

/** Run before a profile is deleted: removes the groups where that person is the only member. */
export function deleteGroupsOnlyIn(database: ChallengeDatabase, tokenHash: string): D1PreparedStatement {
  return database.prepare(
    `DELETE FROM challenge_groups WHERE group_id IN (
       SELECT m.group_id FROM challenge_participants p
       INNER JOIN challenge_group_members m ON m.participant_id = p.participant_id
       WHERE p.token_hash = ?
         AND NOT EXISTS (
           SELECT 1 FROM challenge_group_members other
           WHERE other.group_id = m.group_id AND other.participant_id <> m.participant_id
         )
     )`,
  ).bind(tokenHash);
}

/** For statements with a `group_id` column; binds the participant. The owner is the longest-standing member. */
const OWNED_BY = `group_id IN (
  SELECT mine.group_id FROM challenge_group_members mine
  WHERE mine.participant_id = ? AND NOT EXISTS (
    SELECT 1 FROM challenge_group_members earlier
    WHERE earlier.group_id = mine.group_id AND earlier.membership_id < mine.membership_id
  )
)`;

/**
 * A CTE `board` with every member of the viewer's groups and their place in each group.
 * Binds the week, the viewer and, for one group, its id. People without points come last.
 */
function groupBoards(oneGroup: boolean): string {
  return `WITH scored AS (
    SELECT g.group_id, g.name, g.code, m.membership_id, m.joined_at, p.participant_id, p.display_name,
      COALESCE(s.activity_days, 0) AS activity_days, COALESCE(s.nutrition_days, 0) AS nutrition_days,
      COALESCE(s.consistency_days, 0) AS consistency_days, COALESCE(s.hydration_days, 0) AS hydration_days,
      COALESCE(s.points_updated_at, s.updated_at) AS updated_at, ${WEEKLY_POINTS_COLUMNS}
    FROM challenge_group_members mine
    INNER JOIN challenge_groups g ON g.group_id = mine.group_id
    INNER JOIN challenge_group_members m ON m.group_id = mine.group_id
    INNER JOIN challenge_participants p ON p.participant_id = m.participant_id
    LEFT JOIN challenge_weekly_scores s ON s.participant_id = m.participant_id AND s.week_start = ?
    WHERE mine.participant_id = ?${oneGroup ? " AND mine.group_id = ?" : ""}
  ), totals AS (
    SELECT *, ${TOTAL_POINTS} FROM scored
  ), board AS (
    SELECT *, COUNT(*) OVER (PARTITION BY group_id) AS member_count,
      membership_id = MIN(membership_id) OVER (PARTITION BY group_id) AS is_owner,
      ROW_NUMBER() OVER (PARTITION BY group_id ORDER BY ${POINTS_ORDER}) AS place
    FROM totals
  )`;
}

/** The viewer's own row in each of their groups (or in one), with their place this week. */
function ownRows(database: ChallengeDatabase, viewer: string, groupId?: string): D1PreparedStatement {
  const week = startOfUtcWeek(new Date()).toISOString().slice(0, 10);
  return database
    .prepare(`${groupBoards(groupId !== undefined)} SELECT * FROM board WHERE participant_id = ? ORDER BY membership_id`)
    .bind(week, viewer, ...(groupId === undefined ? [] : [groupId]), viewer);
}

async function loadGroup(
  database: ChallengeDatabase,
  viewer: string,
  groupId: string,
): Promise<Record<string, unknown>> {
  const row = await ownRows(database, viewer, groupId).first<GroupRow>();
  if (!row) throw groupNotFound();
  return groupResponse(row);
}

function groupResponse(row: GroupRow): Record<string, unknown> {
  return {
    groupId: row.group_id,
    name: row.name,
    code: row.code,
    memberCount: row.member_count,
    isOwner: Boolean(row.is_owner),
    joinedAt: row.joined_at,
    viewerRank: rankOf(row),
  };
}

function rankOf(row: GroupRow): number | null {
  return row.total_points > 0 ? row.place : null;
}

/** What the viewer may do in the group; no row when they aren't in it. Read before the change, in the same batch. */
function groupState(
  database: ChallengeDatabase,
  groupId: string,
  viewer: string,
  target = viewer,
): D1PreparedStatement {
  return database.prepare(
    `SELECT NOT EXISTS (
        SELECT 1 FROM challenge_group_members earlier
        WHERE earlier.group_id = mine.group_id AND earlier.membership_id < mine.membership_id
      ) AS is_owner,
      EXISTS (
        SELECT 1 FROM challenge_group_members t WHERE t.group_id = mine.group_id AND t.participant_id = ?
      ) AS target_is_member
     FROM challenge_group_members mine WHERE mine.group_id = ? AND mine.participant_id = ?`,
  ).bind(target, groupId, viewer);
}

function requireMember(state: D1Result): GroupState {
  const row = state.results[0] as GroupState | undefined;
  if (!row) throw groupNotFound();
  return row;
}

function requireOwner(state: D1Result): GroupState {
  const row = requireMember(state);
  if (!row.is_owner) {
    throw new ChallengeApiError(403, "not_group_owner", "Only the group's owner can do this.");
  }
  return row;
}

/** Keeps the 90-day clean-up away from people who only use groups; at most one write an hour. */
function markActive(database: ChallengeDatabase, viewer: string): D1PreparedStatement {
  const now = Date.now();
  return database
    .prepare("UPDATE challenge_participants SET last_active_at = ? WHERE participant_id = ? AND last_active_at < ?")
    .bind(new Date(now).toISOString(), viewer, new Date(now - 3_600_000).toISOString());
}

function requireCode(body: unknown): string {
  const code = parseGroupCode(body);
  if (code === null) throw invalidCode();
  return code;
}

export function createGroupCode(): string {
  let code = "";
  while (code.length < GROUP_CODE_LENGTH) {
    for (const byte of crypto.getRandomValues(new Uint8Array(GROUP_CODE_LENGTH))) {
      // Bytes past the last whole round of the alphabet would make its first letters likelier.
      if (byte < 256 - (256 % GROUP_CODE_ALPHABET.length) && code.length < GROUP_CODE_LENGTH) {
        code += GROUP_CODE_ALPHABET[byte % GROUP_CODE_ALPHABET.length];
      }
    }
  }
  return code;
}

function groupNotFound(): ChallengeApiError {
  return new ChallengeApiError(404, "group_not_found", "Group not found.");
}

function invalidCode(): ChallengeApiError {
  return new ChallengeApiError(404, "invalid_code", "No group has this code.");
}

function tooManyGroups(): ChallengeApiError {
  return new ChallengeApiError(409, "too_many_groups", `You can be in up to ${MAX_GROUPS_PER_PERSON} groups.`);
}

function noFreeCode(): ChallengeApiError {
  return new ChallengeApiError(500, "internal_error", "The challenge service is unavailable.");
}
