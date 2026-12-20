import { useCallback, useEffect, useState } from 'react'
import { api } from './api'
import Layout from './Layout'

interface Rule {
  key: string
  value: string
}

interface RuleChange {
  rule: string
  oldValue: string
  newValue: string
  changedBy: string
  changedAt: string
}

function when(instant: string): string {
  return new Date(instant).toLocaleString('en-GB', {
    dateStyle: 'medium', timeStyle: 'short', timeZone: 'Europe/Lisbon',
  })
}

export default function ClientRulesPage() {
  const [rules, setRules] = useState<Rule[]>([])
  const [values, setValues] = useState<Record<string, string>>({})
  const [history, setHistory] = useState<RuleChange[]>([])
  const [error, setError] = useState<string | null>(null)
  const [loading, setLoading] = useState(true)
  const [busy, setBusy] = useState<string | null>(null)
  const [done, setDone] = useState<string | null>(null)

  const load = useCallback(async () => {
    try {
      const [loadedRules, loadedHistory] = await Promise.all([
        api<Rule[]>('/api/rules'),
        api<RuleChange[]>('/api/rules/history'),
      ])
      setRules(loadedRules)
      setValues(Object.fromEntries(loadedRules.map((rule) => [rule.key, rule.value])))
      setHistory(loadedHistory)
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

  async function save(key: string) {
    setBusy(key)
    setError(null)
    setDone(null)
    try {
      await api(`/api/rules/${key}`, { method: 'PATCH', body: JSON.stringify({ value: values[key] }) })
      await load()
      setDone(`Rule ${key} saved.`)
    } catch (e) {
      setError((e as Error).message)
    } finally {
      setBusy(null)
    }
  }

  return (
    <Layout title="Rules of use">
      <header className="page-head">
        <div>
          <h1>Rules of use</h1>
          <p className="lede">The policy the fleet enforces. Values come from the server; every change is recorded.</p>
        </div>
      </header>

      {error && <p className="alert" role="alert">Error: {error}</p>}
      {done && <p className="notice" role="status">{done}</p>}
      {loading && <p className="status" role="status">Loading the rules…</p>}

      {!loading && !error && (
        <div className="stack">
          <section className="panel" aria-labelledby="rules-heading">
            <div className="panel-head"><h2 id="rules-heading">Rules</h2><span>{rules.length}</span></div>
            {rules.length === 0 ? (
              <p className="empty">No rule is configured.</p>
            ) : (
              <div className="rules-list">
                {rules.map((rule) => (
                  <div className="rule-row" key={rule.key}>
                    <label htmlFor={`rule-${rule.key}`}>{rule.key}</label>
                    <input id={`rule-${rule.key}`} value={values[rule.key] ?? ''} onChange={(e) => setValues((current) => ({ ...current, [rule.key]: e.target.value }))} />
                    <button className="btn btn-primary" type="button" disabled={busy === rule.key}
                      aria-label={`Save ${rule.key}`} onClick={() => void save(rule.key)}>
                      Save
                    </button>
                  </div>
                ))}
              </div>
            )}
          </section>

          <section className="panel" aria-labelledby="history-heading">
            <div className="panel-head"><h2 id="history-heading">Change history</h2><span>{history.length}</span></div>
            {history.length === 0 ? (
              <p className="empty">No change has been recorded.</p>
            ) : (
              <div className="table-wrap">
                <table aria-labelledby="history-heading">
                  <thead>
                    <tr><th scope="col">Rule</th><th scope="col">Old value</th><th scope="col">New value</th><th scope="col">Changed by</th><th scope="col">When</th></tr>
                  </thead>
                  <tbody>
                    {history.map((change, index) => (
                      <tr key={`${change.rule}-${change.changedAt}-${index}`}>
                        <td className="frame">{change.rule}</td>
                        <td>{change.oldValue}</td>
                        <td>{change.newValue}</td>
                        <td>{change.changedBy}</td>
                        <td>{when(change.changedAt)}</td>
                      </tr>
                    ))}
                  </tbody>
                </table>
              </div>
            )}
          </section>
        </div>
      )}
    </Layout>
  )
}
