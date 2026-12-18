import { FormEvent, useId, useState } from 'react'
import { CardElement, Elements, useElements, useStripe } from '@stripe/react-stripe-js'
import type { Stripe } from '@stripe/stripe-js'
// The plain import loads Stripe.js, and its third-party cookies, on every page. This one waits for loadStripe().
import { loadStripe } from '@stripe/stripe-js/pure'

export interface PaymentCardFormProps {
  /** Used only by tests; the app takes the build-time VITE_STRIPE_PUBLISHABLE_KEY. */
  publishableKey?: string
  submitLabel: string
  busyLabel?: string
  cancelLabel?: string
  onCard: (cardToken: string) => Promise<void> | void
  onCancel?: () => void
}

const stripePromises = new Map<string, Promise<Stripe | null>>()

function stripeFor(key: string): Promise<Stripe | null> {
  const existing = stripePromises.get(key)
  if (existing) {
    return existing
  }
  const promise = loadStripe(key)
  stripePromises.set(key, promise)
  return promise
}

function defaultKey(): string {
  return import.meta.env.VITE_STRIPE_PUBLISHABLE_KEY ?? ''
}

/**
 * The card box used by the Plans and Activity pages: Stripe Elements tokenises the card into a PaymentMethod id,
 * so card data never reaches the backend. Without a publishable key (unit tests and the test profile), the same
 * form asks for the simulated gateway's token instead so CI and the browser journeys stay offline.
 */
export default function PaymentCardForm(props: PaymentCardFormProps) {
  const key = props.publishableKey ?? defaultKey()
  if (!key) {
    return <TokenCardForm {...props} />
  }
  return (
    <Elements stripe={stripeFor(key)}>
      <StripeCardForm {...props} />
    </Elements>
  )
}

function CardActions({ busy, busyLabel, submitLabel, onCancel, cancelLabel }: {
  busy: boolean
  busyLabel?: string
  submitLabel: string
  onCancel?: () => void
  cancelLabel?: string
}) {
  return (
    <div className="actions">
      <button className="btn btn-primary" type="submit" disabled={busy}>
        {busy ? (busyLabel ?? 'Working…') : submitLabel}
      </button>
      {onCancel && (
        <button className="btn btn-ghost" type="button" onClick={onCancel} disabled={busy}>
          {cancelLabel ?? 'Cancel'}
        </button>
      )}
    </div>
  )
}

function TokenCardForm({ submitLabel, busyLabel, cancelLabel, onCard, onCancel }: PaymentCardFormProps) {
  const inputId = useId()
  const [token, setToken] = useState('')
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState<string | null>(null)

  async function submit(event: FormEvent) {
    event.preventDefault()
    setBusy(true)
    setError(null)
    try {
      await onCard(token)
      setToken('')
    } catch (e) {
      setError((e as Error).message)
    } finally {
      setBusy(false)
    }
  }

  return (
    <form className="form-grid" onSubmit={submit}>
      <div className="field">
        <label htmlFor={inputId}>Payment card token</label>
        <input id={inputId} autoComplete="off" required value={token}
          onChange={(e) => setToken(e.target.value)} />
      </div>
      <p className="fine">Use the test gateway token, never a card number (for example tok_visa or tok_declined).</p>
      {error && <p className="alert" role="alert">{error}</p>}
      <CardActions busy={busy} busyLabel={busyLabel} submitLabel={submitLabel}
        onCancel={onCancel} cancelLabel={cancelLabel} />
    </form>
  )
}

function StripeCardForm({ submitLabel, busyLabel, cancelLabel, onCard, onCancel }: PaymentCardFormProps) {
  const stripe = useStripe()
  const elements = useElements()
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState<string | null>(null)

  async function submit(event: FormEvent) {
    event.preventDefault()
    if (!stripe || !elements) {
      return
    }
    const card = elements.getElement(CardElement)
    if (!card) {
      setError('Card details are not ready yet')
      return
    }
    setBusy(true)
    setError(null)
    try {
      const result = await stripe.createPaymentMethod({ type: 'card', card })
      if (result.error) {
        setError(result.error.message ?? 'card details are invalid')
        return
      }
      await onCard(result.paymentMethod.id)
      card.clear()
    } catch (e) {
      setError((e as Error).message)
    } finally {
      setBusy(false)
    }
  }

  return (
    <form className="form-grid" onSubmit={submit}>
      <fieldset className="field">
        <legend>Card details</legend>
        <div className="stripe-card-element">
          <CardElement options={{ hidePostalCode: true }} />
        </div>
      </fieldset>
      <p className="fine">Stripe test mode: use card 4242 4242 4242 4242 with any future expiry and CVC.</p>
      {error && <p className="alert" role="alert">{error}</p>}
      <CardActions busy={busy} busyLabel={busyLabel} submitLabel={submitLabel}
        onCancel={onCancel} cancelLabel={cancelLabel} />
    </form>
  )
}
