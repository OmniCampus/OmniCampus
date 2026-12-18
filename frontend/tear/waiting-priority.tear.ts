import { assert, choice, expect, host, test, type Choice } from "@anomaly/tear/mbt";
import { api, login, sql, type HttpReply } from "./support";

type Act = { op: "activate" } | { op: "subscribeB" };

interface App {
  operatorToken: string;
  aToken: string;
  bToken: string;
  bikeId: string;
}

interface Snap {
  aStatus: string | null;
  bStatus: string | null;
  bikeState: string;
}

const priorityHost = host<App, Act, HttpReply, Snap>({
  async open() {
    sql(`
      UPDATE bikes SET state = 'MAINTENANCE'
        WHERE id IN (SELECT offered_bike_id FROM waiting_list_requests
                     WHERE bike_type = 'E_BIKE' AND status = 'OFFERED');
      UPDATE waiting_list_requests
        SET status = 'EXPIRED', offered_bike_id = NULL, offer_expires_at = NULL
        WHERE bike_type = 'E_BIKE' AND status = 'OFFERED';
      UPDATE bikes SET state = 'MAINTENANCE'
        WHERE bike_usage = 'PLAN' AND type = 'E_BIKE' AND state = 'AVAILABLE';
      DELETE FROM waiting_list_requests WHERE bike_type = 'E_BIKE' AND status = 'WAITING';
    `);
    const operator = await login("sofia.martins@uvs.example");
    const suffix = crypto.randomUUID().slice(0, 12);
    const terminal = await api("/api/terminals", {
      method: "POST",
      token: operator.token,
      body: { name: `Tear-W-${suffix}`, docks: 5, latitude: 40.63, longitude: -8.65 },
    });
    if (terminal.status !== 201) throw new Error(`terminal: ${terminal.status}`);
    const bike = await api("/api/bikes", {
      method: "POST",
      token: operator.token,
      body: { frameNumber: `TEAR-W-${suffix}`, type: "E_BIKE", usage: "PLAN", terminalId: terminal.body.id },
    });
    if (bike.status !== 201) throw new Error(`bike: ${bike.status}`);

    const register = async (label: string, group?: string) => {
      const r = await api("/api/auth/register", {
        method: "POST",
        body: {
          email: `tear.${label}.${suffix}@uvs.example`,
          password: "password123",
          fullName: `Tear ${label}`,
          ...(group ? { group } : {}),
        },
      });
      if (r.status !== 201) throw new Error(`register ${label}: ${r.status}`);
      return r.body.token as string;
    };
    const aToken = await register("prioritya");
    const bToken = await register("priorityb", "STAFF");
    const subscription = await api("/api/plans", {
      method: "POST",
      token: aToken,
      body: { planType: "MONTH", bikeType: "E_BIKE" },
    });
    if (subscription.status !== 201 || subscription.body.outcome !== "WAITING") {
      throw new Error(`subscribe A: ${subscription.status} ${JSON.stringify(subscription.body)}`);
    }
    return { operatorToken: operator.token, aToken, bToken, bikeId: bike.body.id };
  },

  async act(app, action) {
    const result = action.op === "activate"
      ? await api(`/api/bikes/${app.bikeId}/activate`, { method: "PATCH", token: app.operatorToken })
      : await api("/api/plans", {
          method: "POST",
          token: app.bToken,
          body: { planType: "MONTH", bikeType: "E_BIKE" },
        });
    return { status: result.status, body: null };
  },

  async observe(app) {
    const [requestsA, requestsB, bike] = await Promise.all([
      api("/api/waiting-list-requests", { token: app.aToken }),
      api("/api/waiting-list-requests", { token: app.bToken }),
      api(`/api/bikes/${app.bikeId}`, { token: app.operatorToken }),
    ]);
    return {
      aStatus: requestsA.body[0]?.status ?? null,
      bStatus: requestsB.body[0]?.status ?? null,
      bikeState: bike.body.state,
    };
  },
});

export default test<Act, undefined, { priority: typeof priorityHost }>({
  id: "waiting-list-priority-race",
  maxSteps: 1,
  concurrency: 2,
  hosts: { priority: priorityHost },
  choices(): Choice<Act>[] {
    return [choice<Act>({ op: "activate" }, 2), choice<Act>({ op: "subscribeB" }, 2)];
  },
  act(w, action) {
    w.hosts.priority.send(action);
  },
  check(w) {
    const s = w.snapshots.priority;
    assert(!(s.bStatus === "OFFERED" && s.aStatus !== "OFFERED"), "higher-priority-applicant-offered-first");
    if (s.bikeState === "RESERVED") {
      expect(s.aStatus, "offered-bike-goes-to-the-head").toEqual("OFFERED");
    }
  },
});
