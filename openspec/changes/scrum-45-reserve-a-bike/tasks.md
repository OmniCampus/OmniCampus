# Tasks

## 1. Acceptance scenarios first

- [x] 1.1 Write `src/test/resources/pt/ua/tqs/omnicampus/bdd/reservations/reservations.feature` with the five SCRUM-45 scenarios exactly as in Jira, tagged `@SCRUM-45`, and verify Cucumber reports them as undefined
- [x] 1.2 Add the mutable test clock to the Cucumber context and write the step definitions (concurrent requests with a start barrier); verify the scenarios fail for the missing endpoint, not for the steps

## 2. Domain and persistence

- [x] 2.1 Add Flyway `V5__reservations.sql` with the partial unique indexes, and the `Reservation` entity, `ReservationStatus` and `ReservationRepository`; verify the context starts with `ddl-auto: validate`
- [x] 2.2 Add `ReservationPeriod` and `Bike.reserve`; verify unit tests at 119, 120 and 121 minutes, start in the current and the previous minute, end equal to the start, and every bike state

## 3. Service and API

- [x] 3.1 Add `ReservationRules` (`app.reservations.max-duration`), `ReservationService` (BR-07 check, BR-04 through the bike, flush and map optimistic-lock and unique-index failures) and its unit tests with mocks
- [x] 3.2 Add `POST /api/reservations` for end users and make `GET /api/reservations` return real data; verify integration tests for 201, 400, 404, 409, 401 anonymous and 403 for the other roles, and that SCRUM-66's `ReservationAccessIT` still passes
- [x] 3.3 Add an integration test with 20 concurrent reservations of one bike; verify exactly one is confirmed and one row is active (SLO4)

## 4. Documentation

- [x] 4.1 Record SCRUM-45 in the QA Manual 6.4 table and mark AI4 as two stories generated; verify the links resolve

## 5. Integration check

- [x] 5.1 Run `mvn verify -Pquality` and verify Checkstyle, SpotBugs and the JaCoCo floor pass

## Workflow follow-up

- Archive the change with `openspec archive scrum-45-reserve-a-bike` after the pull request is approved.
- Ask the Product Owner the open question of design.md (how far ahead a reservation may start).
