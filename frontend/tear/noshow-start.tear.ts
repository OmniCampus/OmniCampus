import { assert, choice, host, test, type Choice } from "@anomaly/tear/mbt";
import { api, login, sql, type HttpReply } from "./support";

type Act = { op: "start" };

interface App {
  userToken: string;
  bikeId: string;
}

interface Snap {
  unpaidFines: number;
  rideInProgress: boolean;
}

const noShowHost = host<App, Act, HttpReply, Snap>({
  async open() {
    const operator = await login("sofia.martins@uvs.example");
    const manager = await login("helena.duarte@uvs.example");
    const rule = await api("/api/rules/no-show-fine-from", {
      method: "PATCH",
      token: manager.token,
      body: { value: "1" },
    });
    if (rule.status !== 200) throw new Error(`rule: ${rule.status}`);

    const suffix = crypto.randomUUID().slice(0, 12);
    const terminal = await api("/api/terminals", {
      method: "POST",
      token: operator.token,
      body: { name: `Tear-N-${suffix}`, docks: 5, latitude: 40.63, longitude: -8.65 },
    });
    if (terminal.status !== 201) throw new Error(`terminal: ${terminal.status}`);
    const bike = await api("/api/bikes", {
      method: "POST",
      token: operator.token,
      body: { frameNumber: `TEAR-N-${suffix}`, type: "E_BIKE", usage: "SHORT", terminalId: terminal.body.id },
    });
    if (bike.status !== 201) throw new Error(`bike: ${bike.status}`);
    const activated = await api(`/api/bikes/${bike.body.id}/activate`, { method: "PATCH", token: operator.token });
    if (activated.status !== 200) throw new Error(`activate: ${activated.status}`);
    sql(`UPDATE bikes SET last_telemetry_at = now(), battery_pct = 80 WHERE id = '${bike.body.id}';`);

    const registered = await api("/api/auth/register", {
      method: "POST",
      body: {
        email: `tear.noshow.${suffix}@uvs.example`,
        password: "password123",
        fullName: "Tear NoShow",
      },
    });
    if (registered.status !== 201) throw new Error(`register: ${registered.status}`);
    const userToken = registered.body.token;

    const now = new Date();
    const start = new Date(Date.UTC(now.getUTCFullYear(), now.getUTCMonth(), now.getUTCDate(), now.getUTCHours(),
      now.getUTCMinutes()));
    const reservation = await api("/api/reservations", {
      method: "POST",
      token: userToken,
      body: {
        bikeId: bike.body.id,
        start: start.toISOString(),
        end: new Date(start.getTime() + 60 * 60 * 1000).toISOString(),
      },
    });
    if (reservation.status !== 201) throw new Error(`reserve: ${reservation.status}`);
    // Move the reservation past the 15-minute no-show deadline, as if time had passed.
    sql(`UPDATE reservations SET start_at = now() - interval '20 minutes'
         WHERE user_id = '${registered.body.id}' AND status = 'CONFIRMED';`);
    return { userToken, bikeId: bike.body.id };
  },

  async act(app) {
    const result = await api("/api/rides", { method: "POST", token: app.userToken, body: { bikeId: app.bikeId } });
    return { status: result.status, body: { status: result.body?.status ?? null } };
  },

  async observe(app) {
    const [fines, rides] = await Promise.all([
      api("/api/fines", { token: app.userToken }),
      api("/api/rides", { token: app.userToken }),
    ]);
    return {
      unpaidFines: (fines.body as { status: string }[]).filter((f) => f.status === "UNPAID").length,
      rideInProgress: (rides.body as { status: string }[]).some((r) => r.status === "IN_PROGRESS"),
    };
  },
});

export default test<Act, undefined, { noShow: typeof noShowHost }>({
  id: "no-show-fine-blocks-ride-start",
  maxSteps: 1,
  hosts: { noShow: noShowHost },
  choices(): Choice<Act>[] {
    return [choice<Act>({ op: "start" })];
  },
  act(w, action) {
    w.hosts.noShow.send(action);
  },
  check(w) {
    const snap = w.snapshots.noShow;
    assert(!(snap.unpaidFines > 0 && snap.rideInProgress), "unpaid-fine-blocks-ride-start");
  },
});
