# Architecture proposal

Proposal for iteration I1 (Jira item SCRUM-8). Reviewed by the team on 2026-11-17; the only change agreed was to use Stripe in test mode as the payment sandbox instead of a simulated gateway. It feeds sections 4.1, 4.3 and 4.4 of the Product Specification report. It builds on the walking skeleton already in the repository (Spring Boot 4 on Java 21, PostgreSQL with Flyway, JWT security, React SPA built with Vite and served by the backend).

## 1. Key requirements and constraints

| # | Driver | Consequence for the architecture |
|---|---|---|
| D1 | The platform reads the fleet simulator through **one integration interface**, and the simulator must be replaceable without touching business logic | Telemetry enters through a port (`TelemetryPort`); the MQTT adapter is the only code that knows the broker and the message format |
| D2 | Payments go to a payment sandbox (Stripe test mode) | Payments leave through a port (`PaymentPort`); the Stripe adapter is the only code that knows Stripe, and integration tests replace Stripe with a WireMock stub of its API |
| D3 | Telemetry keeps arriving while users book | Ingestion is asynchronous and off the request path; it only updates the last known state of a vehicle and raises domain events |
| D4 | Two users may try to book the same vehicle | Consistency is enforced in the database (optimistic locking plus a uniqueness constraint), not in memory |
| D5 | Many rules depend on time (no-show, offer expiry, late-return fines, plan end dates, SLA deadlines) | One injectable `Clock`; scheduled jobs call ordinary services, so the rules are testable without waiting |
| D6 | Rules of use are set by the client at runtime | Rules live in the database behind a `policy` module that the other modules query; no rule values in code |
| D7 | Four roles with different interfaces, one small team, five weeks | One SPA with role-based areas over one REST API; a modular monolith instead of microservices |
| D8 | Every practice must be evidenced by tests (unit, integration with Testcontainers, BDD, E2E, k6) | Ports and a layered module structure keep business logic testable in isolation; external systems are replaceable by test doubles |

Constraints from the assignment: Spring Boot and Java 21; a web UI; Docker-based deployment reachable by the teaching staff; the simulator in its own container.

## 2. Architecture view

### 2.1 System context and containers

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
            MQA["Telemetry adapter<br/>Eclipse Paho client"]
            PAYA["Payment adapter<br/>stripe-java client"]
            ACT["Actuator and Micrometer<br/>health, Prometheus metrics"]
        end
        DB[("db container<br/>PostgreSQL 16")]
        MQ{{"mqtt container<br/>Eclipse Mosquitto"}}
        SIM["simulator container<br/>fleet simulator, Java"]
        OBS["nginx proxy, prometheus,<br/>blackbox exporter, grafana"]
    end

    STRIPE["Stripe API<br/>test mode, external"]

    U -->|HTTPS| SPA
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
    PAYA -->|HTTPS| STRIPE
    OBS -->|"scrape /actuator/prometheus, probe /actuator/health"| ACT
```

| Container | Technology | Responsibility |
|---|---|---|
| app: OmniCampus platform | Spring Boot 4, Java 21, one executable jar with the SPA inside (as in the skeleton) | REST API, all business logic, scheduled jobs, integration adapters; detailed in the next table |
| db | PostgreSQL 16, named volume | The single source of truth for business data; reachable only from the app container |
| mqtt | Eclipse Mosquitto 2 | The one integration interface between simulator and platform |
| simulator | Small Java service in `simulator/`, own Dockerfile | Emits telemetry and fault events for each bike |
| Payment sandbox (external) | Stripe in test mode | Plan payments, deposits and fines with test cards; no real money. Replaced by a WireMock stub in integration tests and CI |
| proxy, prometheus, blackbox exporter, grafana | nginx, Prometheus, blackbox exporter, Grafana (practice D6) | Reverse proxy on port 80; dashboards and alerts on the SLOs |

**Inside the OmniCampus platform.** Each component below is a Spring layer or bean family; the business modules of section 2.2 cut across the controller, service, domain and repository layers.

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
| Telemetry adapter | Eclipse Paho asynchronous client in one Spring bean (SCRUM-81; Spring Integration MQTT was dropped as unnecessary for one subscription) | Subscribes to `fleet/+/telemetry` (and `fleet/+/events` from SCRUM-82), validates and converts messages, and calls the telemetry port; the only code that knows MQTT. Connects in the background, so the platform starts without the broker |
| Payment adapter | stripe-java | Implements the payment port with PaymentIntents and Refunds, with idempotency keys; the only code that knows Stripe |
| Monitoring endpoints | Spring Boot Actuator, Micrometer Prometheus registry | `/actuator/health` for probes and deployment checks; `/actuator/prometheus` with request latency, error rate and the telemetry lag timer (SLOs) |

### 2.2 Modules of the platform

The backend is a **modular monolith**: one deployable, split into modules by business capability. Each module owns its tables and exposes a small service interface; other modules never touch its repositories.

```mermaid
flowchart TB
    WEB["REST API, security filter, error handling"]

    subgraph CORE["Business modules"]
        direction LR
        IAM["identity<br/>accounts, roles"]
        FLEET["fleet<br/>terminals, bikes, lifecycle, charging"]
        RIDES["reservations<br/>short reservations, rides"]
        PLANS["plans<br/>rental plans, waiting list"]
        PAY["payments<br/>plan payments, deposits, fines"]
        MAINT["maintenance<br/>tickets, SLA"]
        POLICY["policy<br/>rules of use"]
        KPI["analytics<br/>KPIs"]
    end

    subgraph PORTS["Ports and adapters"]
        direction LR
        TP["TelemetryPort"] --- TA["MQTT adapter"]
        PP["PaymentPort"] --- PA["Stripe adapter"]
        NP["NotificationPort"] --- NA["Email adapter"]
    end

    WEB --> CORE
    RIDES --> FLEET
    PLANS --> FLEET
    RIDES --> POLICY
    PLANS --> POLICY
    RIDES --> PAY
    PLANS --> PAY
    MAINT --> FLEET
    KPI --> FLEET
    KPI --> RIDES
    KPI --> MAINT
    TA --> FLEET
    TA --> MAINT
    PAY --> PP
    RIDES --> NP
    PLANS --> NP
```

| Module | Owns | Main rules |
|---|---|---|
| `identity` | Users, roles, user group (student, staff), priority profile | Registration limited to allowed email domains; role-based access; priority claims verified by the client manager |
| `fleet` | Terminals and docks, bikes, last known telemetry, bike history | The bike state machine (available, reserved, in use, maintenance, retired); terminal capacity; charging and docks that do not charge; whether a bike can be reserved (state, battery threshold, fresh telemetry, not held by a plan) |
| `reservations` | Short reservations and rides | No overlapping reservations; one active use per user; no-show expiry; overtime calculation |
| `plans` | Rental plans (month, semester, year), waiting-list requests, offers | Plan end dates from the academic calendar; the plan bike is held for its user; priority tiers and waiting list order; offer expiry |
| `payments` | Plan payments, deposits, fines, refunds, payment attempts | Overtime, late-return, no-show and damage fines; deposit settlement; idempotent calls to the gateway; unpaid fines block new reservations and plans; contested fines |
| `maintenance` | Tickets and assignments | SLA deadline by severity; at-risk and breached flags; time to repair |
| `policy` | Rule values (durations, plan prices, fine amounts, academic calendar) and their audit trail | Validation of rule changes; rules read by the other modules |
| `analytics` | Nothing (read-only queries) | KPIs computed from recorded rides, tickets and vehicle history |

Inside each module the code is layered: `api` (controllers and DTOs), `application` (use-case services and transactions), `domain` (entities and rules, no Spring), `infrastructure` (JPA repositories and adapters). The skeleton is currently organised by layer (`controller`, `domain`, `repository`, `security`, `dto`); the proposal is to move to one package per module as the first stories of each module land, not as a separate refactoring.

Modules react to each other through Spring application events where a direct call would create a cycle. For example, `fleet` publishes `VehicleFaultReported` and `maintenance` opens the ticket; `reservations` publishes `RideEnded` and `payments` creates the overtime fine; `plans` publishes `PlanBikeReleased` and the waiting list makes the next offer.

### 2.3 Integration contracts

**Telemetry (simulator to platform), over MQTT**

| Topic | Payload (JSON) | Notes |
|---|---|---|
| `fleet/{vehicleId}/telemetry` | `vehicleId`, `timestamp`, `batteryPct`, `charging`, `lat`, `lon`, `terminalId` (null when away from a terminal), `locked` | Every few seconds per vehicle, QoS 0 |
| `fleet/{vehicleId}/events` | `vehicleId`, `timestamp`, `type` (`FAULT`), `code` (`BRAKE`, `LOCK`, `BATTERY`, `MOTOR`) | When a fault occurs, QoS 1 |

The adapter validates the payload, converts it to a `TelemetryReading` or `FaultEvent` and passes it to the port. Unknown vehicles, malformed payloads and out-of-order readings are dropped and counted. Switching to another simulator, or to a simulator shared between projects, means writing another adapter for the same port.

**Payments (platform to gateway), over HTTPS**

`PaymentPort` offers `charge(amount, reference, idempotencyKey)` and `refund(paymentId, amount, idempotencyKey)`. The Stripe adapter implements it with the Stripe API in test mode (PaymentIntents and Refunds). Every call carries an idempotency key, which Stripe supports natively, so a retry after a timeout cannot charge twice.

- **Confirmation:** the backend creates and confirms the PaymentIntent synchronously with the saved PaymentMethod and reconciles its status through the idempotency key, so it does not need Stripe webhooks (see open point 7).
- **Fines charged automatically** (SCRUM-61) use the user's card saved in Stripe as a PaymentMethod attached to a Customer, charged later off-session; the user registers the card with Stripe Elements and can replace it before paying.
- **Tests:** integration tests and CI point the adapter at a WireMock stub of the Stripe endpoints, which can authorise, decline or time out on demand. A small number of manual or nightly checks run against real test mode.
- **Secrets:** the Stripe test keys live in GitHub secrets and environment variables only, never in the repository and never in prompts to AI tools.

### 2.4 A core interaction: short ride with telemetry and an overtime fine

```mermaid
sequenceDiagram
    actor User as End user
    participant API as REST API
    participant Rides as reservations
    participant Fleet as fleet
    participant Policy as policy
    participant Pay as payments
    participant GW as Stripe test mode
    participant Sim as Simulator via MQTT

    Sim-)Fleet: telemetry (battery 64 %, docked at Library)
    User->>API: POST /api/rides (vehicle, immediate use)
    API->>Rides: startRide
    Rides->>Policy: maximum duration
    Rides->>Fleet: reserveForUse(vehicle)
    Note over Fleet: checks state, battery and fresh telemetry,<br/>then changes state with optimistic locking
    Fleet-->>Rides: vehicle IN_USE
    Rides-->>User: 201 ride started
    Sim-)Fleet: telemetry (moving, battery 58 %)
    User->>API: PATCH /api/rides/{id} (end at terminal Engineering)
    API->>Rides: endRide
    Rides->>Fleet: dock(vehicle, terminal)
    Note over Fleet: rejects if the terminal is full
    Fleet-->>Rides: vehicle AVAILABLE
    Rides-)Pay: RideEnded (30 min overtime, fine 1.00 EUR)
    Pay->>GW: charge 1.00 EUR with idempotency key
    GW-->>Pay: authorised
    Rides-->>User: 200 ride closed, fine 1.00 EUR
```

## 3. Deployment view

```mermaid
flowchart TB
    DEV["Developer"] -->|"pull request"| GH["GitHub repository"]
    GH --> CI["GitHub Actions<br/>build, tests, quality gate"]
    CI -->|"on main: push images"| REG["GitHub Container Registry"]
    CI -->|"on main: deploy"| RUN["Runner on the VM"]

    subgraph VM["Deployment VM (Docker Compose, production profile)"]
        direction LR
        PROXY["nginx proxy :80"] --> APP["app :8080, internal<br/>API and SPA"]
        PROXY -->|"/grafana/"| GRAF
        APP --> DB[("db<br/>PostgreSQL, volume")]
        SIM["simulator"] --> MQ{{"mqtt<br/>Mosquitto"}}
        MQ --> APP
        PROM["prometheus"] --> APP
        PROM --> BB["blackbox-exporter"]
        BB -->|"probe /actuator/health"| APP
        GRAF["grafana"] --> PROM
    end

    STAFF["Teaching staff and users"] -->|HTTP| PROXY
    APP -->|"HTTPS, test keys"| STRIPE["Stripe API<br/>test mode"]
    REG --> RUN
```

- **Infrastructure as code:** the existing `docker-compose.yml` (app and db) grows to include `mqtt` and `simulator`; the production override file adds the published image tags, secrets from the environment (database password, JWT secret, Stripe test keys) and the observability services, with only the nginx proxy's port 80 published.
- **Continuous delivery:** on a merge to `main`, the pipeline publishes the images and a runner installed on the VM pulls them and runs `docker compose up -d`. A self-hosted runner is proposed because department VMs are normally reachable only from inside the university network.
- **Data:** Flyway migrates the schema on start-up; representative demo data is loaded by a seed profile, never by the versioned migrations used in tests.

## 4. Design decisions

| Decision | Choice | Alternatives considered | Why |
|---|---|---|---|
| Backend structure | Modular monolith, package per module | Microservices; package per layer | One team and five weeks: a single deployable keeps CI/CD and tests simple, while module boundaries keep the logic separable |
| Telemetry interface | MQTT broker (Mosquitto) | REST polling of the simulator; Kafka; WebSocket | The natural protocol for device telemetry, suggested by the assignment; decouples simulator and platform in time; light to run |
| Simulator and adapter | Separate service, hidden behind `TelemetryPort` | Scheduled job inside the platform | Required: own container and a replaceable adapter |
| Payment provider | Stripe test mode behind `PaymentPort`; WireMock stub of the Stripe API in integration tests and CI | Our own simulated gateway | A real sandbox counts towards the complexity criterion and brings real cases (declines, timeouts, idempotency, asynchronous confirmation); a home-made gateway adds work with no product value. The stub keeps CI independent of the network and of Stripe |
| Concurrent reservations | `@Version` on the vehicle, plus a unique constraint on the active use of a vehicle | Pessimistic locks; in-memory locks | Correct with several instances, cheap, and directly testable with a concurrent integration test |
| Time-based rules | Spring `@Scheduled` jobs and an injected `Clock` | Quartz; database-side jobs | Enough for one instance; rules stay in testable Java services |
| Front end | One React SPA served by the backend | One front end per role; separate web server | Already in the skeleton; one artefact to deploy and to test end to end |
| Database | PostgreSQL with Flyway migrations | H2; MongoDB | Relational consistency matters for reservations, plans and payments; the same engine in tests through Testcontainers |
| Map | Leaflet with OpenStreetMap tiles | Google Maps; Mapbox | Free, no API key or billing account, enough for a handful of terminals on one campus |
| API documentation | OpenAPI generated by springdoc | Hand-written documentation | Already in the skeleton; always in sync with the code |

## 5. Open points for the team

1. **Role model.** The skeleton has `ROLE_USER`, `ROLE_OPERATOR` and `ROLE_ADMIN`. The backlog needs `TECHNICIAN` and `CLIENT_MANAGER` as well.
2. **Sample tables.** `campus_nodes` and the `/api/nodes` endpoint belong to the walking skeleton and should be removed when the first `fleet` story lands.
3. **JWT secret.** `application.yml` contains a default signing secret; before the first deployment it must come from the environment.
4. **Deployment target.** Decided: a VM provided by the teaching staff. Deployments use a self-hosted runner on the VM.
5. **Commands to vehicles.** Lock and unlock are currently one-way (the platform changes state, the simulator is not told). A `fleet/{vehicleId}/commands` topic would make the simulation react to rides; proposed as an improvement after I2.
6. **Diagrams in the PDF report.** These diagrams are Mermaid and render on GitHub; for the PDF they must be exported as images.
7. **Stripe webhooks.** A department VM is usually not reachable from the internet, so webhooks may not arrive; the design does not depend on them (status is checked on return). In development, the Stripe CLI forwards webhooks to a local machine.
8. **Automatic charging of fines.** Decide whether to save cards (SetupIntent, off-session charges) or keep a pay-per-fine checkout for the MVP.
