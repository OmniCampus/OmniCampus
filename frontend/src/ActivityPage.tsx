import { useEffect, useState } from 'react'
import { Link, Navigate, useNavigate } from 'react-router-dom'
import { api, clearSession, getSession } from './api'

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
  deposit: number
  status: string
}

interface WaitingRequest {
  id: string
  planType: string
  bikeType: string
  status: string
  requestedAt: string
  position: number | null
  offerDeadline: string | null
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
  kind: 'FINE' | 'PAYMENT' | 'REFUND'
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

const KIND: Record<MoneyMovement['kind'], string> = { FINE: 'Fine', PAYMENT: 'Payment', REFUND: 'Refund' }
const CAMPUS = 'Europe/Lisbon'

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
  const navigate = useNavigate()
  const session = getSession()
  const [activity, setActivity] = useState<Activity | null>(null)
  const [error, setError] = useState<string | null>(null)

  useEffect(() => {
    if (!session) {
      return
    }
    api<Activity>('/api/me/activity')
      .then(setActivity)
      .catch((e: Error) => setError(e.message))
    // Runs once: getSession() returns a new object on every render.
  }, [])

  if (!session) {
    return <Navigate to="/login" replace />
  }

  function logout() {
    api('/api/auth/logout', { method: 'POST' }).catch(() => undefined)
    clearSession()
    navigate('/login', { replace: true })
  }

  return (
    <main style={{ fontFamily: 'sans-serif', padding: '2rem' }}>
      <h1>My activity</h1>
      <p>Signed in as {session.email}</p>
      <p><Link to="/map">Show the terminals on the map</Link></p>
      {error && <p role="alert">Error: {error}</p>}
      {!activity && !error && <p role="status">Loading your activity…</p>}
      {activity && (
        <>
          <section aria-labelledby="now-heading">
            <h2 id="now-heading">Now</h2>
            {activity.current ? (
              <p>
                {activity.current.kind === 'RIDE' ? 'Ride in progress' : 'Reservation'} on bike{' '}
                {activity.current.bikeId}, from {when(activity.current.start)} to {when(activity.current.end)}:{' '}
                <strong>{countdown(activity.current.minutesLeft)}</strong>
              </p>
            ) : (
              <p>You have no ride or reservation in progress.</p>
            )}
          </section>

          <section aria-labelledby="plan-heading">
            <h2 id="plan-heading">My plan or waiting list</h2>
            {activity.plan && (
              <dl>
                <dt>Plan</dt>
                <dd>{activity.plan.planType} until {activity.plan.endDate}</dd>
                <dt>Price</dt>
                <dd>{money(activity.plan.price)}</dd>
                <dt>Deposit</dt>
                <dd>{money(activity.plan.deposit)}</dd>
              </dl>
            )}
            {activity.waitingRequest && (
              <dl>
                <dt>Waiting for</dt>
                <dd>a {activity.waitingRequest.bikeType} {activity.waitingRequest.planType} plan</dd>
                <dt>Position</dt>
                <dd>position {activity.waitingRequest.position}</dd>
                <dt>Offer</dt>
                <dd>
                  {activity.waitingRequest.offerDeadline
                    ? `valid until ${when(activity.waitingRequest.offerDeadline)}`
                    : 'no offer yet'}
                </dd>
              </dl>
            )}
            {!activity.plan && !activity.waitingRequest && <p>You have no plan or waiting-list request.</p>}
          </section>

          <section aria-labelledby="rides-heading">
            <h2 id="rides-heading">Past rides</h2>
            {activity.pastRides.length === 0 ? (
              <p>You have no past rides.</p>
            ) : (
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
            )}
          </section>

          <section aria-labelledby="money-heading">
            <h2 id="money-heading">Payments, fines and refunds</h2>
            {activity.money.length === 0 ? (
              <p>You have no payments, fines or refunds.</p>
            ) : (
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
                      <td>{movement.status}</td>
                    </tr>
                  ))}
                </tbody>
              </table>
            )}
          </section>
        </>
      )}
      <p><button type="button" onClick={logout}>Log out</button></p>
    </main>
  )
}
