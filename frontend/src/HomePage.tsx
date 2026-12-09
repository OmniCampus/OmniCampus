import { Link, Navigate, useNavigate, useParams } from 'react-router-dom'
import { getSession, homePath, logout } from './api'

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

  function logOut() {
    logout()
    navigate('/login', { replace: true })
  }

  return (
    <main style={{ fontFamily: 'sans-serif', padding: '2rem' }}>
      <h1>{session.role} home</h1>
      <p>Signed in as {session.email}</p>
      <p><Link to="/map">Show the terminals on the map</Link></p>
      <button type="button" onClick={logOut}>Log out</button>
    </main>
  )
}
