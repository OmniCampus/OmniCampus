# Architecture proposal

Proposal for iteration I1 (Jira item SCRUM-8), to be discussed with the team and approved at the checkpoint. It feeds sections 4.1, 4.3 and 4.4 of the Product Specification report. It builds on the walking skeleton already in the repository (Spring Boot 4 on Java 21, PostgreSQL with Flyway, JWT security, React SPA built with Vite and served by the backend).

## 1. Key requirements and constraints

| # | Driver | Consequence for the architecture |
|---|---|---|
| D1 | The platform reads the fleet simulator through **one integration interface**, and the simulator must be replaceable without touching business logic | Telemetry enters through a port (`TelemetryPort`); the MQTT adapter is the only code that knows the broker and the message format |
| D2 | Payments go to a sandbox or a simulated gateway | Payments leave through a port (`PaymentPort`) with two adapters: simulated (default) and Stripe test mode |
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
flowchart LR
    U["End user, operator, technician,<br/>client manager, admin"]
    OD["Open-data consumers"]

    subgraph HOST["Deployment host (Docker Compose)"]
        direction LR
        subgraph APPC["app container"]
            SPA["React SPA<br/>static files"]
            API["OmniCampus platform<br/>Spring Boot REST API"]
        end
        DB[("PostgreSQL")]
        MQ{{"MQTT broker<br/>Mosquitto"}}
        SIM["Fleet simulator<br/>separate service"]
        PGW["Simulated payment gateway"]
        OBS["Prometheus and Grafana"]
    end

    STRIPE["Stripe test mode"]

    U -->|HTTPS| SPA
    SPA -->|"REST and JSON, JWT"| API
    OD -->|"GBFS feed"| API
    API -->|JDBC| DB
    SIM -->|"publish telemetry"| MQ
    MQ -->|subscribe| API
    API -->|"PaymentPort"| PGW
    API -.->|"alternative adapter"| STRIPE
    OBS -->|"scrape metrics"| API
```

| Container | Technology | Responsibility |
|---|---|---|
| React SPA | React 18, TypeScript, Vite, React Router, Leaflet with OpenStreetMap tiles for the map | One web application with role-based areas (user, operator and technician, client, admin). Built into the backend image, as in the skeleton |
| OmniCampus platform | Spring Boot 4, Java 21, Spring Security with JWT, Spring Data JPA, Flyway, springdoc | REST API and all business logic |
| PostgreSQL | PostgreSQL 16 | The single source of truth for business data |
| MQTT broker | Eclipse Mosquitto | The one integration interface between simulator and platform |
| Fleet simulator | Small Java service in `simulator/`, own Dockerfile | Emits telemetry and fault events for each vehicle |
| Simulated payment gateway | WireMock container with stub mappings | Stands in for the payment provider; can be told to decline or time out |
| Prometheus and Grafana | Optional (practice D6) | Dashboards and alerts on the SLOs |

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
        PP["PaymentPort"] --- PA["Simulated adapter<br/>Stripe adapter"]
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

`PaymentPort` offers `charge(amount, reference, idempotencyKey)` and `refund(paymentId, amount, idempotencyKey)`. The simulated adapter calls the WireMock container; the Stripe adapter calls Stripe test mode. The adapter is selected by configuration. Every call carries an idempotency key so a retry after a timeout cannot charge twice.

### 2.4 A core interaction: short ride with telemetry and an overtime fine

```mermaid
sequenceDiagram
    actor User as End user
    participant API as REST API
    participant Rides as reservations
    participant Fleet as fleet
    participant Policy as policy
    participant Pay as payments
    participant GW as Payment gateway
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
    User->>API: POST /api/rides/{id}/end (terminal Engineering)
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
        RUN --> APP["app :8080<br/>API and SPA"]
        APP --> DB[("db<br/>PostgreSQL, volume")]
        SIM["simulator"] --> MQ{{"mqtt<br/>Mosquitto"}}
        MQ --> APP
        APP --> PGW["payment-sim<br/>WireMock"]
        PROM["prometheus"] --> APP
        GRAF["grafana"] --> PROM
    end

    STAFF["Teaching staff and users"] -->|HTTP| APP
    REG --> RUN
```

- **Infrastructure as code:** the existing `docker-compose.yml` (app and db) grows to include `mqtt`, `simulator` and `payment-sim`; a production override file adds the published image tags, secrets from the environment and the observability services.
- **Continuous delivery:** on a merge to `main`, the pipeline publishes the images and a runner installed on the VM pulls them and runs `docker compose up -d`. A self-hosted runner is proposed because department VMs are normally reachable only from inside the university network.
- **Data:** Flyway migrates the schema on start-up; representative demo data is loaded by a seed profile, never by the versioned migrations used in tests.

## 4. Design decisions

| Decision | Choice | Alternatives considered | Why |
|---|---|---|---|
| Backend structure | Modular monolith, package per module | Microservices; package per layer | One team and five weeks: a single deployable keeps CI/CD and tests simple, while module boundaries keep the logic separable |
| Telemetry interface | MQTT broker (Mosquitto) | REST polling of the simulator; Kafka; WebSocket | The natural protocol for device telemetry, suggested by the assignment; decouples simulator and platform in time; light to run |
| Simulator and adapter | Separate service, hidden behind `TelemetryPort` | Scheduled job inside the platform | Required: own container and a replaceable adapter |
| Payment provider | Simulated gateway by default, Stripe test mode as a second adapter | Stripe only | Tests and demos must not depend on an external service; a second adapter proves the port is real |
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
4. **Deployment target.** Department VM or a cloud provider. This decides whether the self-hosted runner is needed.
5. **Commands to vehicles.** Lock and unlock are currently one-way (the platform changes state, the simulator is not told). A `fleet/{vehicleId}/commands` topic would make the simulation react to rides; proposed as an improvement after I2.
6. **Diagrams in the PDF report.** These diagrams are Mermaid and render on GitHub; for the PDF they must be exported as images.
