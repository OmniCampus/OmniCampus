# Proposal

## Why

SCRUM-45 (US-05, *Reserve a bike for a period*, 5 points, Must, I2): end users can already see which bikes are available at each terminal (SCRUM-41, with fresh telemetry from SCRUM-81), but cannot reserve one, so nothing guarantees that a bike is waiting for them. Reserving is the first step of the core flow and is behind SLO1 (reservation latency) and SLO4 (no bike reserved twice). Business rules: BR-04, BR-06, BR-07, BR-08.

## What Changes

- An end user reserves an available bike for a period: `POST /api/reservations` with the bike and the start and end times. The reservation is confirmed and the bike becomes RESERVED at once.
- A period longer than the maximum (120 minutes by default, configurable) or starting before the current minute is rejected (BR-06); an end not after the start is invalid input.
- Only a bike available for short use can be reserved (BR-04: AVAILABLE, short-reservation pool, fresh telemetry).
- A user has at most one active reservation (BR-07), and a bike at most one, also under concurrent requests (BR-08): exactly one of two simultaneous reservations of the same bike is confirmed, and the other user is told the bike is no longer available.
- `GET /api/reservations` returns the caller's reservations (an admin can ask for any user's), instead of the empty list left by SCRUM-66.

Out of scope: unpaid fines blocking reservations (BR-23, with fines in SCRUM-62, I4); starting a ride and the ride counting for BR-07 (SCRUM-46, I3); cancelling and no-show expiry (BR-09, SCRUM-48, I4); the k6 load test of SLO1 and SLO4 (I4).

## Capabilities

### New Capabilities

- `reservations/short-reservations`: how an end user reserves a bike for a period, which requests are rejected and why, and how reservations are listed.

### Modified Capabilities

(none: `fleet/bike-availability` is still in the unarchived SCRUM-81 change; this change uses it as it is)

## Impact

- New Flyway migration with the `reservations` table and the partial unique indexes on the active reservation of a bike and of a user.
- API: new `POST /api/reservations` (end users only); `GET /api/reservations` returns real data. Errors as Problem Details: 409 for business rules, 404 for an unknown bike, 400 for invalid input.
- Configuration: `app.reservations.max-duration` (default `120m`).
- The Cucumber suite gets a test clock (system time unless a scenario sets it), so "from 14:00 to 15:30 today" does not depend on when the tests run.
