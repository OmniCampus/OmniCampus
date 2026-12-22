# OmniCampus: product specification report

**Team:** David Cálix [125043], João Silva [120610], Gabriel Riquito [126427], Afonso Santos [125834]

**Version:** final (v1.0), 2026-12-21

---

## 1 Introduction

### 1.1 Overview of the project

OmniCampus is the group project of the Software Testing and Quality (TQS) course, 2026/27. The theme is a managed light-mobility fleet offered as a service. The team had to deliver an MVP built with Spring Boot and show, with evidence, that quality was engineered into it from the start.

OmniCampus is a **campus e-bike service**. A specialised operator, Rodavia Mobility, runs a fleet of e-bikes for a university, the University of Vale Sereno (UVS), under a contract with service levels. Students and staff find bikes on a map of charging terminals and use them in two ways:

- **Short reservations:** a bike for up to two hours, taken at one terminal and returned at any other.
- **Rental plans:** a bike reserved for the same person for one month, a semester or a year.

Plan bikes are scarce, so they are allocated through a **waiting list with priority rules** set by the university. **Fines** keep the service fair: overtime, late return, repeated no-shows and damage. The operator maintains the fleet within the SLA, helped by telemetry from the bikes. The university's Mobility Office sets the rules of use and follows the service through KPIs.

All company, institution and person names in this report are fictional.

### 1.2 Known limitations

Out of scope by decision, as set by the assignment guidelines:

- invoicing the institutional client (B2B billing);
- real bikes, docks or IoT hardware: telemetry comes from a simulator;
- native mobile apps: the web UI is responsive;
- real payments: no money moves.

Limitations of the delivered version:

- **Payments run in a sandbox.** The deployed application uses Stripe in test mode, so only test cards work and no money moves. Local runs and most tests use a gateway simulated inside the platform, where the card token decides the answer (authorised, declined, no answer or unavailable); it keeps its answers in memory, so after a restart it no longer knows the charges it answered before;
- **SLO5 has no load run yet.** The telemetry lag is measured by the platform, but not with 100 bikes sending a reading every 5 seconds;
- **Business KPIs omit contested fines.** `GET /api/kpis/business` reports fines issued, total amount and paid count (`SCRUM-83`), but does not yet count contested fines (`SCRUM-63`); pending and decided contests remain available in the client manager's contests queue (`GET /api/fines/contests`);
- **Availability is measured from the first deployment of the observability stack.** Prometheus and the blackbox exporter probe `/actuator/health` every 30 s from that deployment onwards (2026-12-18), so the part of SLO7's evaluation period from 1 December to that date has no samples;
- **The alert rules have no external notification channel.** Grafana evaluates and displays them and the team follows them in Grafana;
- **The deployed application answers over HTTP only,** on port 80 through the nginx reverse proxy (with Grafana at `/grafana/`), with demo data and one instance.

### 1.3 References and resources

| Component or reference | Used for |
|---|---|
| Spring Boot 4, Spring Security, Spring Data JPA, Flyway | Backend, security, persistence, schema migrations |
| PostgreSQL 16 | Database |
| Eclipse Mosquitto (MQTT) and Eclipse Paho client | Telemetry between the fleet simulator and the platform |
| Stripe (test mode), Stripe Java SDK and Stripe Elements | Payment sandbox of the deployed application and its card form |
| React, Vite, Leaflet with OpenStreetMap tiles | Web UI and the terminal map |
| springdoc-openapi | API documentation (Swagger UI) |
| Testcontainers, Cucumber, Playwright, axe-core, k6 | Integration, BDD, end-to-end, accessibility and load tests |
| nginx, Prometheus, blackbox exporter and Grafana | Reverse proxy, SLO metrics scraping, availability probe and dashboards |
| SonarQube Cloud, CodeQL, Trivy, Lighthouse and Xray | Static analysis, code and dependency scanning, accessibility audit and requirements traceability |
| J. Grudin and J. Pruitt, "Personas, participatory design and product development", PDC 2002 | Personas and scenarios |

---

## 2 Product concept and requirements

### 2.1 Vision statement

Universities want students and staff to make short trips by bike instead of by car, but few want to own and maintain a fleet. With OmniCampus, the university contracts the bikes and their management as a service, and its community gets bikes that are easy to find, fairly allocated and reliably maintained.

The product addresses three problems:

1. **Finding a usable bike.** A user does not know where a bike is free, or whether its battery is charged. OmniCampus shows the campus terminals on a map, with the bikes available at each one, their battery and the free docks. Bikes charge while docked, and a bike below the battery threshold is not offered.
2. **Allocating scarce bikes fairly.** Many more people want a bike for the whole semester than there are bikes. OmniCampus offers rental plans of one month, a semester or a year. When no plan bike is free, users join a waiting list ordered by priority tiers that the university defines, such as reduced mobility, social support or distance from campus. Users can see their position in the list at any time, and each offer is valid for 48 hours.
3. **Keeping the service fair and under control.** Shared bikes must come back on time, and the university must be able to verify the service. Fines for overtime, late return, repeated no-shows and damage are applied automatically and can be contested. The operator works against the SLA, with tickets opened automatically from faults reported by telemetry. The client sets the rules of use and checks KPIs computed from recorded activity.

Compared with public bike-sharing systems, OmniCampus serves a closed community and combines shared short trips with long rentals. In long rentals, the allocation rules matter as much as the bikes. The concept was inspired by the University of Aveiro's UAUbike programme, which lends bicycles to the academic community. The team defined the epics in its first meeting: the bike and terminal map, bike reservation (short reservations, charging terminals, rental plans and the waiting list), fines, and user accounts. The epics for the operator, the client and telemetry come from the common MVP core of the assignment.

### 2.2 Personas and scenarios

The full personas and scenarios are in [requirements/personas-and-scenarios.md](requirements/personas-and-scenarios.md). This is a summary.

| Persona | Actor | Main goal |
|---|---|---|
| **Inês Carvalho**, 20, Biology student on a social support grant, living 4 km away | End user, rental plan | A bike for the whole semester at a predictable cost, through a fair waiting list |
| **Tomás Ribeiro**, 34, postdoctoral researcher who arrives by train | End user, short reservations | A charged bike at the nearest terminal in under a minute, and somewhere to dock it |
| **Sofia Martins**, 41, fleet operations manager at Rodavia | Service operator | Availability above 90 % and no SLA breaches |
| **Bruno Matias**, 27, field technician | Operator (technician) | Know what to fix next, and close jobs in seconds |
| **Helena Duarte**, 52, head of the UVS Mobility Office | Client manager | Set the rules herself and verify the contract with data |

| Scenario | Summary | Core value |
|---|---|---|
| S1 Inês gets a bike for the semester | No plan bike is free, so Inês joins the waiting list. Her verified grant puts her in tier 1. She receives an offer, pays the plan and the deposit, and the bike is reserved for her until the end of the semester. | Fair and transparent allocation |
| S2 Tomás rides between terminals and comes back late | Tomás finds a charged bike on the map and rides to the library. Later he reserves a cargo bike, finds a full terminal, is pointed to the nearest free dock, and pays an overtime fine. | Dependable short trips |
| S3 Charging and faults within the SLA | Docked bikes charge overnight, and a dock that stops charging is flagged. A brake fault reported by telemetry opens a high-severity ticket, which is assigned and closed in under two hours. | Maintenance against the SLA |
| S4 Fines at the end of the semester | A late return is fined from the deposit and the rest is refunded. A third no-show is fined, and the unpaid fine blocks new reservations. A contested damage fine is cancelled. | Predictable fines |
| S5 Helena tunes the rules | Helena checks availability and SLA compliance, shortens the maximum reservation, restricts cargo bikes to staff and changes the plan prices. | The client controls the policy |

### 2.3 Project roadmap and priorities

The product backlog has 9 epics and 50 user stories, estimated at 198 story points: the 46 stories (164 points) planned at the start, each assigned to the business rules it implements (section 2.4), and 4 stories (34 points) for the web UI and its design system, added in December. All are in Jira, with the acceptance criteria of the core stories written as Gherkin scenarios. The backlog is in [requirements/epics-and-user-stories.md](requirements/epics-and-user-stories.md).

| Epic | Jira | Stories | Points |
|---|---|---|---|
| Bike and terminal map | SCRUM-33 | 4 | 14 |
| Bike reservation (short reservations, charging terminals, rental plans, waiting list) | SCRUM-34 | 13 | 49 |
| Fines | SCRUM-35 | 7 | 25 |
| User accounts | SCRUM-36 | 6 | 17 |
| Fleet and terminal management | SCRUM-37 | 5 | 19 |
| Maintenance and SLA | SCRUM-38 | 5 | 14 |
| Fleet telemetry integration | SCRUM-39 | 3 | 13 |
| Client backoffice: rules and KPIs | SCRUM-40 | 3 | 13 |
| Web UI and design system (Salt Line) | SCRUM-686 | 4 | 34 |

Indicative plan per iteration. Priorities follow business value: stories marked *Must* are built first, and *Should* and *Could* stories move to a later iteration if the velocity is lower than planned.

| Iteration | Focus | Main features delivered |
|---|---|---|
| I1 (10 Nov) | Concept and skeleton | Personas, scenarios and backlog; architecture; walking skeleton built by CI |
| I2 (17 Nov) | First core stories | Registration, login and roles; register terminals and bikes; available bikes per terminal; reserve a bike; fleet simulator and telemetry ingestion |
| I3 (24 Nov) | Reservations and plans | Terminal map; start and end rides; charging and battery threshold; bike lifecycle; subscribe to a rental plan; waiting list with priority; maintenance tickets |
| I4 (1 Dec) | Payments and fines | Plan and deposit payment; offers from the waiting list; overtime, late-return and no-show fines; unpaid fines block; rules of use; user dashboard |
| I5 (8 Dec) | Backoffice and stabilisation | KPIs and technology metrics; SLA alerts; damage fines and contests; fleet dashboard; end of plans; fixes |

The Jira timeline shows the epics and the sprints. The bars of each epic follow the iterations of its stories: an epic gets a bar once its stories are planned into a sprint, so the bars grow as each iteration is planned.

![Jira timeline of the epics, 17 November 2026](images/jira-timeline.png)

*Figure 1: Jira timeline at the start of I2. Only the epics with stories in Sprint 2 have a bar so far.*

### 2.4 Business rules

The business rules are the policy the product enforces. Every user story is assigned to the business rules it implements, and its acceptance criteria are derived from them; the assignment is recorded in each Jira story (description and a label per rule) and in [requirements/epics-and-user-stories.md](requirements/epics-and-user-stories.md). Rules marked as configurable in that document have default values that the client manager can change at runtime (BR-33).

| ID | Area | Rule | Stories (Jira) |
|---|---|---|---|
| BR-01 | Accounts | Only emails of the domains allowed by the client can register (default `uvs.example` and `ua.pt`; the tests and Gherkin scenarios use only `uvs.example`). | SCRUM-64 |
| BR-02 | Accounts | Each feature is available only to the roles allowed to use it (end user, operator, technician, client manager, admin); end users see only their own data. | SCRUM-65, SCRUM-66, SCRUM-68, SCRUM-69 |
| BR-03 | Accounts | A priority claim (reduced mobility, social support grant, distance > 3 km) counts only after the client manager verifies it; the claim itself is visible only to the user and the client manager. | SCRUM-55, SCRUM-67 |
| BR-04 | Availability | A bike is offered for use only if it is AVAILABLE, its battery is at or above the threshold (default 20 %), its telemetry is less than 5 minutes old, it is not held by a rental plan, and its type is allowed for the user's group. | SCRUM-41, SCRUM-42, SCRUM-43, SCRUM-44, SCRUM-45, SCRUM-49, SCRUM-50, SCRUM-73 |
| BR-05 | Availability | A bike can only be docked at an active terminal with a free dock and below the terminal's allowed capacity. | SCRUM-42, SCRUM-44, SCRUM-47, SCRUM-74 |
| BR-06 | Short reservations | A short reservation lasts at most the maximum duration (default 120 minutes), cannot start in the past and starts at most the maximum lead time ahead (default 24 hours). | SCRUM-45 |
| BR-07 | Short reservations | A user has at most one active short reservation or ride at a time. | SCRUM-45, SCRUM-46 |
| BR-08 | Short reservations | A bike has at most one active reservation or ride at a time, even under concurrent requests. | SCRUM-45, SCRUM-46 |
| BR-09 | Short reservations | A reservation not started within 15 minutes of its start time expires as a NO_SHOW and releases the bike; a reservation can be cancelled without penalty before its start time. | SCRUM-48, SCRUM-59 |
| BR-10 | Charging | Docked bikes charge; a dock whose bike's battery has not risen for 60 minutes while below 100 % is flagged as not charging. | SCRUM-43, SCRUM-49, SCRUM-73, SCRUM-80 |
| BR-11 | Rental plans | Plans are MONTH (30 days, 15.00 EUR), SEMESTER (until the end of the current semester, 60.00 EUR) and YEAR (until the end of the academic year, 100.00 EUR). | SCRUM-51 |
| BR-12 | Rental plans | A user has at most one active plan or one waiting-list request at a time. | SCRUM-51, SCRUM-54 |
| BR-13 | Rental plans | During an active plan the bike is held for its holder only, also while it is docked. | SCRUM-46, SCRUM-51 |
| BR-14 | Rental plans | A plan becomes active only after the plan price and a refundable deposit (default 50.00 EUR) are paid. | SCRUM-52, SCRUM-56 |
| BR-15 | Rental plans | A plan can be renewed in its last 7 days only if no applicant with a higher priority is waiting for that bike type; ending a plan early refunds the deposit but not the price. | SCRUM-53 |
| BR-16 | Waiting list | Priority tiers: 1 reduced mobility or social support grant; 2 student living more than 3 km from campus; 3 other student; 4 staff. | SCRUM-55, SCRUM-67 |
| BR-17 | Waiting list | The list is ordered by tier, then by time of request; the length of the plan asked for does not matter; an offer is made only for the bike type requested. | SCRUM-55, SCRUM-86 |
| BR-18 | Waiting list | An offer is valid for 48 hours; when it expires or is declined, the next applicant receives the offer. | SCRUM-56, SCRUM-86 |
| BR-19 | Fines | Overtime on a short ride is fined 0.50 EUR per started 15 minutes, capped at 10.00 EUR per ride. | SCRUM-47, SCRUM-57 |
| BR-20 | Fines | A late plan return is fined 2.00 EUR per day, limited to the deposit and taken from it; after 30 days the deposit is forfeited and the plan is flagged NOT_RETURNED. | SCRUM-53, SCRUM-58 |
| BR-21 | Fines | The third no-show within 30 days, and each one after it, is fined 2.00 EUR; the user is warned after the second. | SCRUM-59 |
| BR-22 | Fines | Damage found at inspection is fined from the client's price list, charged to the last user of the bike, and taken from the deposit first for plan bikes. | SCRUM-60 |
| BR-23 | Fines | A user with an unpaid fine cannot reserve, start a ride, subscribe to a plan or join the waiting list; a ride in progress is never interrupted. | SCRUM-45, SCRUM-46, SCRUM-54, SCRUM-62 |
| BR-24 | Fines | A fine can be contested within 7 days; it does not block the user while under review; the client manager decides. | SCRUM-63 |
| BR-25 | Payments | A payment is never charged twice: every charge and refund carries an idempotency key, also on retries after a timeout. | SCRUM-52, SCRUM-61 |
| BR-26 | Fleet | The bike lifecycle follows the state diagram: new bikes start in MAINTENANCE; activation requires no open ticket; bikes in use or reserved cannot be retired; retired bikes never return to service. | SCRUM-71, SCRUM-72, SCRUM-76, SCRUM-78 |
| BR-27 | Fleet | Terminal names and bike frame numbers are unique; a terminal has at least one dock; a terminal holding bikes cannot be deactivated. | SCRUM-70, SCRUM-71 |
| BR-28 | Fleet | Only AVAILABLE or MAINTENANCE bikes can be relocated; a bike in transit cannot be reserved. | SCRUM-74 |
| BR-29 | Maintenance | Tickets have an SLA deadline by severity: HIGH 8 hours (brakes, lock, safety reports), NORMAL 48 hours; repeated faults with the same code do not open a second ticket while one is open. | SCRUM-75, SCRUM-76, SCRUM-82 |
| BR-30 | Maintenance | A ticket with less than 25 % of its SLA time left is AT_RISK; a ticket past its deadline is BREACHED and stays so. | SCRUM-73, SCRUM-79 |
| BR-31 | Maintenance | Tickets are assigned only to technicians, and only the assigned technician closes a ticket; closing it returns the bike to service if no other ticket is open. | SCRUM-77, SCRUM-78 |
| BR-32 | Telemetry | Telemetry for unknown bikes, with invalid payloads or older than the last reading is discarded and counted, without stopping ingestion. | SCRUM-81 |
| BR-33 | Client rules | Rule changes are validated, apply only to new reservations and plans, and are recorded with the old value, the new value, the author and the time. | SCRUM-84 |
| BR-34 | Client rules | KPIs and metrics are computed from recorded events, never typed in; the contractual availability target is 90 %. | SCRUM-83, SCRUM-85 |

---

## 3 Conceptual model of the domain

The product manages the concepts below. The diagram is a logical model with the main attributes, not a database schema.

```mermaid
classDiagram
    direction LR
    class User {
        email
        fullName
        role
        group
        enabled
    }
    class PriorityClaim {
        criterion
        status
        verifiedAt
    }
    class Terminal {
        name
        location
        active
        allowedCapacity
    }
    class Dock {
        number
        chargingStatus
    }
    class Bike {
        frameNumber
        type
        usage
        state
        batteryPct
        charging
        lastTelemetryAt
    }
    class Reservation {
        start
        end
        status
    }
    class Ride {
        startedAt
        endedAt
        overtimeMinutes
    }
    class RentalPlan {
        planType
        startDate
        endDate
        price
        status
    }
    class WaitingListRequest {
        planType
        bikeType
        priorityTier
        requestedAt
        status
    }
    class Offer {
        createdAt
        expiresAt
        status
    }
    class Payment {
        amount
        purpose
        status
        idempotencyKey
        gatewayReference
    }
    class Deposit {
        amount
        status
    }
    class Fine {
        type
        amount
        reason
        status
    }
    class FineContest {
        reason
        decision
    }
    class MaintenanceTicket {
        severity
        faultCode
        openedAt
        deadline
        status
        resolution
        closedAt
    }
    class Rule {
        key
        value
        changedBy
        changedAt
    }

    User "1" --> "0..*" PriorityClaim : declares
    Terminal "1" *-- "1..*" Dock
    Dock "1" --> "0..1" Bike : holds
    User "1" --> "0..*" Reservation
    Reservation "0..*" --> "1" Bike
    Reservation "1" --> "0..1" Ride : starts
    User "1" --> "0..*" Ride
    Ride "0..*" --> "1" Bike
    Ride "0..*" --> "1" Terminal : from
    Ride "0..*" --> "0..1" Terminal : to
    User "1" --> "0..*" RentalPlan
    RentalPlan "0..*" --> "1" Bike : holds
    RentalPlan "1" --> "1" Deposit
    User "1" --> "0..*" WaitingListRequest
    WaitingListRequest "1" --> "0..*" Offer
    Offer "0..*" --> "1" Bike
    Offer "1" --> "0..1" RentalPlan : accepted as
    User "1" --> "0..*" Fine
    Fine "0..*" --> "0..1" Ride
    Fine "0..*" --> "0..1" RentalPlan
    Fine "1" --> "0..1" FineContest
    Payment "0..*" --> "0..1" Fine : pays
    Payment "0..*" --> "0..1" RentalPlan : pays
    Bike "1" --> "0..*" MaintenanceTicket
    MaintenanceTicket "0..*" --> "0..1" User : assigned technician
```

- **Bike `usage`** says whether a bike serves short reservations or rental plans. The operator can move bikes between the two pools.
- **Rules** hold the values the client manager can change: maximum short reservation, battery threshold, plan prices, deposit, fine amounts, the academic calendar and the user groups allowed per bike type. Every change is recorded.
- **Priority tier** is derived from the user's verified priority claims and group, and is stored on the waiting-list request when it is made.
- **Telemetry readings** are not kept as domain entities. Each reading updates the bike's last known battery, charging flag, position and lock state.

### Bike lifecycle

The bike lifecycle drives both the business logic and its tests. The operator commands are *activate*, *deactivate* and *retire*. Every other transition is caused by a reservation, a ride, a rental plan or a maintenance ticket.

```mermaid
stateDiagram-v2
    [*] --> MAINTENANCE : registered
    MAINTENANCE --> AVAILABLE : activate, no open ticket
    AVAILABLE --> MAINTENANCE : deactivate or ticket opened
    AVAILABLE --> RESERVED : short reservation, offer or plan
    RESERVED --> AVAILABLE : cancelled, no-show or offer expired
    RESERVED --> MAINTENANCE : plan ended, waiting for the operator's inspection
    RESERVED --> IN_USE : ride started
    IN_USE --> AVAILABLE : ride ended at a terminal
    IN_USE --> RESERVED : plan holder docks the bike
    IN_USE --> MAINTENANCE : ride ended with a ticket pending
    AVAILABLE --> RETIRED : retire
    MAINTENANCE --> RETIRED : retire
    RETIRED --> [*]
```

A bike in the state AVAILABLE is offered to users only if its battery is at or above the reservation threshold (20 % by default) and its telemetry is less than 5 minutes old. Charging is a property of a docked bike, not a state of its lifecycle.

Three other lifecycles carry business rules and are tested in the same way:

- **Waiting-list request:** WAITING, then OFFERED, then ACTIVE (when the offer is accepted and the plan paid). It can also end as EXPIRED (offer not answered in 48 hours) or WITHDRAWN (the user leaves the list).
- **Fine:** UNPAID, then PAID. While an unpaid fine is contested it is CONTESTED, and neither blocks the user nor is charged; a paid one stays PAID. A rejected contest leaves it as it was, and an accepted one ends it as CANCELLED, or as REFUNDED when it was paid.
- **Maintenance ticket:** OPEN, then ASSIGNED, then CLOSED. Independently of its status, a ticket is flagged AT_RISK when less than 25 % of its SLA time is left and BREACHED when its deadline passes.

---

## 4 Architecture notebook

### 4.1 Key requirements and constraints

| # | Driver | Consequence for the architecture |
|---|---|---|
| D1 | The platform reads the fleet simulator through one integration interface, and a simulator provided by the teaching team must be able to replace the team's own | Telemetry enters through a port; one adapter knows the broker and the message format |
| D2 | Payments go to a payment sandbox | Payments leave through a port; one adapter per gateway: Stripe in test mode for the deployed application, and a simulated one whose answers the tests choose |
| D3 | Telemetry keeps arriving while users reserve bikes | Ingestion is asynchronous and off the request path; it only updates the last known state of a bike and raises domain events |
| D4 | Two users may try to reserve the same bike at the same moment | Consistency is enforced by the database (optimistic locking and a uniqueness constraint), not in memory |
| D5 | Many rules depend on time: no-shows, offer expiry, plan end dates, late-return fines, SLA deadlines | One injectable clock, and scheduled jobs that call ordinary services, so the rules can be tested without waiting |
| D6 | The client changes the rules of use at runtime | Rules are data, read through one module; there are no rule values in the code |
| D7 | Five kinds of user with different interfaces, one small team and five weeks | One web application with role-based areas over one REST API; a modular monolith instead of microservices |
| D8 | Every practice must be backed by tests: unit, integration, BDD, end-to-end and load | Ports and module boundaries keep the business logic testable in isolation, and every external system can be replaced by a test double |

The architectural characteristics that matter most are, in order: **testability**, **data consistency** (reservations, plans and payments), **interoperability** (simulator and payment sandbox), **performance** of the frequent flows (SLOs below) and **deployability**.

The assignment sets these constraints: Spring Boot and Java 21, a web UI, a deployment that the teaching staff can reach, and the simulator in its own container.

### 4.2 Non-functional requirements and SLOs

The team commits to the following Service Level Objectives. They cover the flows that users feel most (finding and reserving a bike), the consistency rule that matters most (one bike, one user), and the integration that keeps the fleet state true (telemetry).

| ID | Objective | Metric and target | Verified by |
|---|---|---|---|
| SLO1 | Reserving a bike is fast under normal load | p95 latency of `POST /api/reservations` < 500 ms, with 50 concurrent users | k6 test with thresholds |
| SLO2 | The map loads quickly | p95 latency of `GET /api/terminals` (with availability) < 300 ms, with 100 concurrent users | k6 test with thresholds |
| SLO3 | The core API does not fail under normal load | Share of 5xx responses < 1 % in the SLO1 and SLO2 runs | k6 thresholds on `http_req_failed` |
| SLO4 | No bike is ever reserved twice | 0 double reservations when 50 users reserve the same bike at once | k6 scenario plus an integration test with concurrent requests |
| SLO5 | Telemetry is processed promptly | Lag between a reading's timestamp and the bike state update < 5 s, at 20 readings per second (100 bikes) | Simulator load run, with the lag metric exposed by the platform |
| SLO6 | Fines are computed on time | Fines from rides and plans that ended are created within 1 minute | Integration test with a controlled clock |
| SLO7 | The service is up during the evaluation period | ≥ 99 % of health checks succeed, measured every 30 s from 1 December to the presentation | Prometheus probe of `/actuator/health`, with an alert in Grafana |

*SLO7 measurement note:* the probe is measured from the first deployment of the observability stack (2026-12-18), so the figures cover from that date to the presentation (1.2).

**Load model.** The targets are sized for the campus: 5 terminals, 120 bikes and about 3,000 registered users, of whom at most a few hundred are active in the morning peak. 50 users reserving at the same moment, and 100 users loading the map, are therefore well above the expected peak. The telemetry rate assumes 100 bikes sending one reading every 5 seconds.

**Test conditions.** The k6 tests run against the deployed application on the VM, loaded with the seed data (terminals, bikes and users of every role). Each run ramps up for 1 minute and then holds the load for 3 minutes. The tests are not run on every build: they run on demand and before each iteration checkpoint from I4 onwards, and their results are kept with the pipeline run. The thresholds in the k6 scripts are the targets above, so a run that misses a target fails:

```javascript
export const options = {
  thresholds: {
    'http_req_duration{name:reserve}': ['p(95)<500'],   // SLO1
    'http_req_duration{name:terminals}': ['p(95)<300'], // SLO2
    http_req_failed: ['rate<0.01'],                     // SLO3
    double_reservations: ['count==0'],                  // SLO4, custom counter
  },
};
```

**Metrics in production.** The platform exposes the same measures through Spring Boot Actuator and Micrometer, so they can also be followed outside the tests: `http.server.requests` for latency and errors (SLO1 to SLO3), and a custom `omnicampus.telemetry.lag` timer for telemetry lag (SLO5). These feed the technology metrics of the client backoffice (SCRUM-85) and, through the Prometheus deployed on the VM (D6), the Grafana dashboards.

Other non-functional requirements:

- **Security:** authentication with tokens; role-based access on every endpoint; users see only their own data. Secrets (database, JWT, demo password) come from the environment and are never stored in the repository.
- **Privacy:** priority claims (reduced mobility, social support) are visible only to the user and the client manager. Other roles see only the resulting tier. Test and demo data are synthetic.
- **Accessibility:** the web UI is usable with a keyboard and a screen reader. The map has an accessible list view with the same information.
- **Usability on mobile:** the end-user and technician screens work on a phone browser.

### 4.3 Architecture view

#### System architecture

The architecture is a **modular monolith with ports and adapters**. A single deployable platform is split into modules by business capability. External systems are reached only through ports, each implemented by one replaceable adapter.

```mermaid
flowchart TB
    UI["Web application<br/>end user, operator, technician, client, admin"]
    OD["Open-data consumers (optional)"]

    subgraph PLATFORM["OmniCampus platform"]
        API["REST API<br/>authentication and role checks"]
        subgraph MODULES["Business modules"]
            direction LR
            IDN["identity"]
            FLT["fleet"]
            RES["reservations"]
            PLN["plans"]
            PAY["payments"]
            MNT["maintenance"]
            POL["policy"]
            KPI["analytics"]
        end
        TP["Telemetry port"]
        PP["Payment port"]
        DB[("Database")]
    end

    SIM["Fleet simulator"]
    MQ{{"Message broker"}}
    PSB["Payment sandbox"]

    UI -->|"HTTP, JSON"| API
    OD -.-> API
    API --> MODULES
    MODULES --> DB
    SIM -->|"MQTT publish"| MQ
    MQ -->|"MQTT subscribe"| TP
    TP --> FLT
    PAY --> PP
    PP -->|"charge, refund, status"| PSB
```

| Module | Responsibility |
|---|---|
| `identity` | Accounts, roles, user groups, priority claims and their verification |
| `fleet` | Terminals and docks, bikes and their lifecycle, charging, last known telemetry, whether a bike can be reserved |
| `reservations` | Short reservations and rides; no-shows; overtime |
| `plans` | Rental plans, the waiting list, priority order and offers |
| `payments` | Plan payments, deposits, fines, refunds, contests; blocking users with unpaid fines |
| `maintenance` | Tickets, assignment to technicians, SLA deadlines and flags |
| `policy` | The rules of use and their audit trail |
| `analytics` | KPIs and metrics, computed from recorded events (read-only) |

Modules call each other only through their service interfaces, never through another module's data. Where a direct call would create a dependency cycle, they react to domain events instead. For example, `reservations` publishes *ride ended* and `payments` creates the overtime fine; `fleet` publishes *fault reported* and `maintenance` opens a ticket; `plans` publishes *plan bike released* and the waiting list makes the next offer.

#### Platform containers and components

The deployment units, and the components inside the OmniCampus platform with their implementation technologies:

```mermaid
flowchart TB
    U["End user, operator, technician,<br/>client manager, admin<br/>(web browser)"]
    OD["Open-data consumers<br/>(optional)"]

    subgraph HOST["Deployment host: VM, Docker Compose"]
        direction TB
        subgraph APPC["app container: OmniCampus platform, Spring Boot 4 on Java 21, one executable jar"]
            direction TB
            SPA["React SPA<br/>static resources served by Spring"]
            SEC["Security filter chain<br/>Spring Security, JWT validation, role checks"]
            CTRL["REST controllers<br/>one per resource, DTOs, Bean Validation"]
            SVC["Application services<br/>one per module, transactional use cases"]
            DOM["Domain model<br/>entities, bike state machine,<br/>fine and priority rules"]
            EVT["Domain events<br/>Spring application events"]
            JOBS["Scheduled jobs<br/>no-shows, offer expiry,<br/>late returns, SLA flags"]
            REPO["Repositories<br/>Spring Data JPA, Hibernate"]
            FLY["Flyway<br/>schema migrations"]
            MQA["Telemetry adapter<br/>Spring Integration MQTT, Eclipse Paho"]
            PAYA["Payment adapter<br/>timeout, retry, Stripe or simulated"]
            ACT["Actuator and Micrometer<br/>health, Prometheus metrics"]
        end
        DB[("db container<br/>PostgreSQL 16")]
        MQ{{"mqtt container<br/>Eclipse Mosquitto"}}
        SIM["simulator container<br/>fleet simulator, Java"]
        OBS["nginx proxy, prometheus,<br/>blackbox exporter, grafana"]
    end
    STRIPE["Stripe<br/>test mode"]

    U -->|HTTP| SPA
    SPA -->|"REST, JSON, Bearer JWT"| SEC
    OD -->|"public read endpoints"| SEC
    SEC --> CTRL
    CTRL --> SVC
    JOBS --> SVC
    SVC --> DOM
    SVC --> REPO
    SVC <-->|"publish and listen"| EVT
    REPO -->|JDBC| DB
    FLY -->|"migrate at start-up"| DB
    SIM -->|"publish fleet/..."| MQ
    MQ -->|"subscribe fleet/#"| MQA
    MQA -->|TelemetryPort| SVC
    SVC -->|PaymentPort| PAYA
    PAYA -->|"HTTPS, idempotency keys"| STRIPE
    SPA -->|"card form, Stripe Elements"| STRIPE
    OBS -->|"scrape /actuator/prometheus, probe /actuator/health"| ACT
```

**Inside the OmniCampus platform.** Each component below is a Spring layer or bean family; the business modules above cut across the controller, service, domain and repository layers.

| Component | Technology | Responsibility |
|---|---|---|
| React SPA | React 18, TypeScript, Vite, React Router, Leaflet with OpenStreetMap tiles | Web UI with role-based areas (user, operator and technician, client, admin). Built by Vite and copied into the jar as static resources; Spring serves it at `/` |
| Security filter chain | Spring Security, jjwt | Validates the JWT on every request, loads the user's role, rejects anonymous (401) and forbidden (403) calls; issues tokens at login |
| REST controllers | Spring Web MVC, Bean Validation | One controller per resource collection (`/api/terminals`, `/api/reservations`, ...). Validate input DTOs and map them to service calls; no business logic |
| Error handling | `@RestControllerAdvice`, Problem Details (RFC 9457) | Turns domain exceptions (bike not available, unpaid fines, rule violated) into consistent HTTP errors |
| API documentation | springdoc-openapi, Swagger UI | OpenAPI description generated from the controllers, served at `/swagger-ui.html` |
| Application services | Spring services, `@Transactional` | One service per module; each use case is one transaction; enforce the business rules and call ports |
| Domain model | Plain Java (entities, value objects, enums) | Bike state machine, availability check (BR-04), fine calculators, waiting-list ordering; no Spring dependencies, so it is unit-tested directly |
| Domain events | Spring `ApplicationEventPublisher`, `@TransactionalEventListener` | Decouple modules: *ride ended* creates fines, *fault reported* opens tickets, *plan bike released* makes the next offer; listeners run after the transaction commits |
| Scheduled jobs | Spring `@Scheduled`, injected `java.time.Clock` | Expire no-shows and offers, apply late-return fines, flag tickets at risk or breached; each job only calls application services |
| Repositories | Spring Data JPA, Hibernate | Persistence per module; optimistic locking (`@Version`) on bikes for concurrent reservations |
| Schema migrations | Flyway | Versioned SQL migrations applied at start-up; seed data only in a separate profile |
| Telemetry adapter | Spring Integration MQTT (Eclipse Paho client) | Subscribes to `fleet/#`, validates and converts messages, and calls the telemetry port; the only code that knows MQTT |
| Payment adapter | Stripe Java SDK (`StripePaymentGateway`) and plain Java (`RetryingPaymentGateway`, `SimulatedPaymentGateway`) | Implements the payment port: card registration, charge, refund and status, with idempotency keys. `PAYMENTS_PROVIDER` chooses Stripe or the simulated gateway. It puts a deadline on every call and retries only a failure that did not take the charge; the only code that knows the gateway |
| Monitoring endpoints | Spring Boot Actuator, Micrometer Prometheus registry | `/actuator/health` for probes and deployment checks; `/actuator/prometheus` with request latency, error rate and the telemetry lag timer (SLOs) |

#### Modules interaction

Core flow: a short ride, from telemetry to an overtime fine.

```mermaid
sequenceDiagram
    actor User as End user
    participant API as REST API
    participant Res as reservations
    participant Fleet as fleet
    participant Pol as policy
    participant Pay as payments
    participant PSB as Payment sandbox
    participant Sim as Simulator via broker

    Sim-)Fleet: telemetry (battery 64 %, docked at Library)
    User->>API: POST /api/rides (bike, immediate use)
    API->>Res: start ride
    Res->>Pol: maximum duration
    Res->>Fleet: take bike for use
    Note over Fleet: checks state, battery and fresh telemetry,<br/>then changes the state with optimistic locking
    Fleet-->>Res: bike IN_USE
    Res-->>User: 201 ride started
    Sim-)Fleet: telemetry (moving, battery 58 %)
    User->>API: PATCH /api/rides/{id} (end at Engineering)
    API->>Res: end ride
    Res->>Fleet: dock bike at terminal
    Note over Fleet: rejected if the terminal is full
    Fleet-->>Res: bike AVAILABLE
    Res-)Pay: ride ended (30 min overtime)
    Pay->>PSB: charge 1.00 EUR with idempotency key
    PSB-->>Pay: authorised
    Res-->>User: 200 ride closed, fine 1.00 EUR
```

#### External integrations

| Integration | Interface and protocol | Adapter | How it is tested |
|---|---|---|---|
| Fleet simulator | MQTT. Topic `fleet/{bikeId}/telemetry` carries bike id, timestamp, battery, charging flag, position or terminal, and lock state. Topic `fleet/{bikeId}/events` carries fault events with a code | MQTT adapter behind the telemetry port. It validates and converts messages, and drops unknown bikes, malformed payloads and out-of-order readings | Unit tests of the conversion; an integration test with a broker in Testcontainers; business scenarios run with an in-memory adapter to prove the port can be replaced |
| Payment sandbox | Stripe in test mode, over HTTPS: Customers, PaymentMethods, PaymentIntents and Refunds, with idempotency keys. The card is typed in Stripe Elements, so the platform only receives a payment method id. Local runs and most tests use a simulated gateway instead, where the card token decides the answer: `tok_invalid` is refused, `tok_declined`, `tok_timeout_once` and `tok_unavailable` fail as their names say, and any other token is authorised | Two adapters behind the payment port, chosen by configuration | Stripe adapter against a WireMock stub of its endpoints; unit tests of the timeout, the retry and the simulated answers; integration tests of authorised, declined, unanswered and failed charges, the reconciliation sweep, and one charge per idempotency key (BR-25) |
| Identity provider | Not used. Accounts are local, limited to the university's email domain | — | — |
| GBFS feed | Not planned for the MVP. It may be added as an extension | — | — |

### 4.4 Deployment view

The application runs on a virtual machine provided by the teaching staff at <http://deti-tqs-07.ua.pt/>. The platform has been deployed by the pipeline since 2026-12-14; the observability stack is measured from its first deployment, on 2026-12-18. Deployments are made by a GitHub Actions **self-hosted runner** installed on the VM, which pulls work from GitHub, so GitHub never has to connect to the VM. An nginx reverse proxy publishes port 80 and serves the platform and Swagger UI at `/` and Grafana at `/grafana/`; Prometheus and the blackbox exporter have no published ports, but their aggregate metrics are queryable through Grafana. The setup is in [deployment.md](deployment.md).

```mermaid
flowchart TB
    DEV["Developer"] -->|"pull request"| GH["GitHub repository"]
    GH --> CI["GitHub Actions<br/>build, tests, quality gate"]
    CI -->|"on main: push images"| REG["GitHub Container Registry"]

    subgraph HOST["VM provided by the teaching staff, Docker Compose"]
        direction LR
        RUN["GitHub Actions<br/>self-hosted runner"]
        PROXY["nginx reverse proxy<br/>port 80, the only published port"]
        APP["app<br/>Spring Boot API and React SPA<br/>port 8080, internal"]
        DB[("db<br/>PostgreSQL 16<br/>port 5432, internal")]
        MQ{{"mqtt<br/>Eclipse Mosquitto<br/>port 1883, internal"}}
        SIM["simulator<br/>Java service"]
        PROM["prometheus<br/>internal"]
        BB["blackbox-exporter<br/>internal"]
        GRAF["grafana<br/>port 3000, internal"]
        PROXY -->|"/"| APP
        PROXY -->|"/grafana/"| GRAF
        APP --> DB
        SIM --> MQ
        MQ --> APP
        PROM --> APP
        PROM --> BB
        BB -->|"probe /actuator/health every 30 s"| APP
        GRAF --> PROM
        RUN -->|"compose pull and up"| APP
    end

    CI -->|"on main: deploy job"| RUN
    REG -->|"pull images"| RUN
    USERS["Users and teaching staff"] -->|HTTP| PROXY
```

- **Infrastructure as code:** `docker-compose.yml` describes the services. The production override adds the image tags, the secrets taken from the environment, the nginx reverse proxy and the observability services (Prometheus, blackbox exporter and Grafana); only the proxy's port 80 is published, while the database, the MQTT broker, Prometheus and the blackbox exporter have no published ports.
- **Continuous delivery:** a merge to `main` builds and publishes the images, and a deploy job running on the self-hosted runner pulls them, restarts the services and checks `/actuator/health` through the proxy, the web page, a demo login and the terminals; if a check fails it goes back to the last version that passed. Flyway migrates the schema on start-up. A seed profile loads representative demo data: terminals, bikes, users of every role, plans and a waiting list.
- **Observability:** Grafana is served at `http://deti-tqs-07.ua.pt/grafana/` with anonymous Viewer access to the *OmniCampus SLOs* dashboard; the aggregate metrics hold no personal data and anonymous viewers can also query them through Grafana. Its admin account is protected by `GRAFANA_ADMIN_PASSWORD`. Alert rules are evaluated in Grafana and shown in its alert list, with no external notification channel.
- **Environments:** one production environment for the MVP. A separate staging environment with a promotion step is a valued practice that the team did not adopt, because it has one VM (D5).

---

## 5 API for developers

The REST API is organised around the resources of the domain, under `/api`. All requests and responses are JSON. Registration, login and logout need no token; every other request carries a bearer token. Errors use the Problem Details format (RFC 9457). Collections are returned whole: the fleet of a campus and the history of one user are small, so there is no pagination.

| Resource collection | Main operations | Roles |
|---|---|---|
| `/api/auth` | Register, log in, log out (the client discards its token) | Anonymous |
| `/api/me` | Own profile, priority claims, activity (reservations, rides, plan, fines, payments), the payment card registered with the gateway (SCRUM-61) and problem reports with the status of their tickets (SCRUM-75) | End user |
| `/api/terminals` | List terminals with availability and free docks; terminal details with its bikes; the nearest terminals with a bike or a free dock (`GET /api/terminals/nearest`, at most 50); register and deactivate terminals | Every signed-in user reads; operator writes |
| `/api/bikes` | Register bikes; change state (activate, deactivate, retire); relocate; inspect a returned bike, fining its damage from the price list and refunding what is left of a plan's deposit (`POST /api/bikes/{id}/inspection`, with the price list at `GET /api/bikes/damage-prices`, SCRUM-60) | Operator |
| `/api/reservations` | Create, list own, cancel | End user |
| `/api/rides` | Start (`POST`), end at a terminal (`PATCH`), list own | End user |
| `/api/plans` | Subscribe, pay the price and the deposit (`POST /api/plans/{id}/payment`), list own, end or close, renew | End user |
| `/api/operator/late-returns` | Plan bikes still out after their last day, with their late-return fine and the deposit left | Operator |
| `/api/bikes/in-transit` | The bikes being relocated, whose arrival is still to be confirmed (SCRUM-74) | Operator |
| `/api/operator/not-charging-docks`, `/api/operator/telemetry` | The docks flagged as not charging; the counters of telemetry accepted and discarded | Operator, technician |
| `/api/operator/fleet-dashboard` | Fleet status: bikes per state and terminal, occupancy, docks not charging, low batteries, stale telemetry, open tickets by SLA deadline, plans not returned (SCRUM-73) | Operator, technician |
| `/api/waiting-list-requests` | List own requests with their position, withdraw; a subscription without a free bike joins the list (`POST /api/plans`) | End user |
| `/api/offers` | Accept or decline an offer | End user |
| `/api/fines` | List own fines, pay, contest (`POST /api/fines/{id}/contest`); list the contests and decide on them (`GET /api/fines/contests`, `POST /api/fines/{id}/contest/decision`, SCRUM-63); no-shows in the window and the warning after the second | End user; client manager decides |
| `/api/tickets` | Open, assign, close maintenance tickets; work list; the technicians a ticket can be assigned to (`GET /api/tickets/technicians`, SCRUM-77, operator and admin) | Operator, technician |
| `/api/client/priority-claims` | List the priority claims and decide on them (BR-03) | Client manager |
| `/api/rules` | Read and change the rules of use; change history | Client manager |
| `/api/kpis` | Business KPIs and technology metrics | Client manager |
| `/api/users` | List accounts, change roles, enable or disable | Admin |

The methods are documented with OpenAPI and served by [Swagger UI](http://deti-tqs-07.ua.pt/swagger-ui/index.html) on the deployed application. An admin can also use the operator and client areas, except the priority claims, the rules of use and the decisions on contests, which belong to the client manager, and the work list and the closing of tickets, which belong to the technician.
