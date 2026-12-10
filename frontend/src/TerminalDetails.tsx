import { useEffect, useRef, useState } from 'react'
import { Link, Navigate, useParams } from 'react-router-dom'
import { api, getSession } from './api'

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
    <main style={{ fontFamily: 'sans-serif', padding: '2rem' }}>
      <p>
        <Link to="/map">Back to the map</Link>
      </p>
      {error && <p role="alert">Error: {error}</p>}
      {!details && !error && <p>Loading the terminal…</p>}
      {details && (
        <>
          <h1 ref={heading} tabIndex={-1}>
            {details.name}
          </h1>
          <p>
            {details.freeDocks} of {details.docks} docks free
          </p>
          {details.bikes.length === 0 ? (
            <p>No bike in its docks.</p>
          ) : (
            <table>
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
                    <td>{bike.frameNumber}</td>
                    <td>{typeText(bike.type)}</td>
                    <td>{bike.batteryPct === null ? 'unknown' : `${bike.batteryPct}%`}</td>
                    <td>{OFFER_TEXT[bike.offer]}</td>
                  </tr>
                ))}
              </tbody>
            </table>
          )}
        </>
      )}
    </main>
  )
}
