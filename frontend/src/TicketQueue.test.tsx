import { cleanup, fireEvent, render, screen, waitFor, within } from '@testing-library/react'
import '@testing-library/jest-dom/vitest'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import TicketQueue from './TicketQueue'

const mocks = vi.hoisted(() => ({ api: vi.fn() }))

vi.mock('./api', () => ({ api: mocks.api }))

const URGENT = {
  id: 't-1', bikeId: '3f2a', frameNumber: 'UVS-0001', severity: 'HIGH', description: 'no brakes', status: 'OPEN',
  deadline: '2026-12-14T10:00:00Z', assignedTechnicianId: null, sla: 'BREACHED',
}
const TAKEN = {
  id: 't-2', bikeId: '9c1d', frameNumber: 'UVS-0002', severity: 'NORMAL', description: null, status: 'ASSIGNED',
  deadline: '2026-12-16T10:00:00Z', assignedTechnicianId: 'u-1', sla: 'ON_TRACK',
}
const PEOPLE = [{ id: 'u-1', name: 'Tina Tech' }, { id: 'u-2', name: 'Bruno Bolt' }]

function answers(queue: unknown[], change: () => Promise<unknown> = () => Promise.resolve({})) {
  mocks.api.mockImplementation((path: string, init?: RequestInit) => init?.method === 'PATCH'
    ? change()
    : Promise.resolve(path === '/api/tickets/queue' ? queue : PEOPLE))
}

function row(bike: string) {
  return within(screen.getByText(bike).closest('tr') as HTMLElement)
}

describe('TicketQueue', () => {
  beforeEach(() => {
    mocks.api.mockReset()
  })

  afterEach(cleanup)

  it('lists the tickets in the order of the server, with their deadline in words and who has them', async () => {
    answers([URGENT, TAKEN])

    render(<TicketQueue />)

    await screen.findByText('UVS-0001')
    expect(screen.getAllByRole('row').slice(1).map((each) => each.firstChild?.textContent)).toEqual(['UVS-0001', 'UVS-0002'])
    expect(row('UVS-0001').getByText('deadline passed')).toBeInTheDocument()
    expect(row('UVS-0001').getByText('nobody')).toBeInTheDocument()
    expect(row('UVS-0002').getByText('Tina Tech')).toBeInTheDocument()
  })

  it('assigns a ticket to the chosen technician and reads the queue again', async () => {
    answers([URGENT])

    render(<TicketQueue />)
    const assign = await screen.findByRole('button', { name: 'Assign the repair of bike UVS-0001' })
    expect(assign).toBeDisabled()
    fireEvent.change(screen.getByLabelText('Technician for bike UVS-0001'), { target: { value: 'u-2' } })
    fireEvent.click(assign)

    expect(await screen.findByText('Ticket of bike UVS-0001 assigned to Bruno Bolt.')).toBeInTheDocument()
    expect(mocks.api).toHaveBeenCalledWith('/api/tickets/t-1/assignee', {
      method: 'PATCH', body: JSON.stringify({ technicianId: 'u-2' }),
    })
    await waitFor(() => expect(mocks.api.mock.calls.filter(([path]) => path === '/api/tickets/queue')).toHaveLength(2))
  })

  it('offers only other technicians for a ticket that already has one', async () => {
    answers([TAKEN])

    render(<TicketQueue />)
    const select = await screen.findByLabelText('Technician for bike UVS-0002') as HTMLSelectElement

    expect(Array.from(select.options).map((option) => option.text)).toEqual(['Choose a technician', 'Bruno Bolt'])
  })

  it('says why an assignment was refused and keeps the choice', async () => {
    answers([URGENT], () => Promise.reject(new Error('ticket is already closed')))

    render(<TicketQueue />)
    fireEvent.change(await screen.findByLabelText('Technician for bike UVS-0001'), { target: { value: 'u-2' } })
    fireEvent.click(screen.getByRole('button', { name: 'Assign the repair of bike UVS-0001' }))

    expect(await screen.findByRole('alert')).toHaveTextContent('ticket is already closed')
    expect(screen.getByLabelText('Technician for bike UVS-0001')).toHaveValue('u-2')
  })

  it('tells an empty queue from one that was not loaded', async () => {
    answers([])
    render(<TicketQueue />)
    expect(await screen.findByText('No ticket is waiting.')).toBeInTheDocument()
    cleanup()

    mocks.api.mockRejectedValue(new Error('backend is down'))
    render(<TicketQueue />)
    expect(await screen.findByRole('alert')).toHaveTextContent('backend is down')
    expect(screen.queryByText('No ticket is waiting.')).not.toBeInTheDocument()
  })
})
