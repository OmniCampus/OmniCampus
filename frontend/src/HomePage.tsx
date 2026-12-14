import { Link, Navigate, useParams } from 'react-router-dom'
import { getSession, homePath } from './api'
import AccountsPanel from './AccountsPanel'
import Layout from './Layout'

const AREA: Record<string, { title: string; text: string }> = {
  OPERATOR: { title: 'Operator area', text: 'Keep the fleet moving: terminals, bikes and the fault queue.' },
  TECHNICIAN: { title: 'Technician area', text: 'Your work list, nearest deadline first.' },
  CLIENT_MANAGER: { title: 'Client manager area', text: 'The rules of use, priority claims and the fleet at a glance.' },
  ADMIN: { title: 'Admin area', text: 'Who can use the platform, and as what.' },
}

/** The staff home; end users land on /activity instead. */
export default function HomePage() {
  const session = getSession()
  const { role } = useParams()
  if (!session) {
    return <Navigate to="/login" replace />
  }
  if (homePath(session.role) !== `/home/${role}`) {
    return <Navigate to={homePath(session.role)} replace />
  }
  const area = AREA[session.role] ?? { title: 'Campus area', text: 'Your campus area.' }

  return (
    <Layout title={area.title}>
      <header className="page-head">
        <div>
          <h1>{area.title}</h1>
          <p className="lede">{area.text}</p>
        </div>
      </header>

      {session.role === 'ADMIN' && <AccountsPanel />}

      <section className="panel home-start" aria-labelledby="start-heading">
        <div className="panel-head">
          <h2 id="start-heading">Start here</h2>
          <span>Campus de Santiago</span>
        </div>
        <div className="home-start-body">
          <p>Every terminal on campus, with the bikes to take and the docks to return to.</p>
          <Link className="btn btn-primary" to="/map">Open the campus map</Link>
        </div>
      </section>
    </Layout>
  )
}
