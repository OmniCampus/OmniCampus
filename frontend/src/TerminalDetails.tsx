import { FormEvent, useEffect, useRef, useState } from 'react'
import { Link, Navigate, useNavigate, useParams } from 'react-router-dom'
import { api, getSession } from './api'
import Layout from './Layout'

type Offer =
  | 'AVAILABLE'
  | 'CHARGING'
  | 'NOT_CHARGING'
  | 'NO_RECENT_TELEMETRY'
  | 'RESERVED'
  | 'IN_MAINTENANCE'
  | 'PLAN_BIKE'
  | 'UNAVAILABLE'

interface DockedBike {
  id: string
  frameNumber: string
  type: string
  batteryPct: number | null
  /** Decided by the server: only an AVAILABLE bike can be reserved (BR-04); the others say why not. */
  offer: Offer
}

interface Details {
  id: string
  name: string
  docks: number
  freeDocks: number
  bikes: DockedBike[]
}

interface Reservation {
  id: string
  status: string
  frameNumber?: string
}

/** The state in words, never by colour alone. */
const OFFER_TEXT: Record<Offer, string> = {
  AVAILABLE: 'available',
  CHARGING: 'charging: battery too low to reserve',
  NOT_CHARGING: 'not charging: battery too low to reserve',
  NO_RECENT_TELEMETRY: 'unavailable: no recent telemetry',
  RESERVED: 'reserved',
  IN_MAINTENANCE: 'in maintenance',
  PLAN_BIKE: 'held for rental plans',
  UNAVAILABLE: 'unavailable',
}

function typeText(type: string): string {
  return type.toLowerCase().replace(/_/g, '-')
}

function offerClass(offer: Offer): string {
  if (offer === 'AVAILABLE') return 'state'
  if (offer === 'IN_MAINTENANCE' || offer === 'NO_RECENT_TELEMETRY') return 'state state-danger'
  return 'state state-warn'
}

/** Date.now() in the datetime-local shape, in the browser's zone. */
function localInput(date: Date): string {
  const pad = (value: number) => String(value).padStart(2, '0')
  return `${date.getFullYear()}-${pad(date.getMonth() + 1)}-${pad(date.getDate())}T${pad(date.getHours())}:${pad(date.getMinutes())}`
}

const MINUTE = 60_000

function when(instant: string): string {
  return new Date(instant).toLocaleString('en-GB', {
    dateStyle: 'medium', timeStyle: 'short', timeZone: 'Europe/Lisbon',
  })
}

/**
 * US-03: a terminal's bikes with type, battery and whether each can be taken, and its free docks. It is a page of its
 * own (/terminals/:id), opened from the map's marker or from the list, so it is reachable without the map.
 */
export default function TerminalDetails() {
  const session = getSession()
  // getSession() parses the stored session on every render, so the effect depends on whether there is one, not on
  // the object: depending on the object reloaded the details after every render, for ever.
  const signedIn = session !== null
  const navigate = useNavigate()
  const { id } = useParams()
  const [details, setDetails] = useState<Details | null>(null)
  const [error, setError] = useState<string | null>(null)
  const [reserving, setReserving] = useState<DockedBike | null>(null)
  const [start, setStart] = useState('')
  const [end, setEnd] = useState('')
  const [reservingNow, setReservingNow] = useState(false)
  const [startingNow, setStartingNow] = useState<string | null>(null)
  const [reserveError, setReserveError] = useState<string | null>(null)
  const [reservation, setReservation] = useState<Reservation | null>(null)
  const [reservationStart, setReservationStart] = useState('')
  const [reservationEnd, setReservationEnd] = useState('')
  const heading = useRef<HTMLHeadingElement>(null)

  useEffect(() => {
    if (!signedIn) {
      return
    }
    let active = true
    setDetails(null)
    setError(null)
    setReserving(null)
    setReservation(null)
    setReserveError(null)
    api<Details>(`/api/terminals/${id}`)
      .then((loaded) => active && setDetails(loaded))
      .catch((e: Error) => active && setError(e.message))
    return () => {
      active = false
    }
  }, [id, signedIn])

  // A keyboard or screen-reader user lands on the terminal's name, not at the top of the previous page.
  useEffect(() => {
    if (details) {
      heading.current?.focus()
    }
  }, [details])

  if (!session) {
    return <Navigate to="/login" replace />
  }

  const available = details?.bikes.filter((bike) => bike.offer === 'AVAILABLE') ?? []
  // freeDocks counts every bike in a dock, also the types the API hides from an end user's group.
  const docked = details ? details.docks - details.freeDocks : 0

  function choose(bike: DockedBike) {
    const now = Date.now()
    setReserving(bike)
    setReserveError(null)
    setReservation(null)
    setStart(localInput(new Date(now + 5 * MINUTE)))
    setEnd(localInput(new Date(now + 125 * MINUTE)))
  }

  async function startNow(bike: DockedBike) {
    setStartingNow(bike.id)
    setReserveError(null)
    setReservation(null)
    setReserving(null)
    try {
      await api('/api/rides', { method: 'POST', body: JSON.stringify({ bikeId: bike.id }) })
      navigate('/activity')
    } catch (e) {
      setReserveError((e as Error).message)
    } finally {
      setStartingNow(null)
    }
  }

  async function reserve(event: FormEvent) {
    event.preventDefault()
    if (!reserving) {
      return
    }
    setReservingNow(true)
    setReserveError(null)
    try {
      const created = await api<Reservation>('/api/reservations', {
        method: 'POST',
        body: JSON.stringify({
          bikeId: reserving.id,
          start: new Date(start).toISOString(),
          end: new Date(end).toISOString(),
        }),
      })
      setReservationStart(start)
      setReservationEnd(end)
      setReservation({ ...created, frameNumber: created.frameNumber ?? reserving.frameNumber })
      setReserving(null)
      try {
        setDetails(await api<Details>(`/api/terminals/${id}`))
      } catch {
        // The reservation is confirmed; a failed refresh must not hide that confirmation.
      }
    } catch (e) {
      setReserveError((e as Error).message)
    } finally {
      setReservingNow(false)
    }
  }

  return (
    <Layout title={details?.name ?? 'Terminal'}>
      <Link className="back" to="/map" aria-label="Back to the map">← Back to the map</Link>
      {error && <p className="alert" role="alert">Error: {error}</p>}
      {!details && !error && <p className="status" role="status">Loading the terminal…</p>}
      {details && (
        <>
          <header className="detail-head">
            <div>
              <h1 ref={heading} tabIndex={-1}>{details.name}</h1>
              <p>{details.freeDocks} of {details.docks} docks free</p>
            </div>
            <span className="live"><span className="live-dot" aria-hidden="true" />Live from the dock</span>
          </header>

          <section className="panel dock-panel" aria-labelledby="docks-heading">
            <div className="panel-head"><h2 id="docks-heading">Dock plan</h2><span>One cell, one dock</span></div>
            <div className="dock-strip" aria-hidden="true">
              {Array.from({ length: details.docks }, (_, index) => (
                <span className={index < docked ? 'dock on' : 'dock'} key={index}>
                  {String(index + 1).padStart(2, '0')}
                </span>
              ))}
              <span className="dock-note">{docked} docked · {details.freeDocks} free</span>
            </div>
          </section>

          <section className="panel" aria-labelledby="bikes-heading">
            <div className="panel-head"><h2 id="bikes-heading">Bikes at {details.name}</h2><span>Battery must meet the threshold</span></div>
            {details.bikes.length === 0 ? (
              <p className="empty">No bike in its docks.</p>
            ) : (
              <div className="table-wrap">
                <table aria-labelledby="bikes-heading">
                  <caption>Bikes at {details.name}</caption>
                  <thead>
                    <tr>
                      <th scope="col">Bike</th>
                      <th scope="col">Type</th>
                      <th scope="col">Battery</th>
                      <th scope="col">State</th>
                    </tr>
                  </thead>
                  <tbody>
                    {details.bikes.map((bike) => (
                      <tr key={bike.id}>
                        <td className="frame">{bike.frameNumber}</td>
                        <td className="type">{typeText(bike.type)}</td>
                        <td>
                          {bike.batteryPct === null ? (
                            'unknown'
                          ) : (
                            <span className="battery">
                              <span className="track">
                                <i className={bike.offer === 'CHARGING' || bike.offer === 'NOT_CHARGING' ? 'low' : bike.batteryPct < 50 ? 'mid' : ''} style={{ width: `${bike.batteryPct}%` }} />
                              </span>
                              {bike.batteryPct}%
                            </span>
                          )}
                        </td>
                        <td><span className={offerClass(bike.offer)}>{OFFER_TEXT[bike.offer]}</span></td>
                      </tr>
                    ))}
                  </tbody>
                </table>
              </div>
            )}
            {session.role === 'END_USER' && details.bikes.length > 0 && (
              <p className="section-body">
                Something wrong with a bike?{' '}
                <Link to={`/problems?terminal=${encodeURIComponent(details.id)}`}>Report a problem with a bike here</Link>
              </p>
            )}
          </section>

          {session.role === 'END_USER' && (
          <section className="panel reserve-panel" aria-labelledby="reserve-heading">
            <div className="panel-head"><h2 id="reserve-heading">Reserve a bike</h2><span>Free</span></div>
            <div className="section-body">
              {reserveError && <p className="alert" role="alert">{reserveError}</p>}
              {!reserving && !reservation && (
                available.length === 0 ? (
                  <p className="empty">No bike can be reserved at this terminal right now.</p>
                ) : (
                  <div className="reserve-choices">
                    {available.map((bike) => (
                      <div className="reserve-choice" key={bike.id}>
                        <button className="bike-choice" type="button" onClick={() => choose(bike)}>
                          <b>Reserve {bike.frameNumber}</b>
                          <span>{typeText(bike.type)} · {bike.batteryPct === null ? 'battery unknown' : `${bike.batteryPct}%`}</span>
                        </button>
                        {session.role === 'END_USER' && (
                          <button className="btn btn-primary" type="button" disabled={startingNow === bike.id}
                            aria-label={`Start now with ${bike.frameNumber}`} onClick={() => { void startNow(bike) }}>
                            {startingNow === bike.id ? 'Starting…' : 'Start now'}
                          </button>
                        )}
                      </div>
                    ))}
                  </div>
                )
              )}

              {reserving && !reservation && (
                <form className="reserve-form form-grid" onSubmit={reserve}>
                  <div className="reserve-bike">
                    <b>{reserving.frameNumber}</b>
                    <span>{typeText(reserving.type)} · {reserving.batteryPct === null ? 'battery unknown' : `${reserving.batteryPct}%`}</span>
                  </div>
                  <div className="field-row">
                    <div className="field">
                      <label htmlFor="reservation-start">Start</label>
                      <input id="reservation-start" type="datetime-local" required value={start} onChange={(e) => setStart(e.target.value)} />
                    </div>
                    <div className="field">
                      <label htmlFor="reservation-end">End</label>
                      <input id="reservation-end" type="datetime-local" required value={end} onChange={(e) => setEnd(e.target.value)} />
                    </div>
                  </div>
                  <p className="fine">The maximum duration and how far ahead a reservation can start come from the rules of use. One active reservation at a time.</p>
                  <div className="actions">
                    <button className="btn btn-primary" type="submit" disabled={reservingNow}>
                      {reservingNow ? 'Reserving…' : 'Confirm reservation'}
                    </button>
                    <button className="btn btn-ghost" type="button" onClick={() => setReserving(null)}>Cancel</button>
                  </div>
                </form>
              )}

                {reservation && (
                  <div className="reserve-confirmed">
                    <p role="status">Reservation confirmed for {reservation.frameNumber}.</p>
                    <p>
                      Pick up by {new Date(reservationStart).toLocaleTimeString('en-GB', { hour: '2-digit', minute: '2-digit', timeZone: 'Europe/Lisbon' })},
                      return by {when(new Date(reservationEnd).toISOString())}.
                    </p>
                    <Link to="/activity">Go to my activity</Link>
                  </div>
                )}
              </div>
            </section>
          )}
        </>
      )}
    </Layout>
  )
}
