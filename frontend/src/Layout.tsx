import { ReactNode, useEffect } from 'react'
import { Link, Navigate, NavLink, useNavigate } from 'react-router-dom'
import { getSession, homePath, logout } from './api'
import ThemeToggle from './ThemeToggle'

interface NavItem {
  label: string
  to: string
}

/** Only areas that exist in this branch are offered; each later story adds its link when its page lands. */
function navigation(role: string): NavItem[] {
  if (role === 'END_USER') {
    return [
      { label: 'Find a bike', to: '/map' },
      { label: 'Plans', to: '/plans' },
      { label: 'My activity', to: '/activity' },
      { label: 'Problems', to: '/problems' },
      { label: 'Profile', to: '/profile' },
    ]
  }
  const staff = role === 'OPERATOR'
    ? [{ label: 'Fleet', to: '/operator/fleet' }, { label: 'Relocations', to: '/operator/relocations' },
      { label: 'Tickets', to: '/operator/tickets' }]
    : role === 'TECHNICIAN'
      ? [{ label: 'Work list', to: '/technician/work-list' }]
      : role === 'CLIENT_MANAGER'
        ? [{ label: 'Rules', to: '/client/rules' }, { label: 'Claims', to: '/client/claims' },
          { label: 'Contests', to: '/client/contests' }]
        : []
  // SCRUM-73: the operator area is open to operators, technicians and admins
  const operatorArea = role === 'OPERATOR' || role === 'TECHNICIAN' || role === 'ADMIN'
  return [
    ...(operatorArea ? [{ label: 'Dashboard', to: '/operator/dashboard' }] : []),
    ...staff,
    ...(role === 'CLIENT_MANAGER' || role === 'ADMIN' ? [{ label: 'KPIs', to: '/client/kpis' }] : []),
    { label: 'Map', to: '/map' },
    { label: 'Home', to: homePath(role) },
  ]
}

/** The Salt Line shell: brand, role-aware navigation, the theme switch, identity and log out. */
export default function Layout({ title, children }: { title: string; children: ReactNode }) {
  const session = getSession()
  const navigate = useNavigate()

  useEffect(() => {
    document.title = `${title} · OmniCampus`
  }, [title])

  if (!session) {
    return <Navigate to="/login" replace />
  }

  function logOut() {
    logout()
    navigate('/login', { replace: true })
  }

  return (
    <div className="app">
      <a className="skip-link" href="#main">Skip to content</a>
      <header className="app-header">
        <Link className="brand" to={homePath(session.role)}>
          <span className="brand-mark" aria-hidden="true"><i /><i /><i /><i /></span>
          <span className="brand-name">OmniCampus<span>Universidade de Aveiro</span></span>
        </Link>

        <nav className="app-nav" aria-label="Main">
          {navigation(session.role).map((item) => (
            <NavLink key={item.to} to={item.to}>{item.label}</NavLink>
          ))}
        </nav>

        <div className="app-actions">
          <ThemeToggle />
          <span className="app-user" title={session.email}>{session.email}</span>
          <button className="link-button" type="button" onClick={logOut}>Log out</button>
        </div>
      </header>

      <main id="main" className="app-main">{children}</main>
    </div>
  )
}
