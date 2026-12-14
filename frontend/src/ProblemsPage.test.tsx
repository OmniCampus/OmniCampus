import { cleanup, fireEvent, render, screen, waitFor } from '@testing-library/react'
import '@testing-library/jest-dom/vitest'
import { MemoryRouter } from 'react-router-dom'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import ProblemsPage from './ProblemsPage'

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

const REPORT = {
  ticketId: 't-1', bikeId: 'b-1', frameNumber: 'UVS-0001', category: 'BRAKES', description: 'no grip', severity: 'HIGH', status: 'ASSIGNED',
  reportedAt: '2026-12-14T10:00:00Z',
}
const PLAN = { bikeId: 'b-9', frameNumber: 'UVS-0009' }

function answers(activity: unknown, reports: unknown[], post?: () => Promise<unknown>) {
  mocks.api.mockImplementation((path: string, init?: RequestInit) => {
    if (init?.method === 'POST' && post) {
      return post()
    }
    if (path === '/api/terminals/lib') {
      return Promise.resolve({ bikes: [{ id: 'b-1', frameNumber: 'UVS-0001' }, { id: 'b-9', frameNumber: 'UVS-0009' }] })
    }
    return Promise.resolve(path === '/api/me/activity' ? activity : reports)
  })
}

function renderPage(at = '/problems') {
  return render(<MemoryRouter initialEntries={[at]}><ProblemsPage /></MemoryRouter>)
}

describe('ProblemsPage', () => {
  beforeEach(() => {
    mocks.api.mockReset()
    mocks.getSession.mockReturnValue({ token: 't', email: 'rider@uvs.example', role: 'END_USER' })
  })

  afterEach(cleanup)

  it('reports a safety problem with a bike of the terminal the user came from', async () => {
    answers({ current: null, plan: null }, [], () => Promise.resolve(REPORT))

    renderPage('/problems?terminal=lib')
    await screen.findByRole('option', { name: 'UVS-0001' })
    fireEvent.change(screen.getByLabelText('Bike'), { target: { value: 'b-1' } })
    fireEvent.change(screen.getByLabelText('What is wrong'), { target: { value: 'BRAKES' } })
    fireEvent.change(screen.getByLabelText(/description/i), { target: { value: ' no grip ' } })
    fireEvent.click(screen.getByRole('button', { name: 'Send report' }))

    expect(await screen.findByText(/leaves service as soon as it is free/i)).toBeInTheDocument()
    expect(mocks.api).toHaveBeenCalledWith('/api/me/problem-reports', {
      method: 'POST', body: JSON.stringify({ bikeId: 'b-1', category: 'BRAKES', description: 'no grip' }),
    })
  })

  it('offers the bikes the user has, each once, and needs no description', async () => {
    answers({ current: PLAN, plan: PLAN }, [], () => Promise.resolve({ ...REPORT, severity: 'NORMAL' }))

    renderPage()
    expect(await screen.findByRole('option', { name: 'UVS-0009 (your plan)' })).toBeInTheDocument()
    expect(screen.queryByRole('option', { name: /in use or reserved/i })).not.toBeInTheDocument()
    fireEvent.change(screen.getByLabelText('Bike'), { target: { value: 'b-9' } })
    fireEvent.change(screen.getByLabelText('What is wrong'), { target: { value: 'LIGHTS' } })
    fireEvent.click(screen.getByRole('button', { name: 'Send report' }))

    expect(await screen.findByText(/the operator will look at it/i)).toBeInTheDocument()
    expect(mocks.api).toHaveBeenCalledWith('/api/me/problem-reports', {
      method: 'POST', body: JSON.stringify({ bikeId: 'b-9', category: 'LIGHTS', description: null }),
    })
  })

  it('names the bike in use by its frame number, not its id', async () => {
    answers({ current: { bikeId: 'b-7', frameNumber: 'UVS-0007' }, plan: PLAN }, [])

    renderPage()

    expect(await screen.findByRole('option', { name: 'UVS-0007 (in use or reserved)' })).toHaveValue('b-7')
  })

  it('says why a report was refused and keeps what was written', async () => {
    answers({ current: null, plan: PLAN }, [], () => Promise.reject(new Error('this problem is already reported')))

    renderPage()
    fireEvent.change(await screen.findByLabelText('Bike'), { target: { value: 'b-9' } })
    fireEvent.change(screen.getByLabelText('What is wrong'), { target: { value: 'LOCK' } })
    fireEvent.click(screen.getByRole('button', { name: 'Send report' }))

    expect(await screen.findByRole('alert')).toHaveTextContent('this problem is already reported')
    expect(screen.getByLabelText('What is wrong')).toHaveValue('LOCK')
  })

  it('lists the reports of the user with their status in words', async () => {
    answers({ current: null, plan: null }, [REPORT])

    renderPage()

    expect(await screen.findByText('being repaired')).toBeInTheDocument()
    expect(screen.getByText('brakes, safety')).toBeInTheDocument()
    expect(screen.getByText('UVS-0001')).toBeInTheDocument()
    expect(screen.getByRole('link', { name: /open the terminal on the map/i })).toHaveAttribute('href', '/map')
  })

  it('shows an alert, not an empty list, when the reports cannot be loaded', async () => {
    mocks.api.mockRejectedValue(new Error('backend is down'))

    renderPage()

    await waitFor(() => expect(screen.getByRole('alert')).toHaveTextContent('backend is down'))
    expect(screen.queryByText(/you have not reported/i)).not.toBeInTheDocument()
  })
})
