import { choice, expect, host, test, type Choice } from "@anomaly/tear/mbt";
import { api, login, sql, type HttpReply } from "./support";

type Act = { op: "change"; value: number };

interface App {
  token: string;
}

interface Snap {
  initial: string;
  current: string;
  history: { oldValue: string; newValue: string }[];
}

const KEY = "terminal-allowed-capacity";
const INITIAL = "12";
const SEEDED = "20";

const rulesHost = host<App, Act, HttpReply, Snap>({
  async open() {
    sql(`DELETE FROM rule_changes WHERE rule_key = '${KEY}'; DELETE FROM rule_overrides WHERE rule_key = '${KEY}';`);
    const manager = await login("helena.duarte@uvs.example");
    const seeded = await api(`/api/rules/${KEY}`, {
      method: "PATCH",
      token: manager.token,
      body: { value: SEEDED },
    });
    if (seeded.status !== 200) throw new Error(`seed rule: ${seeded.status}`);
    return { token: manager.token };
  },

  async act(app, action) {
    return api(`/api/rules/${KEY}`, {
      method: "PATCH",
      token: app.token,
      body: { value: String(action.value) },
    });
  },

  async observe(app) {
    const [rules, history] = await Promise.all([
      api("/api/rules", { token: app.token }),
      api("/api/rules/history", { token: app.token }),
    ]);
    const rule = (rules.body as { key: string; value: string }[]).find((r) => r.key === KEY);
    return {
      initial: INITIAL,
      current: rule?.value ?? "",
      history: (history.body as { rule: string; oldValue: string; newValue: string }[])
        .filter((c) => c.rule === KEY)
        .map((c) => ({ oldValue: c.oldValue, newValue: c.newValue })),
    };
  },
});

function nextValues(current: number): number[] {
  const values: number[] = [];
  for (let d = 1; values.length < 3; d++) {
    const value = (((current - 1 + d * 7) % 50) + 50) % 50 + 1;
    if (value !== current && !values.includes(value)) values.push(value);
  }
  return values;
}

export default test<Act, undefined, { rules: typeof rulesHost }>({
  id: "rule-change-audit-chain",
  maxSteps: 4,
  concurrency: 2,
  hosts: { rules: rulesHost },
  choices(w): Choice<Act>[] {
    const current = Number(w.snapshots.rules.current || SEEDED);
    return nextValues(current).map((value) => choice<Act>({ op: "change", value }));
  },
  act(w, action) {
    w.hosts.rules.send(action);
  },
  check(w) {
    const snap = w.snapshots.rules;
    let at = snap.initial;
    // The API returns the latest change first; the audit trail must chain oldest to newest.
    for (const edge of [...snap.history].reverse()) {
      expect(edge.oldValue, "rule-history-chains-old-to-previous-new").toEqual(at);
      at = edge.newValue;
    }
    expect(at, "rule-history-ends-at-current-value").toEqual(snap.current);
  },
});
