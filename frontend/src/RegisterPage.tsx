import { FormEvent, useEffect, useState } from 'react'
import { Link } from 'react-router-dom'
import { api } from './api'
import ThemeToggle from './ThemeToggle'

export default function RegisterPage() {
  const [fullName, setFullName] = useState('')
  const [email, setEmail] = useState('')
  const [password, setPassword] = useState('')
  const [group, setGroup] = useState('STUDENT')
  const [error, setError] = useState<string | null>(null)
  const [registered, setRegistered] = useState<string | null>(null)

  useEffect(() => {
    document.title = 'OmniCampus'
  }, [])

  async function submit(event: FormEvent) {
    event.preventDefault()
    setError(null)
    try {
      const response = await api<{ email: string }>('/api/auth/register', {
        method: 'POST',
        body: JSON.stringify({ fullName, email, password, group }),
      })
      setRegistered(response.email)
    } catch (e) {
      setError((e as Error).message)
    }
  }

  return (
    <main className="auth">
      <section className="auth-card" aria-labelledby="register-heading">
        <div className="auth-top">
          <Link className="brand" to="/login">
            <span className="brand-mark" aria-hidden="true"><i /><i /><i /><i /></span>
            <span className="brand-name">OmniCampus<span>Universidade de Aveiro</span></span>
          </Link>
          <ThemeToggle />
        </div>

        {registered ? (
          <>
            <h1 id="register-heading">Account created.</h1>
            <p className="notice" role="status">
              Your account {registered} was created. You can now <Link to="/login">log in</Link>.
            </p>
          </>
        ) : (
          <>
            <h1 id="register-heading">Create your campus account.</h1>
            <p className="lede">Use your university email. Everyone joins as an end user; the Mobility Office grants the staff roles.</p>
            <form className="form-grid" onSubmit={submit}>
              <div className="field">
                <label htmlFor="fullName">Full name</label>
                <input id="fullName" autoComplete="name" required
                  value={fullName} onChange={(e) => setFullName(e.target.value)} />
              </div>
              <div className="field">
                <label htmlFor="email">Institutional email</label>
                <input id="email" type="email" autoComplete="username" required
                  value={email} onChange={(e) => setEmail(e.target.value)} />
              </div>
              <div className="field">
                <label htmlFor="password">Password</label>
                <input id="password" type="password" autoComplete="new-password" required minLength={8}
                  value={password} onChange={(e) => setPassword(e.target.value)} />
              </div>
              <div className="field">
                <label htmlFor="group">Student or staff</label>
                <select id="group" value={group} onChange={(e) => setGroup(e.target.value)}>
                  <option value="STUDENT">Student</option>
                  <option value="STAFF">Staff</option>
                </select>
              </div>
              {error && <p className="alert" role="alert">Error: {error}</p>}
              <button className="btn btn-primary" type="submit">Create account</button>
            </form>
            <p className="after">Already have an account? <Link to="/login">Log in</Link>.</p>
          </>
        )}
      </section>
      <aside className="auth-aside" aria-label="OmniCampus campus fleet">
        <div>
            <h2>One account, the whole campus.</h2>
          <p>Bikes, docks and plans in one place. Your data stays yours; the Mobility Office only sees what the rules require.</p>
        </div>
        <p className="aside-foot">Campus de Santiago · Aveiro · OmniCampus</p>
      </aside>
    </main>
  )
}
