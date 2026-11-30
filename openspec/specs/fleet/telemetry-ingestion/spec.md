# fleet/telemetry-ingestion Specification

## Purpose

Keep the platform's view of each bike (battery, charging, position, lock state and terminal) up to date from the telemetry the fleet sends, through one replaceable integration interface (SCRUM-81, BR-32).

## Requirements

### Requirement: Bike state follows telemetry

The platform SHALL apply each valid telemetry reading of a registered bike, identified by its frame number, as that bike's last known battery, charging flag, position, lock state, terminal (none while riding) and reading time, and SHALL return them in the bike details.

#### Scenario: Bike state follows telemetry
- **GIVEN** a registered bike "UVS-0042"
- **WHEN** a message reports battery 64% docked at "Library"
- **THEN** the bike shows battery 64% at the terminal "Library"

#### Scenario: Riding bike has no terminal
- **GIVEN** a registered bike docked at a terminal
- **WHEN** a message reports it unlocked, with a position and without a terminal
- **THEN** the bike shows that position, unlocked and without a terminal

### Requirement: Readings for unknown bikes are discarded

The platform SHALL discard a reading whose frame number matches no registered bike, and SHALL count it as discarded for an unknown bike.

#### Scenario: Unknown bike
- **WHEN** a message arrives for a bike that is not registered
- **THEN** it is discarded and counted as rejected

### Requirement: Invalid readings are discarded

The platform SHALL discard and count as invalid a reading that is not valid JSON, misses a field of the contract, has a battery outside 0 to 100, a position outside valid coordinates, an unknown terminal, a vehicle id different from its topic, or a time more than one minute in the future.

#### Scenario: Malformed message
- **WHEN** a message with an invalid payload arrives
- **THEN** it is discarded without stopping the ingestion of other messages

#### Scenario: Reading from the future
- **WHEN** a message for a registered bike is timestamped two minutes ahead of the platform clock
- **THEN** it is discarded and counted as invalid, and the bike state is not changed

### Requirement: Out-of-order readings are ignored

The platform SHALL ignore a reading whose time is not later than the bike's last applied reading, leaving the bike state unchanged, and SHALL count it as discarded out of order, also when readings arrive concurrently.

#### Scenario: Out-of-order message
- **GIVEN** the bike's last telemetry is from 10:00:30
- **WHEN** a message from 10:00:10 arrives
- **THEN** the bike state is not changed

### Requirement: One replaceable telemetry interface

The business logic SHALL receive telemetry only through one telemetry port; only the MQTT adapter SHALL know the broker and the message format, so another adapter can feed the same port without changing the business behaviour.

#### Scenario: Adapter can be replaced
- **GIVEN** the business logic depends only on the telemetry port
- **WHEN** the MQTT adapter is replaced by an in-memory adapter in tests
- **THEN** the same business scenarios pass unchanged

### Requirement: Ingestion keeps running without the broker

The platform SHALL start and serve requests when the broker is unreachable, SHALL keep the last known bike state while no telemetry arrives, and SHALL reconnect and resubscribe when the broker comes back.

#### Scenario: Platform starts without the broker
- **GIVEN** the broker is unreachable
- **WHEN** the platform starts
- **THEN** it serves requests, with the last known state of every bike

#### Scenario: Subscription is renewed after a reconnection
- **WHEN** the connection to the broker is lost and then re-established
- **THEN** the platform subscribes to the telemetry topic again

### Requirement: Ingestion counters

Operators, technicians and admins SHALL be able to read how many readings were applied and how many were discarded, by reason (unknown bike, invalid, out of order); other roles SHALL be refused.

#### Scenario: Operator reads the counters
- **WHEN** an operator requests the telemetry counters
- **THEN** the response has the number of applied readings and of discarded readings by reason

#### Scenario: End user cannot read the counters
- **WHEN** an end user requests the telemetry counters
- **THEN** the request is refused with 403
