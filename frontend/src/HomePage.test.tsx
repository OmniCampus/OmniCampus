import { cleanup, render, screen } from '@testing-library/react'
import '@testing-library/jest-dom/vitest'
import { MemoryRouter, Route, Routes } from 'react-router-dom'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import HomePage from './HomePage'

const mocks = vi.hoisted(() => ({
  getSession: vi.fn(),
  logout: vi.fn(),
  homePath: vi.fn((role: string) =>
    role === 'END_USER' ? '/activity' : `/home/${role.toLowerCase().replace(/_/g, '-')}`),
}))

vi.mock('./api', () => ({
  getSession: mocks.getSession,
  logout: mocks.logout,
  homePath: mocks.homePath,
}))

function renderHome(role = 'OPERATOR') {
  mocks.getSession.mockReturnValue({ token: 't', email: 'op@uvs.example', role })
  return render(
    <MemoryRouter initialEntries={['/home/operator']}>
      <Routes><Route path="/home/:role" element={<HomePage />} /></Routes>
    </MemoryRouter>,
  )
}

describe('HomePage', () => {
  beforeEach(() => {
    mocks.getSession.mockReset()
    localStorage.clear()
    document.documentElement.dataset.theme = 'light'
  })

  afterEach(cleanup)

  it('names the role area and opens the campus map', () => {
    renderHome()

    expect(screen.getByRole('heading', { name: 'Operator area' })).toBeInTheDocument()
    expect(screen.getByRole('link', { name: 'Open the campus map' })).toHaveAttribute('href', '/map')
  })

  it('does not leave an end user on the staff home', () => {
    mocks.getSession.mockReturnValue({ token: 't', email: 'rider@uvs.example', role: 'END_USER' })

    render(
      <MemoryRouter initialEntries={['/home/end-user']}>
        <Routes>
          <Route path="/home/:role" element={<HomePage />} />
          <Route path="/activity" element={<p>Activity</p>} />
        </Routes>
      </MemoryRouter>,
    )

    expect(screen.queryByRole('heading', { name: /area/i })).not.toBeInTheDocument()
  })
})
