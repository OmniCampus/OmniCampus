import { FormEvent, useCallback, useEffect, useState } from 'react'
import { Link, useSearchParams } from 'react-router-dom'
import { api } from './api'
import Layout from './Layout'

interface Report {
  ticketId: string
  bikeId: string
  frameNumber: string
  category: string
  description: string | null
  severity: 'HIGH' | 'NORMAL'
  status: 'OPEN' | 'ASSIGNED' | 'CLOSED'
  reportedAt: string
}

/** The part of the activity that says which bikes the user has. */
interface Activity {
  current: { bikeId: string, frameNumber: string } | null
  plan: { bikeId: string, frameNumber: string } | null
}

interface DockedBike {
  id: string
  frameNumber: string
}

interface BikeChoice {
  id: string
  label: string
}

const CATEGORIES = ['BRAKES', 'TYRE', 'BATTERY', 'LOCK', 'LIGHTS', 'OTHER']
const STATUS: Record<Report['status'], string> = {
  OPEN: 'waiting for a technician', ASSIGNED: 'being repaired', CLOSED: 'closed',
}

function when(instant: string): string {
  return new Date(instant).toLocaleString('en-GB', {
    dateStyle: 'medium', timeStyle: 'short', timeZone: 'Europe/Lisbon',
  })
}

/** The bikes that can be reported here: the ones the user has, then the ones of the terminal they came from. */
function choices(activity: Activity | null, docked: DockedBike[]): BikeChoice[] {
  const all = [
    ...(activity?.plan ? [{ id: activity.plan.bikeId, label: `${activity.plan.frameNumber} (your plan)` }] : []),
    ...(activity?.current ? [{ id: activity.current.bikeId, label: `${activity.current.frameNumber} (in use or reserved)` }] : []),
    ...docked.map((bike) => ({ id: bike.id, label: bike.frameNumber })),
  ]
  return all.filter((bike, index) => all.findIndex((other) => other.id === bike.id) === index)
}

/** SCRUM-75: the end user reports a problem with a bike and follows the problems they reported. */
export default function ProblemsPage() {
  const [params] = useSearchParams()
  const terminal = params.get('terminal')
  const [activity, setActivity] = useState<Activity | null>(null)
  const [docked, setDocked] = useState<DockedBike[]>([])
  const [reports, setReports] = useState<Report[] | null>(null)
  const [bike, setBike] = useState('')
  const [category, setCategory] = useState('')
  const [description, setDescription] = useState('')
  const [loadError, setLoadError] = useState<string | null>(null)
  const [error, setError] = useState<string | null>(null)
  const [sent, setSent] = useState<string | null>(null)
  const [sending, setSending] = useState(false)

  const load = useCallback(async () => {
    try {
      setReports(await api<Report[]>('/api/me/problem-reports'))
      setLoadError(null)
    } catch (e) {
      setLoadError((e as Error).message)
    }
  }, [])

  useEffect(() => {
    void load()
    api<Activity>('/api/me/activity').then(setActivity).catch((e: Error) => setLoadError(e.message))
  }, [load])

  useEffect(() => {
    if (terminal) {
      api<{ bikes: DockedBike[] }>(`/api/terminals/${encodeURIComponent(terminal)}`)
        .then((details) => setDocked(details.bikes))
        .catch((e: Error) => setLoadError(e.message))
    }
  }, [terminal])

  const bikes = choices(activity, docked)

  async function report(event: FormEvent) {
    event.preventDefault()
    setSending(true)
    setError(null)
    setSent(null)
    try {
      const created = await api<Report>('/api/me/problem-reports', {
        method: 'POST', body: JSON.stringify({ bikeId: bike, category, description: description.trim() || null }),
      })
      setSent(created.severity === 'HIGH'
        ? 'Reported as a safety problem: the bike leaves service as soon as it is free.'
        : 'Reported. The operator will look at it.')
      setCategory('')
      setDescription('')
      await load()
    } catch (e) {
      setError((e as Error).message)
    } finally {
      setSending(false)
    }
  }

  return (
    <Layout title="Problems">
      <header className="page-head">
        <div>
          <h1>Problems with a bike</h1>
          <p className="lede">Report what is wrong, so it gets fixed and nobody else gets a faulty bike.</p>
        </div>
      </header>

      {loadError && <p className="alert" role="alert">Error: {loadError}</p>}

      <div className="stack">
        <section className="panel" aria-labelledby="report-heading">
          <div className="panel-head"><h2 id="report-heading">Report a problem</h2></div>
          <div className="section-body">
            {sent && <p className="notice" role="status">{sent}</p>}
            {error && <p className="alert" role="alert">The problem was not reported: {error}</p>}
            {bikes.length === 0 ? (
              <p className="empty">
                You have no bike now. To report one at a terminal, <Link to="/map">open the terminal on the map</Link> and
                follow its link to report a problem.
              </p>
            ) : (
              <form className="form-grid" onSubmit={report}>
                <div className="field-row">
                  <div className="field">
                    <label htmlFor="problem-bike">Bike</label>
                    <select id="problem-bike" required value={bike} onChange={(e) => setBike(e.target.value)}>
                      <option value="">Choose a bike</option>
                      {bikes.map((each) => <option key={each.id} value={each.id}>{each.label}</option>)}
                    </select>
                  </div>
                  <div className="field">
                    <label htmlFor="problem-category">What is wrong</label>
                    <select id="problem-category" required value={category} onChange={(e) => setCategory(e.target.value)}>
                      <option value="">Choose a category</option>
                      {CATEGORIES.map((each) => <option key={each} value={each}>{each.toLowerCase()}</option>)}
                    </select>
                  </div>
                </div>
                <div className="field">
                  <label htmlFor="problem-description">Description (optional)</label>
                  <textarea id="problem-description" maxLength={500} value={description}
                    onChange={(e) => setDescription(e.target.value)} />
                </div>
                <div className="actions">
                  <button className="btn btn-primary" type="submit" disabled={sending}>
                    {sending ? 'Sending…' : 'Send report'}
                  </button>
                </div>
              </form>
            )}
          </div>
        </section>

        <section className="panel" aria-labelledby="reports-heading">
          <div className="panel-head"><h2 id="reports-heading">My reports</h2><span>{reports?.length ?? ''}</span></div>
          {!reports && !loadError && <p className="status" role="status">Loading your reports…</p>}
          {reports?.length === 0 && <p className="empty">You have not reported any problem.</p>}
          {reports && reports.length > 0 && (
            <div className="table-wrap">
              <table aria-labelledby="reports-heading">
                <thead>
                  <tr>
                    <th scope="col">Date</th>
                    <th scope="col">Bike</th>
                    <th scope="col">Problem</th>
                    <th scope="col">Description</th>
                    <th scope="col">Status</th>
                  </tr>
                </thead>
                <tbody>
                  {reports.map((each) => (
                    <tr key={each.ticketId}>
                      <td>{when(each.reportedAt)}</td>
                      <td className="frame">{each.frameNumber}</td>
                      <td>{each.category.toLowerCase()}{each.severity === 'HIGH' && ', safety'}</td>
                      <td>{each.description ?? 'none'}</td>
                      <td><span className={each.status === 'CLOSED' ? 'state' : 'state state-warn'}>{STATUS[each.status]}</span></td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>
          )}
        </section>
      </div>
    </Layout>
  )
}
