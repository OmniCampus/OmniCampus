import { FormEvent, useCallback, useEffect, useState } from 'react'
import { api } from './api'
import Layout from './Layout'

interface Ticket {
  id: string
  frameNumber: string
  severity: string
  status: string
  deadline: string
  assignedTechnicianId: string | null
  resolution: string | null
}

function when(instant: string): string {
  return new Date(instant).toLocaleString('en-GB', {
    dateStyle: 'medium', timeStyle: 'short', timeZone: 'Europe/Lisbon',
  })
}

export default function WorkListPage() {
  const [tickets, setTickets] = useState<Ticket[]>([])
  const [closing, setClosing] = useState<string | null>(null)
  const [resolution, setResolution] = useState('')
  const [error, setError] = useState<string | null>(null)
  const [loading, setLoading] = useState(true)
  const [busy, setBusy] = useState(false)

  const load = useCallback(async () => {
    try {
      setTickets(await api<Ticket[]>('/api/tickets/work-list'))
      setError(null)
    } catch (e) {
      setError((e as Error).message)
    } finally {
      setLoading(false)
    }
  }, [])

  useEffect(() => {
    void load()
  }, [load])

  async function closeTicket(event: FormEvent, id: string) {
    event.preventDefault()
    setBusy(true)
    setError(null)
    try {
      await api(`/api/tickets/${id}/close`, { method: 'PATCH', body: JSON.stringify({ resolution }) })
      setClosing(null)
      setResolution('')
      await load()
    } catch (e) {
      setError((e as Error).message)
    } finally {
      setBusy(false)
    }
  }

  return (
    <Layout title="Work list">
      <header className="page-head">
        <div>
          <h1>Work list</h1>
          <p className="lede">The tickets assigned to you, nearest deadline first. Close one with the work you did.</p>
        </div>
      </header>

      {error && <p className="alert" role="alert">Error: {error}</p>}
      {loading && <p className="status" role="status">Loading your work list…</p>}

      {!loading && !error && tickets.length === 0 && (
        <p className="panel empty">No ticket assigned.</p>
      )}
      {tickets.length > 0 && (
        <div className="stack">
          {tickets.map((ticket) => (
            <section className="panel ticket-card" key={ticket.id} aria-labelledby={`ticket-${ticket.id}`}>
              <div className="ticket-head">
                <div>
                  <h2 id={`ticket-${ticket.id}`}>{ticket.id} · bike {ticket.frameNumber}</h2>
                  <p>
                    <span className={ticket.severity === 'HIGH' ? 'state state-danger' : 'state state-warn'}>{ticket.severity}</span>{' '}
                    · deadline {when(ticket.deadline)} · {ticket.status.toLowerCase()}
                  </p>
                </div>
                <button className="btn btn-primary" type="button" onClick={() => { setClosing(ticket.id); setResolution('') }}>
                  Close ticket
                </button>
              </div>

              {closing === ticket.id && (
                <form className="ticket-close form-grid" onSubmit={(event) => void closeTicket(event, ticket.id)}>
                  <div className="field">
                    <label htmlFor={`resolution-${ticket.id}`}>Resolution</label>
                    <textarea id={`resolution-${ticket.id}`} required maxLength={500} value={resolution}
                      onChange={(e) => setResolution(e.target.value)} />
                  </div>
                  <div className="actions">
                    <button className="btn btn-primary" type="submit" disabled={busy}>Confirm close</button>
                    <button className="btn btn-ghost" type="button" onClick={() => setClosing(null)}>Cancel</button>
                  </div>
                </form>
              )}
            </section>
          ))}
        </div>
      )}
    </Layout>
  )
}
