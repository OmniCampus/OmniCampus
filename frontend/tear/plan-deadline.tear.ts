import { choice, expect, host, test, type Choice } from "@anomaly/tear/mbt";
import { api, login, sql, type HttpReply } from "./support";

type Act = { op: "pay" };

interface App {
  userToken: string;
  operatorToken: string;
  planId: string;
  bikeId: string;
}

interface Snap {
  status: string;
  bikeState: string;
}

const deadlineHost = host<App, Act, HttpReply, Snap>({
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
      body: { name: `Tear-D-${suffix}`, docks: 5, latitude: 40.63, longitude: -8.65 },
    });
    if (terminal.status !== 201) throw new Error(`terminal: ${terminal.status}`);
    const bike = await api("/api/bikes", {
      method: "POST",
      token: operator.token,
      body: { frameNumber: `TEAR-D-${suffix}`, type: "E_BIKE", usage: "PLAN", terminalId: terminal.body.id },
    });
    if (bike.status !== 201) throw new Error(`bike: ${bike.status}`);
    const activated = await api(`/api/bikes/${bike.body.id}/activate`, { method: "PATCH", token: operator.token });
    if (activated.status !== 200) throw new Error(`activate: ${activated.status}`);

    const registered = await api("/api/auth/register", {
      method: "POST",
      body: { email: `tear.deadline.${suffix}@uvs.example`, password: "password123", fullName: "Tear Deadline" },
    });
    if (registered.status !== 201) throw new Error(`register: ${registered.status}`);
    const userToken = registered.body.token;
    const card = await api("/api/me/payment-card", {
      method: "PUT",
      token: userToken,
      body: { cardToken: "tok_tear" },
    });
    if (card.status !== 204) throw new Error(`card: ${card.status}`);
    const subscription = await api("/api/plans", {
      method: "POST",
      token: userToken,
      body: { planType: "MONTH", bikeType: "E_BIKE" },
    });
    if (subscription.status !== 201 || subscription.body.outcome !== "PENDING_PAYMENT") {
      throw new Error(`subscribe: ${subscription.status} ${JSON.stringify(subscription.body)}`);
    }
    const planId = subscription.body.plan.id;
    sql(`UPDATE rental_plans SET payment_expires_at = now() - interval '1 minute' WHERE id = '${planId}';`);
    return { userToken, operatorToken: operator.token, planId, bikeId: bike.body.id };
  },

  async act(app) {
    const r = await api(`/api/plans/${app.planId}/payment`, { method: "POST", token: app.userToken });
    return { status: r.status, body: r.body ? { status: r.body.status ?? null } : null };
  },

  async observe(app) {
    const [plans, bike] = await Promise.all([
      api("/api/plans", { token: app.userToken }),
      api(`/api/bikes/${app.bikeId}`, { token: app.operatorToken }),
    ]);
    const plan = (plans.body as { id: string; status: string }[]).find((p) => p.id === app.planId);
    return { status: plan?.status ?? "MISSING", bikeState: bike.body.state };
  },
});

export default test<Act, { attempted: boolean }, { deadline: typeof deadlineHost }>({
  id: "expired-payment-deadline-cannot-activate",
  maxSteps: 1,
  hosts: { deadline: deadlineHost },
  state: () => ({ attempted: false }),
  choices(): Choice<Act>[] {
    return [choice<Act>({ op: "pay" })];
  },
  act(w, action) {
    w.state.attempted = true;
    w.hosts.deadline.send(action);
  },
  check(w) {
    if (!w.state.attempted) return;
    expect(w.snapshots.deadline.status, "expired-payment-deadline-cannot-activate").toEqual("EXPIRED");
    expect(w.snapshots.deadline.bikeState, "expired-payment-deadline-frees-bike").toEqual("AVAILABLE");
  },
});
