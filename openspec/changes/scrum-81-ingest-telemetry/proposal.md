# Proposal

## Why

SCRUM-81 (US-41, *Ingest telemetry through a single adapter*, 5 points, Must, I2): the fleet simulator (SCRUM-80) already publishes telemetry over MQTT, but the platform ignores it, so the bike state it shows (battery, position, lock, terminal) is never real. BR-04 also says a bike is offered only if its telemetry is less than 5 minutes old, which cannot be checked until telemetry is stored. Business rules: BR-32, and the telemetry part of BR-04.

## What Changes

- The platform subscribes to `fleet/+/telemetry` on the MQTT broker and keeps, for each registered bike, the last known battery, charging flag, position, lock state, terminal and reading time.
- Readings for unknown bikes, with an invalid payload, or older than the bike's last reading are discarded and counted (BR-32); a bad message never stops the ingestion of the next ones.
- Telemetry reaches the business logic only through one port; the MQTT adapter is the only code that knows the broker and the message format, and tests can feed the same port with an in-memory adapter.
- Operators can read the ingestion counters (applied and discarded, by reason) through the REST API.
- The bike details returned by the API include the last known telemetry.
- A bike is available for short use only if its last telemetry is less than 5 minutes old (BR-04, configurable). **BREAKING** for test fixtures and data: an AVAILABLE bike that never sent telemetry is no longer counted as available.
- A `demo` profile seeds the terminals and bikes of the simulator's bundled fleet, so the platform and the simulator work together out of the box.

Out of scope: fault events on `fleet/{vehicleId}/events` and the tickets they open (SCRUM-82, I4); the battery threshold of BR-04 (SCRUM-50, I3); the charging check of BR-10 (SCRUM-49, I3); the telemetry lag metric of SLO5 (with the observability work, I3).

## Capabilities

### New Capabilities

- `fleet/telemetry-ingestion`: how the platform receives bike telemetry, which readings it applies or discards, and how the discards are counted and reported.
- `fleet/bike-availability`: when a bike is offered for short use (BR-04), including the freshness of its telemetry.

### Modified Capabilities

(none: there are no specs yet)

## Impact

- New dependencies: Eclipse Paho MQTT client in the platform; for the tests, Mosquitto in Testcontainers and ArchUnit (the rule that only the adapter knows the broker).
- New Flyway migration adding the telemetry columns to `bikes`; a seed script run at start-up only with the `demo` profile.
- API: `GET /api/bikes/{id}` gains the telemetry fields; new `GET /api/operator/telemetry` (operator area).
- Configuration: `app.telemetry.mqtt.*` (broker URL, topic, client id, on/off) and `app.availability.telemetry-max-age`.
- `docker-compose.yml`: the app gets the broker URL and the `demo` profile.
- Tests of SCRUM-41 that set bikes AVAILABLE directly in the database now also give them fresh telemetry.
