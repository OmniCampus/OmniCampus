import { cleanup, fireEvent, render, screen, waitFor } from '@testing-library/react'
import '@testing-library/jest-dom/vitest'
import { MemoryRouter } from 'react-router-dom'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import RegisterPage from './RegisterPage'

const mocks = vi.hoisted(() => ({
  api: vi.fn(),
  getSession: vi.fn(),
}))

vi.mock('./api', () => ({
  api: mocks.api,
  getSession: mocks.getSession,
  logout: vi.fn(),
  homePath: vi.fn(),
}))

describe('RegisterPage', () => {
  beforeEach(() => {
    mocks.api.mockReset()
    mocks.getSession.mockReturnValue(null)
    mocks.api.mockResolvedValue({ email: 'ada.staff@uvs.example' })
  })

  afterEach(cleanup)

  it('registers a staff member with their chosen group', async () => {
    render(<MemoryRouter><RegisterPage /></MemoryRouter>)

    fireEvent.change(screen.getByLabelText(/full name/i), { target: { value: 'Ada Staff' } })
    fireEvent.change(screen.getByLabelText(/institutional email/i), {
      target: { value: 'ada.staff@uvs.example' },
    })
    fireEvent.change(screen.getByLabelText(/^password$/i), { target: { value: 'password123' } })
    fireEvent.change(screen.getByLabelText(/student or staff/i), { target: { value: 'STAFF' } })
    fireEvent.click(screen.getByRole('button', { name: /create account/i }))

    await waitFor(() => expect(mocks.api).toHaveBeenCalledWith('/api/auth/register', expect.any(Object)))
    const [, init] = mocks.api.mock.calls[0]
    expect(JSON.parse((init as RequestInit).body as string)).toEqual({
      fullName: 'Ada Staff',
      email: 'ada.staff@uvs.example',
      password: 'password123',
      group: 'STAFF',
    })
  })
})
