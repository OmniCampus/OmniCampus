import { cleanup, fireEvent, render, screen, waitFor } from '@testing-library/react'
import '@testing-library/jest-dom/vitest'
import { MemoryRouter } from 'react-router-dom'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import ClientRulesPage from './ClientRulesPage'

const mocks = vi.hoisted(() => ({
  api: vi.fn(),
  getSession: vi.fn(),
  logout: vi.fn(),
  homePath: vi.fn((role: string) =>
    role === 'END_USER' ? '/activity' : `/home/${role.toLowerCase().replace(/_/g, '-')}`),
}))

vi.mock('./api', () => ({
  api: mocks.api,
  getSession: mocks.getSession,
  logout: mocks.logout,
  homePath: mocks.homePath,
}))

const RULES = [{ key: 'max-reservation-minutes', value: '120' }]
const HISTORY = [
  { rule: 'max-reservation-minutes', oldValue: '60', newValue: '120', changedBy: 'helena.duarte@uvs.example', changedAt: '2026-12-01T10:00:00Z' },
]

function renderPage() {
  return render(
    <MemoryRouter>
      <ClientRulesPage />
    </MemoryRouter>,
  )
}

describe('ClientRulesPage', () => {
  beforeEach(() => {
    mocks.api.mockReset()
    mocks.getSession.mockReturnValue({ token: 't', email: 'manager@uvs.example', role: 'CLIENT_MANAGER' })
    localStorage.clear()
    document.documentElement.dataset.theme = 'light'
  })

  afterEach(cleanup)

  it('saves a rule with its new value', async () => {
    mocks.api.mockImplementation((path: string) => path === '/api/rules'
      ? Promise.resolve(RULES) : Promise.resolve(HISTORY))

    renderPage()
    fireEvent.change(await screen.findByLabelText(/max-reservation-minutes/i, { selector: 'input' }), { target: { value: '90' } })
    fireEvent.click(screen.getByRole('button', { name: /save max-reservation-minutes/i }))

    await waitFor(() => expect(mocks.api).toHaveBeenCalledWith('/api/rules/max-reservation-minutes', {
      method: 'PATCH',
      body: JSON.stringify({ value: '90' }),
    }))
  })

  it('confirms a saved rule', async () => {
    mocks.api.mockImplementation((path: string) => path === '/api/rules'
      ? Promise.resolve(RULES)
      : path === '/api/rules/history' ? Promise.resolve(HISTORY) : Promise.resolve(RULES[0]))

    renderPage()
    fireEvent.change(await screen.findByLabelText(/max-reservation-minutes/i, { selector: 'input' }), { target: { value: '90' } })
    fireEvent.click(screen.getByRole('button', { name: /save max-reservation-minutes/i }))

    expect(await screen.findByRole('status')).toHaveTextContent('Rule max-reservation-minutes saved.')
  })

  it('shows the server message when the value is invalid', async () => {
    mocks.api.mockImplementation((path: string) => path === '/api/rules'
      ? Promise.resolve(RULES) : Promise.resolve(HISTORY))

    renderPage()
    fireEvent.change(await screen.findByLabelText(/max-reservation-minutes/i, { selector: 'input' }), { target: { value: '-5' } })
    mocks.api.mockRejectedValueOnce(new Error('must be positive'))
    fireEvent.click(screen.getByRole('button', { name: /save max-reservation-minutes/i }))

    expect(await screen.findByRole('alert')).toHaveTextContent('must be positive')
  })

  it('shows a wrong role as not allowed instead of spinning', async () => {
    mocks.api.mockRejectedValue(new Error('Access Denied'))

    renderPage()

    expect(await screen.findByRole('alert')).toHaveTextContent(/access denied/i)
    expect(screen.queryByRole('status')).not.toBeInTheDocument()
    expect(screen.queryByText(/no rule is configured/i)).not.toBeInTheDocument()
  })
})
