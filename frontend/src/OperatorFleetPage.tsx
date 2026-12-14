import { FormEvent, useCallback, useEffect, useRef, useState } from 'react'
import { api } from './api'
import Layout from './Layout'

interface Terminal {
  id: string
  name: string
  docks: number
  freeDocks: number
  availableBikes: number
  active: boolean
}

interface Bike {
  id: string
  frameNumber: string
  type: string
  batteryPct: number | null
  offer: string
}

interface TerminalDetails {
  id: string
  name: string
  docks: number
  freeDocks: number
  bikes: Bike[]
}

interface DamagePrice {
  item: string
  price: number
}

interface Inspection {
  fines: { amount: number, status: string }[]
  /** What was left of the plan's deposit; null when the bike came from a short ride. */
  depositRefund: number | null
}

const TYPES = [
  { value: 'E_BIKE', label: 'E-bike' },
  { value: 'CARGO_BIKE', label: 'Cargo bike' },
  { value: 'ADAPTED_BIKE', label: 'Adapted bike' },
]

const USAGES = [
  { value: 'SHORT', label: 'Short use' },
  { value: 'PLAN', label: 'Rental plan' },
]

function typeText(type: string): string {
  return type.toLowerCase().replace(/_/g, '-')
}

function money(amount: number): string {
  return `${Number(amount).toFixed(2)} EUR`
}

/** The result of an inspection in words: what was fined and what went back to the user (BR-22). */
function inspectionNote(bike: Bike, inspection: Inspection): string {
  const fined = inspection.fines.reduce((total, fine) => total + Number(fine.amount), 0)
  const damage = fined > 0 ? `damage fined: ${money(fined)}` : 'no damage'
  const deposit = inspection.depositRefund === null ? '' : `, deposit refunded: ${money(inspection.depositRefund)}`
  return `Bike ${bike.frameNumber} inspected, ${damage}${deposit}.`
}

export default function OperatorFleetPage() {
  const [terminals, setTerminals] = useState<Terminal[]>([])
  const [selected, setSelected] = useState('')
  const [details, setDetails] = useState<TerminalDetails | null>(null)
  const [name, setName] = useState('')
  const [docks, setDocks] = useState('')
  const [latitude, setLatitude] = useState('')
  const [longitude, setLongitude] = useState('')
  const [frameNumber, setFrameNumber] = useState('')
  const [type, setType] = useState('E_BIKE')
  const [usage, setUsage] = useState('SHORT')
  const [error, setError] = useState<string | null>(null)
  const [loading, setLoading] = useState(true)
  const [busy, setBusy] = useState(false)
  const [inspecting, setInspecting] = useState<Bike | null>(null)
  const [prices, setPrices] = useState<DamagePrice[]>([])
  const [damage, setDamage] = useState<string[]>([])
  const [inspected, setInspected] = useState<string | null>(null)
  const selectedRef = useRef('')

  const loadTerminals = useCallback(async () => {
    try {
      const list = await api<Terminal[]>('/api/terminals')
      setTerminals(list)
      setSelected((current) => current && list.some((terminal) => terminal.id === current) ? current : list[0]?.id ?? '')
      setError(null)
    } catch (e) {
      setError((e as Error).message)
    } finally {
      setLoading(false)
    }
  }, [])

  const loadDetails = useCallback(async () => {
    // Another terminal, another list of bikes: an open inspection never stays for a bike that is not shown.
    if (selectedRef.current !== selected) {
      setInspecting(null)
      setInspected(null)
    }
    selectedRef.current = selected
    setDetails(null)
    if (!selected) {
      return
    }
    const requested = selected
    try {
      const loaded = await api<TerminalDetails>(`/api/terminals/${requested}`)
      if (selectedRef.current === requested) {
        setDetails(loaded)
        setError(null)
      }
    } catch (e) {
      if (selectedRef.current === requested) {
        setError((e as Error).message)
      }
    }
  }, [selected])

  useEffect(() => {
    void loadTerminals()
  }, [loadTerminals])

  useEffect(() => {
    void loadDetails()
  }, [loadDetails])

  async function run(action: () => Promise<unknown>) {
    setBusy(true)
    setError(null)
    try {
      await action()
    } catch (e) {
      setError((e as Error).message)
    } finally {
      setBusy(false)
    }
  }

  async function registerTerminal(event: FormEvent) {
    event.preventDefault()
    await run(async () => {
      await api('/api/terminals', {
        method: 'POST',
        body: JSON.stringify({ name, docks: Number(docks), latitude: Number(latitude), longitude: Number(longitude) }),
      })
      setName('')
      setDocks('')
      setLatitude('')
      setLongitude('')
      await loadTerminals()
    })
  }

  async function registerBike(event: FormEvent) {
    event.preventDefault()
    await run(async () => {
      await api('/api/bikes', {
        method: 'POST',
        body: JSON.stringify({ frameNumber, type, usage, terminalId: selected }),
      })
      setFrameNumber('')
      await Promise.all([loadDetails(), loadTerminals()])
    })
  }

  async function deactivateTerminal(terminal: Terminal) {
    await run(async () => {
      await api(`/api/terminals/${terminal.id}/deactivate`, { method: 'PATCH' })
      await loadTerminals()
    })
  }

  async function lifecycle(bike: Bike, action: 'activate' | 'deactivate' | 'retire') {
    if (action === 'retire' && !window.confirm(`Retire bike ${bike.frameNumber}? This cannot be undone.`)) {
      return
    }
    await run(async () => {
      await api(`/api/bikes/${bike.id}/${action}`, { method: 'PATCH' })
      await Promise.all([loadDetails(), loadTerminals()])
    })
  }

  /** SCRUM-60: opens the inspection of a returned bike with the client's price list. */
  async function startInspection(bike: Bike) {
    await run(async () => {
      setInspected(null)
      setPrices(await api<DamagePrice[]>('/api/bikes/damage-prices'))
      setDamage([])
      setInspecting(bike)
    })
  }

  async function finishInspection(event: FormEvent) {
    event.preventDefault()
    if (!inspecting) {
      return
    }
    await run(async () => {
      const result = await api<Inspection>(`/api/bikes/${inspecting.id}/inspection`, {
        method: 'POST', body: JSON.stringify({ damage }),
      })
      setInspected(inspectionNote(inspecting, result))
      setInspecting(null)
      await Promise.all([loadDetails(), loadTerminals()])
    })
  }

  function toggleDamage(item: string) {
    setDamage((current) => current.includes(item) ? current.filter((each) => each !== item) : [...current, item])
  }

  return (
    <Layout title="Fleet">
      <header className="page-head">
        <div>
          <h1>Fleet</h1>
          <p className="lede">Terminals, docks and the bikes that move between them.</p>
        </div>
      </header>

      {error && <p className="alert" role="alert">Error: {error}</p>}
      {loading && <p className="status" role="status">Loading the fleet…</p>}

      <div className="fleet-layout">
        <div className="stack">
          <section className="panel" aria-labelledby="new-terminal-heading">
            <div className="panel-head"><h2 id="new-terminal-heading">Register a terminal</h2><span>Operator</span></div>
            <div className="section-body">
              <form className="form-grid" onSubmit={registerTerminal}>
                <div className="field"><label htmlFor="terminal-name">Name</label><input id="terminal-name" required value={name} onChange={(e) => setName(e.target.value)} /></div>
                <div className="field"><label htmlFor="terminal-docks">Docks</label><input id="terminal-docks" type="number" min={1} required value={docks} onChange={(e) => setDocks(e.target.value)} /></div>
                <div className="field-row">
                  <div className="field"><label htmlFor="terminal-latitude">Latitude</label><input id="terminal-latitude" type="number" step="any" required value={latitude} onChange={(e) => setLatitude(e.target.value)} /></div>
                  <div className="field"><label htmlFor="terminal-longitude">Longitude</label><input id="terminal-longitude" type="number" step="any" required value={longitude} onChange={(e) => setLongitude(e.target.value)} /></div>
                </div>
                <button className="btn btn-primary" type="submit" disabled={busy}>Register terminal</button>
              </form>
            </div>
          </section>

          <section className="panel" aria-labelledby="terminals-heading">
            <div className="panel-head"><h2 id="terminals-heading">Terminals</h2><span>{terminals.length}</span></div>
            {!loading && !error && terminals.length === 0 && (
              <p className="empty">No terminal is registered.</p>
            )}
            {terminals.length > 0 && (
              <div className="table-wrap">
                <table aria-labelledby="terminals-heading">
                  <thead>
                    <tr><th scope="col">Terminal</th><th scope="col">Docks free</th><th scope="col">Bikes</th><th scope="col">Active</th><th scope="col">Action</th></tr>
                  </thead>
                  <tbody>
                    {terminals.map((terminal) => (
                      <tr key={terminal.id}>
                        <td className="frame">{terminal.name}</td>
                        <td>{terminal.freeDocks} / {terminal.docks}</td>
                        <td>{terminal.availableBikes}</td>
                        <td><span className={terminal.active ? 'state' : 'state state-empty'}>{terminal.active ? 'active' : 'inactive'}</span></td>
                        <td>
                          {terminal.active && (
                            <button className="btn btn-ghost" type="button" aria-label={`Deactivate ${terminal.name}`} disabled={busy}
                              onClick={() => void deactivateTerminal(terminal)}>Deactivate</button>
                          )}
                        </td>
                      </tr>
                    ))}
                  </tbody>
                </table>
              </div>
            )}
          </section>
        </div>

        <section className="panel" aria-labelledby="fleet-bikes-heading">
          <div className="panel-head"><h2 id="fleet-bikes-heading">Bikes at {details?.name ?? 'the terminal'}</h2><span>One dock, one bike</span></div>
          <div className="section-body">
            <div className="field">
              <label htmlFor="fleet-terminal">Show bikes at</label>
              <select id="fleet-terminal" value={selected} onChange={(e) => setSelected(e.target.value)}>
                {terminals.map((terminal) => <option key={terminal.id} value={terminal.id}>{terminal.name}</option>)}
              </select>
            </div>

            <form className="form-grid fleet-bike-form" onSubmit={registerBike}>
              <div className="field">
                <label htmlFor="bike-terminal">Terminal</label>
                <select id="bike-terminal" required value={selected} onChange={(e) => setSelected(e.target.value)}>
                  {terminals.map((terminal) => <option key={terminal.id} value={terminal.id}>{terminal.name}</option>)}
                </select>
              </div>
              <div className="field"><label htmlFor="bike-frame">Frame number</label><input id="bike-frame" required value={frameNumber} onChange={(e) => setFrameNumber(e.target.value)} /></div>
              <div className="field-row">
                <div className="field">
                  <label htmlFor="bike-type">Type</label>
                  <select id="bike-type" value={type} onChange={(e) => setType(e.target.value)}>
                    {TYPES.map((option) => <option key={option.value} value={option.value}>{option.label}</option>)}
                  </select>
                </div>
                <div className="field">
                  <label htmlFor="bike-usage">Usage</label>
                  <select id="bike-usage" value={usage} onChange={(e) => setUsage(e.target.value)}>
                    {USAGES.map((option) => <option key={option.value} value={option.value}>{option.label}</option>)}
                  </select>
                </div>
              </div>
              <button className="btn btn-primary" type="submit" disabled={busy || !selected}>Register bike</button>
            </form>
          </div>

          {inspected && <p className="notice" role="status">{inspected}</p>}
          {inspecting && (
            <form className="fine-payment form-grid" aria-label={`Inspection of ${inspecting.frameNumber}`} onSubmit={finishInspection}>
              <fieldset className="damage-list">
                <legend>Damage found on {inspecting.frameNumber}</legend>
                {prices.map((each) => (
                  <label key={each.item}>
                    <input type="checkbox" checked={damage.includes(each.item)} onChange={() => toggleDamage(each.item)} />
                    {each.item.toLowerCase().replace(/_/g, ' ')}, {money(each.price)}
                  </label>
                ))}
              </fieldset>
              <p className="fine">The damage is fined to the last user, from a plan deposit first. Leave all unticked when there is none.</p>
              <div className="actions">
                <button className="btn btn-primary" type="submit" disabled={busy}>Finish inspection</button>
                <button className="btn btn-ghost" type="button" disabled={busy} onClick={() => setInspecting(null)}>Cancel</button>
              </div>
            </form>
          )}

          {details && (
            details.bikes.length === 0 ? (
              <p className="empty">No bike is docked at this terminal.</p>
            ) : (
              <div className="table-wrap">
                <table aria-labelledby="fleet-bikes-heading">
                  <thead><tr><th scope="col">Bike</th><th scope="col">Type</th><th scope="col">State</th><th scope="col">Actions</th></tr></thead>
                  <tbody>
                    {details.bikes.map((bike) => (
                      <tr key={bike.id}>
                        <td className="frame">{bike.frameNumber}<span className="bike-id">{bike.id}</span></td>
                        <td>{typeText(bike.type)}</td>
                        <td><span className="state state-empty">{bike.offer.toLowerCase().replace(/_/g, ' ')}</span></td>
                        <td className="row-actions">
                          <div className="actions">
                            {/* A returned plan bike waits in maintenance: one still offered to plans has no return to inspect. */}
                            {bike.offer !== 'PLAN_BIKE' && (
                              <button className="btn btn-ghost" type="button" aria-label={`Inspect ${bike.frameNumber}`} disabled={busy}
                                onClick={() => void startInspection(bike)}>Inspect</button>
                            )}
                            <button className="btn btn-ghost" type="button" disabled={busy} onClick={() => void lifecycle(bike, 'activate')}>Activate</button>
                            <button className="btn btn-ghost" type="button" disabled={busy} onClick={() => void lifecycle(bike, 'deactivate')}>Deactivate</button>
                            <button className="btn btn-danger" type="button" disabled={busy} onClick={() => void lifecycle(bike, 'retire')}>Retire</button>
                          </div>
                        </td>
                      </tr>
                    ))}
                  </tbody>
                </table>
              </div>
            )
          )}
        </section>
      </div>
    </Layout>
  )
}
