import { cleanup, fireEvent, render, screen, waitFor } from '@testing-library/react'
import '@testing-library/jest-dom/vitest'
import { MemoryRouter, Route, Routes } from 'react-router-dom'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import HomePage from './HomePage'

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

const ADMIN = { id: 'u-1', email: 'admin@uvs.example', fullName: 'Ada Admin', role: 'ADMIN', enabled: true }
const RIDER = { id: 'u-2', email: 'rider@uvs.example', fullName: 'Rita Rider', role: 'END_USER', enabled: true }

function answers(change?: () => Promise<unknown>, changes: unknown[] = []) {
  mocks.api.mockImplementation((path: string, init?: RequestInit) => {
    if (init?.method === 'PATCH' && change) {
      return change()
    }
    return Promise.resolve(path.endsWith('/changes') ? changes : [ADMIN, RIDER])
  })
}

function renderHome(role = 'ADMIN') {
  mocks.getSession.mockReturnValue({ token: 't', email: 'admin@uvs.example', role })
  return render(
    <MemoryRouter initialEntries={[`/home/${role.toLowerCase()}`]}>
      <Routes><Route path="/home/:role" element={<HomePage />} /></Routes>
    </MemoryRouter>,
  )
}

describe('AccountsPanel on the admin home', () => {
  beforeEach(() => {
    mocks.api.mockReset()
  })

  afterEach(cleanup)

  it('is only for the admin', () => {
    renderHome('OPERATOR')

    expect(screen.queryByRole('heading', { name: 'Accounts' })).not.toBeInTheDocument()
    expect(mocks.api).not.toHaveBeenCalled()
  })

  it('searches by name or email and by role', async () => {
    answers()

    renderHome()
    await screen.findByText('rider@uvs.example')
    fireEvent.change(screen.getByLabelText('Name or email'), { target: { value: ' rita & co ' } })
    fireEvent.change(screen.getByLabelText('Only this role'), { target: { value: 'END_USER' } })
    fireEvent.click(screen.getByRole('button', { name: 'Search' }))

    await waitFor(() => expect(mocks.api).toHaveBeenCalledWith('/api/users?query=rita+%26+co&role=END_USER'))
  })

  it('changes a role only when it is saved', async () => {
    answers(() => Promise.resolve({ ...RIDER, role: 'TECHNICIAN' }))

    renderHome()
    const save = await screen.findByRole('button', { name: 'Save the role of Rita Rider' })
    expect(save).toBeDisabled()
    fireEvent.change(screen.getByLabelText('Role of Rita Rider'), { target: { value: 'TECHNICIAN' } })
    expect(mocks.api).toHaveBeenCalledTimes(1)
    fireEvent.click(save)

    expect(await screen.findByText('Rita Rider is now technician.')).toBeInTheDocument()
    expect(mocks.api).toHaveBeenCalledWith('/api/users/u-2/role', {
      method: 'PATCH', body: JSON.stringify({ role: 'TECHNICIAN' }),
    })
  })

  it('disables an account and offers to enable it again', async () => {
    answers(() => Promise.resolve({ ...RIDER, enabled: false }))

    renderHome()
    fireEvent.click(await screen.findByRole('button', { name: 'Disable Rita Rider' }))

    expect(await screen.findByRole('button', { name: 'Enable Rita Rider' })).toBeInTheDocument()
    expect(mocks.api).toHaveBeenCalledWith('/api/users/u-2/status', {
      method: 'PATCH', body: JSON.stringify({ enabled: false }),
    })
  })

  it('shows why the last admin cannot be disabled, and the admin stays enabled', async () => {
    answers(() => Promise.reject(new Error('there must be at least one enabled admin')))

    renderHome()
    fireEvent.click(await screen.findByRole('button', { name: 'Disable Ada Admin' }))

    expect(await screen.findByRole('alert')).toHaveTextContent('there must be at least one enabled admin')
    expect(screen.getByRole('button', { name: 'Disable Ada Admin' })).toBeInTheDocument()
  })

  it('tells who changed an account, and what', async () => {
    answers(undefined, [
      { field: 'ROLE', oldValue: 'END_USER', newValue: 'OPERATOR', changedByName: 'Ada Admin', changedAt: '2026-12-14T10:00:00Z' },
      { field: 'ENABLED', oldValue: 'true', newValue: 'false', changedByName: 'Zed Former', changedAt: '2026-12-14T11:00:00Z' },
    ])

    renderHome()
    fireEvent.click(await screen.findByRole('button', { name: 'Changes of Rita Rider' }))

    expect(await screen.findByText(/role changed from end user to operator, by Ada Admin/i)).toBeInTheDocument()
    expect(screen.getByText(/disabled, by Zed Former/i)).toBeInTheDocument()
  })
})
