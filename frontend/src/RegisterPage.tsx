import { FormEvent, useState } from 'react'
import { Link } from 'react-router-dom'
import { api } from './api'

export default function RegisterPage() {
  const [fullName, setFullName] = useState('')
  const [email, setEmail] = useState('')
  const [password, setPassword] = useState('')
  const [error, setError] = useState<string | null>(null)
  const [registered, setRegistered] = useState<string | null>(null)

  async function submit(event: FormEvent) {
    event.preventDefault()
    setError(null)
    try {
      const response = await api<{ email: string }>('/api/auth/register', {
        method: 'POST',
        body: JSON.stringify({ fullName, email, password }),
      })
      setRegistered(response.email)
    } catch (e) {
      setError((e as Error).message)
    }
  }

  if (registered) {
    return (
      <main style={{ fontFamily: 'sans-serif', padding: '2rem', maxWidth: '24rem' }}>
        <h1>Account created</h1>
        <p role="status">Your account {registered} was created. You can now <Link to="/login">log in</Link>.</p>
      </main>
    )
  }

  return (
    <main style={{ fontFamily: 'sans-serif', padding: '2rem', maxWidth: '24rem' }}>
      <h1>Create your OmniCampus account</h1>
      <form onSubmit={submit}>
        <p>
          <label htmlFor="fullName">Full name</label>
          <br />
          <input id="fullName" autoComplete="name" required
            value={fullName} onChange={(e) => setFullName(e.target.value)} />
        </p>
        <p>
          <label htmlFor="email">Institutional email</label>
          <br />
          <input id="email" type="email" autoComplete="username" required
            value={email} onChange={(e) => setEmail(e.target.value)} />
        </p>
        <p>
          <label htmlFor="password">Password</label>
          <br />
          <input id="password" type="password" autoComplete="new-password" required minLength={8}
            value={password} onChange={(e) => setPassword(e.target.value)} />
        </p>
        {error && <p role="alert">Error: {error}</p>}
        <button type="submit">Register</button>
      </form>
      <p>Already have an account? <Link to="/login">Log in</Link></p>
    </main>
  )
}
