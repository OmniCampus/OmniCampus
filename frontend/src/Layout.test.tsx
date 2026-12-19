import { cleanup, fireEvent, render, screen } from '@testing-library/react'
import '@testing-library/jest-dom/vitest'
import { MemoryRouter, Route, Routes } from 'react-router-dom'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import Layout from './Layout'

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

function renderLayout(role = 'OPERATOR', email = 'op@uvs.example') {
  mocks.getSession.mockReturnValue({ token: 't', email, role })
  return render(
    <MemoryRouter>
      <Layout title="Fleet"><p>page content</p></Layout>
    </MemoryRouter>,
  )
}

describe('Layout', () => {
  beforeEach(() => {
    mocks.getSession.mockReset()
    mocks.logout.mockReset()
    localStorage.clear()
    document.documentElement.dataset.theme = 'light'
  })

  afterEach(cleanup)

  it('shows the signed-in email and logs out', () => {
    renderLayout()

    expect(screen.getByText(/op@uvs.example/i)).toBeInTheDocument()
    fireEvent.click(screen.getByRole('button', { name: 'Log out' }))
    expect(mocks.logout).toHaveBeenCalled()
  })

  it('shows the OmniCampus logo on the brand link', () => {
    renderLayout('END_USER', 'rider@uvs.example')

    const logo = screen.getByRole('img', { name: 'OmniCampus' })
    expect(logo).toHaveAttribute('src', '/logo.png')
    expect(logo.closest('a')).toHaveAttribute('href', '/activity')
  })

  it('shows the end user the areas that exist today', () => {
    renderLayout('END_USER', 'rider@uvs.example')

    expect(screen.getByRole('link', { name: 'Find a bike' })).toHaveAttribute('href', '/map')
    expect(screen.getByRole('link', { name: 'My activity' })).toHaveAttribute('href', '/activity')
    expect(screen.queryByRole('link', { name: /operator/i })).not.toBeInTheDocument()
  })

  it('shows the operator a map link and the role home', () => {
    renderLayout('OPERATOR')

    expect(screen.getByRole('link', { name: 'Map' })).toHaveAttribute('href', '/map')
    expect(screen.getByRole('link', { name: 'Home' })).toHaveAttribute('href', '/home/operator')
  })

  it('switches to dark mode and remembers it', () => {
    renderLayout()
    fireEvent.click(screen.getByRole('button', { name: 'Dark' }))

    expect(document.documentElement.dataset.theme).toBe('dark')
    expect(localStorage.getItem('oc-theme')).toBe('dark')

    fireEvent.click(screen.getByRole('button', { name: 'Light' }))
    expect(document.documentElement.dataset.theme).toBe('light')
    expect(localStorage.getItem('oc-theme')).toBe('light')
  })

  it('restores a saved dark theme on the next page', () => {
    localStorage.setItem('oc-theme', 'dark')

    renderLayout()

    expect(document.documentElement.dataset.theme).toBe('dark')
    expect(screen.getByRole('button', { name: 'Dark' })).toHaveAttribute('aria-pressed', 'true')
  })

  it('sends a visitor without a session to the login page', () => {
    mocks.getSession.mockReturnValue(null)

    render(
      <MemoryRouter initialEntries={['/map']}>
        <Routes>
          <Route path="/map" element={<Layout title="Map"><p>page content</p></Layout>} />
          <Route path="/login" element={<p>Login page</p>} />
        </Routes>
      </MemoryRouter>,
    )

    expect(screen.queryByText('page content')).not.toBeInTheDocument()
    expect(screen.getByText('Login page')).toBeInTheDocument()
  })
})
