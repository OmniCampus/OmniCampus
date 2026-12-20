import { useCallback, useEffect, useState } from 'react'
import { api } from './api'
import Layout from './Layout'

interface Claim {
  id: string
  claimantName: string
  claimantEmail: string
  criterion: string
  status: string
  declaredAt: string
  decisionReason: string | null
}

function when(instant: string): string {
  return new Date(instant).toLocaleString('en-GB', {
    dateStyle: 'medium', timeStyle: 'short', timeZone: 'Europe/Lisbon',
  })
}

export default function ClientClaimsPage() {
  const [claims, setClaims] = useState<Claim[]>([])
  const [reasons, setReasons] = useState<Record<string, string>>({})
  const [error, setError] = useState<string | null>(null)
  const [loading, setLoading] = useState(true)
  const [busy, setBusy] = useState<string | null>(null)
  const [done, setDone] = useState<string | null>(null)

  const load = useCallback(async () => {
    try {
      setClaims(await api<Claim[]>('/api/client/priority-claims?status=PENDING'))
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

  async function decide(claim: Claim, decision: 'VERIFIED' | 'REJECTED') {
    setBusy(claim.id)
    setError(null)
    setDone(null)
    try {
      const reason = reasons[claim.id]?.trim()
      await api(`/api/client/priority-claims/${claim.id}/decision`, {
        method: 'POST',
        body: JSON.stringify(decision === 'REJECTED' ? { decision, reason } : { decision }),
      })
      setReasons((current) => {
        const next = { ...current }
        delete next[claim.id]
        return next
      })
      await load()
      setDone(`Claim of ${claim.claimantName} ${decision === 'VERIFIED' ? 'verified' : 'rejected'}.`)
    } catch (e) {
      setError((e as Error).message)
    } finally {
      setBusy(null)
    }
  }

  return (
    <Layout title="Priority claims">
      <header className="page-head">
        <div>
          <h1>Priority claims</h1>
          <p className="lede">Claims wait here until you verify or reject them. Reject needs a reason the rider can read.</p>
        </div>
      </header>

      {error && <p className="alert" role="alert">Error: {error}</p>}
      {done && <p className="notice" role="status">{done}</p>}
      {loading && <p className="status" role="status">Loading the pending claims…</p>}

      <section className="panel" aria-labelledby="claims-heading">
        <div className="panel-head"><h2 id="claims-heading">Pending claims</h2><span>{claims.length}</span></div>
        {!loading && !error && claims.length === 0 && (
          <p className="empty">No claim is waiting for a decision.</p>
        )}
        {claims.length > 0 && (
          <div className="table-wrap">
            <table aria-labelledby="claims-heading">
              <thead>
                <tr>
                  <th scope="col">Claimant</th>
                  <th scope="col">Criterion</th>
                  <th scope="col">Declared</th>
                  <th scope="col">Reason</th>
                  <th scope="col">Decision</th>
                </tr>
              </thead>
              <tbody>
                {claims.map((claim) => (
                  <tr key={claim.id}>
                    <td>
                      <span className="frame">{claim.claimantName}</span>
                      <span className="claimant-email">{claim.claimantEmail}</span>
                    </td>
                    <td>{claim.criterion.toLowerCase().replace(/_/g, ' ')}</td>
                    <td>{when(claim.declaredAt)}</td>
                    <td>
                      <label className="sr-only" htmlFor={`reason-${claim.id}`}>Reason</label>
                      <input id={`reason-${claim.id}`} className="claim-reason" placeholder="Reason if rejecting"
                        value={reasons[claim.id] ?? ''} onChange={(e) => setReasons((current) => ({ ...current, [claim.id]: e.target.value }))} />
                    </td>
                    <td className="row-actions">
                      <div className="actions">
                        <button className="btn btn-primary" type="button" disabled={busy === claim.id}
                          onClick={() => void decide(claim, 'VERIFIED')}>Verify</button>
                        <button className="btn btn-ghost" type="button" disabled={busy === claim.id || !(reasons[claim.id]?.trim())}
                          onClick={() => void decide(claim, 'REJECTED')}>Reject</button>
                      </div>
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        )}
      </section>
    </Layout>
  )
}
