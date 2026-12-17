import { spawnSync } from "node:child_process";

// Model tests drive a running local app with the demo profile and demo accounts (DEMO_PASSWORD).
// They read and update the local database directly with sql(), so never run them against the deployed VM.
export const BASE = process.env.OMNICAMPUS_URL ?? "http://127.0.0.1:8080";

function demoPassword(): string {
  const password = process.env.DEMO_PASSWORD;
  if (!password) {
    throw new Error("DEMO_PASSWORD is not set; the tear models need the password of the local demo accounts");
  }
  return password;
}

export interface HttpReply {
  status: number;
  body: any;
}

export async function api(
  path: string,
  opts: { method?: string; token?: string; body?: unknown } = {},
): Promise<HttpReply> {
  const headers: Record<string, string> = { "Content-Type": "application/json" };
  if (opts.token) headers.Authorization = `Bearer ${opts.token}`;
  const response = await fetch(BASE + path, {
    method: opts.method ?? "GET",
    headers,
    body: opts.body === undefined ? undefined : JSON.stringify(opts.body),
  });
  const text = await response.text();
  let body: any = null;
  if (text) {
    try {
      body = JSON.parse(text);
    } catch {
      body = text;
    }
  }
  return { status: response.status, body };
}

const logins = new Map<string, Promise<any>>();

export function login(email: string, password: string = demoPassword()): Promise<any> {
  let pending = logins.get(email);
  if (!pending) {
    pending = api("/api/auth/login", { method: "POST", body: { email, password } }).then((r) => {
      if (r.status !== 200) throw new Error(`login ${email} failed: ${r.status} ${JSON.stringify(r.body)}`);
      return r.body;
    });
    logins.set(email, pending);
  }
  return pending;
}

export function sql(query: string): string {
  const container = process.env.OMNICAMPUS_DB_CONTAINER ?? "omnicampus-db";
  const result = spawnSync(
    "docker",
    ["exec", "-i", container, "psql", "-U", "omnicampus", "-d", "omnicampus", "-v", "ON_ERROR_STOP=1", "-tAc", query],
    { encoding: "utf8" },
  );
  if (result.status !== 0) throw new Error(`sql failed: ${result.stderr || result.stdout}`);
  return (result.stdout ?? "").trim();
}
