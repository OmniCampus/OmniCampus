import { act, cleanup, fireEvent, render, screen, waitFor, within } from '@testing-library/react'
import '@testing-library/jest-dom/vitest'
import { MemoryRouter } from 'react-router-dom'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import ActivityPage from './ActivityPage'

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

const RIDE = {
  kind: 'RIDE', id: 'r-1', bikeId: 'b-1',
  start: '2026-12-07T13:00:00Z', end: '2026-12-07T14:00:00Z', minutesLeft: 25,
}

const PLAN = {
  id: 'p-1', planType: 'SEMESTER', bikeId: 'b-9', frameNumber: 'UVS-0009',
  startDate: '2026-12-01', endDate: '2027-02-05', price: 60.0, status: 'ACTIVE',
}

const WAITING = {
  id: 'w-1', planType: 'MONTH', bikeType: 'CARGO_BIKE', status: 'WAITING',
  requestedAt: '2026-12-07T13:00:00Z', position: 3,
}

const PAST_RIDE = {
  id: 'r-0', startedAt: '2026-12-06T10:00:00Z', endedAt: '2026-12-06T12:10:00Z',
  fromTerminal: 'Library', toTerminal: 'Engineering', durationMinutes: 130, overtimeMinutes: 10, fine: 0.5,
}

const MONEY = [
  {
    kind: 'FINE', id: 'f-1', amount: 0.5, reason: 'overtime of 10 minutes', status: 'UNPAID',
    at: '2026-12-06T12:10:00Z', payable: true,
  },
]

const PAID = { ...MONEY[0], id: 'f-2', status: 'PAID', payable: false }
const LATE_RETURN = {
  ...MONEY[0], id: 'f-3', amount: 2, reason: 'late return of 1 days', payable: false,
}


function activity(overrides: Record<string, unknown> = {}) {
  return { current: RIDE, plan: PLAN, waitingRequest: null, pastRides: [PAST_RIDE], money: MONEY, ...overrides }
}

function renderPage() {
  return render(
    <MemoryRouter>
      <ActivityPage />
    </MemoryRouter>,
  )
}

describe('ActivityPage', () => {
  beforeEach(() => {
    mocks.api.mockReset()
    mocks.getSession.mockReturnValue({ token: 'token', email: 'rider@uvs.example', role: 'END_USER' })
  })

  afterEach(cleanup)

  it('shows the ride in progress with the time left before overtime', async () => {
    mocks.api.mockResolvedValue(activity())

    renderPage()

    expect(await screen.findByText(/ride in progress/i)).toBeInTheDocument()
    expect(screen.getByText(/25 minutes left before overtime/i)).toBeInTheDocument()
    expect(mocks.api).toHaveBeenCalledWith('/api/me/activity')
  })

  it('says an overdue ride is overdue, not due now', async () => {
    mocks.api.mockResolvedValue(activity({ current: { ...RIDE, minutesLeft: -10 } }))

    renderPage()

    expect(await screen.findByText(/overdue by 10 minutes/i)).toBeInTheDocument()
    expect(screen.queryByText(/0 minutes left/i)).not.toBeInTheDocument()
  })

  it('says when no terminal is open to dock the ride', async () => {
    mocks.api.mockImplementation((path: string) => path === '/api/terminals'
      ? Promise.resolve([])
      : path === '/api/fines/no-shows'
        ? Promise.resolve({ noShowsInWindow: 0, warned: false })
        : Promise.resolve(activity()))

    renderPage()
    await screen.findByLabelText(/dock at/i)

    expect(await screen.findByText(/no terminal is open to dock/i)).toBeInTheDocument()
  })

  it('shows the plan with its end date and price', async () => {
    mocks.api.mockResolvedValue(activity({ pastRides: [], money: [] }))

    renderPage()

    expect(await screen.findByText(/2027-02-05/)).toBeInTheDocument()
    expect(screen.getByText('60.00 EUR')).toBeInTheDocument()
  })

  it('shows the waiting-list position', async () => {
    mocks.api.mockResolvedValue(activity({ plan: null, waitingRequest: WAITING }))

    renderPage()

    expect(await screen.findByText(/position 3/i)).toBeInTheDocument()
  })

  it('lists past rides with their terminals, duration and fine', async () => {
    mocks.api.mockResolvedValue(activity())

    renderPage()

    const rides = await screen.findByRole('table', { name: /past rides/i })
    expect(rides).toHaveTextContent('Library')
    expect(rides).toHaveTextContent('Engineering')
    expect(rides).toHaveTextContent('130 minutes')
    expect(rides).toHaveTextContent('0.50 EUR')
  })

  it('lists the fines with amount, reason and status', async () => {
    mocks.api.mockResolvedValue(activity())

    renderPage()

    const money = await screen.findByRole('table', { name: /fines/i })
    expect(money).toHaveTextContent('Fine')
    expect(money).toHaveTextContent('0.50 EUR')
    expect(money).toHaveTextContent('overtime of 10 minutes')
    expect(money).toHaveTextContent('UNPAID')
  })

  it('offers to pay only the fines the card can pay, by name', async () => {
    mocks.api.mockResolvedValue(activity({ money: [MONEY[0], PAID, LATE_RETURN] }))

    renderPage()

    const money = await screen.findByRole('table', { name: /fines/i })
    expect(within(money).getAllByRole('button')).toHaveLength(1)
    expect(within(money).getByRole('button', { name: /pay fine/i })).toBeInTheDocument()
    // A late return is taken from the deposit, and the user is told so in words.
    expect(money).toHaveTextContent('taken from the plan deposit')
  })

  it('refreshes the activity every 30 seconds, so the countdown keeps counting', async () => {
    vi.useFakeTimers()
    try {
      let activityCalls = 0
      mocks.api.mockImplementation((path: string) => {
        if (path === '/api/terminals') {
          return Promise.resolve([])
        }
        activityCalls += 1
        return Promise.resolve(activityCalls === 1 ? activity() : activity({ current: { ...RIDE, minutesLeft: 24 } }))
      })

      renderPage()
      await act(async () => {
        await vi.advanceTimersByTimeAsync(0)
      })
      expect(screen.getByText(/25 minutes left before overtime/i)).toBeInTheDocument()

      await act(async () => {
        await vi.advanceTimersByTimeAsync(30_000)
      })
      expect(mocks.api.mock.calls.filter(([p]) => p === '/api/me/activity')).toHaveLength(2)
      expect(screen.getByText(/24 minutes left before overtime/i)).toBeInTheDocument()
    } finally {
      vi.useRealTimers()
    }
  })

  it('starts the ride of the current reservation', async () => {
    mocks.api.mockResolvedValue(activity({ current: { ...RIDE, kind: 'RESERVATION' } }))

    renderPage()
    fireEvent.click(await screen.findByRole('button', { name: /start ride/i }))

    await waitFor(() => expect(mocks.api).toHaveBeenCalledWith('/api/rides', {
      method: 'POST',
      body: JSON.stringify({ bikeId: 'b-1' }),
    }))
  })

  it('ends the ride at the chosen terminal', async () => {
    mocks.api.mockImplementation((path: string) => path === '/api/terminals'
      ? Promise.resolve([{ id: 'lib', name: 'Library', active: true }])
      : Promise.resolve(activity()))

    renderPage()
    await screen.findByRole('option', { name: 'Library' })
    fireEvent.change(screen.getByLabelText(/dock at/i), { target: { value: 'lib' } })
    fireEvent.click(screen.getByRole('button', { name: /end ride/i }))

    await waitFor(() => expect(mocks.api).toHaveBeenCalledWith('/api/rides/r-1', {
      method: 'PATCH',
      body: JSON.stringify({ terminalId: 'lib' }),
    }))
  })

  it('cancels the current reservation and reloads the dashboard', async () => {
    mocks.api.mockResolvedValue(activity({ current: { ...RIDE, kind: 'RESERVATION' } }))

    renderPage()
    fireEvent.click(await screen.findByRole('button', { name: /cancel reservation/i }))

    await waitFor(() => expect(mocks.api).toHaveBeenCalledWith('/api/reservations/r-1/cancel', { method: 'POST' }))
    await waitFor(() => expect(mocks.api.mock.calls.filter(([p]) => p === '/api/me/activity')).toHaveLength(2))
  })

  it('saves the card token and pays the fine', async () => {
    mocks.api.mockImplementation((path: string) => path === '/api/fines/no-shows'
      ? Promise.resolve({ noShowsInWindow: 0, warned: false })
      : Promise.resolve(activity()))

    renderPage()
    fireEvent.click(await screen.findByRole('button', { name: /pay fine/i }))
    fireEvent.change(screen.getByLabelText(/card token/i), { target: { value: 'tok_visa' } })
    fireEvent.click(screen.getByRole('button', { name: /confirm payment/i }))

    await waitFor(() => expect(mocks.api).toHaveBeenCalledWith('/api/me/payment-card', {
      method: 'PUT',
      body: JSON.stringify({ cardToken: 'tok_visa' }),
    }))
    await waitFor(() => expect(mocks.api).toHaveBeenCalledWith('/api/fines/f-1/payment', { method: 'POST' }))
  })

  it('shows the gateway message when the charge is declined', async () => {
    mocks.api.mockImplementation((path: string) => {
      if (path === '/api/fines/no-shows') {
        return Promise.resolve({ noShowsInWindow: 0, warned: false })
      }
      if (path === '/api/me/payment-card') {
        return Promise.resolve(undefined)
      }
      if (path === '/api/fines/f-1/payment') {
        return Promise.reject(new Error('charge declined'))
      }
      return Promise.resolve(activity())
    })

    renderPage()
    fireEvent.click(await screen.findByRole('button', { name: /pay fine/i }))
    fireEvent.change(screen.getByLabelText(/card token/i), { target: { value: 'tok_declined' } })
    fireEvent.click(screen.getByRole('button', { name: /confirm payment/i }))

    expect(await screen.findByRole('alert')).toHaveTextContent('charge declined')
  })

  it('shows the no-show warning', async () => {
    mocks.api.mockImplementation((path: string) => path === '/api/fines/no-shows'
      ? Promise.resolve({ noShowsInWindow: 2, warned: true })
      : Promise.resolve(activity({ money: [] })))

    renderPage()

    expect(await screen.findByText(/2 no-shows/i)).toBeInTheDocument()
  })

  it('logs out through the shared session module', async () => {
    mocks.api.mockResolvedValue(activity())

    renderPage()
    ;(await screen.findByRole('button', { name: 'Log out' })).click()

    expect(mocks.logout).toHaveBeenCalled()
  })

  it('shows an alert when the activity cannot be loaded', async () => {
    mocks.api.mockRejectedValue(new Error('backend is down'))

    renderPage()

    expect(await screen.findByRole('alert')).toHaveTextContent('Error: backend is down')
  })

  it('sends the user to the login page without a session', () => {
    mocks.getSession.mockReturnValue(null)

    renderPage()

    expect(screen.queryByRole('heading', { name: /my activity/i })).not.toBeInTheDocument()
  })
})
