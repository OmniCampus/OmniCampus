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
  kind: 'RIDE', id: 'r-1', bikeId: 'b-1', frameNumber: 'UVS-0001',
  start: '2026-12-07T13:00:00Z', end: '2026-12-07T14:00:00Z', minutesLeft: 25, started: true, startsInMillis: 0,
}

const PLAN = {
  id: 'p-1', planType: 'SEMESTER', bikeId: 'b-9', frameNumber: 'UVS-0009',
  startDate: '2026-12-01', endDate: '2027-02-05', price: 60.0, depositAmount: 50.0,
  depositStatus: 'HELD', status: 'ACTIVE',
}

const WAITING = {
  id: 'w-1', planType: 'MONTH', bikeType: 'CARGO_BIKE', status: 'WAITING',
  requestedAt: '2026-12-07T13:00:00Z', position: 3, offeredBikeId: null, offerExpiresAt: null,
}

const OFFERED = {
  id: 'w-2', planType: 'YEAR', bikeType: 'E_BIKE', status: 'OFFERED',
  requestedAt: '2026-12-07T13:00:00Z', position: null, offeredBikeId: 'b-9',
  offerExpiresAt: '2026-12-09T13:00:00Z',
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

  it('never says that no terminal is open before the terminals are loaded', async () => {
    const shown: string[] = []
    // Removed nodes count too: a message shown for an instant is already gone when the observer is called.
    const observer = new MutationObserver((changes) => changes.forEach((change) =>
      [...change.addedNodes, ...change.removedNodes].forEach((node) => shown.push(node.textContent ?? ''))))
    observer.observe(document.body, { childList: true, subtree: true })
    mocks.api.mockImplementation((path: string) => Promise.resolve(path === '/api/terminals'
      ? [{ id: 'lib', name: 'Library', active: true }]
      : path === '/api/fines/no-shows' ? { noShowsInWindow: 0, warned: false } : activity()))

    renderPage()
    await screen.findByRole('option', { name: 'Library' })
    observer.disconnect()

    expect(shown.join(' ')).toContain('Dock at')
    expect(shown.join(' ')).not.toMatch(/no terminal is open/i)
  })

  it('shows the plan with its end date, price and deposit', async () => {
    mocks.api.mockResolvedValue(activity({ pastRides: [], money: [] }))

    renderPage()

    expect(await screen.findByText(/2027-02-05/)).toBeInTheDocument()
    expect(screen.getByText('60.00 EUR')).toBeInTheDocument()
    expect(screen.getByText('50.00 EUR held')).toBeInTheDocument()
  })

  it('starts a ride on the plan bike without a reservation (BR-13)', async () => {
    mocks.api.mockImplementation((path: string) => {
      if (path === '/api/fines/no-shows') {
        return Promise.resolve({ noShowsInWindow: 0, warned: false })
      }
      if (path === '/api/rides') {
        return Promise.resolve({ id: 'r-2', status: 'IN_PROGRESS' })
      }
      return Promise.resolve(activity({ current: null, pastRides: [], money: [] }))
    })

    renderPage()
    fireEvent.click(await screen.findByRole('button', { name: /start ride on uvs-0009/i }))

    await waitFor(() => expect(mocks.api).toHaveBeenCalledWith('/api/rides', {
      method: 'POST',
      body: JSON.stringify({ bikeId: 'b-9' }),
    }))
  })

  it('shows the waiting-list position', async () => {
    mocks.api.mockResolvedValue(activity({ plan: null, waitingRequest: WAITING }))

    renderPage()

    expect(await screen.findByText(/position 3/i)).toBeInTheDocument()
  })

  it('shows the deadline of an offered waiting-list request', async () => {
    mocks.api.mockResolvedValue(activity({ plan: null, waitingRequest: OFFERED }))

    renderPage()

    expect(await screen.findByText(/offer expires/i)).toBeInTheDocument()
    expect(screen.getByText(/9 Dec 2026/i)).toBeInTheDocument()
    expect(screen.queryByText(/position/i)).not.toBeInTheDocument()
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

  it('lists payments and refunds beside the fines, with nothing to pay or contest (US-28)', async () => {
    mocks.api.mockResolvedValue(activity({
      money: [
        { ...PAID, kind: 'REFUND', id: 'pay-2', amount: 50, reason: 'deposit of the month plan', status: 'AUTHORISED' },
        { ...PAID, kind: 'PAYMENT', id: 'pay-1', amount: 65, reason: 'price and deposit of the month plan',
          status: 'NO_ANSWER' },
        MONEY[0],
      ],
    }))

    renderPage()

    const table = await screen.findByRole('table', { name: 'Payments, fines and refunds' })
    const [, refund, payment, fine] = within(table).getAllByRole('row')
    expect(refund).toHaveTextContent(/Refund50\.00 EURdeposit of the month planAUTHORISED/)
    expect(payment).toHaveTextContent(/Payment65\.00 EURprice and deposit of the month planNO ANSWER/)
    expect(payment).not.toHaveTextContent(/nothing to pay|no longer possible/)
    expect(within(payment).queryByRole('button')).not.toBeInTheDocument()
    expect(fine).toHaveTextContent(/Fine0\.50 EUR/)
  })

  it('offers to pay only the fines the card can pay, by name', async () => {
    mocks.api.mockResolvedValue(activity({ money: [MONEY[0], PAID, LATE_RETURN] }))

    renderPage()

    const money = await screen.findByRole('table', { name: /fines/i })
    expect(within(money).getAllByRole('button')).toHaveLength(1)
    expect(within(money).getByRole('button', { name: PAY_NAME })).toBeInTheDocument()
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

  it('refreshes right when a reservation starts, without waiting for the 30 second poll', async () => {
    vi.useFakeTimers()
    try {
      let activityCalls = 0
      mocks.api.mockImplementation((path: string) => {
        if (path === '/api/terminals') {
          return Promise.resolve([])
        }
        if (path === '/api/fines/no-shows') {
          return Promise.resolve({ noShowsInWindow: 0, warned: false })
        }
        activityCalls += 1
        return Promise.resolve(activityCalls === 1
          ? activity({ current: {
            ...RIDE, kind: 'RESERVATION', started: false, startsInMillis: 5_000,
            start: '2020-01-01T10:00:00Z', end: '2099-01-01T11:00:00Z',
          } })
          : activity({ current: {
            ...RIDE, kind: 'RESERVATION', started: true, startsInMillis: 0,
            start: '2020-01-01T10:00:00Z', end: '2099-01-01T11:00:00Z',
          } }))
      })

      renderPage()
      await act(async () => {
        await vi.advanceTimersByTimeAsync(0)
      })
      expect(screen.getByRole('button', { name: /start ride/i })).toBeDisabled()

      await act(async () => {
        await vi.advanceTimersByTimeAsync(5_000)
      })
      expect(mocks.api.mock.calls.filter(([p]) => p === '/api/me/activity')).toHaveLength(2)
      expect(screen.getByRole('button', { name: /start ride/i })).toBeEnabled()
    } finally {
      vi.useRealTimers()
    }
  })

  it('starts the ride of the current reservation', async () => {
    const started = {
      ...RIDE, kind: 'RESERVATION', started: true,
      start: '2099-01-01T10:00:00Z', end: '2099-01-01T11:00:00Z',
    }
    mocks.api.mockResolvedValue(activity({ current: started }))

    renderPage()
    fireEvent.click(await screen.findByRole('button', { name: /start ride/i }))

    await waitFor(() => expect(mocks.api).toHaveBeenCalledWith('/api/rides', {
      method: 'POST',
      body: JSON.stringify({ bikeId: 'b-1' }),
    }))
  })

  it('does not start a reservation before its start time', async () => {
    mocks.api.mockResolvedValue(activity({
      current: {
        ...RIDE, kind: 'RESERVATION', started: false, startsInMillis: 60_000,
        start: '2020-01-01T10:00:00Z', end: '2099-01-01T11:00:00Z',
      },
    }))

    renderPage()

    expect(await screen.findByRole('button', { name: /start ride/i })).toBeDisabled()
    expect(screen.getByText(/starts at 10:00/i)).toBeInTheDocument()
    expect(mocks.api).not.toHaveBeenCalledWith('/api/rides', expect.anything())
  })

  it('explains when the plan bike is waiting for maintenance', async () => {
    mocks.api.mockImplementation((path: string) => {
      if (path === '/api/fines/no-shows') {
        return Promise.resolve({ noShowsInWindow: 0, warned: false })
      }
      if (path === '/api/rides') {
        return Promise.reject(new Error('bike has an open ticket'))
      }
      return Promise.resolve(activity({ current: null, pastRides: [], money: [] }))
    })

    renderPage()
    fireEvent.click(await screen.findByRole('button', { name: /start ride on uvs-0009/i }))

    expect(await screen.findByRole('alert'))
      .toHaveTextContent('This bike is waiting for maintenance, so it cannot be ridden yet.')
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

  it('suggests the nearest terminals with a free dock when the chosen terminal is full', async () => {
    const full = Object.assign(new Error('terminal is full'), {
      nearestTerminals: [
        { id: 'lib', name: 'Library', freeDocks: 4, distanceMeters: 120 },
        { id: 'rec', name: 'Rectory', freeDocks: 1, distanceMeters: 300 },
      ],
    })
    mocks.api.mockImplementation((path: string, init?: RequestInit) => {
      if (path === '/api/terminals') {
        return Promise.resolve([{ id: 'eng', name: 'Engineering', active: true }])
      }
      if (path === '/api/fines/no-shows') {
        return Promise.resolve({ noShowsInWindow: 0, warned: false })
      }
      if (path === '/api/rides/r-1' && init?.method === 'PATCH') {
        return Promise.reject(full)
      }
      return Promise.resolve(activity())
    })

    renderPage()
    await screen.findByRole('option', { name: 'Engineering' })
    fireEvent.change(screen.getByLabelText(/dock at/i), { target: { value: 'eng' } })
    fireEvent.click(screen.getByRole('button', { name: /end ride/i }))

    expect(await screen.findByRole('alert')).toHaveTextContent('terminal is full')
    const nearest = await screen.findByRole('list', { name: /nearest terminals with a free dock/i })
    expect(nearest).toHaveTextContent('Library')
    expect(nearest).toHaveTextContent('4 free docks')
    expect(nearest).toHaveTextContent('1 free dock')
    expect(within(nearest).getByRole('link', { name: 'Library' })).toHaveAttribute('href', '/terminals/lib')
  })

  it('cancels the current reservation and reloads the dashboard', async () => {
    mocks.api.mockResolvedValue(activity({ current: { ...RIDE, kind: 'RESERVATION' } }))

    renderPage()
    fireEvent.click(await screen.findByRole('button', { name: /cancel reservation/i }))

    await waitFor(() => expect(mocks.api).toHaveBeenCalledWith('/api/reservations/r-1/cancel', { method: 'POST' }))
    await waitFor(() => expect(mocks.api.mock.calls.filter(([p]) => p === '/api/me/activity')).toHaveLength(2))
  })

  it('pays the fine with the registered card and shows it paid', async () => {
    let activityCalls = 0
    mocks.api.mockImplementation((path: string) => {
      if (path === '/api/fines/no-shows') {
        return Promise.resolve({ noShowsInWindow: 0, warned: false })
      }
      if (path === '/api/terminals') {
        return Promise.resolve([])
      }
      if (path === '/api/fines/f-1/payment') {
        return Promise.resolve({ id: 'f-1', status: 'PAID', payable: false })
      }
      activityCalls += 1
      return Promise.resolve(activityCalls === 1
        ? activity()
        : activity({ money: [{ ...MONEY[0], status: 'PAID', payable: false }] }))
    })

    renderPage()
    fireEvent.click(await screen.findByRole('button', { name: PAY_NAME }))

    expect(await screen.findByRole('status')).toHaveTextContent('Fine paid: 0.50 EUR')
    expect(mocks.api).toHaveBeenCalledWith('/api/fines/f-1/payment', { method: 'POST' })
    // A registered card is used as it is: a returning user is not asked for a token again.
    expect(mocks.api).not.toHaveBeenCalledWith('/api/me/payment-card', expect.anything())
    const money = screen.getByRole('table', { name: /fines/i })
    expect(money).toHaveTextContent('PAID')
    expect(within(money).queryByRole('button')).not.toBeInTheDocument()
    expect(screen.queryByRole('alert')).not.toBeInTheDocument()
  })

  it('shows a paid fine as paid even when reading the activity again fails', async () => {
    let activityCalls = 0
    mocks.api.mockImplementation((path: string) => {
      if (path === '/api/fines/no-shows') {
        return Promise.resolve({ noShowsInWindow: 0, warned: false })
      }
      if (path === '/api/terminals') {
        return Promise.resolve([])
      }
      if (path === '/api/fines/f-1/payment') {
        return Promise.resolve({ id: 'f-1', status: 'PAID', payable: false })
      }
      activityCalls += 1
      return activityCalls === 1 ? Promise.resolve(activity()) : Promise.reject(new Error('backend is down'))
    })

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
    mocks.api.mockImplementation((path: string) => {
      if (path === '/api/fines/no-shows') {
        return Promise.resolve({ noShowsInWindow: 0, warned: false })
      }
      if (path === '/api/terminals') {
        return Promise.resolve([])
      }
      if (path === '/api/fines/f-1/payment') {
        return Promise.reject(new Error('charge declined'))
      }
      return Promise.resolve(activity())
    })

    renderPage()
    fireEvent.click(await screen.findByRole('button', { name: PAY_NAME }))

    expect(await screen.findByRole('alert')).toHaveTextContent('The fine was not paid: charge declined')
    expect(screen.getByRole('button', { name: PAY_NAME })).toBeEnabled()
  })

  it('asks for a card token only when no card is registered, then pays', async () => {
    let cardSaved = false
    mocks.api.mockImplementation((path: string) => {
      if (path === '/api/fines/no-shows') {
        return Promise.resolve({ noShowsInWindow: 0, warned: false })
      }
      if (path === '/api/terminals') {
        return Promise.resolve([])
      }
      if (path === '/api/me/payment-card') {
        cardSaved = true
        return Promise.resolve(undefined)
      }
      if (path === '/api/fines/f-1/payment') {
        return cardSaved
          ? Promise.resolve({ id: 'f-1', status: 'PAID', payable: false })
          : Promise.reject(new Error('no payment card registered'))
      }
      return Promise.resolve(activity())
    })

    renderPage()
    fireEvent.click(await screen.findByRole('button', { name: PAY_NAME }))

    // The first payment is attempted straight away, with no token asked for.
    expect(await screen.findByLabelText(/card token/i)).toBeInTheDocument()
    expect(mocks.api).toHaveBeenCalledWith('/api/fines/f-1/payment', { method: 'POST' })
    expect(mocks.api).not.toHaveBeenCalledWith('/api/me/payment-card', expect.anything())

    fireEvent.change(screen.getByLabelText(/card token/i), { target: { value: 'tok_visa' } })
    fireEvent.click(screen.getByRole('button', { name: /confirm payment/i }))

    await waitFor(() => expect(mocks.api).toHaveBeenCalledWith('/api/me/payment-card', {
      method: 'PUT',
      body: JSON.stringify({ cardToken: 'tok_visa' }),
    }))
    expect(await screen.findByRole('status')).toHaveTextContent('Fine paid: 0.50 EUR')
    expect(screen.queryByLabelText(/card token/i)).not.toBeInTheDocument()
    expect(screen.getByRole('table', { name: /fines/i })).toHaveTextContent('PAID')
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

  it('contests a fine with a reason and shows it under review', async () => {
    const contested = {
      ...MONEY[0], status: 'CONTESTED', payable: false, contestable: false,
      contest: { status: 'PENDING', reason: 'the dock was full', reply: null },
    }
    let sent = false
    mocks.api.mockImplementation((path: string) => {
      if (path === '/api/fines/f-1/contest') {
        sent = true
        return Promise.resolve(contested)
      }
      return Promise.resolve(path === '/api/me/activity'
        ? activity({ money: [sent ? contested : { ...MONEY[0], contestable: true }] }) : [])
    })

    renderPage()
    fireEvent.click(await screen.findByRole('button', { name: /contest the fine of 0\.50 EUR/i }))
    expect(screen.getByRole('button', { name: /send contest/i })).toBeDisabled()
    fireEvent.change(screen.getByLabelText(/why is this fine wrong/i), { target: { value: ' the dock was full ' } })
    fireEvent.click(screen.getByRole('button', { name: /send contest/i }))

    expect(await screen.findByText('under review')).toBeInTheDocument()
    expect(mocks.api).toHaveBeenCalledWith('/api/fines/f-1/contest', {
      method: 'POST', body: JSON.stringify({ reason: 'the dock was full' }),
    })
    expect(screen.getByText('nothing to pay while under review')).toBeInTheDocument()
    expect(screen.queryByRole('button', { name: /contest the fine/i })).not.toBeInTheDocument()
  })

  it('shows why a contest was refused and keeps the form', async () => {
    mocks.api.mockImplementation((path: string) => path === '/api/fines/f-1/contest'
      ? Promise.reject(new Error('fine can no longer be contested'))
      : Promise.resolve(path === '/api/me/activity' ? activity({ money: [{ ...MONEY[0], contestable: true }] }) : []))

    renderPage()
    fireEvent.click(await screen.findByRole('button', { name: /contest the fine/i }))
    fireEvent.change(screen.getByLabelText(/why is this fine wrong/i), { target: { value: 'wrong' } })
    fireEvent.click(screen.getByRole('button', { name: /send contest/i }))

    expect(await screen.findByRole('alert')).toHaveTextContent('fine can no longer be contested')
    expect(screen.getByLabelText(/why is this fine wrong/i)).toHaveValue('wrong')
  })

  it('shows the reply to a decided contest', async () => {
    mocks.api.mockImplementation((path: string) => Promise.resolve(path === '/api/me/activity'
      ? activity({ money: [{ ...PAID, contest: { status: 'REJECTED', reason: 'x', reply: 'there were free docks' } }] })
      : []))

    renderPage()

    expect(await screen.findByText('rejected: there were free docks')).toBeInTheDocument()
  })
})
