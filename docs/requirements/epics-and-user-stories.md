# Epics and user stories

Product backlog of OmniCampus, the campus e-bike service (Jira items SCRUM-5 and SCRUM-6). Personas and scenarios are in [personas-and-scenarios.md](personas-and-scenarios.md).

## How to read this backlog

- **Epics EP-1 to EP-4** are the ones the team discussed. **EP-5 to EP-8** cover the rest of the common MVP core required by the assignment (operator, maintenance, telemetry, client backoffice) and are still to be confirmed by the team.
- **IDs** (`EP-n`, `US-nn`) are local; the Jira key of each epic and story is shown next to its title. Use the Jira key in branch names, commits and pull requests.
- **Points** are a first estimate (Fibonacci: 1, 2, 3, 5, 8), to be confirmed in planning.
- **Priority** (MoSCoW): *Must* is needed for the MVP, *Should* completes it, *Could* goes if time allows.
- **Acceptance criteria** of core stories are Gherkin scenarios, ready for Cucumber (practice T1); the others have a checklist that becomes Gherkin when the story enters an iteration.

## Glossary

| Term | Meaning |
|---|---|
| Terminal | A bike station on campus with charging docks. Bikes are taken from and returned to terminals. |
| Short reservation | A bike reserved for a period of up to 2 hours, or used immediately, between terminals. |
| Rental plan | A bike reserved continuously for one user for one month, a semester or a year. |
| Waiting list | The queue of users who asked for a rental plan when no plan bike was free, ordered by priority tier and then time of request. |
| Fine | An amount owed for overtime, late return, repeated no-shows or damage. |

## Business rules

Every story implements or enforces at least one business rule; the rules are the source of the acceptance criteria. Values marked *configurable* are defaults that the client manager can change (US-44, BR-33).

| ID | Area | Rule | Configurable | Stories |
|---|---|---|---|---|
| BR-01 | Accounts | Only emails of the domains allowed by the client can register (default `uvs.example`). | yes | US-24 |
| BR-02 | Accounts | Each feature is available only to the roles allowed to use it (end user, operator, technician, client manager, admin); end users see only their own data. | no | US-25, US-26, US-28, US-29 |
| BR-03 | Accounts | A priority claim (reduced mobility, social support grant, distance > 3 km) counts only after the client manager verifies it; the claim itself is visible only to the user and the client manager. | no | US-15, US-27 |
| BR-04 | Availability | A bike is offered for use only if it is AVAILABLE, its battery is at or above the threshold (default 20 %), its telemetry is less than 5 minutes old, it is not held by a rental plan, and its type is allowed for the user's group. | yes | US-01, US-02, US-03, US-04, US-05, US-09, US-10, US-33 |
| BR-05 | Availability | A bike can only be docked at an active terminal with a free dock and below the terminal's allowed capacity. | yes | US-02, US-04, US-07, US-34 |
| BR-06 | Short reservations | A short reservation lasts at most the maximum duration (default 120 minutes), cannot start in the past and starts at most the maximum lead time ahead (default 24 hours). | yes | US-05 |
| BR-07 | Short reservations | A user has at most one active short reservation or ride at a time. | no | US-05, US-06 |
| BR-08 | Short reservations | A bike has at most one active reservation or ride at a time, even under concurrent requests. | no | US-05, US-06 |
| BR-09 | Short reservations | A reservation not started within 15 minutes of its start time expires as a NO_SHOW and releases the bike; a reservation can be cancelled without penalty before its start time. | yes | US-08, US-19 |
| BR-10 | Charging | Docked bikes charge; a dock whose bike's battery has not risen for 60 minutes while below 100 % is flagged as not charging. | no | US-03, US-09, US-33, US-40 |
| BR-11 | Rental plans | Plans are MONTH (30 days, 15.00 EUR), SEMESTER (until the end of the current semester, 60.00 EUR) and YEAR (until the end of the academic year, 100.00 EUR). | yes | US-11 |
| BR-12 | Rental plans | A user has at most one active plan or one waiting-list request at a time. | no | US-11, US-14 |
| BR-13 | Rental plans | During an active plan the bike is held for its holder only, also while it is docked. | no | US-06, US-11 |
| BR-14 | Rental plans | A plan becomes active only after the plan price and a refundable deposit (default 50.00 EUR) are paid. | yes | US-12, US-16 |
| BR-15 | Rental plans | A plan can be renewed in its last 7 days only if no applicant with a higher priority is waiting for that bike type; ending a plan early refunds the deposit but not the price. | yes | US-13 |
| BR-16 | Waiting list | Priority tiers: 1 reduced mobility or social support grant; 2 student living more than 3 km from campus; 3 other student; 4 staff. | yes | US-15, US-27 |
| BR-17 | Waiting list | The list is ordered by tier, then by time of request; the length of the plan asked for does not matter; an offer is made only for the bike type requested. | no | US-15, US-46 |
| BR-18 | Waiting list | An offer is valid for 48 hours; when it expires or is declined, the next applicant receives the offer. | yes | US-16, US-46 |
| BR-19 | Fines | Overtime on a short ride is fined 0.50 EUR per started 15 minutes, capped at 10.00 EUR per ride. | yes | US-07, US-17 |
| BR-20 | Fines | A late plan return is fined 2.00 EUR per day, limited to the deposit and taken from it; after 30 days the deposit is forfeited and the plan is flagged NOT_RETURNED. | yes | US-13, US-18 |
| BR-21 | Fines | The third no-show within 30 days, and each one after it, is fined 2.00 EUR; the user is warned after the second. | yes | US-19 |
| BR-22 | Fines | Damage found at inspection is fined from the client's price list, charged to the last user of the bike, and taken from the deposit first for plan bikes. | yes | US-20 |
| BR-23 | Fines | A user with an unpaid fine cannot reserve, start a ride, subscribe to a plan or join the waiting list; a ride in progress is never interrupted. | no | US-05, US-06, US-14, US-22 |
| BR-24 | Fines | A fine can be contested within 7 days; it does not block the user while under review; the client manager decides. | yes | US-23 |
| BR-25 | Payments | A payment is never charged twice: every charge and refund carries an idempotency key, also on retries after a timeout. | no | US-12, US-21 |
| BR-26 | Fleet | The bike lifecycle follows the state diagram: new bikes start in MAINTENANCE; activation requires no open ticket; bikes in use or reserved cannot be retired; retired bikes never return to service. | no | US-31, US-32, US-36, US-38 |
| BR-27 | Fleet | Terminal names and bike frame numbers are unique; a terminal has at least one dock; a terminal holding bikes cannot be deactivated. | no | US-30, US-31 |
| BR-28 | Fleet | Only AVAILABLE or MAINTENANCE bikes can be relocated; a bike in transit cannot be reserved. | no | US-34 |
| BR-29 | Maintenance | Tickets have an SLA deadline by severity: HIGH 8 hours (brakes, lock, safety reports), NORMAL 48 hours; repeated faults with the same code do not open a second ticket while one is open. | no | US-35, US-36, US-42 |
| BR-30 | Maintenance | A ticket with less than 25 % of its SLA time left is AT_RISK; a ticket past its deadline is BREACHED and stays so. | no | US-33, US-39 |
| BR-31 | Maintenance | Tickets are assigned only to technicians, and only the assigned technician closes a ticket; closing it returns the bike to service if no other ticket is open. | no | US-37, US-38 |
| BR-32 | Telemetry | Telemetry for unknown bikes, with invalid payloads or older than the last reading is discarded and counted, without stopping ingestion. | no | US-41 |
| BR-33 | Client rules | Rule changes are validated, apply only to new reservations and plans, and are recorded with the old value, the new value, the author and the time. | no | US-44 |
| BR-34 | Client rules | KPIs and metrics are computed from recorded events, never typed in; the contractual availability target is 90 %. | no | US-43, US-45 |

## Epics

| Epic | Jira | Name | Origin | Stories | Points |
|---|---|---|---|---|---|
| EP-1 | SCRUM-33 | Bike and terminal map | Team | 4 | 14 |
| EP-2 | SCRUM-34 | Bike reservation | Team | 13 | 49 |
| EP-3 | SCRUM-35 | Fines | Team | 7 | 25 |
| EP-4 | SCRUM-36 | User accounts | Team | 6 | 17 |
| EP-5 | SCRUM-37 | Fleet and terminal management | MVP core, to confirm | 5 | 19 |
| EP-6 | SCRUM-38 | Maintenance and SLA | MVP core, to confirm | 5 | 14 |
| EP-7 | SCRUM-39 | Fleet telemetry integration | MVP core, to confirm | 3 | 13 |
| EP-8 | SCRUM-40 | Client backoffice: rules and KPIs | MVP core, to confirm | 3 | 13 |
| EP-9 | SCRUM-686 | Web UI and design system (Salt Line) | Team, added in December | 4 | 34 |
| | | **Total** | | **50** | **198** |

## Indicative plan per iteration

| Iteration | Stories | Points |
|---|---|---|
| I2 | US-01 (SCRUM-41), US-05 (SCRUM-45), US-24 (SCRUM-64), US-25 (SCRUM-65), US-26 (SCRUM-66), US-30 (SCRUM-70), US-31 (SCRUM-71), US-40 (SCRUM-80), US-41 (SCRUM-81) | 32 |
| I3 | US-02 (SCRUM-42), US-06 (SCRUM-46), US-07 (SCRUM-47), US-09 (SCRUM-49), US-10 (SCRUM-50), US-11 (SCRUM-51), US-14 (SCRUM-54), US-15 (SCRUM-55), US-27 (SCRUM-67), US-32 (SCRUM-72), US-36 (SCRUM-76), US-37 (SCRUM-77) | 44 |
| I4 | US-03 (SCRUM-43), US-04 (SCRUM-44), US-08 (SCRUM-48), US-12 (SCRUM-52), US-16 (SCRUM-56), US-17 (SCRUM-57), US-18 (SCRUM-58), US-19 (SCRUM-59), US-21 (SCRUM-61), US-22 (SCRUM-62), US-28 (SCRUM-68), US-38 (SCRUM-78), US-42 (SCRUM-82), US-44 (SCRUM-84) | 52 |
| I5 | US-13 (SCRUM-53), US-20 (SCRUM-60), US-23 (SCRUM-63), US-29 (SCRUM-69), US-33 (SCRUM-73), US-34 (SCRUM-74), US-35 (SCRUM-75), US-39 (SCRUM-79), US-43 (SCRUM-83), US-45 (SCRUM-85), US-46 (SCRUM-86) | 36 |

The 4 stories of EP-9 (SCRUM-687 to SCRUM-690, 34 points) were added to Sprint 5 and are not in this plan. They change no business rule, so they have no US number; their acceptance criteria are in Jira.

*Should* and *Could* stories are the first to move to a later iteration if the measured velocity is lower than planned.

## EP-1 Bike and terminal map (SCRUM-33)

End users see on a map the terminals of the campus, the bikes available at each one, their battery and the free docks.

### US-01 Find available bikes per terminal (SCRUM-41)

As an end user, I want to see how many bikes are available at each terminal, filtered by type, so that I know where to go to get one.

**Points:** 3 | **Priority:** Must | **Iteration:** I2 | **Business rules:** BR-04

**Acceptance criteria**

```gherkin
Scenario: Availability per terminal
  Given the terminal "Library" has 3 available e-bikes and 1 e-bike in maintenance
  When I search for available bikes
  Then the terminal "Library" shows 3 available e-bikes

Scenario: Filter by bike type
  Given the terminal "Residences" has 2 available e-bikes and 1 available cargo bike
  When I filter by the type "CARGO_BIKE"
  Then the terminal "Residences" shows 1 available bike

Scenario: Bikes nobody can take are not counted
  Given a bike that is reserved, in use, in maintenance, retired or held by a rental plan
  When I search for available bikes
  Then that bike is not counted as available
```

### US-02 Terminals on a map (SCRUM-42)

As an end user, I want to see the terminals of the campus on a map, with their available bikes and free docks, so that I can choose the terminal that suits my trip at a glance.

**Points:** 5 | **Priority:** Must | **Iteration:** I3 | **Business rules:** BR-04, BR-05

**Acceptance criteria**

```gherkin
Scenario: Terminals are shown at their location
  Given 5 active terminals
  When I open the map
  Then I see 5 markers, each at its terminal's location
  And each marker shows the number of available bikes and of free docks

Scenario: Empty and full terminals stand out
  Given the terminal "Train Station" has no available bike
  And the terminal "Engineering" has no free dock
  When I open the map
  Then "Train Station" is marked as empty and "Engineering" as full

Scenario: The map follows the fleet
  Given I have the map open
  When a bike is returned to the terminal "Library"
  Then the counts of "Library" are updated within 30 seconds

Scenario: Inactive terminals are hidden
  Given the terminal "Sports Complex" was deactivated by the operator
  When I open the map
  Then "Sports Complex" is not shown
```

### US-03 Terminal details (SCRUM-43)

As an end user, I want to open a terminal and see each bike there with its type and battery, so that I pick a bike with enough charge for my trip.

**Points:** 3 | **Priority:** Should | **Iteration:** I4 | **Business rules:** BR-04, BR-10

**Acceptance criteria**

- Selecting a terminal lists its bikes with type, battery level and whether each one is charging or available.
- Bikes below the reservation threshold are shown as charging, with no reserve action.
- The list shows the number of free docks.
- The details are reachable from the map and from the list view (accessible without the map).

### US-04 Nearest terminal with a bike or a free dock (SCRUM-44)

As an end user, I want to find the nearest terminal with an available bike, or with a free dock, so that I do not walk to an empty or full terminal.

**Points:** 3 | **Priority:** Should | **Iteration:** I4 | **Business rules:** BR-04, BR-05

**Acceptance criteria**

- Given my location (or a chosen terminal), the terminals are ordered by distance.
- I can ask for the nearest terminal with an available bike of a given type, or with a free dock.
- When ending a ride at a full terminal is refused, the nearest terminals with free docks are suggested (US-07).
- If location is not shared, the user chooses the starting terminal instead.

## EP-2 Bike reservation (SCRUM-34)

End users reserve bikes: short reservations between terminals, and rental plans that keep a bike reserved for one month, a semester or a year. Terminals charge the docked bikes. Rental plans are allocated through a waiting list with priority rules when bikes are scarce.

### Feature: Short reservations

### US-05 Reserve a bike for a period (SCRUM-45)

As an end user, I want to reserve a bike at a terminal for a period of time, so that I am sure a bike is waiting for me.

**Points:** 5 | **Priority:** Must | **Iteration:** I2 | **Business rules:** BR-04, BR-06, BR-07, BR-08, BR-23

**Acceptance criteria**

```gherkin
Scenario: Successful reservation
  Given an available e-bike at the terminal "Library"
  And the maximum short reservation is 120 minutes
  When I reserve it from 14:00 to 15:30 today
  Then the reservation is confirmed
  And the bike state is "RESERVED"

Scenario: Period longer than the maximum
  Given the maximum short reservation is 120 minutes
  When I reserve a bike from 14:00 to 17:00
  Then the reservation is rejected with the message "maximum duration exceeded"

Scenario: Period that starts too far ahead
  Given a reservation can start at most 24 hours ahead
  When I reserve a bike from 15:00 to 16:00 tomorrow
  Then the reservation is rejected with the message "reservation starts too far ahead"

Scenario: Two users reserve the same bike at the same time
  Given a single available e-bike at the terminal "Library"
  When two users reserve it concurrently
  Then exactly one reservation is confirmed
  And the other user is told the bike is no longer available

Scenario: One active reservation per user
  Given I already have an active reservation or ride
  When I reserve another bike
  Then the reservation is rejected

Scenario: Period in the past
  When I reserve a bike for a period that starts in the past
  Then the reservation is rejected
```

### US-06 Start a ride (SCRUM-46)

As an end user, I want to start using a bike immediately, or to start the ride I reserved, so that I can unlock the bike and go.

**Points:** 3 | **Priority:** Must | **Iteration:** I3 | **Business rules:** BR-07, BR-08, BR-13, BR-23

**Acceptance criteria**

```gherkin
Scenario: Immediate use
  Given an available e-bike at the terminal "Library"
  And I have no active reservation or ride
  When I start an immediate use of that bike
  Then a ride starts now
  And the bike state is "IN_USE"

Scenario: Start a reserved ride
  Given I have a confirmed reservation that starts at 14:00
  When I start the ride at 14:05
  Then the bike state is "IN_USE"
  And the ride must end by the end of the reserved period

Scenario: Bike reserved by someone else
  Given a bike is reserved by another user
  When I try to start a ride on it
  Then the operation is rejected
```

### US-07 End a ride at a terminal (SCRUM-47)

As an end user, I want to end my ride by docking the bike at a terminal, so that the bike is free for others and my time stops counting.

**Points:** 5 | **Priority:** Must | **Iteration:** I3 | **Business rules:** BR-05, BR-19

**Acceptance criteria**

```gherkin
Scenario: Return within the allowed time
  Given I have a ride in progress that started 40 minutes ago
  And the terminal "Engineering" has a free dock
  When I end the ride at the terminal "Engineering"
  Then the ride is closed with a duration of 40 minutes and no overtime
  And the bike is docked at "Engineering"

Scenario: Return to a full terminal
  Given the terminal "Engineering" has no free dock
  When I end the ride at the terminal "Engineering"
  Then the operation is rejected
  And I am shown the nearest terminals with free docks

Scenario: Return after the allowed time
  Given my ride had to end at 15:30
  When I end it at 16:00 at a terminal with a free dock
  Then the ride is closed with 30 minutes of overtime
  And an overtime fine is created (US-17)
```

### US-08 Cancel a reservation and release no-shows (SCRUM-48)

As an end user, I want to cancel a reservation I no longer need, and unused reservations to be released automatically, so that bikes are not blocked for nothing.

**Points:** 3 | **Priority:** Should | **Iteration:** I4 | **Business rules:** BR-09

**Acceptance criteria**

- I can cancel a reservation before its start time; the bike becomes available again.
- A reservation not started within 15 minutes of its start time expires and releases the bike.
- An expired reservation is recorded as NO_SHOW in my history and counts for the no-show fine (US-19).
- A ride in progress cannot be cancelled, only ended at a terminal.

### Feature: Charging terminals

### US-09 Bikes charge while docked (SCRUM-49)

As an end user, I want bikes to charge while they are docked at a terminal, so that there is always a bike with enough battery at the terminal.

**Points:** 3 | **Priority:** Must | **Iteration:** I3 | **Business rules:** BR-10, BR-04

**Acceptance criteria**

```gherkin
Scenario: Docked bike charges
  Given a bike docked at the terminal "Library" with 30% of battery
  When telemetry reports it charging for 30 minutes
  Then the bike shows a higher battery level and the state "charging"

Scenario: Bike becomes available when charged enough
  Given a docked bike with 15% of battery, not available for reservation
  When telemetry reports its battery at 20%
  Then the bike is available for reservation

Scenario: Dock that does not charge
  Given a docked bike whose battery has not increased for 60 minutes while below 100%
  Then the dock is flagged to the operator as "not charging"
```

### US-10 Low-battery bikes cannot be reserved (SCRUM-50)

As an end user, I want bikes with low battery not to be offered to me, so that I do not run out of assistance in the middle of a ride.

**Points:** 2 | **Priority:** Must | **Iteration:** I3 | **Business rules:** BR-04

**Acceptance criteria**

```gherkin
Scenario Outline: Reservation threshold
  Given the reservation threshold is 20% of battery
  And an otherwise available e-bike reporting <battery>% of battery
  When I search for available bikes
  Then the bike is <listed>

Examples:
    | battery | listed     |
    | 19      | not listed |
    | 20      | listed     |
    | 21      | listed     |

Scenario: Battery drops after the search
  Given a bike was listed as available
  And telemetry then reports its battery at 15%
  When I reserve it
  Then the reservation is rejected with the message "battery too low"

Scenario: Stale telemetry
  Given a bike has sent no telemetry for more than 5 minutes
  When I search for available bikes
  Then the bike is not listed
```

### Feature: Rental plans

### US-11 Subscribe to a rental plan (SCRUM-51)

As an end user, I want to subscribe to a rental plan that keeps a bike reserved for me for one month, a semester or a year, so that I have my own bike every day without buying one.

**Points:** 5 | **Priority:** Must | **Iteration:** I3 | **Business rules:** BR-11, BR-12, BR-13

**Acceptance criteria**

```gherkin
Scenario Outline: Plan end date
  Given the current semester ends on 2027-02-05 and the academic year on 2027-07-31
  And a plan bike of type "E_BIKE" is free
  When I subscribe to the "<plan>" plan starting on 2026-11-20
  Then my plan is active until the end of <end>

Examples:
    | plan     | end        |
    | MONTH    | 2026-12-19 |
    | SEMESTER | 2027-02-05 |
    | YEAR     | 2027-07-31 |

Scenario: The bike is reserved for me during the whole plan
  Given I have an active plan with the bike "UVS-0042"
  When the bike is docked at a terminal
  Then it is not available to other users
  And I can start a ride on it without a reservation

Scenario: One active plan per user
  Given I have an active plan
  When I subscribe to another plan
  Then the subscription is rejected

Scenario: No plan bike is free
  Given no plan bike of type "E_BIKE" is free
  When I subscribe to a plan for an "E_BIKE"
  Then I am placed in the waiting list (US-14)
```

### US-12 Pay the plan and its deposit (SCRUM-52)

As an end user, I want to pay the plan price and a refundable deposit when my plan starts, so that the bike is assigned to me.

**Points:** 5 | **Priority:** Must | **Iteration:** I4 | **Business rules:** BR-14, BR-25

**Acceptance criteria**

```gherkin
Scenario: Payment authorised
  Given the "SEMESTER" plan costs 60.00 EUR and the deposit is 50.00 EUR
  When I confirm the plan and the payment gateway authorises 110.00 EUR
  Then the plan is "ACTIVE"
  And a deposit of 50.00 EUR is recorded as held

Scenario: Payment declined
  When I confirm the plan and the payment gateway declines the payment
  Then the plan is not activated
  And the bike stays reserved for me until my offer or subscription expires

Scenario: Gateway does not answer
  Given the payment gateway does not answer
  When I confirm the plan
  Then I am told to try again later
  And a retry never charges me twice

Scenario: Deposit refunded at the end
  Given my plan ended and the bike was returned with no unpaid fines
  When the plan is closed
  Then the deposit of 50.00 EUR is refunded
```

### US-13 Return the bike at the end of the plan (SCRUM-53)

As an end user, I want to return my plan bike at a terminal when the plan ends, or renew the plan, so that I only pay for the time I need.

**Points:** 3 | **Priority:** Should | **Iteration:** I5 | **Business rules:** BR-15, BR-20

**Acceptance criteria**

- I return the bike by docking it at any terminal with a free dock and confirming the end of the plan.
- I can end the plan early; there is no refund of the plan price, only of the deposit.
- I can renew the plan in the last 7 days if nobody with a higher priority is waiting for that bike type.
- A bike not returned by the end date generates a late-return fine (US-18).
- A returned bike is inspected by the operator before it goes back to plans or to short reservations.

```gherkin
Background:
  Given I have a paid "MONTH" plan of an "E_BIKE"

Scenario: Return the bike at the end of the plan
  Given my plan ended and its bike is docked at a terminal
  When I confirm the end of my plan
  Then my plan is "CLOSED" and the deposit of 50.00 EUR is refunded
  And the bike waits for the operator's inspection

Scenario: The bike must be docked to end the plan
  Given I am riding my plan bike
  When I confirm the end of my plan
  Then I am told "bike was not returned"

Scenario: End the plan early
  Given my plan has 10 days left, today included
  When I confirm the end of my plan
  Then my plan is "CLOSED" and the deposit of 50.00 EUR is refunded
  And the plan price of 15.00 EUR is not refunded
  And the bike waits for the operator's inspection

Scenario Outline: Renew only in the last 7 days
  Given my plan has <days> days left, today included
  When I renew my plan
  Then the renewal is <outcome>

Examples:
    | days | outcome  |
    | 8    | refused  |
    | 7    | accepted |
    | 1    | accepted |

Scenario: The renewal is charged and the plan continues for another period
  Given my plan has 3 days left, today included
  When I renew my plan
  Then my plan continues for another "MONTH" and 15.00 EUR is charged

Scenario: An applicant with a higher priority is waiting
  Given my plan has 3 days left, today included
  And a tier 1 applicant waits for an "E_BIKE"
  When I renew my plan
  Then I am told "an applicant with a higher priority is waiting for this bike type"

Scenario: An applicant with the same priority does not stop the renewal
  Given my plan has 3 days left, today included
  And a tier 3 applicant waits for an "E_BIKE"
  When I renew my plan
  Then the renewal is accepted

Scenario: The returned bike is offered again after the operator's inspection
  Given my plan ended and its bike is docked at a terminal
  And a tier 3 applicant waits for an "E_BIKE"
  And I confirm the end of my plan
  When the operator activates the bike after the inspection
  Then the applicant receives the offer of the bike
```

The late-return fine of the fourth criterion is automated in US-18.

### Feature: Waiting list with priority

### US-14 Join the waiting list (SCRUM-54)

As an end user, I want to join a waiting list when no bike is free for the plan I want, so that I get a bike as soon as one is free, in a fair order.

**Points:** 3 | **Priority:** Must | **Iteration:** I3 | **Business rules:** BR-12, BR-23

**Acceptance criteria**

```gherkin
Scenario: Join the list
  Given no plan bike of type "E_BIKE" is free
  When I ask for a "SEMESTER" plan with an "E_BIKE"
  Then my request is registered with the status "WAITING"
  And I am shown my position in the list

Scenario: One request per user
  Given I already have a waiting request
  When I ask for another plan
  Then the request is rejected

Scenario: User with unpaid fines
  Given I have an unpaid fine
  When I ask for a plan
  Then the request is rejected until the fine is paid
```

### US-15 Waiting list ordered by priority rules (SCRUM-55)

As a client manager, I want plan bikes to be offered according to the university's priority rules, so that scarce bikes go first to those who need them most.

**Points:** 5 | **Priority:** Must | **Iteration:** I3 | **Business rules:** BR-03, BR-16, BR-17

**Acceptance criteria**

```gherkin
Scenario Outline: Priority tier of an applicant
  Given an applicant whose verified profile is "<profile>"
  When the request is registered
  Then it is placed in the priority tier <tier>

Examples:
    | profile                                   | tier |
    | student with reduced mobility             | 1    |
    | student with a social support grant       | 1    |
    | student living more than 3 km from campus | 2    |
    | other student                             | 3    |
    | staff member                              | 4    |

Scenario: Lower tier is served first
  Given a tier 3 request made on Monday
  And a tier 2 request made on Tuesday
  When a plan bike becomes free
  Then the tier 2 applicant receives the offer

Scenario: First come, first served within a tier
  Given two tier 2 requests, made at 09:00 and at 09:05
  When a plan bike becomes free
  Then the applicant from 09:00 receives the offer

Scenario: Longer plans do not jump the queue
  Given a tier 2 request for a "MONTH" plan made at 09:00
  And a tier 2 request for a "YEAR" plan made at 09:05
  When a plan bike becomes free
  Then the applicant from 09:00 receives the offer

Scenario: No bike of the requested type
  Given the only free plan bike is a "CARGO_BIKE"
  And the first applicant asked for an "E_BIKE"
  When the waiting list is processed
  Then that applicant keeps their position and receives no offer
```

### US-16 Accept or decline an offer (SCRUM-56)

As an end user, I want to receive an offer when my turn comes and accept it within a deadline, so that a bike is not held for someone who lost interest.

**Points:** 5 | **Priority:** Must | **Iteration:** I4 | **Business rules:** BR-14, BR-18

**Acceptance criteria**

```gherkin
Scenario: Offer created
  Given I am first in the waiting list
  When a plan bike of the type I asked for becomes free
  Then I receive an offer valid for 48 hours
  And the bike state is "RESERVED"

Scenario: Accept the offer
  Given I have a valid offer
  When I accept it and pay the plan (US-12)
  Then my plan is "ACTIVE"

Scenario: Offer expires
  Given I received an offer 48 hours ago and did not answer
  When the waiting list is processed
  Then my request is "EXPIRED"
  And the next applicant receives the offer

Scenario: Decline the offer
  Given I have a valid offer
  When I decline it
  Then the next applicant receives the offer
```

### US-46 Follow or leave the waiting list (SCRUM-86)

As an end user, I want to see my position in the waiting list and to leave it, so that I know what to expect and can free my place.

**Points:** 2 | **Priority:** Could | **Iteration:** I5 | **Business rules:** BR-17, BR-18

**Acceptance criteria**

- I see my status (WAITING, OFFERED, ACTIVE, EXPIRED, WITHDRAWN) and my position among requests for the same bike type.
- I can leave the list while WAITING or OFFERED; those behind me move up one place.
- Leaving with an open offer releases the bike to the next applicant.

## EP-3 Fines (SCRUM-35)

Fines for late returns, overtime, repeated no-shows and damage, paid through a payment sandbox; unpaid fines block new reservations.

### US-17 Overtime fine on short rides (SCRUM-57)

As a client manager, I want rides that end after the reserved or allowed time to be fined, so that users return shared bikes on time.

**Points:** 5 | **Priority:** Must | **Iteration:** I4 | **Business rules:** BR-19

**Acceptance criteria**

```gherkin
Scenario Outline: Fine per started block of 15 minutes
  Given the overtime fine is 0.50 EUR per started 15 minutes, capped at 10.00 EUR
  When a ride ends with <minutes> minutes of overtime
  Then the user is fined <amount> EUR

Examples:
    | minutes | amount |
    | 0       | 0.00   |
    | 1       | 0.50   |
    | 15      | 0.50   |
    | 16      | 1.00   |
    | 300     | 10.00  |
    | 301     | 10.00  |

Scenario: No fine without overtime
  When a ride ends within the allowed time
  Then no fine is created
```

### US-18 Late-return fine on rental plans (SCRUM-58)

As a client manager, I want plan bikes returned after the end of the plan to be fined, taken from the deposit, so that bikes come back in time for the next person in the waiting list.

**Points:** 5 | **Priority:** Must | **Iteration:** I4 | **Business rules:** BR-20

**Acceptance criteria**

```gherkin
Scenario Outline: Fine per day of delay, limited to the deposit
  Given a deposit of 50.00 EUR and a late-return fine of 2.00 EUR per day
  When the plan bike is returned <days> days after the end of the plan
  Then the fine is <fine> EUR
  And <refund> EUR of the deposit are refunded

Examples:
    | days | fine  | refund |
    | 0    | 0.00  | 50.00  |
    | 1    | 2.00  | 48.00  |
    | 10   | 20.00 | 30.00  |
    | 25   | 50.00 | 0.00   |
    | 40   | 50.00 | 0.00   |

Scenario: Bike not returned
  Given the plan bike is 30 days late
  When the daily job runs
  Then the deposit is forfeited
  And the plan is flagged "NOT_RETURNED" for the operator
```

### US-19 Fine for repeated no-shows (SCRUM-59)

As a client manager, I want users who repeatedly reserve bikes and do not use them to be fined, so that reservations stay honest at busy times.

**Points:** 2 | **Priority:** Should | **Iteration:** I4 | **Business rules:** BR-21, BR-09

**Acceptance criteria**

- The third NO_SHOW (US-08) within 30 days creates a 2.00 EUR fine; each further one in the same window also does.
- Cancelling before the start time never counts as a no-show.
- The user is warned after the second no-show in the window.
- The number of no-shows and the amount are client rules (US-44).

### US-20 Damage fine (SCRUM-60)

As a service operator, I want to fine a user when a bike comes back damaged by misuse, so that repairs caused by misuse are not paid by everyone.

**Points:** 3 | **Priority:** Should | **Iteration:** I5 | **Business rules:** BR-22

**Acceptance criteria**

- When inspecting a returned bike, the operator can record damage, choosing an item from the client's price list.
- The fine is linked to the ride or plan and to the user who had the bike last.
- For plan bikes the fine is taken from the deposit first; the rest is charged to the user.
- The user sees the reason and can contest the fine (US-23).

### US-21 Pay a fine (SCRUM-61)

As an end user, I want to pay my fines through the payment gateway, so that I can use the service again.

**Points:** 5 | **Priority:** Must | **Iteration:** I4 | **Business rules:** BR-25

**Acceptance criteria**

```gherkin
Scenario: Fine charged automatically
  Given I have a card registered with the payment gateway
  When a fine of 1.50 EUR is created
  Then the gateway is asked to charge 1.50 EUR
  And the fine is "PAID" when the charge is authorised

Scenario: Charge declined
  When the payment gateway declines the charge of a fine
  Then the fine is "UNPAID"
  And it appears in my dashboard with a pay action

Scenario: Retry after a timeout
  Given the first payment attempt of a fine timed out
  When I pay the fine again
  Then I am charged only once
```

### US-22 Unpaid fines block new reservations (SCRUM-62)

As a client manager, I want users with unpaid fines not to start new reservations or plans, so that fines are actually paid.

**Points:** 2 | **Priority:** Must | **Iteration:** I4 | **Business rules:** BR-23

**Acceptance criteria**

```gherkin
Scenario Outline: Blocked operations
  Given I have an unpaid fine
  When I try to <operation>
  Then the operation is rejected with the message "unpaid fines"

Examples:
    | operation               |
    | reserve a bike          |
    | start an immediate ride |
    | subscribe to a plan     |
    | join the waiting list   |

Scenario: Ride in progress is not interrupted
  Given I am riding when one of my fines becomes unpaid
  When I end the ride at a terminal
  Then the ride ends normally

Scenario: Block lifted after payment
  Given I paid all my fines
  When I reserve a bike
  Then the reservation is accepted
```

### US-23 Contest a fine (SCRUM-63)

As an end user, I want to contest a fine I think is wrong, so that mistakes can be corrected.

**Points:** 3 | **Priority:** Could | **Iteration:** I5 | **Business rules:** BR-24

**Acceptance criteria**

- I can contest a fine within 7 days, with a short reason.
- A contested fine does not block me while it is being reviewed.
- The client manager accepts (the fine is cancelled and refunded if paid) or rejects it, with a reply.

## EP-4 User accounts (SCRUM-36)

Registration, authentication, role-based access, the priority profile used by the waiting list, and the user's own activity dashboard.

### US-24 Register with an institutional email (SCRUM-64)

As a member of the university community, I want to create an account with my institutional email, so that I can use the campus bike service.

**Points:** 3 | **Priority:** Must | **Iteration:** I2 | **Business rules:** BR-01

**Acceptance criteria**

```gherkin
Scenario: Successful registration
  Given no account exists for "ines.carvalho@uvs.example"
  When I register with that email, my full name and a valid password
  Then my account is created with the role "END_USER"
  And I can log in with those credentials

Scenario: Email already registered
  Given an account already exists for "ines.carvalho@uvs.example"
  When I register again with that email
  Then the registration is rejected with the message "email already in use"

Scenario: Email outside the allowed domains
  Given the client only allows the email domain "uvs.example"
  When I register with "someone@other.example"
  Then the registration is rejected with the message "email domain not allowed"
```

### US-25 Log in and log out (SCRUM-65)

As a registered user, I want to log in with my email and password, so that only I can access my reservations, plans and fines.

**Points:** 2 | **Priority:** Must | **Iteration:** I2 | **Business rules:** BR-02

**Acceptance criteria**

```gherkin
Scenario: Successful login
  Given I am registered with "ines.carvalho@uvs.example"
  When I log in with the correct password
  Then I receive an access token
  And I am taken to the home page for my role

Scenario: Wrong password
  When I log in with a wrong password
  Then the login is rejected with a generic "invalid credentials" message

Scenario: Disabled account
  Given my account was disabled by an admin
  When I log in with the correct password
  Then the login is rejected
```

### US-26 Role-based access (SCRUM-66)

As a platform admin, I want each feature to be reachable only by the roles allowed to use it, so that users cannot see or change what is not theirs.

**Points:** 3 | **Priority:** Must | **Iteration:** I2 | **Business rules:** BR-02

**Acceptance criteria**

```gherkin
Scenario Outline: Access by role
  Given I am logged in with the role "<role>"
  When I call an endpoint of the "<area>" area
  Then the response status is <status>

Examples:
    | role           | area     | status |
    | END_USER       | operator | 403    |
    | OPERATOR       | operator | 200    |
    | TECHNICIAN     | client   | 403    |
    | CLIENT_MANAGER | client   | 200    |
    | ADMIN          | admin    | 200    |

Scenario: Anonymous request
  Given I am not logged in
  When I call any protected endpoint
  Then the response status is 401

Scenario: A user cannot read another user's data
  Given I am logged in as an end user
  When I request the reservations of another user
  Then the response status is 403
```

### US-27 Priority profile (SCRUM-67)

As an end user, I want to declare the criteria that give me priority in the waiting list, so that my situation is taken into account.

**Points:** 3 | **Priority:** Should | **Iteration:** I3 | **Business rules:** BR-03, BR-16

**Acceptance criteria**

- I can declare reduced mobility, a social support grant, or living more than 3 km from campus, and whether I am a student or staff.
- A declared criterion counts only after the client manager verifies it; until then I am in the tier of my unverified profile.
- The client manager sees pending declarations and accepts or rejects them, with a reason.
- Only the resulting tier is shown to the operator; the criteria themselves are visible only to me and the client manager.

### US-28 My activity dashboard (SCRUM-68)

As an end user, I want a dashboard with my reservations, rides, plan and fines, so that I can follow what I used and what I paid.

**Points:** 3 | **Priority:** Must | **Iteration:** I4 | **Business rules:** BR-02

**Acceptance criteria**

- Shows my active reservation or ride, with the time left before overtime starts.
- Shows my rental plan or waiting-list request, with the end date, position or offer deadline, and the deposit.
- Lists past rides with date, terminals, duration and fine, if any.
- Lists every payment, fine and refund with amount, reason and status.
- I only ever see my own data.

### US-29 Manage accounts and roles (SCRUM-69)

As a platform admin, I want to list accounts, change their role and enable or disable them, so that staff get the right permissions and abusive accounts can be stopped.

**Points:** 3 | **Priority:** Should | **Iteration:** I5 | **Business rules:** BR-02

**Acceptance criteria**

- The admin can search accounts by name or email and see role and status.
- The admin can assign OPERATOR, TECHNICIAN, CLIENT_MANAGER and ADMIN; END_USER is the default.
- A disabled account cannot log in and its existing tokens are no longer accepted.
- There is always at least one enabled admin.
- Every role or status change records who made it and when.

## EP-5 Fleet and terminal management (SCRUM-37)

*Required by the common MVP core of the assignment; to be confirmed by the team.*

The operator registers terminals and bikes, drives the bike lifecycle and follows the fleet on a dashboard.

### US-30 Register a terminal (SCRUM-70)

As a service operator, I want to register a terminal with its name, location and number of charging docks, so that bikes can be docked there and users can find it.

**Points:** 3 | **Priority:** Must | **Iteration:** I2 | **Business rules:** BR-27

**Acceptance criteria**

```gherkin
Scenario: Register a terminal
  When I register the terminal "Library" with 12 charging docks at a valid location
  Then the terminal appears in the list with 12 free docks

Scenario: Duplicate name
  Given the terminal "Library" exists
  When I register another terminal named "Library"
  Then the registration is rejected

Scenario: Invalid number of docks
  When I register a terminal with 0 docks
  Then the registration is rejected with a validation error

Scenario: Terminal with bikes cannot be deactivated
  Given the terminal "Library" holds 3 bikes
  When I deactivate it
  Then the operation is rejected
```

### US-31 Register a bike (SCRUM-71)

As a service operator, I want to register a bike with its type, usage (short reservations or plans) and terminal, so that it can be offered to users.

**Points:** 3 | **Priority:** Must | **Iteration:** I2 | **Business rules:** BR-26, BR-27

**Acceptance criteria**

```gherkin
Scenario: Register an e-bike
  Given the terminal "Library" has a free dock
  When I register an "E_BIKE" with frame number "UVS-0042" for "SHORT" use at "Library"
  Then the bike is created in the state "MAINTENANCE"
  And it is not available until I activate it

Scenario: Duplicate frame number
  Given a bike with frame number "UVS-0042" exists
  When I register another bike with that frame number
  Then the registration is rejected

Scenario: Terminal is full
  Given the terminal "Library" has no free dock
  When I register a bike at "Library"
  Then the registration is rejected with the message "terminal is full"
```

### US-32 Manage the bike lifecycle (SCRUM-72)

As a service operator, I want to activate, deactivate and retire bikes, so that only bikes fit for use are offered to users.

**Points:** 5 | **Priority:** Must | **Iteration:** I3 | **Business rules:** BR-26

**Acceptance criteria**

```gherkin
Scenario: Activate a bike
  Given a bike in the state "MAINTENANCE" with no open ticket
  When I activate it
  Then its state is "AVAILABLE"

Scenario: Deactivate an available bike
  Given a bike in the state "AVAILABLE"
  When I deactivate it
  Then its state is "MAINTENANCE"

Scenario Outline: Invalid transitions are rejected
  Given a bike in the state "<from>"
  When I try to move it to "<to>"
  Then the operation is rejected and the state stays "<from>"

Examples:
    | from     | to        |
    | IN_USE   | RETIRED   |
    | RESERVED | RETIRED   |
    | RETIRED  | AVAILABLE |
    | IN_USE   | AVAILABLE |

Scenario: Bike with an open ticket cannot be activated
  Given a bike in the state "MAINTENANCE" with an open ticket
  When I activate it
  Then the operation is rejected
```

### US-33 Fleet status dashboard (SCRUM-73)

As a service operator, I want a dashboard with the state of the fleet per terminal, so that I see at a glance where action is needed.

**Points:** 5 | **Priority:** Should | **Iteration:** I5 | **Business rules:** BR-04, BR-10, BR-30

**Acceptance criteria**

- Number of bikes per lifecycle state, for the fleet and per terminal; short-reservation and plan bikes apart.
- Terminal occupancy and docks flagged as not charging (US-09).
- Bikes below the reservation threshold and bikes with no telemetry for more than 5 minutes.
- Open maintenance tickets ordered by SLA deadline; plans flagged NOT_RETURNED.
- Data at most 30 seconds old.

### US-34 Relocate bikes between terminals (SCRUM-74)

As a service operator, I want to move bikes from one terminal to another, so that bikes are where users need them.

**Points:** 3 | **Priority:** Could | **Iteration:** I5 | **Business rules:** BR-28, BR-05

**Acceptance criteria**

- Only bikes AVAILABLE or in MAINTENANCE can be relocated.
- Relocation to a terminal with no free dock is rejected.
- While in transit the bike cannot be reserved; it can again when the operator confirms its arrival.
- The relocation is recorded in the bike history.

## EP-6 Maintenance and SLA (SCRUM-38)

*Required by the common MVP core of the assignment; to be confirmed by the team.*

Maintenance tickets with an SLA deadline, assigned to technicians and tracked until the bike is back in service.

### US-35 Report a problem with a bike (SCRUM-75)

As an end user, I want to report a problem with the bike I am using or found at a terminal, so that it gets fixed and nobody else gets a faulty bike.

**Points:** 3 | **Priority:** Should | **Iteration:** I5 | **Business rules:** BR-29

**Acceptance criteria**

- I choose a category (brakes, tyre, battery, lock, lights, other) and may add a description.
- A safety-related report opens a HIGH ticket and removes the bike from service as soon as it is not in use.
- Other reports open a NORMAL ticket for the operator to triage.
- I can see the status of the problems I reported.

### US-36 Open a maintenance ticket with an SLA deadline (SCRUM-76)

As a service operator, I want to open a maintenance ticket for a bike, with a deadline given by the SLA, so that repairs are tracked against what was agreed with the client.

**Points:** 3 | **Priority:** Must | **Iteration:** I3 | **Business rules:** BR-29, BR-26

**Acceptance criteria**

```gherkin
Scenario Outline: Deadline from severity
  Given the SLA is 8 hours for "HIGH" and 48 hours for "NORMAL" tickets
  When I open a "<severity>" ticket at 2026-11-24 10:00
  Then the ticket deadline is <deadline>

Examples:
    | severity | deadline         |
    | HIGH     | 2026-11-24 18:00 |
    | NORMAL   | 2026-11-26 10:00 |

Scenario: Bike leaves service
  Given a bike in the state "AVAILABLE"
  When I open a ticket for it
  Then the bike state is "MAINTENANCE"

Scenario: Bike in use
  Given a bike in the state "IN_USE"
  When I open a ticket for it
  Then the bike moves to "MAINTENANCE" as soon as the ride ends
```

### US-37 Assign a ticket to a technician (SCRUM-77)

As a service operator, I want to assign an open ticket to a field technician, so that someone is responsible for the repair.

**Points:** 2 | **Priority:** Must | **Iteration:** I3 | **Business rules:** BR-31

**Acceptance criteria**

```gherkin
Scenario: Assign a ticket
  Given an open ticket with no assignee
  When I assign it to the technician "Bruno Matias"
  Then the ticket status is "ASSIGNED"
  And it appears in that technician's work list

Scenario: Assignee must be a technician
  When I assign a ticket to a user without the role "TECHNICIAN"
  Then the operation is rejected
```

### US-38 Work on and close a ticket (SCRUM-78)

As a field technician, I want to see my tickets, record what I did and close them, so that repaired bikes go back into service quickly.

**Points:** 3 | **Priority:** Must | **Iteration:** I4 | **Business rules:** BR-31, BR-26

**Acceptance criteria**

```gherkin
Scenario: Work list ordered by deadline
  Given I have 3 assigned tickets
  When I open my work list
  Then the tickets are ordered by SLA deadline, the nearest first

Scenario: Close a ticket
  Given a ticket assigned to me
  When I close it with the resolution "brake pads replaced"
  Then the ticket is "CLOSED" and the time to repair is recorded
  And the bike is "AVAILABLE" if it has no other open ticket

Scenario: Ticket of another technician
  When I try to close a ticket assigned to another technician
  Then the operation is rejected
```

### US-39 SLA at risk and breached (SCRUM-79)

As a service operator, I want tickets close to or past their deadline to stand out, so that I act before the SLA is breached.

**Points:** 3 | **Priority:** Should | **Iteration:** I5 | **Business rules:** BR-30

**Acceptance criteria**

- A ticket with less than 25% of its SLA time left is flagged AT_RISK.
- A ticket past its deadline is flagged BREACHED and stays so after it is closed.
- AT_RISK and BREACHED tickets come first in the operator dashboard.
- Breaches feed the SLA KPI of the client backoffice (US-43).

## EP-7 Fleet telemetry integration (SCRUM-39)

*Required by the common MVP core of the assignment; to be confirmed by the team.*

A separate fleet simulator emits telemetry (battery, charging, position, lock, faults); the platform consumes it through one replaceable adapter.

### US-40 Fleet telemetry simulator (SCRUM-80)

As a service operator, I want a simulator that emits telemetry for every bike of the fleet, so that the platform can be developed and demonstrated without real hardware.

**Points:** 5 | **Priority:** Must | **Iteration:** I2 | **Business rules:** BR-10

**Acceptance criteria**

```gherkin
Scenario: Periodic telemetry
  Given the simulator runs with a fleet of 20 bikes
  When 10 seconds elapse
  Then at least one message was published for each bike
  And each message has bike id, timestamp, battery, charging flag, position or terminal, and lock state

Scenario: Battery drains in use and charges when docked
  Given a simulated bike that is moving
  When simulated time advances
  Then its battery decreases
  And when it is docked at a terminal its battery increases until 100%

Scenario: Fault events
  Given the simulator is configured with a fault probability
  When a fault occurs on a bike
  Then a fault event is published with a fault code

Scenario: Own container
  When the simulator container is stopped
  Then the platform keeps serving requests with the last known bike state
```

### US-41 Ingest telemetry through a single adapter (SCRUM-81)

As a service operator, I want the platform to keep each bike's battery, position and lock state up to date from telemetry, so that decisions are based on the real state of the fleet.

**Points:** 5 | **Priority:** Must | **Iteration:** I2 | **Business rules:** BR-32

**Acceptance criteria**

```gherkin
Scenario: Bike state follows telemetry
  Given a registered bike "UVS-0042"
  When a message reports battery 64% docked at "Library"
  Then the bike shows battery 64% at the terminal "Library"

Scenario: Unknown bike
  When a message arrives for a bike that is not registered
  Then it is discarded and counted as rejected

Scenario: Malformed message
  When a message with an invalid payload arrives
  Then it is discarded without stopping the ingestion of other messages

Scenario: Out-of-order message
  Given the bike's last telemetry is from 10:00:30
  When a message from 10:00:10 arrives
  Then the bike state is not changed

Scenario: Adapter can be replaced
  Given the business logic depends only on the telemetry port
  When the MQTT adapter is replaced by an in-memory adapter in tests
  Then the same business scenarios pass unchanged
```

### US-42 Fault events open tickets (SCRUM-82)

As a service operator, I want fault events from telemetry to open maintenance tickets automatically, so that faulty bikes leave service without waiting for a complaint.

**Points:** 3 | **Priority:** Should | **Iteration:** I4 | **Business rules:** BR-29

**Acceptance criteria**

- A fault event opens a ticket with the fault code; brakes and lock are HIGH, the others NORMAL.
- Repeated events with the same code do not open a second ticket while the first is open.
- The bike moves to MAINTENANCE at once if not in use, otherwise when the ride ends.

## EP-8 Client backoffice: rules and KPIs (SCRUM-40)

*Required by the common MVP core of the assignment; to be confirmed by the team.*

The university's Mobility Office defines the rules of use, plan prices and fine amounts, and follows business KPIs and technology metrics.

### US-43 Business KPIs (SCRUM-83)

As a client manager, I want to follow the KPIs of the service, so that I can check the operator is meeting the contract.

**Points:** 5 | **Priority:** Should | **Iteration:** I5 | **Business rules:** BR-34

**Acceptance criteria**

- Utilization: share of fleet time in use, per day and bike type; plan bikes apart.
- Availability against the SLA: share of fleet time not in maintenance, against the 90% target.
- Uses per day per terminal; active plans and waiting-list length per plan and tier.
- Time to repair (mean and 90th percentile) and share of tickets closed within the SLA.
- Fines issued, paid and contested.
- KPIs filter by date range and are computed from recorded events.

### US-44 Define the rules of use (SCRUM-84)

As a client manager, I want to define the rules of use, plan prices and fine amounts, so that the service follows the university's mobility policy.

**Points:** 5 | **Priority:** Must | **Iteration:** I4 | **Business rules:** BR-33

**Acceptance criteria**

```gherkin
Scenario: Change the maximum short reservation
  Given the maximum short reservation is 120 minutes
  When I set it to 90 minutes
  Then new reservations longer than 90 minutes are rejected
  And reservations confirmed before the change keep their period

Scenario: Restrict a bike type to a user group
  When I allow "CARGO_BIKE" only for the group "STAFF"
  Then a student does not see cargo bikes and cannot reserve one

Scenario: Set plan prices and semester dates
  When I set the "SEMESTER" plan to 55.00 EUR and the semester end to 2027-02-05
  Then new plans use the new price and end date
  And active plans keep the price they paid

Scenario Outline: Invalid values
  When I set "<rule>" to "<value>"
  Then the change is rejected with a validation error

Examples:
    | rule                        | value |
    | maximum short reservation   | 0     |
    | deposit                     | -5    |
    | overtime fine per block     | -1    |
    | terminal allowed capacity   | 99    |

Scenario: Changes are audited
  When I change any rule
  Then the old value, the new value, my name and the time are recorded
```

### US-45 Technology metrics (SCRUM-85)

As a client manager, I want to see technology-facing metrics of the platform, so that I can trust the service is healthy.

**Points:** 3 | **Priority:** Should | **Iteration:** I5 | **Business rules:** BR-34

**Acceptance criteria**

- API latency (p50, p95) and error rate (share of 5xx) for the last hour and day.
- Telemetry lag and number of bikes with stale telemetry.
- The same metrics are exposed for scraping, for dashboards and alerts.
- The figures match the SLOs of the Product Specification report.
