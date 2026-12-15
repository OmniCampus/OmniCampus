# Stripe Test Mode Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Run the deployed app on real Stripe test-mode PaymentIntents/Refunds and replace raw card-token input with Stripe Elements card boxes.

**Architecture:** Keep the `PaymentGateway` port, add a Stripe adapter using `stripe-java`, persist Stripe customer/payment-method and PaymentIntent references, and expose the existing rules unchanged. The SPA tokenises cards with Stripe.js into `pm_...`; the backend attaches the card and confirms charges/refunds server-side. Tests use an in-memory fake gateway plus WireMock tests for the Stripe adapter.

**Tech Stack:** Java 21 / Spring Boot 4, `stripe-java` 34.2.0, WireMock 3.13.2, React 18 + TypeScript, `@stripe/stripe-js` 10.5.0, `@stripe/react-stripe-js` 8.0.0.

**Spec:** `docs/superpowers/specs/2026-12-15-stripe-test-mode-design.md`

## Global Constraints

- `AGENTS.md` rules apply: test-first, DTOs are records, constructor injection, Problem Details, `BigDecimal` EUR, injected `Clock`, no secrets/personal data in logs, Checkstyle/SpotBugs/JaCoCo `-Pquality`.
- Stripe amounts are integer cents; currency is `eur`.
- Card numbers never reach the backend; only gateway tokens/PaymentMethod IDs (`pm_...`) are stored.
- Every Stripe create call carries the stored idempotency key in `Idempotency-Key`.
- Stripe keys come only from environment/GitHub secrets, never the repository.
- Existing BR-14, BR-25 and fine/plan rules must remain unchanged.

## Review Focus

- Missing `STRIPE_SECRET_KEY` or Stripe outage must return the existing Problem Details errors, not leak stack traces or secrets.
- Declined test cards (`4000...0002`) and timeouts must leave plans/fines pending exactly as the fake gateway does.
- Refunds must use the original authorised PaymentIntent reference, including after a restart.
- Re-entering/updating a card must not create duplicate Stripe customers or double-charge.
- A new user with no fine must be able to register a card on the Plans page before subscribing.

---

### Task 1: Extend the payment port and schema for Stripe references

**Files:**
- Create: `src/main/resources/db/migration/V30__stripe_payments.sql`
- Create: `src/main/java/pt/ua/tqs/omnicampus/payments/application/GatewayResult.java`
- Create: `src/main/java/pt/ua/tqs/omnicampus/payments/application/RegisteredCard.java`
- Modify: `src/main/java/pt/ua/tqs/omnicampus/payments/application/PaymentGateway.java`
- Modify: `src/main/java/pt/ua/tqs/omnicampus/payments/application/PaymentAttempts.java`
- Modify: `src/main/java/pt/ua/tqs/omnicampus/payments/application/PaymentService.java`
- Modify: `src/main/java/pt/ua/tqs/omnicampus/payments/domain/Payment.java`
- Modify: `src/main/java/pt/ua/tqs/omnicampus/payments/domain/PaymentCard.java`
- Modify: `src/main/java/pt/ua/tqs/omnicampus/payments/infrastructure/PaymentRepository.java`
- Modify: `src/main/java/pt/ua/tqs/omnicampus/payments/infrastructure/SimulatedPaymentGateway.java`
- Modify: `src/main/java/pt/ua/tqs/omnicampus/payments/infrastructure/RetryingPaymentGateway.java`
- Modify: `src/main/java/pt/ua/tqs/omnicampus/payments/application/PaymentsConfig.java`
- Test: `src/test/java/pt/ua/tqs/omnicampus/unit/RetryingPaymentGatewayTest.java`, `PaymentServiceTest.java`, `PaymentAttemptsTest.java`, `SimulatedPaymentGatewayTest.java`, integration `RecordingPaymentGateway.java`

**Interfaces:**
- Produces `record GatewayResult(ChargeOutcome outcome, String reference)`, `record RegisteredCard(String customerId, String paymentMethodId)`
- `PaymentGateway` methods: `registerCard(userId, customerId, paymentMethodId)`, `charge(customerId, paymentMethodId, amount, key)`, `status(customerId, paymentMethodId, amount, key)`, `refund(chargeReference, paymentMethodId, amount, key)`, `statusRefund(chargeReference, paymentMethodId, amount, key)`, each operation returning `GatewayResult` except registration.
- `ChargeStep(paymentId, customerId, cardToken, chargeReference, amount, idempotencyKey, kind, send)`.

- [ ] **Step 1:** Write/adjust failing unit tests for `SimulatedPaymentGateway`/`RetryingPaymentGateway` to the new `GatewayResult`/registration signatures and run `mvn -q -Dtest=SimulatedPaymentGatewayTest,RetryingPaymentGatewayTest test` (expected compile/test failure).
- [ ] **Step 2:** Add migration V30 (`payments.gateway_reference`, `payment_cards.customer_id`), entity fields, repository queries for latest authorised charge by fine/plan, and update `PaymentAttempts`/`PaymentService` to save references and pass customer/reference in `ChargeStep`.
- [ ] **Step 3:** Update `SimulatedPaymentGateway` to implement the port; make `RetryingPaymentGateway` wrap the `PaymentGateway` interface and configure via `PaymentsConfig`; update `RecordingPaymentGateway`.
- [ ] **Step 4:** Run the payment unit tests and `mvn -q test`; fix all compile/call-site changes.
- [ ] **Step 5:** Commit `SCRUM-??? stripe: add gateway references for stripe adapter` (branch prefix to be renamed once Jira key is known).

### Task 2: Add the Stripe payment adapter with WireMock tests

**Files:**
- Modify: `pom.xml` (add `com.stripe:stripe-java:34.2.0`)
- Create: `src/main/java/pt/ua/tqs/omnicampus/payments/application/StripeSettings.java`
- Create: `src/main/java/pt/ua/tqs/omnicampus/payments/infrastructure/StripePaymentGateway.java`
- Modify: `src/main/java/pt/ua/tqs/omnicampus/payments/application/PaymentsConfig.java`, `src/main/resources/application.yml`
- Test: `src/test/java/pt/ua/tqs/omnicampus/unit/StripePaymentGatewayTest.java` (WireMock)

**Interfaces:**
- Consumes Task 1 `PaymentGateway`/`GatewayResult`/`RegisteredCard`.
- `StripePaymentGateway(StripeSettings settings)` implements `PaymentGateway`; `StripeSettings(String secretKey, String publishableKey, String apiBase)` bound from `app.payments.stripe.*`.

- [ ] **Step 1:** Add a WireMock failing test `StripePaymentGatewayTest`: charge sends `POST /v1/payment_intents` with `Idempotency-Key`, `amount=11000`, `currency=eur`, `customer=cus_1`, `payment_method=pm_1`, `confirm=true`; success returns `pi_1`; card_declined returns DECLINED; refund sends `POST /v1/refunds` with `payment_intent=pi_1` and returns `re_1`; `registerCard` creates/attaches a customer and returns its id; timeout/connection error is mapped to `PaymentGatewayException`/timeout. Run `mvn -q -Dtest=StripePaymentGatewayTest test` and see it fail.
- [ ] **Step 2:** Implement `StripePaymentGateway` with `StripeClient` and `RequestOptions` idempotency keys; map PaymentIntent/Refund statuses and Stripe exceptions; never log keys/card data. Reissue the same idempotent create for `status`/`statusRefund` reconciliation.
- [ ] **Step 3:** Configure provider selection (`app.payments.provider`, default `simulated`; `stripe` builds `StripePaymentGateway`, fails fast with a clear configuration error if `STRIPE_SECRET_KEY` is blank).
- [ ] **Step 4:** Run `mvn -q -Dtest=StripePaymentGatewayTest,RetryingPaymentGatewayTest test` and fix until green.
- [ ] **Step 5:** Commit.

### Task 3: Wire Stripe into demo/deployment configuration

**Files:**
- Modify: `src/main/resources/application.yml`, `docker-compose.prod.yml`, `.github/workflows/ci.yml`, `Dockerfile`, `src/main/java/pt/ua/tqs/omnicampus/config/DemoActivitySeeder.java`, `src/main/java/pt/ua/tqs/omnicampus/payments/application/PaymentService.java` (if needed for demo card)
- Test: `DemoActivitySeederTest`/unit config tests if touched

- [ ] **Step 1:** Add failing test/checks for provider configuration and demo card registration through the port.
- [ ] **Step 2:** Pass `STRIPE_SECRET_KEY` to app runtime in prod compose/deploy, set `PAYMENTS_PROVIDER=stripe`, pass `STRIPE_PUBLISHABLE_KEY` as a build arg/repository variable; make demo seeder register a Stripe test card when Stripe provider is active.
- [ ] **Step 3:** Verify `mvn -q -Dtest=DemoActivitySeederTest test`.
- [ ] **Step 4:** Commit.

### Task 4: Frontend Stripe card box and card registration/pay flows

**Files:**
- Modify: `frontend/package.json`, `frontend/package-lock.json`
- Create: `frontend/src/PaymentCardForm.tsx`, `frontend/src/PaymentCardForm.test.tsx`
- Modify: `frontend/src/PlanPage.tsx`, `frontend/src/PlanPage.test.tsx`, `frontend/src/ActivityPage.tsx`, `frontend/src/ActivityPage.test.tsx`, styles as needed
- Test: Vitest frontend suite

**Interfaces:**
- `PaymentCardForm` props: `{ publishableKey?: string; submitLabel: string; busyLabel?: string; onCard: (cardToken: string) => Promise<void> }`; renders Stripe `CardElement` + accessible submit when key exists, otherwise token input fallback.
- Plans page: save-card panel calls `PUT /api/me/payment-card`; Pay button opens modal with summary + `PaymentCardForm`, saves card then calls `POST /api/plans/{id}/payment`.
- Activity page: fine payment when no card uses `PaymentCardForm` and saves card then pays the fine.

- [ ] **Step 1:** Install `@stripe/stripe-js@10.5.0` and `@stripe/react-stripe-js@8.0.0`; add failing tests for `PaymentCardForm` (Stripe path with mocked hooks, fallback path), PlanPage save/pay modal, ActivityPage fine card box.
- [ ] **Step 2:** Implement `PaymentCardForm` with Stripe Elements (`CardElement`, `useStripe`, `useElements`, `createPaymentMethod`) and accessible error/status messages; keep fallback token form when no key.
- [ ] **Step 3:** Update PlanPage and ActivityPage flows and existing tests; ensure Pay modal shows price+deposit, disabled state, cancellation and error handling.
- [ ] **Step 4:** Run `cd frontend && npm test && npm run lint && npm run build`; fix until green.
- [ ] **Step 5:** Commit.

### Task 5: Docs, deployment notes and verification

**Files:**
- Modify: `README.md`, `docs/deployment.md`, `docs/QAManual.md`, `docs/productSPECS.md`, `docs/architecture/architecture-proposal.md`, `docker-compose.prod.yml`/CI docs if not done

- [ ] **Step 1:** Document Stripe test keys setup (dashboard link, test cards, secrets/variables), deployed provider, and update payment descriptions to match the implemented adapter/card box.
- [ ] **Step 2:** Run backend unit tests and frontend tests/build; run targeted integration/BDD tests if Docker is available (`mvn -B verify -Pquality` if feasible). Confirm no secrets appear in diffs.
- [ ] **Step 3:** Commit docs and report the branch/PR state.

## Verification

- `cd frontend && npm test && npm run lint && npm run build`
- `mvn -q -Dtest=StripePaymentGatewayTest,PaymentServiceTest,PaymentAttemptsTest,RetryingPaymentGatewayTest,SimulatedPaymentGatewayTest test`
- `mvn -q test` (or `mvn -B verify -Pquality` with Docker)
- `git diff --check`; confirm keys only in env/examples.
