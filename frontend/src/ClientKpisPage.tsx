import { FormEvent, Fragment, useCallback, useEffect, useState } from 'react'
import { api } from './api'
import Layout from './Layout'
import TechnologyMetrics from './TechnologyMetrics'

interface Utilization {
  date: string
  bikeType: string
  shortUseInUsePercent: number | null
  planBikes: number
  planBikesHeld: number
}

interface AvailabilityDay {
  date: string
  maintenanceHours: number
  percent: number | null
}

interface Kpis {
  from: string
  to: string
  utilization: Utilization[]
  availability: { targetPercent: number, overallPercent: number | null, met: boolean | null, days: AvailabilityDay[] }
  usesPerDay: { date: string, terminal: string, rides: number }[]
  activePlansNow: { planType: string, plans: number }[]
  waitingListNow: { planType: string, tier: number, requests: number }[]
  repairs: { closed: number, meanMinutes: number | null, p90Minutes: number | null, withinSlaPercent: number | null }
  fines: { issued: number, issuedAmount: number, paid: number }
}

function words(value: string): string {
  return value.toLowerCase().replace(/_/g, ' ')
}

function percent(value: number | null): string {
  return value === null ? 'no data' : `${Number(value).toFixed(1)}%`
}

/** Minutes as hours and minutes, or that there is no data. */
function duration(minutes: number | null): string {
  if (minutes === null) {
    return 'no data'
  }
  return minutes < 60 ? `${minutes} min` : `${Math.floor(minutes / 60)} h ${minutes % 60} min`
}

function total(counts: number[]): number {
  return counts.reduce((sum, count) => sum + count, 0)
}

/** SCRUM-83: the business KPIs of a range of days, computed by the server from recorded events (BR-34). */
export default function ClientKpisPage() {
  const [kpis, setKpis] = useState<Kpis | null>(null)
  const [from, setFrom] = useState('')
  const [to, setTo] = useState('')
  const [error, setError] = useState<string | null>(null)
  const [busy, setBusy] = useState(false)

  const load = useCallback(async (range: string) => {
    setBusy(true)
    try {
      const loaded = await api<Kpis>(`/api/kpis/business${range}`)
      setKpis(loaded)
      setFrom(loaded.from)
      setTo(loaded.to)
      setError(null)
    } catch (e) {
      setError((e as Error).message)
    } finally {
      setBusy(false)
    }
  }, [])

  // Without a range the server chooses the last days, so the default is not repeated here.
  useEffect(() => {
    void load('')
  }, [load])

  function submit(event: FormEvent) {
    event.preventDefault()
    void load(`?${new URLSearchParams({ from, to })}`)
  }

  return (
    <Layout title="KPIs">
      <header className="page-head">
        <div>
          <h1>KPIs</h1>
          <p className="lede">How the service is used and kept, computed from what was recorded.</p>
        </div>
      </header>

      {error && <p className="alert" role="alert">Error: {error}</p>}
      {!kpis && !error && <p className="status" role="status">Loading the KPIs…</p>}

      <div className="stack">
        <section className="panel" aria-labelledby="range-heading">
          <div className="panel-head"><h2 id="range-heading">Days</h2><span>Both included</span></div>
          <form className="section-body form-grid" onSubmit={submit}>
            <div className="field-row">
              <div className="field">
                <label htmlFor="kpi-from">From</label>
                <input id="kpi-from" type="date" required value={from} onChange={(e) => setFrom(e.target.value)} />
              </div>
              <div className="field">
                <label htmlFor="kpi-to">To</label>
                <input id="kpi-to" type="date" required value={to} onChange={(e) => setTo(e.target.value)} />
              </div>
            </div>
            <div className="actions">
              <button className="btn btn-primary" type="submit" disabled={busy}>Show these days</button>
            </div>
          </form>
        </section>
        {kpis && <Figures kpis={kpis} />}
        <TechnologyMetrics />
      </div>
    </Layout>
  )
}

function Figures({ kpis }: { kpis: Kpis }) {
  const { availability, repairs, fines } = kpis
  const types = [...new Set(kpis.utilization.map((each) => each.bikeType))]
  const terminals = [...new Set(kpis.usesPerDay.map((each) => each.terminal))].sort()
  const used = new Map(kpis.utilization.map((each) => [`${each.date} ${each.bikeType}`, each]))
  const target = availability.met === null ? 'no data' : availability.met ? 'target met' : 'below the target'
  return (
    <>
      <section className="panel" aria-labelledby="summary-heading">
        <div className="panel-head"><h2 id="summary-heading">Summary</h2><span>{kpis.from} to {kpis.to}</span></div>
        <dl className="kv section-body">
          <dt>Availability</dt>
          <dd>
            {percent(availability.overallPercent)} of fleet time, target {availability.targetPercent}%:{' '}
            <span className={availability.met === false ? 'state state-danger' : 'state'}>{target}</span>
          </dd>
          <dt>Rides</dt>
          <dd>{total(kpis.usesPerDay.map((each) => each.rides))}</dd>
          <dt>Repairs</dt>
          <dd>
            {repairs.closed === 0 ? 'none closed' : `${repairs.closed} closed, ${percent(repairs.withinSlaPercent)} within the SLA; `
              + `mean ${duration(repairs.meanMinutes)}, 90% within ${duration(repairs.p90Minutes)}`}
          </dd>
          <dt>Fines</dt>
          <dd>{fines.issued} issued, {Number(fines.issuedAmount).toFixed(2)} EUR, {fines.paid} paid</dd>
          <dt>Plans now</dt>
          <dd>{kpis.activePlansNow.map((each) => `${each.plans} ${words(each.planType)}`).join(', ') || 'no active plan'}</dd>
          <dt>Waiting now</dt>
          <dd>
            {kpis.waitingListNow.map((each) => `${each.requests} for ${words(each.planType)} in tier ${each.tier}`).join(', ')
              || 'nobody is waiting'}
          </dd>
        </dl>
      </section>

      <section className="panel" aria-labelledby="days-heading">
        <div className="panel-head"><h2 id="days-heading">Day by day</h2><span>Per bike type</span></div>
        <div className="table-wrap">
          <table aria-labelledby="days-heading">
            <thead>
              <tr>
                <th scope="col">Day</th>
                <th scope="col">Available</th>
                <th scope="col">In maintenance</th>
                {types.map((type) => (
                  <Fragment key={type}>
                    <th scope="col">{words(type)}, time in use</th>
                    <th scope="col">{words(type)}, plan bikes held</th>
                  </Fragment>
                ))}
              </tr>
            </thead>
            <tbody>
              {availability.days.map((day) => (
                <tr key={day.date}>
                  <td>{day.date}</td>
                  <td>{percent(day.percent)}</td>
                  <td>{day.maintenanceHours} h</td>
                  {types.map((type) => {
                    const each = used.get(`${day.date} ${type}`)
                    return (
                      <Fragment key={type}>
                        <td>{each ? percent(each.shortUseInUsePercent) : 'no data'}</td>
                        <td>{each ? `${each.planBikesHeld} of ${each.planBikes}` : 'no data'}</td>
                      </Fragment>
                    )
                  })}
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      </section>

      <section className="panel" aria-labelledby="uses-heading">
        <div className="panel-head"><h2 id="uses-heading">Rides by terminal</h2><span>Where they started</span></div>
        {terminals.length === 0 ? <p className="empty">No ride started on these days.</p> : (
          <div className="table-wrap">
            <table aria-labelledby="uses-heading">
              <thead><tr><th scope="col">Terminal</th><th scope="col">Rides</th></tr></thead>
              <tbody>
                {terminals.map((terminal) => (
                  <tr key={terminal}>
                    <td>{terminal}</td>
                    <td>{total(kpis.usesPerDay.filter((each) => each.terminal === terminal).map((each) => each.rides))}</td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        )}
      </section>
    </>
  )
}
