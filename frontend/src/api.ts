export interface Session {
  token: string
  email: string
  role: string
}

const SESSION_KEY = 'omnicampus.session'

export function getSession(): Session | null {
  const raw = sessionStorage.getItem(SESSION_KEY)
  if (!raw) {
    return null
  }
  try {
    const session = JSON.parse(raw) as Session
    // Also drop a session missing its role or email: the pages read both while rendering.
    if (typeof session.role === 'string' && typeof session.email === 'string' && !isExpired(session.token)) {
      return session
    }
  } catch {
    // A corrupt value would otherwise break every API call, registration included.
  }
  sessionStorage.removeItem(SESSION_KEY)
  return null
}

/** Reads the JWT exp claim; the server still verifies the signature on every call. */
function isExpired(token: string): boolean {
  const payload = token.split('.')[1].replace(/-/g, '+').replace(/_/g, '/')
  const { exp } = JSON.parse(atob(payload)) as { exp?: number }
  return exp !== undefined && exp * 1000 <= Date.now()
}

export function saveSession(session: Session): void {
  sessionStorage.setItem(SESSION_KEY, JSON.stringify(session))
}

export function clearSession(): void {
  sessionStorage.removeItem(SESSION_KEY)
}

/**
 * Logs out. Stateless JWT: dropping the token is what logs out, so the call is not awaited (it reads the token
 * before the session is cleared).
 */
export function logout(): void {
  api('/api/auth/logout', { method: 'POST' }).catch(() => undefined)
  clearSession()
}

/** END_USER -> /activity (the dashboard); every other role -> /home/<role> */
export function homePath(role: string): string {
  return role === 'END_USER' ? '/activity' : `/home/${role.toLowerCase().replace(/_/g, '-')}`
}

/** Every API call goes through here: adds the bearer token and turns Problem Details into an Error. */
export async function api<T>(path: string, init: RequestInit = {}): Promise<T> {
  const headers = new Headers(init.headers)
  headers.set('Content-Type', 'application/json')
  const session = getSession()
  if (session) {
    headers.set('Authorization', `Bearer ${session.token}`)
  }
  const response = await fetch(path, { ...init, headers })
  if (response.status === 401 && session) {
    // The server rejected the stored token (expired, or a role that no longer exists): start over at login.
    clearSession()
    window.location.assign('/login')
  }
  if (!response.ok) {
    const problem = (await response.json().catch(() => null)) as
      { detail?: string, nearestTerminals?: unknown } | null
    const error = new Error(problem?.detail ?? `request failed (${response.status})`) as
      Error & { nearestTerminals?: unknown }
    if (problem?.nearestTerminals !== undefined) {
      error.nearestTerminals = problem.nearestTerminals
    }
    throw error
  }
  return (response.status === 204 ? undefined : await response.json()) as T
}
