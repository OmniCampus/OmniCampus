import { cleanup, fireEvent, render, screen, waitFor } from '@testing-library/react'
import '@testing-library/jest-dom/vitest'
import { MemoryRouter } from 'react-router-dom'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import ClientClaimsPage from './ClientClaimsPage'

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

const PENDING_CLAIM = {
  id: 'c-1', claimantName: 'Rita Rider', claimantEmail: 'rider@uvs.example', criterion: 'SOCIAL_SUPPORT_GRANT',
  status: 'PENDING', declaredAt: '2026-12-01T10:00:00Z', decisionReason: null,
}

function renderPage() {
  return render(
    <MemoryRouter>
      <ClientClaimsPage />
    </MemoryRouter>,
  )
}

describe('ClientClaimsPage', () => {
  beforeEach(() => {
    mocks.api.mockReset()
    mocks.getSession.mockReturnValue({ token: 't', email: 'manager@uvs.example', role: 'CLIENT_MANAGER' })
    localStorage.clear()
    document.documentElement.dataset.theme = 'light'
  })

  afterEach(cleanup)

  it('verifies a claim without a reason', async () => {
    mocks.api.mockResolvedValue([PENDING_CLAIM])

    renderPage()
    fireEvent.click(await screen.findByRole('button', { name: /verify/i }))

    await waitFor(() => expect(mocks.api).toHaveBeenCalledWith('/api/client/priority-claims/c-1/decision', {
      method: 'POST',
      body: JSON.stringify({ decision: 'VERIFIED' }),
    }))
  })

  it('confirms a verified claim', async () => {
    mocks.api.mockResolvedValue([PENDING_CLAIM])

    renderPage()
    fireEvent.click(await screen.findByRole('button', { name: /verify/i }))

    expect(await screen.findByRole('status')).toHaveTextContent('Claim of Rita Rider verified.')
  })

  it('rejects a claim with its reason', async () => {
    mocks.api.mockResolvedValue([PENDING_CLAIM])

    renderPage()
    fireEvent.change(await screen.findByLabelText(/reason/i), { target: { value: 'no document attached' } })
    fireEvent.click(screen.getByRole('button', { name: /reject/i }))

    await waitFor(() => expect(mocks.api).toHaveBeenCalledWith('/api/client/priority-claims/c-1/decision', {
      method: 'POST',
      body: JSON.stringify({ decision: 'REJECTED', reason: 'no document attached' }),
    }))
    expect(await screen.findByRole('status')).toHaveTextContent('Claim of Rita Rider rejected.')
  })

  it('keeps Reject disabled until a reason is written', async () => {
    mocks.api.mockResolvedValue([PENDING_CLAIM])

    renderPage()

    expect(await screen.findByRole('button', { name: /reject/i })).toBeDisabled()
  })

  it('shows a forbidden error without claiming no claim is waiting', async () => {
    mocks.api.mockRejectedValue(new Error('Access Denied'))

    renderPage()

    expect(await screen.findByRole('alert')).toHaveTextContent('Access Denied')
    expect(screen.queryByText(/no claim is waiting/i)).not.toBeInTheDocument()
  })

  it('says when no claim is waiting', async () => {
    mocks.api.mockResolvedValue([])

    renderPage()

    expect(await screen.findByText(/no claim is waiting/i)).toBeInTheDocument()
  })
})
