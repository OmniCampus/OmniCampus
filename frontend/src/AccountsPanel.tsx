import { FormEvent, useCallback, useEffect, useState } from 'react'
import { api } from './api'

interface Account {
  id: string
  email: string
  fullName: string
  role: string
  enabled: boolean
}

interface Change {
  field: string
  oldValue: string
  newValue: string
  changedBy: string
  changedAt: string
}

const ROLES = ['END_USER', 'OPERATOR', 'TECHNICIAN', 'CLIENT_MANAGER', 'ADMIN']

function roleText(role: string): string {
  return role.toLowerCase().replace(/_/g, ' ')
}

function when(instant: string): string {
  return new Date(instant).toLocaleString('en-GB', {
    dateStyle: 'medium', timeStyle: 'short', timeZone: 'Europe/Lisbon',
  })
}

/** A recorded change in words; the status is recorded as the field "enabled" with true or false. */
function changeText(change: Change): string {
  if (change.oldValue === 'true' || change.oldValue === 'false') {
    return change.newValue === 'true' ? 'enabled' : 'disabled'
  }
  return `role changed from ${roleText(change.oldValue)} to ${roleText(change.newValue)}`
}

/** SCRUM-69: the admin searches accounts, changes their role, enables or disables them and reads what changed. */
export default function AccountsPanel() {
  const [accounts, setAccounts] = useState<Account[] | null>(null)
  const [query, setQuery] = useState('')
  const [role, setRole] = useState('')
  const [roles, setRoles] = useState<Record<string, string>>({})
  const [history, setHistory] = useState<{ account: Account, changes: Change[] } | null>(null)
  const [error, setError] = useState<string | null>(null)
  const [done, setDone] = useState<string | null>(null)
  const [busy, setBusy] = useState(false)

  const search = useCallback(async (text: string, ofRole: string) => {
    const params = new URLSearchParams()
    if (text.trim()) {
      params.set('query', text.trim())
    }
    if (ofRole) {
      params.set('role', ofRole)
    }
    setAccounts(await api<Account[]>(`/api/users?${params}`))
    setRoles({})
  }, [])

  const run = useCallback(async (action: () => Promise<void>) => {
    setBusy(true)
    setError(null)
    setDone(null)
    try {
      await action()
    } catch (e) {
      setError((e as Error).message)
    } finally {
      setBusy(false)
    }
  }, [])

  useEffect(() => {
    void run(() => search('', ''))
  }, [run, search])

  function submit(event: FormEvent) {
    event.preventDefault()
    void run(async () => {
      setHistory(null)
      await search(query, role)
    })
  }

  /** The row follows the server's answer; the list is not searched again, so the changed account stays in sight. */
  function change(account: Account, what: 'role' | 'status', body: object, text: string) {
    void run(async () => {
      const changed = await api<Account>(`/api/users/${account.id}/${what}`, { method: 'PATCH', body: JSON.stringify(body) })
      setAccounts((current) => current && current.map((each) => (each.id === changed.id ? changed : each)))
      setHistory(null)
      setDone(`${changed.fullName} ${text}.`)
    })
  }

  function showHistory(account: Account) {
    void run(async () => {
      setHistory({ account, changes: await api<Change[]>(`/api/users/${account.id}/changes`) })
    })
  }

  return (
    <section className="panel" aria-labelledby="accounts-heading">
      <div className="panel-head"><h2 id="accounts-heading">Accounts</h2><span>{accounts?.length ?? ''}</span></div>
      <form className="section-body form-grid" role="search" onSubmit={submit}>
        <div className="field-row">
          <div className="field">
            <label htmlFor="account-query">Name or email</label>
            <input id="account-query" type="search" value={query} onChange={(e) => setQuery(e.target.value)} />
          </div>
          <div className="field">
            <label htmlFor="account-role">Only this role</label>
            <select id="account-role" value={role} onChange={(e) => setRole(e.target.value)}>
              <option value="">Every role</option>
              {ROLES.map((each) => <option key={each} value={each}>{roleText(each)}</option>)}
            </select>
          </div>
        </div>
        <div className="actions">
          <button className="btn btn-primary" type="submit" disabled={busy}>Search</button>
        </div>
      </form>

      {error && <p className="alert" role="alert">Error: {error}</p>}
      {done && <p className="notice" role="status">{done}</p>}
      {accounts?.length === 0 && <p className="empty">No account matches.</p>}
      {accounts && accounts.length > 0 && (
        <div className="table-wrap">
          <table aria-labelledby="accounts-heading">
            <thead>
              <tr>
                <th scope="col">Account</th>
                <th scope="col">Role</th>
                <th scope="col">Status</th>
                <th scope="col">Actions</th>
              </tr>
            </thead>
            <tbody>
              {accounts.map((account) => {
                const chosen = roles[account.id] ?? account.role
                return (
                  <tr key={account.id}>
                    <td>
                      <span className="frame">{account.fullName}</span>
                      <span className="claimant-email">{account.email}</span>
                    </td>
                    <td className="row-actions">
                      <div className="actions">
                        <select className="claim-reason" aria-label={`Role of ${account.fullName}`} value={chosen}
                          onChange={(e) => setRoles((current) => ({ ...current, [account.id]: e.target.value }))}>
                          {ROLES.map((each) => <option key={each} value={each}>{roleText(each)}</option>)}
                        </select>
                        <button className="btn btn-ghost" type="button" disabled={busy || chosen === account.role}
                          aria-label={`Save the role of ${account.fullName}`}
                          onClick={() => change(account, 'role', { role: chosen }, `is now ${roleText(chosen)}`)}>Save role</button>
                      </div>
                    </td>
                    <td><span className={account.enabled ? 'state' : 'state state-danger'}>{account.enabled ? 'enabled' : 'disabled'}</span></td>
                    <td className="row-actions">
                      <div className="actions">
                        <button className="btn btn-ghost" type="button" disabled={busy}
                          aria-label={`${account.enabled ? 'Disable' : 'Enable'} ${account.fullName}`}
                          onClick={() => change(account, 'status', { enabled: !account.enabled },
                            account.enabled ? 'is disabled and signed out' : 'is enabled')}>
                          {account.enabled ? 'Disable' : 'Enable'}
                        </button>
                        <button className="btn btn-ghost" type="button" disabled={busy}
                          aria-label={`Changes of ${account.fullName}`} onClick={() => showHistory(account)}>Changes</button>
                      </div>
                    </td>
                  </tr>
                )
              })}
            </tbody>
          </table>
        </div>
      )}

      {history && (
        <div className="fine-payment" role="region" aria-label={`Changes of ${history.account.fullName}`}>
          <h3>Changes of {history.account.fullName}</h3>
          {history.changes.length === 0 ? <p>The role and status never changed.</p> : (
            <ul>
              {history.changes.map((each) => (
                <li key={`${each.changedAt}-${each.field}`}>
                  {when(each.changedAt)}: {changeText(each)}, by{' '}
                  {accounts?.find((account) => account.id === each.changedBy)?.fullName ?? `admin ${each.changedBy}`}
                </li>
              ))}
            </ul>
          )}
        </div>
      )}
    </section>
  )
}
