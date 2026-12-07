import { useEffect, useState } from 'react'
import { api } from './api'

type Offer = 'AVAILABLE' | 'CHARGING' | 'UNAVAILABLE'

interface DockedBike {
  id: string
  frameNumber: string
  type: string
  batteryPct: number | null
  offer: Offer
  /** Decided by the server (BR-04): only an AVAILABLE bike can be reserved. */
  reservable: boolean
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
  UNAVAILABLE: 'unavailable: no recent telemetry',
}

function typeText(type: string): string {
  return type.toLowerCase().replace(/_/g, '-')
}

/** US-03: a terminal's bikes with type, battery and whether each can be taken, and its free docks. */
export default function TerminalDetails({ terminalId, onClose }: { terminalId: string; onClose: () => void }) {
  const [details, setDetails] = useState<Details | null>(null)
  const [error, setError] = useState<string | null>(null)

  useEffect(() => {
    let active = true
    setDetails(null)
    setError(null)
    api<Details>(`/api/terminals/${terminalId}`)
      .then((loaded) => active && setDetails(loaded))
      .catch((e: Error) => active && setError(e.message))
    return () => {
      active = false
    }
  }, [terminalId])

  return (
    <section aria-label="Terminal details" aria-live="polite">
      {error && <p role="alert">Error: {error}</p>}
      {!details && !error && <p>Loading the terminal…</p>}
      {details && (
        <>
          <h2>{details.name}</h2>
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
      <button type="button" onClick={onClose}>
        Close the details
      </button>
    </section>
  )
}
