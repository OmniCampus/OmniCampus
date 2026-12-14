import { cleanup, fireEvent, render, screen, waitFor, within } from '@testing-library/react'
import '@testing-library/jest-dom/vitest'
import { MemoryRouter } from 'react-router-dom'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import ClientKpisPage from './ClientKpisPage'

const mocks = vi.hoisted(() => ({
  api: vi.fn(),
  getSession: vi.fn(),
}))

vi.mock('./api', () => ({
  api: mocks.api,
  getSession: mocks.getSession,
  logout: vi.fn(),
  homePath: (role: string) => `/home/${role.toLowerCase()}`,
}))

const KPIS = {
  from: '2026-12-13', to: '2026-12-14',
  utilization: [
    { date: '2026-12-13', bikeType: 'E_BIKE', shortUseInUsePercent: 12.5, planBikes: 4, planBikesHeld: 2 },
    { date: '2026-12-14', bikeType: 'E_BIKE', shortUseInUsePercent: null, planBikes: 4, planBikesHeld: 3 },
  ],
  availability: { targetPercent: 90, overallPercent: 88.4, met: false, days: [
    { date: '2026-12-13', maintenanceHours: 6, percent: 95 }, { date: '2026-12-14', maintenanceHours: 9, percent: 81.8 },
  ] },
  usesPerDay: [
    { date: '2026-12-13', terminal: 'Library', rides: 3 }, { date: '2026-12-14', terminal: 'Library', rides: 4 },
    { date: '2026-12-14', terminal: 'Engineering', rides: 1 },
  ],
  activePlansNow: [{ planType: 'MONTH', plans: 2 }],
  waitingListNow: [{ planType: 'SEMESTER', tier: 1, requests: 5 }],
  repairs: { closed: 4, meanMinutes: 95, p90Minutes: 200, withinSlaPercent: 75 },
  fines: { issued: 3, issuedAmount: 12.5, paid: 1 },
}
const METRICS = {
  lastHour: { requests: 100, errors: 2, p50Ms: 20, p95Ms: 90 },
  lastDay: { requests: 900, errors: 2, p50Ms: 21, p95Ms: 80 },
  telemetry: { readingsLastHour: 0, lagP95Ms: null, staleBikes: 6, staleAfterMinutes: 5 },
  slos: [
    { id: 'SLO1', target: 'p95 of POST /api/reservations < 500 ms', value: null, unit: 'ms', samples: 0, met: null },
    { id: 'SLO3', target: 'share of 5xx responses < 1 %', value: 2, unit: '%', samples: 100, met: false },
  ],
}

function answers(kpis: () => Promise<unknown> = () => Promise.resolve(KPIS)) {
  mocks.api.mockImplementation((path: string) => path === '/api/kpis/technology' ? Promise.resolve(METRICS) : kpis())
}

function renderPage() {
  return render(<MemoryRouter><ClientKpisPage /></MemoryRouter>)
}

function row(text: string) {
  return within(screen.getByText(text).closest('tr') as HTMLElement)
}

describe('ClientKpisPage', () => {
  beforeEach(() => {
    mocks.api.mockReset()
    mocks.getSession.mockReturnValue({ token: 't', email: 'manager@uvs.example', role: 'CLIENT_MANAGER' })
  })

  afterEach(cleanup)

  it('shows the summary of the days the server chose, and tells in words that the target was missed', async () => {
    answers()

    renderPage()

    expect(await screen.findByText('below the target')).toBeInTheDocument()
    expect(mocks.api).toHaveBeenCalledWith('/api/kpis/business')
    expect(screen.getByLabelText('From')).toHaveValue('2026-12-13')
    expect(screen.getByText('3 issued, 12.50 EUR, 1 paid')).toBeInTheDocument()
    expect(screen.getByText(/mean 1 h 35 min/)).toBeInTheDocument()
    expect(screen.getByText('5 for semester in tier 1')).toBeInTheDocument()
  })

  it('shows each day, and no data instead of zero', async () => {
    answers()

    renderPage()

    await screen.findByText('2026-12-13')
    expect(screen.getByRole('columnheader', { name: /, time in use$/ })).toBeInTheDocument()
    expect(screen.getByRole('columnheader', { name: /, plan bikes held$/ })).toBeInTheDocument()
    expect(row('2026-12-13').getByText('12.5%')).toBeInTheDocument()
    expect(row('2026-12-13').getByText('2 of 4')).toBeInTheDocument()
    expect(row('2026-12-14').getByText('3 of 4')).toBeInTheDocument()
  })

  it('says when nothing was repaired and no ride started', async () => {
    answers(() => Promise.resolve({ ...KPIS, usesPerDay: [],
      repairs: { closed: 0, meanMinutes: null, p90Minutes: null, withinSlaPercent: null } }))

    renderPage()

    expect(await screen.findByText('none closed')).toBeInTheDocument()
    expect(screen.getByText('No ride started on these days.')).toBeInTheDocument()
  })

  it('adds up the rides of each terminal', async () => {
    answers()

    renderPage()

    await screen.findByText('Library')
    expect(row('Library').getByText('7')).toBeInTheDocument()
    expect(row('Engineering').getByText('1')).toBeInTheDocument()
  })

  it('asks for the chosen days', async () => {
    answers()

    renderPage()
    await screen.findByText('Library')
    fireEvent.change(screen.getByLabelText('From'), { target: { value: '2026-12-01' } })
    fireEvent.click(screen.getByRole('button', { name: 'Show these days' }))

    await waitFor(() => expect(mocks.api).toHaveBeenCalledWith('/api/kpis/business?from=2026-12-01&to=2026-12-14'))
  })

  it('says why a range was refused and keeps the last figures', async () => {
    answers()
    renderPage()
    await screen.findByText('Library')

    answers(() => Promise.reject(new Error('the range must be at most 92 days')))
    fireEvent.click(screen.getByRole('button', { name: 'Show these days' }))

    expect(await screen.findByRole('alert')).toHaveTextContent('the range must be at most 92 days')
    expect(screen.getByText('Library')).toBeInTheDocument()
  })

  it('shows the service objectives: met, not met or without data', async () => {
    answers()

    renderPage()

    await screen.findByText('SLO3')
    expect(row('SLO3').getByText('not met')).toBeInTheDocument()
    expect(row('SLO1').getAllByText('no data')).toHaveLength(2)
  })
})
