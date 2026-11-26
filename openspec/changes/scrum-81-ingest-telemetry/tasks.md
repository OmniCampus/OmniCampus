# Tasks

## 1. Acceptance scenarios first

- [x] 1.1 Write `src/test/resources/pt/ua/tqs/omnicampus/bdd/fleet/telemetry.feature` with the five SCRUM-81 scenarios exactly as in Jira, tagged `@SCRUM-81`, and verify Cucumber reports them as undefined
- [x] 1.2 Write the step definitions: messages published to a Mosquitto Testcontainer by default, and an in-memory adapter that calls the port for the replacement scenario; verify the scenarios fail for the missing behaviour, not for the steps

## 2. Domain, persistence and port

- [x] 2.1 Add Flyway `V4__bike_telemetry.sql` and the telemetry fields of `Bike` (`@DynamicUpdate`); verify the context starts with `ddl-auto: validate`
- [x] 2.2 Add `TelemetryReading` with its validation and `TelemetryOutcome`; verify with unit tests on the boundaries (battery -1, 0, 100, 101; latitude and longitude limits; neither terminal nor position)
- [x] 2.3 Add `TelemetryPort` and `TelemetryService` (unknown bike, unknown terminal, future timestamp, out of order through the conditional update, counters); verify with unit tests with mocked repositories and a fixed clock
- [x] 2.4 Add `BikeRepository.applyTelemetry` and `findIdByFrameNumber`; verify with an integration test that an older reading updates no row and a newer one updates all the fields

## 3. MQTT adapter

- [x] 3.1 Add the Paho dependency, `MqttTelemetryProperties` and `MqttTelemetryAdapter` (background connection with retry, subscribe on every connect, parse and validate, catch every exception per message); verify with unit tests for the payload parsing and the resubscription
- [x] 3.2 Disable the adapter in the `test` profile and enable it with a Mosquitto Testcontainer for the Cucumber suite and `TelemetryMqttIT`; verify end to end from a published message to `GET /api/bikes/{id}`, and that the app starts with an unreachable broker

## 4. API and availability

- [x] 4.1 Add the telemetry fields to `BikeResponse` and `GET /api/operator/telemetry`; verify with integration tests, including 401 anonymous, 403 for an end user and 200 for operator, technician and admin
- [x] 4.2 Add the freshness check of BR-04 to `Bike.isAvailableForShortUse` with a `Clock` bean and `app.availability.telemetry-max-age`; verify unit tests at 4:59, 5:00 and no telemetry, and update the SCRUM-41 fixtures so their bikes have fresh telemetry

## 5. Demo and documentation

- [x] 5.1 Add the `demo` profile seeder of the simulator's fleet and set it, with `MQTT_URL`, for the app in `docker-compose.yml`; verify with an integration test that loading it twice gives the five terminals and 20 bikes, and with `docker compose config`
- [x] 5.2 Update the architecture proposal (Paho instead of Spring Integration MQTT) and the QA Manual 6.4 table (SCRUM-14); verify the links resolve

## 6. Integration check

- [x] 6.1 Run `mvn verify -Pquality` and verify Checkstyle, SpotBugs and the JaCoCo floor pass

## Workflow follow-up

- Archive the change with `openspec archive scrum-81-ingest-telemetry` after the pull request is approved, so the specs move to `openspec/specs/`.
