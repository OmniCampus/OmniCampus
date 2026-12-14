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
  frameNumber: string
  endDate: string
  daysLate: number
  fine: number
  refund: number
  status: string
}

/** Each part is null until it is loaded, so one that fails never hides the others. */
interface Loaded {
  dashboard: Dashboard | null
  notCharging: NotChargingDock[] | null
  lateReturns: LateReturn[] | null
}

const NOTHING: Loaded = { dashboard: null, notCharging: null, lateReturns: null }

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
  const [loaded, setLoaded] = useState<Loaded>(NOTHING)
  const [errors, setErrors] = useState<string[]>([])
  const [busy, setBusy] = useState(false)

  const load = useCallback(async () => {
    setBusy(true)
    const failed: string[] = []
    async function part<K extends keyof Loaded>(key: K, name: string, path: string) {
      try {
        const value = await api<Loaded[K]>(path)
        setLoaded((current) => ({ ...current, [key]: value }))
      } catch (e) {
        failed.push(`${name}: ${(e as Error).message}`)
      }
    }
    await Promise.all([
      part('dashboard', 'Fleet', '/api/operator/fleet-dashboard'),
      part('notCharging', 'Docks not charging', '/api/operator/not-charging-docks'),
      part('lateReturns', 'Plan bikes still out', '/api/operator/late-returns'),
    ])
    setErrors(failed)
    setBusy(false)
  }, [])

  useEffect(() => {
    void load()
  }, [load])

  return (
    <Layout title="Dashboard">
      <header className="page-head">
        <div>
          <h1>Fleet dashboard</h1>
          <p className="lede">{loaded.dashboard ? `As it was on ${when(loaded.dashboard.generatedAt)}.` : 'The fleet as it is now.'}</p>
        </div>
        <div className="actions">
          <button className="btn btn-ghost" type="button" disabled={busy} onClick={() => void load()}>Refresh</button>
        </div>
      </header>

      {errors.length > 0 && <p className="alert" role="alert">Not loaded. {errors.sort().join('. ')}</p>}
      {!loaded.dashboard && errors.length === 0 && <p className="status" role="status">Loading the dashboard…</p>}
      <div className="stack">
        {loaded.dashboard && <FleetPanels dashboard={loaded.dashboard} />}
        {loaded.lateReturns && <LateReturns lateReturns={loaded.lateReturns} />}
        {loaded.notCharging && <NotCharging docks={loaded.notCharging} />}
        {loaded.dashboard && <BikePanels dashboard={loaded.dashboard} />}
      </div>
    </Layout>
  )
}

function FleetPanels({ dashboard }: { dashboard: Dashboard }) {
  const overdue = (deadline: string) => Date.parse(deadline) < Date.parse(dashboard.generatedAt)
  return (
    <>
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
    </>
  )
}

function LateReturns({ lateReturns }: { lateReturns: LateReturn[] }) {
  return (
    <ListPanel id="late-heading" title="Plan bikes still out" empty="Every plan bike is back."
      columns={['Bike', 'Plan ended', 'Days late', 'Fine now', 'Deposit left', 'Plan']}
      rows={lateReturns.map((late) => ({
        key: late.planId,
        cells: [late.frameNumber, late.endDate, late.daysLate, money(late.fine), money(late.refund), words(late.status)],
      }))} />
  )
}

function NotCharging({ docks }: { docks: NotChargingDock[] }) {
  return (
    <ListPanel id="charging-heading" title="Docks not charging" empty="Every dock with a bike is charging it."
      columns={['Terminal', 'Bike', 'Battery', 'Unchanged since']}
      rows={docks.map((dock) => ({
        key: dock.bikeId,
        cells: [dock.terminalName, dock.frameNumber, dock.batteryPct === null ? 'unknown' : `${dock.batteryPct}%`,
          dock.batteryUnchangedSince ? when(dock.batteryUnchangedSince) : 'unknown'],
      }))} />
  )
}

function BikePanels({ dashboard }: { dashboard: Dashboard }) {
  return (
    <>
      <ListPanel id="battery-heading" title={`Battery below ${dashboard.batteryThreshold}%`}
        empty="Every short-use bike has enough battery." columns={['Bike', 'Battery']}
        rows={dashboard.belowReservationThreshold.map((bike) => ({ key: bike.id, cells: [bike.frameNumber, `${bike.batteryPct}%`] }))} />
      <ListPanel id="stale-heading" title="No recent telemetry" empty="Every bike reported recently."
        columns={['Bike', 'Last report']}
        rows={dashboard.staleTelemetry.map((bike) => ({
          key: bike.id, cells: [bike.frameNumber, bike.lastTelemetryAt ? when(bike.lastTelemetryAt) : 'never'],
        }))} />
    </>
  )
}
