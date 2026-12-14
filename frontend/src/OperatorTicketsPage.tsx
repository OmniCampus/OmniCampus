import { FormEvent, useState } from 'react'
import { api } from './api'
import Layout from './Layout'
import TicketQueue from './TicketQueue'

interface Ticket {
  id: string
  bikeId: string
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

export default function OperatorTicketsPage() {
  const [bikeId, setBikeId] = useState('')
  const [severity, setSeverity] = useState('NORMAL')
  const [description, setDescription] = useState('')
  const [tickets, setTickets] = useState<Ticket[]>([])
  const [loadedBike, setLoadedBike] = useState<string | null>(null)
  const [error, setError] = useState<string | null>(null)
  const [busy, setBusy] = useState(false)
  /** Counts the tickets opened here, so the queue is read again after each one. */
  const [opened, setOpened] = useState(0)

  async function openTicket(event: FormEvent) {
    event.preventDefault()
    setBusy(true)
    setError(null)
    try {
      await api<Ticket>('/api/tickets', {
        method: 'POST',
        body: JSON.stringify({ bikeId, severity, description }),
      })
      setOpened((count) => count + 1)
      const list = await api<Ticket[]>(`/api/tickets?bikeId=${encodeURIComponent(bikeId)}`)
      setTickets(list)
      setLoadedBike(bikeId)
      setDescription('')
    } catch (e) {
      setError((e as Error).message)
    } finally {
      setBusy(false)
    }
  }

  return (
    <Layout title="Tickets">
      <header className="page-head">
        <div>
          <h1>Tickets</h1>
          <p className="lede">Assign each ticket to a technician, the most urgent first, or open one for a bike.</p>
        </div>
      </header>

      {error && <p className="alert" role="alert">Error: {error}</p>}

      <TicketQueue key={opened} />

      <div className="tickets-layout">
        <section className="panel" aria-labelledby="open-ticket-heading">
          <div className="panel-head"><h2 id="open-ticket-heading">Open a ticket</h2><span>Operator</span></div>
          <div className="section-body">
            <form className="form-grid" onSubmit={openTicket}>
              <div className="field">
                <label htmlFor="ticket-bike">Bike ID</label>
                <input id="ticket-bike" required value={bikeId} onChange={(e) => setBikeId(e.target.value)} />
              </div>
              <div className="field">
                <label htmlFor="ticket-severity">Severity</label>
                <select id="ticket-severity" value={severity} onChange={(e) => setSeverity(e.target.value)}>
                  <option value="HIGH">HIGH · safety issue, 8 hours</option>
                  <option value="NORMAL">NORMAL · 48 hours</option>
                </select>
              </div>
              <div className="field">
                <label htmlFor="ticket-description">Description</label>
                <textarea id="ticket-description" required value={description} onChange={(e) => setDescription(e.target.value)} />
              </div>
              <button className="btn btn-primary" type="submit" disabled={busy}>Open ticket</button>
            </form>
          </div>
        </section>

        <section className="panel" aria-labelledby="tickets-heading">
          <div className="panel-head"><h2 id="tickets-heading">Tickets of this bike</h2><span>{loadedBike ?? '—'}</span></div>
          {!loadedBike ? (
            <p className="empty">Open a ticket to see the bike's history.</p>
          ) : tickets.length === 0 ? (
            <p className="empty">No ticket is open for this bike.</p>
          ) : (
            <div className="table-wrap">
              <table aria-labelledby="tickets-heading">
                <thead>
                  <tr><th scope="col">Ticket</th><th scope="col">Severity</th><th scope="col">Status</th><th scope="col">Deadline</th><th scope="col">Technician</th><th scope="col">Resolution</th></tr>
                </thead>
                <tbody>
                  {tickets.map((ticket) => (
                    <tr key={ticket.id}>
                      <td className="frame">{ticket.id}</td>
                      <td><span className={ticket.severity === 'HIGH' ? 'state state-danger' : 'state state-warn'}>{ticket.severity}</span></td>
                      <td>{ticket.status.toLowerCase()}</td>
                      <td>{when(ticket.deadline)}</td>
                      <td>{ticket.assignedTechnicianId ?? 'unassigned'}</td>
                      <td>{ticket.resolution ?? '—'}</td>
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
