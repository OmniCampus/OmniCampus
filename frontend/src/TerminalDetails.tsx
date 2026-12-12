import { useEffect, useRef, useState } from 'react'
import { Link, Navigate, useParams } from 'react-router-dom'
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

/**
 * US-03: a terminal's bikes with type, battery and whether each can be taken, and its free docks. It is a page of its
 * own (/terminals/:id), opened from the map's marker or from the list, so it is reachable without the map.
 */
export default function TerminalDetails() {
  const session = getSession()
  // getSession() parses the stored session on every render, so the effect depends on whether there is one, not on
  // the object: depending on the object reloaded the details after every render, for ever.
  const signedIn = session !== null
  const { id } = useParams()
  const [details, setDetails] = useState<Details | null>(null)
  const [error, setError] = useState<string | null>(null)
  const heading = useRef<HTMLHeadingElement>(null)

  useEffect(() => {
    if (!signedIn) {
      return
    }
    let active = true
    setDetails(null)
    setError(null)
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
                <span className={index < details.bikes.length ? 'dock on' : 'dock'} key={index}>
                  {String(index + 1).padStart(2, '0')}
                </span>
              ))}
              <span className="dock-note">{details.bikes.length} docked · {details.freeDocks} free</span>
            </div>
          </section>

          <section className="panel" aria-labelledby="bikes-heading">
            <div className="panel-head"><h2 id="bikes-heading">Bikes at {details.name}</h2><span>Battery must be ≥ 20%</span></div>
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
                                <i className={bike.batteryPct < 20 ? 'low' : bike.batteryPct < 50 ? 'mid' : ''} style={{ width: `${bike.batteryPct}%` }} />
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
          </section>
        </>
      )}
    </Layout>
  )
}
