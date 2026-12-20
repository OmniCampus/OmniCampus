import { FormEvent, useCallback, useEffect, useState } from 'react'
import { api } from './api'
import Layout from './Layout'

interface Terminal {
  id: string
  name: string
  freeDocks: number
  active: boolean
}

interface Bike {
  id: string
  frameNumber: string
  offer: string
}

interface InTransit {
  bikeId: string
  frameNumber: string
  toTerminalId: string
  startedAt: string
}

function when(instant: string): string {
  return new Date(instant).toLocaleString('en-GB', {
    dateStyle: 'medium', timeStyle: 'short', timeZone: 'Europe/Lisbon',
  })
}

/** The offers of a bike that cannot be moved: it is held for a user, in use or retired (BR-26). */
const NOT_MOVABLE = ['RESERVED', 'UNAVAILABLE']

/** SCRUM-74: the operator sends a bike to another terminal and confirms when it arrives. */
export default function OperatorRelocationsPage() {
  const [terminals, setTerminals] = useState<Terminal[]>([])
  const [inTransit, setInTransit] = useState<InTransit[] | null>(null)
  const [from, setFrom] = useState('')
  const [bikes, setBikes] = useState<Bike[] | null>(null)
  const [bike, setBike] = useState('')
  const [to, setTo] = useState('')
  const [error, setError] = useState<string | null>(null)
  const [done, setDone] = useState<string | null>(null)
  const [busy, setBusy] = useState(false)

  const load = useCallback(async () => {
    const [list, moving] = await Promise.all([
      api<Terminal[]>('/api/terminals'), api<InTransit[]>('/api/bikes/in-transit'),
    ])
    setTerminals(list)
    setInTransit(moving)
  }, [])

  useEffect(() => {
    load().catch((e: Error) => setError(e.message))
  }, [load])

  useEffect(() => {
    setBikes(null)
    setBike('')
    if (!from) {
      return
    }
    let active = true
    api<{ bikes: Bike[] }>(`/api/terminals/${from}`)
      .then((details) => active && setBikes(details.bikes.filter((each) => !NOT_MOVABLE.includes(each.offer))))
      .catch((e: Error) => active && setError(e.message))
    return () => {
      active = false
    }
  }, [from])

  const nameOf = (id: string) => terminals.find((terminal) => terminal.id === id)?.name ?? id
  const sources = terminals.filter((terminal) => terminal.active)
  const targets = terminals.filter((terminal) => terminal.active && terminal.freeDocks > 0 && terminal.id !== from)

  async function run(action: () => Promise<string>) {
    setBusy(true)
    setError(null)
    setDone(null)
    try {
      setDone(await action())
      await load()
    } catch (e) {
      setError((e as Error).message)
    } finally {
      setBusy(false)
    }
  }

  function start(event: FormEvent) {
    event.preventDefault()
    void run(async () => {
      await api(`/api/bikes/${bike}/relocations`, { method: 'POST', body: JSON.stringify({ toTerminalId: to }) })
      const frame = bikes?.find((each) => each.id === bike)?.frameNumber ?? bike
      setFrom('')
      setTo('')
      return `${frame} is on its way to ${nameOf(to)}.`
    })
  }

  function arrived(moving: InTransit) {
    void run(async () => {
      await api(`/api/bikes/${moving.bikeId}/arrival`, { method: 'PATCH' })
      return `${moving.frameNumber} arrived at ${nameOf(moving.toTerminalId)}.`
    })
  }

  return (
    <Layout title="Relocations">
      <header className="page-head">
        <div>
          <h1>Relocations</h1>
          <p className="lede">Move bikes to where they are needed. A dock is kept for each bike until it arrives.</p>
        </div>
      </header>

      {error && <p className="alert" role="alert">Error: {error}</p>}
      {done && <p className="notice" role="status">{done}</p>}

      <div className="stack">
        <section className="panel" aria-labelledby="move-heading">
          <div className="panel-head"><h2 id="move-heading">Move a bike</h2><span>Available or in maintenance</span></div>
          <form className="section-body form-grid" onSubmit={start}>
            <div className="field-row">
              <div className="field">
                <label htmlFor="move-from">From</label>
                <select id="move-from" required value={from} onChange={(e) => {
                  setFrom(e.target.value)
                  setTo('')
                }}>
                  <option value="">Choose a terminal</option>
                  {sources.map((terminal) => <option key={terminal.id} value={terminal.id}>{terminal.name}</option>)}
                </select>
              </div>
              <div className="field">
                <label htmlFor="move-bike">Bike</label>
                <select id="move-bike" required disabled={!bikes?.length} value={bike} onChange={(e) => setBike(e.target.value)}>
                  <option value="">{bikes?.length === 0 ? 'No bike can be moved from here' : 'Choose a bike'}</option>
                  {bikes?.map((each) => <option key={each.id} value={each.id}>{each.frameNumber}</option>)}
                </select>
              </div>
            </div>
            <div className="field">
              <label htmlFor="move-to">To</label>
              <select id="move-to" required value={to} onChange={(e) => setTo(e.target.value)}>
                <option value="">Choose a terminal with a free dock</option>
                {targets.map((terminal) => (
                  <option key={terminal.id} value={terminal.id}>{terminal.name}, {terminal.freeDocks} free</option>
                ))}
              </select>
            </div>
            <div className="actions">
              <button className="btn btn-primary" type="submit" disabled={busy}>Start moving</button>
            </div>
          </form>
        </section>

        <section className="panel" aria-labelledby="transit-heading">
          <div className="panel-head"><h2 id="transit-heading">In transit</h2><span>{inTransit?.length ?? ''}</span></div>
          {!inTransit && !error && <p className="status" role="status">Loading the bikes in transit…</p>}
          {inTransit?.length === 0 && <p className="empty">No bike is in transit.</p>}
          {inTransit && inTransit.length > 0 && (
            <div className="table-wrap">
              <table aria-labelledby="transit-heading">
                <thead>
                  <tr>
                    <th scope="col">Bike</th>
                    <th scope="col">To</th>
                    <th scope="col">Since</th>
                    <th scope="col">Arrival</th>
                  </tr>
                </thead>
                <tbody>
                  {inTransit.map((each) => (
                    <tr key={each.bikeId}>
                      <td className="frame">{each.frameNumber}</td>
                      <td>{nameOf(each.toTerminalId)}</td>
                      <td>{when(each.startedAt)}</td>
                      <td className="row-actions">
                        <button className="btn btn-ghost" type="button" disabled={busy}
                          aria-label={`Confirm the arrival of ${each.frameNumber}`} onClick={() => arrived(each)}>Confirm arrival</button>
                      </td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>
          )}
        </section>
      </div>
    </Layout>
  )
}
