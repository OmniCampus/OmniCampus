# Design

## Context

`Bike` (SCRUM-71) has the lifecycle state, the usage pool, a `@Version` and, since SCRUM-81, its last telemetry; `Bike.isAvailableForShortUse(telemetrySince)` is the BR-04 check, and `@DynamicUpdate` makes a save write only the changed columns. A `Clock` bean (SCRUM-81) gives the time of the business rules. SCRUM-66 left `ReservationController` with `GET /api/reservations`, which checks that an end user only reads their own reservations and returns an empty list. The JWT carries the user's email; `AppUser` holds the id and the role.

## Goals / Non-Goals

**Goals:**
- One bike for one user under any concurrency (BR-08, SLO4), without locks held across requests.
- Rules expressed in the domain (`Reservation`, `Bike`) and tested at their boundaries; the service only orchestrates.

**Non-Goals:**
- Rides, cancellation, no-show expiry and fines (SCRUM-46, SCRUM-48, SCRUM-62); the client changing the maximum duration (SCRUM-84).
- A limit on how far ahead a reservation can start (see Open Questions).

## Decisions

**The bike is held from the confirmation.** Reserving moves the bike to RESERVED at once, as the scenario asks, so it disappears from the terminal counts; it stays RESERVED until the ride starts (SCRUM-46), the reservation is cancelled or expires as a no-show (BR-09, SCRUM-48).

**Two guards for BR-08.** (1) The reservation changes the bike's state through the entity, so the `@Version` check makes the second of two concurrent transactions fail at flush; the service flushes inside the transaction and maps `OptimisticLockingFailureException` to 409 "bike is no longer available". (2) A partial unique index `uq_reservations_active_bike` on `reservations (bike_id) WHERE status = 'CONFIRMED'` rejects a second active reservation even if a future code path forgets the state check. *Alternative:* `SELECT ... FOR UPDATE` on the bike; rejected because it serialises every reservation of a bike behind a lock and the optimistic check is cheaper and already in place (architecture proposal, decision on concurrent reservations).

**BR-07 the same way.** The service checks for an active reservation of the user first (clear message), and `uq_reservations_active_user` on `reservations (user_id) WHERE status = 'CONFIRMED'` covers two simultaneous requests of the same user; both map to 409 "user already has an active reservation or ride". Rides join this check in SCRUM-46.

**One message when the bike cannot be taken.** Whether the bike was never available or another user won the race, the answer is "bike is no longer available": the loser of a race can see either case depending on timing, and the scenario expects one message.

**Time rules.** `ReservationPeriod` (domain) validates a period against `now` and the maximum: end after start (else 400 "end must be after start"), start not before the current minute (so "now" chosen in a form a few seconds ago still works; else 409 "reservation cannot start in the past"), duration at most the maximum (else 409 "maximum duration exceeded"). Times travel as ISO-8601 instants; the campus time zone matters only to the UI and the tests.

**Configuration.** `app.reservations.max-duration` (default `120m`) bound to a `ReservationRules` record; SCRUM-84 replaces the source with the client's rules, not the callers.

**Statuses.** `ReservationStatus` starts with `CONFIRMED`; the statuses of later stories (started, cancelled, no-show, completed) are added with them, and the partial indexes keep meaning "active".

**Test clock.** The Cucumber context replaces the `Clock` with a mutable test clock (system time by default, reset after each scenario). The SCRUM-45 scenarios set it to 13:00 in Lisbon, so "from 14:00 to 15:30 today" is always in the future, and the bike fixtures take their telemetry time from that clock.

## Risks / Trade-offs

- [Reservations far in the future hold a bike for a long time] → open question for the Product Owner; BR-09 releases no-shows 15 minutes after the start.
- [A token of a deleted user] → 404 "user not found" rather than 500.
- [Rebase on the SCRUM-64 to SCRUM-71 chain] → only migration V5 and `ReservationController`, `SecurityConfig` are shared files; rebased with SCRUM-81.

## Migration Plan

Flyway V5 creates `reservations` (foreign keys to `app_users` and `bikes`, `CHECK (end_at > start_at)`) and the two partial unique indexes. No existing data changes.

## Open Questions

- How far ahead may a reservation start? BR-06 only limits the duration. Without a limit a user could hold a bike for days; the Product Owner decides, and the rule is a one-line check in `ReservationPeriod` and a new scenario.
