import { readFileSync } from "node:fs";
import { DatabaseSync } from "node:sqlite";

import { handleChallengeRequest } from "../challenge-api";

type SqlValue = string | number | null;

export const OLD_MIGRATIONS = ["0001_weekly_challenge", "0007_challenge_periods", "0009_challenge_points"];
export const GROUPS_MIGRATION = "0011_challenge_groups";

export function migrate(db: DatabaseSync, files: string[]): void {
  for (const file of files) db.exec(readFileSync(`migrations/${file}.sql`, "utf8"));
}

/** The slice of the D1 API the challenge uses, on SQLite. Every call gives other requests a turn, as a network call would. */
export function sqliteD1(db: DatabaseSync): D1Database {
  const run = (sql: string, params: SqlValue[]) => {
    const statement = db.prepare(sql);
    if (/^\s*(WITH[\s\S]*\)\s*SELECT|SELECT)/i.test(sql) && !/\bUPDATE\b/.test(sql)) {
      return { success: true, results: statement.all(...params as string[]), meta: { changes: 0 } };
    }
    return { success: true, results: [], meta: { changes: Number(statement.run(...params).changes) } };
  };
  const turn = () => new Promise((resolve) => { setTimeout(resolve, 0); });
  const session = {
    prepare: (sql: string) => ({
      sql,
      params: [],
      bind: (...params: SqlValue[]) => ({
        sql,
        params,
        first: async () => { await turn(); return db.prepare(sql).get(...params) ?? null; },
        run: async () => { await turn(); return run(sql, params); },
      }),
    }),
    // D1 runs a batch as one transaction.
    batch: async (statements: Array<{ sql: string; params: SqlValue[] }>) => {
      await turn();
      db.exec("BEGIN");
      try {
        const results = statements.map((statement) => run(statement.sql, statement.params));
        db.exec("COMMIT");
        return results;
      } catch (error) {
        db.exec("ROLLBACK");
        throw error;
      }
    },
  };
  return { ...session, withSession: () => session } as unknown as D1Database;
}

export interface Person { id: string; token: string; profile: Record<string, unknown> }

/** The real API on a real database, one bearer token per person. */
export class ChallengeServer {
  readonly db = new DatabaseSync(":memory:");
  readonly env: Env;
  readonly limited: string[] = [];
  strictLimitReached = false;

  constructor(migrations = [...OLD_MIGRATIONS, GROUPS_MIGRATION]) {
    migrate(this.db, migrations);
    this.env = {
      CHALLENGE_DB: sqliteD1(this.db),
      CHALLENGE_API_RATE_LIMITER: { limit: async () => ({ success: true }) },
      CHALLENGE_CREATE_RATE_LIMITER: {
        limit: async ({ key }: { key: string }) => {
          this.limited.push(key);
          return { success: !this.strictLimitReached };
        },
      },
    } as unknown as Env;
  }

  request(person: Person | null, method: string, path: string, json?: unknown): Promise<Response> {
    return handleChallengeRequest(new Request(`https://fud-ai.app/api/challenge/v1/${path}`, {
      method,
      headers: { ...(person && { Authorization: `Bearer ${person.token}` }), "Content-Type": "application/json" },
      ...(json !== undefined && { body: JSON.stringify(json) }),
    }), this.env);
  }

  async join(displayName: string, extra: Record<string, unknown> = {}): Promise<Person> {
    const response = await this.request(null, "POST", "profile", {
      displayName, acceptedRules: true, eligibilityAccepted: true, ...extra,
    });
    const body = await response.json() as { participantId: string; bearerToken: string; profile: Record<string, unknown> };
    return { id: body.participantId, token: body.bearerToken, profile: body.profile };
  }

  count(table: string, where = "1"): number {
    return Number(this.db.prepare(`SELECT COUNT(*) AS n FROM ${table} WHERE ${where}`).get()?.n);
  }
}
