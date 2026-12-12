import { FormEvent, useCallback, useEffect, useState } from 'react'
import { api } from './api'
import Layout from './Layout'

interface Claim {
  id: string
  userId: string
  criterion: string
  status: string
  declaredAt: string
  decidedAt: string | null
  decisionReason: string | null
}

interface Profile {
  id: string
  email: string
  fullName: string
  role: string
  group: string
  tier: number
  claims: Claim[]
}

const CRITERIA = [
  { value: 'REDUCED_MOBILITY', label: 'Reduced mobility' },
  { value: 'SOCIAL_SUPPORT_GRANT', label: 'Social support grant' },
  { value: 'DISTANCE_OVER_3_KM', label: 'More than 3 km from campus' },
]

function when(instant: string): string {
  return new Date(instant).toLocaleString('en-GB', {
    dateStyle: 'medium', timeStyle: 'short', timeZone: 'Europe/Lisbon',
  })
}

function claimClass(status: string): string {
  if (status === 'VERIFIED') return 'state'
  if (status === 'PENDING') return 'state state-warn'
  return 'state state-danger'
}

export default function ProfilePage() {
  const [profile, setProfile] = useState<Profile | null>(null)
  const [criterion, setCriterion] = useState('REDUCED_MOBILITY')
  const [error, setError] = useState<string | null>(null)
  const [loading, setLoading] = useState(true)
  const [declaring, setDeclaring] = useState(false)

  const load = useCallback(async () => {
    try {
      setProfile(await api<Profile>('/api/me'))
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

  async function declare(event: FormEvent) {
    event.preventDefault()
    setDeclaring(true)
    setError(null)
    try {
      await api('/api/me/priority-claims', { method: 'POST', body: JSON.stringify({ criterion }) })
      await load()
    } catch (e) {
      setError((e as Error).message)
    } finally {
      setDeclaring(false)
    }
  }

  const pending = profile?.claims.some((claim) => claim.status === 'PENDING') ?? false

  return (
    <Layout title="My profile">
      <header className="page-head">
        <div>
          <h1>My profile</h1>
          <p className="lede">Your account, your tier and the priority claims the Mobility Office has decided.</p>
        </div>
      </header>

      {error && <p className="alert" role="alert">Error: {error}</p>}
      {loading && <p className="status" role="status">Loading your profile…</p>}

      {profile && (
        <div className="profile-layout">
          <section className="panel" aria-labelledby="details-heading">
            <div className="panel-head"><h2 id="details-heading">My details</h2><span>{profile.role.replace(/_/g, ' ').toLowerCase()}</span></div>
            <div className="section-body">
              <dl className="kv">
                <dt>Name</dt><dd>{profile.fullName}</dd>
                <dt>Email</dt><dd>{profile.email}</dd>
                <dt>Group</dt><dd>{profile.group}</dd>
                <dt>Tier</dt><dd>Tier {profile.tier}</dd>
              </dl>
            </div>
          </section>

          <div className="stack">
            <section className="panel" aria-labelledby="claims-heading">
              <div className="panel-head"><h2 id="claims-heading">Priority claims</h2><span>{profile.claims.length}</span></div>
              {profile.claims.length === 0 ? (
                <p className="empty">You have no priority claims.</p>
              ) : (
                <div className="table-wrap">
                  <table aria-labelledby="claims-heading">
                    <thead>
                      <tr>
                        <th scope="col">Criterion</th>
                        <th scope="col">Status</th>
                        <th scope="col">Declared</th>
                        <th scope="col">Decision</th>
                      </tr>
                    </thead>
                    <tbody>
                      {profile.claims.map((claim) => (
                        <tr key={claim.id}>
                          <td>{claim.criterion.toLowerCase().replace(/_/g, ' ')}</td>
                          <td><span className={claimClass(claim.status)}>{claim.status.toLowerCase()}</span></td>
                          <td>{when(claim.declaredAt)}</td>
                          <td>{claim.decisionReason ?? (claim.status === 'PENDING' ? 'under review' : '—')}</td>
                        </tr>
                      ))}
                    </tbody>
                  </table>
                </div>
              )}
            </section>

            <section className="panel" aria-labelledby="declare-heading">
              <div className="panel-head"><h2 id="declare-heading">Declare a claim</h2><span>Reviewed by the Mobility Office</span></div>
              <div className="section-body">
                {pending ? (
                  <p className="notice">Your claim is under review. You can declare another criterion when it is decided.</p>
                ) : (
                  <form className="form-grid" onSubmit={declare}>
                    <div className="field">
                      <label htmlFor="criterion">Criterion</label>
                      <select id="criterion" value={criterion} onChange={(e) => setCriterion(e.target.value)}>
                        {CRITERIA.map((option) => <option key={option.value} value={option.value}>{option.label}</option>)}
                      </select>
                    </div>
                    <p className="fine">A claim counts only after the client manager verifies it. A decided claim stays in this table with its reason.</p>
                    <button className="btn btn-primary" type="submit" disabled={declaring}>
                      {declaring ? 'Declaring…' : 'Declare'}
                    </button>
                  </form>
                )}
              </div>
            </section>
          </div>
        </div>
      )}
    </Layout>
  )
}
