import { FormEvent, useEffect, useState } from 'react'
import { Link, Navigate, useNavigate } from 'react-router-dom'
import { api, getSession, homePath, saveSession, Session } from './api'
import ThemeToggle from './ThemeToggle'

const FIELD = Array.from({ length: 44 }, (_, index) => (
  <i className={[2, 5, 8, 11, 14, 17, 20, 23, 26, 29, 32, 35, 38, 41].includes(index) ? 'on' : ''} key={index} />
))

function AuthAside() {
  return (
    <aside className="auth-aside" aria-label="OmniCampus campus fleet">
      <div>
        <h2>Your campus, one fleet.</h2>
        <p>Find a bike, reserve it for the ride, or keep one on a semester plan. The rules are the Mobility Office's; you see them in words.</p>
      </div>
      <div className="auth-field" aria-hidden="true">{FIELD}</div>
      <p className="aside-foot">Campus de Santiago · Aveiro · OmniCampus</p>
    </aside>
  )
}

export default function LoginPage() {
  const navigate = useNavigate()
  const [email, setEmail] = useState('')
  const [password, setPassword] = useState('')
  const [error, setError] = useState<string | null>(null)

  useEffect(() => {
    document.title = 'OmniCampus'
  }, [])

  const session = getSession()
  if (session) {
    return <Navigate to={homePath(session.role)} replace />
  }

  async function submit(event: FormEvent) {
    event.preventDefault()
    setError(null)
    try {
      const response = await api<Session>('/api/auth/login', {
        method: 'POST',
        body: JSON.stringify({ email, password }),
      })
      saveSession({ token: response.token, email: response.email, role: response.role })
      navigate(homePath(response.role), { replace: true })
    } catch (e) {
      setError((e as Error).message)
    }
  }

  return (
    <main className="auth">
      <section className="auth-card" aria-labelledby="login-heading">
        <div className="auth-top">
          <Link className="brand" to="/login">
            <span className="brand-mark" aria-hidden="true"><i /><i /><i /><i /></span>
            <span className="brand-name">OmniCampus<span>Universidade de Aveiro</span></span>
          </Link>
          <ThemeToggle />
        </div>
        <h1 id="login-heading">Sign in and find your bike.</h1>
        <p className="lede">One account for the campus fleet: a short ride, a semester plan, your fines and your record.</p>
        <form className="form-grid" onSubmit={submit}>
          <div className="field">
            <label htmlFor="email">University email</label>
            <input id="email" type="email" autoComplete="username" required
              value={email} onChange={(e) => setEmail(e.target.value)} />
          </div>
          <div className="field">
            <label htmlFor="password">Password</label>
            <input id="password" type="password" autoComplete="current-password" required
              value={password} onChange={(e) => setPassword(e.target.value)} />
          </div>
          {error && <p className="alert" role="alert">Error: {error}</p>}
          <button className="btn btn-primary" type="submit">Sign in</button>
        </form>
        <p className="after">No account yet? <Link to="/register">Create one with your university email</Link>.</p>
      </section>
      <AuthAside />
    </main>
  )
}
