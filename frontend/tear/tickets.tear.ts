import { assert, choice, expect, host, test, type Choice } from "@anomaly/tear/mbt";
import { api, login, sql, type HttpReply } from "./support";

type Act =
  | { op: "assign"; to: "self" | "techB" }
  | { op: "close"; by: "self" | "techB" };

interface App {
  operatorToken: string;
  technicianToken: string;
  techBToken: string;
  technicianId: string;
  techBId: string;
  bikeId: string;
  ticketId: string;
}

interface Snap {
  ticketStatus: string;
  assignedTech: "self" | "techB" | "other" | null;
  resolution: string | null;
  closedAtPresent: boolean;
  bikeState: string;
}

interface State {
  closed: boolean;
}

let fixtures: Promise<{ techBToken: string; techBId: string }> | null = null;

function ensureTechB(): Promise<{ techBToken: string; techBId: string }> {
  if (!fixtures) {
    fixtures = (async () => {
      sql(`
        INSERT INTO app_users (id, email, password_hash, full_name, role, user_group, enabled)
        SELECT 'tear-tech-b', 'tear.tech.b@uvs.example', password_hash, 'Tear Tech B', 'TECHNICIAN', 'STAFF', true
        FROM app_users WHERE email = 'bruno.matias@uvs.example'
        ON CONFLICT (id) DO NOTHING;
      `);
      const logged = await login("tear.tech.b@uvs.example");
      return { techBToken: logged.token, techBId: logged.id };
    })();
  }
  return fixtures;
}

const ticketHost = host<App, Act, HttpReply, Snap>({
  async open() {
    const operator = await login("sofia.martins@uvs.example");
    const technician = await login("bruno.matias@uvs.example");
    const techB = await ensureTechB();
    const suffix = crypto.randomUUID().slice(0, 12);
    const terminal = await api("/api/terminals", {
      method: "POST",
      token: operator.token,
      body: { name: `Tear-T-${suffix}`, docks: 1, latitude: 40.63, longitude: -8.65 },
    });
    if (terminal.status !== 201) throw new Error(`terminal: ${terminal.status}`);
    const bike = await api("/api/bikes", {
      method: "POST",
      token: operator.token,
      body: {
        frameNumber: `TEAR-${suffix}`,
        type: "E_BIKE",
        usage: "SHORT",
        terminalId: terminal.body.id,
      },
    });
    if (bike.status !== 201) throw new Error(`bike: ${bike.status}`);
    const ticket = await api("/api/tickets", {
      method: "POST",
      token: operator.token,
      body: { bikeId: bike.body.id, severity: "NORMAL", description: "tear-fault" },
    });
    if (ticket.status !== 201) throw new Error(`ticket: ${ticket.status}`);
    const assigned = await api(`/api/tickets/${ticket.body.id}/assignee`, {
      method: "PATCH",
      token: operator.token,
      body: { technicianId: technician.id },
    });
    if (assigned.status !== 200) throw new Error(`assign: ${assigned.status}`);
    return {
      operatorToken: operator.token,
      technicianToken: technician.token,
      techBToken: techB.techBToken,
      technicianId: technician.id,
      techBId: techB.techBId,
      bikeId: bike.body.id,
      ticketId: ticket.body.id,
    };
  },

  async act(app, action) {
    const result = action.op === "assign"
      ? await api(`/api/tickets/${app.ticketId}/assignee`, {
          method: "PATCH",
          token: app.operatorToken,
          body: { technicianId: action.to === "self" ? app.technicianId : app.techBId },
        })
      : await api(`/api/tickets/${app.ticketId}/close`, {
          method: "PATCH",
          token: action.by === "self" ? app.technicianToken : app.techBToken,
          body: { resolution: "fixed" },
        });
    return { status: result.status, body: { ticketStatus: result.body?.status ?? null } };
  },

  async observe(app) {
    const [ticket, bike] = await Promise.all([
      api(`/api/tickets/${app.ticketId}`, { token: app.operatorToken }),
      api(`/api/bikes/${app.bikeId}`, { token: app.operatorToken }),
    ]);
    const assigned = ticket.body.assignedTechnicianId;
    return {
      ticketStatus: ticket.body.status,
      assignedTech:
        assigned === app.technicianId ? "self" : assigned === app.techBId ? "techB" : assigned ? "other" : null,
      resolution: ticket.body.resolution,
      closedAtPresent: ticket.body.closedAt !== null,
      bikeState: bike.body.state,
    };
  },
});

export default test<Act, State, { tickets: typeof ticketHost }>({
  id: "maintenance-ticket-close-vs-assign",
  maxSteps: 4,
  concurrency: 2,
  hosts: { tickets: ticketHost },
  state: () => ({ closed: false }),
  choices(): Choice<Act>[] {
    return [
      choice<Act>({ op: "close", by: "self" }, 3),
      choice<Act>({ op: "assign", to: "techB" }, 3),
      choice<Act>({ op: "assign", to: "self" }),
      choice<Act>({ op: "close", by: "techB" }),
    ];
  },
  act(w, action) {
    w.hosts.tickets.send(action);
  },
  reply(w, sent, reply) {
    const r = reply as HttpReply;
    if (sent.action.op === "close" && r.status === 200) {
      w.state.closed = true;
    }
  },
  check(w) {
    const snap = w.snapshots.tickets;
    if (w.state.closed) {
      expect(snap.ticketStatus, "closed-ticket-stays-closed").toEqual("CLOSED");
      assert(snap.closedAtPresent, "closed-ticket-keeps-closed-at");
      expect(snap.resolution, "closed-ticket-keeps-resolution").toEqual("fixed");
    }
    if (snap.ticketStatus !== "CLOSED") {
      assert(snap.bikeState !== "AVAILABLE", "open-ticket-keeps-bike-out-of-service");
    }
    if (snap.ticketStatus === "OPEN" || snap.ticketStatus === "ASSIGNED") {
      expect(snap.resolution, "open-ticket-has-no-resolution").toEqual(null);
      assert(!snap.closedAtPresent, "open-ticket-has-no-closed-at");
    }
  },
});
