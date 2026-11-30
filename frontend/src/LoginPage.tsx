import { FormEvent, useState } from 'react'
import { Link, Navigate, useNavigate } from 'react-router-dom'
import { api, getSession, homePath, saveSession, Session } from './api'

export default function LoginPage() {
  const navigate = useNavigate()
  const [email, setEmail] = useState('')
  const [password, setPassword] = useState('')
  const [error, setError] = useState<string | null>(null)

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
    <main style={{ fontFamily: 'sans-serif', padding: '2rem', maxWidth: '24rem' }}>
      <h1>Log in to OmniCampus</h1>
      <form onSubmit={submit}>
        <p>
          <label htmlFor="email">Email</label>
          <br />
          <input id="email" type="email" autoComplete="username" required
            value={email} onChange={(e) => setEmail(e.target.value)} />
        </p>
        <p>
          <label htmlFor="password">Password</label>
          <br />
          <input id="password" type="password" autoComplete="current-password" required
            value={password} onChange={(e) => setPassword(e.target.value)} />
        </p>
        {error && <p role="alert">Error: {error}</p>}
        <button type="submit">Log in</button>
      </form>
      <p>No account yet? <Link to="/register">Register</Link></p>
    </main>
  )
}
