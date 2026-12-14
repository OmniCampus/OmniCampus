import { useCallback, useEffect, useState } from 'react'
import { api } from './api'
import Layout from './Layout'

interface ContestedFine {
  id: string
  type: string
  amount: number
  reason: string
  status: string
  createdAt: string
  contest: { reason: string, contestedAt: string }
}

function when(instant: string): string {
  return new Date(instant).toLocaleString('en-GB', {
    dateStyle: 'medium', timeStyle: 'short', timeZone: 'Europe/Lisbon',
  })
}

/** SCRUM-63: the client manager decides on the contested fines (BR-24), always with a reply the rider reads. */
export default function ClientContestsPage() {
  const [fines, setFines] = useState<ContestedFine[]>([])
  const [replies, setReplies] = useState<Record<string, string>>({})
  const [error, setError] = useState<string | null>(null)
  const [loading, setLoading] = useState(true)
  const [busy, setBusy] = useState<string | null>(null)

  const load = useCallback(async () => {
    try {
      setFines(await api<ContestedFine[]>('/api/fines/contests'))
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

  async function decide(fine: ContestedFine, accepted: boolean) {
    setBusy(fine.id)
    setError(null)
    try {
      await api(`/api/fines/${fine.id}/contest/decision`, {
        method: 'POST',
        body: JSON.stringify({ accepted, reply: replies[fine.id].trim() }),
      })
      await load()
    } catch (e) {
      setError((e as Error).message)
    } finally {
      setBusy(null)
    }
  }

  return (
    <Layout title="Contested fines">
      <header className="page-head">
        <div>
          <h1>Contested fines</h1>
          <p className="lede">Accepting cancels the fine, or refunds it when it was paid. The rider reads your reply.</p>
        </div>
      </header>

      {error && <p className="alert" role="alert">Error: {error}</p>}
      {loading && <p className="status" role="status">Loading the contested fines…</p>}

      <section className="panel" aria-labelledby="contests-heading">
        <div className="panel-head"><h2 id="contests-heading">Waiting for a decision</h2><span>{fines.length}</span></div>
        {!loading && !error && fines.length === 0 && (
          <p className="empty">No contested fine is waiting for a decision.</p>
        )}
        {fines.length > 0 && (
          <div className="table-wrap">
            <table aria-labelledby="contests-heading">
              <thead>
                <tr>
                  <th scope="col">Fine</th>
                  <th scope="col">Amount</th>
                  <th scope="col">Why it is contested</th>
                  <th scope="col">Contested</th>
                  <th scope="col">Reply</th>
                  <th scope="col">Decision</th>
                </tr>
              </thead>
              <tbody>
                {fines.map((fine) => {
                  // Names the fine in every control of its row, for a screen reader.
                  const about = `the fine for ${fine.reason} of ${when(fine.createdAt)}`
                  const ready = busy !== fine.id && Boolean(replies[fine.id]?.trim())
                  return (
                    <tr key={fine.id}>
                      <td>{fine.reason}, {when(fine.createdAt)}</td>
                      <td>{Number(fine.amount).toFixed(2)} EUR, {fine.status === 'PAID' ? 'paid' : 'not paid'}</td>
                      <td>{fine.contest.reason}</td>
                      <td>{when(fine.contest.contestedAt)}</td>
                      <td>
                        <label className="sr-only" htmlFor={`reply-${fine.id}`}>Reply about {about}</label>
                        <input id={`reply-${fine.id}`} className="claim-reason" placeholder="Reply to the rider"
                          maxLength={255} value={replies[fine.id] ?? ''}
                          onChange={(e) => setReplies((current) => ({ ...current, [fine.id]: e.target.value }))} />
                      </td>
                      <td className="row-actions">
                        <div className="actions">
                          <button className="btn btn-primary" type="button" disabled={!ready}
                            aria-label={`Accept the contest of ${about}`} onClick={() => void decide(fine, true)}>Accept</button>
                          <button className="btn btn-ghost" type="button" disabled={!ready}
                            aria-label={`Reject the contest of ${about}`} onClick={() => void decide(fine, false)}>Reject</button>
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
    </Layout>
  )
}
