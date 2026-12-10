import { useEffect, useState } from 'react'
import { Link, Navigate, useNavigate } from 'react-router-dom'
import { api, getSession, logout } from './api'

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
  /** Whether the user can pay it with their card: an unpaid fine that is not taken from the plan deposit. */
  payable: boolean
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

function fetchActivity(): Promise<Activity> {
  return api<Activity>('/api/me/activity')
}

/** What the payment endpoint answers: the fine as it is now. */
interface PaidFine {
  status: string
  payable: boolean
}

/** What the user can do about one fine, in words when there is no action (a late return, BR-20). */
function payNote(movement: MoneyMovement): string {
  return movement.status === 'UNPAID' ? 'taken from the plan deposit' : 'nothing to pay'
}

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
  const [paying, setPaying] = useState<string | null>(null)
  const [paid, setPaid] = useState<string | null>(null)
  const [payError, setPayError] = useState<string | null>(null)

  useEffect(() => {
    if (!session) {
      return
    }
    let active = true
    const load = () => {
      fetchActivity()
        .then((loaded) => {
          if (active) {
            setActivity(loaded)
            setError(null)
          }
        })
        .catch((e: Error) => {
          if (active) {
            setError(e.message)
          }
        })
    }
    load()
    const timer = window.setInterval(load, REFRESH_MS)
    return () => {
      active = false
      window.clearInterval(timer)
    }
    // Runs once: getSession() returns a new object on every render.
  }, [])

  if (!session) {
    return <Navigate to="/login" replace />
  }

  /**
   * SCRUM-61: pays one fine with the registered card. The row follows the payment's answer at once; reading the whole
   * activity again is only a refresh, so its failure never reports a paid fine as unpaid (the 30 s refresh retries).
   */
  async function pay(movement: MoneyMovement) {
    setPaying(movement.id)
    setPaid(null)
    setPayError(null)
    let fine: PaidFine
    try {
      fine = await api<PaidFine>(`/api/fines/${movement.id}/payment`, { method: 'POST' })
    } catch (e) {
      setPayError((e as Error).message)
      setPaying(null)
      return
    }
    setPaid(`Fine paid: ${money(movement.amount)}`)
    setActivity((current) => current && {
      ...current,
      money: current.money.map((m) => (m.id === movement.id ? { ...m, status: fine.status, payable: fine.payable } : m)),
    })
    setPaying(null)
    fetchActivity().then(setActivity).catch(() => undefined)
  }

  function logOut() {
    logout()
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
              </dl>
            )}
            {activity.waitingRequest && (
              <dl>
                <dt>Waiting for</dt>
                <dd>a {activity.waitingRequest.bikeType} {activity.waitingRequest.planType} plan</dd>
                <dt>Position</dt>
                <dd>position {activity.waitingRequest.position}</dd>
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
            <h2 id="money-heading">Fines</h2>
            {paid && <p role="status">{paid}</p>}
            {payError && <p role="alert">The fine was not paid: {payError}</p>}
            {activity.money.length === 0 ? (
              <p>You have no fines.</p>
            ) : (
              <table aria-labelledby="money-heading">
                <thead>
                  <tr>
                    <th scope="col">Date</th>
                    <th scope="col">Kind</th>
                    <th scope="col">Amount</th>
                    <th scope="col">Reason</th>
                    <th scope="col">Status</th>
                    <th scope="col">Payment</th>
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
                      <td>
                        {movement.payable ? (
                          <button
                            type="button"
                            aria-label={`Pay the fine of ${money(movement.amount)} for ${movement.reason}`}
                            disabled={paying === movement.id}
                            onClick={() => pay(movement)}
                          >
                            Pay
                          </button>
                        ) : (
                          payNote(movement)
                        )}
                      </td>
                    </tr>
                  ))}
                </tbody>
              </table>
            )}
          </section>
        </>
      )}
      <p><button type="button" onClick={logOut}>Log out</button></p>
    </main>
  )
}
