import { cleanup, fireEvent, render, screen } from '@testing-library/react'
import '@testing-library/jest-dom/vitest'
import { MemoryRouter } from 'react-router-dom'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import ClientContestsPage from './ClientContestsPage'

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

const FINE = {
  id: 'f-1', type: 'OVERTIME', amount: 1.5, reason: 'overtime of 40 minutes', status: 'PAID',
  createdAt: '2026-12-10T10:00:00Z', contest: { reason: 'the dock was full', contestedAt: '2026-12-11T10:00:00Z' },
}

function renderPage() {
  return render(
    <MemoryRouter>
      <ClientContestsPage />
    </MemoryRouter>,
  )
}

describe('ClientContestsPage', () => {
  beforeEach(() => {
    mocks.api.mockReset()
    mocks.getSession.mockReturnValue({ token: 't', email: 'manager@uvs.example', role: 'CLIENT_MANAGER' })
    localStorage.clear()
    document.documentElement.dataset.theme = 'light'
  })

  afterEach(cleanup)

  it.each([['Accept', true], ['Reject', false]])('%s sends the decision with the reply', async (button, accepted) => {
    let decided = false
    mocks.api.mockImplementation((path: string) => {
      if (path === '/api/fines/f-1/contest/decision') {
        decided = true
        return Promise.resolve(undefined)
      }
      return Promise.resolve(decided ? [] : [FINE])
    })

    renderPage()
    expect(await screen.findByText('the dock was full')).toBeInTheDocument()
    expect(screen.getByRole('button', { name: new RegExp(`^${button} the contest of the fine for `) })).toBeDisabled()
    fireEvent.change(screen.getByLabelText(/^Reply about the fine for /), { target: { value: ' we checked ' } })
    fireEvent.click(screen.getByRole('button', { name: new RegExp(`^${button} the contest of the fine for `) }))

    expect(await screen.findByText(/no contested fine is waiting/i)).toBeInTheDocument()
    expect(mocks.api).toHaveBeenCalledWith('/api/fines/f-1/contest/decision', {
      method: 'POST', body: JSON.stringify({ accepted, reply: 'we checked' }),
    })
  })

  it('keeps the fine and the reply when the refund fails', async () => {
    mocks.api.mockImplementation((path: string) => path === '/api/fines/f-1/contest/decision'
      ? Promise.reject(new Error('fine refund declined')) : Promise.resolve([FINE]))

    renderPage()
    fireEvent.change(await screen.findByLabelText(/^Reply about the fine for /), { target: { value: 'ok' } })
    fireEvent.click(screen.getByRole('button', { name: /^Accept the contest of the fine for / }))

    expect(await screen.findByRole('alert')).toHaveTextContent('fine refund declined')
    expect(screen.getByLabelText(/^Reply about the fine for /)).toHaveValue('ok')
  })
})
