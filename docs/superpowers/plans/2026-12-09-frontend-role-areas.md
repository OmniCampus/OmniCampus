# Frontend Role Areas Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Give every role a way to act from the browser: end users reserve, ride, plan, wait, pay and declare priority; operators manage fleet and tickets; technicians close tickets; the client manager reviews claims and edits the rules of use.

**Architecture:** Add pages to the existing flat Vite/React SPA (`frontend/src/`), all reusing the `api()` wrapper. One `Layout` component provides the header, theme switch, logout and role-aware navigation. Each page is a plain component with `useState`/`useEffect`, following the patterns already in `MapPage.tsx`, `ActivityPage.tsx` and `TerminalDetails.tsx`. The visual system is the chosen Salt Line design (`docs/designs/round-2/salt-line.html`): CSS custom-property tokens, light/dark themes, self-hosted Hanken Grotesk (or a documented fallback). No new npm dependency, no backend changes beyond the `SpaController` deep-link list.

**Tech Stack:** React 18, TypeScript strict, React Router 7, Vitest + @testing-library/react (jsdom), Spring's `api()` problem-details wrapper.

**Spec:** [docs/productSPECS.md](../../productSPECS.md) §4.1 D7 (one web app, role-based areas), §4.2 (web UI, accessibility, mobile) and the Jira stories cited per task. This plan closes the gap between those stories and the UI; it does not change the backend contract.

**Design:** **Salt Line** is the chosen direction: `docs/designs/round-2/salt-line.html`, with the logo palette (`#071A36` navy, `#00CD83` green) and a persisted Light/Dark switch. It applies to every page, and it replaces the earlier "no styling system" exclusion.

## Global Constraints

- React 18 + TypeScript strict; `npm run lint` (`tsc --noEmit`) and `npm run build` must pass after every task.
- No new npm dependency. Existing stack only (react-router-dom, leaflet, vitest, testing-library).
- Every call goes through `api<T>()` from `frontend/src/api.ts`; never `fetch` directly. 401 handling and Problem Details are already there.
- Components are function components with hooks. Use the Salt Line tokens and components, not the old inline `fontFamily: 'sans-serif'` styling shown in earlier snippets; those snippets are functional guidance.
- The font is self-hosted (Hanken Grotesk, SIL OFL) or a documented system fallback. No Google Fonts CDN in production. No new npm dependency.
- Accessibility (productSPECS 4.2): every input has a visible `<label>`; every interactive element is a `<button>`/`<a>`/form control; state is never colour-only; tables use `<caption>` or `aria-labelledby`; result messages use `role="status"` (success) or `role="alert"` (error).
- Time is displayed with `toLocaleString('en-GB', { dateStyle: 'medium', timeStyle: 'short', timeZone: 'Europe/Lisbon' })`, as `ActivityPage` does. `datetime-local` values are converted with `new Date(value).toISOString()` before sending.
- Money is displayed as `<amount>.toFixed(2) + ' EUR'`, as `ActivityPage` does.
- Mobile (productSPECS 4.2: end-user and technician screens work on a phone): no fixed widths; wrap every table in a container with `overflowX: 'auto'` so it scrolls instead of breaking the layout.
- Tests: one `*.test.tsx` per page next to it, using the existing pattern — `vi.hoisted` + `vi.mock('./api', ...)` declaring every export the page uses, `MemoryRouter`, `beforeEach` reset, `afterEach(cleanup)`. Task 5 shows the full setup; later snippets only add fixtures and override the mocked session role.
- Commits: a failing test first (`SCRUM-<story-key> test: <behaviour>`), then the implementation (`SCRUM-<story-key> <behaviour>`), per AGENTS.md. Branch mapping: SCRUM-687 → `SCRUM-687-frontend-salt-line-shell` (Task 1); SCRUM-688 → `SCRUM-688-frontend-end-user` (Tasks 2–8); SCRUM-689 → `SCRUM-689-frontend-operator-technician` (Tasks 9–11); SCRUM-690 → `SCRUM-690-frontend-client-manager` (Tasks 12–13). Each branch starts from an up-to-date `main`.
- Test cycle for every task: the "verify it fails" step runs `cd frontend && npm test -- <that task's test file>` and expects a FAIL that names the missing page, button or request; the "run the tests" step runs the same file plus `npm run lint` and expects PASS with no type errors.
- Jira items are created: **SCRUM-686** (epic, "Salt Line web UI and design system"), **SCRUM-687** ("Salt Line design system and app shell", Task 1), **SCRUM-688** ("End-user flows in the Salt Line UI", Tasks 2–8), **SCRUM-689** ("Operator and technician web UI in Salt Line", Tasks 9–11), **SCRUM-690** ("Client manager web UI in Salt Line", Tasks 12–13). SCRUM-687 blocks 688–690. Use each story's key in its branch and commits. Closing each follows the normal DoD; the Cucumber/REST scenarios already exist.
- Out of scope, do not build: admin area (blocked on SCRUM-69's user API), assigning a ticket to a technician (needs the user list from SCRUM-69), contesting a fine (no endpoint despite SCRUM-63 being Done), KPI/telemetry/fleet dashboards (backend stories still To Do, so `GET /api/operator/not-charging-docks`, `/telemetry` and `/late-returns` wait for SCRUM-73/79), a second styling system, Playwright. The Salt Line design system (SCRUM-687) is the only styling system.

## Review Focus

- **Timezone:** a `datetime-local` value is local wall time; sending it without `toISOString()` books the wrong hour and the server rejects or mis-times the reservation.
- **Double submit:** paying a plan or a fine twice must not be possible from the UI; disable the button while the request is in flight and refetch after it, even though the server is idempotent.
- **Server messages:** rule failures (`unpaid fines`, `maximum duration exceeded`, `no free dock`, charge declined) must be shown verbatim from Problem Details, not replaced by a generic message.
- **Wrong role / expired session:** a 403 must read as "not allowed", not spin forever; a 401 already redirects to login — forms must not keep a dead spinner.
- **Empty data:** no terminals, no available bike, no plan, no fine, no claims, no rules must each say so explicitly instead of rendering an empty table or an endless "Loading…".

---

### Task 1: Layout, role-aware home, routes, deep links

**Design system (SCRUM-687):** apply the Salt Line tokens, both themes, the Light/Dark switch and the shell from `docs/designs/round-2/salt-line.html`. The inline-style snippets in this task are functional guidance; the final components use the Salt Line system.

**Files:**
- Create: `frontend/src/Layout.tsx`
- Create: `frontend/src/Layout.test.tsx`
- Modify: `frontend/src/main.tsx`
- Modify: `frontend/src/HomePage.tsx`
- Modify: `frontend/src/MapPage.tsx`, `frontend/src/ActivityPage.tsx`, `frontend/src/TerminalDetails.tsx` (wrap content in `Layout`)
- Modify: `src/main/java/pt/ua/tqs/omnicampus/controller/SpaController.java`

**Interfaces:**
- Produces: `export default function Layout({ title, children }: { title: string; children: ReactNode })` — header with a link to the role's home, the signed-in email, a **Log out** button, then `<main>`.
- Produces: `HomePage` renders one `<Link>` per area page for the session's role (see step 3).

- [ ] **Step 1: Write the failing test**

`frontend/src/Layout.test.tsx`:

```tsx
import { cleanup, fireEvent, render, screen } from '@testing-library/react'
import '@testing-library/jest-dom/vitest'
import { MemoryRouter } from 'react-router-dom'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import Layout from './Layout'

const mocks = vi.hoisted(() => ({ getSession: vi.fn(), logout: vi.fn() }))
vi.mock('./api', () => ({ getSession: mocks.getSession, logout: mocks.logout }))

beforeEach(() => {
  mocks.getSession.mockReset()
  mocks.logout.mockReset()
})
afterEach(cleanup)

it('shows the signed-in email and logs out', () => {
  mocks.getSession.mockReturnValue({ token: 't', email: 'op@uvs.example', role: 'OPERATOR' })
  render(<MemoryRouter><Layout title="Fleet"><p>content</p></Layout></MemoryRouter>)
  expect(screen.getByText(/op@uvs.example/i)).toBeInTheDocument()
  fireEvent.click(screen.getByRole('button', { name: /log out/i }))
  expect(mocks.logout).toHaveBeenCalled()
})
```

- [ ] **Step 2: Run it and verify it fails**

Run: `cd frontend && npm test -- src/Layout.test.tsx`
Expected: FAIL — cannot resolve `./Layout`.

- [ ] **Step 3: Implement `Layout` and the role home**

`Layout` calls `getSession()`; an absent session renders `<Navigate to="/login" replace />`. Header: `<Link to={homePath(session.role)}>OmniCampus</Link>`, the email, and a button calling `logout()` then `navigate('/login', { replace: true })`. `HomePage` ends with these links for the signed-in role — add each link in the task that creates its page, so the app never links to a missing route:

| role | links |
|---|---|
| OPERATOR | `/operator/fleet`, `/operator/tickets`, `/map` |
| TECHNICIAN | `/technician/work-list`, `/map` |
| CLIENT_MANAGER | `/client/claims`, `/client/rules` |
| ADMIN | `/map` |
| END_USER | never reached (`homePath` sends them to `/activity`) |

- [ ] **Step 4: Wire the routes and deep links**

`main.tsx` keeps the existing routes and adds (one per later task, can be added now as the pages land): `/plans`, `/profile`, `/operator/fleet`, `/operator/tickets`, `/technician/work-list`, `/client/claims`, `/client/rules`. Wrap `MapPage`, `ActivityPage` and `TerminalDetails` content in `Layout` and delete their duplicated `<main>`/logout blocks.

`SpaController` gets the same paths so a refresh does not 404:

```java
@GetMapping({"/login", "/register", "/map", "/activity", "/plans", "/profile", "/terminals/*", "/home/*",
    "/operator/*", "/technician/*", "/client/*"})
```

- [ ] **Step 5: Run the tests**

Run: `cd frontend && npm test -- src/Layout.test.tsx src/MapPage.test.tsx src/ActivityPage.test.tsx src/TerminalDetails.test.tsx && npm run lint`
Expected: PASS and no type errors.

- [ ] **Step 6: Commit**

```bash
git add frontend/src src/main/java/pt/ua/tqs/omnicampus/controller/SpaController.java
git commit -m "SCRUM-687 give each role the Salt Line layout and a home"
```

---

### Task 2: Reserve a bike from the terminal page

**Files:**
- Modify: `frontend/src/TerminalDetails.tsx`
- Modify: `frontend/src/TerminalDetails.test.tsx`

**Interfaces:**
- Consumes: `POST /api/reservations` → body `{ bikeId: string, start: string, end: string }` (ISO instants), returns `{ id, bikeId, frameNumber, terminalId, start, end, status }`; failures arrive as `Error` with the server `detail`.
- Produces: nothing other tasks import.

- [ ] **Step 1: Write the failing tests**

In `TerminalDetails.test.tsx`:

```tsx
it('reserves an available bike for the chosen period', async () => {
  mocks.api.mockImplementation((path: string) =>
    path === '/api/terminals/lib' ? Promise.resolve(LIBRARY) : Promise.resolve({ id: 'r1', status: 'CONFIRMED' }))
  renderDetails()
  fireEvent.click(await screen.findByRole('button', { name: /reserve uvs-0001/i }))
  fireEvent.change(screen.getByLabelText(/start/i), { target: { value: '2026-12-09T14:00' } })
  fireEvent.change(screen.getByLabelText(/end/i), { target: { value: '2026-12-09T15:30' } })
  fireEvent.click(screen.getByRole('button', { name: /confirm/i }))
  await waitFor(() => expect(mocks.api).toHaveBeenCalledWith('/api/reservations', {
    method: 'POST',
    body: JSON.stringify({ bikeId: 'b1', start: new Date('2026-12-09T14:00').toISOString(), end: new Date('2026-12-09T15:30').toISOString() }),
  }))
  expect(await screen.findByRole('status')).toHaveTextContent(/reservation confirmed/i)
})

it('shows the server message when the reservation is rejected', async () => {
  mocks.api.mockImplementation((path: string) =>
    path === '/api/terminals/lib' ? Promise.resolve(LIBRARY) : Promise.reject(new Error('maximum duration exceeded')))
  renderDetails()
  fireEvent.click(await screen.findByRole('button', { name: /reserve uvs-0001/i }))
  fireEvent.click(screen.getByRole('button', { name: /confirm/i }))
  expect(await screen.findByRole('alert')).toHaveTextContent('maximum duration exceeded')
})
```

- [ ] **Step 2: Run them and verify they fail**

Run: `cd frontend && npm test -- src/TerminalDetails.test.tsx`
Expected: FAIL — no Reserve button.

- [ ] **Step 3: Implement the reserve form**

Only for `bike.offer === 'AVAILABLE'`, add a `<button>Reserve {bike.frameNumber}</button>` in the row. It opens an inline `<form>` under the table (one form at a time, `reserving: string | null`) with two `datetime-local` inputs labelled **Start** and **End**, defaulting to the next 5 minutes and +2 h, and a **Confirm** button. Submit sends the ISO values above. Success replaces the form with `<p role="status">Reservation confirmed…</p>` and a `<Link to="/activity">` to the dashboard; failure keeps the form and sets `<p role="alert">`.

- [ ] **Step 4: Run the tests**

Run: `cd frontend && npm test -- src/TerminalDetails.test.tsx && npm run lint`
Expected: PASS.

- [ ] **Step 5: Commit**

```bash
git add frontend/src/TerminalDetails.tsx frontend/src/TerminalDetails.test.tsx
git commit -m "SCRUM-688 reserve a bike from the terminal page"
```

---

### Task 3: Cancel my reservation from the dashboard

**Files:**
- Modify: `frontend/src/ActivityPage.tsx`
- Modify: `frontend/src/ActivityPage.test.tsx`

**Interfaces:**
- Consumes: `POST /api/reservations/{id}/cancel` (no body) → updated reservation; `Activity.current` already carries `{ kind, id, bikeId }`.
- Produces: a `load()` callback other end-user actions reuse.

- [ ] **Step 1: Write the failing test**

```tsx
it('cancels the current reservation and reloads the dashboard', async () => {
  mocks.api.mockResolvedValue(activity({ current: { ...RIDE, kind: 'RESERVATION' } }))
  renderPage()
  fireEvent.click(await screen.findByRole('button', { name: /cancel reservation/i }))
  await waitFor(() => expect(mocks.api).toHaveBeenCalledWith('/api/reservations/r-1/cancel', { method: 'POST' }))
  await waitFor(() => expect(mocks.api.mock.calls.filter(([p]) => p === '/api/me/activity')).toHaveLength(2))
})
```

- [ ] **Step 2: Run it and verify it fails**
- [ ] **Step 3: Implement**

Extract the fetch into a `load` function wrapped in `useCallback` so both the polling effect and the buttons can call it. On click, disable the button while pending, call the endpoint, then `load()`; on error set the page alert.

- [ ] **Step 4: Run the tests** — `cd frontend && npm test -- src/ActivityPage.test.tsx && npm run lint`
- [ ] **Step 5: Commit** — `SCRUM-688 cancel a reservation from the dashboard`

---

### Task 4: Start the ride and end it at a terminal

**Files:**
- Modify: `frontend/src/ActivityPage.tsx`
- Modify: `frontend/src/ActivityPage.test.tsx`

**Interfaces:**
- Consumes: `POST /api/rides` → body `{ bikeId }`; `PATCH /api/rides/{id}` → body `{ terminalId }`; `GET /api/terminals` for the destination list.
- Consumes: `Activity.current.kind` is `'RESERVATION'` or `'RIDE'`, with `id` and `bikeId`.

- [ ] **Step 1: Write the failing tests**

```tsx
it('starts the ride of the current reservation', async () => {
  mocks.api.mockResolvedValue(activity({ current: { ...RIDE, kind: 'RESERVATION' } }))
  renderPage()
  fireEvent.click(await screen.findByRole('button', { name: /start ride/i }))
  await waitFor(() => expect(mocks.api).toHaveBeenCalledWith('/api/rides', { method: 'POST', body: JSON.stringify({ bikeId: 'b-1' }) }))
})

it('ends the ride at the chosen terminal', async () => {
  mocks.api.mockImplementation((path: string) => path === '/api/terminals'
    ? Promise.resolve([{ id: 'lib', name: 'Library', active: true }]) : Promise.resolve(activity()))
  renderPage()
  await screen.findByRole('option', { name: 'Library' })
  fireEvent.change(screen.getByLabelText(/dock at/i), { target: { value: 'lib' } })
  fireEvent.click(screen.getByRole('button', { name: /end ride/i }))
  await waitFor(() => expect(mocks.api).toHaveBeenCalledWith('/api/rides/r-1', { method: 'PATCH', body: JSON.stringify({ terminalId: 'lib' }) }))
})
```

- [ ] **Step 2: Run them and verify they fail**
- [ ] **Step 3: Implement**

Reservation block: **Cancel reservation** and **Start ride**. Ride block: a `<select>` labelled **Dock at** populated from `GET /api/terminals` (active only) and an **End ride** button. Both reload the dashboard on success. Disable while in flight. Fetch the terminal list only when the current use is a `RIDE` (the reservation block needs no terminals), and show its failure in the page alert, not as an empty select.

- [ ] **Step 4: Run the tests** — `cd frontend && npm test -- src/ActivityPage.test.tsx && npm run lint`
- [ ] **Step 5: Commit** — `SCRUM-688 start and end a ride from the dashboard`

---

### Task 5: Subscribe to a plan or join the waiting list

**Files:**
- Create: `frontend/src/PlanPage.tsx`
- Create: `frontend/src/PlanPage.test.tsx`
- Modify: `frontend/src/main.tsx` (route `/plans`)

**Interfaces:**
- Consumes: `POST /api/plans` → body `{ planType: 'MONTH' | 'SEMESTER' | 'YEAR', bikeType: 'E_BIKE' | 'CARGO_BIKE' | 'ADAPTED_BIKE' }` → `{ outcome: 'PENDING_PAYMENT' | 'WAITING', plan: Plan | null, waitingRequest: Waiting | null }`.
- Consumes: `GET /api/plans` → `Plan[]` = `{ id, planType, bikeId, frameNumber, startDate, endDate, price, depositAmount, depositStatus, status }`; `GET /api/waiting-list-requests` → `{ id, planType, bikeType, status, requestedAt, priorityTier, position, offeredBikeId, offerExpiresAt }[]`.
- Produces: `PlanPage` renders the plan/waiting blocks that Task 6 extends.

- [ ] **Step 1: Write the failing tests**

```tsx
import { cleanup, fireEvent, render, screen } from '@testing-library/react'
import '@testing-library/jest-dom/vitest'
import { MemoryRouter } from 'react-router-dom'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import PlanPage from './PlanPage'

const mocks = vi.hoisted(() => ({ api: vi.fn(), getSession: vi.fn() }))
vi.mock('./api', () => ({ api: mocks.api, getSession: mocks.getSession }))

const PENDING_PLAN = {
  id: 'p-1', planType: 'SEMESTER', bikeId: 'b-1', frameNumber: 'UVS-0001', startDate: '2026-12-09',
  endDate: '2027-02-05', price: 60.0, depositAmount: 50.0, depositStatus: 'HELD', status: 'PENDING_PAYMENT',
}
const WAITING = {
  id: 'w-1', planType: 'MONTH', bikeType: 'CARGO_BIKE', status: 'WAITING', requestedAt: '2026-12-09T10:00:00Z',
  priorityTier: 1, position: 3, offeredBikeId: null, offerExpiresAt: null,
}

function renderPage() {
  return render(<MemoryRouter><PlanPage /></MemoryRouter>)
}

beforeEach(() => {
  mocks.api.mockReset()
  mocks.getSession.mockReturnValue({ token: 't', email: 'rider@uvs.example', role: 'END_USER' })
})
afterEach(cleanup)

it('shows the price and deposit of a plan that is pending payment', async () => {
  mocks.api.mockImplementation((path: string, init?: RequestInit) =>
    path === '/api/plans' && init?.method === 'POST'
      ? Promise.resolve({ outcome: 'PENDING_PAYMENT', plan: PENDING_PLAN, waitingRequest: null })
      : path === '/api/plans' ? Promise.resolve([PENDING_PLAN]) : Promise.resolve([]))
  renderPage()
  fireEvent.click(screen.getByRole('button', { name: /subscribe/i }))
  expect(await screen.findByText(/60\.00 EUR/)).toBeInTheDocument()
  expect(screen.getByText(/50\.00 EUR/)).toBeInTheDocument()
})

it('shows my position when the request went to the waiting list', async () => {
  mocks.api.mockImplementation((path: string, init?: RequestInit) =>
    path === '/api/plans' && init?.method === 'POST'
      ? Promise.resolve({ outcome: 'WAITING', plan: null, waitingRequest: WAITING })
      : Promise.resolve([]))
  renderPage()
  fireEvent.click(screen.getByRole('button', { name: /subscribe/i }))
  expect(await screen.findByText(/position 3/i)).toBeInTheDocument()
})
```

- [ ] **Step 2: Run them and verify they fail**

Run: `cd frontend && npm test -- src/PlanPage.test.tsx`
Expected: FAIL — cannot resolve `./PlanPage`.
- [ ] **Step 3: Implement**

Form with two selects labelled **Plan** and **Bike type** and a **Subscribe** button. Below: **My plans** (table or definition list with type, bike, dates, price, deposit, status) and **My waiting lists** (type, bike type, status, position, tier). `PENDING_PAYMENT` plans and `OFFERED` requests are the anchor points Task 6 fills. Empty lists say "You have no plan." / "You are not on a waiting list."

- [ ] **Step 4: Run the tests** — `cd frontend && npm test -- src/PlanPage.test.tsx && npm run lint`
- [ ] **Step 5: Commit** — `SCRUM-688 subscribe to a plan or join the waiting list`

---

### Task 6: Pay the plan, close it, answer an offer

**Files:**
- Modify: `frontend/src/PlanPage.tsx`
- Modify: `frontend/src/PlanPage.test.tsx`

**Interfaces:**
- Consumes: `POST /api/plans/{id}/payment` (no body) → `Plan`; `POST /api/plans/{id}/close` (no body) → `Plan`; `POST /api/offers/{id}/accept` → `Plan`; `POST /api/offers/{id}/decline` → 204. The offer id **is** the waiting request id.

- [ ] **Step 1: Write the failing tests**

```tsx
it('pays a pending plan and shows it active', async () => {
  mocks.api.mockImplementation((path: string) => path === '/api/plans/p-1/payment'
    ? Promise.resolve({ ...PENDING_PLAN, status: 'ACTIVE' })
    : path === '/api/plans' ? Promise.resolve([PENDING_PLAN]) : Promise.resolve([]))
  renderPage()
  fireEvent.click(await screen.findByRole('button', { name: /pay .*60\.00/i }))
  await waitFor(() => expect(mocks.api).toHaveBeenCalledWith('/api/plans/p-1/payment', { method: 'POST' }))
  expect(await screen.findByText(/active/i)).toBeInTheDocument()
})

it('accepts an offer before its deadline', async () => {
  mocks.api.mockImplementation((path: string) => path === '/api/offers/w-1/accept'
    ? Promise.resolve({ ...PENDING_PLAN, status: 'ACTIVE' }) : Promise.resolve([]))
  // waiting list returns w-1 with status OFFERED
  fireEvent.click(await screen.findByRole('button', { name: /accept/i }))
  await waitFor(() => expect(mocks.api).toHaveBeenCalledWith('/api/offers/w-1/accept', { method: 'POST' }))
})

it('keeps the pay button disabled while the charge is in flight', async () => {
  let resolvePayment: (plan: unknown) => void = () => undefined
  mocks.api.mockImplementation((path: string) => path === '/api/plans/p-1/payment'
    ? new Promise((resolve) => { resolvePayment = resolve })
    : path === '/api/plans' ? Promise.resolve([PENDING_PLAN]) : Promise.resolve([]))
  renderPage()
  fireEvent.click(await screen.findByRole('button', { name: /pay .*60\.00/i }))
  expect(screen.getByRole('button', { name: /pay .*60\.00/i })).toBeDisabled()
  resolvePayment({ ...PENDING_PLAN, status: 'ACTIVE' })
  await waitFor(() => expect(mocks.api).toHaveBeenCalledWith('/api/plans/p-1/payment', { method: 'POST' }))
})
```

- [ ] **Step 2: Run them and verify they fail**

Run: `cd frontend && npm test -- src/PlanPage.test.tsx`
Expected: FAIL — no Pay/Accept button.
- [ ] **Step 3: Implement**

For a `PENDING_PAYMENT` plan: **Pay {price} EUR and {deposit} EUR deposit** button. For an `ACTIVE` plan whose `endDate` is before today: **Close and refund the deposit**. For an `OFFERED` waiting request: the deadline in campus time, **Accept** and **Decline**. Each button disables while in flight, reloads both lists on success, and shows the server message on failure (a declined card reads `charge declined`/gateway detail).

- [ ] **Step 4: Run the tests** — `cd frontend && npm test -- src/PlanPage.test.tsx && npm run lint`
- [ ] **Step 5: Commit** — `SCRUM-688 pay or close a plan and answer an offer`

---

### Task 7: Pay a fine and keep the card token

**Files:**
- Modify: `frontend/src/ActivityPage.tsx`
- Modify: `frontend/src/ActivityPage.test.tsx`

**Interfaces:**
- Consumes: `GET /api/fines/no-shows` → `{ noShowsInWindow: number, warned: boolean }`; `PUT /api/me/payment-card` → body `{ cardToken }` (a gateway token, never a card number); `POST /api/fines/{id}/payment` (no body) → fine; the dashboard's `money[]` carries `{ kind, id, amount, reason, status, at }`.

- [ ] **Step 1: Write the failing test**

```tsx
it('saves the card token and pays the fine', async () => {
  mocks.api.mockResolvedValue(activity())
  renderPage()
  fireEvent.click(await screen.findByRole('button', { name: /pay fine/i }))
  fireEvent.change(screen.getByLabelText(/card token/i), { target: { value: 'tok_visa' } })
  fireEvent.click(screen.getByRole('button', { name: /confirm payment/i }))
  await waitFor(() => expect(mocks.api).toHaveBeenCalledWith('/api/me/payment-card', { method: 'PUT', body: JSON.stringify({ cardToken: 'tok_visa' }) }))
  await waitFor(() => expect(mocks.api).toHaveBeenCalledWith('/api/fines/f-1/payment', { method: 'POST' }))
})

it('shows the gateway message when the charge is declined', async () => {
  // payment rejects with new Error('charge declined'); assert role="alert" text
})
```

- [ ] **Step 2: Run them and verify they fail**
- [ ] **Step 3: Implement**

In the fines table, an `UNPAID` fine gets **Pay fine**; it opens a card-token input labelled **Payment card token** (not a card number) and **Confirm payment**, which does the PUT then the POST, then reloads. Add a line above the table from `/api/fines/no-shows`: "{n} no-shows in the fine window — you have been warned." when `warned`. Errors go to `role="alert"`.

- [ ] **Step 4: Run the tests** — `cd frontend && npm test -- src/ActivityPage.test.tsx && npm run lint`
- [ ] **Step 5: Commit** — `SCRUM-688 pay a fine from the dashboard`

---

### Task 8: My profile and priority claim

**Files:**
- Create: `frontend/src/ProfilePage.tsx`
- Create: `frontend/src/ProfilePage.test.tsx`
- Modify: `frontend/src/main.tsx` (route `/profile`), `frontend/src/ActivityPage.tsx` (add `<Link to="/profile">My profile</Link>`)

**Interfaces:**
- Consumes: `GET /api/me` → `{ id, email, fullName, role, group, tier, claims[] }` with `claims[] = { id, userId, criterion, status, declaredAt, decidedAt, decisionReason }`; `POST /api/me/priority-claims` → body `{ criterion: 'REDUCED_MOBILITY' | 'SOCIAL_SUPPORT_GRANT' | 'DISTANCE_OVER_3_KM' }`.

- [ ] **Step 1: Write the failing tests**

```tsx
it('shows my tier and my claims with their decision', async () => {
  mocks.api.mockResolvedValue({ ...PROFILE, tier: 1, claims: [REJECTED_CLAIM] })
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
    method: 'POST', body: JSON.stringify({ criterion: 'SOCIAL_SUPPORT_GRANT' }) }))
})
```

- [ ] **Step 2: Run them and verify they fail**
- [ ] **Step 3: Implement**

Name, email, group, tier and a claims table (criterion, status, declared, decision reason). Claim form: criterion select and **Declare**; reload after success. A claim already PENDING hides the form with a note saying it is under review.

- [ ] **Step 4: Run the tests** — `cd frontend && npm test -- src/ProfilePage.test.tsx && npm run lint`
- [ ] **Step 5: Commit** — `SCRUM-688 show my profile and declare a priority criterion`

---

### Task 9: Operator fleet page

**Files:**
- Create: `frontend/src/OperatorFleetPage.tsx`
- Create: `frontend/src/OperatorFleetPage.test.tsx`
- Modify: `frontend/src/main.tsx` (route `/operator/fleet`)

**Interfaces:**
- Consumes: `GET /api/terminals` → `{ id, name, freeDocks, availableBikes, latitude, longitude, availability, active }[]`; `POST /api/terminals` → body `{ name, docks, latitude, longitude }`; `PATCH /api/terminals/{id}/deactivate`; `GET /api/terminals/{id}` → `{ id, name, docks, freeDocks, bikes: { id, frameNumber, type, batteryPct, offer }[] }`; `POST /api/bikes` → body `{ frameNumber, type, usage, terminalId }`; `PATCH /api/bikes/{id}/activate|deactivate|retire`.

- [ ] **Step 1: Write the failing tests**

```tsx
it('registers a terminal and reloads the list', async () => {
  mocks.api.mockResolvedValue([])
  renderPage()
  fireEvent.change(screen.getByLabelText(/name/i), { target: { value: 'Library' } })
  fireEvent.change(screen.getByLabelText(/docks/i), { target: { value: '12' } })
  fireEvent.change(screen.getByLabelText(/latitude/i), { target: { value: '40.6303' } })
  fireEvent.change(screen.getByLabelText(/longitude/i), { target: { value: '-8.6575' } })
  fireEvent.click(screen.getByRole('button', { name: /register terminal/i }))
  await waitFor(() => expect(mocks.api).toHaveBeenCalledWith('/api/terminals', { method: 'POST',
    body: JSON.stringify({ name: 'Library', docks: 12, latitude: 40.6303, longitude: -8.6575 }) }))
})

it('registers a bike into the selected terminal', async () => {
  mocks.api.mockImplementation((path: string) => path === '/api/terminals'
    ? Promise.resolve([{ id: 'lib', name: 'Library', freeDocks: 12, availableBikes: 0, active: true }])
    : path === '/api/terminals/lib'
      ? Promise.resolve({ id: 'lib', name: 'Library', docks: 12, freeDocks: 12, bikes: [] })
      : Promise.resolve({ id: 'b-101', frameNumber: 'UVS-0101' }))
  renderPage()
  fireEvent.change(await screen.findByLabelText(/^terminal$/i), { target: { value: 'lib' } })
  fireEvent.change(screen.getByLabelText(/frame number/i), { target: { value: 'UVS-0101' } })
  fireEvent.change(screen.getByLabelText(/^type$/i), { target: { value: 'E_BIKE' } })
  fireEvent.click(screen.getByRole('button', { name: /register bike/i }))
  await waitFor(() => expect(mocks.api).toHaveBeenCalledWith('/api/bikes', { method: 'POST',
    body: JSON.stringify({ frameNumber: 'UVS-0101', type: 'E_BIKE', usage: 'SHORT', terminalId: 'lib' }) }))
})
```

- [ ] **Step 2: Run them and verify they fail**
- [ ] **Step 3: Implement**

Three blocks: **Register a terminal** (name, docks, latitude, longitude); **Terminals** (table with name, free docks, active state, a **Deactivate** button only when active and the server accepts it); **Bikes at {terminal}** (terminal select loading `GET /api/terminals/{id}`, register-bike form with frame number, type select, usage select and the selected terminal, and one lifecycle button per bike: **Deactivate** / **Activate** / **Retire**). Reload after every mutation; show the server detail on rejection (deactivating a terminal that holds bikes).

- [ ] **Step 4: Run the tests** — `cd frontend && npm test -- src/OperatorFleetPage.test.tsx && npm run lint`
- [ ] **Step 5: Commit** — `SCRUM-689 register terminals and bikes from the operator area`

---

### Task 10: Operator opens a maintenance ticket

**Files:**
- Create: `frontend/src/OperatorTicketsPage.tsx`
- Create: `frontend/src/OperatorTicketsPage.test.tsx`
- Modify: `frontend/src/main.tsx` (route `/operator/tickets`)

**Interfaces:**
- Consumes: `POST /api/tickets` → body `{ bikeId, severity: 'HIGH' | 'NORMAL', description }` → ticket `{ id, bikeId, severity, status, deadline, assignedTechnicianId, resolution }`; `GET /api/tickets?bikeId={id}` → ticket list.

- [ ] **Step 1: Write the failing test**

```tsx
it('opens a ticket for a bike', async () => {
  mocks.api.mockResolvedValue([])
  renderPage()
  fireEvent.change(screen.getByLabelText(/bike id/i), { target: { value: 'b-1' } })
  fireEvent.change(screen.getByLabelText(/severity/i), { target: { value: 'HIGH' } })
  fireEvent.change(screen.getByLabelText(/description/i), { target: { value: 'brake rubbing' } })
  fireEvent.click(screen.getByRole('button', { name: /open ticket/i }))
  await waitFor(() => expect(mocks.api).toHaveBeenCalledWith('/api/tickets', { method: 'POST',
    body: JSON.stringify({ bikeId: 'b-1', severity: 'HIGH', description: 'brake rubbing' }) }))
})
```

- [ ] **Step 2: Run it and verify it fails**
- [ ] **Step 3: Implement**

Form (bike id, severity, description) and a **Tickets of this bike** table loaded with `GET /api/tickets?bikeId=…` after opening (deadline, status, technician, resolution). No assign button: it needs a technician list that only SCRUM-69 provides.

- [ ] **Step 4: Run the tests** — `cd frontend && npm test -- src/OperatorTicketsPage.test.tsx && npm run lint`
- [ ] **Step 5: Commit** — `SCRUM-689 open a maintenance ticket from the operator area`

---

### Task 11: Technician work list and closing a ticket

**Files:**
- Create: `frontend/src/WorkListPage.tsx`
- Create: `frontend/src/WorkListPage.test.tsx`
- Modify: `frontend/src/main.tsx` (route `/technician/work-list`)

**Interfaces:**
- Consumes: `GET /api/tickets/work-list` → tickets nearest deadline first; `PATCH /api/tickets/{id}/close` → body `{ resolution }` (≤ 500 chars).

- [ ] **Step 1: Write the failing tests**

```tsx
it('closes an assigned ticket with what was done', async () => {
  mocks.api.mockResolvedValue([OPEN_TICKET])
  renderPage()
  fireEvent.click(await screen.findByRole('button', { name: /close ticket/i }))
  fireEvent.change(screen.getByLabelText(/resolution/i), { target: { value: 'replaced the brake pad' } })
  fireEvent.click(screen.getByRole('button', { name: /confirm close/i }))
  await waitFor(() => expect(mocks.api).toHaveBeenCalledWith('/api/tickets/t-1/close', { method: 'PATCH',
    body: JSON.stringify({ resolution: 'replaced the brake pad' }) }))
  await waitFor(() => expect(mocks.api.mock.calls.filter(([p]) => p === '/api/tickets/work-list')).toHaveLength(2))
})

it('says so when there is no assigned ticket', async () => {
  mocks.api.mockResolvedValue([])
  expect(await screen.findByText(/no ticket assigned/i)).toBeInTheDocument()
})
```

- [ ] **Step 2: Run them and verify they fail**
- [ ] **Step 3: Implement**

List each ticket (bike, severity, deadline in campus time, status) with a **Close ticket** form per ticket: resolution textarea, **Confirm close**. Disable while pending and reload on success.

- [ ] **Step 4: Run the tests** — `cd frontend && npm test -- src/WorkListPage.test.tsx && npm run lint`
- [ ] **Step 5: Commit** — `SCRUM-689 close a maintenance ticket from the work list`

---

### Task 12: Client manager edits the rules of use

**Files:**
- Create: `frontend/src/ClientRulesPage.tsx`
- Create: `frontend/src/ClientRulesPage.test.tsx`
- Modify: `frontend/src/main.tsx` (route `/client/rules`)

**Interfaces:**
- Consumes: `GET /api/rules` → `{ key, value }[]`; `PATCH /api/rules/{key}` → body `{ value }`; `GET /api/rules/history` → `{ rule, oldValue, newValue, changedBy, changedAt }[]`.

- [ ] **Step 1: Write the failing tests**

```tsx
it('saves a rule with its new value', async () => {
  mocks.api.mockImplementation((path: string) => path === '/api/rules'
    ? Promise.resolve([{ key: 'max-reservation-minutes', value: '120' }]) : Promise.resolve([]))
  renderPage()
  fireEvent.change(await screen.findByLabelText(/max-reservation-minutes/i), { target: { value: '90' } })
  fireEvent.click(screen.getByRole('button', { name: /save max-reservation-minutes/i }))
  await waitFor(() => expect(mocks.api).toHaveBeenCalledWith('/api/rules/max-reservation-minutes',
    { method: 'PATCH', body: JSON.stringify({ value: '90' }) }))
})

it('shows the server message when the value is invalid', async () => {
  mocks.api.mockImplementation((path: string) => path === '/api/rules'
    ? Promise.resolve([{ key: 'max-reservation-minutes', value: '120' }]) : Promise.resolve([]))
  renderPage()
  fireEvent.change(await screen.findByLabelText(/max-reservation-minutes/i), { target: { value: '-5' } })
  mocks.api.mockRejectedValueOnce(new Error('must be positive'))
  fireEvent.click(screen.getByRole('button', { name: /save max-reservation-minutes/i }))
  expect(await screen.findByRole('alert')).toHaveTextContent('must be positive')
})

it('shows a wrong role as not allowed instead of spinning', async () => {
  mocks.api.mockRejectedValue(new Error('Access Denied'))
  renderPage()
  expect(await screen.findByRole('alert')).toHaveTextContent(/access denied/i)
  expect(screen.queryByRole('status')).not.toBeInTheDocument()
})
```

- [ ] **Step 2: Run it and verify it fails**
- [ ] **Step 3: Implement**

One row per rule: label with the key slug, text input with its value, **Save {key}**. Below, **Change history** table (rule, old, new, by, when). The key slugs come from the server; nothing is hard-coded.

- [ ] **Step 4: Run the tests** — `cd frontend && npm test -- src/ClientRulesPage.test.tsx && npm run lint`
- [ ] **Step 5: Commit** — `SCRUM-690 edit the rules of use from the client area`

---

### Task 13: Client manager reviews priority claims

**Files:**
- Create: `frontend/src/ClientClaimsPage.tsx`
- Create: `frontend/src/ClientClaimsPage.test.tsx`
- Modify: `frontend/src/main.tsx` (route `/client/claims`)

**Interfaces:**
- Consumes: `GET /api/client/priority-claims?status=PENDING` → `{ id, claimantName, claimantEmail, criterion, status, declaredAt, decisionReason }[]`; `POST /api/client/priority-claims/{id}/decision` → body `{ decision: 'VERIFIED' | 'REJECTED', reason }`.

- [ ] **Step 1: Write the failing tests**

```tsx
it('verifies a claim without a reason', async () => {
  mocks.api.mockResolvedValue([PENDING_CLAIM])
  renderPage()
  fireEvent.click(await screen.findByRole('button', { name: /verify/i }))
  await waitFor(() => expect(mocks.api).toHaveBeenCalledWith('/api/client/priority-claims/c-1/decision', {
    method: 'POST', body: JSON.stringify({ decision: 'VERIFIED' }) }))
})

it('rejects a claim with its reason', async () => {
  fireEvent.change(await screen.findByLabelText(/reason/i), { target: { value: 'no document attached' } })
  fireEvent.click(screen.getByRole('button', { name: /reject/i }))
  await waitFor(() => expect(mocks.api).toHaveBeenCalledWith('/api/client/priority-claims/c-1/decision', {
    method: 'POST', body: JSON.stringify({ decision: 'REJECTED', reason: 'no document attached' }) }))
})
```

- [ ] **Step 2: Run them and verify they fail**
- [ ] **Step 3: Implement**

Table of pending claims (claimant name, email, criterion, declared at) with a reason input and **Verify** / **Reject** per row. Reject is disabled until the reason is non-blank (the server requires it). Reload after each decision; an empty queue says "No claim is waiting for a decision."

- [ ] **Step 4: Run the tests** — `cd frontend && npm test -- src/ClientClaimsPage.test.tsx && npm run lint`
- [ ] **Step 5: Commit** — `SCRUM-690 decide priority claims from the client area`

---

## Final verification

- [ ] `cd frontend && npm test` — all page tests pass (existing MapPage, ActivityPage, TerminalDetails, NearestSearch suites included).
- [ ] `cd frontend && npm run lint && npm run build` — strict type-check and the SPA build into `target/classes/static`.
- [ ] `mvn -B verify -Pquality` — the backend suites still pass with the `SpaController` change.
- [ ] Manual smoke, in the browser with seeded accounts: END_USER reserves → starts → ends a ride and pays a fine; OPERATOR registers a terminal and a bike; TECHNICIAN closes a ticket; CLIENT_MANAGER rejects a claim and changes a rule. Refresh each page mid-flow to confirm the new deep links load the SPA.
