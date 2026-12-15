import { cleanup, render } from '@testing-library/react'
import '@testing-library/jest-dom/vitest'
import { MemoryRouter } from 'react-router-dom'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import LoginPage from './LoginPage'
import RegisterPage from './RegisterPage'

const mocks = vi.hoisted(() => ({ api: vi.fn(), getSession: vi.fn() }))

vi.mock('./api', () => ({
  api: mocks.api,
  getSession: mocks.getSession,
  logout: vi.fn(),
  saveSession: vi.fn(),
  homePath: (role: string) => role === 'END_USER' ? '/activity' : `/home/${role.toLowerCase()}`,
}))

describe('authentication pages', () => {
  beforeEach(() => {
    mocks.getSession.mockReturnValue(null)
    localStorage.clear()
    document.documentElement.dataset.theme = 'light'
    document.title = 'Library · OmniCampus'
  })

  afterEach(cleanup)

  it('resets the document title when showing the login page after logout', () => {
    render(<MemoryRouter><LoginPage /></MemoryRouter>)

    expect(document.title).toBe('OmniCampus')
  })

  it('resets the document title on the register page', () => {
    render(<MemoryRouter><RegisterPage /></MemoryRouter>)

    expect(document.title).toBe('OmniCampus')
  })
})
