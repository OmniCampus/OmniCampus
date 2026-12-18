import { cleanup, render, screen } from '@testing-library/react'
import '@testing-library/jest-dom/vitest'
import { MemoryRouter, Route, Routes } from 'react-router-dom'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import RequireRole from './RequireRole'

const mocks = vi.hoisted(() => ({ getSession: vi.fn() }))

vi.mock('./api', () => ({
  getSession: mocks.getSession,
  homePath: (role: string) => role === 'END_USER' ? '/activity' : `/home/${role.toLowerCase().replace(/_/g, '-')}`,
}))

function renderGuarded(role: string | null, roles = ['OPERATOR']) {
  mocks.getSession.mockReturnValue(role ? { token: 't', email: 'user@uvs.example', role } : null)
  return render(
    <MemoryRouter initialEntries={['/guarded']}>
      <Routes>
        <Route path="/guarded" element={<RequireRole roles={roles}><p>Guarded page</p></RequireRole>} />
        <Route path="/login" element={<p>Login page</p>} />
        <Route path="/activity" element={<p>Activity page</p>} />
        <Route path="/home/operator" element={<p>Operator home</p>} />
      </Routes>
    </MemoryRouter>,
  )
}

describe('RequireRole', () => {
  beforeEach(() => {
    mocks.getSession.mockReset()
  })

  afterEach(cleanup)

  it('shows the page to an allowed role', () => {
    renderGuarded('OPERATOR')

    expect(screen.getByText('Guarded page')).toBeInTheDocument()
  })

  it('sends a signed-in user without the role to their own home', () => {
    renderGuarded('END_USER')

    expect(screen.getByText('Activity page')).toBeInTheDocument()
    expect(screen.queryByText('Guarded page')).not.toBeInTheDocument()
  })

  it('sends a visitor without a session to the login page', () => {
    renderGuarded(null)

    expect(screen.getByText('Login page')).toBeInTheDocument()
    expect(screen.queryByText('Guarded page')).not.toBeInTheDocument()
  })
})
