import { cleanup, fireEvent, render, screen, waitFor } from '@testing-library/react'
import '@testing-library/jest-dom/vitest'
import { afterEach, describe, expect, it, vi } from 'vitest'
import PaymentCardForm from './PaymentCardForm'

const stripeMocks = vi.hoisted(() => ({
  loadStripe: vi.fn(() => Promise.resolve({})),
  createPaymentMethod: vi.fn(),
  clear: vi.fn(),
}))

vi.mock('@stripe/stripe-js/pure', () => ({
  loadStripe: stripeMocks.loadStripe,
}))

vi.mock('@stripe/react-stripe-js', () => ({
  Elements: ({ children }: { children: React.ReactNode }) => <>{children}</>,
  CardElement: () => <div data-testid="stripe-card-element" />,
  useStripe: () => ({ createPaymentMethod: stripeMocks.createPaymentMethod }),
  useElements: () => ({ getElement: () => ({ clear: stripeMocks.clear }) }),
}))

describe('PaymentCardForm', () => {
  afterEach(() => {
    cleanup()
    stripeMocks.createPaymentMethod.mockReset()
    stripeMocks.clear.mockReset()
  })

  it('uses the token fallback when no Stripe publishable key is configured', async () => {
    const onCard = vi.fn().mockResolvedValue(undefined)
    render(<PaymentCardForm publishableKey="" submitLabel="Save card" onCard={onCard} />)

    fireEvent.change(screen.getByLabelText(/payment card token/i), { target: { value: 'tok_visa' } })
    fireEvent.click(screen.getByRole('button', { name: 'Save card' }))

    await waitFor(() => expect(onCard).toHaveBeenCalledWith('tok_visa'))
    expect(screen.getByLabelText(/payment card token/i)).toHaveValue('')
  })

  it('tokenises the card with Stripe Elements and hands the PaymentMethod to the caller', async () => {
    stripeMocks.createPaymentMethod.mockResolvedValue({
      paymentMethod: { id: 'pm_123' },
      error: undefined,
    })
    const onCard = vi.fn().mockResolvedValue(undefined)

    render(<PaymentCardForm publishableKey="pk_test_123" submitLabel="Pay 110.00 EUR" onCard={onCard} />)

    expect(screen.getByTestId('stripe-card-element')).toBeInTheDocument()
    expect(screen.queryByLabelText(/payment card token/i)).not.toBeInTheDocument()
    fireEvent.click(screen.getByRole('button', { name: 'Pay 110.00 EUR' }))

    await waitFor(() => expect(onCard).toHaveBeenCalledWith('pm_123'))
    expect(stripeMocks.createPaymentMethod).toHaveBeenCalledWith({ type: 'card', card: expect.anything() })
    expect(stripeMocks.clear).toHaveBeenCalled()
  })

  it('shows Stripe card errors without calling the caller', async () => {
    stripeMocks.createPaymentMethod.mockResolvedValue({
      paymentMethod: undefined,
      error: { message: 'Your card was declined.' },
    })
    const onCard = vi.fn()

    render(<PaymentCardForm publishableKey="pk_test_123" submitLabel="Pay" onCard={onCard} />)
    fireEvent.click(screen.getByRole('button', { name: 'Pay' }))

    expect(await screen.findByRole('alert')).toHaveTextContent('Your card was declined.')
    expect(onCard).not.toHaveBeenCalled()
  })

  it('shows an API error and lets the user try again', async () => {
    stripeMocks.createPaymentMethod.mockResolvedValue({
      paymentMethod: { id: 'pm_123' },
      error: undefined,
    })
    const onCard = vi.fn().mockRejectedValueOnce(new Error('payment declined')).mockResolvedValueOnce(undefined)

    render(<PaymentCardForm publishableKey="pk_test_123" submitLabel="Pay" onCard={onCard} />)
    fireEvent.click(screen.getByRole('button', { name: 'Pay' }))

    expect(await screen.findByRole('alert')).toHaveTextContent('payment declined')
    expect(screen.getByRole('button', { name: 'Pay' })).toBeEnabled()
  })
})
