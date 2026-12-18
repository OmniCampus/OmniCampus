import { cleanup, render } from '@testing-library/react'
import { afterEach, describe, expect, it } from 'vitest'
import PaymentCardForm from './PaymentCardForm'

/** Not mocked, unlike PaymentCardForm.test.tsx: this is about what the library does to the page. */
describe('Stripe.js', () => {
  const stripeScript = () => document.querySelector('script[src*="js.stripe.com"]')

  afterEach(cleanup)

  it('is loaded only when a card form is shown', async () => {
    // Every page imports the card form with the bundle, so the import alone must not bring Stripe's script.
    await new Promise((resolve) => setTimeout(resolve, 0))
    expect(stripeScript()).toBeNull()

    render(<PaymentCardForm publishableKey="pk_test_1" submitLabel="Save card" onCard={() => undefined} />)

    expect(stripeScript()).not.toBeNull()
  })
})
