import { useCallback, useEffect, useState } from 'react'
import { api } from './api'

interface QueuedTicket {
  id: string
  frameNumber: string
  severity: string
  description: string | null
  status: 'OPEN' | 'ASSIGNED'
  deadline: string
  assignedTechnicianId: string | null
  sla: 'BREACHED' | 'AT_RISK' | 'ON_TRACK'
}

interface Technician {
  id: string
  name: string
}

const SLA: Record<QueuedTicket['sla'], { text: string, style: string }> = {
  BREACHED: { text: 'deadline passed', style: 'state state-danger' },
  AT_RISK: { text: 'at risk', style: 'state state-warn' },
  ON_TRACK: { text: 'on track', style: 'state' },
}

function when(instant: string): string {
  return new Date(instant).toLocaleString('en-GB', {
    dateStyle: 'medium', timeStyle: 'short', timeZone: 'Europe/Lisbon',
  })
}

/** SCRUM-77, SCRUM-79: the tickets not closed, the most urgent first, each assigned to a technician from here. */
export default function TicketQueue() {
  const [tickets, setTickets] = useState<QueuedTicket[] | null>(null)
  const [technicians, setTechnicians] = useState<Technician[]>([])
  const [chosen, setChosen] = useState<Record<string, string>>({})
  const [error, setError] = useState<string | null>(null)
  const [done, setDone] = useState<string | null>(null)
  const [busy, setBusy] = useState(false)

  const load = useCallback(async () => {
    const [queue, people] = await Promise.all([
      api<QueuedTicket[]>('/api/tickets/queue'), api<Technician[]>('/api/tickets/technicians'),
    ])
    setTickets(queue)
    setTechnicians(people)
  }, [])

  useEffect(() => {
    load().catch((e: Error) => setError(e.message))
  }, [load])

  /** A technician who was disabled since is not in the list any more, but the ticket still shows it has one. */
  function nameOf(id: string): string {
    return technicians.find((each) => each.id === id)?.name ?? 'a technician no longer enabled'
  }

  async function assign(ticket: QueuedTicket, technicianId: string) {
    setBusy(true)
    setError(null)
    setDone(null)
    try {
      await api(`/api/tickets/${ticket.id}/assignee`, { method: 'PATCH', body: JSON.stringify({ technicianId }) })
      setDone(`Ticket of bike ${ticket.frameNumber} assigned to ${nameOf(technicianId)}.`)
      setChosen((current) => ({ ...current, [ticket.id]: '' }))
      await load()
    } catch (e) {
      setError((e as Error).message)
    } finally {
      setBusy(false)
    }
  }

  return (
    <section className="panel ticket-queue" aria-labelledby="queue-heading">
      <div className="panel-head"><h2 id="queue-heading">To repair</h2><span>{tickets?.length ?? ''}</span></div>
      {error && <p className="alert" role="alert">Error: {error}</p>}
      {done && <p className="notice" role="status">{done}</p>}
      {!tickets && !error && <p className="status" role="status">Loading the tickets…</p>}
      {tickets?.length === 0 && <p className="empty">No ticket is waiting.</p>}
      {tickets && tickets.length > 0 && (
        <div className="table-wrap">
          <table aria-labelledby="queue-heading">
            <thead>
              <tr>
                <th scope="col">Bike</th>
                <th scope="col">Problem</th>
                <th scope="col">Deadline</th>
                <th scope="col">Assigned to</th>
                <th scope="col">Assign</th>
              </tr>
            </thead>
            <tbody>
              {tickets.map((ticket) => {
                const technician = chosen[ticket.id] ?? ''
                return (
                  <tr key={ticket.id}>
                    <td className="frame">{ticket.frameNumber}</td>
                    <td>{ticket.severity.toLowerCase()}: {ticket.description ?? 'no details'}</td>
                    <td>
                      {when(ticket.deadline)}, <span className={SLA[ticket.sla].style}>{SLA[ticket.sla].text}</span>
                    </td>
                    <td>{ticket.assignedTechnicianId ? nameOf(ticket.assignedTechnicianId) : 'nobody'}</td>
                    <td className="row-actions">
                      <div className="actions">
                        <select className="claim-reason" aria-label={`Technician for bike ${ticket.frameNumber}`} value={technician}
                          onChange={(e) => setChosen((current) => ({ ...current, [ticket.id]: e.target.value }))}>
                          <option value="">Choose a technician</option>
                          {technicians.filter((each) => each.id !== ticket.assignedTechnicianId)
                            .map((each) => <option key={each.id} value={each.id}>{each.name}</option>)}
                        </select>
                        <button className="btn btn-ghost" type="button" disabled={busy || !technician}
                          aria-label={`Assign the repair of bike ${ticket.frameNumber}`}
                          onClick={() => void assign(ticket, technician)}>Assign</button>
                      </div>
                    </td>
                  </tr>
                )
              })}
            </tbody>
          </table>
        </div>
      )}
    </section>
  )
}
