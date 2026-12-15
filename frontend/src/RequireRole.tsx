import { ReactNode } from 'react'
import { Navigate } from 'react-router-dom'
import { getSession, homePath } from './api'

/** Sends a signed-in user without the role to their own home instead of rendering a page full of API errors. */
export default function RequireRole({ roles, children }: { roles: string[], children: ReactNode }) {
  const session = getSession()
  if (!session) {
    return <Navigate to="/login" replace />
  }
  if (!roles.includes(session.role)) {
    return <Navigate to={homePath(session.role)} replace />
  }
  return <>{children}</>
}
