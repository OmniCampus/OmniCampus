# Stripe test mode payments — design

**Date:** 2026-12-15

## Goal

Replace the simulated payment gateway in the deployed app with **real Stripe test mode**
(PaymentIntents and Refunds), and let users enter a card in a real Stripe Elements box instead of
pasting a gateway token. This aligns the implementation with the architecture proposal and Product
Specification, which already advertise Stripe test mode.

No real money moves: only Stripe test keys and test cards are used.

## Approaches considered

1. **Chosen — Stripe Elements card box + server-side PaymentIntent confirmation.** The SPA
   tokenises the card with Stripe.js into a `PaymentMethod` (`pm_...`); the backend attaches it to a
   Stripe Customer and creates/confirms PaymentIntents and Refunds with idempotency keys. Works for
   saved cards, automatic fine charges and refunds; no webhook or redirect return is needed.
2. Payment Element + client-side `confirmPayment` with a client secret. Better for 3DS/SCA, but adds
   return-URL, webhook and more endpoint/state handling, and duplicates the saved-card flow needed
   for automatic fines.
3. Stripe Checkout hosted redirect. Least frontend code, but leaves the SPA, complicates the VM
   return URL and does not give the inline payment box the team wants.

## Scope

### Backend

- Add `stripe-java` (verified, maintained, compatible licence) and configuration properties under
  `app.payments.stripe`:
  - `secret-key` from `STRIPE_SECRET_KEY`
  - `publishable-key` from `STRIPE_PUBLISHABLE_KEY` (also exposed/used by the SPA build)
  - `api-base` override for WireMock tests
- Add `StripePaymentGateway` implementing the existing `PaymentGateway` port with Stripe
  PaymentIntents and Refunds, EUR amounts in cents, idempotency keys on every create call and
  Stripe Customers for saved cards.
- Extend the payment port/attempt records so a charge/refund returns the gateway reference
  (PaymentIntent/Refund id) and reconciliation retrieves it when stored, or reissues the same
  idempotent request with the payment method recorded on the payment row. Add a Flyway migration
  for `payments.gateway_reference`, `payments.payment_method` and the Stripe customer field on
  `payment_cards`.
- `PaymentService.registerCard` validates and attaches the `pm_...` (or Stripe's test PaymentMethod
  `pm_card_visa` for the demo token) to the user's Stripe Customer and stores the id the attach
  returns; card numbers still never reach the backend.
- Preserve existing rules: BR-14 plan requires a registered card, BR-25 one idempotency key per
  attempt, automatic fine charges, deposit/fine refunds, decline/timeout mapping and sweeper.
- Keep the existing in-memory simulated gateway only as a test/local fallback; production/demo uses
  Stripe when configured. Tests keep passing through the same port, with dedicated WireMock tests
  for the Stripe adapter.
- Demo seeding registers a Stripe test payment method for Inês so the demo plan activity still loads.
- Deployment (`docker-compose.prod.yml`, deploy workflow, `docs/deployment.md`, README): pass
  `STRIPE_SECRET_KEY` (secret) and `STRIPE_PUBLISHABLE_KEY` (build/repository variable) and require
  them when Stripe mode is on.

### Frontend

- Add `@stripe/stripe-js` and `@stripe/react-stripe-js`.
- Add one reusable accessible `StripeCardField` component using Stripe Elements `CardElement` and a
  payment modal used by the Pay buttons.
- **Plans page:**
  - a Payment card panel with the Stripe card box and Save card button calls
    `PUT /api/me/payment-card`, fixing the missing card-registration entry point;
  - clicking **Pay** on a pending plan opens a checkout dialog showing price + deposit and the
    Stripe card box; it saves the entered card then calls `POST /api/plans/{id}/payment`;
  - accepting a waiting-list offer when no card is registered opens the same card dialog.
- **Activity page:** replace the raw token form for fine payment with the same Stripe card box
  modal.
- When the publishable key is absent (unit tests/local/test profile), keep a clearly separated
  fallback token form so CI and Playwright journeys stay offline; the deployed app uses Stripe.
- Keep all API calls in `api.ts`; handle Stripe.js load/validation errors and Problem Details.

### Tests and docs

- Unit/WireMock tests of `StripePaymentGateway`: authorise, decline, timeout/reconcile, refund,
  idempotency header, customer attach, amount/currency and error mapping.
- Integration/BDD tests continue on the test fake gateway (business rules unchanged); frontend tests
  mock Stripe.js and cover showing the Stripe box, saving card, paying a plan and fine, cancellation
  and errors.
- Update `docs/QAManual.md`, `docs/productSPECS.md`, `docs/architecture/architecture-proposal.md`,
  README and deployment docs so they describe the implemented Stripe adapter accurately.

## Out of scope

- Live Stripe keys or real charges.
- Stripe webhooks and 3DS/SCA `requires_action` completion (test cards that succeed/decline are
  supported; an action-required intent maps to a retry/error).
- Replacing the booking, policy or other payment-adjacent business rules.

## Open deployment input

The deployed demo needs a Stripe test secret key and publishable key configured in GitHub/VM
secrets. The code and WireMock tests can be completed without them; a live demo run needs them set.
