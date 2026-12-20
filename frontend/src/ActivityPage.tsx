import { FormEvent, useCallback, useEffect, useRef, useState } from 'react'
import { Link, Navigate } from 'react-router-dom'
import { api, getSession } from './api'
import Layout from './Layout'
import PaymentCardForm from './PaymentCardForm'

interface CurrentUse {
  kind: 'RESERVATION' | 'RIDE'
  id: string
  bikeId: string
  frameNumber: string
  start: string
  end: string
  /** Whole minutes before overtime; negative once the use is overdue. */
  minutesLeft: number
  /** Whether the server clock has reached the reservation's start time; a ride is already started. */
  started: boolean
  /** Server-computed milliseconds until the reservation starts; zero once started. */
  startsInMillis: number
}

interface Plan {
  id: string
  planType: string
  bikeId: string
  frameNumber: string
  startDate: string
  endDate: string
  price: number
  depositAmount: number
  depositStatus: string | null
  status: string
}

interface WaitingRequest {
  id: string
  planType: string
  bikeType: string
  status: string
  requestedAt: string
  position: number | null
  offeredBikeId?: string | null
  offerExpiresAt?: string | null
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

interface NoShows {
  noShowsInWindow: number
  warned: boolean
}

interface RideTerminal {
  id: string
  name: string
  active?: boolean
}

interface NearbyDock {
  id: string
  name: string
  freeDocks: number
  distanceMeters: number
}

interface MoneyMovement {
  kind: 'FINE' | 'PAYMENT' | 'REFUND'
  id: string
  amount: number
  reason: string
  status: string
  at: string
  /** Whether the user can pay it with their card: an unpaid fine that is not taken from the plan deposit. */
  payable: boolean
  /** Whether the user can still contest it: once, within 7 days (BR-24). */
  contestable?: boolean
  contest?: { status: 'PENDING' | 'ACCEPTED' | 'REJECTED', reason: string, reply: string | null } | null
}

interface Activity {
  current: CurrentUse | null
  plan: Plan | null
  waitingRequest: WaitingRequest | null
  pastRides: PastRide[]
  money: MoneyMovement[]
}

/** What the payment endpoint answers: the fine as it is now. */
interface PaidFine {
  status: string
  payable: boolean
}

const KIND: Record<MoneyMovement['kind'], string> = { FINE: 'Fine', PAYMENT: 'Payment', REFUND: 'Refund' }
/** Only a fine can be paid or contested from the list. */
const NOT_A_FINE = 'not a fine'
/** Times are shown on the campus clock, whatever the browser's zone (display only: the server sends instants). */
const CAMPUS = 'Europe/Lisbon'
/** The server counts the minutes left (BR-19); reading it again this often keeps the countdown within a minute. */
const REFRESH_MS = 30_000
const OPEN_TICKET = 'bike has an open ticket'
const OPEN_TICKET_TEXT = 'This bike is waiting for maintenance, so it cannot be ridden yet.'

/** What the user can do about one fine, in words when there is no action (a late return, BR-20). */
function payNote(movement: MoneyMovement): string {
  if (movement.status === 'CONTESTED') {
    return 'nothing to pay while under review'
  }
  return movement.status === 'UNPAID' ? 'taken from the plan deposit' : 'nothing to pay'
}

/** Where the contest of a fine stands, with the reply once it is decided (SCRUM-63). */
function contestNote(contest: NonNullable<MoneyMovement['contest']>): string {
  if (contest.status === 'PENDING') {
    return 'under review'
  }
  return `${contest.status.toLowerCase()}: ${contest.reply}`
}

function when(instant: string): string {
  return new Date(instant).toLocaleString('en-GB', {
    dateStyle: 'medium', timeStyle: 'short', timeZone: CAMPUS,
  })
}

function clockTime(instant: string): string {
  return new Date(instant).toLocaleTimeString('en-GB', {
    hour: '2-digit', minute: '2-digit', timeZone: CAMPUS,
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
  const [starting, setStarting] = useState(false)
  const [startingPlan, setStartingPlan] = useState(false)
  const [ending, setEnding] = useState(false)
  const [nearby, setNearby] = useState<NearbyDock[]>([])
  /** Null until they are loaded: only a loaded, empty list means that no terminal is open. */
  const [terminals, setTerminals] = useState<RideTerminal[] | null>(null)
  const [dockAt, setDockAt] = useState('')
  const [payingFine, setPayingFine] = useState<string | null>(null)
  const [payingId, setPayingId] = useState<string | null>(null)
  const [paid, setPaid] = useState<string | null>(null)
  const [payError, setPayError] = useState<string | null>(null)
  const [contesting, setContesting] = useState<MoneyMovement | null>(null)
  const [contestReason, setContestReason] = useState('')
  const [sendingContest, setSendingContest] = useState(false)
  const [contestError, setContestError] = useState<string | null>(null)
  const [noShows, setNoShows] = useState<NoShows | null>(null)
  const [terminalsLoading, setTerminalsLoading] = useState(false)
  const current = activity?.current ?? null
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

  useEffect(() => {
    if (!current || current.kind !== 'RESERVATION' || current.started) {
      return
    }
    const timer = window.setTimeout(load, current.startsInMillis)
    return () => {
      window.clearTimeout(timer)
    }
  }, [current, load])

  useEffect(() => {
    if (!signedIn) {
      return
    }
    api<NoShows>('/api/fines/no-shows')
      .then((result) => {
        if (alive.current) {
          setNoShows(result)
        }
      })
      .catch(() => undefined)
  }, [signedIn])

  /** Reads the activity again without touching the page's error: a refresh must not report a settled action as failed. */
  const refresh = useCallback(() => {
    api<Activity>('/api/me/activity')
      .then((loaded) => {
        if (alive.current) {
          setActivity(loaded)
        }
      })
      .catch(() => undefined)
  }, [])

  /**
   * SCRUM-61/688: pays one fine with the registered card. The row follows the payment's answer at once, so a failed
   * refresh never reports a paid fine as unpaid. Only when no card is registered yet is the token asked for.
   */
  async function pay(movement: MoneyMovement) {
    setPayingFine(null)
    setPaid(null)
    setPayError(null)
    setPayingId(movement.id)
    try {
      const fine = await api<PaidFine>(`/api/fines/${movement.id}/payment`, { method: 'POST' })
      setPaid(`Fine paid: ${money(movement.amount)}`)
      setActivity((current) => current && {
        ...current,
        money: current.money.map((m) => (m.id === movement.id ? { ...m, status: fine.status, payable: fine.payable } : m)),
      })
      refresh()
    } catch (e) {
      const message = (e as Error).message
      if (message === 'no payment card registered') {
        setPayingFine(movement.id)
      } else {
        setPayError(message)
      }
    } finally {
      setPayingId(null)
    }
  }

  async function payWithCard(cardToken: string) {
    const fine = activity?.money.find((movement) => movement.id === payingFine)
    await api('/api/me/payment-card', { method: 'PUT', body: JSON.stringify({ cardToken }) })
    if (fine) {
      await pay(fine)
    }
  }

  /** SCRUM-63: contests one fine with a reason; the row then shows it under review. */
  async function contest(event: FormEvent) {
    event.preventDefault()
    if (!contesting) {
      return
    }
    setSendingContest(true)
    setContestError(null)
    try {
      const fine = await api<Pick<MoneyMovement, 'status' | 'payable' | 'contest'>>(
        `/api/fines/${contesting.id}/contest`, { method: 'POST', body: JSON.stringify({ reason: contestReason.trim() }) })
      setActivity((current) => current && {
        ...current,
        money: current.money.map((m) => (m.id === contesting.id
          ? { ...m, status: fine.status, payable: fine.payable, contest: fine.contest, contestable: false } : m)),
      })
      setContesting(null)
      refresh()
    } catch (e) {
      setContestError((e as Error).message)
    } finally {
      setSendingContest(false)
    }
  }

  useEffect(() => {
    if (!signedIn || current?.kind !== 'RIDE') {
      setTerminals(null)
      setTerminalsLoading(false)
      return
    }
    setDockAt('')
    setTerminalsLoading(true)
    api<RideTerminal[]>('/api/terminals')
      .then((list) => {
        if (alive.current) {
          setTerminals(list.filter((terminal) => terminal.active !== false))
        }
      })
      .catch((e: Error) => {
        if (alive.current) {
          setError(e.message)
        }
      })
      .finally(() => {
        if (alive.current) {
          setTerminalsLoading(false)
        }
      })
  }, [signedIn, current?.kind])

  async function startRide(bikeId = current?.bikeId) {
    if (!bikeId) {
      return
    }
    if (current) {
      setStarting(true)
    } else {
      setStartingPlan(true)
    }
    setError(null)
    try {
      await api('/api/rides', { method: 'POST', body: JSON.stringify({ bikeId }) })
      await load()
    } catch (e) {
      const message = (e as Error).message
      setError(message === OPEN_TICKET ? OPEN_TICKET_TEXT : message)
    } finally {
      setStarting(false)
      setStartingPlan(false)
    }
  }

  async function endRide() {
    if (!current || !dockAt) {
      return
    }
    setEnding(true)
    setError(null)
    setNearby([])
    try {
      await api(`/api/rides/${current.id}`, { method: 'PATCH', body: JSON.stringify({ terminalId: dockAt }) })
      await load()
    } catch (e) {
      const failure = e as Error & { nearestTerminals?: NearbyDock[] }
      setError(failure.message)
      setNearby(failure.nearestTerminals ?? [])
    } finally {
      setEnding(false)
    }
  }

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

  const reservationStartsLater = current?.kind === 'RESERVATION' && !current.started

  if (!session) {
    return <Navigate to="/login" replace />
  }

  return (
    <Layout title="My activity">
      <header className="page-head">
        <div>
          <h1>My activity</h1>
          <p className="lede">Your ride, your plan and what you owe, on the campus clock.</p>
        </div>
        <div className="actions"><Link className="btn btn-primary" to="/map">Find a bike</Link><Link className="btn btn-ghost" to="/profile">My profile</Link></div>
      </header>

      {error && <p className="alert" role="alert">Error: {error}</p>}
      {!activity && !error && <p className="status" role="status">Loading your activity…</p>}

      {activity && (
        <div className="stack">
          {nearby.length > 0 && (
            <section className="panel" aria-labelledby="nearby-heading">
              <div className="panel-head">
                <h2 id="nearby-heading">Nearest terminals with a free dock</h2>
                <span>{nearby.length}</span>
              </div>
              <ul className="section-body" aria-label="Nearest terminals with a free dock">
                {nearby.map((terminal) => (
                  <li key={terminal.id}>
                    <Link to={`/terminals/${terminal.id}`}>{terminal.name}</Link>
                    {` — ${terminal.distanceMeters} m — ${terminal.freeDocks} ${terminal.freeDocks === 1 ? 'free dock' : 'free docks'}`}
                  </li>
                ))}
              </ul>
            </section>
          )}
          <section className="panel" aria-labelledby="now-heading">
            <div className="panel-head"><h2 id="now-heading">Now</h2><span>Live from the dock</span></div>
            <div className="activity-now">
              {current ? (
                <div className="use">
                  <div>
                    <h3>{current.kind === 'RIDE' ? 'Ride in progress' : 'Reservation'}</h3>
                    <p>
                      Bike {current.frameNumber}, from {when(current.start)} to {when(current.end)}
                    </p>
                  </div>
                  <div className="use-side">
                    <b>{countdown(current.minutesLeft)}</b>
                    {current.kind === 'RESERVATION' && (
                      <div className="actions">
                        <button className="btn btn-primary" type="button"
                          disabled={starting || reservationStartsLater}
                          onClick={() => { void startRide() }}>
                          {starting ? 'Starting…' : 'Start ride'}
                        </button>
                        <button className="btn btn-ghost" type="button" disabled={cancelling}
                          onClick={() => cancelReservation(current.id)}>
                          {cancelling ? 'Cancelling…' : 'Cancel reservation'}
                        </button>
                        {reservationStartsLater && (
                          <p className="fine">Starts at {clockTime(current.start)}</p>
                        )}
                      </div>
                    )}
                  </div>
                </div>
              ) : (
                <p className="empty">You have no ride or reservation in progress.</p>
              )}
              {current?.kind === 'RIDE' && (
                <div className="ride-end">
                  <div className="field">
                    <label htmlFor="dock-at">Dock at</label>
                    <select id="dock-at" value={dockAt} onChange={(e) => setDockAt(e.target.value)}>
                      <option value="">Choose a terminal</option>
                      {terminals?.map((terminal) => (
                        <option key={terminal.id} value={terminal.id}>{terminal.name}</option>
                      ))}
                    </select>
                    {terminalsLoading && <p className="fine">Loading the terminals…</p>}
                    {!terminalsLoading && terminals?.length === 0 && !error && (
                      <p className="fine">No terminal is open to dock. Try again when a terminal is available.</p>
                    )}
                  </div>
                  <button className="btn btn-primary" type="button" disabled={!dockAt || ending} onClick={endRide}>
                    {ending ? 'Ending…' : 'End ride'}
                  </button>
                </div>
              )}
            </div>
          </section>

          <section className="panel" aria-labelledby="plan-heading">
            <div className="panel-head"><h2 id="plan-heading">My plan or waiting list</h2><span>One place</span></div>
            <div className="section-body">
              {activity.plan && (
                <>
                  <dl className="kv">
                    <dt>Plan</dt>
                    <dd>{activity.plan.planType} until {activity.plan.endDate}</dd>
                    <dt>Price</dt>
                    <dd>{money(activity.plan.price)}</dd>
                    <dt>Deposit</dt>
                    <dd>
                      {money(activity.plan.depositAmount)}
                      {activity.plan.depositStatus ? ` ${activity.plan.depositStatus.toLowerCase()}` : ' no deposit'}
                    </dd>
                  </dl>
                  {!activity.current && (
                    <div className="actions">
                      <button className="btn btn-primary" type="button" disabled={startingPlan}
                        onClick={() => { void startRide(activity.plan?.bikeId) }}>
                        {startingPlan ? 'Starting…' : `Start ride on ${activity.plan.frameNumber}`}
                      </button>
                    </div>
                  )}
                </>
              )}
              {activity.waitingRequest && (
                <dl className="kv">
                  <dt>{activity.waitingRequest.status === 'OFFERED' ? 'Offer' : 'Waiting for'}</dt>
                  <dd>a {activity.waitingRequest.bikeType} {activity.waitingRequest.planType} plan</dd>
                  {activity.waitingRequest.position !== null && (
                    <>
                      <dt>Position</dt>
                      <dd>position {activity.waitingRequest.position}</dd>
                    </>
                  )}
                  {activity.waitingRequest.status === 'OFFERED' && activity.waitingRequest.offerExpiresAt && (
                    <>
                      <dt>Deadline</dt>
                      <dd>Offer expires {when(activity.waitingRequest.offerExpiresAt)}</dd>
                    </>
                  )}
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
            <div className="panel-head"><h2 id="money-heading">Payments, fines and refunds</h2><span>{activity.money.length}</span></div>
            {noShows?.warned && (
              <p className="notice" role="status">
                {noShows.noShowsInWindow} no-shows in the fine window — you have been warned.
              </p>
            )}
            {paid && <p className="notice" role="status">{paid}</p>}
            {payError && <p className="alert" role="alert">The fine was not paid: {payError}</p>}
            {activity.money.length === 0 ? (
              <p className="empty">You have no payments, fines or refunds.</p>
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
                      <th scope="col">Payment</th>
                      <th scope="col">Contest</th>
                    </tr>
                  </thead>
                  <tbody>
                    {activity.money.map((movement) => (
                      <tr key={movement.id}>
                        <td>{when(movement.at)}</td>
                        <td>{KIND[movement.kind]}</td>
                        <td>{money(movement.amount)}</td>
                        <td>{movement.reason}</td>
                        <td><span className={movement.status === 'UNPAID' ? 'state state-danger' : 'state'}>{movement.status.replace('_', ' ')}</span></td>
                        <td>
                          {movement.payable ? (
                            <button className="btn btn-ghost" type="button"
                              aria-label={`Pay the fine of ${money(movement.amount)} for ${movement.reason}`}
                              disabled={payingId === movement.id}
                              onClick={() => { void pay(movement) }}>
                              Pay fine
                            </button>
                          ) : (
                            movement.kind === 'FINE' ? payNote(movement) : NOT_A_FINE
                          )}
                        </td>
                        <td>
                          {movement.contest && contestNote(movement.contest)}
                          {movement.contestable && (
                            <button className="btn btn-ghost" type="button"
                              aria-label={`Contest the fine of ${money(movement.amount)} for ${movement.reason}`}
                              onClick={() => {
                                setContesting(movement)
                                setContestReason('')
                                setContestError(null)
                              }}>
                              Contest
                            </button>
                          )}
                          {!movement.contest && !movement.contestable
                            && (movement.kind === 'FINE' ? 'no longer possible' : NOT_A_FINE)}
                        </td>
                      </tr>
                    ))}
                  </tbody>
                </table>
              </div>
            )}
            {contesting && (
              <form className="fine-payment form-grid" aria-label="Contest a fine" onSubmit={contest}>
                <p className="notice">
                  Contesting the fine of {money(contesting.amount)} for {contesting.reason}. It does not block you while
                  the Mobility Office reviews it.
                </p>
                <div className="field">
                  <label htmlFor="contest-reason">Why is this fine wrong?</label>
                  <input id="contest-reason" required maxLength={255} value={contestReason}
                    onChange={(e) => setContestReason(e.target.value)} />
                </div>
                {contestError && <p className="alert" role="alert">The fine was not contested: {contestError}</p>}
                <div className="actions">
                  <button className="btn btn-primary" type="submit" disabled={sendingContest || !contestReason.trim()}>
                    {sendingContest ? 'Sending…' : 'Send contest'}
                  </button>
                  <button className="btn btn-ghost" type="button" onClick={() => setContesting(null)}>Cancel</button>
                </div>
              </form>
            )}
            {payingFine && (
              <div className="fine-payment form-grid">
                <p className="notice">No payment card is registered yet. Save your card to pay this fine.</p>
                <PaymentCardForm submitLabel="Confirm payment" busyLabel="Paying…"
                  onCard={payWithCard} onCancel={() => setPayingFine(null)} />
              </div>
            )}
          </section>
        </div>
      )}
    </Layout>
  )
}
