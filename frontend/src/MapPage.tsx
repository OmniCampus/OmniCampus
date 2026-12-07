import { useEffect, useRef, useState } from 'react'
import { Navigate } from 'react-router-dom'
import L from 'leaflet'
import 'leaflet/dist/leaflet.css'
import { api, getSession } from './api'
import TerminalDetails from './TerminalDetails'

interface Terminal {
  id: string
  name: string
  freeDocks: number
  availableBikes: number
  latitude: number
  longitude: number
  /** Empty and full are derived by the server (US-02), so the page never repeats the rule. */
  availability: 'AVAILABLE' | 'EMPTY' | 'FULL'
  /** An operator reads the deactivated terminals too; the map never draws them. */
  active: boolean
}

const CAMPUS: L.LatLngTuple = [40.6303, -8.6575]
/** The fleet moves slowly, and 20 seconds leaves room for the request inside the 30-second criterion (US-02). */
const POLL_MS = 20_000

function stateText(terminal: Terminal): string {
  switch (terminal.availability) {
    case 'EMPTY':
      return 'empty: no bike to take'
    case 'FULL':
      return 'full: no free dock'
    default:
      return 'available'
  }
}

function stateWord(terminal: Terminal): string {
  return terminal.availability.toLowerCase()
}

/** What the permanent label reads: the counts of AC 1 plus the state word, never the state by shape or colour alone. */
function markerLabel(terminal: Terminal): string {
  const bikes = terminal.availableBikes === 1 ? 'bike' : 'bikes'
  const docks = terminal.freeDocks === 1 ? 'dock' : 'docks'
  return `${terminal.availableBikes} ${bikes} · ${terminal.freeDocks} ${docks} — ${stateWord(terminal)}`
}

function markerText(terminal: Terminal): string {
  return `${terminal.name} — ${terminal.availableBikes} bikes available, ${terminal.freeDocks} free docks, ${stateText(terminal)}`
}

/** Empty and full terminals get a bigger circle; the word on the marker carries the state, never the size alone. */
const RADIUS = { AVAILABLE: 8, EMPTY: 14, FULL: 14 }

/** US-02: the campus terminals on a map, with the bikes to take and the docks to return to. */
export default function MapPage() {
  const session = getSession()
  const container = useRef<HTMLDivElement>(null)
  const map = useRef<L.Map | null>(null)
  const markers = useRef(new Map<string, L.CircleMarker>())
  const [terminals, setTerminals] = useState<Terminal[]>([])
  const [error, setError] = useState<string | null>(null)
  /** The terminal whose bikes are shown (US-03), opened from its marker or from the list. */
  const [selected, setSelected] = useState<string | null>(null)

  useEffect(() => {
    if (!container.current || map.current) {
      return
    }
    const created = L.map(container.current).setView(CAMPUS, 15)
    // The tile provider requires its attribution on the map (OpenStreetMap tile usage policy).
    L.tileLayer('https://tile.openstreetmap.org/{z}/{x}/{y}.png', {
      maxZoom: 19,
      attribution: '&copy; <a href="https://www.openstreetmap.org/copyright">OpenStreetMap</a> contributors',
    }).addTo(created)
    map.current = created
    return () => {
      created.remove()
      map.current = null
      markers.current.clear()
    }
  }, [])

  useEffect(() => {
    let active = true
    const load = () => {
      api<Terminal[]>('/api/terminals')
        .then((list) => {
          if (active) {
            // AC 4, once for the markers and the list: a deactivated terminal is never shown.
            setTerminals(list.filter((terminal) => terminal.active))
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
    const timer = window.setInterval(load, POLL_MS)
    return () => {
      active = false
      window.clearInterval(timer)
    }
  }, [])

  useEffect(() => {
    const current = map.current
    if (!current) {
      return
    }
    const shown = new Set<string>()
    for (const terminal of terminals) {
      shown.add(terminal.id)
      const at: L.LatLngTuple = [terminal.latitude, terminal.longitude]
      const existing = markers.current.get(terminal.id)
      if (existing) {
        existing.setLatLng(at).setRadius(RADIUS[terminal.availability])
          .setPopupContent(markerText(terminal)).setTooltipContent(markerLabel(terminal))
      } else {
        // A circle marker needs no image assets, so the bundler serves no broken icon. The permanent label carries
        // the counts and the empty or full state without a click, and the popup repeats them in words.
        markers.current.set(terminal.id, L.circleMarker(at, { radius: RADIUS[terminal.availability] })
          .bindTooltip(markerLabel(terminal), { permanent: true, direction: 'top' })
          .bindPopup(markerText(terminal)).on('click', () => setSelected(terminal.id)).addTo(current))
      }
    }
    for (const [id, marker] of markers.current) {
      if (!shown.has(id)) {
        marker.remove()
        markers.current.delete(id)
      }
    }
  }, [terminals])

  if (!session) {
    return <Navigate to="/login" replace />
  }

  return (
    <main style={{ fontFamily: 'sans-serif', padding: '2rem' }}>
      <h1>Campus terminals</h1>
      {error && <p role="alert">Error: {error}</p>}
      <div
        ref={container}
        role="region"
        aria-label="Map of the campus terminals, with the same information in the list below"
        style={{ height: '60vh', minHeight: '320px' }}
      />
      {/* The list is the accessible copy of the map: text, keyboard reachable, never colour alone. */}
      <h2>Terminals</h2>
      <ul>
        {terminals.map((terminal) => (
          <li key={terminal.id}>
            <button
              type="button"
              onClick={() => map.current?.setView([terminal.latitude, terminal.longitude], 17)}
            >
              {markerText(terminal)}
            </button>{' '}
            <button type="button" onClick={() => setSelected(terminal.id)}>
              Bikes at {terminal.name}
            </button>
          </li>
        ))}
      </ul>
      {selected && <TerminalDetails terminalId={selected} onClose={() => setSelected(null)} />}
    </main>
  )
}
