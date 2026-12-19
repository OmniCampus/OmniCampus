# Fleet telemetry simulator

Emits telemetry and fault events for every bike of the fleet over MQTT, so the platform can be developed and demonstrated without real hardware (SCRUM-80). It runs in its own container and shares no code with the platform: the topics and payloads below are the only contract ([architecture proposal, 2.3](../docs/architecture/architecture-proposal.md)).

## Run

```bash
docker compose up -d mqtt simulator      # broker and simulator
docker compose logs -f simulator
docker exec omnicampus-mqtt mosquitto_sub -t 'fleet/#' -v   # watch the messages
```

Tests (unit, then broker and Cucumber tests with Mosquitto in Testcontainers):

```bash
mvn -f simulator/pom.xml verify -Pquality
```

## Messages

| Topic | Payload | QoS |
|---|---|---|
| `fleet/{vehicleId}/telemetry` | `vehicleId`, `timestamp` (ISO-8601, UTC), `batteryPct` (0 to 100), `charging`, `lat`, `lon`, `terminalId` (null while riding), `locked` | 0, every publish period for every bike |
| `fleet/{vehicleId}/events` | `vehicleId`, `timestamp`, `type` (`FAULT`), `code` (`BRAKE`, `LOCK`, `BATTERY`, `MOTOR`) | 1, when a fault occurs |

`vehicleId` is the bike's frame number (`UVS-0001`, ...) and `terminalId` the terminal id, so the platform must have the same bikes and terminals (its seed data uses the ids of [`fleet.json`](src/main/resources/fleet.json)).

## Behaviour

- Docked bikes are locked and charge (0.5 % per simulated minute) until 100 %; `charging` is true while docked below 100 %.
- A terminal with `"faultyCharger": true` in the fleet file reports its bikes as charging but their battery does not rise, to exercise BR-10. Bikes still leave that terminal, which restarts the 60 minutes of the rule, so use `DEPARTURES_PER_HOUR=0` to see the dock flagged every time.
- Docked bikes with at least 20 % battery leave for another terminal (about once per hour each), ride in a straight line at 15 km/h losing 0.5 % per minute, and dock at the destination, or ride on to another terminal if it is full.
- A bike whose battery runs out stops where it is, locked and without a terminal, until a dock is free and it is taken there. With more bikes than docks (the bundled fleet has 30), the extra ones end up like this.
- Each bike reports a fault about once every 50 hours.
- Timestamps are real time; `TIME_SCALE` only speeds up the simulated dynamics.

## Settings (environment variables)

A blank variable counts as missing. A fleet file without a required number (a position, the docks, the bikes) is refused at the start; only `faultyCharger` can be left out.

| Variable | Default | Meaning |
|---|---|---|
| `MQTT_URL` | `tcp://localhost:1883` | Broker (`tcp://mqtt:1883` in Docker Compose) |
| `MQTT_CLIENT_ID` | `omnicampus-simulator` | MQTT client id |
| `TOPIC_PREFIX` | `fleet` | First level of the topics |
| `PUBLISH_PERIOD_MS` | `5000` | How often every bike sends its telemetry |
| `TIME_SCALE` | `1` | Simulated seconds per real second (60 for demos: a real minute is a simulated hour), at most 3600 |
| `FLEET_FILE` | bundled `fleet.json` | Fleet file: terminals (id, name, position, docks, `faultyCharger`), bike prefix and count |
| `FLEET_SIZE` | `20` | Number of bikes (100 for the SLO5 load run) |
| `DEPARTURES_PER_HOUR` | `1` | Departures per docked bike per simulated hour |
| `FAULTS_PER_HOUR` | `0.02` | Faults per bike per simulated hour |
| `SEED` | random | Seed for a repeatable run |

## Manual check: own container

Scenario *Own container* of SCRUM-80 needs the platform to keep the last known bike state (SCRUM-81). With both running: `docker compose stop simulator`, then the platform must keep answering `GET /api/terminals` with the last known state; `docker compose start simulator` resumes the telemetry.
