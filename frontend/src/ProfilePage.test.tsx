import { cleanup, fireEvent, render, screen, waitFor } from '@testing-library/react'
import '@testing-library/jest-dom/vitest'
import { MemoryRouter } from 'react-router-dom'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import ProfilePage from './ProfilePage'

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

const REJECTED_CLAIM = {
  id: 'c-1', userId: 'u-1', criterion: 'SOCIAL_SUPPORT_GRANT', status: 'REJECTED',
  declaredAt: '2026-12-01T10:00:00Z', decidedAt: '2026-12-02T10:00:00Z', decisionReason: 'not enough evidence',
}

const PROFILE = {
  id: 'u-1', email: 'rider@uvs.example', fullName: 'Rita Rider', role: 'END_USER', group: 'STUDENT', tier: 1,
  claims: [REJECTED_CLAIM],
}

function renderPage() {
  return render(
    <MemoryRouter>
      <ProfilePage />
    </MemoryRouter>,
  )
}

describe('ProfilePage', () => {
  beforeEach(() => {
    mocks.api.mockReset()
    mocks.getSession.mockReturnValue({ token: 't', email: 'rider@uvs.example', role: 'END_USER' })
    localStorage.clear()
    document.documentElement.dataset.theme = 'light'
  })

  afterEach(cleanup)

  it('shows my tier and my claims with their decision', async () => {
    mocks.api.mockResolvedValue(PROFILE)

    renderPage()

    expect(await screen.findByText(/tier 1/i)).toBeInTheDocument()
    expect(screen.getByText(/rejected/i)).toBeInTheDocument()
    expect(screen.getByText(/not enough evidence/i)).toBeInTheDocument()
  })

  it('declares the chosen criterion', async () => {
    mocks.api.mockResolvedValue(PROFILE)

    renderPage()
    fireEvent.change(await screen.findByLabelText(/criterion/i), { target: { value: 'SOCIAL_SUPPORT_GRANT' } })
    fireEvent.click(screen.getByRole('button', { name: /declare/i }))

    await waitFor(() => expect(mocks.api).toHaveBeenCalledWith('/api/me/priority-claims', {
      method: 'POST',
      body: JSON.stringify({ criterion: 'SOCIAL_SUPPORT_GRANT' }),
    }))
  })

  it('hides the form while a claim is under review', async () => {
    mocks.api.mockResolvedValue({ ...PROFILE, claims: [{ ...REJECTED_CLAIM, status: 'PENDING' }] })

    renderPage()

    expect(await screen.findByText(/under review/i)).toBeInTheDocument()
    expect(screen.queryByRole('button', { name: /declare/i })).not.toBeInTheDocument()
  })
})
