import {
  ACTIVITY_POINTS_PER_DAY,
  CONSISTENCY_POINTS_PER_DAY,
  HYDRATION_POINTS_PER_DAY,
  type SocialPlatform,
} from "./challenge-validation";

export type ChallengeDatabase = D1DatabaseSession;

export interface ParticipantRecord {
  participant_id: string;
  display_name: string;
  social_platform: SocialPlatform | null;
  social_handle: string | null;
  created_at: string;
  updated_at: string;
  public_leaderboard: number;
}

export class ChallengeApiError extends Error {
  readonly status: number;
  readonly code: string;
  readonly fields: string[] | undefined;
  readonly responseHeaders: HeadersInit | undefined;

  constructor(
    status: number,
    code: string,
    message: string,
    fields?: string[],
    responseHeaders?: HeadersInit,
  ) {
    super(message);
    this.name = "ChallengeApiError";
    this.status = status;
    this.code = code;
    this.fields = fields;
    this.responseHeaders = responseHeaders;
  }
}

export function methodNotAllowed(allow: string): ChallengeApiError {
  return new ChallengeApiError(
    405,
    "method_not_allowed",
    "Method not allowed.",
    undefined,
    { Allow: allow },
  );
}

/** A day on the calorie goal without a known protein amount: about 19 of 25, plus 9 of 15. */
const NUTRITION_POINTS_FOR_A_DAY_COUNT = 28;

/** Points of a weekly score row `s`. Day counts from older apps are turned into points; no row is 0. */
export const WEEKLY_POINTS_COLUMNS = `
      COALESCE(s.activity_points, s.activity_days * ${ACTIVITY_POINTS_PER_DAY}, 0) AS activity_points,
      COALESCE(s.nutrition_points, s.nutrition_days * ${NUTRITION_POINTS_FOR_A_DAY_COUNT}, 0) AS nutrition_points,
      COALESCE(s.consistency_points, s.consistency_days * ${CONSISTENCY_POINTS_PER_DAY}, 0) AS consistency_points,
      COALESCE(s.hydration_points, s.hydration_days * ${HYDRATION_POINTS_PER_DAY}, 0) AS hydration_points`;

export const TOTAL_POINTS = "activity_points + nutrition_points + consistency_points + hydration_points AS total_points";

/** Who goes first at the same score, on the public points board and in groups. */
export const POINTS_ORDER = "total_points DESC, consistency_days DESC, updated_at ASC, participant_id ASC";

export function startOfUtcWeek(date: Date): Date {
  const result = new Date(date);
  result.setUTCHours(0, 0, 0, 0);
  const daysSinceMonday = (result.getUTCDay() + 6) % 7;
  result.setUTCDate(result.getUTCDate() - daysSinceMonday);
  return result;
}
