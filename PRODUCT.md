# Product

<!-- impeccable:product-schema 1 -->

## Platform

web

## Users

The campus community of Universidade de Aveiro, with the **end user** (student or staff member) as the primary audience: on a phone, outdoors, between classes, deciding whether a bike is close enough and free to take. Staffing roles use the same product at a desk: **operator** (fleet, terminals, faults), **technician** (maintenance tickets), **client manager** (Mobility Office: rules, priority claims, fines, plans) and **admin**.

## Product Purpose

OmniCampus runs a university e-bike service end to end: users find a bike at a terminal or rent one on a plan, and the Mobility Office sets and enforces the rules of use. Success is a bike taken in under a minute, and a user who is never surprised by a rule, a fine or a waiting list.

## Positioning

The fleet and the university's policy in one system: availability, reservations, rental plans, priority waiting lists, deposits and fines are all computed from the same rules the Mobility Office configures. A neighbouring bike-share app cannot truthfully copy the policy-aware waiting list or the campus-specific rule set.

## Operating Context

- Terminals sit at campus buildings (Library, canteens, departments) and charge docked bikes; a bike's state comes from telemetry, not from the rider.
- Short reservations are made minutes or hours ahead; plans run for a month, a semester or a year.
- Rules are configurable by the client manager (battery threshold, reservation limits, fines, deposits) and change between semesters.
- Money is EUR. Every charge and refund is idempotent.
- The interface is used one-handed on a phone in daylight, and by staff on a desktop.

## Capabilities and Constraints

- Roles: END_USER, OPERATOR, TECHNICIAN, CLIENT_MANAGER, ADMIN; end users see only their own data.
- Map of terminals with live counts of available bikes and free docks, refreshed every 20 seconds; a text list carries the same information.
- Terminal details: each docked bike with type, battery and whether it can be taken, and why not when it cannot.
- Short reservations (max 120 min, up to 24 h ahead), rides, no-show fines, damage fines, contest within 7 days.
- Plans: MONTH 15 EUR, SEMESTER 60 EUR, YEAR 100 EUR, plus a refundable 50 EUR deposit; priority waiting list with four tiers.
- An unpaid fine blocks new reservations, rides, plans and waiting-list joins; a ride in progress is never interrupted.
- Availability rules are server-derived; the UI must state them in words, never by colour alone.
- Java/Spring Boot backend, React 18 + TypeScript SPA; no UI component library is in use yet.

## Brand Commitments

- Product name: **OmniCampus**. Institutional, not a startup: the university is the operator, and the tone is plain, exact and calm.
- Portuguese campus context; user-facing copy is English today.
- **Logo palette is binding**: navy `#071A36` and green `#00CD83`, with darker green `#007A4D` and mid `#00A86A` for text and data contrast. Every surface supports a light and a dark theme; the bright logo green is never used for small text on a light ground.
- The UI must offer a light/dark switch; the choice persists across screens.

## Evidence on Hand

- Real business rules BR-01 to BR-33 in `docs/productSPECS.md`, and the API resource table in section 5.
- No real fleet telemetry, prices paid, customers or testimonials exist for demonstration. Any fleet, user or usage figure in a design is synthetic and must be labelled as such.

## Product Principles

1. Answer "can I take a bike, and where?" in one glance, before any navigation.
2. Show the rule behind every state, in words: why a bike cannot be taken, why a fine exists, why someone is ahead in the queue.
3. Never let colour carry meaning alone, and never let a count be decoration.
4. The institutional voice stays exact; urgency comes from the information, not from the styling.
5. Money and rules are commitments: show totals, deadlines and consequences before the action, not after.

## Accessibility & Inclusion

Every interactive element is keyboard reachable with an accessible name; states are given in words as well as colour; the map has a text equivalent; body contrast meets WCAG AA. The product is used in sunlight, one-handed, and by users with reduced mobility, who are also a priority tier of the service.
