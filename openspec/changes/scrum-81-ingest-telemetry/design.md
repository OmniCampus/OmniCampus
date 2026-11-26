# Design

## Context

The platform is layered by package (`controller`, `dto`, `service`, `domain`, `repository`, `security`). `Bike` (SCRUM-71) has a lifecycle state, a usage pool, the terminal where it is docked and a `@Version` used for concurrent reservations (BR-08, SCRUM-45). `Bike.isAvailableForShortUse()` (SCRUM-41) checks only the state and the pool and says the telemetry part of BR-04 comes with this story. The simulator (SCRUM-80) publishes the contract of the architecture proposal (2.3): `fleet/{vehicleId}/telemetry`, QoS 0, with `vehicleId` (the frame number), `timestamp`, `batteryPct`, `charging`, `lat`, `lon`, `terminalId` (null while riding) and `locked`.

## Goals / Non-Goals

**Goals:**
- One port between telemetry and the business logic, with the MQTT adapter as its only production implementation.
- Correct last-known state under out-of-order and concurrent readings, without interfering with reservations.
- Ingestion off the request path: the platform starts and answers requests whatever the broker does.

**Non-Goals:**
- Fault events and maintenance tickets (SCRUM-82), the battery threshold (SCRUM-50), charging checks (SCRUM-49).
- Telemetry history: only the last reading is kept (Product Specification, domain model).
- Metrics in Prometheus format; the counters are plain numbers until the observability work adds Actuator.

## Decisions

**Port.** `service.TelemetryPort` has `accept(TelemetryReading)` and `rejectInvalid(String reason)`; `TelemetryService` implements it. `TelemetryReading` is a domain record that validates the values (battery 0 to 100, coordinates, terminal or position present), so any adapter gets the same checks. The adapter only parses the format, checks the topic and calls the port. *Alternative:* the adapter counting its own rejections; rejected, because counting is part of BR-32 and must not depend on the adapter.

**Plain Paho instead of Spring Integration MQTT.** The architecture proposal names Spring Integration MQTT. One subscription to one topic does not need channels and message flows; the Paho asynchronous client (`MqttAsyncClient`) in one `SmartLifecycle` bean is less code to test and explain, and the simulator uses the same client. The architecture proposal is updated. *Alternative:* `spring-integration-mqtt`; kept as an option if more flows appear (commands to vehicles, open point 5).

**Connection.** The adapter connects in the background and retries every 5 s until the first connection succeeds; after that Paho reconnects on its own, and `connectComplete` subscribes again each time (clean session, so the broker does not keep the subscription). Failures never reach the request threads. Properties: `app.telemetry.mqtt.enabled` (default true; false in the `test` profile, so tests without a broker do not try to connect), `url`, `topic` (`fleet/+/telemetry`) and `client-id`.

**Applying a reading with one conditional update.** `BikeRepository.applyTelemetry` is a JPQL bulk update `... where b.id = :id and (b.lastTelemetryAt is null or b.lastTelemetryAt < :at)`. One statement makes the out-of-order check atomic under concurrent readings (0 rows updated means out of order), and a bulk update does not increment `@Version`, so telemetry every 5 s never makes a reservation fail with an optimistic-lock conflict. `Bike` gets `@DynamicUpdate`, so a reservation that saves the entity writes only the columns it changed and never overwrites fresher telemetry. *Alternative:* load the entity, compare and save; rejected because of lost updates and version conflicts with reservations.

**Which readings are discarded.** Unknown frame number: `UNKNOWN_BIKE`. Bad JSON, missing field, values out of range, unknown terminal, topic and `vehicleId` that differ, or a timestamp more than 1 minute ahead of the platform clock: `INVALID` (a reading from the future would otherwise block every real reading after it). Not newer than the last reading: `OUT_OF_ORDER`. Every exception while handling one message is caught and logged, because an exception thrown back to Paho closes the connection.

**Counters.** `TelemetryService` keeps one counter per outcome in memory since start-up, exposed at `GET /api/operator/telemetry` (operator area: OPERATOR, TECHNICIAN, ADMIN). *Alternative:* Micrometer counters; they need Actuator, which comes with the observability work and can wrap the same numbers.

**Freshness (BR-04).** `Bike.isAvailableForShortUse(Instant telemetrySince)` also requires `lastTelemetryAt` after `now - maxAge`; `TerminalService` passes the cut-off from an injected `Clock` and `app.availability.telemetry-max-age` (default `5m`). A `Clock` bean makes time controllable in tests.

**Demo seed.** The simulator identifies terminals by the ids of its fleet file (`library`, `engineering`, ...), while terminals registered through the API get UUIDs. With the `demo` profile, an `ApplicationRunner` runs `db/demo/demo-fleet.sql`, which inserts those five terminals and the bikes `UVS-0001` to `UVS-0020` as AVAILABLE, with `ON CONFLICT DO NOTHING`, so it can run on every start. Compose runs the app with that profile. *Alternative:* a repeatable Flyway migration in a location added by the profile; rejected because turning the profile off later makes Flyway fail validation on the applied migration it no longer finds, and seed data is not schema.

## Risks / Trade-offs

- [Counters reset on restart and are per instance] → enough for BR-32 and the demo; Micrometer with Actuator later.
- [Several platform instances each receive every reading] → applying the same reading twice is harmless: the second one is out of order.
- [Clock skew between simulator and platform] → readings up to 1 minute ahead are accepted; more than that is invalid and counted, so the skew is visible.
- [Changing `isAvailableForShortUse` breaks fixtures that set AVAILABLE directly in the database] → the SCRUM-41 tests give those bikes fresh telemetry in the same pull request.
- [Rebase on top of the SCRUM-64 to SCRUM-70 chain] → this change adds only migration V4 and touches few shared files; rebased with SCRUM-71 and SCRUM-41.

## Migration Plan

Flyway V4 adds nullable telemetry columns (`battery_pct` with a 0 to 100 check, `latitude`, `longitude`, `last_telemetry_at`) and `charging` and `locked` with defaults, so existing rows stay valid. Rollback: revert the pull request; the new columns are unused by older code.
