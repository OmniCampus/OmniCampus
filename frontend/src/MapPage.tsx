import { useEffect, useRef, useState } from 'react'
import { Link, Navigate, useNavigate } from 'react-router-dom'
import L from 'leaflet'
import 'leaflet/dist/leaflet.css'
import { api, getSession } from './api'
import Layout from './Layout'
import NearestSearch from './NearestSearch'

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

function stateClass(terminal: Terminal): string {
  return terminal.availability === 'FULL' ? 'state state-full' : terminal.availability === 'EMPTY' ? 'state state-empty' : 'state'
}

function counted(amount: number, noun: string): string {
  return `${amount} ${noun}${amount === 1 ? '' : 's'}`
}

/** What the permanent label reads: the counts of AC 1 plus the state word, never the state by shape or colour alone. */
function markerLabel(terminal: Terminal): string {
  return `${counted(terminal.availableBikes, 'bike')} · ${counted(terminal.freeDocks, 'dock')} — ${stateWord(terminal)}`
}

function markerText(terminal: Terminal): string {
  return `${terminal.name} — ${counted(terminal.availableBikes, 'bike')} available, `
    + `${counted(terminal.freeDocks, 'free dock')}, ${stateText(terminal)}`
}

const BIKE_TYPES = [
  { value: '', label: 'All bikes' },
  { value: 'E_BIKE', label: 'E-bike' },
  { value: 'CARGO_BIKE', label: 'Cargo bike' },
  { value: 'ADAPTED_BIKE', label: 'Adapted bike' },
]

/** Empty and full terminals get a bigger circle; the word on the marker carries the state, never the size alone. */
const RADIUS = { AVAILABLE: 8, EMPTY: 14, FULL: 14 }

function cells(terminal: Terminal) {
  return [
    ...Array.from({ length: terminal.availableBikes }, (_, i) => <i key={`bike-${i}`} />),
    ...Array.from({ length: terminal.freeDocks }, (_, i) => <i className="free" key={`free-${i}`} />),
  ]
}

/** US-02: the campus terminals on a map, with the bikes to take and the docks to return to. */
export default function MapPage() {
  const session = getSession()
  const signedIn = Boolean(session)
  const container = useRef<HTMLDivElement>(null)
  const map = useRef<L.Map | null>(null)
  const markers = useRef(new Map<string, L.CircleMarker>())
  const [terminals, setTerminals] = useState<Terminal[]>([])
  const [bikeType, setBikeType] = useState('')
  const [error, setError] = useState<string | null>(null)
  const [loading, setLoading] = useState(true)
  /** A marker opens the terminal's details page (US-03); the list links to the same page. */
  const navigate = useNavigate()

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
    if (!signedIn) {
      return
    }
    let active = true
    const load = () => {
      api<Terminal[]>(bikeType ? `/api/terminals?type=${bikeType}` : '/api/terminals')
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
        .finally(() => {
          if (active) {
            setLoading(false)
          }
        })
    }
    load()
    const timer = window.setInterval(load, POLL_MS)
    return () => {
      active = false
      window.clearInterval(timer)
    }
  }, [signedIn, bikeType])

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
          .bindPopup(markerText(terminal)).on('click', () => navigate(`/terminals/${terminal.id}`)).addTo(current))
      }
    }
    for (const [id, marker] of markers.current) {
      if (!shown.has(id)) {
        marker.remove()
        markers.current.delete(id)
      }
    }
  }, [terminals, navigate])

  if (!session) {
    return <Navigate to="/login" replace />
  }

  return (
    <Layout title="Find a bike">
      <header className="page-head">
        <div>
          <h1>Find a bike</h1>
          <p className="lede">Every terminal on campus, with the bikes to take and the docks to return to.</p>
        </div>
        <span className="live"><span className="live-dot" aria-hidden="true" />Updated every 20 seconds</span>
      </header>

      {error && <p className="alert" role="alert">Error: {error}</p>}
      {loading && <p className="status" role="status">Loading the terminals…</p>}

      <div className="map-layout">
        <section className="panel map-panel" aria-labelledby="campus-map-heading">
          <div className="panel-head">
            <h2 id="campus-map-heading">Campus de Santiago</h2>
            <span>{terminals.length} terminals</span>
          </div>
          <div
            ref={container}
            className="map-canvas"
            role="region"
            aria-label="Map of the campus terminals, with the same information in the list below"
          />
          <div className="map-foot">
            <span><b>Marker size</b> = empty or full; the label always carries the state.</span>
            <span>OpenStreetMap contributors</span>
          </div>
        </section>

        <section className="panel terminal-panel" aria-labelledby="terminals-heading">
          <div className="panel-head">
            <h2 id="terminals-heading">Terminals</h2>
            <span>Bikes · free docks</span>
          </div>
          <div className="section-body">
            <div className="field">
              <label htmlFor="terminal-type">Bike type</label>
              <select id="terminal-type" value={bikeType} onChange={(e) => setBikeType(e.target.value)}>
                {BIKE_TYPES.map((option) => (
                  <option key={option.value} value={option.value}>{option.label}</option>
                ))}
              </select>
            </div>
          </div>
          {!loading && !error && terminals.length === 0 && (
            <p className="empty">No terminal is registered.</p>
          )}
          <ul className="terminal-list">
            {terminals.map((terminal) => (
              <li key={terminal.id}>
                <button
                  className="terminal-row"
                  type="button"
                  onClick={() => map.current?.setView([terminal.latitude, terminal.longitude], 17)}
                >
                  <span className="terminal-name">{terminal.name}</span>{' '}
                  <span className={stateClass(terminal)}>{stateWord(terminal)}</span>{' '}
                  <span className="terminal-meta">
                    {counted(terminal.availableBikes, 'bike')} · {counted(terminal.freeDocks, 'free dock')}
                    <span className="mini-cells" aria-hidden="true">{cells(terminal)}</span>
                  </span>
                </button>
                <span className="sr-only">{markerText(terminal)}</span>
                <Link className="terminal-open" to={`/terminals/${terminal.id}`}>Bikes at {terminal.name}</Link>
              </li>
            ))}
          </ul>
          <NearestSearch terminals={terminals} />
        </section>
      </div>
    </Layout>
  )
}
