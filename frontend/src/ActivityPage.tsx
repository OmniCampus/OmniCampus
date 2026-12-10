import { useCallback, useEffect, useRef, useState } from 'react'
import { Link, Navigate } from 'react-router-dom'
import { api, getSession } from './api'
import Layout from './Layout'

interface CurrentUse {
  kind: 'RESERVATION' | 'RIDE'
  id: string
  bikeId: string
  start: string
  end: string
  /** Whole minutes before overtime; negative once the use is overdue. */
  minutesLeft: number
}

interface Plan {
  id: string
  planType: string
  bikeId: string
  frameNumber: string
  startDate: string
  endDate: string
  price: number
  status: string
}

interface WaitingRequest {
  id: string
  planType: string
  bikeType: string
  status: string
  requestedAt: string
  position: number | null
}

interface PastRide {
  id: string
  startedAt: string
  endedAt: string
  fromTerminal: string
  toTerminal: string
  durationMinutes: number
  overtimeMinutes: number | null
  fine: number | null
}

interface MoneyMovement {
  kind: 'FINE'
  id: string
  amount: number
  reason: string
  status: string
  at: string
}

interface Activity {
  current: CurrentUse | null
  plan: Plan | null
  waitingRequest: WaitingRequest | null
  pastRides: PastRide[]
  money: MoneyMovement[]
}

const KIND: Record<MoneyMovement['kind'], string> = { FINE: 'Fine' }
/** Times are shown on the campus clock, whatever the browser's zone (display only: the server sends instants). */
const CAMPUS = 'Europe/Lisbon'
/** The server counts the minutes left (BR-19); reading it again this often keeps the countdown within a minute. */
const REFRESH_MS = 30_000

function when(instant: string): string {
  return new Date(instant).toLocaleString('en-GB', {
    dateStyle: 'medium', timeStyle: 'short', timeZone: CAMPUS,
  })
}

function money(amount: number): string {
  return `${Number(amount).toFixed(2)} EUR`
}

/** The countdown in words: zero means due now, a negative value is overdue (never told by colour alone). */
function countdown(minutes: number): string {
  if (minutes > 0) {
    return `${minutes} minutes left before overtime`
  }
  return minutes === 0 ? 'overtime starts now' : `overdue by ${-minutes} minutes`
}

/** US-28: the end user's own dashboard, read from GET /api/me/activity. */
export default function ActivityPage() {
  const session = getSession()
  const signedIn = Boolean(session)
  const [activity, setActivity] = useState<Activity | null>(null)
  const [error, setError] = useState<string | null>(null)
  const [cancelling, setCancelling] = useState(false)
  const alive = useRef(true)

  useEffect(() => {
    alive.current = true
    return () => {
      alive.current = false
    }
  }, [])

  const load = useCallback(() => {
    api<Activity>('/api/me/activity')
      .then((loaded) => {
        if (alive.current) {
          setActivity(loaded)
          setError(null)
        }
      })
      .catch((e: Error) => {
        if (alive.current) {
          setError(e.message)
        }
      })
  }, [])

  useEffect(() => {
    if (!signedIn) {
      return
    }
    load()
    const timer = window.setInterval(load, REFRESH_MS)
    return () => {
      window.clearInterval(timer)
    }
  }, [load, signedIn])

  async function cancelReservation(id: string) {
    setCancelling(true)
    setError(null)
    try {
      await api(`/api/reservations/${id}/cancel`, { method: 'POST' })
      await load()
    } catch (e) {
      setError((e as Error).message)
    } finally {
      setCancelling(false)
    }
  }

  if (!session) {
    return <Navigate to="/login" replace />
  }

  const current = activity?.current ?? null

  return (
    <Layout title="My activity">
      <header className="page-head">
        <div>
          <h1>My activity</h1>
          <p className="lede">Your ride, your plan and what you owe, on the campus clock.</p>
        </div>
        <Link className="btn btn-primary" to="/map">Find a bike</Link>
      </header>

      {error && <p className="alert" role="alert">Error: {error}</p>}
      {!activity && !error && <p className="status" role="status">Loading your activity…</p>}

      {activity && (
        <div className="stack">
          <section className="panel" aria-labelledby="now-heading">
            <div className="panel-head"><h2 id="now-heading">Now</h2><span>Live from the dock</span></div>
            <div className="activity-now">
              {current ? (
                <div className="use">
                  <div>
                    <h3>{current.kind === 'RIDE' ? 'Ride in progress' : 'Reservation'}</h3>
                    <p>
                      Bike {current.bikeId}, from {when(current.start)} to {when(current.end)}
                    </p>
                  </div>
                  <div className="use-side">
                    <b>{countdown(current.minutesLeft)}</b>
                    {current.kind === 'RESERVATION' && (
                      <button className="btn btn-ghost" type="button" disabled={cancelling}
                        onClick={() => cancelReservation(current.id)}>
                        {cancelling ? 'Cancelling…' : 'Cancel reservation'}
                      </button>
                    )}
                  </div>
                </div>
              ) : (
                <p className="empty">You have no ride or reservation in progress.</p>
              )}
            </div>
          </section>

          <section className="panel" aria-labelledby="plan-heading">
            <div className="panel-head"><h2 id="plan-heading">My plan or waiting list</h2><span>One place</span></div>
            <div className="section-body">
              {activity.plan && (
                <dl className="kv">
                  <dt>Plan</dt>
                  <dd>{activity.plan.planType} until {activity.plan.endDate}</dd>
                  <dt>Price</dt>
                  <dd>{money(activity.plan.price)}</dd>
                </dl>
              )}
              {activity.waitingRequest && (
                <dl className="kv">
                  <dt>Waiting for</dt>
                  <dd>a {activity.waitingRequest.bikeType} {activity.waitingRequest.planType} plan</dd>
                  <dt>Position</dt>
                  <dd>position {activity.waitingRequest.position}</dd>
                </dl>
              )}
              {!activity.plan && !activity.waitingRequest && (
                <p className="empty">You have no plan or waiting-list request.</p>
              )}
            </div>
          </section>

          <section className="panel" aria-labelledby="rides-heading">
            <div className="panel-head"><h2 id="rides-heading">Past rides</h2><span>{activity.pastRides.length}</span></div>
            {activity.pastRides.length === 0 ? (
              <p className="empty">You have no past rides.</p>
            ) : (
              <div className="table-wrap">
                <table aria-labelledby="rides-heading">
                  <thead>
                    <tr>
                      <th scope="col">Date</th>
                      <th scope="col">From</th>
                      <th scope="col">To</th>
                      <th scope="col">Duration</th>
                      <th scope="col">Fine</th>
                    </tr>
                  </thead>
                  <tbody>
                    {activity.pastRides.map((ride) => (
                      <tr key={ride.id}>
                        <td>{when(ride.startedAt)}</td>
                        <td>{ride.fromTerminal}</td>
                        <td>{ride.toTerminal}</td>
                        <td>{ride.durationMinutes} minutes</td>
                        <td>{ride.fine === null ? 'no fine' : money(ride.fine)}</td>
                      </tr>
                    ))}
                  </tbody>
                </table>
              </div>
            )}
          </section>

          <section className="panel" aria-labelledby="money-heading">
            <div className="panel-head"><h2 id="money-heading">Fines</h2><span>{activity.money.length}</span></div>
            {activity.money.length === 0 ? (
              <p className="empty">You have no fines.</p>
            ) : (
              <div className="table-wrap">
                <table aria-labelledby="money-heading">
                  <thead>
                    <tr>
                      <th scope="col">Date</th>
                      <th scope="col">Kind</th>
                      <th scope="col">Amount</th>
                      <th scope="col">Reason</th>
                      <th scope="col">Status</th>
                    </tr>
                  </thead>
                  <tbody>
                    {activity.money.map((movement) => (
                      <tr key={movement.id}>
                        <td>{when(movement.at)}</td>
                        <td>{KIND[movement.kind]}</td>
                        <td>{money(movement.amount)}</td>
                        <td>{movement.reason}</td>
                        <td><span className={movement.status === 'UNPAID' ? 'state state-danger' : 'state'}>{movement.status}</span></td>
                      </tr>
                    ))}
                  </tbody>
                </table>
              </div>
            )}
          </section>
        </div>
      )}
    </Layout>
  )
}
