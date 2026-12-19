import { FormEvent, useState } from 'react'
import { Link } from 'react-router-dom'
import { api } from './api'

interface NearestTerminal {
  id: string
  name: string
  distanceMeters: number
  availableBikes: number
  freeDocks: number
}

interface Props {
  /** The terminals the user can choose as the starting point when they do not share their location (US-04). */
  terminals: { id: string; name: string }[]
}

/** What the user looks for: any bike, a bike of a type (BR-04) or a free dock (BR-05). */
const NEEDS = [
  { value: 'BIKE', label: 'a bike' },
  { value: 'E_BIKE', label: 'an e-bike' },
  { value: 'CARGO_BIKE', label: 'a cargo bike' },
  { value: 'ADAPTED_BIKE', label: 'an adapted bike' },
  { value: 'DOCK', label: 'a free dock' },
]

/** How many terminals the answer lists. */
const LIMIT = 5

function counted(amount: number, noun: string): string {
  return `${amount} ${noun}${amount === 1 ? '' : 's'}`
}

function query(need: string): string {
  if (need === 'BIKE' || need === 'DOCK') {
    return `need=${need}`
  }
  return `need=BIKE&type=${need}`
}

function myLocation(): Promise<string> {
  return new Promise((resolve, reject) => {
    if (!navigator.geolocation) {
      reject(new Error('no location'))
      return
    }
    navigator.geolocation.getCurrentPosition(
      (position) => resolve(`latitude=${position.coords.latitude}&longitude=${position.coords.longitude}`),
      () => reject(new Error('no location')),
    )
  })
}

/** US-04: the nearest terminals with a bike or a free dock, from my location or from a terminal I choose. */
export default function NearestSearch({ terminals }: Props) {
  const [need, setNeed] = useState('BIKE')
  const [from, setFrom] = useState('')
  const [found, setFound] = useState<NearestTerminal[] | null>(null)
  const [error, setError] = useState<string | null>(null)

  const search = async (event: FormEvent) => {
    event.preventDefault()
    setError(null)
    let start: string
    if (from) {
      start = `from=${encodeURIComponent(from)}`
    } else {
      try {
        start = await myLocation()
      } catch {
        setFound(null)
        setError('Your location is not shared: choose a starting terminal.')
        return
      }
    }
    try {
      setFound(await api<NearestTerminal[]>(`/api/terminals/nearest?${start}&${query(need)}&limit=${LIMIT}`))
    } catch (e) {
      setFound(null)
      setError(`Error: ${(e as Error).message}`)
    }
  }

  return (
    <section className="nearest" aria-labelledby="nearest-title">
      <h2 id="nearest-title">Nearest terminal</h2>
      <form onSubmit={search}>
        <div className="field">
          <label htmlFor="nearest-need">Looking for</label>
          <select id="nearest-need" value={need} onChange={(e) => setNeed(e.target.value)}>
            {NEEDS.map((option) => (
              <option key={option.value} value={option.value}>{option.label}</option>
            ))}
          </select>
        </div>
        <div className="field">
          <label htmlFor="nearest-from">Starting from</label>
          <select id="nearest-from" value={from} onChange={(e) => setFrom(e.target.value)}>
            <option value="">my location</option>
            {terminals.map((terminal) => (
              <option key={terminal.id} value={terminal.id}>{terminal.name}</option>
            ))}
          </select>
        </div>
        <button className="btn btn-primary" type="submit">Find the nearest</button>
      </form>
      {error && <p className="alert" role="alert">{error}</p>}
      {found && found.length === 0 && <p className="result">No terminal has what you are looking for.</p>}
      {found && found.length > 0 && (
        <div className="result">
          <ol aria-label="Nearest terminals">
            {found.map((terminal) => (
              <li key={terminal.id}>
                <Link to={`/terminals/${terminal.id}`}>{terminal.name}</Link>
                {` — ${terminal.distanceMeters} m — ${counted(terminal.availableBikes, 'bike')}, `
                  + counted(terminal.freeDocks, 'free dock')}
              </li>
            ))}
          </ol>
        </div>
      )}
    </section>
  )
}
