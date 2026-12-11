import { act, cleanup, fireEvent, render, screen, within } from '@testing-library/react'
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

const PAY_NAME = 'Pay the fine of 0.50 EUR for overtime of 10 minutes'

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
    expect(within(money).getByRole('button', { name: PAY_NAME })).toBeInTheDocument()
    // A late return is taken from the deposit, and the user is told so in words.
    expect(money).toHaveTextContent('taken from the plan deposit')
    expect(money).not.toHaveTextContent('when the plan closes')
  })

  it('pays the fine with the registered card and shows it paid', async () => {
    mocks.api
      .mockResolvedValueOnce(activity())
      .mockResolvedValueOnce({ id: 'f-1', status: 'PAID', payable: false })
      .mockResolvedValue(activity({ money: [{ ...MONEY[0], status: 'PAID', payable: false }] }))

    renderPage()
    fireEvent.click(await screen.findByRole('button', { name: PAY_NAME }))

    expect(await screen.findByRole('status')).toHaveTextContent('Fine paid: 0.50 EUR')
    expect(mocks.api).toHaveBeenCalledWith('/api/fines/f-1/payment', { method: 'POST' })
    const money = screen.getByRole('table', { name: /fines/i })
    expect(money).toHaveTextContent('PAID')
    expect(within(money).queryByRole('button')).not.toBeInTheDocument()
  })

  it('shows a paid fine as paid even when reading the activity again fails', async () => {
    mocks.api
      .mockResolvedValueOnce(activity())
      .mockResolvedValueOnce({ id: 'f-1', status: 'PAID', payable: false })
      .mockRejectedValueOnce(new Error('backend is down'))

    renderPage()
    fireEvent.click(await screen.findByRole('button', { name: PAY_NAME }))

    expect(await screen.findByRole('status')).toHaveTextContent('Fine paid: 0.50 EUR')
    // The row follows the payment's answer, so there is no second Pay button and no "not paid" alert.
    const money = screen.getByRole('table', { name: /fines/i })
    expect(money).toHaveTextContent('PAID')
    expect(within(money).queryByRole('button')).not.toBeInTheDocument()
    await act(async () => {
      await Promise.resolve()
    })
    expect(screen.queryByRole('alert')).not.toBeInTheDocument()
  })

  it('says why a payment failed and keeps the fine payable', async () => {
    mocks.api
      .mockResolvedValueOnce(activity())
      .mockRejectedValueOnce(new Error('no payment card registered'))

    renderPage()
    fireEvent.click(await screen.findByRole('button', { name: PAY_NAME }))

    expect(await screen.findByRole('alert')).toHaveTextContent('The fine was not paid: no payment card registered')
    expect(screen.getByRole('button', { name: PAY_NAME })).toBeEnabled()
  })

  it('refreshes the activity every 30 seconds, so the countdown keeps counting', async () => {
    vi.useFakeTimers()
    try {
      mocks.api.mockResolvedValueOnce(activity()).mockResolvedValue(activity({ current: { ...RIDE, minutesLeft: 24 } }))

      renderPage()
      await act(async () => {
        await vi.advanceTimersByTimeAsync(0)
      })
      expect(screen.getByText(/25 minutes left before overtime/i)).toBeInTheDocument()

      await act(async () => {
        await vi.advanceTimersByTimeAsync(30_000)
      })
      expect(mocks.api).toHaveBeenCalledTimes(2)
      expect(screen.getByText(/24 minutes left before overtime/i)).toBeInTheDocument()
    } finally {
      vi.useRealTimers()
    }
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
