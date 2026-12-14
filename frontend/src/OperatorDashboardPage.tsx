import { ReactNode, useCallback, useEffect, useState } from 'react'
import { api } from './api'
import Layout from './Layout'

interface StateCount {
  usage: string
  state: string
  bikes: number
}

interface TerminalStatus {
  id: string
  name: string
  active: boolean
  docks: number
  docked: number
  occupancyPercent: number
  notChargingDocks: number
  bikes: StateCount[]
}

interface BikeRow {
  id: string
  frameNumber: string
  batteryPct: number | null
  lastTelemetryAt: string | null
}

interface OpenTicket {
  id: string
  frameNumber: string
  severity: string
  status: string
  deadline: string
}

interface Dashboard {
  generatedAt: string
  batteryThreshold: number
  fleet: StateCount[]
  terminals: TerminalStatus[]
  belowReservationThreshold: BikeRow[]
  staleTelemetry: BikeRow[]
  openTickets: OpenTicket[]
}

interface NotChargingDock {
  terminalName: string
  bikeId: string
  frameNumber: string
  batteryPct: number | null
  batteryUnchangedSince: string | null
}

interface LateReturn {
  planId: string
  bikeId: string
  endDate: string
  daysLate: number
  fine: number
  refund: number
  status: string
}

interface Loaded {
  dashboard: Dashboard
  notCharging: NotChargingDock[]
  lateReturns: LateReturn[]
}

function when(instant: string): string {
  return new Date(instant).toLocaleString('en-GB', {
    dateStyle: 'medium', timeStyle: 'short', timeZone: 'Europe/Lisbon',
  })
}

function words(value: string): string {
  return value.toLowerCase().replace(/_/g, ' ')
}

function money(amount: number): string {
  return `${Number(amount).toFixed(2)} EUR`
}

const POOL: Record<string, string> = { SHORT: 'short use', PLAN: 'rental plans' }

/** One list of the dashboard: a table, or in words that there is nothing in it. */
function ListPanel({ id, title, count, empty, columns, rows }: {
  id: string, title: string, count?: number, empty: string, columns: string[], rows: { key: string, cells: ReactNode[] }[],
}) {
  return (
    <section className="panel" aria-labelledby={id}>
      <div className="panel-head"><h2 id={id}>{title}</h2><span>{count ?? rows.length}</span></div>
      {rows.length === 0 ? <p className="empty">{empty}</p> : (
        <div className="table-wrap">
          <table aria-labelledby={id}>
            <thead><tr>{columns.map((column) => <th scope="col" key={column}>{column}</th>)}</tr></thead>
            <tbody>
              {rows.map((row) => (
                <tr key={row.key}>{row.cells.map((cell, index) => <td key={columns[index]}>{cell}</td>)}</tr>
              ))}
            </tbody>
          </table>
        </div>
      )}
    </section>
  )
}

/** SCRUM-73: the fleet at a glance, with the docks not charging (BR-10) and the plan bikes still out (BR-20). */
export default function OperatorDashboardPage() {
  const [loaded, setLoaded] = useState<Loaded | null>(null)
  const [error, setError] = useState<string | null>(null)
  const [busy, setBusy] = useState(false)

  const load = useCallback(async () => {
    setBusy(true)
    try {
      const [dashboard, notCharging, lateReturns] = await Promise.all([
        api<Dashboard>('/api/operator/fleet-dashboard'),
        api<NotChargingDock[]>('/api/operator/not-charging-docks'),
        api<LateReturn[]>('/api/operator/late-returns'),
      ])
      setLoaded({ dashboard, notCharging, lateReturns })
      setError(null)
    } catch (e) {
      setError((e as Error).message)
    } finally {
      setBusy(false)
    }
  }, [])

  useEffect(() => {
    void load()
  }, [load])

  return (
    <Layout title="Dashboard">
      <header className="page-head">
        <div>
          <h1>Fleet dashboard</h1>
          <p className="lede">{loaded ? `As it was on ${when(loaded.dashboard.generatedAt)}.` : 'The fleet as it is now.'}</p>
        </div>
        <div className="actions">
          <button className="btn btn-ghost" type="button" disabled={busy} onClick={() => void load()}>Refresh</button>
        </div>
      </header>

      {error && <p className="alert" role="alert">Error: {error}</p>}
      {!loaded && !error && <p className="status" role="status">Loading the dashboard…</p>}
      {loaded && <Panels {...loaded} />}
    </Layout>
  )
}

function Panels({ dashboard, notCharging, lateReturns }: Loaded) {
  const overdue = (deadline: string) => Date.parse(deadline) < Date.parse(dashboard.generatedAt)
  return (
    <div className="stack">
      <ListPanel id="fleet-heading" title="Bikes by state"
        count={dashboard.fleet.reduce((total, each) => total + each.bikes, 0)} empty="No bike is registered."
        columns={['Used for', 'State', 'Bikes']}
        rows={dashboard.fleet.map((count) => ({
          key: `${count.usage}-${count.state}`, cells: [POOL[count.usage] ?? words(count.usage), words(count.state), count.bikes],
        }))} />
      <ListPanel id="terminals-heading" title="Terminals" empty="No terminal is registered."
        columns={['Terminal', 'Docks taken', 'Occupancy', 'Bikes', 'Not charging']}
        rows={dashboard.terminals.map((terminal) => ({
          key: terminal.id,
          cells: [
            terminal.active ? terminal.name : `${terminal.name} (inactive)`,
            `${terminal.docked} of ${terminal.docks}`,
            `${Number(terminal.occupancyPercent).toFixed(0)}%`,
            terminal.bikes.map((count) => `${count.bikes} ${words(count.state)} (${POOL[count.usage] ?? words(count.usage)})`)
              .join(', ') || 'none',
            terminal.notChargingDocks,
          ],
        }))} />
      <ListPanel id="tickets-heading" title="Open tickets" empty="No ticket is open."
        columns={['Bike', 'Severity', 'Status', 'Deadline']}
        rows={dashboard.openTickets.map((ticket) => ({
          key: ticket.id,
          cells: [ticket.frameNumber, words(ticket.severity), words(ticket.status),
            overdue(ticket.deadline)
              ? <span className="state state-danger">{when(ticket.deadline)}, overdue</span>
              : when(ticket.deadline)],
        }))} />
      <ListPanel id="late-heading" title="Plan bikes still out" empty="Every plan bike is back."
        columns={['Bike', 'Plan ended', 'Days late', 'Fine now', 'Deposit left', 'Plan']}
        rows={lateReturns.map((late) => ({
          key: late.planId,
          cells: [late.bikeId, late.endDate, late.daysLate, money(late.fine), money(late.refund), words(late.status)],
        }))} />
      <ListPanel id="charging-heading" title="Docks not charging" empty="Every dock with a bike is charging it."
        columns={['Terminal', 'Bike', 'Battery', 'Unchanged since']}
        rows={notCharging.map((dock) => ({
          key: dock.bikeId,
          cells: [dock.terminalName, dock.frameNumber, dock.batteryPct === null ? 'unknown' : `${dock.batteryPct}%`,
            dock.batteryUnchangedSince ? when(dock.batteryUnchangedSince) : 'unknown'],
        }))} />
      <ListPanel id="battery-heading" title={`Battery below ${dashboard.batteryThreshold}%`}
        empty="Every short-use bike has enough battery." columns={['Bike', 'Battery']}
        rows={dashboard.belowReservationThreshold.map((bike) => ({ key: bike.id, cells: [bike.frameNumber, `${bike.batteryPct}%`] }))} />
      <ListPanel id="stale-heading" title="No recent telemetry" empty="Every bike reported recently."
        columns={['Bike', 'Last report']}
        rows={dashboard.staleTelemetry.map((bike) => ({
          key: bike.id, cells: [bike.frameNumber, bike.lastTelemetryAt ? when(bike.lastTelemetryAt) : 'never'],
        }))} />
    </div>
  )
}
