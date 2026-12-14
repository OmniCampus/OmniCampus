import { cleanup, fireEvent, render, screen, waitFor, within } from '@testing-library/react'
import '@testing-library/jest-dom/vitest'
import { MemoryRouter } from 'react-router-dom'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import OperatorDashboardPage from './OperatorDashboardPage'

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

const DASHBOARD = {
  generatedAt: '2026-12-14T12:00:00Z', batteryThreshold: 20,
  fleet: [{ usage: 'SHORT', state: 'AVAILABLE', bikes: 7 }, { usage: 'PLAN', state: 'RESERVED', bikes: 4 }],
  terminals: [
    { id: 'lib', name: 'Library', active: true, docks: 8, docked: 4, occupancyPercent: 50, notChargingDocks: 1,
      bikes: [{ usage: 'SHORT', state: 'IN_USE', bikes: 3 }] },
    { id: 'old', name: 'Old gate', active: false, docks: 4, docked: 0, occupancyPercent: 0, notChargingDocks: 0, bikes: [] },
  ],
  belowReservationThreshold: [{ id: 'b-1', frameNumber: 'UVS-0001', batteryPct: 12, lastTelemetryAt: null }],
  staleTelemetry: [{ id: 'b-2', frameNumber: 'UVS-0002', batteryPct: null, lastTelemetryAt: null }],
  openTickets: [
    { id: 't-1', frameNumber: 'UVS-0003', severity: 'HIGH', status: 'OPEN', deadline: '2026-12-14T11:59:00Z' },
    { id: 't-2', frameNumber: 'UVS-0004', severity: 'NORMAL', status: 'ASSIGNED', deadline: '2026-12-14T12:00:00Z' },
  ],
  notReturnedPlans: [],
}
const LATE = {
  planId: 'p-1', bikeId: 'b-9', frameNumber: 'UVS-0009', endDate: '2026-12-10', daysLate: 3, fine: 6, refund: 44, status: 'NOT_RETURNED',
}

function answers(dashboard: unknown, notCharging: unknown[], late: unknown[]) {
  mocks.api.mockImplementation((path: string) => Promise.resolve(
    path.endsWith('fleet-dashboard') ? dashboard : path.endsWith('late-returns') ? late : notCharging))
}

function renderPage(role = 'OPERATOR') {
  mocks.getSession.mockReturnValue({ token: 't', email: 'op@uvs.example', role })
  return render(<MemoryRouter><OperatorDashboardPage /></MemoryRouter>)
}

function row(text: string) {
  return within(screen.getByText(text).closest('tr') as HTMLElement)
}

describe('OperatorDashboardPage', () => {
  beforeEach(() => {
    mocks.api.mockReset()
  })

  afterEach(cleanup)

  it('shows the terminals with their occupancy, and which one is inactive', async () => {
    answers(DASHBOARD, [], [])

    renderPage()

    await screen.findByText('Library')
    expect(row('Library').getByText('4 of 8')).toBeInTheDocument()
    expect(row('Library').getByText('50%')).toBeInTheDocument()
    expect(row('Library').getByText('3 in use (short use)')).toBeInTheDocument()
    expect(screen.getByText('Old gate (inactive)')).toBeInTheDocument()
  })

  it('counts the bikes of every state, not the states', async () => {
    answers(DASHBOARD, [], [])

    renderPage()

    const heading = await screen.findByRole('heading', { name: 'Bikes by state' })
    expect(heading.nextElementSibling).toHaveTextContent('11')
  })

  it('tells in words which open tickets are past their deadline', async () => {
    answers(DASHBOARD, [], [])

    renderPage()

    await screen.findByText('UVS-0003')
    expect(row('UVS-0003').getByText(/overdue/i)).toBeInTheDocument()
    expect(row('UVS-0004').queryByText(/overdue/i)).not.toBeInTheDocument()
  })

  it('shows the plan bikes still out with their fine, and the docks not charging', async () => {
    answers(DASHBOARD, [{ terminalName: 'Library', bikeId: 'b-5', frameNumber: 'UVS-0005', batteryPct: 40,
      batteryUnchangedSince: '2026-12-14T09:00:00Z' }], [LATE])

    renderPage()

    await screen.findByText('UVS-0009')
    expect(row('UVS-0009').getByText('6.00 EUR')).toBeInTheDocument()
    expect(row('UVS-0009').getByText('not returned')).toBeInTheDocument()
    expect(row('UVS-0005').getByText('40%')).toBeInTheDocument()
  })

  it('says when a list is empty', async () => {
    answers({ ...DASHBOARD, openTickets: [], staleTelemetry: [] }, [], [])

    renderPage()

    expect(await screen.findByText('No ticket is open.')).toBeInTheDocument()
    expect(screen.getByText('Every plan bike is back.')).toBeInTheDocument()
    expect(screen.getByText('Every bike reported recently.')).toBeInTheDocument()
  })

  it('reads the dashboard again on request, and keeps the last one when that fails', async () => {
    answers(DASHBOARD, [], [])
    renderPage()
    await screen.findByText('Library')

    mocks.api.mockRejectedValue(new Error('backend is down'))
    fireEvent.click(screen.getByRole('button', { name: 'Refresh' }))

    await waitFor(() => expect(screen.getByRole('alert')).toHaveTextContent('backend is down'))
    expect(screen.getByText('Library')).toBeInTheDocument()
  })

  it('keeps the rest of the page when one list cannot be loaded, and names the list', async () => {
    mocks.api.mockImplementation((path: string) => path.endsWith('late-returns')
      ? Promise.reject(new Error('backend is down')) : Promise.resolve(path.endsWith('fleet-dashboard') ? DASHBOARD : []))

    renderPage()

    expect(await screen.findByRole('alert')).toHaveTextContent('Plan bikes still out: backend is down')
    expect(screen.getByText('Library')).toBeInTheDocument()
    expect(screen.queryByText('Every plan bike is back.')).not.toBeInTheDocument()
  })

  it('is in the navigation of technicians and admins, not of client managers', async () => {
    answers(DASHBOARD, [], [])

    for (const role of ['TECHNICIAN', 'ADMIN']) {
      renderPage(role)
      expect(screen.getByRole('link', { name: 'Dashboard' })).toHaveAttribute('href', '/operator/dashboard')
      await screen.findByText('Library')
      cleanup()
    }
    renderPage('CLIENT_MANAGER')
    expect(screen.queryByRole('link', { name: 'Dashboard' })).not.toBeInTheDocument()
    await screen.findByText('Library')
  })
})
