import { Link, Navigate, useNavigate, useParams } from 'react-router-dom'
import { api, clearSession, getSession, homePath } from './api'

/** Placeholder home for every role until each role's stories give it real content. */
export default function HomePage() {
  const navigate = useNavigate()
  const { role } = useParams()
  const session = getSession()

  if (!session) {
    return <Navigate to="/login" replace />
  }
  if (homePath(session.role) !== `/home/${role}`) {
    return <Navigate to={homePath(session.role)} replace />
  }
  // The end user's home is the activity dashboard (SCRUM-68); staff keep the placeholder until their stories land.
  if (session.role === 'END_USER') {
    return <Navigate to="/activity" replace />
  }

  function logout() {
    // Stateless JWT: dropping the token is what logs out, so do not wait for the call (it reads the token first).
    api('/api/auth/logout', { method: 'POST' }).catch(() => undefined)
    clearSession()
    navigate('/login', { replace: true })
  }

  return (
    <main style={{ fontFamily: 'sans-serif', padding: '2rem' }}>
      <h1>{session.role} home</h1>
      <p>Signed in as {session.email}</p>
      <p><Link to="/map">Show the terminals on the map</Link></p>
      <button type="button" onClick={logout}>Log out</button>
    </main>
  )
}
