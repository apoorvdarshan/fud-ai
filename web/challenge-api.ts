import {
  ChallengeValidationError,
  parseCreateProfileInput,
  parseLeaderboardQuery,
  parsePatchProfileInput,
  parseReportInput,
  parsePeriodScore,
  parseWeeklyScoreInput,
  type ChallengeCategory,
  type ChallengePeriod,
  type LeaderboardQuery,
  type SocialPlatform,
  type WeeklyScoreInput,
} from "./challenge-validation";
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
import { deleteEmptyGroups, deleteGroupsOnlyIn, handleGroupRequest } from "./challenge-groups";

export const CHALLENGE_API_PREFIX = "/api/challenge/v1";

const ALLOWED_WEB_ORIGINS = new Set([
  "https://fud-ai.app",
  "https://www.fud-ai.app",
]);
const MAX_JSON_BODY_BYTES = 4_096;
const GROUPS_PATH = `${CHALLENGE_API_PREFIX}/groups`;
const BEARER_TOKEN = /^[A-Za-z0-9_-]{43}$/;
const ACCEPTANCE_VERSION = "2026-08-31";
const PERIOD_RULES_VERSION = "2026-11-25";

interface RankingDatabaseRow {
  participant_count: number;
  participant_id: string;
  display_name: string;
  social_platform: SocialPlatform | null;
  social_handle: string | null;
  overall_points: number;
  activity_days: number;
  nutrition_days: number;
  consistency_days: number;
  hydration_days: number;
  activity_kcal: number;
  updated_at: string;
  score: number;
  rank: number;
  is_viewer: number;
  balanced_days?: number;
  longest_streak?: number;
}

interface ApiErrorBody {
  error: {
    code: string;
    message: string;
    fields?: string[];
  };
}

export async function handleChallengeRequest(request: Request, env: Env): Promise<Response> {
  const url = new URL(request.url);
  const origin = request.headers.get("Origin");
  const responseOrigin = origin !== null && ALLOWED_WEB_ORIGINS.has(origin) ? origin : null;

  try {
    assertAllowedOrigin(origin);

    if (request.method === "OPTIONS") {
      return new Response(null, {
        status: 204,
        headers: challengeHeaders(responseOrigin, true),
      });
    }

    const isPost = request.method === "POST";
    await enforceApiRateLimits(request, env, {
      createsProfile: isPost && url.pathname === `${CHALLENGE_API_PREFIX}/profile`,
      usesGroupCode: isPost && url.pathname.startsWith(GROUPS_PATH),
    });

    const database = env.CHALLENGE_DB.withSession("first-primary");
    if (url.pathname === `${CHALLENGE_API_PREFIX}/profile`) {
      if (request.method === "POST") {
        return await createProfile(request, database, responseOrigin);
      }
      if (request.method === "PATCH") {
        return await updateProfile(request, database, responseOrigin);
      }
      if (request.method === "DELETE") {
        return await deleteProfile(request, database, responseOrigin);
      }
      throw methodNotAllowed("POST, PATCH, DELETE");
    }

    if (url.pathname === `${CHALLENGE_API_PREFIX}/weekly-score`) {
      if (request.method !== "PUT") throw methodNotAllowed("PUT");
      return await putWeeklyScore(request, database, responseOrigin);
    }
    if (url.pathname === `${CHALLENGE_API_PREFIX}/period-score`) {
      if (request.method === "PUT") return await putPeriodScore(request, database, responseOrigin);
      if (request.method === "DELETE") return await deletePeriodScores(request, url, database, responseOrigin);
      throw methodNotAllowed("PUT, DELETE");
    }

    if (url.pathname === `${CHALLENGE_API_PREFIX}/leaderboard`) {
      if (request.method !== "GET") throw methodNotAllowed("GET");
      return await getLeaderboard(request, url, database, responseOrigin);
    }

    if (url.pathname === `${CHALLENGE_API_PREFIX}/reports`) {
      if (request.method !== "POST") throw methodNotAllowed("POST");
      return await createReport(request, database, responseOrigin);
    }

    if (url.pathname === GROUPS_PATH || url.pathname.startsWith(`${GROUPS_PATH}/`)) {
      const result = await handleGroupRequest({
        method: request.method,
        path: url.pathname.slice(GROUPS_PATH.length + 1),
        url,
        database,
        authenticate: () => authenticate(request, database),
        readBody: () => readJsonBody(request),
      });
      return result.body
        ? jsonResponse(result.body, result.status, responseOrigin)
        : new Response(null, { status: result.status, headers: challengeHeaders(responseOrigin, false) });
    }

    throw new ChallengeApiError(404, "not_found", "Challenge API route not found.");
  } catch (error) {
    if (error instanceof ChallengeValidationError) {
      return jsonResponse<ApiErrorBody>(
        {
          error: {
            code: "validation_error",
            message: error.message,
            fields: error.fields,
          },
        },
        400,
        responseOrigin,
      );
    }
    if (error instanceof ChallengeApiError) {
      const body: ApiErrorBody = {
        error: { code: error.code, message: error.message },
      };
      if (error.fields) body.error.fields = error.fields;
      return jsonResponse(body, error.status, responseOrigin, error.responseHeaders);
    }

    // Do not log request bodies, Authorization headers, raw tokens, database values, or the ids
    // and anything else someone put in a group path.
    console.error(
      JSON.stringify({
        event: "challenge_api_error",
        method: request.method,
        path: url.pathname.startsWith(GROUPS_PATH) ? GROUPS_PATH : url.pathname,
        errorType: error instanceof Error ? error.name : typeof error,
      }),
    );
    return jsonResponse<ApiErrorBody>(
      { error: { code: "internal_error", message: "The challenge service is unavailable." } },
      500,
      responseOrigin,
    );
  }
}

export async function cleanupChallengeData(database: D1Database, now = new Date()): Promise<void> {
  const inactiveCutoff = new Date(now.getTime() - 90 * 86_400_000).toISOString();
  const reportCutoff = new Date(now.getTime() - 180 * 86_400_000).toISOString();
  const currentMonday = startOfUtcWeek(now);
  const oldestRetainedWeek = new Date(currentMonday.getTime() - 12 * 7 * 86_400_000)
    .toISOString()
    .slice(0, 10);
  const oldestDay = new Date(now.getTime() - 34 * 86_400_000).toISOString().slice(0, 10);
  const oldestMonth = new Date(Date.UTC(now.getUTCFullYear(), now.getUTCMonth() - 12, 1)).toISOString().slice(0, 10);

  await database.batch([
    database
      .prepare("DELETE FROM challenge_participants WHERE last_active_at < ?")
      .bind(inactiveCutoff),
    deleteEmptyGroups(database),
    database
      .prepare("DELETE FROM challenge_weekly_scores WHERE week_start < ?")
      .bind(oldestRetainedWeek),
    database.prepare("DELETE FROM challenge_reports WHERE created_at < ?").bind(reportCutoff),
    database.prepare("DELETE FROM challenge_period_scores WHERE period = ? AND period_start < ?")
      .bind("daily", oldestDay),
    database.prepare("DELETE FROM challenge_period_scores WHERE period = ? AND period_start < ?")
      .bind("monthly", oldestMonth),
  ]);
}

async function createProfile(
  request: Request,
  database: ChallengeDatabase,
  origin: string | null,
): Promise<Response> {
  const input = parseCreateProfileInput(await readJsonBody(request));
  const participantId = crypto.randomUUID();
  const bearerToken = createBearerToken();
  const tokenHash = await sha256Hex(bearerToken);
  const now = new Date().toISOString();

  await database
    .prepare(
      `INSERT INTO challenge_participants (
        participant_id, token_hash, display_name, social_platform, social_handle,
        rules_accepted_at, rules_version, eligibility_accepted_at, eligibility_version,
        created_at, updated_at, last_active_at, public_leaderboard
      ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)`,
    )
    .bind(
      participantId,
      tokenHash,
      input.displayName,
      input.social?.socialPlatform ?? null,
      input.social?.socialHandle ?? null,
      now,
      ACCEPTANCE_VERSION,
      now,
      ACCEPTANCE_VERSION,
      now,
      now,
      now,
      Number(input.publicLeaderboard),
    )
    .run();

  return jsonResponse(
    {
      participantId,
      bearerToken,
      profile: {
        participantId,
        displayName: input.displayName,
        socialPlatform: input.social?.socialPlatform ?? null,
        socialHandle: input.social?.socialHandle ?? null,
        publicLeaderboard: input.publicLeaderboard,
        createdAt: now,
        updatedAt: now,
      },
    },
    201,
    origin,
  );
}

async function updateProfile(
  request: Request,
  database: ChallengeDatabase,
  origin: string | null,
): Promise<Response> {
  const participant = await authenticate(request, database);
  const input = parsePatchProfileInput(await readJsonBody(request));
  const now = new Date().toISOString();
  const displayName = input.displayName ?? participant.display_name;
  const socialPlatform =
    input.social === undefined ? participant.social_platform : input.social?.socialPlatform ?? null;
  const socialHandle =
    input.social === undefined ? participant.social_handle : input.social?.socialHandle ?? null;

  const publicLeaderboard = input.publicLeaderboard === undefined ? null : Number(input.publicLeaderboard);

  await database.batch([
    database
      .prepare(
        `UPDATE challenge_participants
         SET display_name = ?, social_platform = ?, social_handle = ?,
             public_leaderboard = COALESCE(?, public_leaderboard), updated_at = ?, last_active_at = ?
         WHERE participant_id = ?`,
      )
      .bind(displayName, socialPlatform, socialHandle, publicLeaderboard, now, now, participant.participant_id),
    // Off the public board there is no "yesterday's place" to come back to.
    ...(input.publicLeaderboard === false ? [
      database.prepare("UPDATE challenge_weekly_scores SET previous_rank = NULL WHERE participant_id = ?")
        .bind(participant.participant_id),
    ] : []),
  ]);

  return jsonResponse(
    {
      profile: {
        participantId: participant.participant_id,
        displayName,
        socialPlatform,
        socialHandle,
        publicLeaderboard: input.publicLeaderboard ?? Boolean(participant.public_leaderboard),
        createdAt: participant.created_at,
        updatedAt: now,
      },
    },
    200,
    origin,
  );
}

async function deleteProfile(
  request: Request,
  database: ChallengeDatabase,
  origin: string | null,
): Promise<Response> {
  // A retry after a lost success response must not strand the device in a
  // pending-deletion state. A well-formed bearer therefore receives the same
  // success response when its row is already gone.
  const tokenHash = await sha256Hex(readBearerToken(request));
  await database.batch([
    deleteGroupsOnlyIn(database, tokenHash),
    database.prepare("DELETE FROM challenge_participants WHERE token_hash = ?").bind(tokenHash),
  ]);
  return jsonResponse({ deleted: true }, 200, origin);
}

async function putWeeklyScore(
  request: Request,
  database: ChallengeDatabase,
  origin: string | null,
): Promise<Response> {
  const participant = await authenticate(request, database);
  const input = parseWeeklyScoreInput(await readJsonBody(request));
  const now = new Date().toISOString();

  await database.batch([
    database
      .prepare(
        `INSERT INTO challenge_weekly_scores (
          participant_id, week_start, overall_points, activity_days, nutrition_days,
          consistency_days, hydration_days, activity_kcal, updated_at,
          activity_points, nutrition_points, consistency_points, hydration_points, points_updated_at
        ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
        ON CONFLICT(participant_id, week_start) DO UPDATE SET
          overall_points = excluded.overall_points,
          activity_days = excluded.activity_days,
          nutrition_days = excluded.nutrition_days,
          consistency_days = excluded.consistency_days,
          hydration_days = excluded.hydration_days,
          activity_kcal = excluded.activity_kcal,
          updated_at = ${REACHED_AT_ASSIGNMENT},
          activity_points = excluded.activity_points,
          nutrition_points = excluded.nutrition_points,
          consistency_points = excluded.consistency_points,
          hydration_points = excluded.hydration_points,
          points_updated_at = ${POINTS_REACHED_AT_ASSIGNMENT}`,
      )
      .bind(
        participant.participant_id,
        input.weekStart,
        input.overallPoints,
        input.activityDays,
        input.nutritionDays,
        input.consistencyDays,
        input.hydrationDays,
        input.activityKcal,
        now,
        input.points?.activity ?? null,
        input.points?.nutrition ?? null,
        input.points?.consistency ?? null,
        input.points?.hydration ?? null,
        input.points ? now : null,
      ),
    database
      .prepare("UPDATE challenge_participants SET last_active_at = ? WHERE participant_id = ?")
      .bind(now, participant.participant_id),
  ]);

  return jsonResponse({ score: scoreResponse(input, now) }, 200, origin);
}

async function putPeriodScore(
  request: Request, database: ChallengeDatabase, origin: string | null,
): Promise<Response> {
  const participant = await authenticate(request, database);
  const input = parsePeriodScore(await readJsonBody(request));
  const now = new Date().toISOString();
  await database.batch([
    database.prepare(`
      INSERT INTO challenge_period_scores (
        participant_id, period, period_start, overall_points, activity_days, nutrition_days,
        consistency_days, hydration_days, balanced_days, longest_streak, rules_version, rules_accepted_at, updated_at
      ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
      ON CONFLICT(participant_id, period, period_start) DO UPDATE SET
        overall_points = excluded.overall_points, activity_days = excluded.activity_days,
        nutrition_days = excluded.nutrition_days, consistency_days = excluded.consistency_days,
        hydration_days = excluded.hydration_days, balanced_days = excluded.balanced_days,
        longest_streak = excluded.longest_streak, updated_at = excluded.updated_at
      WHERE challenge_period_scores.activity_days != excluded.activity_days
         OR challenge_period_scores.nutrition_days != excluded.nutrition_days
         OR challenge_period_scores.consistency_days != excluded.consistency_days
         OR challenge_period_scores.hydration_days != excluded.hydration_days
         OR challenge_period_scores.balanced_days != excluded.balanced_days
         OR challenge_period_scores.longest_streak != excluded.longest_streak
    `).bind(participant.participant_id, input.period, input.periodStart, input.overallPoints, input.activityDays,
      input.nutritionDays, input.consistencyDays, input.hydrationDays, input.balancedDays, input.longestStreak,
      PERIOD_RULES_VERSION, now, now),
    database.prepare("UPDATE challenge_participants SET last_active_at = ? WHERE participant_id = ?")
      .bind(now, participant.participant_id),
  ]);
  return jsonResponse({ ok: true, score: input }, 200, origin);
}

async function deletePeriodScores(
  request: Request, url: URL, database: ChallengeDatabase, origin: string | null,
): Promise<Response> {
  const participant = await authenticate(request, database);
  const entries = [...url.searchParams.entries()];
  const period = url.searchParams.get("period");
  if (entries.length !== 1 || (period !== "daily" && period !== "monthly")) {
    throw new ChallengeValidationError("Choose one period to leave.", ["period"]);
  }
  await database.prepare("DELETE FROM challenge_period_scores WHERE participant_id = ? AND period = ?")
    .bind(participant.participant_id, period).run();
  return jsonResponse({ deleted: true }, 200, origin);
}

async function getLeaderboard(
  request: Request,
  url: URL,
  database: ChallengeDatabase,
  origin: string | null,
): Promise<Response> {
  const participant = await authenticate(request, database);
  const query = parseLeaderboardQuery(url);
  if (query.scoring === "points") {
    return getPointsLeaderboard(participant.participant_id, query, database, origin);
  }
  const ranking = rankingSpecification(query.category);
  const weekly = query.period === "weekly";
  const range = weekly ? [query.weekStart] : [query.period, query.weekStart];
  const commonCte = `WITH ranked AS (
    SELECT
      p.participant_id,
      p.display_name,
      p.social_platform,
      p.social_handle,
      COALESCE(s.overall_points, 0) AS overall_points,
      COALESCE(s.activity_days, 0) AS activity_days,
      COALESCE(s.nutrition_days, 0) AS nutrition_days,
      COALESCE(s.consistency_days, 0) AS consistency_days,
      COALESCE(s.hydration_days, 0) AS hydration_days,
      ${weekly ? ACTIVITY_KCAL : "0"} AS activity_kcal,
      ${weekly ? "NULL" : "s.balanced_days"} AS balanced_days,
      ${weekly ? "NULL" : "s.longest_streak"} AS longest_streak,
      COALESCE(s.updated_at, p.updated_at) AS updated_at,
      ${ranking.scoreExpression} AS score,
      ${leaderboardRankingSelect(query.category, query.period)},
      COUNT(*) OVER () AS participant_count
    FROM challenge_participants p
    ${weekly
      ? "LEFT JOIN challenge_weekly_scores s ON s.participant_id = p.participant_id AND s.week_start = ?"
      : "INNER JOIN challenge_period_scores s ON s.participant_id = p.participant_id AND s.period = ? AND s.period_start = ?"}
    WHERE p.public_leaderboard = 1
  )`;
  const rankingsStatement = database
    .prepare(
      `${commonCte}
       SELECT *, participant_id = ? AS is_viewer
       FROM ranked
       WHERE rank BETWEEN ? AND ? OR participant_id = ?
       ORDER BY rank ASC`,
    )
    .bind(...range, participant.participant_id, query.offset + 1,
      query.offset + query.limit, participant.participant_id);
  const isPublic = Boolean(participant.public_leaderboard);
  const now = new Date().toISOString();
  const [rankingsResult, , countResult] = await database.batch([
    rankingsStatement,
    database
      .prepare("UPDATE challenge_participants SET last_active_at = ? WHERE participant_id = ?")
      .bind(now, participant.participant_id),
    // Weekly always has the viewer's row to read the count from, unless they aren't on the board.
    ...(!weekly ? [
      database.prepare(
        `SELECT COUNT(*) AS total FROM challenge_period_scores s
         INNER JOIN challenge_participants p ON p.participant_id = s.participant_id
         WHERE s.period = ? AND s.period_start = ? AND p.public_leaderboard = 1`,
      ).bind(...range),
    ] : isPublic ? [] : [
      database.prepare("SELECT COUNT(*) AS total FROM challenge_participants WHERE public_leaderboard = ?").bind(1),
    ]),
  ]);

  const rows = rankingsResult.results as unknown as RankingDatabaseRow[];
  const rankings = rows.filter((row) => row.rank > query.offset && row.rank <= query.offset + query.limit)
    .map(rankingResponse);
  const viewer = rows.find((row) => row.participant_id === participant.participant_id);

  return jsonResponse(
    {
      weekStart: query.weekStart,
      category: query.category,
      updatedAt: now,
      offset: query.offset,
      totalCount: rows[0]?.participant_count ?? Number((countResult?.results[0] as {total?: number} | undefined)?.total ?? 0),
      period: query.period,
      rankings,
      viewer: viewer ? rankingResponse(viewer) : null,
    },
    200,
    origin,
  );
}

interface PointsRankingRow extends RankingDatabaseRow {
  activity_points: number;
  nutrition_points: number;
  consistency_points: number;
  hydration_points: number;
  total_points: number;
  previous_rank: number | null;
}

/** Everyone with points in the chosen category, most points first. */
async function getPointsLeaderboard(
  participantId: string,
  query: LeaderboardQuery,
  database: ChallengeDatabase,
  origin: string | null,
): Promise<Response> {
  const ranked = pointsRanking(query.category);
  const now = new Date().toISOString();
  const [rankingsResult, countResult] = await database.batch([
    database.prepare(
      `${ranked}
       SELECT *, participant_id = ? AS is_viewer FROM ranked
       WHERE rank BETWEEN ? AND ?
          OR ABS(rank - (SELECT rank FROM ranked WHERE participant_id = ?)) <= 1
       ORDER BY rank ASC`,
    ).bind(query.weekStart, participantId, query.offset + 1, query.offset + query.limit, participantId),
    database.prepare(`${ranked} SELECT COUNT(*) AS total FROM ranked`).bind(query.weekStart),
    database
      .prepare("UPDATE challenge_participants SET last_active_at = ? WHERE participant_id = ?")
      .bind(now, participantId),
  ]);
  const rows = rankingsResult.results as unknown as PointsRankingRow[];
  const respond = (row: PointsRankingRow | undefined) => row === undefined ? null : {
    ...rankingResponse(row),
    points: {
      activity: row.activity_points,
      nutrition: row.nutrition_points,
      consistency: row.consistency_points,
      hydration: row.hydration_points,
    },
    totalPoints: row.total_points,
    previousRank: query.category === "overall" ? row.previous_rank : null,
  };
  const viewer = rows.find((row) => row.participant_id === participantId);
  const neighbour = (step: number) => viewer && rows.find((row) => row.rank === viewer.rank + step);
  return jsonResponse(
    {
      weekStart: query.weekStart,
      category: query.category,
      scoring: "points",
      updatedAt: now,
      offset: query.offset,
      totalCount: Number((countResult?.results[0] as { total?: number } | undefined)?.total ?? 0),
      period: "weekly",
      rankings: rows
        .filter((row) => row.rank > query.offset && row.rank <= query.offset + query.limit)
        .map(respond),
      viewer: respond(viewer),
      ahead: respond(neighbour(-1)),
      behind: respond(neighbour(1)),
    },
    200,
    origin,
  );
}

/** Remembers today's starting places, so the apps can show who moved. Runs hourly, works once a day. */
export async function snapshotChallengeRanks(database: D1Database, now = new Date()): Promise<void> {
  if (now.getUTCHours() !== 0) return;
  const week = startOfUtcWeek(now).toISOString().slice(0, 10);
  await database
    .prepare(
      `${pointsRanking("overall")}
       UPDATE challenge_weekly_scores SET previous_rank = ranked.rank FROM ranked
       WHERE challenge_weekly_scores.week_start = ?
         AND challenge_weekly_scores.participant_id = ranked.participant_id`,
    )
    .bind(week, week)
    .run();
}

async function createReport(
  request: Request,
  database: ChallengeDatabase,
  origin: string | null,
): Promise<Response> {
  const participant = await authenticate(request, database);
  const input = parseReportInput(await readJsonBody(request));
  if (input.reportedParticipantId === participant.participant_id) {
    throw new ChallengeApiError(400, "self_report_not_allowed", "You cannot report yourself.", [
      "reportedParticipantId",
    ]);
  }

  const target = await database
    .prepare("SELECT participant_id FROM challenge_participants WHERE participant_id = ?")
    .bind(input.reportedParticipantId)
    .first<{ participant_id: string }>();
  if (!target) {
    throw new ChallengeApiError(404, "participant_not_found", "Participant not found.", [
      "reportedParticipantId",
    ]);
  }

  const reportId = crypto.randomUUID();
  const now = new Date().toISOString();
  const [insertResult] = await database.batch([
    database
      .prepare(
        `INSERT INTO challenge_reports (
          report_id, reporter_participant_id, reported_participant_id,
          reason, details, status, created_at, updated_at
        ) VALUES (?, ?, ?, ?, ?, 'open', ?, ?)
        ON CONFLICT(reporter_participant_id, reported_participant_id) DO NOTHING`,
      )
      .bind(
        reportId,
        participant.participant_id,
        input.reportedParticipantId,
        input.reason,
        input.details,
        now,
        now,
      ),
    database
      .prepare("UPDATE challenge_participants SET last_active_at = ? WHERE participant_id = ?")
      .bind(now, participant.participant_id),
  ]);
  if (insertResult.meta.changes === 0) {
    throw new ChallengeApiError(
      409,
      "report_already_exists",
      "You have already reported this participant.",
      ["reportedParticipantId"],
    );
  }

  return jsonResponse(
    {
      report: {
        reportId,
        reportedParticipantId: input.reportedParticipantId,
        reason: input.reason,
        status: "open",
        createdAt: now,
      },
    },
    201,
    origin,
  );
}

async function authenticate(
  request: Request,
  database: ChallengeDatabase,
): Promise<ParticipantRecord> {
  const token = readBearerToken(request);
  const tokenHash = await sha256Hex(token);
  const participant = await database
    .prepare(
      `SELECT participant_id, display_name, social_platform, social_handle, created_at, updated_at, public_leaderboard
       FROM challenge_participants
       WHERE token_hash = ?`,
    )
    .bind(tokenHash)
    .first<ParticipantRecord>();
  if (!participant) {
    throw new ChallengeApiError(401, "unauthorized", "A valid challenge bearer token is required.");
  }
  return participant;
}

function readBearerToken(request: Request): string {
  const authorization = request.headers.get("Authorization");
  if (!authorization?.startsWith("Bearer ")) {
    throw new ChallengeApiError(401, "unauthorized", "A valid challenge bearer token is required.");
  }
  const token = authorization.slice("Bearer ".length);
  if (!BEARER_TOKEN.test(token)) {
    throw new ChallengeApiError(401, "unauthorized", "A valid challenge bearer token is required.");
  }
  return token;
}

async function readJsonBody(request: Request): Promise<unknown> {
  const contentType = request.headers.get("Content-Type")?.split(";", 1)[0]?.trim().toLowerCase();
  if (contentType !== "application/json") {
    throw new ChallengeApiError(
      415,
      "invalid_content_type",
      "Content-Type must be application/json.",
    );
  }
  const declaredLength = Number(request.headers.get("Content-Length"));
  if (Number.isFinite(declaredLength) && declaredLength > MAX_JSON_BODY_BYTES) {
    throw new ChallengeApiError(413, "payload_too_large", "Request body is too large.");
  }
  if (!request.body) {
    throw new ChallengeApiError(400, "invalid_json", "Request body must contain valid JSON.");
  }

  const reader = request.body.getReader();
  const chunks: Uint8Array[] = [];
  let totalLength = 0;
  while (true) {
    const { done, value } = await reader.read();
    if (done) break;
    totalLength += value.byteLength;
    if (totalLength > MAX_JSON_BODY_BYTES) {
      await reader.cancel();
      throw new ChallengeApiError(413, "payload_too_large", "Request body is too large.");
    }
    chunks.push(value);
  }

  const bytes = new Uint8Array(totalLength);
  let offset = 0;
  for (const chunk of chunks) {
    bytes.set(chunk, offset);
    offset += chunk.byteLength;
  }

  try {
    const text = new TextDecoder("utf-8", { fatal: true, ignoreBOM: false }).decode(bytes);
    return JSON.parse(text) as unknown;
  } catch {
    throw new ChallengeApiError(400, "invalid_json", "Request body must contain valid JSON.");
  }
}

function scoreResponse(input: WeeklyScoreInput, updatedAt: string): Record<string, unknown> {
  return {
    weekStart: input.weekStart,
    overallPoints: input.overallPoints,
    activityDays: input.activityDays,
    nutritionDays: input.nutritionDays,
    consistencyDays: input.consistencyDays,
    hydrationDays: input.hydrationDays,
    activityKcal: input.activityKcal,
    ...(input.points && { points: input.points }),
    updatedAt,
  };
}

function rankingResponse(row: RankingDatabaseRow): Record<string, unknown> {
  return {
    rank: row.rank,
    participantId: row.participant_id,
    displayName: row.display_name,
    socialPlatform: row.social_platform,
    socialHandle: row.social_handle,
    score: row.score,
    overallPoints: row.overall_points,
    activityDays: row.activity_days,
    nutritionDays: row.nutrition_days,
    consistencyDays: row.consistency_days,
    hydrationDays: row.hydration_days,
    activityKcal: row.activity_kcal,
    updatedAt: row.updated_at,
    isViewer: Boolean(row.is_viewer),
    ...(row.balanced_days != null && { balancedDays: row.balanced_days, longestStreak: row.longest_streak }),
  };
}

const OVERALL_POINTS = "COALESCE(s.overall_points, 0)";
const ACTIVITY_DAYS = "COALESCE(s.activity_days, 0)";
const NUTRITION_DAYS = "COALESCE(s.nutrition_days, 0)";
const CONSISTENCY_DAYS = "COALESCE(s.consistency_days, 0)";
const HYDRATION_DAYS = "COALESCE(s.hydration_days, 0)";
const ACTIVITY_KCAL = "COALESCE(s.activity_kcal, 0)";
const REACHED_SCORE_FIRST = "COALESCE(s.updated_at, p.updated_at) ASC";
const STABLE_PARTICIPANT = "p.participant_id ASC";

/** Keep the time the ranked habit counts were first reached, even if calories change. */
export const REACHED_AT_ASSIGNMENT = `CASE
  WHEN challenge_weekly_scores.overall_points = excluded.overall_points
   AND challenge_weekly_scores.activity_days = excluded.activity_days
   AND challenge_weekly_scores.nutrition_days = excluded.nutrition_days
   AND challenge_weekly_scores.consistency_days = excluded.consistency_days
   AND challenge_weekly_scores.hydration_days = excluded.hydration_days
  THEN challenge_weekly_scores.updated_at
  ELSE excluded.updated_at
END`;

const POINTS_REACHED_AT_ASSIGNMENT = `CASE
  WHEN challenge_weekly_scores.activity_points = excluded.activity_points
   AND challenge_weekly_scores.nutrition_points = excluded.nutrition_points
   AND challenge_weekly_scores.consistency_points = excluded.consistency_points
   AND challenge_weekly_scores.hydration_points = excluded.hydration_points
  THEN challenge_weekly_scores.points_updated_at
  ELSE excluded.points_updated_at
END`;

/** CTEs ending in `ranked`; binds the week start. Day counts from older apps are turned into points. */
function pointsRanking(category: ChallengeCategory): string {
  const score = category === "overall" ? "total_points" : `${category}_points`;
  return `WITH scored AS (
    SELECT p.participant_id, p.display_name, p.social_platform, p.social_handle,
      s.overall_points, s.activity_days, s.nutrition_days, s.consistency_days, s.hydration_days, s.activity_kcal,
      NULL AS balanced_days, NULL AS longest_streak, s.previous_rank,
      COALESCE(s.points_updated_at, s.updated_at) AS updated_at, ${WEEKLY_POINTS_COLUMNS}
    FROM challenge_weekly_scores s
    INNER JOIN challenge_participants p ON p.participant_id = s.participant_id
    WHERE s.week_start = ? AND p.public_leaderboard = 1
  ), totals AS (
    SELECT *, ${TOTAL_POINTS} FROM scored
  ), ranked AS (
    SELECT *, ${score} AS score, COUNT(*) OVER () AS participant_count,
      ROW_NUMBER() OVER (
        ORDER BY ${score} DESC, ${POINTS_ORDER}
      ) AS rank
    FROM totals WHERE ${score} > 0
  )`;
}

/** Category score, balanced habits, then who got there first. */
export function leaderboardOrder(category: ChallengeCategory, period: ChallengePeriod = "weekly"): string {
  const days = {
    activity: `${ACTIVITY_DAYS} DESC`,
    nutrition: `${NUTRITION_DAYS} DESC`,
    consistency: `${CONSISTENCY_DAYS} DESC`,
    hydration: `${HYDRATION_DAYS} DESC`,
  };
  if (period !== "weekly") {
    const rest = (Object.keys(days) as Array<keyof typeof days>).filter((name) => name !== category);
    return [
      category === "overall" ? `${OVERALL_POINTS} DESC` : days[category],
      "s.balanced_days DESC", "s.longest_streak DESC",
      ...rest.map((name) => days[name]), REACHED_SCORE_FIRST, STABLE_PARTICIPANT,
    ].join(", ");
  }
  const metrics = [ACTIVITY_DAYS, NUTRITION_DAYS, CONSISTENCY_DAYS, HYDRATION_DAYS];
  const coverage = metrics.map((metric) => `(${metric} > 0)`).join(" + ");
  const primary = [
    category === "overall" ? `${OVERALL_POINTS} DESC` : days[category],
    `(${coverage}) DESC`,
    `MIN(${metrics.join(", ")}) DESC`,
    ...(category === "overall" ? [] : [`${OVERALL_POINTS} DESC`]),
    ...(Object.keys(days) as Array<keyof typeof days>).filter((name) => name !== category).map((name) => days[name]),
  ];
  return [...primary, REACHED_SCORE_FIRST, STABLE_PARTICIPANT].join(", ");
}

export function leaderboardRankingSelect(category: ChallengeCategory, period: ChallengePeriod = "weekly"): string {
  return `ROW_NUMBER() OVER (ORDER BY ${leaderboardOrder(category, period)}) AS rank`;
}

function rankingSpecification(category: ChallengeCategory): {
  scoreExpression: string;
  orderExpression: string;
} {
  const scoreExpression = category === "overall"
    ? OVERALL_POINTS
    : category === "activity"
      ? ACTIVITY_DAYS
      : category === "nutrition"
        ? NUTRITION_DAYS
        : category === "consistency"
          ? CONSISTENCY_DAYS
          : HYDRATION_DAYS;
  return { scoreExpression, orderExpression: leaderboardOrder(category) };
}

function createBearerToken(): string {
  const bytes = crypto.getRandomValues(new Uint8Array(32));
  let binary = "";
  for (const byte of bytes) binary += String.fromCharCode(byte);
  return btoa(binary).replaceAll("+", "-").replaceAll("/", "_").replace(/=+$/, "");
}

async function sha256Hex(value: string): Promise<string> {
  const digest = await crypto.subtle.digest("SHA-256", new TextEncoder().encode(value));
  return [...new Uint8Array(digest)]
    .map((byte) => byte.toString(16).padStart(2, "0"))
    .join("");
}

async function enforceApiRateLimits(
  request: Request,
  env: Env,
  stricter: { createsProfile: boolean; usesGroupCode: boolean },
): Promise<void> {
  const requestAddress = request.headers.get("CF-Connecting-IP") ?? "unknown";
  const addressKey = `address:${await sha256Hex(requestAddress)}`;
  const checks = [env.CHALLENGE_API_RATE_LIMITER.limit({ key: addressKey })];

  const authorization = request.headers.get("Authorization");
  if (authorization?.startsWith("Bearer ")) {
    const token = authorization.slice("Bearer ".length);
    if (BEARER_TOKEN.test(token)) {
      checks.push(
        env.CHALLENGE_API_RATE_LIMITER.limit({ key: `token:${await sha256Hex(token)}` }),
      );
      // Per person, not per address: a family or gym joining over one Wi-Fi must all get in.
      if (stricter.usesGroupCode) {
        checks.push(env.CHALLENGE_CREATE_RATE_LIMITER.limit({ key: `group:${await sha256Hex(token)}` }));
      }
    }
  }
  if (stricter.createsProfile) {
    checks.push(env.CHALLENGE_CREATE_RATE_LIMITER.limit({ key: addressKey }));
  }

  const results = await Promise.all(checks);
  if (results.some((result) => !result.success)) {
    throw new ChallengeApiError(
      429,
      "rate_limited",
      "Too many challenge requests. Please try again shortly.",
      undefined,
      { "Retry-After": "60" },
    );
  }
}

function assertAllowedOrigin(origin: string | null): void {
  if (origin !== null && !ALLOWED_WEB_ORIGINS.has(origin)) {
    throw new ChallengeApiError(403, "origin_not_allowed", "This web origin is not allowed.");
  }
}

function jsonResponse<T>(
  body: T,
  status: number,
  origin: string | null,
  extraHeaders?: HeadersInit,
): Response {
  const headers = challengeHeaders(origin, false);
  if (extraHeaders) {
    for (const [name, value] of new Headers(extraHeaders)) headers.set(name, value);
  }
  return Response.json(body, { status, headers });
}

function challengeHeaders(origin: string | null, preflight: boolean): Headers {
  const headers = new Headers({
    "Cache-Control": "no-store",
    "Content-Security-Policy": "default-src 'none'; base-uri 'none'; frame-ancestors 'none'",
    "Cross-Origin-Resource-Policy": "same-site",
    "Referrer-Policy": "no-referrer",
    Vary: "Origin",
    "X-Content-Type-Options": "nosniff",
    "X-Robots-Tag": "noindex, nofollow",
  });
  if (origin) headers.set("Access-Control-Allow-Origin", origin);
  if (preflight) {
    headers.set("Access-Control-Allow-Headers", "Authorization, Content-Type");
    headers.set("Access-Control-Allow-Methods", "GET, POST, PUT, PATCH, DELETE, OPTIONS");
    headers.set("Access-Control-Max-Age", "86400");
  }
  return headers;
}
