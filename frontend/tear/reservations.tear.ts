import { assert, choice, expect, host, test, type Choice } from "@anomaly/tear/mbt";
import { api, login, sql, type HttpReply } from "./support";

type User = "a" | "b";
type Act =
  | { op: "reserve"; user: User }
  | { op: "start"; user: User }
  | { op: "cancel"; user: User }
  | { op: "end"; user: User };

interface App {
  operatorToken: string;
  users: Record<User, { token: string; id: string }>;
  bikeId: string;
  terminalId: string;
}

interface Snap {
  bikeState: string;
  a: { hasConfirmed: boolean; hasInProgressRide: boolean };
  b: { hasConfirmed: boolean; hasInProgressRide: boolean };
}

function reservationTimes(): { start: string; end: string } {
  const now = new Date();
  const start = new Date(Date.UTC(now.getUTCFullYear(), now.getUTCMonth(), now.getUTCDate(), now.getUTCHours(),
    now.getUTCMinutes()));
  return { start: start.toISOString(), end: new Date(start.getTime() + 60 * 60 * 1000).toISOString() };
}

const ridesHost = host<App, Act, HttpReply, Snap>({
  async open() {
    const operator = await login("sofia.martins@uvs.example");
    const suffix = crypto.randomUUID().slice(0, 12);
    const terminal = await api("/api/terminals", {
      method: "POST",
      token: operator.token,
      body: { name: `Tear-R-${suffix}`, docks: 5, latitude: 40.63, longitude: -8.65 },
    });
    if (terminal.status !== 201) throw new Error(`terminal: ${terminal.status}`);
    const bike = await api("/api/bikes", {
      method: "POST",
      token: operator.token,
      body: { frameNumber: `TEAR-R-${suffix}`, type: "E_BIKE", usage: "SHORT", terminalId: terminal.body.id },
    });
    if (bike.status !== 201) throw new Error(`bike: ${bike.status}`);
    const activated = await api(`/api/bikes/${bike.body.id}/activate`, { method: "PATCH", token: operator.token });
    if (activated.status !== 200) throw new Error(`activate: ${activated.status}`);
    sql(`UPDATE bikes SET last_telemetry_at = now(), battery_pct = 80 WHERE id = '${bike.body.id}';`);
    const users = {} as App["users"];
    for (const user of ["a", "b"] as User[]) {
      const registered = await api("/api/auth/register", {
        method: "POST",
        body: {
          email: `tear.${user}.${suffix}@uvs.example`,
          password: "password123",
          fullName: `Tear User ${user.toUpperCase()}`,
        },
      });
      if (registered.status !== 201) throw new Error(`register ${user}: ${registered.status}`);
      users[user] = { token: registered.body.token, id: registered.body.id };
    }
    return { operatorToken: operator.token, users, bikeId: bike.body.id, terminalId: terminal.body.id };
  },

  async act(app, action) {
    const { token } = app.users[action.user];
    let result: HttpReply;
    if (action.op === "reserve") {
      result = await api("/api/reservations", {
        method: "POST",
        token,
        body: { bikeId: app.bikeId, ...reservationTimes() },
      });
    } else if (action.op === "start") {
      result = await api("/api/rides", { method: "POST", token, body: { bikeId: app.bikeId } });
    } else if (action.op === "cancel") {
      const reservations = await api("/api/reservations", { token });
      const confirmed = (reservations.body as any[]).find((r) => r.status === "CONFIRMED");
      result = confirmed
        ? await api(`/api/reservations/${confirmed.id}/cancel`, { method: "POST", token })
        : { status: 0, body: null };
    } else {
      const rides = await api("/api/rides", { token });
      const active = (rides.body as any[]).find((r) => r.status === "IN_PROGRESS");
      result = active
        ? await api(`/api/rides/${active.id}`, { method: "PATCH", token, body: { terminalId: app.terminalId } })
        : { status: 0, body: null };
    }
    return { status: result.status, body: null };
  },

  async observe(app) {
    const [bike, resA, resB, rideA, rideB] = await Promise.all([
      api(`/api/bikes/${app.bikeId}`, { token: app.operatorToken }),
      api("/api/reservations", { token: app.users.a.token }),
      api("/api/reservations", { token: app.users.b.token }),
      api("/api/rides", { token: app.users.a.token }),
      api("/api/rides", { token: app.users.b.token }),
    ]);
    const state = (reservations: any[], rides: any[]) => ({
      hasConfirmed: reservations.some((r) => r.status === "CONFIRMED"),
      hasInProgressRide: rides.some((r) => r.status === "IN_PROGRESS"),
    });
    return {
      bikeState: bike.body.state,
      a: state(resA.body, rideA.body),
      b: state(resB.body, rideB.body),
    };
  },
});

export default test<Act, undefined, { rides: typeof ridesHost }>({
  id: "reservation-ride-state",
  maxSteps: 6,
  concurrency: 2,
  hosts: { rides: ridesHost },
  choices(w): Choice<Act>[] {
    const s = w.snapshots.rides;
    const choices: Choice<Act>[] = [
      choice<Act>({ op: "reserve", user: "a" }, 2),
      choice<Act>({ op: "reserve", user: "b" }, 2),
      choice<Act>({ op: "start", user: "a" }, 2),
      choice<Act>({ op: "start", user: "b" }, 2),
    ];
    if (s.a.hasConfirmed) choices.push(choice<Act>({ op: "cancel", user: "a" }));
    if (s.b.hasConfirmed) choices.push(choice<Act>({ op: "cancel", user: "b" }));
    if (s.a.hasInProgressRide) choices.push(choice<Act>({ op: "end", user: "a" }));
    if (s.b.hasInProgressRide) choices.push(choice<Act>({ op: "end", user: "b" }));
    return choices;
  },
  act(w, action) {
    w.hosts.rides.send(action);
  },
  check(w) {
    const s = w.snapshots.rides;
    const confirmed = Number(s.a.hasConfirmed) + Number(s.b.hasConfirmed);
    const inProgress = Number(s.a.hasInProgressRide) + Number(s.b.hasInProgressRide);
    assert(confirmed + inProgress <= 1, "one-active-use-on-the-bike");
    assert(!(s.a.hasConfirmed && s.a.hasInProgressRide), "one-active-use-per-user-a");
    assert(!(s.b.hasConfirmed && s.b.hasInProgressRide), "one-active-use-per-user-b");
    if (s.bikeState === "IN_USE") {
      expect({ confirmed, inProgress }, "in-use-bike-has-one-ride").toEqual({ confirmed: 0, inProgress: 1 });
    } else if (s.bikeState === "RESERVED") {
      expect({ confirmed, inProgress }, "reserved-bike-has-one-reservation").toEqual({ confirmed: 1, inProgress: 0 });
    } else if (s.bikeState === "AVAILABLE") {
      expect({ confirmed, inProgress }, "available-bike-has-no-active-use").toEqual({ confirmed: 0, inProgress: 0 });
    }
  },
});
